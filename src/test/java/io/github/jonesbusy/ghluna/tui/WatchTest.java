package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * W subscribes to a pull request or an issue, or unsubscribes from it, and elsewhere in a repository opens the watch
 * popup: GitHub's three states, the current one read each time. Enter proposes, and a second Enter sends.
 */
class WatchTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static AppModel pull(Subscription subscription) {
        return PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean().withSubscription(subscription)));
    }

    private static AppModel issue(Subscription subscription) {
        return IssueFixtures.opened(IssueFixtures.open().withSubscription(subscription), List.of());
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 100, 30), 100, 30));
    }

    /** The repository on its pull requests tab, nothing open. */
    private static AppModel repository() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        return model;
    }

    /** The watch popup open, with {@code current} read from GitHub. */
    private static AppModel watching(Subscription current) {
        AppModel model = repository();
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.onWatching(load.requestId(), Optional.of(current));
        return model;
    }

    private static RepoPopup.Watch popup(AppModel model) {
        return assertInstanceOf(RepoPopup.Watch.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void wOnAPullRequestNotSubscribedProposesSubscribingThenRereadsTheHead() {
        AppModel model = pull(Subscription.UNSUBSCRIBED);
        model.update(Command.WATCH);
        assertEquals(Optional.of(PullOperation.SUBSCRIBE), detail(model).proposed());
        assertTrue(frame(model).contains("Subscribe to #42?"), frame(model));

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.SUBSCRIBE, run.operation());
        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.SUBSCRIBE, 42, true, "Subscribed to #42"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(Set.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS), load.parts());
    }

    @Test
    void wOnASubscribedIssueProposesUnsubscribing() {
        AppModel model = issue(Subscription.SUBSCRIBED);
        model.update(Command.WATCH);
        assertEquals(Optional.of(PullOperation.UNSUBSCRIBE), detail(model).proposed());
        assertTrue(frame(model).contains("Unsubscribe from #7?"), frame(model));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.UNSUBSCRIBE, run.operation());

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.UNSUBSCRIBE, 7, true, "Unsubscribed"));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, after);
        assertEquals(Set.of(IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS), load.parts());
    }

    @Test
    void anIgnoredThreadIsSubscribedAgain() {
        assertEquals(PullOperation.SUBSCRIBE, PullPlan.subscriptionToggle(Subscription.IGNORED));
        AppModel model = issue(Subscription.IGNORED);
        model.update(Command.WATCH);
        assertEquals(Optional.of(PullOperation.SUBSCRIBE), detail(model).proposed());
    }

    @Test
    void wIsRefusedWhileGitHubHasNotSaid() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.WATCH);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                Optional.of("GitHub did not say whether you can subscribe to #42: refresh with r"),
                detail(model).note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void theStatusBarOffersSubscribeOrUnsubscribeBeforeTheBrowser() {
        List<KeyMap.Hint> hints = List.of(new KeyMap.Hint("c", "comment"), new KeyMap.Hint("o", "browser"));
        assertEquals(
                List.of(
                        new KeyMap.Hint("c", "comment"),
                        new KeyMap.Hint("W", "subscribe"),
                        new KeyMap.Hint("o", "browser")),
                KeyMap.withSubscription(hints, Optional.of(PullOperation.SUBSCRIBE)));
        assertEquals(
                new KeyMap.Hint("W", "unsubscribe"),
                KeyMap.withSubscription(hints, Optional.of(PullOperation.UNSUBSCRIBE))
                        .get(1));
        assertEquals(hints, KeyMap.withSubscription(hints, Optional.empty()));
        assertTrue(
                AppView.hintsFor(pull(Subscription.SUBSCRIBED).state()).contains(new KeyMap.Hint("W", "unsubscribe")));
    }

    @Test
    void wOnARepositoryTabReadsHowTheUserWatchesItThenMarksIt() {
        AppModel model = repository();
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertTrue(frame(model).contains("Asking GitHub how you watch octocat/gh-luna"), frame(model));

        model.onWatching(load.requestId(), Optional.of(Subscription.SUBSCRIBED));
        assertEquals(Subscription.SUBSCRIBED, popup(model).chosen(), "the cursor starts on the current state");
        String frame = frame(model);
        assertTrue(frame.contains("Watch octocat/gh-luna"), frame);
        assertTrue(frame.contains("Participating and @mentions"), frame);
        assertTrue(frame.contains("● All Activity"), frame);
        assertTrue(frame.contains("Ignore"), frame);
        assertTrue(frame.contains("releases only"), frame);
    }

    @Test
    void anAnswerForAnEarlierPopupIsDropped() {
        AppModel model = repository();
        Effect.LoadWatch first = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.WATCH);
        model.onWatching(first.requestId(), Optional.of(Subscription.IGNORED));
        assertTrue(popup(model).current().isEmpty());
    }

    @Test
    void enterProposesAnotherStateAndASecondEnterSendsIt() {
        AppModel model = watching(Subscription.UNSUBSCRIBED);
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("Watch octocat/gh-luna? GitHub notifies you of every"), frame);
        assertEquals(
                "Watch octocat/gh-luna? GitHub notifies you of every conversation in it.",
                AppView.watchQuestion(PullFixtures.GH_LUNA, Subscription.SUBSCRIBED));

        Effect.Watch watch = assertInstanceOf(Effect.Watch.class, model.update(Command.OPEN));
        assertEquals(Subscription.SUBSCRIBED, watch.state());
        assertEquals(PullFixtures.GH_LUNA, watch.repo());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing is sent twice while it runs");

        model.onWatched(watch.requestId(), Subscription.SUBSCRIBED, "Watching all activity in octocat/gh-luna");
        assertEquals(Optional.of(Subscription.SUBSCRIBED), popup(model).current());
        assertTrue(popup(model).running().isEmpty());
        assertTrue(frame(model).contains("Watching all activity in octocat/gh-luna"), frame(model));
    }

    @Test
    void escOnTheProposalGoesBackToTheListAndNothingIsSent() {
        AppModel model = watching(Subscription.UNSUBSCRIBED);
        model.update(Command.END);
        model.update(Command.OPEN);
        assertTrue(popup(model).proposed());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertFalse(popup(model).proposed());
        assertEquals(Subscription.IGNORED, popup(model).chosen());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aWatchStateGitHubDidNotGiveOpensWithNoneMarkedAndCanStillBeChosen() {
        AppModel model = repository();
        Effect.LoadWatch load = assertInstanceOf(Effect.LoadWatch.class, model.update(Command.WATCH));
        model.onWatching(load.requestId(), Optional.empty());
        assertTrue(popup(model).read());
        assertTrue(popup(model).current().isEmpty());
        assertTrue(frame(model).contains("Participating and @mentions"), frame(model));
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).proposed());
        Effect.Watch watch = assertInstanceOf(Effect.Watch.class, model.update(Command.OPEN));
        assertEquals(Subscription.SUBSCRIBED, watch.state());
    }

    @Test
    void enterOnTheCurrentStateClosesThePopup() {
        AppModel model = watching(Subscription.IGNORED);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aRefusedChangeKeepsTheStateAndSaysWhy() {
        AppModel model = watching(Subscription.UNSUBSCRIBED);
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.Watch watch = assertInstanceOf(Effect.Watch.class, model.update(Command.OPEN));
        model.onWatchRefused(watch.requestId(), "Resource not accessible by integration");
        assertEquals(Optional.of(Subscription.UNSUBSCRIBED), popup(model).current());
        assertTrue(frame(model).contains("Not changed: Resource not accessible by integration"), frame(model));
    }

    @Test
    void wOnAPullRequestDoesNotOpenTheWatchPopup() {
        AppModel model = pull(Subscription.UNSUBSCRIBED);
        assertFalse(model.update(Command.WATCH) instanceof Effect.LoadWatch);
        assertTrue(model.state().open().work().popup().isEmpty());
    }
}
