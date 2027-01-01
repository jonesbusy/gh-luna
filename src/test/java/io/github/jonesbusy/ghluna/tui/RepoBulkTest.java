package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Marking and bulk-changing pull requests in a repository's pull requests tab. */
class RepoBulkTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    private static AppModel pulls() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(43))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        return model;
    }

    private static void selectPull(AppModel model, int number) {
        model.update(Command.HOME);
        int index = model.state().open().work().pulls().rows().indexOf(PullFixtures.item(number));
        for (int step = 0; step < index; step++) {
            model.update(Command.MOVE_DOWN);
        }
    }

    private static List<Integer> marked(AppModel model) {
        return model.state().open().work().bulk().marked().stream()
                .map(WorkItem::number)
                .toList();
    }

    @Test
    void spaceMarksAPullRequestAndASecondPressUnmarksIt() {
        AppModel model = pulls();
        selectPull(model, 42);

        model.update(Command.MARK);
        assertEquals(List.of(42), marked(model));

        model.update(Command.MARK);
        assertEquals(List.of(), marked(model));
    }

    @Test
    void aMarkedPullRequestCarriesAnAsteriskOnItsRow() {
        AppModel model = pulls();
        selectPull(model, 42);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("› ● #42"));

        model.update(Command.MARK);

        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("*● #42"));
    }

    @Test
    void approveAndMergeWithNothingMarkedProposeThePullRequestUnderTheCursor() {
        AppModel model = pulls();
        selectPull(model, 43);

        model.update(Command.APPROVE);
        Dashboard.Bulk.Proposal approve =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.APPROVE, approve.operation());
        assertEquals(List.of(43), approve.items().stream().map(WorkItem::number).toList());

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.MERGE);
        Dashboard.Bulk.Proposal merge =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.MERGE, merge.operation());
        assertEquals(List.of(43), merge.items().stream().map(WorkItem::number).toList());
    }

    @Test
    void approveProposesThenEnterRunsEveryMarkedPullRequest() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        model.update(Command.APPROVE);
        assertEquals(
                Optional.of(PullOperation.APPROVE),
                model.state().open().work().bulk().proposed().map(Dashboard.Bulk.Proposal::operation));

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.APPROVE, run.operation());
        assertEquals(List.of(42, 43), run.items().stream().map(WorkItem::number).toList());
        assertEquals(
                2, model.state().open().work().bulk().running().orElseThrow().count());
    }

    @Test
    void aPullRequestScreenWaitsForTheRepositoryBulkToFinish() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MERGE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        long pull = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(pull, PullFixtures.detail(PullFixtures.clean()));

        assertEquals(Effect.NONE, model.update(Command.MERGE));
        PullScreen screen = model.state().open().work().pull().orElseThrow();
        assertTrue(screen.popup().isEmpty(), "no merge popup while the bulk runs");
        assertEquals(
                "Wait for the running operation to finish",
                screen.note().orElseThrow().text());

        model.update(Command.APPROVE);
        assertTrue(model.state().open().work().pull().orElseThrow().proposed().isEmpty());

        model.onBulkDone(new BulkResult(run.requestId(), PullOperation.MERGE, List.of()));
        model.update(Command.APPROVE);
        assertEquals(
                Optional.of(PullOperation.APPROVE),
                model.state().open().work().pull().orElseThrow().proposed());
    }

    @Test
    void escCancelsTheProposalThenDropsTheMarks() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.MERGE);

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().bulk().proposed().isEmpty());
        assertEquals(List.of(42), marked(model));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().bulk().marked().isEmpty());
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void changingTheMarksDropsTheProposalThatNamedThem() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.APPROVE);

        selectPull(model, 43);
        model.update(Command.MARK);

        assertTrue(model.state().open().work().bulk().proposed().isEmpty());
        assertEquals(List.of(42, 43), marked(model));
    }

    @Test
    void assignAndUnassignProposeOnMarkedPullRequests() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        model.update(Command.ASSIGN);
        Dashboard.Bulk.Proposal assigned =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.ASSIGN, assigned.operation());
        assertEquals(
                List.of(42, 43), assigned.items().stream().map(WorkItem::number).toList());

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.UPDATE);
        Dashboard.Bulk.Proposal unassigned =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.UNASSIGN, unassigned.operation());
        assertEquals(
                List.of(42, 43),
                unassigned.items().stream().map(WorkItem::number).toList());
    }

    @Test
    void mergeRemovesSuccessfulPullRequestsAndKeepsFailedMarks() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        model.update(Command.MERGE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.MERGE,
                List.of(
                        new BulkResult.Outcome(GH_LUNA, 42, true, "Merged #42"),
                        new BulkResult.Outcome(GH_LUNA, 43, false, "Merge failed: blocked"))));

        assertEquals(
                List.of(43),
                model.state().open().work().pulls().rows().stream()
                        .map(WorkItem::number)
                        .toList());
        assertEquals(List.of(43), marked(model));
        assertEquals(
                "1 of 2 pull requests merged. Not done: octocat/gh-luna #43: Merge failed: blocked",
                model.state().open().work().bulk().note().orElseThrow().text());
    }

    @Test
    void anAssignmentUnmarksThePullRequestAndReportsTheOutcome() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);

        model.update(Command.ASSIGN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.ASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Assigned #42"))));

        assertEquals(List.of(), marked(model));
        assertEquals(
                "1 of 1 items assigned to you.",
                model.state().open().work().bulk().note().orElseThrow().text());
    }

    /** Marks 42 and 43, then gives them the label {@code ui}; 43 fails when {@code secondOk} is false. */
    private static AppModel labelled(boolean secondOk) {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);
        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        model.onLabels(load.requestId(), List.of("ui"), Map.of());
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RELABEL, run.operation());
        assertEquals(List.of(42, 43), marked(model), "the marks stay until the answer");
        model.onBulkDone(
                new BulkResult(
                        run.requestId(),
                        PullOperation.RELABEL,
                        List.of(
                                new BulkResult.Outcome(GH_LUNA, 42, true, "Changed the labels of #42"),
                                new BulkResult.Outcome(GH_LUNA, 43, secondOk, "Not Found"))),
                run.labels());
        return model;
    }

    private static boolean escGoesBack(AppModel model) {
        return new AppView(Theme.MONO, "1.2.3", TestClock.FIXED)
                .hintsFor(model.state()).stream()
                        .anyMatch(
                                hint -> hint.key().equals("esc") && hint.label().startsWith("back to "));
    }

    @Test
    void labelledPullRequestsAreUnmarkedAndEscLeavesTheRepositoryAtOnce() {
        AppModel model = labelled(true);

        assertEquals(List.of(), marked(model));
        assertTrue(model.state().open().work().bulk().note().orElseThrow().ok(), "the summary shows");
        assertTrue(escGoesBack(model));

        model.update(Command.CLOSE_OVERLAY);
        assertNotEquals(Screen.REPOSITORY, model.state().screen());
        assertTrue(model.state().open().work().bulk().note().isEmpty(), "the summary goes with the tab");
    }

    @Test
    void aPullRequestWhoseLabelsFailedStaysMarkedAndEscClearsItFirst() {
        AppModel model = labelled(false);

        assertEquals(List.of(43), marked(model));
        assertFalse(escGoesBack(model));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(List.of(), marked(model));
        model.update(Command.CLOSE_OVERLAY);
        assertNotEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void movingNeverConfirmsTheProposedBulkChange() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        model.update(Command.MERGE);
        assertTrue(model.state().open().work().bulk().proposed().isPresent());

        Effect effect = model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, effect);
        assertTrue(model.state().open().work().bulk().proposed().isPresent());
        assertTrue(model.state().open().work().bulk().running().isEmpty());
    }

    @Test
    void aMarkedPullRequestGitHubNoLongerListsIsUnmarked() {
        AppModel model = pulls();
        selectPull(model, 42);
        model.update(Command.MARK);
        selectPull(model, 43);
        model.update(Command.MARK);

        model.update(Command.REFRESH);
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(43))));
        assertEquals(List.of(42, 43), marked(model), "the issues are still on their way");
        model.onIssues(id, new Items.Ready(List.of()));
        model.onWorkDone(id);

        assertEquals(List.of(43), marked(model));
    }

    @Test
    void xWithNothingMarkedClosesThePullRequestUnderTheCursor() {
        AppModel model = pulls();
        selectPull(model, 43);

        model.update(Command.CLOSE);

        Dashboard.Bulk.Proposal proposal =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.CLOSE, proposal.operation());
        assertEquals(
                List.of(43), proposal.items().stream().map(WorkItem::number).toList());
    }
}
