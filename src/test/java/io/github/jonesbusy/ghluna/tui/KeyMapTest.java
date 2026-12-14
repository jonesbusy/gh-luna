package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.KeyModifiers;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import org.junit.jupiter.api.Test;

class KeyMapTest {

    @Test
    void mapsKeysInBrowseMode() {
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('q'), false));
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), false));
        assertEquals(Command.REFRESH, KeyMap.actionFor(KeyEvent.ofChar('r'), false));
        assertEquals(Command.TOGGLE_HELP, KeyMap.actionFor(KeyEvent.ofChar('?'), false));
        assertEquals(Command.SHOW_PICKER, KeyMap.actionFor(KeyEvent.ofChar('p'), false));
        assertEquals(Command.START_FILTER, KeyMap.actionFor(KeyEvent.ofChar('/'), false));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofChar('j'), false));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofChar('k'), false));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DOWN), false));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.UP), false));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), false));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), false));
    }

    @Test
    void ignoresOtherKeysAndModifiedLetters() {
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('x'), false));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('r', KeyModifiers.CTRL), false));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), false));
    }

    @Test
    void typesIntoTheFilterInsteadOfRunningCommands() {
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), true));
        assertEquals(new Action.Type('r'), KeyMap.actionFor(KeyEvent.ofChar('r'), true));
        assertEquals(new Action.Type('/'), KeyMap.actionFor(KeyEvent.ofChar('/'), true));
        assertEquals(new Action.Type('é'), KeyMap.actionFor(KeyEvent.ofChar('é'), true));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), true));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), true));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), true));
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), true));
    }

    @Test
    void namedKeysAreNeverTyped() {
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), true));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.F1), true));
    }

    @Test
    void hintsMatchBindings() {
        for (KeyMap.Hint hint : KeyMap.PICKER_HINTS) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), false) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
        for (KeyMap.Hint hint : KeyMap.REPO_HINTS) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), false) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
    }
}
