package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The feed of the user's own activity, of a repository and of an organisation. */
class FeedSourcesTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    private static FeedEvent event(String id, String actor, String verb, Subject subject, String title, int minutes) {
        return new FeedEvent(
                id,
                actor,
                GH_LUNA,
                verb,
                subject,
                title,
                TestClock.NOW.minus(Duration.ofMinutes(minutes)),
                "https://github.com/octocat/gh-luna/events/" + id);
    }

    private static final FeedEvent MERGED =
            event("1", "hubot", "merged", new Subject.Item(true, 42, "feat/feed"), "Show the feed", 5);
    private static final FeedEvent PUSH = event("2", "octocat", "pushed", new Subject.Commits("abc"), "to main", 30);
    private static final FeedEvent STAR = event("3", "monalisa", "starred", new Subject.Repository(GH_LUNA), "", 90);

    private static AppModel dashboard(String... organisations) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        model.onOwners(
                model.state().picker().requestId(),
                new RepoListing.Owners("octocat", "GH_TOKEN", List.of(organisations)));
        return model;
    }

    private static List<KeyMap.Hint> hints(AppModel model) {
        return new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).hintsFor(model.state());
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), width, height), width, height));
    }

    /** The repository opened inside its clone, then A on its overview, answered with {@code events}. */
    private static AppModel activity(List<FeedEvent> events) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.WITHDRAW_REVIEW));
        model.onFeed(load.requestId(), events);
        model.onFeedTitles(load.requestId(), Map.of());
        return model;
    }

    @Test
    void cGoesFromWhatYouFollowToYourOwnActivityAndEachOrganisation() {
        AppModel model = dashboard("octo-org", "github");
        Effect.LoadFeed received = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        assertEquals(FeedSource.RECEIVED, received.source());
        model.onFeed(received.requestId(), List.of(MERGED, STAR));
        assertTrue(hints(model).contains(new KeyMap.Hint("c", "source")));

        Effect.LoadFeed mine = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE));
        assertEquals(FeedSource.MINE, mine.source());
        assertTrue(model.state().feed().rows().isEmpty(), "the rows of what you follow are not yours");
        assertTrue(frame(model, 80, 24).contains("Asking GitHub for your activity"));
        model.onFeed(received.requestId(), List.of(MERGED, STAR));
        assertTrue(model.state().feed().rows().isEmpty(), "an answer for the source before is dropped");
        model.onFeed(mine.requestId(), List.of(PUSH));
        assertTrue(frame(model, 80, 24).contains("Your activity"));

        assertEquals(
                new FeedSource.Organisation("octo-org"),
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source());
        assertEquals(
                new FeedSource.Organisation("github"),
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source());
        assertEquals(
                FeedSource.RECEIVED,
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source());
    }

    @Test
    void refreshReadsTheSourceShownAndTheFeedKeepsItWhenShownAgain() {
        AppModel model = dashboard();
        model.update(Command.FORKS);
        Effect.LoadFeed mine = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE));
        model.onFeed(mine.requestId(), List.of(PUSH));

        model.update(Command.SHOW_DASHBOARD);
        assertEquals(Effect.NONE, model.update(Command.FORKS));
        assertEquals(FeedSource.MINE, model.state().feed().source());
        assertEquals(
                FeedSource.MINE,
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH))
                        .source());
    }

    @Test
    void aOnTheOverviewShowsTheRepositorysActivityAndEscComesBack() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Screen home = model.state().home();
        assertTrue(hints(model).contains(new KeyMap.Hint("A", "activity")));

        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.WITHDRAW_REVIEW));
        assertEquals(new FeedSource.Repository(GH_LUNA), load.source());
        assertEquals(Screen.FEED, model.state().screen());
        assertEquals(home, model.state().home(), "the home stays what it was");
        model.onFeed(load.requestId(), List.of(MERGED, PUSH));
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to repo")));
        assertTrue(frame(model, 80, 24).contains("octocat/gh-luna"));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());

        assertEquals(Effect.NONE, model.update(Command.WITHDRAW_REVIEW), "the activity shown is not read again");
        assertEquals(2, model.state().feed().events());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(home, model.state().screen());
    }

    @Test
    void theRepositoryStaysAmongTheSourcesWhileItIsShown() {
        AppModel model = activity(List.of(MERGED));
        assertEquals(
                FeedSource.RECEIVED,
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source());
        assertEquals(
                FeedSource.MINE,
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source());
        assertEquals(
                FeedSource.RECEIVED,
                assertInstanceOf(Effect.LoadFeed.class, model.update(Command.CHANGE_SCOPE))
                        .source(),
                "once left, the repository is one A away");
    }

    @Test
    void aKeepsWithdrawingAReviewOnAPullRequest() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        assertFalse(model.update(Command.WITHDRAW_REVIEW) instanceof Effect.LoadFeed);
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void anEmptyActivitySaysWhose() {
        assertTrue(frame(activity(List.of()), 80, 24).contains("No activity in the last 30 days in octocat/gh-luna"));
    }

    @Test
    void repositoryActivity80x24() throws IOException {
        ScreensGoldenTest.assertGolden("feed-repository-80x24.txt", activity(List.of(MERGED, PUSH, STAR)), 80, 24);
    }
}
