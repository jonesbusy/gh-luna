package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The status bar says whether a read is running or done, and r does not start a second one meanwhile. */
class RefreshFeedbackTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static String statusBar(AppModel model, int width) {
        String[] lines = Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, 24), width, 24))
                .split("\n");
        return lines[lines.length - 1];
    }

    private static AppModel dashboard() {
        return new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
    }

    private static long dashboardRequest(Effect effect) {
        return ((Effect.Batch) effect)
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(load -> ((Effect.LoadDashboard) load).requestId())
                        .findFirst()
                        .orElseThrow();
    }

    private static void answer(AppModel model, long id) {
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(id, group, new Items.Ready(List.of(WorkNavigationTest.pull(GH_LUNA, 42))));
            model.onDashboardDone(id, group);
        }
    }

    @Test
    void theDashboardSaysLoadingThenTheTimeItWasUpdated() {
        AppModel model = dashboard();
        long id = dashboardRequest(model.start());
        assertTrue(statusBar(model, 80).endsWith("⋯ loading"), statusBar(model, 80));

        answer(model, id);

        assertTrue(statusBar(model, 80).endsWith("✓ 13:00"), statusBar(model, 80));
    }

    @Test
    void rShowsRefreshingAndIsIgnoredUntilTheReadIsDone() {
        AppModel model = dashboard();
        answer(model, dashboardRequest(model.start()));

        long id = assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.REFRESH))
                .requestId();
        assertTrue(statusBar(model, 80).endsWith("⋯ refreshing"), statusBar(model, 80));
        assertEquals(Effect.NONE, model.update(Command.REFRESH), "a second r while the first runs asks for nothing");

        // A saved copy answers first: the read is not done until the loader says so
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        assertTrue(statusBar(model, 80).endsWith("⋯ refreshing"), statusBar(model, 80));

        answer(model, id);
        assertTrue(statusBar(model, 80).endsWith("✓ 13:00"), statusBar(model, 80));
        assertInstanceOf(Effect.LoadDashboard.class, model.update(Command.REFRESH));
    }

    @Test
    void aReadGitHubCouldNotAnswerSaysNotUpdated() {
        AppModel model = dashboard();
        long id = dashboardRequest(model.start());
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(id, group, new Items.Failed("HTTP 502"));
            model.onDashboardDone(id, group);
        }

        assertTrue(statusBar(model, 80).endsWith("✗ not updated"), statusBar(model, 80));
        assertTrue(statusBar(model, 60).endsWith("✗"), statusBar(model, 60));
    }

    @Test
    void aPullRequestSaysRefreshingUntilEveryPartIsBack() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertTrue(statusBar(model, 80).endsWith("✓ 13:00"), statusBar(model, 80));

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        assertTrue(statusBar(model, 80).endsWith("⋯ refreshing"), statusBar(model, 80));
        assertEquals(Effect.NONE, model.update(Command.REFRESH));

        model.onPullDetail(load.requestId(), PullFixtures.detail(PullFixtures.clean()));
        assertTrue(statusBar(model, 80).endsWith("✓ 13:00"), statusBar(model, 80));
    }

    @Test
    void aRepositoryRefreshWaitsForItsDetailsAndItsLists() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoDone(id);
        assertEquals(Effect.NONE, model.update(Command.REFRESH), "the lists are still on their way");

        model.onWorkDone(id);
        assertTrue(statusBar(model, 80).endsWith("✓ 13:00"), statusBar(model, 80));
        assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
    }
}
