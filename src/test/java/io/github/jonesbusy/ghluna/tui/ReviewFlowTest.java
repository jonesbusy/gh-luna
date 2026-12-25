package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.ReviewEvent;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.DiffText.Side;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * Replying in a review thread, resolving it, marking a file as viewed, and writing a review whose line comments wait
 * for it.
 */
class ReviewFlowTest {

    private static final String PATH = "src/main/java/App.java";
    private static final String OTHER = "README.md";

    private static final FileDiff APP = new FileDiff(
            PATH,
            "",
            "modified",
            3,
            2,
            Optional.of(String.join(
                    "\n",
                    "@@ -10,4 +10,5 @@ class App {",
                    "     void run() {",
                    "-        old();",
                    "+        thing();",
                    "+        more();",
                    "     }")));

    private static final FileDiff README =
            new FileDiff(OTHER, "", "modified", 1, 0, Optional.of("@@ -1,1 +1,2 @@\n # App\n+More words"));

    private static final Instant MAY = Instant.parse("2026-05-04T10:00:00Z");

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final ReviewThread THREAD = new ReviewThread(
            "T1",
            PATH,
            false,
            false,
            false,
            12,
            0,
            12,
            Optional.empty(),
            List.of(
                    new ReviewThread.Note(41, "bob", MAY, "Why more()?"),
                    new ReviewThread.Note(42, "alice", MAY, "It counts twice")));

    private static ReviewThread resolved() {
        return new ReviewThread("T1", PATH, true, false, false, 12, 0, 12, Optional.empty(), THREAD.comments());
    }

    private record Opened(AppModel model, Effect.LoadDiff load) {}

