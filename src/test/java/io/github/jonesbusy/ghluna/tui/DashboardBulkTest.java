package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Marking pull requests on the dashboard, and the bulk approve or merge they propose. */
class DashboardBulkTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    /** The dashboard with two of the user's pull requests, and one assigned issue. */
    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no " + type.getSimpleName()));
        }
        return type.cast(effect);
    }

    /** Moves the cursor to the first row of the focused tile, then down to the row with the given number. */
    private static void selectPull(AppModel model, int number) {
        model.update(Command.HOME);
        int index =
                model.state().dashboard().rows(Dashboard.Group.MINE).indexOf(WorkNavigationTest.pull(GH_LUNA, number));
        for (int step = 0; step < index; step++) {
            model.update(Command.MOVE_DOWN);
        }
        assertEquals(
                number,
                model.state().dashboard().selected().orElseThrow().item().number());
    }

    private static List<Integer> rowNumbers(AppModel model) {
        return model.state().dashboard().rows(Dashboard.Group.MINE).stream()
                .map(item -> item.number())
                .toList();
    }

    private static List<Integer> marked(AppModel model) {
        return model.state().dashboard().bulk().marked().stream()
                .map(item -> item.number())
                .toList();
    }

    @Test
    void spaceMarksAPullRequestAndASecondPressUnmarksIt() {
        AppModel model = dashboard();
        selectPull(model, 42);

        model.update(Command.MARK);
        assertEquals(List.of(42), marked(model));
        model.update(Command.MARK);
        assertEquals(List.of(), marked(model));
    }

    @Test
    void anIssueCanBeMarkedForAnAssignmentButNotForAnApproval() {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());

        model.update(Command.MARK);
        assertEquals(List.of(7), marked(model));

        model.update(Command.APPROVE);
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(
                "Approve is for pull requests: unmark the issues first",
                model.state().dashboard().bulk().note().orElseThrow().text());

        model.update(Command.UPDATE);
        assertEquals(
                Optional.of(PullOperation.UNASSIGN),
                model.state().dashboard().bulk().proposed().map(Dashboard.Bulk.Proposal::operation));
    }

    @Test
    void approveWithNothingMarkedProposesThePullRequestUnderTheCursor() {
        AppModel model = dashboard();
        selectPull(model, 43);

        Effect effect = model.update(Command.APPROVE);

        assertEquals(Effect.NONE, effect);
        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.APPROVE, proposal.operation());
        assertEquals(
                List.of(43),
                proposal.items().stream().map(item -> item.number()).toList());
    }

    @Test
    void mergeWithNothingMarkedProposesThePullRequestUnderTheCursor() {
        AppModel model = dashboard();
        selectPull(model, 42);

        model.update(Command.MERGE);

        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.MERGE, proposal.operation());
        assertEquals(
                List.of(42),
                proposal.items().stream().map(item -> item.number()).toList());
        assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
    }

    @Test
    void approveOrMergeOnAnIssueUnderTheCursorIsRefused() {
        AppModel model = dashboard();
        for (int tile = 0;
                tile < Dashboard.Group.values().length
                        && model.state().dashboard().focus() != Dashboard.Group.ASSIGNED;
                tile++) {
            model.update(Command.PAGE_DOWN);
        }

        model.update(Command.MERGE);

        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(
                "#7 is an issue: Merge is for pull requests",
                model.state().dashboard().bulk().note().orElseThrow().text());
    }

    @Test
    void approveProposesThenEnterRunsEveryMarkedPullRequest() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        assertEquals(Effect.NONE, model.update(Command.APPROVE));
        assertEquals(
                Optional.of(PullOperation.APPROVE),
                model.state().dashboard().bulk().proposed().map(Dashboard.Bulk.Proposal::operation));

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.APPROVE, run.operation());
        assertEquals(
                List.of(42, 43), run.items().stream().map(item -> item.number()).toList());
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(2, model.state().dashboard().bulk().running().orElseThrow().count());
    }

    @Test
    void mergeProposalRunsAsAPlainMerge() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);

        model.update(Command.MERGE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        assertEquals(PullOperation.MERGE, run.operation());
    }

    @Test
    void escCancelsTheProposalThenDropsTheMarks() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.MERGE);

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(List.of(42), marked(model));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().dashboard().bulk().marked().isEmpty());
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void changingTheMarksDropsTheProposalThatNamedThem() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);

        selectPull(model, 43);
        model.update(Command.MARK);

        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
    }

    @Test
    void aStaleResultIsDropped() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        model.onBulkDone(new BulkResult(run + 100, PullOperation.APPROVE, List.of()));

        assertTrue(model.state().dashboard().bulk().running().isPresent());
        assertEquals(List.of(42), marked(model));
    }

    @Test
    void aMergedPullRequestLeavesTheDashboardAndTheMarksWhileAFailedOneStaysMarked() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);
        model.update(Command.MERGE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        Effect after = model.onBulkDone(new BulkResult(
                run,
                PullOperation.MERGE,
                List.of(
                        new BulkResult.Outcome(GH_LUNA, 42, true, "Merged #42"),
                        new BulkResult.Outcome(GH_LUNA, 43, false, "Blocked by branch protection"))));

        assertEquals(List.of(43), marked(model));
        assertEquals(List.of(43), rowNumbers(model));
        assertTrue(model.state().dashboard().bulk().running().isEmpty());
        Note note = model.state().dashboard().bulk().note().orElseThrow();
        assertFalse(note.ok());
        assertEquals(
                "1 of 2 pull requests merged. Not done: octocat/gh-luna #43: Blocked by branch protection",
                note.text());
        // GitHub's search lags behind the merge: reading it now would bring #42 back
        assertEquals(Effect.NONE, after);
    }

    @Test
    void aMergeFromTheRepositoryTabLeavesTheDashboardToo() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.OPEN);
        // Tab leaves the pull request for its repository's pull requests tab
        model.update(Command.NEXT_TAB);
        model.onPulls(
                model.state().open().listsId(),
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));
        model.update(Command.HOME);
        model.update(Command.MERGE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        model.onBulkDone(new BulkResult(
                run, PullOperation.MERGE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Merged #42"))));

        assertEquals(List.of(43), rowNumbers(model));
    }

    @Test
    void anApprovedPullRequestIsUnmarkedAndTheNoteSaysSo() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        model.onBulkDone(new BulkResult(
                run, PullOperation.APPROVE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Approved #42"))));

        assertEquals(List.of(), marked(model));
        Note note = model.state().dashboard().bulk().note().orElseThrow();
        assertTrue(note.ok());
        assertEquals("1 of 1 pull requests approved.", note.text());
    }

    @Test
    void leavingTheDashboardDropsTheSummaryOfAFinishedChange() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();
        model.onBulkDone(new BulkResult(
                run, PullOperation.APPROVE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Approved #42"))));
        assertTrue(model.state().dashboard().bulk().note().isPresent());

        model.update(Command.SHOW_INBOX);
        model.update(Command.SHOW_DASHBOARD);

        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertTrue(model.state().dashboard().bulk().note().isEmpty());
        String frame = Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 100, 30), 100, 30));
        assertFalse(frame.contains("approved"), frame);
    }

    @Test
    void aChangeStillRunningWhenTheDashboardIsLeftReportsOnReturn() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        model.update(Command.SHOW_INBOX);
        model.update(Command.SHOW_DASHBOARD);
        assertTrue(model.state().dashboard().bulk().running().isPresent(), "still running on return");

        model.update(Command.SHOW_INBOX);
        model.onBulkDone(new BulkResult(
                run, PullOperation.APPROVE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Approved #42"))));
        model.update(Command.SHOW_DASHBOARD);

        assertEquals(
                "1 of 1 pull requests approved.",
                model.state().dashboard().bulk().note().orElseThrow().text());
    }

    @Test
    void aPullRequestMarkedWhileTheChangeRunsStaysMarked() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();
        selectPull(model, 43);
        model.update(Command.MARK);

        model.onBulkDone(new BulkResult(
                run, PullOperation.APPROVE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Approved #42"))));

        assertEquals(List.of(43), marked(model));
    }

    @Test
    void marksSurviveAReloadOfTheSearches() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);

        long reload =
                find(model.update(Command.REFRESH), Effect.LoadDashboard.class).requestId();
        model.onDashboard(reload, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42))));

        assertEquals(List.of(42), marked(model));
    }

    @Test
    void aMarkedPullRequestTheListsNoLongerShowIsUnmarkedOnceEveryListIsIn() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        long reload =
                find(model.update(Command.REFRESH), Effect.LoadDashboard.class).requestId();
        model.onDashboard(reload, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42))));

        assertEquals(
                List.of(42), marked(model), "the other lists still hold their loaded items, so the check runs now");
    }

    @Test
    void aPullRequestMergedFromItsScreenLeavesTheDashboard() {
        AppModel model = dashboard();
        selectPull(model, 42);
        long pull = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(pull, PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.MERGE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.MERGE, 42, true, "Merged #42"));

        assertEquals(List.of(43), rowNumbers(model));
    }

    @Test
    void enterOnAnUnproposedDashboardStillOpensThePullRequest() {
        AppModel model = dashboard();
        selectPull(model, 42);
        model.update(Command.MARK);

        Effect effect = model.update(Command.OPEN);

        assertEquals(42, find(effect, Effect.LoadPull.class).number());
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void enterOnAFilteredDashboardEndsTheSearch() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        model.update(new Action.Type('4'));
        assertTrue(model.state().filtering());

        model.update(Command.OPEN);

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertFalse(model.state().filtering());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertFalse(model.state().filtering());
    }

    @Test
    void leavingATileWhileTypingEndsItsSearch() {
        AppModel model = dashboard();
        model.update(Command.START_FILTER);
        model.update(new Action.Type('4'));
        // Paging while typing moves the focus to the issues tile; Enter opens the issue
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());

        model.update(Command.PAGE_UP);
        model.update(Command.PAGE_UP);

        assertEquals(Dashboard.Group.MINE, model.state().dashboard().focus());
        assertFalse(model.state().filtering());
        assertEquals("4", model.state().dashboard().filter(Dashboard.Group.MINE).keyword());
    }

    @Test
    void underTheHelpNoKeyProposesOrConfirms() {
        AppModel model = dashboard();
        model.update(Command.TOGGLE_HELP);
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertTrue(model.state().helpVisible());
    }

    @Test
    void aMergeFromTheDashboardLeavesTheListsOfTheRepositoryKeptOpen() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onPulls(
                model.state().open().listsId(),
                new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42), WorkNavigationTest.pull(GH_LUNA, 43))));
        long id = find(model.update(Command.SHOW_DASHBOARD), Effect.LoadDashboard.class)
                .requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42))));
        model.update(Command.MERGE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        Effect after = model.onBulkDone(new BulkResult(
                run, PullOperation.MERGE, List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Merged #42"))));

        assertEquals(
                List.of(43),
                model.state().open().work().pulls().allRows().stream()
                        .map(item -> item.number())
                        .toList());
        Effects.find(after, Effect.LoadWork.class);
    }
}
