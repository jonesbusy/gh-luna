package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.DiffText.Side;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The comments of a commit in its diff, from the commit history, and a new one on a line or on the whole commit. */
class CommitCommentsTest {

    private static final String PATH = "src/App.java";

    private static final Commit COMMIT =
            new Commit("0123456789abcdef", "Add the thing", "alice", TestClock.NOW.minus(Duration.ofHours(2)));

    private static final FileDiff FILE = new FileDiff(
            PATH,
            "",
            "modified",
            2,
            1,
            Optional.of(String.join(
                    "\n",
                    "@@ -10,3 +10,4 @@",
                    "     void run() {",
                    "-        old();",
                    "+        thing();",
                    "+        more();")));

    /** On new line 11, position 3. */
    private static final CommitComment ON_LINE = new CommitComment(
            2,
            "bob",
            TestClock.NOW.minus(Duration.ofHours(1)),
            "Why this?",
            Optional.of(new CommitComment.Place(PATH, 3, 11)));

    private static final CommitComment ON_COMMIT =
            new CommitComment(1, "carol", TestClock.NOW.minus(Duration.ofHours(1)), "Nice work", Optional.empty());

    private static final CommitComment ELSEWHERE = new CommitComment(
            3,
            "dave",
            TestClock.NOW.minus(Duration.ofMinutes(5)),
            "Old line",
            Optional.of(new CommitComment.Place("docs/old.md", 9, 4)));

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private record Opened(AppModel model, Effect.LoadCommitDiff files, Effect.LoadCommitComments comments) {}

