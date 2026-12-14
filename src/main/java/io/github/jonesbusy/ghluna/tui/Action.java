package io.github.jonesbusy.ghluna.tui;

/** User intents. Input maps to these; the model only sees actions, never raw keys. */
public sealed interface Action {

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
        UPDATE,
        SYNC_FORK,
        APPROVE,
        MERGE,
        MARK,
        CLOSE,
        ASSIGN,
        OPEN_BROWSER,
        UPSTREAM,
        FORKS,
        CHANGE_SCOPE,
        OPEN,
        START_FILTER,
        TOGGLE_STALE,
        BACKSPACE,
        SHOW_PICKER,
        SHOW_DASHBOARD,
        TAB_OVERVIEW,
        TAB_PULLS,
        TAB_ISSUES,
        NEXT_TAB,
        PREVIOUS_TAB,
        NONE
    }

    /** A printable character typed while the filter is open. */
    record Type(int codePoint) implements Action {}
}
