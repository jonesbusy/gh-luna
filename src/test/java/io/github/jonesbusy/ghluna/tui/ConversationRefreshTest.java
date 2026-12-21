package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Comments read again keep the cursor on its comment, except after the user's own comment, which it goes to. */
class ConversationRefreshTest {

    private static Comment comment(long id, String author) {
        return new Comment(
                author,
                Instant.parse("2026-12-12T09:00:00Z").plusSeconds(id),
                "Comment " + id,
                false,
                id,
                "IC_" + id,
                Comment.Moderation.UNKNOWN);
    }

    private static final Comment FIRST = comment(1, "dave");
    private static final Comment SECOND = comment(2, "erin");
    private static final Comment THIRD = comment(3, "frank");

    private static AppModel pull() {
        return PullFixtures.openPull(
                PullFixtures.withComments(PullFixtures.clean(), List.of(SECOND, FIRST), List.of()));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static Comment underTheCursor(AppModel model) {
        return detail(model).conversation().get(detail(model).clampedCursor());
    }

    @Test
    void aNewerCommentReadOnRefreshLeavesTheCursorOnItsComment() {
        AppModel model = pull();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(FIRST, underTheCursor(model));

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        model.onPullComments(load.requestId(), 42, List.of(THIRD, SECOND, FIRST));

        assertEquals(FIRST, underTheCursor(model));
    }

    @Test
    void theUsersOwnCommentTakesTheCursorOnceRead() {
        AppModel model = pull();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.CHANGE_SCOPE);
        model.update(new Action.Paste("Thanks!"));
        model.update(Command.SAVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect read = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.COMMENT, 42, true, "Commented"));
        model.onPullComments(
                assertInstanceOf(Effect.LoadPull.class, read).requestId(), 42, List.of(THIRD, SECOND, FIRST));

        assertEquals(THIRD, underTheCursor(model));
        assertEquals(Optional.empty(), detail(model).popup());
    }

    /** Copilot's review, written between the first comment and the second, with its overview as its text. */
    private static final Comment OVERVIEW = new Comment(
            "copilot-pull-request-reviewer[bot]",
            Instant.parse("2026-12-12T09:00:01Z").plusMillis(500),
            "### Approval recommended",
            false,
            0,
            "PRR_a",
            Comment.Moderation.UNKNOWN);

    private static Review copilot() {
        return new Review(
                "copilot-pull-request-reviewer[bot]", "COMMENTED", OVERVIEW.createdAt(), Optional.of(OVERVIEW));
    }

    private static AppModel reviewed() {
        return PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(),
                List.of(SECOND, FIRST),
                List.of(PullFixtures.review("bob", "APPROVED"), copilot())));
    }

    @Test
    void theTextOfAReviewReadsAsACommentInItsPlaceAmongTheComments() {
        List<Comment> rows = detail(reviewed()).conversation();

        // The description, then newest first; an approval without words adds no row
        assertEquals(List.of(SECOND, OVERVIEW, FIRST), rows.subList(1, rows.size()));
    }

    @Test
    void theCursorStaysOnAReviewsTextWhenTheConversationIsReadAgain() {
        AppModel model = reviewed();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(OVERVIEW, underTheCursor(model));

        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, model.update(Command.REFRESH));
        model.onPullComments(load.requestId(), 42, List.of(THIRD, SECOND, FIRST));
        model.onPullReviews(load.requestId(), 42, List.of(copilot()));

        assertEquals(OVERVIEW, underTheCursor(model));
    }

    @Test
    void aReviewsTextIsNotHiddenOrDeletedAsAComment() {
        AppModel model = reviewed();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.MODERATE));

        assertEquals(Optional.empty(), detail(model).popup());
        assertTrue(detail(model).note().orElseThrow().text().startsWith("A review's text"));
    }
}
