package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request or an issue, H opens the comment popup on the comment under the cursor: hide it for a reason, show
 * it again, or delete it. Enter on a row proposes it, and a second Enter confirms.
 */
class CommentModerateTest {

    private static final Comment.Moderation ANYTHING = new Comment.Moderation(false, Optional.empty(), true, true);

    static Comment dave(Comment.Moderation moderation) {
        return new Comment(
                "dave", Instant.parse("2026-12-12T09:00:00Z"), "Buy cheap watches", false, 11, "IC_a", moderation);
    }

    private static AppModel pullWith(Comment comment) {
        return PullFixtures.openPull(PullFixtures.withComments(PullFixtures.clean(), List.of(comment), List.of()));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Moderate popup(AppModel model) {
        return (PullPopup.Moderate) model.state().detailPopup().orElseThrow();
    }

    @Test
    void hOnTheDescriptionSaysToChooseAComment() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.MODERATE);
        assertTrue(detail(model).popup().isEmpty());
        assertEquals(
                "Choose a comment first: the description is edited with e",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void hOffersEveryReasonThenDelete() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        List<String> labels = popup(model).choices().stream()
                .map(PullPopup.Moderate.Choice::label)
                .toList();
        assertEquals(
                List.of(
                        "Hide as spam",
                        "Hide as abuse",
                        "Hide as off-topic",
                        "Hide as outdated",
                        "Hide as duplicate",
                        "Hide as resolved",
                        "Delete"),
                labels);
    }

    @Test
    void enterProposesTheRowAndASecondEnterHidesTheComment() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.HIDE_COMMENT), detail(model).proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.HIDE_COMMENT, run.operation());
        assertEquals(
                Optional.of(new PullChange.Moderation(
                        PullOperation.HIDE_COMMENT, 11, "IC_a", false, "dave", Optional.of(HideReason.OUTDATED))),
                run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes while GitHub hides the comment");

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.HIDE_COMMENT, 42, true, "Hid dave's comment on #42 as outdated"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(EnumSet.of(PullScreen.Part.COMMENTS), load.parts());
    }

    @Test
    void escOnTheProposalGoesBackToThePopup() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        model.update(Command.END);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.DELETE_COMMENT), detail(model).proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals("Delete", popup(model).chosen().orElseThrow().label());
    }

    @Test
    void aHiddenCommentOffersToUnhideIt() {
        AppModel model = pullWith(dave(new Comment.Moderation(true, Optional.of(HideReason.SPAM), true, false)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        assertEquals(
                List.of(new PullPopup.Moderate.Choice(PullOperation.UNHIDE_COMMENT, Optional.empty())),
                popup(model).choices());
    }

    @Test
    void aCommentTheUserCannotTouchIsRefusedWithTheReason() {
        AppModel model = pullWith(dave(new Comment.Moderation(false, Optional.empty(), false, false)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        assertTrue(detail(model).popup().isEmpty());
        assertEquals(
                "You cannot hide or delete dave's comment",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void hInTheReaderManagesTheCommentOnScreen() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        model.update(Command.MODERATE);
        assertTrue(model.state().reader().isEmpty());
        assertEquals("dave", popup(model).comment().author());
    }

    @Test
    void anIssueCommentIsDeletedTheSameWay() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of(dave(ANYTHING)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MODERATE);
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.DELETE_COMMENT, run.operation());

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.DELETE_COMMENT, 7, true, "Deleted"));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, after);
        assertEquals(EnumSet.of(IssueScreen.Part.COMMENTS), load.parts());
    }

    @Test
    void hOffAPullRequestOrIssueShowsOrHidesStaleItems() {
        AppModel model = pullWith(dave(ANYTHING));
        model.update(Command.CLOSE_OVERLAY);
        boolean before = model.state().open().work().pulls().filter().hideStale();
        model.update(Command.MODERATE);
        assertEquals(!before, model.state().open().work().pulls().filter().hideStale());
    }
}