    /** The history of a clone, with the diff of its only commit opened and its files read. */
    private static Opened opened() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(history.requestId(), new PullClient.CommitPage(List.of(COMMIT), false));
        Effect opening = model.update(Command.OPEN);
        Effect.LoadCommitDiff files = Effects.find(opening, Effect.LoadCommitDiff.class);
        Effect.LoadCommitComments comments = Effects.find(opening, Effect.LoadCommitComments.class);
        model.onDiff(files.requestId(), List.of(FILE));
        return new Opened(model, files, comments);
    }

    private static PullPopup.Diff diff(AppModel model) {
        RepoPopup.History history = assertInstanceOf(
                RepoPopup.History.class, model.state().open().work().popup().orElseThrow());
        return history.commits().diff().orElseThrow();
    }

    private static DiffText.Layout layout(AppModel model) {
        return DiffText.layout(diff(model), AppView.readerTextWidth(80), true);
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
    }

    private static RepoPopup.CommitCompose compose(AppModel model) {
        return assertInstanceOf(
                RepoPopup.CommitCompose.class,
                model.state().open().work().popup().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void aCommitsDiffReadsItsCommentsBesideItsFiles() {
        Opened opened = opened();
        assertEquals(COMMIT.sha(), opened.comments().sha());
        assertEquals(PullFixtures.GH_LUNA, opened.comments().repo());
        assertNotEquals(opened.files().requestId(), opened.comments().requestId());
        assertTrue(frame(opened.model()).contains("Reading the commit's comments"));
    }

    @Test
    void aLineCommentShowsUnderItsLineAndTheOthersAboveTheFiles() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.onCommitComments(opened.comments().requestId(), List.of(ON_COMMIT, ON_LINE, ELSEWHERE));

        DiffText.Layout layout = layout(model);
        List<String> rows = layout.rows().stream().map(DiffText.Row::text).toList();
        int line = rowOf(model, Side.RIGHT, 11);
        assertEquals(DiffText.Kind.COMMENT_HEAD, layout.rows().get(line + 1).kind());
        assertTrue(rows.get(line + 1).contains("bob"), rows.get(line + 1));
        assertEquals("  │ Why this?", rows.get(line + 2));
        assertTrue(layout.anchorAt(line + 1).isEmpty(), "a comment is no line to comment on");

        assertEquals("▌ 2 comments on the commit", rows.get(0));
        assertTrue(rows.get(1).contains("carol"), rows.get(1));
        assertTrue(rows.contains("  │ Nice work"));
        assertTrue(
                rows.stream().anyMatch(row -> row.contains("dave") && row.contains("on docs/old.md line 4")),
                "a comment on a line the diff does not show names its line");
        assertTrue(rows.indexOf("  │ Old line") < layout.fileStarts().getFirst());

        assertTrue(frame(model).contains("· 3 comments"), frame(model));
    }

    @Test
    void theCursorStaysOnItsLineWhenTheCommentsArriveAboveIt() {
        Opened opened = opened();
        AppModel model = opened.model();
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.onCommitComments(opened.comments().requestId(), List.of(ON_COMMIT, ON_LINE));
        assertEquals(
                Optional.of(12), layout(model).anchorAt(diff(model).cursor()).map(DiffText.Anchor::line));
    }

    @Test
    void anAnswerForAnotherReadIsDroppedAndAFailureSaysWhy() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.onCommitComments(opened.comments().requestId() + 100, List.of(ON_COMMIT));
        assertTrue(diff(model).comments().orElseThrow().comments().isEmpty());

        model.onCommitCommentsFailure(opened.comments().requestId(), "Not Found");
        assertTrue(frame(model).contains("Cannot read the commit's comments: Not Found"), frame(model));
        assertTrue(diff(model).files().isPresent(), "the files still show");
    }

    @Test
    void cOnALineWritesACommentThatEnterPostsOnThatLine() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.onCommitComments(opened.comments().requestId(), List.of(ON_COMMIT));
        int line = rowOf(model, Side.RIGHT, 11);
        moveTo(model, line);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "comment")));
        assertTrue(frame(model).contains("c comment"), "the popup names the key too");

        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE, 10, 80, 24));
        assertEquals("src/App.java line 11", compose(model).where());
        assertTrue(model.state().editingText());
        type(model, "Rename this");
        assertTrue(frame(model).contains("Rename this"), frame(model));

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(compose(model).proposed());
        String confirm = frame(model);
        assertTrue(confirm.contains("Comment on src/App.java line 11 of the commit 0123456"), confirm);

        Effect.CommentOnCommit post = assertInstanceOf(Effect.CommentOnCommit.class, model.update(Command.OPEN));
        assertEquals(COMMIT.sha(), post.sha());
        assertEquals("Rename this", post.text());
        assertEquals(Optional.of(new CommitComment.Place(PATH, 3, 11)), post.place());
        assertTrue(compose(model).running().isPresent());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY), "nothing stops a post on its way");

        Effect.LoadCommitComments again =
                assertInstanceOf(Effect.LoadCommitComments.class, model.onCommitCommented(post.requestId()));
        assertEquals(COMMIT.sha(), again.sha());
        assertEquals(line, diff(model).cursor(), "back on the line commented on");
        assertEquals(
                Optional.of(List.of(ON_COMMIT)),
                diff(model).comments().orElseThrow().comments(),
                "the comments stay while they are read again");

        CommitComment made = new CommitComment(
                9, "octocat", TestClock.NOW, "Rename this", Optional.of(new CommitComment.Place(PATH, 3, 11)));
        model.onCommitComments(again.requestId(), List.of(ON_COMMIT, made));
        assertTrue(frame(model).contains("│ Rename this"), frame(model));
        assertEquals(
                Optional.of(11), layout(model).anchorAt(diff(model).cursor()).map(DiffText.Anchor::line));
    }

    @Test
    void cOffTheLinesCommentsOnTheWholeCommit() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertEquals("the whole commit", compose(model).where());
        type(model, "LGTM");
        model.update(Command.SAVE);
        Effect.CommentOnCommit post = assertInstanceOf(Effect.CommentOnCommit.class, model.update(Command.OPEN));
        assertTrue(post.place().isEmpty());
    }

    @Test
    void aRangeGoesOnItsLastLineSinceACommitCommentTakesOne() {
        Opened opened = opened();
        AppModel model = opened.model();
        moveTo(model, rowOf(model, Side.RIGHT, 10));
        model.update(Command.MARK, 10, 80, 24);
        moveTo(model, rowOf(model, Side.RIGHT, 12));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        assertEquals("src/App.java line 12", compose(model).where());
        assertTrue(compose(model).fromRange());
        assertTrue(frame(model).contains("goes on the range's last"), frame(model));
    }

    @Test
    void anEmptyCommentIsNotProposedAndEscAsksBeforeDroppingText() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.SAVE);
        assertFalse(compose(model).proposed());
        assertTrue(frame(model).contains("Nothing to post"), frame(model));

        type(model, "Hmm");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(compose(model).discarding(), "Esc asks once");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(diff(model).commentable(), "back on the diff");
    }

    @Test
    void escInTheConfirmationGoesBackToTheText() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        type(model, "Typo");
        model.update(Command.SAVE);
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(compose(model).proposed());
        assertEquals(List.of("Typo"), compose(model).edit().lines());
    }

    @Test
    void aRefusalKeepsTheTextAndSaysWhy() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        type(model, "Typo");
        model.update(Command.SAVE);
        Effect.CommentOnCommit post = (Effect.CommentOnCommit) model.update(Command.OPEN);

        model.onCommitCommentRefused(post.requestId() + 1, "stale");
        assertTrue(compose(model).running().isPresent(), "another post's answer changes nothing");
        model.onCommitCommentRefused(post.requestId(), "Validation Failed");
        assertEquals(Optional.of("Validation Failed"), compose(model).note());
        assertEquals(List.of("Typo"), compose(model).edit().lines());
        assertTrue(frame(model).contains("Validation Failed"), frame(model));
    }

    private static final CommitComment MINE = new CommitComment(
            5,
            "octocat",
            TestClock.NOW.minus(Duration.ofMinutes(30)),
            "Fix this later",
            Optional.of(new CommitComment.Place(PATH, 3, 11)));

    /** The history opened by the signed-in octocat, with the commit's comments read: bob's, then octocat's own. */
    private static AppModel signedIn() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(history.requestId(), new PullClient.CommitPage(List.of(COMMIT), false));
        Effect opening = model.update(Command.OPEN);
        model.onDiff(Effects.find(opening, Effect.LoadCommitDiff.class).requestId(), List.of(FILE));
        model.onCommitComments(
                Effects.find(opening, Effect.LoadCommitComments.class).requestId(), List.of(ON_LINE, MINE));
        return model;
    }

    private static int rowOfComment(AppModel model, CommitComment comment) {
        DiffText.Layout layout = layout(model);
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.noteAt(row).filter(comment::equals).isPresent())
                .findFirst()
                .orElseThrow();
    }

    private static Optional<PullPopup.CommitComments.Deletion> deletion(AppModel model) {
        return diff(model).comments().flatMap(PullPopup.CommitComments::deletion);
    }

    @Test
    void deleteOnYourOwnCommentAsksThenEnterDeletesIt() {
        AppModel model = signedIn();
        moveTo(model, rowOfComment(model, ON_LINE));
        assertEquals(Effect.NONE, model.update(Command.DELETE, 10, 80, 24));
        assertTrue(deletion(model).isEmpty(), "bob's comment is not yours to delete");
        assertFalse(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("del", "delete")));

        moveTo(model, rowOfComment(model, MINE));
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("del", "delete")));
        assertTrue(frame(model).contains("del delete"), "the popup names the key too");
        model.update(Command.DELETE, 10, 80, 24);
        assertEquals(Optional.of(MINE), deletion(model).map(PullPopup.CommitComments.Deletion::comment));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state(), 80));
        String confirm = frame(model);
        assertTrue(confirm.contains("Delete your comment on src/App.java line 11 of the commit"), confirm);
        assertTrue(confirm.contains("0123456? GitHub cannot bring it back."), confirm);
        assertTrue(confirm.contains("Fix this later"), confirm);
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN, 10, 80, 24));
        assertEquals(rowOfComment(model, MINE), diff(model).cursor(), "the confirmation takes the keys");

        model.update(Command.CLOSE_OVERLAY, 10, 80, 24);
        assertTrue(deletion(model).isEmpty(), "Esc keeps the comment");
        assertTrue(diff(model).commentable(), "and the diff");

        model.update(Command.DELETE, 10, 80, 24);
        Effect.DeleteCommitComment delete =
                assertInstanceOf(Effect.DeleteCommitComment.class, model.update(Command.OPEN, 10, 80, 24));
        assertEquals(MINE.id(), delete.commentId());
        assertEquals(PullFixtures.GH_LUNA, delete.repo());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY, 10, 80, 24), "nothing stops it on its way");

        assertEquals(Effect.NONE, model.onCommitCommentDeleted(delete.requestId() + 1));
        Effect.LoadCommitComments again =
                assertInstanceOf(Effect.LoadCommitComments.class, model.onCommitCommentDeleted(delete.requestId()));
        assertEquals(COMMIT.sha(), again.sha());
        assertTrue(deletion(model).isEmpty());
        model.onCommitComments(again.requestId(), List.of(ON_LINE));
        assertFalse(frame(model).contains("Fix this later"), frame(model));
    }

    @Test
    void aRefusedDeletionSaysWhyUntilEsc() {
        AppModel model = signedIn();
        moveTo(model, rowOfComment(model, MINE));
        model.update(Command.DELETE, 10, 80, 24);
        Effect.DeleteCommitComment delete = (Effect.DeleteCommitComment) model.update(Command.OPEN, 10, 80, 24);
        model.onCommitCommentDeleteRefused(delete.requestId(), "Must have admin rights");
        assertTrue(frame(model).contains("GitHub refused: Must have admin rights"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN, 10, 80, 24), "Enter does not try again blindly");
        model.update(Command.CLOSE_OVERLAY, 10, 80, 24);
        assertTrue(deletion(model).isEmpty());
        assertTrue(frame(model).contains("Fix this later"));
    }

    @Test
    void withoutASignedInUserNoCommentIsDeleted() {
        Opened opened = opened();
        AppModel model = opened.model();
        model.onCommitComments(opened.comments().requestId(), List.of(MINE));
        moveTo(model, rowOfComment(model, MINE));
        assertEquals(Effect.NONE, model.update(Command.DELETE, 10, 80, 24));
        assertTrue(deletion(model).isEmpty());
    }

    @Test
    void eOnYourOwnCommentEditsItsText() {
        AppModel model = signedIn();
        moveTo(model, rowOfComment(model, ON_LINE));
        assertEquals(Effect.NONE, model.update(Command.EDIT_TITLE, 10, 80, 24));
        assertTrue(diff(model).commentable(), "bob's comment is not yours to edit");

        moveTo(model, rowOfComment(model, MINE));
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("e", "edit")));
        assertTrue(frame(model).contains("e edit · del delete"), frame(model));
        model.update(Command.EDIT_TITLE, 10, 80, 24);
        assertEquals(Optional.of(MINE), compose(model).editing());
        assertEquals(List.of("Fix this later"), compose(model).edit().lines());
        assertTrue(frame(model).contains("Edit your comment"), frame(model));

        model.update(Command.SAVE);
        assertEquals(Optional.of("Nothing changed"), compose(model).note());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(diff(model).commentable(), "an unchanged edit closes without asking");

        model.update(Command.EDIT_TITLE, 10, 80, 24);
        type(model, ", today");
        model.update(Command.SAVE);
        String confirm = frame(model);
        assertTrue(confirm.contains("Save your edit of the comment on src/App.java line 11"), confirm);
        Effect.EditCommitComment save = assertInstanceOf(Effect.EditCommitComment.class, model.update(Command.OPEN));
        assertEquals(MINE.id(), save.commentId());
        assertEquals("Fix this later, today", save.text());
        assertInstanceOf(Effect.LoadCommitComments.class, model.onCommitCommented(save.requestId()));
        assertTrue(diff(model).commentable(), "back on the diff");
    }

    @Test
    void anEditCannotEmptyAComment() {
        AppModel model = signedIn();
        moveTo(model, rowOfComment(model, MINE));
        model.update(Command.EDIT_TITLE, 10, 80, 24);
        "Fix this later".chars().forEach(ignored -> model.update(Command.BACKSPACE));
        model.update(Command.SAVE);
        assertFalse(compose(model).proposed());
        assertTrue(compose(model).note().orElseThrow().contains("Delete"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(compose(model).discarding(), "the emptied text is a change: Esc asks first");
    }

    @Test
    void theListOfCommitsCountsTheCommentsOfEachAndFollowsAChange() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        Commit commented = COMMIT.withComments(2);
        Commit quiet = new Commit("fedcba9876543210", "Quiet change", "bob", TestClock.NOW);
        model.onHistory(history.requestId(), new PullClient.CommitPage(List.of(commented, quiet), false));
        String list = frame(model);
        assertTrue(list.contains("✎ 2"), list);

        Effect opening = model.update(Command.OPEN);
        model.onDiff(Effects.find(opening, Effect.LoadCommitDiff.class).requestId(), List.of(FILE));
        model.onCommitComments(
                Effects.find(opening, Effect.LoadCommitComments.class).requestId(),
                List.of(ON_COMMIT, ON_LINE, ELSEWHERE));
        assertEquals(3, diff(model).commit().orElseThrow().comments());
        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.History back = assertInstanceOf(
                RepoPopup.History.class, model.state().open().work().popup().orElseThrow());
        assertEquals(
                List.of(3, 0),
                back.commits().commits().orElseThrow().stream()
                        .map(Commit::comments)
                        .toList());
        assertTrue(frame(model).contains("✎ 3"), frame(model));
    }

    @Test
    void aPullRequestsDiffTakesNoCommitComment() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(FILE));
        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE, 10, 80, 24));
        assertInstanceOf(
                PullPopup.Diff.class,
                model.state().open().work().pull().orElseThrow().shownPopup().orElseThrow());
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "comment")));
    }

    @Test
    void historyWithComments80x24() throws IOException {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory history = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(
                history.requestId(),
                new PullClient.CommitPage(
                        List.of(
                                COMMIT.withComments(2),
                                new Commit("fedcba9876543210", "Quiet change", "bob", TestClock.NOW),
                                new Commit("1111111222222222", "Long talk", "carol", TestClock.NOW).withComments(12)),
                        false));
        ScreensGoldenTest.assertGolden("history-comments-80x24.txt", model, 80, 24);
    }

    @Test
    void historyCommitComments80x24() throws IOException {
        Opened opened = opened();
        AppModel model = opened.model();
        model.onCommitComments(opened.comments().requestId(), List.of(ON_COMMIT, ON_LINE));
        moveTo(model, rowOf(model, Side.RIGHT, 11));
        ScreensGoldenTest.assertGolden("history-diff-comments-80x24.txt", model, 80, 24);
    }

    @Test
    void commitComment80x24() throws IOException {
        Opened opened = opened();
        AppModel model = opened.model();
        moveTo(model, rowOf(model, Side.RIGHT, 11));
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        type(model, "Rename this");
        ScreensGoldenTest.assertGolden("commit-comment-80x24.txt", model, 80, 24);
    }
}
