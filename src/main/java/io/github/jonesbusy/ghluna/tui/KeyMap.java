package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import java.util.List;

/** Maps keys to {@link Action}s. The single place to change a binding; the status bar and help read from here. */
public final class KeyMap {

    /** A key hint shown in the status bar and the help overlay. */
    public record Hint(String key, String label) {}

    /** Hints shown in the status bar, in order. */
    public static final List<Hint> STATUS_HINTS =
            List.of(new Hint("r", "refresh"), new Hint("?", "help"), new Hint("q", "quit"));

    /** Every binding, for the help overlay. */
    public static final List<Hint> ALL_HINTS = List.of(
            new Hint("r", "Look up the account again"),
            new Hint("?", "Show or hide this help"),
            new Hint("Esc", "Close this help"),
            new Hint("q", "Quit"),
            new Hint("Ctrl+C", "Quit"));

    private KeyMap() {}

    public static Action actionFor(KeyEvent event) {
        if (event.isCtrlC()) {
            return Action.QUIT;
        }
        if (event.isKey(KeyCode.ESCAPE)) {
            return Action.CLOSE_OVERLAY;
        }
        if (event.hasCtrl() || event.hasAlt()) {
            return Action.NONE;
        }
        if (event.isChar('q') || event.isChar('Q')) {
            return Action.QUIT;
        }
        if (event.isChar('r') || event.isChar('R')) {
            return Action.REFRESH;
        }
        if (event.isChar('?')) {
            return Action.TOGGLE_HELP;
        }
        return Action.NONE;
    }
}
