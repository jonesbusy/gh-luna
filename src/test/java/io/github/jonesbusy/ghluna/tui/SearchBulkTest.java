package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/** Marking the results of a search, and changing them together as on the dashboard. */
class SearchBulkTest {

    private static final RepoRef ONE = new RepoRef("octocat", "one");
    private static final RepoRef TWO = new RepoRef("octocat", "two");

    static WorkItem item(RepoRef repo, WorkItem.Kind kind, int number, String... labels) {
        return new WorkItem(
                kind,
                repo,
                number,
                "Item " + number,
                "renovate[bot]",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(labels),
                TestClock.FIXED.instant(),
                "https://github.com/" + repo.fullName() + "/issues/" + number);
    }

    private static WorkItem issue(RepoRef repo, int number, String... labels) {
        return item(repo, WorkItem.Kind.ISSUE, number, labels);
    }

    private static WorkItem pull(RepoRef repo, int number) {
        return item(repo, WorkItem.Kind.PULL_REQUEST, number);
    }

    static AppModel found(WorkItem... items) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        long id = model.state().dashboard().requestId();
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(id, group, new Items.Ready(List.of()));
            model.onDashboardDone(id, group);
        }
        model.update(Command.NEXT_TAB);
        assertEquals(Screen.SEARCH, model.state().screen());
        model.onGlobalSearch(GlobalSearchTest.submit(model, "is:open").requestId(), new Items.Ready(List.of(items)));
        return model;
    }

    private static Dashboard.Bulk bulk(AppModel model) {
        return model.state().search().bulk();
    }

    private static List<Integer> marked(AppModel model) {
        return bulk(model).marked().stream().map(WorkItem::number).toList();
    }

    private static Effect.RunBulk confirmed(AppModel model) {
        return assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
    }

    private static BulkResult result(Effect.RunBulk run, boolean... ok) {
        List<BulkResult.Outcome> outcomes = new ArrayList<>();
        for (int index = 0; index < ok.length; index++) {
            WorkItem item = run.items().get(index);
            outcomes.add(new BulkResult.Outcome(item.repo(), item.number(), ok[index], "#" + item.number()));
        }
        return new BulkResult(run.requestId(), run.operation(), outcomes);
    }

    private static List<WorkItem.State> states(AppModel model) {
        return model.state().search().rows().stream().map(WorkItem::state).toList();
    }

    @Test
    void labelsEveryResultAcrossRepositories() {
        AppModel model = found(issue(ONE, 1, "renovate"), issue(TWO, 1));
        model.update(Command.MARK_ALL);
        assertEquals(2, marked(model).size(), "the same number in two repositories is two items");

        Effect.LoadCommonLabels load =
                assertInstanceOf(Effect.LoadCommonLabels.class, model.update(Command.EDIT_LABELS));
        assertEquals(List.of(ONE, TWO), load.repos());
        model.onLabels(load.requestId(), List.of("bug", "dependencies"), Map.of());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("2 issues in 2 repositories"));

        Effect.RunBulk run = confirmed(model);
        assertEquals(new BulkLabels.Change(List.of("dependencies"), List.of()), run.names());
        model.onBulkDone(result(run, true, false), run.names());

        List<WorkItem> rows = model.state().search().rows();
        assertEquals(List.of("renovate", "dependencies"), rows.get(0).labels());
        assertEquals(List.of(), rows.get(1).labels());
        assertEquals(TWO, bulk(model).marked().getFirst().repo(), "the failed one stays marked");
        assertEquals(1, marked(model).size());
        assertFalse(bulk(model).note().orElseThrow().ok());
        model.update(Command.MOVE_DOWN);
        assertTrue(bulk(model).note().isPresent(), "a failure stays while the user looks for the item");
    }

    @Test
    void aFailedRefreshShowsOverTheMarks() {
        AppModel model = found(issue(ONE, 1));
        model.update(Command.MARK);
        Effect.GlobalQuery again = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.REFRESH));
        model.onGlobalSearch(again.requestId(), new Items.Failed("No network"));
        assertTrue(ScreensGoldenTest.frame(model, 80, 16).contains("No network"));
        assertEquals(List.of(1), marked(model));
    }

    @Test
    void approvesAndMergesPullRequestsOfSeveralRepositories() {
        AppModel model = found(pull(ONE, 1), pull(TWO, 2));
        model.update(Command.MARK_ALL);

        model.update(Command.APPROVE);
        Effect.RunBulk approve = confirmed(model);
        assertEquals(PullOperation.APPROVE, approve.operation());
        assertEquals(2, approve.items().size());
        model.onBulkDone(result(approve, true, true));
        assertEquals(List.of(), marked(model));
        assertEquals(
                2, model.state().dashboard().allRows(Dashboard.Group.REVIEWED).size());

        model.update(Command.MARK_ALL);
        model.update(Command.MERGE);
        Effect.RunBulk merge = confirmed(model);
        assertEquals(PullOperation.MERGE, merge.operation());
        model.onBulkDone(result(merge, true, false));
        assertEquals(List.of(WorkItem.State.MERGED, WorkItem.State.OPEN), states(model));
        assertEquals(List.of(2), marked(model));
        assertEquals(
                1, model.state().dashboard().allRows(Dashboard.Group.REVIEWED).size());
    }

    @Test
    void anIssueAmongTheMarksRefusesAnApproval() {
        AppModel model = found(pull(ONE, 1), issue(TWO, 2));
        model.update(Command.MARK_ALL);

        model.update(Command.APPROVE);

        assertTrue(bulk(model).proposed().isEmpty());
        assertFalse(bulk(model).note().orElseThrow().ok());
    }

    @Test
    void theOtherKeysActOnTheResultUnderTheCursor() {
        AppModel model = found(pull(ONE, 1), issue(TWO, 2));
        for (var expected : Map.of(
                        Command.APPROVE, PullOperation.APPROVE,
                        Command.MERGE, PullOperation.MERGE,
                        Command.WITHDRAW_REVIEW, PullOperation.WITHDRAW_REVIEW,
                        Command.TAGS, PullOperation.CONVERT_TO_DRAFT,
                        Command.CLOSE, PullOperation.CLOSE,
                        Command.ASSIGN, PullOperation.ASSIGN)
                .entrySet()) {
            assertEquals(Effect.NONE, model.update(expected.getKey()));
            Dashboard.Bulk.Proposal proposal = bulk(model).proposed().orElseThrow();
            assertEquals(expected.getValue(), proposal.operation());
            assertEquals(ONE, proposal.items().getFirst().repo());
            model.update(Command.CLOSE_OVERLAY);
        }
        model.update(Command.UPDATE);
        assertTrue(bulk(model).note().orElseThrow().text().contains("not assigned"));
        assertInstanceOf(Effect.LoadAssignees.class, model.update(Command.ASSIGNEES));
    }

    @Test
    void closingAnIssueSwitchesItsReasonAndAnAssignedOneJoinsTheDashboard() {
        AppModel model = found(issue(TWO, 2));
        model.update(Command.CLOSE);
        model.update(Command.CLOSE);
        assertEquals(
                PullOperation.CLOSE_NOT_PLANNED,
                bulk(model).proposed().orElseThrow().operation());
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.ASSIGN);
        model.onBulkDone(result(confirmed(model), true));
        assertTrue(model.state().search().rows().getFirst().assigned("octocat"));
        assertEquals(
                1, model.state().dashboard().allRows(Dashboard.Group.ASSIGNED).size());
    }

    @Test
    void escCancelsTheProposalThenTheMarksThenTheResults() {
        AppModel model = found(issue(ONE, 1));
        model.update(Command.MARK);
        model.update(Command.CLOSE);
        assertEquals(Effect.NONE, model.update(Command.COPILOT), "nothing opens under the confirmation");
        assertEquals(Screen.SEARCH, model.state().screen());
        model.update(Command.START_FILTER);
        assertFalse(model.state().filtering());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(bulk(model).proposed().isEmpty());
        assertEquals(List.of(1), marked(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(List.of(), marked(model));
        assertEquals(1, model.state().search().rows().size());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(GlobalSearch.EMPTY, model.state().search());
    }

    @Test
    void markAllTakesEveryResultThenNone() {
        AppModel model = found(issue(ONE, 1), issue(TWO, 2));
        model.update(Command.MARK);
        model.update(Command.MARK_ALL);
        assertEquals(List.of(1, 2), marked(model));
        model.update(Command.MARK_ALL);
        assertEquals(List.of(), marked(model));
    }

    @Test
    void marksFollowARefreshAndMoreResultsButNotAnotherQuery() {
        AppModel model = found(issue(ONE, 1), issue(TWO, 2));
        model.update(Command.MARK_ALL);

        Effect.GlobalQuery again = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.REFRESH));
        model.onGlobalSearch(
                again.requestId(),
                new Items.Ready(List.of(issue(TWO, 2, "new")), Optional.empty(), true, 1, false, OptionalInt.of(2)));
        assertEquals(List.of(2), marked(model), "a result that is gone is unmarked");
        assertEquals(List.of("new"), bulk(model).marked().getFirst().labels());

        Effect.GlobalQuery more = assertInstanceOf(Effect.GlobalQuery.class, model.update(Command.MOVE_DOWN));
        model.onGlobalSearch(more.requestId(), new Items.Ready(List.of(issue(ONE, 3))));
        assertEquals(List.of(2), marked(model));

        GlobalSearchTest.submit(model, " label:x");
        assertEquals(List.of(), marked(model));
    }

    @Test
    void aChangeStillRunningReportsAfterAnotherQuery() {
        AppModel model = found(issue(ONE, 1));
        model.update(Command.CLOSE);
        Effect.RunBulk run = confirmed(model);
        Effect.GlobalQuery query = GlobalSearchTest.submit(model, " label:x");
        model.onGlobalSearch(query.requestId(), new Items.Ready(List.of(issue(TWO, 2))));
        model.update(Command.CLOSE);
        assertTrue(bulk(model).proposed().isEmpty(), "one change at a time");

        model.onBulkDone(result(run, true));

        assertTrue(bulk(model).note().orElseThrow().ok());
        assertTrue(bulk(model).running().isEmpty());
    }

    @Test
    void codeSearchHasNoMarks() {
        AppModel model = found(pull(ONE, 1));
        model.update(Command.CHANGE_SCOPE);
        for (Command command :
                Arrays.asList(Command.MARK, Command.MARK_ALL, Command.APPROVE, Command.CLOSE, Command.EDIT_LABELS)) {
            assertEquals(Effect.NONE, model.update(command));
        }
        assertEquals(Dashboard.Bulk.none(), bulk(model));
    }
}
