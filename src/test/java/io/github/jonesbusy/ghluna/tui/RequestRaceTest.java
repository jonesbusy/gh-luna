package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Answers that arrive after the user moved on: each kind of request keeps its own id, so none drops another. */
class RequestRaceTest {

    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        return flat(effect)
                .filter(type::isInstance)
                .map(type::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + type.getSimpleName() + " in " + effect));
    }

    private static java.util.stream.Stream<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream().flatMap(RequestRaceTest::flat)
                : java.util.stream.Stream.of(effect);
    }

    @Test
    void aChangeConfirmedWhileTheRepositoryLoadsKeepsItsAnswers() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        long load = find(model.start(), Effect.LoadRepo.class).requestId();
        model.onPulls(load, new Items.Ready(List.of(PullFixtures.item(42))));
        model.update(Command.TAB_PULLS);
        long pull = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(pull, PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.APPROVE);
        assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        RepoInfo info = new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main");
        model.onRepoInfo(load, info);
        model.onIssues(load, new Items.Ready(List.of(IssueFixtures.item())));
        model.onRepoDone(load);
        model.onWorkDone(load);

        assertEquals(Optional.of(info), model.state().open().info());
        assertInstanceOf(Items.Ready.class, model.state().open().work().issues().items());
        assertFalse(model.state().open().progress().busy());
    }

    @Test
    void escFromTheFirstRepositoryLoadsTheDashboardOnce() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();

        long id = assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.CLOSE_OVERLAY))
                .requestId();
        assertEquals(Screen.DASHBOARD, model.state().screen());
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(PullFixtures.item(42))));
        assertInstanceOf(Items.Ready.class, model.state().dashboard().items(Dashboard.Group.MINE));

        assertEquals(Effect.NONE, model.update(Command.SHOW_DASHBOARD));
    }

    @Test
    void theDashboardTakesOnlyTheDecisionsReadAfterItsRows() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.CLOSE_OVERLAY))
                .requestId();
        Dashboard.Group mine = Dashboard.Group.MINE;
        model.onDashboard(id, mine, new Items.Ready(List.of(PullFixtures.item(41), PullFixtures.item(42))));
        model.update(Command.MOVE_DOWN);

        // 43 left the dashboard since the search: its decision does not bring it back
        List<WorkItem> read = List.of(
                PullFixtures.item(43).withReview(ReviewDecision.APPROVED),
                PullFixtures.item(42).withReview(ReviewDecision.CHANGES_REQUESTED),
                PullFixtures.item(41));
        model.onDashboardDecisions(id - 1, read);
        assertEquals(
                ReviewDecision.UNKNOWN,
                model.state().dashboard().allRows(mine).get(1).review(),
                "the decisions of an earlier load are dropped");
        model.onDashboardDecisions(id, read);

        Dashboard dashboard = model.state().dashboard();
        assertEquals(
                List.of(PullFixtures.item(41), PullFixtures.item(42).withReview(ReviewDecision.CHANGES_REQUESTED)),
                dashboard.allRows(mine));
        assertEquals(42, dashboard.selected().orElseThrow().item().number());
    }

    @Test
    void listingClosedPullRequestsWhileTheRepositoryLoadsKeepsTheDetails() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        long load = find(model.start(), Effect.LoadRepo.class).requestId();
        model.update(Command.TAB_PULLS);
        long lists = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE))
                .requestId();

        RepoInfo info = new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main");
        model.onRepoInfo(load, info);
        model.onRepoDone(load);
        model.onPulls(load, new Items.Ready(List.of(PullFixtures.item(41))));
        model.onWorkDone(load);
        assertEquals(Optional.of(info), model.state().open().info());
        assertTrue(model.state().open().progress().busy(), "the closed pull requests are still on their way");

        model.onPulls(lists, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onWorkDone(lists);
        assertEquals(
                List.of(PullFixtures.item(42)),
                ((Items.Ready) model.state().open().work().pulls().items()).items());
        assertFalse(model.state().open().progress().busy());
    }

    @Test
    void aSlowAnswerFromAnEarlierOpeningOfTheSamePullRequestIsDropped() {
        AppModel model = PullFixtures.openingPull(PullFixtures.clean());
        model.update(Command.CLOSE_OVERLAY);
        long second = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullHead(second - 1, PullFixtures.clean());
        assertTrue(model.state().open().work().pull().orElseThrow().head().isEmpty());
        model.onPullHead(second, PullFixtures.clean());
        assertTrue(model.state().open().work().pull().orElseThrow().head().isPresent());
    }

    @Test
    void aDashboardBulkChangeFinishesEvenWhenARepositoryIsOpenMeanwhile() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = find(model.start(), Effect.LoadDashboard.class).requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        model.update(Command.ASSIGN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.ASSIGN,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Assigned #42"))));

        assertTrue(model.state().dashboard().bulk().running().isEmpty());
        assertTrue(model.state().dashboard().contains(Dashboard.Group.ASSIGNED, PullFixtures.item(42)));
    }

    @Test
    void aRepositoryBulkChangeFinishesEvenAfterGoingHome() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        model.update(Command.MARK);
        model.update(Command.APPROVE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        for (int presses = 0; presses < 5 && model.state().screen() != Screen.DASHBOARD; presses++) {
            model.update(Command.CLOSE_OVERLAY);
        }
        assertEquals(Screen.DASHBOARD, model.state().screen());
        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.APPROVE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Approved #42"))));

        assertTrue(model.state().open().work().bulk().running().isEmpty());
    }
}
