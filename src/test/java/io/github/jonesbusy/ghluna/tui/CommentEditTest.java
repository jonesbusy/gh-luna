package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * In the popup that shows one of the user's own comments, e edits it as the description editor does: Ctrl+S proposes
 * the new text, Enter saves it, and the comments are read again. Another person's comment, and a review's text, are
 * not edited.
 */
class CommentEditTest {

    private static final Instant WHEN = Instant.parse("2026-12-12T09:00:00Z");

    private static Comment by(String author, boolean inline) {
        return new Comment(author, WHEN, "Looks good", inline, 11, "IC_a", Comment.Moderation.UNKNOWN);
    }

    private static AppModel signedIn(AppModel model) {
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        return model;
    }

    /** The pull request with {@code comment}, read in its popup by the signed-in octocat. */
    private static AppModel readingOnPull(Comment comment) {
        AppModel model = signedIn(
                PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(comment), List.of())));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        return model;
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Body body(AppModel model) {
        return (PullPopup.Body) model.state().detailPopup().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void eOnYourCommentOpensTheEditorOnItsText() {
        AppModel model = readingOnPull(by("OctoCat", false));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("e", "edit")));
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().reader().isEmpty());
        assertEquals("Looks good", body(model).edit().text());
        assertTrue(body(model).comment().isPresent());
        assertTrue(model.state().editingText());
    }

    @Test
    void ctrlSProposesTheNewTextAndEnterSavesItThenTheCommentsAreReadAgain() {
        AppModel model = readingOnPull(by("octocat", false));
        model.update(Command.EDIT_TITLE);
        model.update(Command.END);
        type(model, " to me");
        model.update(Command.SAVE);
        assertEquals(Optional.of(PullOperation.EDIT_COMMENT), detail(model).proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.EDIT_COMMENT, run.operation());
        assertEquals(Optional.of(new PullChange.EditComment(11, false, "octocat", "Looks good to me")), run.change());

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.EDIT_COMMENT, 42, true, "Edited your comment on #42"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(EnumSet.of(PullScreen.Part.COMMENTS), load.parts());
    }

    @Test
    void yourDiffCommentIsEditedOnTheDiff() {
        AppModel model = readingOnPull(by("octocat", true));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("e", "edit")));
        model.update(Command.EDIT_TITLE);
        type(model, "Still ");
        model.update(Command.SAVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(Optional.of(new PullChange.EditComment(11, true, "octocat", "Still Looks good")), run.change());
    }

    @Test
    void anUnchangedOrBlankCommentIsNotProposed() {
        AppModel model = readingOnPull(by("octocat", false));
        model.update(Command.EDIT_TITLE);
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "The comment is unchanged", detail(model).note().orElseThrow().text());

        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        model.update(Command.END);
        "Looks good".chars().forEach(ignored -> model.update(Command.BACKSPACE));
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "A comment cannot be blank: delete it with H",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void anotherPersonsCommentIsNotEdited() {
        AppModel model = readingOnPull(by("dave", false));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("e", "edit")));
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().detailPopup().isEmpty());
        assertEquals(
                "You can edit only your own comments",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void yourReviewTextIsEditedOnGitHub() {
        AppModel model =
                readingOnPull(new Comment("octocat", WHEN, "LGTM", false, 0, "PRR_a", Comment.Moderation.UNKNOWN));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("e", "edit")));
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().detailPopup().isEmpty());
        assertEquals(
                "A review's text is not edited as a comment: do it on GitHub",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void escWithEditsAsksOnceThenDrops() {
        AppModel model = readingOnPull(by("octocat", false));
        model.update(Command.EDIT_TITLE);
        type(model, "x");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(body(model).discarding());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void anIssueCommentIsEditedTheSameWay() {
        AppModel model = signedIn(IssueFixtures.opened(IssueFixtures.open(), List.of(by("octocat", false))));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        type(model, "Still ");
        model.update(Command.SAVE);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.EDIT_COMMENT, run.operation());
        assertEquals(Optional.of(new PullChange.EditComment(11, false, "octocat", "Still Looks good")), run.change());

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.EDIT_COMMENT, 7, true, "Edited"));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, after);
        assertEquals(EnumSet.of(IssueScreen.Part.COMMENTS), load.parts());
    }
}