    private static Opened open(List<ReviewThread> threads) {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP, README));
        model.onReviewThreads(load.threadsId(), threads);
        model.onViewedFiles(
                load.viewedId(),
                new ViewedFiles("PR_1", Map.of(PATH, ViewedFiles.State.UNVIEWED, OTHER, ViewedFiles.State.VIEWED)));
        return new Opened(model, load);
    }

    /** On the pull request open in {@code model}: a line comment of a review kept, not sent, and the diff closed. */
    static void commentNotSent(AppModel model) {
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP, README));
        model.onReviewThreads(load.threadsId(), List.of());
        model.onViewedFiles(
                load.viewedId(),
                new ViewedFiles("PR_1", Map.of(PATH, ViewedFiles.State.UNVIEWED, OTHER, ViewedFiles.State.VIEWED)));
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.NEXT_TAB);
        type(model, "Later");
        model.update(Command.SAVE, 10, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
    }

    private static PullPopup shown(AppModel model) {
        return model.state().open().work().pull().orElseThrow().popup().orElseThrow();
    }

    private static PullPopup.Diff diff(AppModel model) {
        return (PullPopup.Diff) shown(model);
    }

    private static DiffText.Layout layout(AppModel model) {
        return DiffText.layout(diff(model), AppView.readerTextWidth(80), true);
    }

    private static int rowWith(DiffText.Layout layout, String text) {
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.rows().get(row).text().contains(text))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No row with " + text + " in " + layout.rows()));
    }

    private static int rowOf(AppModel model, Side side, int line) {
        DiffText.Layout layout = layout(model);
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.anchorAt(row)
                        .filter(anchor -> anchor.side() == side && anchor.line() == line)
                        .isPresent())
                .findFirst()
                .orElseThrow();
    }

    private static void moveTo(AppModel model, int row) {
        while (diff(model).cursor() < row) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
        while (diff(model).cursor() > row) {
            model.update(Command.MOVE_UP, 10, 80, 24);
        }
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    @Test
    void rOnAThreadRepliesToItsFirstCommentAfterEnterAndReadsTheThreadsAgain() {
        AppModel model = open(List.of(THREAD)).model();
        moveTo(model, rowWith(layout(model), "It counts twice"));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("R", "reply")));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "resolve")));

        model.update(Command.REPLY, 10, 80, 24);
        PullPopup.ReviewCompose compose = assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));
        assertEquals(THREAD, compose.replying().orElseThrow());
        type(model, "Fixed");
        assertEquals(Effect.NONE, model.update(Command.SAVE, 10, 80, 24), "Ctrl+S only proposes");
        assertTrue(frame(model).contains("Reply in the thread on App.java line 12"), frame(model));

        Effect.ReplyToReview reply = assertInstanceOf(Effect.ReplyToReview.class, model.update(Command.OPEN));
        assertEquals(41, reply.commentId(), "GitHub takes the thread's first comment");
        assertEquals("Fixed", reply.text());

        Effect done = model.onReviewCommented(reply.requestId());
        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, done);
        assertTrue(batch.effects().stream().anyMatch(Effect.LoadReviewThreads.class::isInstance), batch.toString());
        assertInstanceOf(PullPopup.Diff.class, shown(model), "the diff comes back");
    }

    /** The threads read again, beside the head: an unresolved thread can block the merge. */
    private static Effect.LoadReviewThreads blockedRead(Effect resolved) {
        assertTrue(Effects.find(resolved, Effect.LoadPull.class).parts().contains(PullScreen.Part.HEAD));
        return Effects.find(resolved, Effect.LoadReviewThreads.class);
    }

    @Test
    void xResolvesAThreadAfterEnterAndUnresolvesAResolvedOne() {
        AppModel model = open(List.of(THREAD)).model();
        moveTo(model, rowWith(layout(model), "Why more()?"));
        assertEquals(Effect.NONE, model.update(Command.CLOSE, 10, 80, 24), "x only proposes");
        assertTrue(frame(model).contains("Resolve the thread on App.java line 12"), frame(model));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.ResolveThread resolve = assertInstanceOf(Effect.ResolveThread.class, model.update(Command.OPEN));
        assertEquals("T1", resolve.threadId());
        assertTrue(resolve.resolve());
        Effect.LoadReviewThreads read = blockedRead(model.onThreadResolved(resolve.requestId()));
        model.onReviewThreads(read.requestId(), List.of(resolved()));
        assertTrue(diff(model).threads().orElseThrow().resolution().isEmpty());

        moveTo(model, rowWith(layout(model), "Why more()?"));
        model.update(Command.CLOSE, 10, 80, 24);
        assertTrue(frame(model).contains("Unresolve the thread"), frame(model));
        Effect.ResolveThread unresolve = assertInstanceOf(Effect.ResolveThread.class, model.update(Command.OPEN));
        assertFalse(unresolve.resolve());
    }

    @Test
    void aRefusedResolutionSaysWhyUntilEsc() {
        AppModel model = open(List.of(THREAD)).model();
        moveTo(model, rowWith(layout(model), "Why more()?"));
        model.update(Command.CLOSE, 10, 80, 24);
        Effect.ResolveThread resolve = (Effect.ResolveThread) model.update(Command.OPEN);
        model.onThreadResolveRefused(resolve.requestId(), "Resource not accessible");
        assertTrue(frame(model).contains("GitHub refused: Resource not accessible"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter does not try again");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(diff(model).threads().orElseThrow().resolution().isEmpty());
        assertInstanceOf(PullPopup.Diff.class, shown(model));
    }

    @Test
    void vMarksTheFileUnderTheCursorAsViewedAfterEnterAndTheDiffSaysSo() {
        AppModel model = open(List.of()).model();
        assertTrue(frame(model).contains("1/2 viewed"), frame(model));
        assertTrue(layout(model).rows().stream()
                .anyMatch(row -> row.text().contains(OTHER) && row.text().contains("✓ viewed")));

        moveTo(model, rowOf(model, Side.RIGHT, 11));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("v", "viewed")));
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF, 10, 80, 24));
        assertTrue(frame(model).contains("Mark " + PATH + " as viewed"), frame(model));

        Effect.MarkFileViewed mark = assertInstanceOf(Effect.MarkFileViewed.class, model.update(Command.OPEN));
        assertEquals("PR_1", mark.pullId());
        assertEquals(PATH, mark.path());
        assertTrue(mark.viewed());
        int cursor = diff(model).cursor();
        model.onFileViewed(mark.requestId());
        assertEquals(
                ViewedFiles.State.VIEWED, diff(model).viewed().orElseThrow().of(PATH));
        assertEquals(cursor, diff(model).cursor(), "the file header grew, the cursor did not move off its line");
        assertTrue(frame(model).contains("2/2 viewed"), frame(model));

        model.update(Command.VIEW_DIFF, 10, 80, 24);
        Effect.MarkFileViewed unmark = assertInstanceOf(Effect.MarkFileViewed.class, model.update(Command.OPEN));
        assertFalse(unmark.viewed(), "v on a viewed file unmarks it");
    }

    @Test
    void aCommitsDiffHasNoViewedState() {
        Opened opened = open(List.of());
        AppModel model = opened.model();
        assertTrue(diff(model).viewed().isPresent());
        model.onViewedFiles(opened.load().viewedId() + 100, new ViewedFiles("X", Map.of()));
        assertEquals(
                "PR_1", diff(model).viewed().orElseThrow().files().orElseThrow().pullId(), "a stale answer");
    }

    @Test
    void aCommentKeptForTheReviewWaitsInTheDiffAndGoesWithTheReview() {
        AppModel model = open(List.of()).model();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        PullPopup.ReviewCompose compose = assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));
        assertTrue(compose.reviewable());
        assertFalse(compose.toReview(), "the first comment is posted on its own unless Tab says otherwise");
        model.update(Command.NEXT_TAB);
        type(model, "Rename more()");
        assertEquals(Effect.NONE, model.update(Command.SAVE, 10, 80, 24), "nothing is sent");
        assertInstanceOf(PullPopup.Diff.class, shown(model));
        assertEquals(1, pull(model).pending().size());
        int pending = rowWith(layout(model), "your review · pending");
        assertTrue(layout(model).rows().get(pending + 1).text().contains("Rename more()"));
        assertTrue(frame(model).contains("1 in your review"), frame(model));

        // A second comment starts kept for the review, as one is being written
        moveTo(model, rowOf(model, Side.RIGHT, 11));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertTrue(((PullPopup.ReviewCompose) shown(model)).toReview());
        model.update(Command.CLOSE_OVERLAY);

        // The pending comments outlive the diff
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty());
        Effect.LoadDiff again = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(again.requestId(), List.of(APP, README));
        assertEquals(1, diff(model).threads().orElseThrow().pending().size());

        model.update(Command.RESET, 10, 80, 24);
        PullPopup.Review review = assertInstanceOf(PullPopup.Review.class, shown(model));
        assertEquals(ReviewEvent.COMMENT, review.event());
        model.update(Command.NEXT_TAB);
        assertEquals(ReviewEvent.APPROVE, ((PullPopup.Review) shown(model)).event());
        type(model, "Looks good");
        model.update(Command.SAVE, 10, 80, 24);
        assertTrue(frame(model).contains("approve, with 1"), frame(model));

        Effect.SubmitReview submit = assertInstanceOf(Effect.SubmitReview.class, model.update(Command.OPEN));
        assertEquals(ReviewEvent.APPROVE, submit.event());
        assertEquals("Looks good", submit.text());
        assertEquals(1, submit.comments().size());
        assertEquals(PATH, submit.comments().getFirst().at().path());
        assertEquals(12, submit.comments().getFirst().at().line());
        assertEquals("Rename more()", submit.comments().getFirst().body());
        assertEquals(pull(model).head().orElseThrow().headSha(), submit.commitId());

        Effect.Batch done = assertInstanceOf(Effect.Batch.class, model.onReviewSubmitted(submit.requestId()));
        Effect.LoadReviewThreads threads = done.effects().stream()
                .filter(Effect.LoadReviewThreads.class::isInstance)
                .map(Effect.LoadReviewThreads.class::cast)
                .findFirst()
                .orElseThrow();
        assertTrue(pull(model).pending().isEmpty());
        assertInstanceOf(PullPopup.Diff.class, shown(model), "the review goes back to the diff it came from");
        assertEquals(
                1,
                diff(model).threads().orElseThrow().pending().size(),
                "the sent comment stays under its line until it comes back as a thread");

        model.onReviewThreads(threads.requestId(), List.of(THREAD));
        assertTrue(diff(model).threads().orElseThrow().pending().isEmpty());
    }

    @Test
    void ePendingCommentEditsItAndDeleteDropsItWithoutAskingGitHub() {
        AppModel model = open(List.of()).model();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.NEXT_TAB);
        type(model, "Typo");
        model.update(Command.SAVE, 10, 80, 24);

        moveTo(model, rowWith(layout(model), "Typo"));
        model.update(Command.EDIT_TITLE, 10, 80, 24);
        assertTrue(((PullPopup.ReviewCompose) shown(model)).amending().isPresent());
        type(model, "s");
        assertEquals(Effect.NONE, model.update(Command.SAVE, 10, 80, 24));
        assertEquals("Typos", pull(model).pending().getFirst().body());

        moveTo(model, rowWith(layout(model), "Typos"));
        assertEquals(Effect.NONE, model.update(Command.DELETE, 10, 80, 24));
        assertTrue(pull(model).pending().isEmpty());
        assertTrue(diff(model).threads().orElseThrow().pending().isEmpty());
    }

    @Test
    void wOnThePullRequestWritesAReviewAndARefusalKeepsTheText() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("w", "review")));
        model.update(Command.RESET);
        assertInstanceOf(PullPopup.Review.class, shown(model));

        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        assertEquals(ReviewEvent.REQUEST_CHANGES, ((PullPopup.Review) shown(model)).event());
        model.update(Command.SAVE, 10, 80, 24);
        PullPopup.Review refused = (PullPopup.Review) shown(model);
        assertFalse(refused.proposed(), "requesting changes needs a summary");
        assertTrue(refused.note().orElseThrow().contains("needs a summary"));

        type(model, "Please split this");
        model.update(Command.SAVE, 10, 80, 24);
        Effect.SubmitReview submit = assertInstanceOf(Effect.SubmitReview.class, model.update(Command.OPEN));
        assertTrue(submit.comments().isEmpty());
        model.onReviewRefused(submit.requestId(), "Can not request changes on your own pull request");
        PullPopup.Review back = (PullPopup.Review) shown(model);
        assertEquals("Please split this", back.text().orElseThrow());
        assertTrue(frame(model).contains("Can not request changes"), frame(model));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((PullPopup.Review) shown(model)).discarding(), "Esc with text asks first");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty(), "back on the pull request");
    }

    @Test
    void aCommentWithNothingToSendIsRefused() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.RESET);
        model.update(Command.SAVE, 10, 80, 24);
        assertTrue(((PullPopup.Review) shown(model)).note().orElseThrow().startsWith("Nothing to send"));
    }

    @Test
    void escAsksOnceBeforeLeavingAPullRequestWithCommentsNotSent() {
        AppModel model = open(List.of()).model();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.NEXT_TAB);
        type(model, "Later");
        model.update(Command.SAVE, 10, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(pull(model).popup().isEmpty());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isPresent(), "the first Esc only warns");
        assertTrue(pull(model).note().orElseThrow().text().contains("not sent"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty(), "the second leaves");
    }

    @Test
    void tabWarnsBeforeLeavingAPullRequestWithCommentsNotSentToo() {
        AppModel model = open(List.of()).model();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.NEXT_TAB);
        type(model, "Later");
        model.update(Command.SAVE, 10, 80, 24);
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.NEXT_TAB);
        assertEquals(1, pull(model).pending().size(), "the first key only warns");
        assertTrue(pull(model).note().orElseThrow().text().contains("not sent"));
    }

    @Test
    void theReviewOpensWhileAnotherChangeRuns() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.APPROVE);
        model.update(Command.OPEN);
        assertTrue(pull(model).running().isPresent());

        model.update(Command.RESET);

        assertInstanceOf(
                PullPopup.Review.class, pull(model).shownPopup().orElseThrow(), "what takes the keys is on screen");
    }

    @Test
    void theThreadsThatArriveWhileACommentIsWrittenAreThereOnceItCloses() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP, README));
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));

        model.onReviewThreads(load.threadsId(), List.of(THREAD));
        assertInstanceOf(PullPopup.ReviewCompose.class, shown(model), "the composer stays");
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(
                List.of(THREAD), diff(model).threads().orElseThrow().threads().orElseThrow());
    }

    @Test
    void theDiffThatArrivesUnderAReviewIsThereOnceItCloses() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.update(Command.RESET, 10, 80, 24);
        assertInstanceOf(PullPopup.Review.class, shown(model));

        model.onDiff(load.requestId(), List.of(README));
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(List.of(README), diff(model).files().orElseThrow());
    }
}
