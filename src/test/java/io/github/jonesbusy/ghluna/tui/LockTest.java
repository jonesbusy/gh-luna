package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.LockReason;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * z locks the conversation of a pull request or an issue, for a reason chosen in the lock popup, or unlocks a locked
 * one. Enter on a row only proposes it, and a second Enter sends it.
 */
class LockTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final Lock HEATED = new Lock(true, Optional.of(LockReason.TOO_HEATED));

    private static AppModel pull(Lock lock) {
        return PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean().withLock(lock)));
    }

    private static AppModel issue(Lock lock) {
        return IssueFixtures.opened(IssueFixtures.open().withLock(lock), List.of());
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 100, 30), 100, 30));
    }

    @Test
    void zOpensTheLockPopupWithNoReasonFirstThenGitHubsReasons() {
        AppModel model = pull(Lock.UNLOCKED);
        model.update(Command.LOCK);
        assertInstanceOf(PullPopup.Lock.class, model.state().detailPopup().orElseThrow());
        String frame = frame(model);
        assertTrue(frame.contains("Lock the conversation of #42"), frame);
        assertTrue(frame.contains("Lock without a reason"), frame);
        assertTrue(frame.contains("Lock as off-topic"), frame);
        assertTrue(frame.contains("Lock as too heated"), frame);
        assertTrue(frame.contains("Lock as resolved"), frame);
        assertTrue(frame.contains("Lock as spam"), frame);
    }

    @Test
    void enterProposesTheReasonUnderTheCursorAndASecondEnterSendsIt() {
        AppModel model = pull(Lock.UNLOCKED);
        model.update(Command.LOCK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.LOCK), detail(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("Lock the conversation of #42 as too heated?"), frame);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.LOCK, run.operation());
        assertEquals(Optional.of(new PullChange.Lock(Optional.of(LockReason.TOO_HEATED))), run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes while GitHub locks it");

        Effect after =
                model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.LOCK, 42, true, "Locked"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(Set.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS), load.parts());
    }

    @Test
    void escOnTheProposalGoesBackToThePopupAndNothingIsSent() {
        AppModel model = issue(Lock.UNLOCKED);
        model.update(Command.LOCK);
        model.update(Command.END);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(4, ((PullPopup.Lock) model.state().detailPopup().orElseThrow()).cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void anIssueIsLockedWithoutAReasonFromTheFirstRow() {
        AppModel model = issue(Lock.UNLOCKED);
        model.update(Command.LOCK);
        model.update(Command.OPEN);
        IssueScreen screen = model.state().open().work().issue().orElseThrow();
        assertEquals(
                "Lock the conversation of #7? Only collaborators may comment and react then.",
                IssuePlan.question(screen.head().orElseThrow(), PullOperation.LOCK, screen.change()));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.LOCK, run.operation());
        assertEquals(Optional.of(new PullChange.Lock(Optional.empty())), run.change());

        Effect after =
                model.onIssueActionDone(new PullActionResult(run.requestId(), PullOperation.LOCK, 7, true, "Locked"));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, after);
        assertEquals(Set.of(IssueScreen.Part.HEAD, IssueScreen.Part.EVENTS), load.parts());
    }

    @Test
    void zOnALockedConversationProposesUnlockingIt() {
        AppModel model = issue(HEATED);
        model.update(Command.LOCK);
        assertTrue(model.state().detailPopup().isEmpty());
        assertEquals(Optional.of(PullOperation.UNLOCK), detail(model).proposed());
        assertTrue(frame(model).contains("Unlock the conversation of #7?"), frame(model));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.UNLOCK, run.operation());

        AppModel locked = pull(HEATED);
        locked.update(Command.LOCK);
        assertEquals(Optional.of(PullOperation.UNLOCK), detail(locked).proposed());
    }

    @Test
    void theHeadSaysTheConversationIsLockedAndWhy() {
        assertTrue(frame(issue(HEATED)).contains("too heated"), frame(issue(HEATED)));
        assertTrue(
                frame(pull(new Lock(true, Optional.empty()))).contains("without a reason"),
                frame(pull(new Lock(true, Optional.empty()))));
        assertFalse(frame(issue(Lock.UNLOCKED)).contains("Locked"), frame(issue(Lock.UNLOCKED)));
    }

    @Test
    void aConversationIsNotLockedTwiceNorUnlockedWhenOpen() {
        assertEquals(
                Optional.of("The conversation of #7 is already locked as too heated: z unlocks it"),
                IssuePlan.refusal(
                        Optional.of(IssueFixtures.open().withLock(HEATED)), PullOperation.LOCK, Optional.empty()));
        assertEquals(
                Optional.of("The conversation of #42 is not locked"),
                PullPlan.refusal(Optional.of(PullFixtures.detail(PullFixtures.clean())), PullOperation.UNLOCK));
    }

    @Test
    void theStatusBarOffersLockOrUnlockBeforeTheBrowser() {
        List<KeyMap.Hint> hints = List.of(new KeyMap.Hint("c", "comment"), new KeyMap.Hint("o", "browser"));
        assertEquals(
                List.of(new KeyMap.Hint("c", "comment"), new KeyMap.Hint("z", "lock"), new KeyMap.Hint("o", "browser")),
                KeyMap.withLock(hints, Optional.of(PullOperation.LOCK), false));
        assertEquals(
                new KeyMap.Hint("z", "unlock"),
                KeyMap.withLock(hints, Optional.of(PullOperation.UNLOCK), false).get(1));
        assertEquals(hints, KeyMap.withLock(hints, Optional.empty(), false));
    }

    /** The status bar as a terminal this wide draws it, without the hints that do not fit. */
    private static String bar(AppModel model, int width) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, 24), width, 24))
                .stripTrailing()
                .lines()
                .reduce("", (before, line) -> line);
    }

    @Test
    void theDescriptionOffersTheLockWhereACommentOffersManage() {
        List<KeyMap.Hint> hints =
                List.of(new KeyMap.Hint("R", "reply"), new KeyMap.Hint("e", "title"), new KeyMap.Hint("o", "browser"));
        assertEquals(
                new KeyMap.Hint("z", "lock"),
                KeyMap.withLock(hints, Optional.of(PullOperation.LOCK), true).get(1));
        AppModel model = issue(Lock.UNLOCKED);
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        assertTrue(bar(model, 100).contains(" z  lock "), bar(model, 100));
    }

    @Test
    void zInTheDescriptionPopupLocksOrUnlocks() {
        for (AppModel model : List.of(issue(Lock.UNLOCKED), pull(Lock.UNLOCKED))) {
            model.update(Command.OPEN);
            assertTrue(model.state().reader().orElseThrow().description());
            assertTrue(bar(model, 80).contains(" z  lock "), bar(model, 80));
            model.update(Command.LOCK);
            assertTrue(model.state().reader().isEmpty());
            assertInstanceOf(PullPopup.Lock.class, model.state().detailPopup().orElseThrow());
        }
        AppModel locked = issue(HEATED);
        locked.update(Command.OPEN);
        assertTrue(bar(locked, 80).contains(" z  unlock "), bar(locked, 80));
        locked.update(Command.LOCK);
        assertTrue(locked.state().reader().isEmpty());
        assertEquals(Optional.of(PullOperation.UNLOCK), detail(locked).proposed());
    }

    @Test
    void theHelpFindsTheLock() {
        for (String keyword : List.of("lock", "unlock", "conversation")) {
            assertTrue(
                    KeyMap.matching(keyword).stream()
                            .flatMap(section -> section.hints().stream())
                            .anyMatch(hint -> hint.key().startsWith("z ")),
                    keyword);
        }
    }
}
