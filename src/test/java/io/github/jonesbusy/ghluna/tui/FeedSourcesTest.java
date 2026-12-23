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

    /** The feed read with {@code FORKS} from the dashboard, its rows answered with {@code events}. */
    private static AppModel feed(List<FeedEvent> events, String... organisations) {
        AppModel model = dashboard(organisations);
        Effect.LoadFeed received = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        model.onFeed(received.requestId(), events);
        return model;
    }

    private static Effect.LoadFeed shownFrom(Effect effect) {
        return assertInstanceOf(Effect.LoadFeed.class, effect);
    }

    @Test
    void cOpensAPopupListingTheSourcesWithTheShownOneMarkedAndCursorOnIt() {
        AppModel model = feed(List.of(MERGED, STAR), "octo-org", "github");
        assertTrue(hints(model).contains(new KeyMap.Hint("c", "source")));

        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE), "c opens the popup and reads nothing");
        assertEquals(Optional.of(0), model.state().feed().choosing());
        assertEquals(FeedSource.RECEIVED, model.state().feed().source(), "the feed keeps the source it shows");
        assertTrue(hints(model).contains(new KeyMap.Hint("enter", "show")));
        String popup = frame(model, 80, 24);
        assertTrue(popup.contains("What you follow ✓"));
        assertTrue(popup.contains("Your activity"));
        assertTrue(popup.contains("octo-org"));
        assertTrue(popup.contains("github"));
        assertTrue(popup.contains("enter show · esc close"));
    }

    @Test
    void enterShowsTheSourceUnderTheCursorInTheOrderOfTheList() {
        AppModel model = feed(List.of(MERGED), "octo-org", "github");
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);

        Effect.LoadFeed load = shownFrom(model.update(Command.OPEN));
        assertEquals(new FeedSource.Organisation("octo-org"), load.source());
        assertEquals(Optional.empty(), model.state().feed().choosing(), "the popup closes");
        assertEquals(
                new FeedSource.Organisation("octo-org"), model.state().feed().source());
        assertTrue(frame(model, 80, 24).contains("Asking GitHub for the activity of octo-org"));
    }

    @Test
    void enterOnTheSourceShownReadsNothing() {
        AppModel model = feed(List.of(MERGED), "octo-org");
        model.update(Command.CHANGE_SCOPE);

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Optional.empty(), model.state().feed().choosing());
        assertEquals(1, model.state().feed().events(), "the rows already read stay");
    }

    @Test
    void escClosesThePopupAndKeepsTheFeedAsItWas() {
        AppModel model = feed(List.of(MERGED, STAR), "octo-org");
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertEquals(Optional.empty(), model.state().feed().choosing());
        assertEquals(FeedSource.RECEIVED, model.state().feed().source());
        assertEquals(2, model.state().feed().events());
        assertEquals(Screen.FEED, model.state().screen());
    }

    @Test
    void cursorStopsAtTheEndsOfTheListAndHomeAndEndJumpThere() {
        AppModel model = feed(List.of(MERGED), "octo-org", "github");
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_UP);
        assertEquals(Optional.of(0), model.state().feed().choosing());

        model.update(Command.END);
        assertEquals(Optional.of(3), model.state().feed().choosing());
        model.update(Command.MOVE_DOWN);
        assertEquals(Optional.of(3), model.state().feed().choosing());
        model.update(Command.HOME);
        assertEquals(Optional.of(0), model.state().feed().choosing());
    }

    @Test
    void cDoesNotCycleWhilePopupIsOpen() {
        AppModel model = feed(List.of(MERGED), "octo-org");
        model.update(Command.CHANGE_SCOPE);

        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE));
        assertEquals(Optional.of(0), model.state().feed().choosing());
        assertEquals(FeedSource.RECEIVED, model.state().feed().source());
    }

    @Test
    void theListScrollsWithTheCursorWhenThereAreMoreOrganisationsThanRows() {
        String[] orgs = new String[12];
        for (int index = 0; index < orgs.length; index++) {
            orgs[index] = "org-" + index;
        }
        AppModel model = feed(List.of(MERGED), orgs);
        model.update(Command.CHANGE_SCOPE);

        assertTrue(frame(model, 80, 16).contains("org-0"));
        assertFalse(frame(model, 80, 16).contains("org-11"));

        model.update(Command.END);
        String bottom = frame(model, 80, 16);
        assertTrue(bottom.contains("org-11"), bottom);
        assertFalse(bottom.contains("What you follow"), bottom);
    }

    @Test
    void theRepositoryShownStaysAmongTheSourcesAndIsTheOneMarked() {
        AppModel model = activity(List.of(MERGED));
        model.update(Command.CHANGE_SCOPE);
        assertEquals(Optional.of(2), model.state().feed().choosing());
        assertTrue(frame(model, 80, 24).contains("octocat/gh-luna ✓"));

        model.update(Command.MOVE_UP);
        assertEquals(FeedSource.MINE, shownFrom(model.update(Command.OPEN)).source());
    }

    @Test
    void refreshReadsTheSourceShownAndTheFeedKeepsItWhenShownAgain() {
        AppModel model = dashboard();
        model.update(Command.FORKS);
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        Effect.LoadFeed mine = shownFrom(model.update(Command.OPEN));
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
    void sourcePopup80x24() throws IOException {
        AppModel model = feed(List.of(MERGED, PUSH), "octo-org", "github");
        model.update(Command.CHANGE_SCOPE);
        ScreensGoldenTest.assertGolden("feed-sources-80x24.txt", model, 80, 24);
    }

    @Test
    void repositoryActivity80x24() throws IOException {
        ScreensGoldenTest.assertGolden("feed-repository-80x24.txt", activity(List.of(MERGED, PUSH, STAR)), 80, 24);
    }
}
