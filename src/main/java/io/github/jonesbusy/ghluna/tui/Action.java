package io.github.jonesbusy.ghluna.tui;

/** User intents. Input maps to these; the model only sees actions, never raw keys. */
public sealed interface Action {

    /** Intents without data. */
    enum Command implements Action {
        QUIT,
        REFRESH,
        TOGGLE_HELP,
        CLOSE_OVERLAY,
        MOVE_UP,
        MOVE_DOWN,
        PAGE_UP,
        PAGE_DOWN,
        HOME,
        END,
        FOLD,
        UNFOLD,
        PULL,
        SYNC_FORK,
        CHANGE_SCOPE,
        OPEN,
        START_FILTER,
        BACKSPACE,
        SHOW_PICKER,
        NONE
    }

    /** A printable character typed while the filter is open. */
    record Type(int codePoint) implements Action {}
}
