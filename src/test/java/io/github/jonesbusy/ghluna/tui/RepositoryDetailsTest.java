package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The repository's details on the overview: its description over the facts, its licence and website in GitHub's tile,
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
        model.onRepoTopics(id, List.of("java", "tui"));
        model.onRepoLicenceAndWatch(id, new RepoInfoClient.LicenceAndWatch(Optional.of("MIT License"), watching));
        return model;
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
                new RepoInfoClient.LicenceAndWatch(Optional.empty(), Subscription.SUBSCRIBED));
        assertTrue(frame(model, 80).contains("watch All Activity"), frame(model, 80));
    }

    @Test
    void aWatchStateGitHubCouldNotGiveIsUnknownNotAskedForever() {
        AppModel model = overview();
        model.onRepoWatchUnknown(model.state().open().requestId());
        assertTrue(frame(model, 80).contains("watch unknown"), frame(model, 80));
    }

    @Test
    void anAnswerOfAnEarlierReadIsDropped() {
        AppModel model = overview();
        model.onRepoLicenceAndWatch(
                model.state().open().requestId() + 100,
                new RepoInfoClient.LicenceAndWatch(Optional.of("Stale"), Subscription.IGNORED));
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

        model.onRepoLicenceAndWatch(id, new RepoInfoClient.LicenceAndWatch(Optional.empty(), Subscription.SUBSCRIBED));
        assertEquals(Optional.empty(), details(model).licence(), "a licence removed on GitHub goes");
        assertEquals(
                RepoInfo.Watching.of(Subscription.SUBSCRIBED), details(model).watching());
    }

    @Test
    void theWatchPopupsReadAndChangeUpdateTheField() {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.onWatching(load.requestId(), Subscription.IGNORED);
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
        model.onWatching(load.requestId(), Subscription.IGNORED);
        assertEquals(
                RepoInfo.Watching.of(Subscription.UNSUBSCRIBED), details(model).watching());
    }

    @Test
    void oOnTheOverviewOpensTheWebsite() {
        AppModel model = read(Subscription.UNSUBSCRIBED);
        assertEquals(new Effect.OpenUrl("https://gh-luna.example.org"), model.update(Command.OPEN_BROWSER));
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("o", "website")));
    }

    @Test
    void withoutAWebsiteOHasNothingToOpenAndNoLineIsAdded() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
        assertFalse(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("o", "website")));
        String frame = frame(model, 80);
        assertFalse(frame.contains("Website"), frame);
        assertFalse(frame.contains("Licence"), frame);
    }

    @Test
    void onlyAWebLinkIsOpened() {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.clean(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main")
                        .withAbout(Optional.empty(), Optional.of("file:///etc/passwd")));
        assertEquals(Optional.empty(), RepoPlan.website(model.state().open()));
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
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
