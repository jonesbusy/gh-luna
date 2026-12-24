package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.tui.event.MouseButton;
import dev.tamboui.tui.event.MouseEvent;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.RepoPlan.Offer;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The repository's details in the overview's GitHub tile: its description, licence and website,
 * and how the user watches it at the tile's top right, read with the other facts and again on each refresh.
 */
class RepositoryDetailsTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final String DESCRIPTION =
            "A read-only terminal UI for GitHub pull requests and issues, built with Quarkus, picocli and TamboUI";

    private static RepoInfo.Details described() {
        return new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main")
                .withAbout(Optional.of(DESCRIPTION), Optional.of("gh-luna.example.org"));
    }

    /** The overview of a clone, with the facts read and nothing else yet. */
    private static AppModel overview() {
        return CloneFixtures.insideAClone(CloneFixtures.clean(), described());
    }

    /** The overview with the topics, the licence and the watch state read too. */
    private static AppModel read(Subscription watching) {
        AppModel model = overview();
        long id = model.state().open().requestId();
        CloneFixtures.answerTopics(model, List.of("java", "tui"));
        model.onRepoLicenceAndWatch(
                id, new RepoInfoClient.LicenceAndWatch(Optional.of("MIT License"), Optional.of(watching)));
        return model;
    }

    @Test
    void aNullWatchStateKeepsTheStarsAndTheLicenceAndCanStillBeStarred() {
        AppModel model = overview();
        long id = model.state().open().requestId();
        model.onRepoLicenceAndWatch(
                id,
                new RepoInfoClient.LicenceAndWatch(
                        Optional.of("Apache License 2.0"),
                        Optional.empty(),
                        Optional.of(new RepoInfo.Stars(16060, true))));
        assertEquals(RepoInfo.Watching.UNKNOWN, details(model).watching());
        assertEquals(Optional.of("Apache License 2.0"), details(model).licence());
        assertEquals(
                Optional.of(new RepoInfo.Stars(16060, true)), details(model).stars());
        assertTrue(frame(model, 80).contains("watch unknown"), frame(model, 80));
        assertEquals(
                Optional.of(RepoOperation.UNSTAR),
                RepoPlan.starOffer(model.state().open()).map(Offer::operation));
        assertEquals(Optional.empty(), RepoPlan.starRefusal(model.state().open(), RepoOperation.UNSTAR));
    }

    @Test
    void aStarsReadThatFailsSaysSoInsteadOfAsking() {
        AppModel model = overview();
        assertEquals(
                Optional.of("Still asking GitHub whether you starred octocat/gh-luna"),
                RepoPlan.starRefusal(model.state().open(), RepoOperation.STAR));
        model.onRepoLicenceAndWatchFailed(model.state().open().requestId());
        assertEquals(
                Optional.of("GitHub did not say whether you starred octocat/gh-luna: r reads it again"),
                RepoPlan.starRefusal(model.state().open(), RepoOperation.STAR));
        assertEquals(RepoInfo.Watching.UNKNOWN, details(model).watching());
    }

    @Test
    void aWatchStateReadByThePopupIsNotUndoneByAFailedRead() {
        AppModel model = read(Subscription.SUBSCRIBED);
        model.onRepoLicenceAndWatchFailed(model.state().open().requestId());
        assertEquals(
                RepoInfo.Watching.of(Subscription.SUBSCRIBED), details(model).watching());
    }

    private static RepoInfo.Details details(AppModel model) {
        return assertInstanceOf(
                RepoInfo.Details.class, model.state().open().info().orElseThrow());
    }

    private static String frame(AppModel model, int width) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, 24), width, 24));
    }

    @Test
    void theOverviewShowsTheDetailsOnceRead() throws IOException {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        ScreensGoldenTest.assertGolden("overview-details-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("overview-details-120x24.txt", model, 120, 24);
    }

    @Test
    void theOpenCountsAreLeftToTheTabs() {
        String frame = frame(read(Subscription.UNSUBSCRIBED), 80);
        assertFalse(frame.contains("Open "), frame);
        assertTrue(frame.contains("Pulls 1"), frame);
    }

    @Test
    void theWatchStateSaysItIsAskedUntilGitHubAnswers() {
        AppModel model = overview();
        assertTrue(frame(model, 80).contains("watch asking GitHub"), frame(model, 80));

        model.onRepoLicenceAndWatch(
                model.state().open().requestId(),
                new RepoInfoClient.LicenceAndWatch(Optional.empty(), Optional.of(Subscription.SUBSCRIBED)));
        assertTrue(frame(model, 80).contains("watch All Activity"), frame(model, 80));
    }

    @Test
    void aWatchStateGitHubCouldNotGiveIsUnknownNotAskedForever() {
        AppModel model = overview();
        model.onRepoLicenceAndWatchFailed(model.state().open().requestId());
        assertTrue(frame(model, 80).contains("watch unknown"), frame(model, 80));
    }

    @Test
    void anAnswerOfAnEarlierReadIsDropped() {
        AppModel model = overview();
        model.onRepoLicenceAndWatch(
                model.state().open().requestId() + 100,
                new RepoInfoClient.LicenceAndWatch(Optional.of("Stale"), Optional.of(Subscription.IGNORED)));
        assertEquals(RepoInfo.Watching.ASKING, details(model).watching());
        assertEquals(Optional.empty(), details(model).licence());
    }

    @Test
    void aRefreshAsksTheWatchStateAgainAndKeepsTheLicenceUntilRead() {
        AppModel model = read(Subscription.IGNORED);

        model.update(Command.REFRESH);
        assertEquals(RepoInfo.Watching.ASKING, details(model).watching(), "the old state is not shown as current");
        assertEquals(Optional.of("MIT License"), details(model).licence());

        long id = model.state().open().requestId();
        model.onRepoInfo(id, described());
        assertEquals(Optional.of("MIT License"), details(model).licence(), "kept until the licence is read again");
        assertEquals(RepoInfo.Watching.ASKING, details(model).watching());

        model.onRepoLicenceAndWatch(
                id, new RepoInfoClient.LicenceAndWatch(Optional.empty(), Optional.of(Subscription.SUBSCRIBED)));
        assertEquals(Optional.empty(), details(model).licence(), "a licence removed on GitHub goes");
        assertEquals(
                RepoInfo.Watching.of(Subscription.SUBSCRIBED), details(model).watching());
    }

    @Test
    void theWatchPopupsReadAndChangeUpdateTheField() {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.onWatching(load.requestId(), Optional.of(Subscription.IGNORED));
        assertEquals(RepoInfo.Watching.of(Subscription.IGNORED), details(model).watching());

        model.update(Command.MOVE_UP);
        model.update(Command.OPEN);
        Effect.Watch watch = assertInstanceOf(Effect.Watch.class, model.update(Command.OPEN));
        model.onWatched(watch.requestId(), watch.state(), "Watching all activity in octocat/gh-luna");
        assertEquals(RepoInfo.Watching.of(watch.state()), details(model).watching());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(frame(model, 80).contains("watch " + watch.state().watchLabel()), frame(model, 80));
    }

    @Test
    void aWatchPopupClosedBeforeItsAnswerLeavesTheFieldAlone() {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.update(Command.CLOSE_OVERLAY);
        model.onWatching(load.requestId(), Optional.of(Subscription.IGNORED));
        assertEquals(
                RepoInfo.Watching.of(Subscription.UNSUBSCRIBED), details(model).watching());
    }

    @Test
    void oOnTheOverviewOpensTheRepositoryOnGitHubAndAClickOpensTheWebsite() {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        assertEquals(new Effect.OpenUrl("https://github.com/octocat/gh-luna"), model.update(Command.OPEN_BROWSER));
        assertTrue(AppView.hintsFor(model.state(), 120).contains(new KeyMap.Hint("o", "browser")));
        assertEquals(new Action.OpenLink("https://gh-luna.example.org"), clickOn(model, "gh-luna.example.org", 120));
    }

    @Test
    void withoutAWebsiteOStillOpensTheRepositoryAndNoLineIsAdded() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(new Effect.OpenUrl("https://github.com/octocat/gh-luna"), model.update(Command.OPEN_BROWSER));
        String frame = frame(model, 80);
        assertFalse(frame.contains("Website"), frame);
        assertFalse(frame.contains("Licence"), frame);
    }

    @Test
    void onlyAWebLinkIsClickable() {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.clean(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main")
                        .withAbout(Optional.empty(), Optional.of("file:///etc/passwd")));
        assertEquals(Optional.empty(), RepoPlan.website(model.state().open()));
        assertFalse(clickOn(model, "file:///etc/passwd", 120) instanceof Action.OpenLink);
    }

    private static Action clickOn(AppModel model, String text, int width) {
        Buffer buffer = Frames.render(VIEW.render(model.state(), width, 24), width, 24);
        String[] rows = Frames.toPlainText(buffer).split("\n");
        for (int y = 0; y < rows.length; y++) {
            int x = rows[y].indexOf(text);
            if (x >= 0) {
                return MouseMap.actionFor(MouseEvent.press(MouseButton.LEFT, x, y), buffer, false);
            }
        }
        throw new AssertionError("\"" + text + "\" is not on screen");
    }

    @Test
    void aLongDescriptionIsCutAfterThreeRows() {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.clean(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main")
                        .withAbout(Optional.of("word ".repeat(100)), Optional.empty()));
        List<String> rows = AppView.descriptionRows(model.state().open(), 40);
        assertEquals(3, rows.size());
        assertTrue(rows.getLast().endsWith("…"), rows.getLast());
    }
}
