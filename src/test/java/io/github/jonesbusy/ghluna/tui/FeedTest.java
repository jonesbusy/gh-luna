package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The feed: reading it, grouping its events, and opening what one is about. */
class FeedTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");
    private static final String SHA = "60c048fc1d547909776484b9238bea7898db94b4";

    private static FeedEvent event(
            String id, String actor, RepoRef repo, String verb, Subject subject, String title, int minutesAgo) {
        return new FeedEvent(
                id,
                actor,
                repo,
                verb,
                subject,
                title,
                TestClock.NOW.minus(Duration.ofMinutes(minutesAgo)),
                "https://github.com/" + repo.fullName() + "/events/" + id);
    }

    private static final FeedEvent MERGED =
            event("1", "hubot", GH_LUNA, "merged", new Subject.Item(true, 42, "feat/feed"), "", 5);
    private static final FeedEvent PUSH =
            event("2", "monalisa", DOTFILES, "pushed", new Subject.Commits(SHA), "to main", 10);
    private static final FeedEvent OLDER_PUSH =
            event("3", "monalisa", DOTFILES, "pushed", new Subject.Commits("abc"), "to main", 30);
    private static final FeedEvent COMMENT =
            event("4", "hubot", DOTFILES, "commented", new Subject.Item(false, 7, ""), "Shell is slow", 90);
    private static final FeedEvent STAR =
            event("5", "monalisa", GH_LUNA, "starred", new Subject.Repository(GH_LUNA), "", 120);
    private static final FeedEvent OTHER_STAR =
            event("6", "defunkt", GH_LUNA, "starred", new Subject.Repository(GH_LUNA), "", 130);
    private static final FeedEvent RELEASE =
            event("7", "hubot", GH_LUNA, "released", new Subject.Release(486), "v1.2.0", 60 * 26);
    private static final FeedEvent DELETED =
            event("8", "hubot", GH_LUNA, "deleted", new Subject.Deleted("branch feat/old"), "branch feat/old", 60 * 27);

    private static final List<FeedEvent> EVENTS =
            List.of(MERGED, PUSH, OLDER_PUSH, COMMENT, STAR, OTHER_STAR, RELEASE, DELETED);

    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        return model;
    }

    private static AppModel feed(List<FeedEvent> events) {
        AppModel model = dashboard();
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        model.onFeed(load.requestId(), events);
        model.onFeedTitles(load.requestId(), Map.of("octocat/gh-luna#42", "Show the activity feed"));
        return model;
    }

    /** The feed with the cursor on the only event. */
    private static AppModel on(FeedEvent event) {
        return feed(List.of(event));
    }

    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        List<Effect> all = new ArrayList<>(List.of(effect));
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index) instanceof Effect.Batch batch) {
                all.addAll(batch.effects());
            }
        }
        return all.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), width, height), width, height));
    }

    @Test
    void gOpensTheRepositoryAndEscReturnsToTheList() {
        AppModel model = on(MERGED);
        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
    }

    @Test
    void theFeedIsReadTheFirstTimeItIsShownAndAgainWithR() {
        AppModel model = feed(EVENTS);
        assertEquals(Screen.FEED, model.state().screen());
        assertEquals(Screen.FEED, model.state().home());

        model.update(Command.SHOW_DASHBOARD);
        assertEquals(Effect.NONE, model.update(Command.FORKS));

        Effect.LoadFeed again = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH));
        assertEquals(Effect.NONE, model.update(Command.REFRESH), "a read already on its way is not repeated");
        assertEquals(6, model.state().feed().rows().size(), "the rows stay while GitHub is asked");
        model.onFeedFailure(again.requestId(), "Bad gateway");
        assertEquals(6, model.state().feed().rows().size());
        assertTrue(frame(model, 80, 24).contains("Bad gateway"));
    }

    @Test
    void fShowsTheFeedFromTheInboxAndStillListsForksOnTheRepositoryList() {
        AppModel model = dashboard();
        model.update(Command.SHOW_INBOX);
        assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        assertEquals(Screen.FEED, model.state().screen());

        model.update(Command.SHOW_PICKER);
        model.update(Command.FORKS);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void anAnswerToAnOlderReadIsDropped() {
        AppModel model = feed(EVENTS);
        long old = model.state().feed().requestId();
        model.update(Command.REFRESH);
        model.onFeed(old, List.of());
        model.onFeedTitles(old, Map.of("octocat/gh-luna#42", "Outdated"));
        assertEquals(8, model.state().feed().events());
        assertEquals("#42 Show the activity feed", model.state().feed().about(MERGED));
    }

    @Test
    void theSameThingDoneAgainWithinTheHourIsOneRow() {
        List<FeedGroup> rows = FeedGroup.of(EVENTS);

        assertEquals(List.of(PUSH, OLDER_PUSH), rows.get(1).events());
        assertEquals(List.of("monalisa", "defunkt"), rows.get(3).actors(), "the stars of one repository");
        assertEquals(6, rows.size());
    }

    @Test
    void eventsFarApartOrOnAnotherSubjectStayApart() {
        FeedEvent later = event("9", "monalisa", DOTFILES, "pushed", new Subject.Commits("def"), "to main", 91);
        FeedEvent branch = event("10", "monalisa", DOTFILES, "pushed", new Subject.Commits("def"), "to next", 92);
        assertEquals(3, FeedGroup.of(List.of(OLDER_PUSH, later, branch)).size());
    }

    @Test
    void anEventBetweenTwoOfAGroupDoesNotSplitIt() {
        FeedEvent between = event("9", "hubot", GH_LUNA, "starred", new Subject.Repository(GH_LUNA), "", 20);
        List<FeedGroup> rows = FeedGroup.of(List.of(PUSH, between, OLDER_PUSH));
        assertEquals(List.of(2, 1), rows.stream().map(FeedGroup::size).toList());
    }

    @Test
    void theCursorFollowsItsEventWhenNewerOnesArrive() {
        AppModel model = feed(EVENTS);
        model.update(Command.MOVE_DOWN);
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH));

        FeedEvent star = event("11", "hubot", DOTFILES, "starred", new Subject.Repository(DOTFILES), "", 0);
        FeedEvent push = event("12", "monalisa", DOTFILES, "pushed", new Subject.Commits("fff"), "to main", 1);
        List<FeedEvent> events = new ArrayList<>(List.of(star, push));
        events.addAll(EVENTS);
        model.onFeed(load.requestId(), events);

        FeedGroup selected = model.state().feed().selected().orElseThrow();
        assertEquals(List.of(push, PUSH, OLDER_PUSH), selected.events());
        assertEquals("#42 Show the activity feed", model.state().feed().about(MERGED), "a title is kept meanwhile");
    }

    @Test
    void aPullRequestWithNoTitleNamesItsBranchOnceTheTitlesWereAsked() {
        AppModel model = dashboard();
        long id = find(model.update(Command.FORKS), Effect.LoadFeed.class).requestId();
        model.onFeed(id, List.of(MERGED));
        assertEquals("#42", model.state().feed().about(MERGED));
        model.onFeedTitles(id, Map.of());
        assertEquals("#42 feat/feed", model.state().feed().about(MERGED));
    }

    @Test
    void enterOpensAPullRequestOrAnIssueAndEscComesBackToTheFeed() {
        AppModel model = on(MERGED);
        model.update(Command.OPEN);
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to feed")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());

        AppModel issue = on(COMMENT);
        issue.update(Command.OPEN);
        assertEquals(7, issue.state().open().work().issue().orElseThrow().number());
    }

    private static List<KeyMap.Hint> hints(AppModel model) {
        return new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).hintsFor(model.state());
    }

    @Test
    void enterOnAReleaseAsksForItAndEscComesBackToTheFeed() {
        AppModel model = on(RELEASE);
        find(model.update(Command.OPEN), Effect.LoadReleases.class);
        assertEquals(Section.RELEASES, model.state().open().work().section());
        assertEquals(486, model.state().open().work().releases().target().orElseThrow());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
    }

    @Test
    void enterOnAPushListsItsCommitsFromTheCommitItEndedOn() {
        AppModel model = on(PUSH);
        Effect.LoadHistory history = find(model.update(Command.OPEN), Effect.LoadHistory.class);
        assertEquals(DOTFILES, history.repo());
        assertEquals(SHA, history.branch(), "its branch may be gone since");
        assertFalse(frame(model, 80, 24).contains(SHA), "a title shows the short hash");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "back to feed")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
    }

    @Test
    void enterOnAForkOpensTheFork() {
        RepoRef fork = new RepoRef("hubot", "gh-luna");
        AppModel model = on(event("9", "hubot", GH_LUNA, "forked", new Subject.Repository(fork), "to it", 1));
        model.update(Command.OPEN);
        assertEquals(fork, model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
    }

    @Test
    void anEventWithNothingLeftToOpenSaysSoAndStays() {
        AppModel model = on(DELETED);
        assertFalse(hints(model).contains(new KeyMap.Hint("enter", "open")));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Screen.FEED, model.state().screen());
        assertTrue(frame(model, 80, 24).contains("branch feat/old was deleted"));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().feed().note().isEmpty());
    }

    @Test
    void oOpensTheEventOnGitHubAndCopiesItsLinkWithShift() {
        AppModel model = on(MERGED);
        assertEquals(new Effect.OpenUrl(MERGED.url()), model.update(Command.OPEN_BROWSER));
        assertEquals(new Effect.Copy(MERGED.url(), MERGED.url()), model.update(Command.COPY_LINK));
    }

    @Test
    void enterOpensTheSelectedRow() {
        AppModel model = feed(EVENTS);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
    }

    @Test
    void theEndOfTheListSaysWhereGitHubStops() {
        List<FeedEvent> events = new ArrayList<>();
        for (int index = 0; index < 60; index++) {
            events.add(event(
                    "e" + index, "hubot", GH_LUNA, "opened", new Subject.Item(false, index + 1, ""), "Issue", index));
        }
        AppModel model = feed(events);
        assertFalse(frame(model, 80, 24).contains("GitHub lists nothing older"));
        model.update(Command.END);
        String end = frame(model, 80, 24);
        assertTrue(end.contains("GitHub lists nothing older"), end);
        assertTrue(end.contains("› hubot"), end);
    }

    @Test
    void anEmptyFeedAndAMissingTokenSaySo() {
        assertTrue(frame(feed(List.of()), 80, 24).contains("No activity in the last 30 days"));

        AppModel model = dashboard();
        model.onFeedSignIn(
                find(model.update(Command.FORKS), Effect.LoadFeed.class).requestId());
        assertTrue(frame(model, 80, 24).contains("Sign in to see your feed"));
    }

    private static final FeedEvent REVIEW =
            event("9", "monalisa", GH_LUNA, "approved", new Subject.Item(true, 42, "feat/feed"), "", 1);

    /** The wait before the next read ends: the feed is read again, and GitHub answers {@code events}. */
    private static Effect reread(AppModel model, List<FeedEvent> events) {
        Effect.LoadFeed load = assertInstanceOf(
                Effect.LoadFeed.class, model.onFeedDue(model.state().feed().waitId()));
        return model.onFeed(load.requestId(), events, Duration.ofSeconds(90));
    }

    @Test
    void theFeedIsReadAgainAtGitHubsIntervalWhileItIsOnScreen() {
        AppModel model = dashboard();
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS));
        Effect.WaitFeed wait =
                assertInstanceOf(Effect.WaitFeed.class, model.onFeed(load.requestId(), EVENTS, Duration.ofSeconds(90)));
        assertEquals(Duration.ofSeconds(90), wait.delay(), "no sooner than GitHub's X-Poll-Interval");

        Effect.LoadFeed again = assertInstanceOf(Effect.LoadFeed.class, model.onFeedDue(wait.waitId()));
        assertEquals(6, model.state().feed().rows().size(), "the rows stay while GitHub is asked");
        Effect.WaitFeed next = assertInstanceOf(
                Effect.WaitFeed.class, model.onFeedUnchanged(again.requestId(), Duration.ofSeconds(60)));
        assertEquals(Duration.ofSeconds(60), next.delay());
        assertEquals(6, model.state().feed().rows().size(), "a 304 keeps the rows");
        assertFalse(model.state().feed().loading());

        assertEquals(Effect.NONE, model.onFeedDue(wait.waitId()), "a wait that is over says nothing");
    }

    @Test
    void rStartsTheWaitOverAndAFailureStillWaitsForTheNextRead() {
        AppModel model = feed(EVENTS);
        long first = model.state().feed().waitId();
        Effect.LoadFeed load = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH));
        assertEquals(Effect.NONE, model.onFeedDue(first), "r is reading already");
        Effect.WaitFeed wait =
                assertInstanceOf(Effect.WaitFeed.class, model.onFeedFailure(load.requestId(), "Bad gateway"));
        assertEquals(Duration.ofSeconds(60), wait.delay(), "the last interval GitHub named, or a minute");
        assertInstanceOf(Effect.LoadFeed.class, model.onFeedDue(wait.waitId()));
    }

    @Test
    void aHiddenFeedIsNotReadUntilItShowsAgain() {
        AppModel model = feed(EVENTS);
        long wait = model.state().feed().waitId();
        model.update(Command.SHOW_DASHBOARD);
        assertEquals(Effect.NONE, model.onFeedDue(wait), "nobody looks at the feed");

        assertInstanceOf(Effect.LoadFeed.class, model.update(Command.FORKS), "its wait is over: read at once");
    }

    @Test
    void aFeedShownAgainBeforeItsWaitEndsIsNotReadSooner() {
        AppModel model = feed(EVENTS);
        model.update(Command.SHOW_INBOX);
        model.update(Command.FORKS);
        assertInstanceOf(
                Effect.LoadFeed.class, model.onFeedDue(model.state().feed().waitId()));
    }

    @Test
    void comingBackFromAnEventReadsTheFeedWhenItsWaitEnded() {
        AppModel model = on(COMMENT);
        long wait = model.state().feed().waitId();
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Effect.NONE, model.onFeedDue(wait));

        Effect back = model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
        find(back, Effect.LoadFeed.class);
    }

    @Test
    void theEventsANewReadFindsAreMarkedUntilTheFeedIsLeft() {
        AppModel model = feed(EVENTS);
        assertTrue(model.state().feed().fresh().isEmpty(), "the first read marks nothing");

        // GitHub lists events late: one older than the rows is still new to the user
        FeedEvent late = event("10", "defunkt", DOTFILES, "commented", new Subject.Item(false, 8, ""), "Late", 60 * 3);
        List<FeedEvent> next = new ArrayList<>(List.of(REVIEW));
        next.addAll(EVENTS);
        next.add(late);
        reread(model, next);
        Feed feed = model.state().feed();
        assertEquals(Set.of("9", "10"), feed.fresh());
        assertTrue(feed.isNew(feed.rows().getFirst()));
        assertFalse(feed.isNew(feed.rows().get(1)));
        assertEquals(1, feed.clampedCursor(), "the cursor stays on its event as a row lands above it");
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("Feed 10 events · 2 new"), frame);
        assertTrue(frame.contains("● monalisa"), frame);

        reread(model, next);
        assertEquals(2, model.state().feed().fresh().size(), "a later read keeps the marks");

        model.update(Command.MOVE_UP);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
        assertEquals(2, model.state().feed().fresh().size(), "opening an event keeps the marks");

        model.update(Command.SHOW_DASHBOARD);
        assertTrue(model.state().feed().fresh().isEmpty(), "leaving the feed means they were seen");
    }

    @Test
    void feedWithNewEvents80x24() throws IOException {
        AppModel model = feed(EVENTS);
        List<FeedEvent> next = new ArrayList<>(List.of(REVIEW));
        next.addAll(EVENTS);
        reread(model, next);
        model.onFeedTitles(model.state().feed().requestId(), Map.of());
        ScreensGoldenTest.assertGolden("feed-new-80x24.txt", model, 80, 24);
    }

    @Test
    void feed80x24() throws IOException {
        AppModel model = feed(EVENTS);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("feed-80x24.txt", model, 80, 24);
    }

    @Test
    void feed120x24() throws IOException {
        ScreensGoldenTest.assertGolden("feed-120x24.txt", feed(EVENTS), 120, 24);
    }

    @Test
    void feedOnASmallTerminal60x16() throws IOException {
        ScreensGoldenTest.assertGolden("feed-60x16.txt", feed(EVENTS), 60, 16);
    }

    @Test
    void theTitlesOfAReadReplacedMeanwhileStillShow() {
        AppModel model = feed(EVENTS);
        Effect.LoadFeed first = assertInstanceOf(Effect.LoadFeed.class, model.update(Command.REFRESH));
        model.onFeed(first.requestId(), EVENTS);
        model.update(Command.REFRESH);

        model.onFeedTitles(first.requestId(), Map.of("octocat/gh-luna#99", "Late but true"));

        assertEquals("Late but true", model.state().feed().titles().get("octocat/gh-luna#99"));
    }

    @Test
    void discussionReturnsToFeed() {
        var model = on(event("7", "hubot", GH_LUNA, "opened", new Subject.Discussion(12), "Discussion", 1));
        model.update(Command.OPEN);
        assertEquals(
                12,
                assertInstanceOf(
                                Effect.LoadDiscussion.class,
                                model.onRepoInfo(model.state().open().requestId(), DiscussionFixtures.enabled()))
                        .number());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());
    }
}
