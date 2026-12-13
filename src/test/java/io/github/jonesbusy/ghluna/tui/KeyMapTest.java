package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.KeyModifiers;
import org.junit.jupiter.api.Test;

class KeyMapTest {

    @Test
    void mapsKeys() {
        assertEquals(Action.QUIT, KeyMap.actionFor(KeyEvent.ofChar('q')));
        assertEquals(Action.QUIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL)));
        assertEquals(Action.REFRESH, KeyMap.actionFor(KeyEvent.ofChar('r')));
        assertEquals(Action.TOGGLE_HELP, KeyMap.actionFor(KeyEvent.ofChar('?')));
        assertEquals(Action.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE)));
    }

    @Test
    void ignoresOtherKeysAndModifiedLetters() {
        assertEquals(Action.NONE, KeyMap.actionFor(KeyEvent.ofChar('x')));
        assertEquals(Action.NONE, KeyMap.actionFor(KeyEvent.ofChar('r', KeyModifiers.CTRL)));
        assertEquals(Action.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER)));
    }

    @Test
    void statusHintsMatchBindings() {
        for (KeyMap.Hint hint : KeyMap.STATUS_HINTS) {
            Action action = KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)));
            assertEquals(false, action == Action.NONE, "hint '" + hint.key() + "' must be bound");
        }
    }
}
