package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The repository's stars on the overview's GitHub tile, and {@code *}, which stars or unstars it once confirmed. */
class StarsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    /** The overview of a clone, with the facts read and the stars not yet. */
    private static AppModel overview() {
        return CloneFixtures.insideAClone(CloneFixtures.clean());
    }

    /** The overview once GitHub said how many stars the repository has and whether the user gave one. */
    private static AppModel read(int count, boolean starred) {
        AppModel model = overview();
        model.onRepoLicenceAndWatch(
                model.state().open().requestId(),
                new RepoInfoClient.LicenceAndWatch(
                        Optional.empty(),
                        Optional.of(Subscription.UNSUBSCRIBED),
                        Optional.of(new RepoInfo.Stars(count, starred))));
        return model;
    }

    private static RepoInfo.Details details(AppModel model) {
        return assertInstanceOf(
                RepoInfo.Details.class, model.state().open().info().orElseThrow());
    }

    private static String frame(AppModel model, int width) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, 24), width, 24));
    }

    private static boolean hinted(AppModel model, String label) {
        return AppView.hintsFor(model.state()).contains(new KeyMap.Hint("*", label));
    }

    @Test
    void theTileShowsTheStarsAndWhetherYouStarredIt() throws IOException {
        AppModel model = read(41_234, true);
        assertTrue(frame(model, 80).contains("Stars     ★ 41.2k, starred by you"), frame(model, 80));
        ScreensGoldenTest.assertGolden("overview-starred-120x24.txt", model, 120, 24);

        AppModel other = read(950, false);
        assertTrue(frame(other, 80).contains("Stars     ★ 950 "), frame(other, 80));
        assertFalse(frame(other, 80).contains("starred by you"), frame(other, 80));
    }

    @Test
    void theStarsLineWaitsForGitHub() {
        assertFalse(frame(overview(), 80).contains("Stars "), frame(overview(), 80));
    }

    @Test
    void starIsOfferedOnlyOnceGitHubSaidWhetherYouStarredIt() {
        AppModel model = overview();
        assertFalse(hinted(model, "star") || hinted(model, "unstar"));
        assertEquals(Effect.NONE, model.update(Command.STAR));
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(model.state().open().note().orElseThrow().text().contains("whether you starred"));
    }

    @Test
    void starWaitsForEnterThenCountsTheNewStarWithoutReadingAgain() {
        AppModel model = read(41, false);
        assertTrue(hinted(model, "star"));

        assertEquals(Effect.NONE, model.update(Command.STAR));
        assertEquals(Optional.of(RepoOperation.STAR), model.state().open().proposed());
        assertTrue(frame(model, 120).contains("Star octocat/gh-luna on GitHub?"), frame(model, 120));

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.STAR, run.operation());
        Effect next = model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.STAR, true, "Starred octocat/gh-luna", Optional.empty()));

        assertEquals(Effect.NONE, next, "a star changes nothing else to read");
        assertEquals(Optional.of(new RepoInfo.Stars(42, true)), details(model).stars());
        assertTrue(hinted(model, "unstar"));
        assertEquals(
                "Starred octocat/gh-luna",
                model.state().open().note().orElseThrow().text());
    }

    @Test
    void starOnAStarredRepositoryProposesToUnstarIt() {
        AppModel model = read(42, true);
        model.update(Command.STAR);
        assertEquals(Optional.of(RepoOperation.UNSTAR), model.state().open().proposed());

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.UNSTAR, true, "Unstarred octocat/gh-luna", Optional.empty()));
        assertEquals(Optional.of(new RepoInfo.Stars(41, false)), details(model).stars());
    }

    @Test
    void escCancelsTheProposalAndARefusalLeavesTheStarsAlone() {
        AppModel model = read(41, false);
        model.update(Command.STAR);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().proposed().isEmpty());

        model.update(Command.STAR);
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.STAR, false, "Star failed: refused", Optional.empty()));
        assertEquals(Optional.of(new RepoInfo.Stars(41, false)), details(model).stars());
    }

    @Test
    void aRefreshKeepsTheStarsUntilTheyAreReadAgain() {
        AppModel model = read(41, true);
        model.update(Command.REFRESH);
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        assertEquals(Optional.of(new RepoInfo.Stars(41, true)), details(model).stars());

        model.onRepoLicenceAndWatch(
                id,
                new RepoInfoClient.LicenceAndWatch(
                        Optional.empty(),
                        Optional.of(Subscription.UNSUBSCRIBED),
                        Optional.of(new RepoInfo.Stars(50, false))));
        assertEquals(Optional.of(new RepoInfo.Stars(50, false)), details(model).stars());
    }

    @Test
    void starDoesNothingOffTheOverview() {
        AppModel model = read(41, false);
        model.update(Command.TAB_PULLS);
        assertEquals(Effect.NONE, model.update(Command.STAR));
        assertTrue(model.state().open().proposed().isEmpty());
    }
}
