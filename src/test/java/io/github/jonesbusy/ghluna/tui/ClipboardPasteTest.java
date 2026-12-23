package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import org.junit.jupiter.api.Test;

/**
 * Ctrl+V reads the system's clipboard where text is typed, and the middle button the primary selection in an editor.
 * What they read is pasted as the terminal's own paste is, so a one-line field still takes one line.
 */
class ClipboardPasteTest {

    private static AppModel pullScreen() {
        return PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
    }

    @Test
    void ctrlVAndTheMiddleButtonReadTheClipboardInAnEditor() {
        AppModel model = pullScreen();
        model.update(Command.CHANGE_SCOPE);
        assertTrue(model.state().editingText());
        assertEquals(new Effect.ReadClipboard(false), model.update(Command.PASTE));
        assertEquals(new Effect.ReadClipboard(true), model.update(Command.PASTE_SELECTION));

        model.update(new Action.Paste("Fixed in\nthe next release"));
        PullPopup.Compose compose =
                (PullPopup.Compose) model.state().detailPopup().orElseThrow();
        assertEquals("Fixed in\nthe next release", compose.edit().text());
    }

    @Test
    void nothingIsReadWhereNoTextIsTyped() {
        AppModel model = pullScreen();
        assertEquals(Effect.NONE, model.update(Command.PASTE));
        assertEquals(Effect.NONE, model.update(Command.PASTE_SELECTION));
    }

    @Test
    void aFilterTakesCtrlVButNotTheMiddleButton() {
        AppModel model = pullScreen();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        assertEquals(new Effect.ReadClipboard(false), model.update(Command.PASTE));
        assertEquals(Effect.NONE, model.update(Command.PASTE_SELECTION));
    }

    @Test
    void aTitleStillTakesThePasteOnOneLine() {
        AppModel model = pullScreen();
        model.update(Command.EDIT_TITLE);
        PullPopup.Title before = (PullPopup.Title) model.state().detailPopup().orElseThrow();
        assertEquals(new Effect.ReadClipboard(false), model.update(Command.PASTE));
        model.update(new Action.Paste(" two\nlines"));
        PullPopup.Title title = (PullPopup.Title) model.state().detailPopup().orElseThrow();
        assertEquals(before.text() + " two lines", title.text());
    }

    @Test
    void aClipboardThatCannotBeReadPointsToTheTerminalsKey() {
        AppModel model = pullScreen();
        model.update(Command.CHANGE_SCOPE);
        model.onClipboardUnread(false);
        // The composer shows it in its footer, beside the text it is about
        AppState.OpenRepo.Note note =
                model.state().open().work().detail().orElseThrow().note().orElseThrow();
        assertTrue(note.text().contains("ctrl+shift+v"), note.text());
        assertFalse(note.ok());
    }
}
