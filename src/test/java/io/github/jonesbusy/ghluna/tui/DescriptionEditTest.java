package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * In the popup that shows a description, e edits it. Enter breaks the line, Ctrl+S turns the edit into a proposal, and
 * Enter sends it. Esc with unsaved edits asks once before dropping them.
 */
class DescriptionEditTest {

    private static AppModel readingThePullDescription() {
        AppModel model =
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.described("Fixes the loop.\r\nSee #3")));
        model.update(Command.OPEN);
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
    void eInTheDescriptionOpensTheEditorOnTheSameText() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().reader().isEmpty());
        assertEquals("Fixes the loop.\nSee #3", body(model).edit().text());
        assertFalse(body(model).changed(), "Windows line breaks are not a change");
        assertTrue(model.state().editingText());
    }

    @Test
    void eOnAnotherPersonsCommentDoesNothing() {
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                PullFixtures.clean(), List.of(PullFixtures.comment("dave", "hi", "2026-12-12T09:00:00Z")), List.of()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().reader().isPresent());
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void enterBreaksTheLineAndCtrlSProposesThenEnterSends() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        model.update(Command.END);
        model.update(Command.OPEN);
        type(model, "Thanks!");
        assertEquals("Fixes the loop.\nThanks!\nSee #3", body(model).edit().text());

        model.update(Command.SAVE);
        assertEquals(Optional.of(PullOperation.EDIT_BODY), detail(model).proposed());
        assertFalse(model.state().editingText(), "the editor waits behind the confirm line");

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.EDIT_BODY, run.operation());
        assertEquals(Optional.of(new PullChange.Body("Fixes the loop.\nThanks!\nSee #3")), run.change());
    }

    @Test
    void escWithEditsAsksOnceThenDrops() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        type(model, "x");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(body(model).discarding());
        type(model, "y");
        assertFalse(body(model).discarding(), "typing keeps the edits");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
        assertTrue(detail(model).popup().isEmpty());
    }

    @Test
    void escWithoutEditsClosesAtOnce() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).popup().isEmpty());
    }

    @Test
    void anUnchangedDescriptionIsNotProposed() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        model.update(Command.SAVE);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "The description is unchanged",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void pastedTextGoesInAsTyped() {
        AppModel model = readingThePullDescription();
        model.update(Command.EDIT_TITLE);
        model.update(new Action.Paste("- one\n- two\n"));
        assertEquals("- one\n- two\nFixes the loop.\nSee #3", body(model).edit().text());
    }

    @Test
    void aPasteIntoTheTitleStaysOnOneLine() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.EDIT_TITLE);
        model.update(new Action.Paste(" and\nmore"));
        assertEquals(
                "Add the thing and more",
                ((PullPopup.Title) model.state().detailPopup().orElseThrow()).text());
    }

    @Test
    void anIssueDescriptionIsEditedTheSameWay() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.OPEN);
        model.update(Command.EDIT_TITLE);
        model.update(Command.END);
        type(model, " Twice.");
        model.update(Command.SAVE);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.EDIT_BODY, run.operation());
        assertEquals(Optional.of(new PullChange.Body("It crashes **every** time. Twice.")), run.change());
    }

    @Test
    void theQuestionNamesTheChange() {
        assertEquals("Replace the description of #42 (2 lines)?", PullPlan.question(42, new PullChange.Body("a\nb")));
        assertEquals("Remove the description of #42?", PullPlan.question(42, new PullChange.Body("")));
    }
}
