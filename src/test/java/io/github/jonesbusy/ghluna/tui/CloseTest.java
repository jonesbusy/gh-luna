package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Closing a pull request without merging it: from its screen, and in bulk from the dashboard. */
class CloseTest {

    @Test
    void xProposesACloseOnThePullRequestThenEnterRunsIt() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        model.update(Command.CLOSE);
        assertEquals(
                Optional.of(PullOperation.CLOSE),
                model.state().open().work().pull().orElseThrow().proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE, run.operation());
        assertEquals(42, run.number());
    }

    @Test
    void aDraftCanBeClosedButAMergedPullRequestIsRevertedInstead() {
        AppModel draft = PullFixtures.openPull(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, true, Optional.of(true), "draft", false)));
        draft.update(Command.CLOSE);
        assertTrue(draft.state().open().work().pull().orElseThrow().proposed().isPresent());

        AppModel merged = PullFixtures.openPull(PullFixtures.detail(
                PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)));
        merged.update(Command.CLOSE);
        assertEquals(
                Optional.of(PullOperation.REVERT),
                merged.state().open().work().pull().orElseThrow().proposed());
        assertEquals(
                Optional.of("#42 is already merged"),
                PullPlan.refusal(
                        Optional.of(merged.state()
                                .open()
                                .work()
                                .pull()
                                .orElseThrow()
                                .detail()
                                .orElseThrow()),
                        PullOperation.CLOSE));
    }

    @Test
    void theQuestionNamesTheCloseAndSaysItIsNotAMerge() {
        assertEquals(
                "Close #42 without merging it?",
                PullPlan.question(PullFixtures.detail(PullFixtures.clean()), PullOperation.CLOSE));
    }

    @Test
    void xOnTheDashboardProposesACloseOfTheMarkedPullRequests() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.Batch) model.start())
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onDashboard(
                id, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(PullFixtures.GH_LUNA, 42))));
        model.update(Command.MARK);

        model.update(Command.CLOSE);
        assertEquals(
                Optional.of(PullOperation.CLOSE),
                model.state().dashboard().bulk().proposed().map(Dashboard.Bulk.Proposal::operation));

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE, run.operation());
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertTrue(model.state().dashboard().bulk().running().isPresent());
    }

    @Test
    void aClosedPullRequestLeavesTheDashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.Batch) model.start())
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onDashboard(
                id, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(PullFixtures.GH_LUNA, 42))));
        model.update(Command.MARK);
        model.update(Command.CLOSE);
        long run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN))
                .requestId();

        model.onBulkDone(new BulkResult(
                run,
                PullOperation.CLOSE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Closed #42"))));

        assertTrue(model.state().dashboard().rows(Dashboard.Group.MINE).isEmpty());
        assertTrue(model.state().dashboard().bulk().marked().isEmpty());
    }
}
