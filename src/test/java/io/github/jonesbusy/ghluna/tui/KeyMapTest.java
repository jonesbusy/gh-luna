package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import dev.tamboui.tui.event.KeyModifiers;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class KeyMapTest {

    @Test
    void mapsKeysInBrowseMode() {
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.BROWSE));
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.REFRESH, KeyMap.actionFor(KeyEvent.ofChar('r'), KeyMap.Mode.BROWSE));
        assertEquals(Command.TOGGLE_HELP, KeyMap.actionFor(KeyEvent.ofChar('?'), KeyMap.Mode.BROWSE));
        assertEquals(Command.SHOW_PICKER, KeyMap.actionFor(KeyEvent.ofChar('p'), KeyMap.Mode.BROWSE));
        assertEquals(Command.START_FILTER, KeyMap.actionFor(KeyEvent.ofChar('/'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofChar('j'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofChar('k'), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DOWN), KeyMap.Mode.BROWSE));
        assertEquals(Command.MOVE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.UP), KeyMap.Mode.BROWSE));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.BROWSE));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), KeyMap.Mode.BROWSE));
    }

    @Test
    void ignoresOtherKeysAndModifiedLetters() {
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('x'), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('r', KeyModifiers.CTRL), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.BROWSE));
    }

    @Test
    void typesIntoTheFilterInsteadOfRunningCommands() {
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('r'), KeyMap.actionFor(KeyEvent.ofChar('r'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('/'), KeyMap.actionFor(KeyEvent.ofChar('/'), KeyMap.Mode.FILTER));
        assertEquals(new Action.Type('é'), KeyMap.actionFor(KeyEvent.ofChar('é'), KeyMap.Mode.FILTER));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.FILTER));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.FILTER));
        assertEquals(Command.CLOSE_OVERLAY, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ESCAPE), KeyMap.Mode.FILTER));
        assertEquals(Command.QUIT, KeyMap.actionFor(KeyEvent.ofChar('c', KeyModifiers.CTRL), KeyMap.Mode.FILTER));
    }

    @Test
    void namedKeysAreNeverTyped() {
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.TAB), KeyMap.Mode.FILTER));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.F1), KeyMap.Mode.FILTER));
    }

    @Test
    void hintsMatchBindings() {
        for (KeyMap.Hint hint : KeyMap.PICKER_HINTS) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), KeyMap.Mode.BROWSE) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
        for (KeyMap.Hint hint : KeyMap.repositoryHints(Optional.of(RepoOperation.UPDATE), true)) {
            if (hint.key().length() == 1) {
                assertEquals(
                        false,
                        KeyMap.actionFor(KeyEvent.ofChar(hint.key().charAt(0)), KeyMap.Mode.BROWSE) == Command.NONE,
                        "hint '" + hint.key() + "' must be bound");
            }
        }
    }

    @Test
    void contextModeTypesLettersIntoTheLoginField() {
        assertEquals(new Action.Type('j'), KeyMap.actionFor(KeyEvent.ofChar('j'), KeyMap.Mode.CONTEXT));
        assertEquals(new Action.Type('q'), KeyMap.actionFor(KeyEvent.ofChar('q'), KeyMap.Mode.CONTEXT));
        assertEquals(Command.BACKSPACE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.BACKSPACE), KeyMap.Mode.CONTEXT));
        assertEquals(Command.OPEN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.ENTER), KeyMap.Mode.CONTEXT));
        assertEquals(Command.MOVE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.DOWN), KeyMap.Mode.CONTEXT));
    }

    @Test
    void pageKeysMoveTheListInBrowseAndFilterModes() {
        assertEquals(Command.PAGE_UP, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_UP), KeyMap.Mode.BROWSE));
        assertEquals(Command.PAGE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_DOWN), KeyMap.Mode.BROWSE));
        assertEquals(Command.HOME, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.HOME), KeyMap.Mode.BROWSE));
        assertEquals(Command.END, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.END), KeyMap.Mode.BROWSE));
        assertEquals(Command.PAGE_DOWN, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.PAGE_DOWN), KeyMap.Mode.FILTER));
    }

    @Test
    void cChangesTheScopeOnlyWhileBrowsing() {
        assertEquals(Command.CHANGE_SCOPE, KeyMap.actionFor(KeyEvent.ofChar('c'), KeyMap.Mode.BROWSE));
        assertEquals(new Action.Type('c'), KeyMap.actionFor(KeyEvent.ofChar('c'), KeyMap.Mode.FILTER));
    }

    @Test
    void arrowsFoldAndUnfoldWhileBrowsingAndFiltering() {
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.BROWSE));
        assertEquals(Command.UNFOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.RIGHT), KeyMap.Mode.BROWSE));
        assertEquals(Command.FOLD, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.FILTER));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofKey(KeyCode.LEFT), KeyMap.Mode.CONTEXT));
    }

    @Test
    void syncKeyIsBoundWhileBrowsingAndPullHasNoKey() {
        assertEquals(Command.SYNC_FORK, KeyMap.actionFor(KeyEvent.ofChar('s'), KeyMap.Mode.BROWSE));
        assertEquals(Command.NONE, KeyMap.actionFor(KeyEvent.ofChar('u'), KeyMap.Mode.BROWSE));
    }
}
