package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The inbox: reading it, opening a thread, and the changes it proposes before Enter confirms them. */
class InboxTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");

    static Notification thread(
            String id,
            RepoRef repo,
            Notification.Subject subject,
            int number,
            String title,
            String reason,
            boolean unread,
            int hoursAgo) {
        String url = switch (subject) {
            case PULL_REQUEST -> "https://github.com/" + repo.fullName() + "/pull/" + number;
            case ISSUE -> "https://github.com/" + repo.fullName() + "/issues/" + number;
            default -> "https://github.com/" + repo.fullName() + "/releases";
        };
        return new Notification(
                id,
                repo,
                subject,
                subject == Notification.Subject.RELEASE || number <= 0 ? OptionalInt.empty() : OptionalInt.of(number),
                subject == Notification.Subject.RELEASE && number > 0 ? OptionalLong.of(number) : OptionalLong.empty(),
                title,
                reason,
                unread,
                TestClock.NOW.minus(Duration.ofHours(hoursAgo)),
                url);
    }

    static final Notification REVIEW =
            thread("101", GH_LUNA, Notification.Subject.PULL_REQUEST, 42, "Add the inbox", "review_requested", true, 3);
    static final Notification MENTION =
            thread("102", DOTFILES, Notification.Subject.ISSUE, 7, "Shell is slow", "mention", true, 5);
    static final Notification RELEASE =
            thread("103", GH_LUNA, Notification.Subject.RELEASE, 0, "v1.2.0", "subscribed", false, 30);

    /** Started on the dashboard: the inbox is read with it. */
    private static AppModel started() {
        return started(List.of(REVIEW, MENTION, RELEASE));
    }

    private static AppModel started(List<Notification> threads) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        Effect start = model.start();
        long id = ((Effect.Batch) start)
                .effects().stream()
                        .filter(Effect.LoadInbox.class::isInstance)
                        .map(effect -> ((Effect.LoadInbox) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onInbox(id, threads);
        return model;
    }

    private static AppModel inbox() {
        return inbox(List.of(REVIEW, MENTION, RELEASE));
    }

    private static AppModel inbox(List<Notification> threads) {
        AppModel model = started(threads);
        assertEquals(Effect.NONE, model.update(Command.SHOW_INBOX));
        return model;
    }

    @Test
    void gOpensTheRepositoryAndEscReturnsToTheList() {
        AppModel model = inbox();
        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Section.OVERVIEW, model.state().open().work().section());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void theInboxIsReadAtStartWithTheDashboardAndCountedInTheHeader() throws IOException {
        AppModel model = started();
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertEquals(2, model.state().inbox().unread());
        String header = Frames.toPlainText(Frames.render(
                        new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24))
                .lines()
                .findFirst()
                .orElseThrow();
        assertTrue(header.contains("Inbox 2"), header);
    }

    @Test
    void outsideTheDashboardTheInboxIsReadTheFirstTimeItIsShown() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        assertInstanceOf(Effect.Load.class, model.start());
        Effect.LoadInbox load = assertInstanceOf(Effect.LoadInbox.class, model.update(Command.SHOW_INBOX));
        assertFalse(load.unreadOnly(), "read threads too at first, as on GitHub");
        assertEquals(Screen.INBOX, model.state().screen());
        assertEquals(Screen.INBOX, model.state().home());

        model.update(Command.SHOW_DASHBOARD);
        model.onInbox(load.requestId(), List.of(REVIEW));
        // Shown again, it is not read again: r does that
        assertEquals(Effect.NONE, model.update(Command.SHOW_INBOX));
        assertInstanceOf(Effect.LoadInbox.class, model.update(Command.REFRESH));
    }

    @Test
    void anAnswerToAnOlderReadIsDropped() {
        AppModel model = inbox();
        long old = model.state().inbox().requestId();
        model.update(Command.REFRESH);
        model.onInbox(old, List.of());
        assertEquals(3, model.state().inbox().allRows().size());
    }

    @Test
    void doneIsOnlyProposedThenEnterRunsItAndTheThreadLeaves() {
        AppModel model = inbox();
        assertEquals(REVIEW, model.state().inbox().selected().orElseThrow());

        assertEquals(Effect.NONE, model.update(Command.EDIT_TITLE));
        Inbox.Triage.Proposal proposal =
                model.state().inbox().triage().proposed().orElseThrow();
        assertEquals(InboxOperation.DONE, proposal.operation());
        assertEquals(List.of(REVIEW), proposal.threads());
        // While it waits, a move cannot change what the confirmation names
        model.update(Command.MOVE_DOWN);
        assertEquals(REVIEW, model.state().inbox().selected().orElseThrow());

        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        assertEquals(InboxOperation.DONE, run.operation());
        assertEquals(List.of(REVIEW), run.threads());

        Effect.LoadInbox reread = assertInstanceOf(
                Effect.LoadInbox.class,
                model.onInboxDone(new InboxResult(
                        run.requestId(),
                        InboxOperation.DONE,
                        List.of(new InboxResult.Outcome("101", REVIEW.title(), true, "")))));
        assertFalse(reread.unreadOnly());
        Inbox inbox = model.state().inbox();
        assertTrue(inbox.loading(), "read again, so the page fills up behind the thread that left");
        assertEquals(List.of(MENTION, RELEASE), inbox.allRows());
        assertEquals(MENTION, inbox.selected().orElseThrow());
        assertTrue(inbox.triage().note().orElseThrow().ok());
        assertEquals(
                "1 of 1 notification marked done.",
                inbox.triage().note().orElseThrow().text());
    }

    @Test
    void xIsDoneTooAndEscCancelsTheProposal() {
        AppModel model = inbox();
        model.update(Command.CLOSE);
        assertEquals(
                InboxOperation.DONE,
                model.state().inbox().triage().proposed().orElseThrow().operation());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().inbox().triage().proposed().isEmpty());
        assertEquals(3, model.state().inbox().allRows().size());
    }

    @Test
    void shiftIMarksReadAsGitHubsInboxDoes() {
        AppModel model = inbox();

        model.update(Command.ASSIGNEES);

        assertEquals(
                InboxOperation.READ,
                model.state().inbox().triage().proposed().orElseThrow().operation());
    }

    @Test
    void markingReadLeavesOutTheThreadsAlreadyRead() {
        AppModel model = inbox();
        // c lists unread threads only: one marked read then leaves the list
        Effect.LoadInbox unread = assertInstanceOf(Effect.LoadInbox.class, model.update(Command.CHANGE_SCOPE));
        model.onInbox(unread.requestId(), model.state().inbox().allRows());
        model.update(Command.MARK);
        model.update(Command.END);
        model.update(Command.MARK);
        assertEquals(2, model.state().inbox().triage().marked().size());

        model.update(Command.ASSIGN);
        Inbox.Triage.Proposal proposal =
                model.state().inbox().triage().proposed().orElseThrow();
        assertEquals(InboxOperation.READ, proposal.operation());
        assertEquals(List.of(REVIEW), proposal.threads());

        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        assertInstanceOf(
                Effect.LoadInbox.class,
                model.onInboxDone(new InboxResult(
                        run.requestId(),
                        InboxOperation.READ,
                        List.of(new InboxResult.Outcome("101", REVIEW.title(), true, "")))));
        // Only unread threads are listed: the one marked read leaves the list and the marks, as r would show it
        Inbox inbox = model.state().inbox();
        assertEquals(List.of(MENTION, RELEASE), inbox.allRows());
        assertEquals(List.of(RELEASE), inbox.triage().marked());
        assertEquals(1, inbox.unread());
    }

    @Test
    void markingReadKeepsTheThreadInTheListAsRead() {
        AppModel model = inbox();
        assertFalse(model.state().inbox().unreadOnly());

        model.update(Command.ASSIGN);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        model.onInboxDone(new InboxResult(
                run.requestId(),
                InboxOperation.READ,
                List.of(new InboxResult.Outcome("101", REVIEW.title(), true, ""))));
        Inbox inbox = model.state().inbox();
        assertEquals(3, inbox.allRows().size());
        assertFalse(inbox.allRows().getFirst().unread());
        assertEquals(1, inbox.unread());
    }

    @Test
    void leavingTheInboxDropsTheSummaryOfAFinishedChange() {
        AppModel model = inbox();
        model.update(Command.EDIT_TITLE);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        model.onInboxDone(new InboxResult(
                run.requestId(),
                InboxOperation.DONE,
                List.of(new InboxResult.Outcome("101", REVIEW.title(), true, ""))));
        assertTrue(model.state().inbox().triage().note().isPresent());

        model.update(Command.SHOW_DASHBOARD);
        model.update(Command.SHOW_INBOX);

        assertEquals(Screen.INBOX, model.state().screen());
        assertTrue(model.state().inbox().triage().note().isEmpty());
    }

    @Test
    void aChangeThatFailedEverywhereDoesNotReadTheInboxAgain() {
        AppModel model = inbox();
        model.update(Command.EDIT_TITLE);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        assertEquals(
                Effect.NONE,
                model.onInboxDone(new InboxResult(
                        run.requestId(),
                        InboxOperation.DONE,
                        List.of(new InboxResult.Outcome("101", REVIEW.title(), false, "Not Found")))));
        assertEquals(3, model.state().inbox().allRows().size());
    }

    @Test
    void markingReadAThreadAlreadyReadIsRefusedAsInformation() {
        AppModel model = inbox();
        model.update(Command.END);
        model.update(Command.ASSIGN);
        assertTrue(model.state().inbox().triage().proposed().isEmpty());
        assertTrue(model.state().inbox().triage().note().orElseThrow().info());
    }

    @Test
    void aThreadTheChangeSucceededOnIsUnmarkedAndAFailedOneStaysMarked() {
        AppModel model = inbox();
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertEquals(List.of(REVIEW, MENTION), model.state().inbox().triage().marked());
        model.update(Command.MERGE);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));

        model.onInboxDone(new InboxResult(
                run.requestId(),
                InboxOperation.UNSUBSCRIBE,
                List.of(
                        new InboxResult.Outcome(REVIEW.id(), REVIEW.title(), true, ""),
                        new InboxResult.Outcome(MENTION.id(), MENTION.title(), false, "Not Found"))));

        Inbox inbox = model.state().inbox();
        assertEquals(3, inbox.allRows().size(), "the threads stay listed");
        assertEquals(List.of(MENTION), inbox.triage().marked());
    }

    @Test
    void unsubscribeKeepsTheThreadAndAFailureSaysWhy() {
        AppModel model = inbox();
        model.update(Command.MERGE);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        assertEquals(InboxOperation.UNSUBSCRIBE, run.operation());
        // Another key is refused while it runs
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().inbox().triage().proposed().isEmpty());

        model.onInboxDone(new InboxResult(
                run.requestId(),
                InboxOperation.UNSUBSCRIBE,
                List.of(new InboxResult.Outcome("101", REVIEW.title(), false, "Not Found"))));
        Inbox inbox = model.state().inbox();
        assertEquals(3, inbox.allRows().size());
        AppState.OpenRepo.Note note = inbox.triage().note().orElseThrow();
        assertFalse(note.ok());
        assertTrue(note.text().contains("Not Found"), note.text());
    }

    @Test
    void enterOpensAPullRequestWithoutChangingTheThreadAndEscComesBack() {
        AppModel model = inbox();
        Effect effect = model.update(Command.OPEN);
        assertFalse(
                effect instanceof Effect.RunInbox
                        || (effect instanceof Effect.Batch batch
                                && batch.effects().stream().anyMatch(Effect.RunInbox.class::isInstance)),
                "opening a thread changes nothing on GitHub");
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
        assertTrue(model.state().inbox().allRows().getFirst().unread());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void enterOpensAnIssueOnItsScreen() {
        AppModel model = inbox();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(DOTFILES, model.state().open().repo());
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
    }

    /** A release thread whose subject links release {@code id}, the only thread of the inbox. */
    static AppModel inboxWithRelease(long id) {
        return inbox(List.of(
                thread("104", GH_LUNA, Notification.Subject.RELEASE, (int) id, "v1.1.0", "subscribed", true, 2)));
    }

    static long releasesRead(Effect effect) {
        return assertInstanceOf(Effect.Batch.class, effect).effects().stream()
                .filter(Effect.LoadReleases.class::isInstance)
                .map(load -> ((Effect.LoadReleases) load).requestId())
                .findFirst()
                .orElseThrow();
    }

    @Test
    void enterOnAReleaseOpensItOnTheReleasesTabAndEscComesBackToTheInbox() {
        AppModel model = inboxWithRelease(2);
        long id = releasesRead(model.update(Command.OPEN));
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Section.RELEASES, model.state().open().work().section());
        assertTrue(model.state().open().work().popup().isEmpty(), "nothing opens before the releases are read");

        assertEquals(Effect.NONE, model.onReleases(id, ReleasesTest.releases()));
        RepoPopup.ReleasePage page = assertInstanceOf(
                RepoPopup.ReleasePage.class, model.state().open().work().popup().orElseThrow());
        assertEquals("v1.1.0", page.release().tag());
        assertEquals(
                "v1.1.0",
                model.state().open().work().releases().selected().orElseThrow().tag());
        assertTrue(model.state().inbox().allRows().getFirst().unread(), "opening a thread changes nothing");
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "close")));

        // Esc closes the release onto the tab, the cursor still on it; Esc again goes back to the inbox
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(
                "v1.1.0",
                model.state().open().work().releases().selected().orElseThrow().tag());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to inbox")));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void aReleaseOlderThanTheOnesListedIsReadByItsId() {
        AppModel model = inboxWithRelease(99);
        long id = releasesRead(model.update(Command.OPEN));

        Effect.LoadRelease load =
                assertInstanceOf(Effect.LoadRelease.class, model.onReleases(id, ReleasesTest.releases()));
        assertEquals(99, load.id());
        assertEquals(GH_LUNA, load.repo());
        assertTrue(model.state().open().work().popup().isEmpty());

        model.onRelease(load.requestId(), ReleasesTest.release(99, "v0.1.0", "First", false, false, false, 400));
        RepoPopup.ReleasePage page = assertInstanceOf(
                RepoPopup.ReleasePage.class, model.state().open().work().popup().orElseThrow());
        assertEquals("v0.1.0", page.release().tag());

        // it joins the list, so closing it leaves the cursor on it
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                "v0.1.0",
                model.state().open().work().releases().selected().orElseThrow().tag());
        assertEquals(5, model.state().open().work().releases().allRows().size());

        // a later read of the tab does not look for the release a second time
        assertTrue(model.state().open().work().releases().target().isEmpty());
    }

    @Test
    void aReleaseGitHubCannotFindSaysSoOnTheTab() {
        AppModel model = inboxWithRelease(99);
        long id = releasesRead(model.update(Command.OPEN));
        Effect.LoadRelease load =
                assertInstanceOf(Effect.LoadRelease.class, model.onReleases(id, ReleasesTest.releases()));

        model.onReleaseFailure(load.requestId(), "Not Found");
        AppState.OpenRepo.Note note =
                model.state().open().work().releases().notice().orElseThrow();
        assertFalse(note.ok());
        assertEquals(Section.RELEASES, model.state().open().work().section());
    }

    @Test
    void aReleaseLeftForAnotherTabDoesNotOpenOverIt() {
        AppModel model = inboxWithRelease(2);
        long id = releasesRead(model.update(Command.OPEN));
        model.update(Command.TAB_PULLS);

        model.onReleases(id, ReleasesTest.releases());
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(
                "v1.1.0",
                model.state().open().work().releases().selected().orElseThrow().tag());
    }

    @Test
    void enterOnAReleaseWithoutAnIdDoesNotOpenTheBrowserButODoes() {
        AppModel model = inbox();
        model.update(Command.END);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/releases", open.url());
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void cListsUnreadThreadsOnlyThenTheReadOnesAgain() {
        AppModel model = inbox();
        assertFalse(model.state().inbox().unreadOnly());
        Effect.LoadInbox load = assertInstanceOf(Effect.LoadInbox.class, model.update(Command.CHANGE_SCOPE));
        assertTrue(load.unreadOnly());
        assertTrue(model.state().inbox().unreadOnly());
        load = assertInstanceOf(Effect.LoadInbox.class, model.update(Command.CHANGE_SCOPE));
        assertFalse(load.unreadOnly());
    }

    @Test
    void theFilterKnowsUnreadReasonAndKind() {
        AppModel model = inbox();
        model.update(Command.START_FILTER);
        for (char c : "is:unread reason:mention".toCharArray()) {
            model.update(new Action.Type(c));
        }
        assertEquals(List.of(MENTION), model.state().inbox().rows());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(3, model.state().inbox().rows().size());

        model.update(Command.START_FILTER);
        for (char c : "-is:pr dotfiles".toCharArray()) {
            model.update(new Action.Type(c));
        }
        assertEquals(List.of(MENTION), model.state().inbox().rows());
    }

    @Test
    void ctrlAMarksEveryThreadForOneChangeThenUnmarksThem() {
        AppModel model = inbox();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);

        assertEquals(Effect.NONE, model.update(Command.MARK_ALL));
        assertEquals(
                Set.of(REVIEW, MENTION, RELEASE),
                Set.copyOf(model.state().inbox().triage().marked()));
        assertEquals(3, model.state().inbox().triage().marked().size(), "one marked before is not marked twice");
        assertEquals(MENTION, model.state().inbox().selected().orElseThrow());

        model.update(Command.MARK_ALL);
        assertTrue(model.state().inbox().triage().marked().isEmpty());

        model.update(Command.MARK_ALL);
        model.update(Command.EDIT_TITLE);
        // While the change waits, Ctrl+A cannot change what the confirmation names
        model.update(Command.MARK_ALL);
        Effect.RunInbox run = assertInstanceOf(Effect.RunInbox.class, model.update(Command.OPEN));
        assertEquals(List.of(REVIEW, MENTION, RELEASE), run.threads());
    }

    @Test
    void ctrlAMarksOnlyWhatTheFilterShowsAndKeepsTheOtherMarks() {
        AppModel model = inbox();
        model.update(Command.MARK);
        model.update(Command.START_FILTER);
        for (char c : "dotfiles".toCharArray()) {
            model.update(new Action.Type(c));
        }
        // Still typing the keyword
        model.update(Command.MARK_ALL);
        assertEquals(List.of(REVIEW, MENTION), model.state().inbox().triage().marked());

        model.update(Command.MARK_ALL);
        assertEquals(List.of(REVIEW), model.state().inbox().triage().marked());
    }

    @Test
    void ctrlAOnAnEmptyInboxDoesNothing() {
        AppModel model = inbox(List.of());
        assertEquals(Effect.NONE, model.update(Command.MARK_ALL));
        assertTrue(model.state().inbox().triage().marked().isEmpty());
    }

    @Test
    void aSortKeepsTheCursorOnItsThread() {
        AppModel model = inbox();
        model.update(Command.MOVE_DOWN);
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(InboxSort.OLDEST, model.state().inbox().sort());
        assertEquals(MENTION, model.state().inbox().selected().orElseThrow());
    }

    @Test
    void aRefusedTokenSaysHowToFixIt() throws IOException {
        AppModel model = inbox();
        model.update(Command.REFRESH);
        model.onInboxFailure(
                model.state().inbox().requestId(),
                "GitHub refused the inbox to this token. It needs a classic token with the notifications scope.");
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("refused the inbox"), frame);
        // The threads read before stay
        assertEquals(3, model.state().inbox().allRows().size());
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), width, height), width, height));
    }

    @Test
    void inbox80x24() throws IOException {
        AppModel model = inbox(List.of(REVIEW, MENTION));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        ScreensGoldenTest.assertGolden("inbox-80x24.txt", model, 80, 24);
    }

    @Test
    void inboxDoneAwaitingEnter80x24() throws IOException {
        AppModel model = inbox(List.of(REVIEW, MENTION));
        model.update(Command.EDIT_TITLE);
        ScreensGoldenTest.assertGolden("inbox-done-80x24.txt", model, 80, 24);
    }

    @Test
    void inboxOnASmallTerminal60x16() throws IOException {
        ScreensGoldenTest.assertGolden("inbox-60x16.txt", inbox(List.of(REVIEW, MENTION)), 60, 16);
    }

    @Test
    void inboxWithTheReadThreadsToo80x24() throws IOException {
        ScreensGoldenTest.assertGolden("inbox-all-80x24.txt", inbox(), 80, 24);
    }

    @Test
    void inboxWithUnreadThreadsOnly80x24() throws IOException {
        AppModel model = inbox();
        Effect.LoadInbox load = (Effect.LoadInbox) model.update(Command.CHANGE_SCOPE);
        model.onInbox(load.requestId(), List.of(REVIEW, MENTION));
        ScreensGoldenTest.assertGolden("inbox-unread-80x24.txt", model, 80, 24);
    }

    @Test
    void inboxOnlyOpensOneExactDiscussion() {
        for (int count : List.of(0, 1, 2)) {
            var model = started(
                    List.of(thread("1", GH_LUNA, Notification.Subject.DISCUSSION, 0, "Question", "mention", true, 3)));
            model.update(Command.SHOW_INBOX);
            model.update(Command.OPEN);
            var find = assertInstanceOf(
                    Effect.FindDiscussion.class,
                    model.onRepoInfo(model.state().open().requestId(), DiscussionFixtures.enabled()));
            var rows = IntStream.range(0, count)
                    .mapToObj(i -> DiscussionFixtures.discussion(12 + i, "Question", DiscussionFixtures.QUESTIONS))
                    .toList();
            var effect = model.discussions()
                    .foundTitle(find.requestId(), find.title(), DiscussionFixtures.page(rows, count, ""));
            if (count == 1)
                assertEquals(
                        12,
                        assertInstanceOf(Effect.LoadDiscussion.class, effect).number());
            else {
                assertTrue(model.state().open().work().discussion().isEmpty());
                assertEquals(
                        "Question",
                        model.state().open().work().discussions().filter().keyword());
            }
            if (count == 1) {
                model.update(Command.CLOSE_OVERLAY);
                assertEquals(Screen.INBOX, model.state().screen());
            }
        }
    }
}
