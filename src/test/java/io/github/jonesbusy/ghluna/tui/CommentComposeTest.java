package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request or an issue, c writes a new comment and R replies to the row under the cursor, quoting it and
 * mentioning its author. Ctrl+S proposes the comment and Enter posts it; a refused comment comes back with its text.
 */
class CommentComposeTest {

    private static final Comment DAVE =
            PullFixtures.comment("dave", "Why a loop?\n\nIt looks slow.", "2026-12-12T09:00:00Z");

    private static AppModel pullWithAComment() {
        return PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(DAVE), List.of()));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Compose compose(AppModel model) {
        return (PullPopup.Compose) model.state().detailPopup().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void cOpensAnEmptyComposerThatTakesText() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        assertEquals("", compose(model).edit().text());
        assertTrue(compose(model).replyTo().isEmpty());
        assertTrue(model.state().editingText(), "letters are text in the composer, so q is typed");
        type(model, "qr");
        assertEquals("qr", compose(model).edit().text());
    }

    @Test
    void tabStaysInTheComposer() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "hi");
        model.update(Command.NEXT_TAB);
        model.update(Command.PREVIOUS_TAB);
        assertEquals("hi", compose(model).edit().text());
        assertEquals(Section.PULLS, model.state().open().work().section());
    }

    @Test
    void ctrlSProposesTheCommentAndEnterPostsIt() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Looks good");
        model.update(Command.OPEN);
        type(model, "Thanks!");
        model.update(Command.OPEN);

        model.update(Command.SAVE);
        assertEquals(Optional.of(PullOperation.COMMENT), detail(model).proposed());
        assertFalse(model.state().editingText(), "the composer waits behind the confirm line");

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.COMMENT, run.operation());
        assertEquals(Optional.of(new PullChange.Comment("Looks good\nThanks!", Optional.empty())), run.change());
    }

    @Test
    void escOnTheProposalGoesBackToTheText() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Draft");
        model.update(Command.SAVE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals("Draft", compose(model).edit().text());
    }

    @Test
    void anEmptyCommentIsNotProposedAndTheComposerStays() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "  ");
        model.update(Command.OPEN);
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals("The comment is empty", detail(model).note().orElseThrow().text());
        assertTrue(model.state().detailPopup().isPresent());
        type(model, "x");
        assertTrue(detail(model).note().isEmpty(), "the reason goes once the text changes");
    }

    @Test
    void escWithTextAsksOnceThenDrops() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "x");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(compose(model).discarding());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).popup().isEmpty());
    }

    @Test
    void rRepliesToTheCommentUnderTheCursor() {
        AppModel model = pullWithAComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        PullPopup.Compose reply = compose(model);
        assertEquals(Optional.of("dave"), reply.replyTo());
        assertEquals(
                "> Why a loop?\n>\n> It looks slow.\n\n@dave ", reply.edit().text());
        assertEquals(4, reply.edit().row(), "the cursor waits after the mention");
        assertEquals("@dave ".length(), reply.edit().column());

        type(model, "it is not");
        model.update(Command.SAVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(
                Optional.of(new PullChange.Comment(
                        "> Why a loop?\n>\n> It looks slow.\n\n@dave it is not", Optional.of("dave"))),
                run.change());
    }

    @Test
    void aReplyLeftAsItOpenedIsNotPosted() {
        AppModel model = pullWithAComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "Write your reply below the quote",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void escOnAnUntouchedReplyClosesAtOnce() {
        AppModel model = pullWithAComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).popup().isEmpty());
    }

    @Test
    void rInTheReaderRepliesToTheCommentShown() {
        AppModel model = pullWithAComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        model.update(Command.REPLY);
        assertTrue(model.state().reader().isEmpty());
        assertEquals(Optional.of("dave"), compose(model).replyTo());
    }

    @Test
    void cInTheReaderOpensANewComment() {
        AppModel model = pullWithAComment();
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.CHANGE_SCOPE);
        assertTrue(model.state().reader().isEmpty());
        assertTrue(compose(model).replyTo().isEmpty());
    }

    @Test
    void aDiffCommentIsAnsweredOnGitHub() {
        Comment inline = new Comment("erin", Instant.parse("2026-12-12T10:00:00Z"), "nit", true);
        AppModel model =
                PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(inline), List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.REPLY);
        assertTrue(detail(model).popup().isEmpty());
        assertTrue(detail(model).note().orElseThrow().text().startsWith("Reply to a diff comment on GitHub"));
    }

    @Test
    void rOutsideAPullRequestOrIssueRefreshes() {
        AppModel model = pullWithAComment();
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().detail().isEmpty());
        assertInstanceOf(Effect.class, model.update(Command.REPLY));
        assertTrue(model.state().open().work().detail().isEmpty());
    }

    @Test
    void aPostedCommentClosesTheComposerAndReadsTheCommentsAgain() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Done");
        model.update(Command.SAVE);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);
        assertTrue(model.state().detailPopup().isEmpty(), "the composer hides while the comment is posted");

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.COMMENT, 42, true, "Commented on #42"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(EnumSet.of(PullScreen.Part.COMMENTS), load.parts());
        assertTrue(detail(model).popup().isEmpty());
        assertEquals(1, detail(model).clampedCursor(), "the cursor goes to the newest comment");
    }

    @Test
    void aRefusedCommentComesBackWithItsText() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Long thoughts");
        model.update(Command.SAVE);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);

        model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.COMMENT, 42, false, "Comment failed: locked"));
        assertEquals("Long thoughts", compose(model).edit().text());
        assertEquals(
                "Comment failed: locked", detail(model).note().orElseThrow().text());
    }

    @Test
    void anIssueIsCommentedOnTheSameWay() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.REPLY);
        assertEquals(Optional.of("bob"), compose(model).replyTo(), "the description can be answered too");
        type(model, "same here");
        model.update(Command.SAVE);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.COMMENT, run.operation());
        assertEquals(
                Optional.of(
                        new PullChange.Comment("> It crashes **every** time.\n\n@bob same here", Optional.of("bob"))),
                run.change());

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.COMMENT, 7, true, "Replied on #7"));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, after);
        assertEquals(EnumSet.of(IssueScreen.Part.COMMENTS), load.parts());
    }

    @Test
    void aReplyQuotesAtMostAFewLinesAndDropsHiddenComments() {
        String body = "<!-- template -->\n" + "line\n".repeat(PullPopup.Compose.QUOTED_LINES + 2);
        String reply = PullPopup.Compose.reply(new Comment("dave", Instant.EPOCH, body, false), Optional.empty());
        List<String> lines = reply.lines().toList();
        assertEquals("> line", lines.getFirst());
        assertEquals("> …", lines.get(PullPopup.Compose.QUOTED_LINES));
        assertEquals("@dave ", reply.substring(reply.lastIndexOf('\n') + 1));
    }

    @Test
    void aReplyMentionsNeitherTheUserNorABot() {
        assertEquals(
                "> hi\n\n", PullPopup.Compose.reply(new Comment("Me", Instant.EPOCH, "hi", false), Optional.of("me")));
        assertEquals(
                "> hi\n\n",
                PullPopup.Compose.reply(new Comment("renovate[bot]", Instant.EPOCH, "hi", false), Optional.empty()));
        assertEquals(
                "@dave ", PullPopup.Compose.reply(new Comment("dave", Instant.EPOCH, " ", false), Optional.empty()));
    }

    @Test
    void theQuestionNamesWhomTheReplyAnswers() {
        assertEquals(
                "Post your comment on #42 (1 line)?",
                PullPlan.question(42, new PullChange.Comment("hi", Optional.empty())));
        assertEquals(
                "Post your reply to dave on #42 (3 lines)?",
                PullPlan.question(42, new PullChange.Comment("> a\n\nb", Optional.of("dave"))));
    }

    @Test
    void ctrlPShowsTheLaidOutCommentAndBackKeepingTheText() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "**Thanks**");
        model.update(Command.PREVIEW);
        assertTrue(compose(model).previewing());
        assertTrue(model.state().editingText(), "Ctrl+P reaches the composer only as an editor key");
        assertEquals(KeyMap.PREVIEW_HINTS, AppView.hintsFor(model.state()));

        model.update(Command.PREVIEW);
        assertFalse(compose(model).previewing());
        assertEquals("**Thanks**", compose(model).edit().text());
        assertEquals(KeyMap.COMMENT_COMPOSE_HINTS, AppView.hintsFor(model.state()));
    }

    @Test
    void thePreviewIsReadOnlyAndEscGoesBackToTheSource() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Draft");
        model.update(Command.PREVIEW);
        type(model, "x");
        model.update(Command.BACKSPACE);
        model.update(Command.OPEN);
        model.update(new Action.Paste("pasted"));
        assertEquals("Draft", compose(model).edit().text(), "nothing edits the text while it is previewed");

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(compose(model).previewing(), "Esc goes back one step: to the source, not out of the composer");
        assertFalse(compose(model).discarding());
        assertTrue(model.state().detailPopup().isPresent());
    }

    @Test
    void ctrlSInThePreviewProposesTheComment() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Looks good");
        model.update(Command.PREVIEW);
        model.update(Command.SAVE);
        assertEquals(Optional.of(PullOperation.COMMENT), detail(model).proposed());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(compose(model).previewing(), "Esc on the proposal goes back to the preview it came from");
    }

    @Test
    void anEmptyPreviewKeepsTheComposerOnCtrlS() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.PREVIEW);
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals("The comment is empty", detail(model).note().orElseThrow().text());
    }

    @Test
    void theArrowsScrollThePreviewWithinTheComment() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        for (int line = 1; line <= 40; line++) {
            type(model, "line " + line);
            model.update(Command.OPEN);
        }
        model.update(Command.PREVIEW);
        assertEquals(0, compose(model).preview().getAsInt());
        model.update(Command.MOVE_UP);
        assertEquals(0, compose(model).preview().getAsInt(), "the preview never scrolls above its top");
        model.update(Command.MOVE_DOWN);
        assertEquals(1, compose(model).preview().getAsInt());
        model.update(Command.END);
        int last = compose(model).preview().getAsInt();
        assertEquals(40 - AppView.readerRows(24), last, "the last row of the comment ends the popup");
        model.update(Command.MOVE_DOWN);
        assertEquals(last, compose(model).preview().getAsInt());
        String text = compose(model).edit().text();
        model.update(Command.PREVIEW);
        model.update(Command.PREVIEW);
        assertEquals(0, compose(model).preview().getAsInt(), "the preview opens at its top again");
        assertEquals(text, compose(model).edit().text());
    }

    @Test
    void noOtherPopupTakesThePlaceOfTheComposerWhileTheCommentIsPosted() {
        AppModel model = pullWithAComment();
        model.update(Command.CHANGE_SCOPE);
        type(model, "Long thoughts");
        model.update(Command.SAVE);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);

        for (Command key : List.of(Command.VIEW_DIFF, Command.CHECKS, Command.RESET, Command.SORT)) {
            assertEquals(Effect.NONE, model.update(key), key.name());
            assertTrue(detail(model).note().isPresent(), key.name());
        }
        model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.COMMENT, 42, false, "Comment failed: locked"));

        assertEquals("Long thoughts", compose(model).edit().text());
    }
}
