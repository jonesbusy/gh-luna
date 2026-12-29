package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.SavedReply;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ctrl+R in an editor lists the user's saved replies, filters them as typed, and Enter inserts one at the cursor. */
class SavedRepliesListTest {

    private static final List<SavedReply> REPLIES = List.of(
            new SavedReply("Thanks", "Thank you!\n\nMerging."),
            new SavedReply("Duplicate", "Already reported"),
            new SavedReply("Needs a test", "Please add a test"));

    private static AppModel composing(String text) {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CHANGE_SCOPE);
        model.update(new Action.Paste(text));
        return model;
    }

    private static long open(AppModel model) {
        return assertInstanceOf(Effect.LoadSavedReplies.class, model.update(Command.SAVED_REPLIES))
                .requestId();
    }

    private static String text(AppModel model) {
        return ((PullPopup.Compose) model.state().detailPopup().orElseThrow())
                .edit()
                .text();
    }

    private static SavedReplies replies(AppModel model) {
        return model.state().savedReplies().orElseThrow();
    }

    @Test
    void enterInsertsAReplyOfSeveralLinesAtTheCursor() {
        AppModel model = composing("Hi. Bye.");
        for (int index = 0; index < " Bye.".length(); index++) {
            model.update(Command.FOLD);
        }
        long id = open(model);
        assertEquals(KeyMap.NO_SAVED_REPLY_HINTS, AppView.hintsFor(model.state()));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing to insert while they are read");
        model.onSavedReplies(id, REPLIES);
        assertEquals(KeyMap.SAVED_REPLY_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.OPEN);
        assertEquals("Hi.Thank you!\n\nMerging. Bye.", text(model));
        assertTrue(model.state().savedReplies().isEmpty());

        model.update(new Action.Type('x'));
        assertEquals("Hi.Thank you!\n\nMerging.x Bye.", text(model), "the cursor is after the reply");
        assertEquals(Effect.NONE, model.update(Command.SAVED_REPLIES), "they are read once per editor");
        assertEquals(REPLIES, replies(model).shown());
    }

    @Test
    void whatIsTypedOrPastedFiltersTheListAndLeavesTheTextAlone() {
        AppModel model = composing("Hello ");
        model.onSavedReplies(open(model), REPLIES);
        model.update(new Action.Paste("TEST"));
        model.update(new Action.Type('x'));
        assertTrue(replies(model).shown().isEmpty());
        assertEquals(KeyMap.NO_SAVED_REPLY_HINTS, AppView.hintsFor(model.state()));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        model.update(Command.BACKSPACE);
        assertEquals(List.of(REPLIES.get(2)), replies(model).shown());
        assertEquals("Hello ", text(model));
        model.update(Command.NEXT_TAB);
        assertEquals("Hello Please add a test", text(model));
    }

    @Test
    void theArrowsGoAroundTheList() {
        AppModel model = composing("");
        model.onSavedReplies(open(model), REPLIES);
        model.update(Command.MOVE_UP);
        assertEquals(REPLIES.get(2), replies(model).chosen().orElseThrow());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(REPLIES.get(1), replies(model).chosen().orElseThrow());
    }

    @Test
    void escClosesTheListThenTheEditorKeepsItsKeys() {
        AppModel model = composing("Kept");
        long id = open(model);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().savedReplies().isEmpty());
        assertEquals("Kept", text(model));
        assertEquals(KeyMap.COMMENT_COMPOSE_HINTS, AppView.hintsFor(model.state()));
        assertEquals(Effect.NONE, model.update(Command.SAVED_REPLIES), "the first read still runs");
        model.onSavedReplies(id, REPLIES);
        assertEquals(3, replies(model).shown().size());
    }

    @Test
    void aFailureIsShownAndOpeningTheListAgainRetries() {
        AppModel model = composing("");
        long first = open(model);
        model.onSavedRepliesFailure(first, "no network");
        assertEquals(
                "Cannot read your saved replies: no network",
                replies(model).failure().orElseThrow());
        model.update(Command.CLOSE_OVERLAY);
        long second = open(model);
        model.onSavedReplies(first, List.of());
        assertTrue(replies(model).read().isEmpty(), "the answer to the first read is dropped");
        model.onSavedReplies(second, REPLIES);
        assertEquals(REPLIES, replies(model).shown());
    }

    @Test
    void theyOpenOverAMentionBeingTyped() {
        AppModel model = composing("Thanks @a");
        assertTrue(model.state().completionOffer().isPresent());
        model.onSavedReplies(open(model), REPLIES);
        assertTrue(model.state().completionOffer().isEmpty());
        model.update(Command.MOVE_DOWN);
        assertEquals("Duplicate", replies(model).chosen().orElseThrow().title());
    }

    @Test
    void aReviewInsertsOneAndTabDoesNotSwitchItsEvent() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.RESET);
        PullPopup.Review before = (PullPopup.Review) model.state().detailPopup().orElseThrow();
        model.onSavedReplies(open(model), REPLIES);
        model.update(Command.NEXT_TAB);
        PullPopup.Review after = (PullPopup.Review) model.state().detailPopup().orElseThrow();
        assertEquals(REPLIES.getFirst().body(), after.edit().text());
        assertEquals(before.event(), after.event());
    }

    @Test
    void thePreviewAndATitleListNone() {
        AppModel model = composing("Text");
        model.update(Command.PREVIEW);
        assertEquals(Effect.NONE, model.update(Command.SAVED_REPLIES));
        assertTrue(model.state().savedReplies().isEmpty());

        AppModel title = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        title.update(Command.EDIT_TITLE);
        assertEquals(Effect.NONE, title.update(Command.SAVED_REPLIES));
    }
}
