package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.DiffText.Side;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The review threads of a pull request in its diff, and the review comment {@code c} posts on a line or a range. */
class ReviewThreadsTest {

    private static final String PATH = "src/main/java/App.java";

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

    private static final Instant MAY = Instant.parse("2026-05-04T10:00:00Z");

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static ReviewThread thread(
            String id,
            int line,
            int original,
            boolean resolved,
            boolean outdated,
            Optional<String> commit,
            String... bodies) {
        List<ReviewThread.Note> notes = IntStream.range(0, bodies.length)
                .mapToObj(index -> new ReviewThread.Note(index + 1, index == 0 ? "bob" : "alice", MAY, bodies[index]))
                .toList();
        return new ReviewThread(id, PATH, resolved, outdated, false, line, 0, original, commit, notes);
    }

    /** A thread on line 12, answered once, and an outdated one whose line is gone. */
    private static final List<ReviewThread> THREADS = List.of(
            thread("T1", 12, 12, false, false, Optional.of("abc123"), "Why more()?", "It counts twice"),
            thread("T2", 0, 5, true, true, Optional.of("old999"), "Rename this"));

    private static AppModel openDiff() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP));
        model.onReviewThreads(load.threadsId(), THREADS);
        return model;
    }

    private static PullPopup shown(AppModel model) {
        return model.state().open().work().pull().orElseThrow().shownPopup().orElseThrow();
    }

    private static PullPopup.Diff diff(AppModel model) {
        return (PullPopup.Diff) shown(model);
    }

    private static DiffText.Layout layout(AppModel model) {
        return DiffText.layout(diff(model), AppView.readerTextWidth(80), true);
    }

    /** The row that shows {@code line} on {@code side}. */
    private static int rowOf(AppModel model, Side side, int line) {
        DiffText.Layout layout = layout(model);
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.anchorAt(row)
                        .filter(anchor -> anchor.side() == side && anchor.line() == line)
                        .isPresent())
                .findFirst()
                .orElseThrow();
    }

    private static int rowWith(DiffText.Layout layout, String text) {
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.rows().get(row).text().contains(text))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No row with " + text));
    }

    private static void moveTo(AppModel model, int row) {
        while (diff(model).cursor() < row) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void theDiffReadsItsThreadsAndShowsEachUnderItsLineWithItsReplies() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        assertTrue(load.threadsId() != load.requestId(), "the threads are answered apart from the files");
        model.onDiff(load.requestId(), List.of(APP));
        model.onReviewThreads(load.threadsId(), THREADS);

        DiffText.Layout layout = layout(model);
        int line = rowOf(model, Side.RIGHT, 12);
        assertTrue(
                layout.rows().get(line + 1).text().contains("● bob · 2026-05-04"),
                layout.rows().toString());
        assertEquals(DiffText.Kind.COMMENT, layout.rows().get(line + 2).kind());
        assertTrue(layout.rows().get(line + 2).text().contains("Why more()?"));
        assertTrue(layout.rows().get(line + 3).text().contains("↳ alice"));
        assertTrue(layout.rows().get(line + 4).text().contains("It counts twice"));

        int outdated = rowWith(layout, "Rename this");
        assertTrue(outdated < layout.fileStarts().getFirst(), "an outdated thread is above the files");
        assertTrue(layout.rows().get(outdated - 2).text().contains("resolved · outdated"));
        assertTrue(layout.rows().get(outdated - 1).text().contains("on " + PATH + " line 5"));
        assertTrue(frame(model).contains("2 threads, 1 resolved"), frame(model));
    }

    @Test
    void anAnswerForAnotherDiffIsIgnoredAndAFailureIsShown() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP));
        model.onReviewThreads(load.threadsId() + 100, THREADS);
        assertTrue(diff(model).threads().orElseThrow().threads().isEmpty());

        model.onReviewThreadsFailure(load.threadsId(), "rate limited");
        assertTrue(frame(model).contains("Cannot read the review threads: rate limited"), frame(model));
    }

    @Test
    void theCursorStaysOnItsLineWhenTheThreadsArrive() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP));
        moveTo(model, rowOf(model, Side.RIGHT, 13));
        model.onReviewThreads(load.threadsId(), THREADS);
        assertEquals(
                13,
                layout(model).anchorAt(diff(model).cursor()).orElseThrow().line(),
                "the thread above did not push the cursor off its line");
    }

    @Test
    void cOnALinePostsAReviewCommentOnTheHeadAfterEnterInTheConfirmation() {
        AppModel model = openDiff();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "comment")));
        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE, 10, 80, 24), "the index is no line");
        assertInstanceOf(PullPopup.Diff.class, shown(model));

        moveTo(model, rowOf(model, Side.LEFT, 11));
        int cursor = diff(model).cursor();
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        PullPopup.ReviewCompose compose = assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));
        assertEquals("abc123", compose.commitId(), "the whole diff is the head's");
        assertTrue(frame(model).contains("App.java old line 11"), frame(model));

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(frame(model).contains("Nothing to post"), frame(model));
        type(model, "Keep old()");
        model.update(Command.SAVE);
        assertTrue(frame(model).contains("Comment on App.java old line 11 in pull request #42?"), frame(model));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.CommentOnPullDiff post = assertInstanceOf(Effect.CommentOnPullDiff.class, model.update(Command.OPEN));
        assertEquals(42, post.number());
        assertEquals("abc123", post.commitId());
        assertEquals(new PullClient.DiffLines(PATH, true, 11, true, 0), post.at());
        assertEquals("Keep old()", post.text());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a second Enter posts nothing more");

        Effect.LoadReviewThreads reread =
                assertInstanceOf(Effect.LoadReviewThreads.class, model.onReviewCommented(post.requestId()));
        assertEquals(cursor, diff(model).cursor(), "the diff comes back as it was");
        assertTrue(
                layout(model).rows().stream().anyMatch(row -> row.text().contains("Why more()?")),
                "the threads stay while they are read again");
        model.onReviewThreads(reread.requestId(), THREADS);
        assertEquals(
                PATH, layout(model).anchorAt(diff(model).cursor()).orElseThrow().path());
    }

    @Test
    void cOnARangeSendsItsFirstAndLastLines() {
        AppModel model = openDiff();
        moveTo(model, rowOf(model, Side.LEFT, 11));
        model.update(Command.MARK, 10, 80, 24);
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertTrue(frame(model).contains("App.java old line 11 to line 12"), frame(model));
        type(model, "Both");
        model.update(Command.SAVE);
        Effect.CommentOnPullDiff post = (Effect.CommentOnPullDiff) model.update(Command.OPEN);
        assertEquals(new PullClient.DiffLines(PATH, false, 12, true, 11), post.at());
    }

    @Test
    void aRefusedCommentKeepsItsTextAndEscAsksBeforeLosingIt() {
        AppModel model = openDiff();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        type(model, "Nit");
        model.update(Command.SAVE);
        Effect.CommentOnPullDiff post = (Effect.CommentOnPullDiff) model.update(Command.OPEN);
        model.onReviewCommentRefused(post.requestId(), "line must be part of the diff");
        PullPopup.ReviewCompose compose = assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));
        assertEquals(Optional.of("Nit"), compose.text());
        assertTrue(compose.writing());
        assertTrue(frame(model).contains("line must be part of the diff"), frame(model));

        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(PullPopup.ReviewCompose.class, shown(model), "Esc with text asks first");
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(PullPopup.Diff.class, shown(model));
    }

    @Test
    void theDiffOfACommitShowsTheThreadsStartedOnItAndCommentsOnThatCommit() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.VIEW_DIFF);
        Effect.LoadCommits commits = (Effect.LoadCommits) model.update(Command.NEXT_TAB);
        model.onCommits(
                commits.requestId(),
                List.of(new Commit("abc123", "Add more", "alice", MAY), new Commit("old999", "Old", "bob", MAY)));
        Effect opened = model.update(Command.OPEN);
        Effect.LoadCommitDiff load = Effects.find(opened, Effect.LoadCommitDiff.class);
        Effect.LoadReviewThreads threads = Effects.find(opened, Effect.LoadReviewThreads.class);
        assertEquals(42, threads.number());
        model.onDiff(load.requestId(), List.of(APP));
        model.onReviewThreads(threads.requestId(), THREADS);

        PullPopup.Diff diff = ((PullPopup.Commits) shown(model)).diff().orElseThrow();
        DiffText.Layout layout = DiffText.layout(diff, AppView.readerTextWidth(80), true);
        assertTrue(layout.rows().stream().anyMatch(row -> row.text().contains("Why more()?")));
        assertFalse(
                layout.rows().stream().anyMatch(row -> row.text().contains("Rename this")),
                "a thread started on another commit is not on this one");

        int row = IntStream.range(0, layout.rows().size())
                .filter(index -> layout.anchorAt(index)
                        .filter(anchor -> anchor.line() == 11 && anchor.side() == Side.RIGHT)
                        .isPresent())
                .findFirst()
                .orElseThrow();
        while (((PullPopup.Commits) shown(model)).diff().orElseThrow().cursor() < row) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        PullPopup.ReviewCompose compose = assertInstanceOf(PullPopup.ReviewCompose.class, shown(model));
        assertEquals("abc123", compose.commitId());
        type(model, "Here");
        model.update(Command.SAVE);
        Effect.CommentOnPullDiff post = (Effect.CommentOnPullDiff) model.update(Command.OPEN);
        assertEquals(new PullClient.DiffLines(PATH, false, 11, false, 0), post.at());
        assertInstanceOf(Effect.LoadReviewThreads.class, model.onReviewCommented(post.requestId()));
        assertTrue(((PullPopup.Commits) shown(model)).diff().isPresent(), "back on the commit's diff");
    }

    @Test
    void pullDiffThreads80x24() throws IOException {
        AppModel model = openDiff();
        moveTo(model, rowOf(model, Side.RIGHT, 11));
        ScreensGoldenTest.assertGolden("pull-diff-threads-80x24.txt", model, 80, 24);
    }

    @Test
    void reviewCompose80x24() throws IOException {
        AppModel model = openDiff();
        moveTo(model, rowOf(model, Side.RIGHT, 11));
        model.update(Command.MARK, 10, 80, 24);
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        type(model, "Could these two be one call?");
        ScreensGoldenTest.assertGolden("review-compose-80x24.txt", model, 80, 24);
    }
}
