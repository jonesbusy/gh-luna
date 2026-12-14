package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.List;

/**
 * Maps keys to {@link Action}s. The single place to change a binding; the status bar and the help overlay read their
 * hints from here.
 */
public final class KeyMap {

    /** A key hint shown in the status bar and the help overlay. */
    public record Hint(String key, String label) {}

    /** Status bar of the repository picker. */
    public static final List<Hint> PICKER_HINTS = List.of(
            new Hint("enter", "open"),
            new Hint("/", "filter"),
            new Hint("r", "refresh"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    /** Status bar while the filter is open. */
    public static final List<Hint> FILTER_HINTS =
            List.of(new Hint("type", "to filter"), new Hint("enter", "open"), new Hint("esc", "clear"));

    /** Status bar of a repository screen. */
    public static final List<Hint> REPO_HINTS =
            List.of(new Hint("p", "repositories"), new Hint("?", "help"), new Hint("q", "quit"));

    /** Every binding, for the help overlay. */
    public static final List<Hint> ALL_HINTS = List.of(
            new Hint("↑ ↓ j k", "Move the selection"),
            new Hint("enter", "Open the selected repository"),
            new Hint("/", "Filter by name (esc clears)"),
            new Hint("r", "Scan folders and ask GitHub again"),
            new Hint("p", "Back to the repository list"),
            new Hint("?", "Show or hide this help"),
            new Hint("esc", "Close help, clear the filter, or go back"),
            new Hint("q", "Quit"),
            new Hint("ctrl+c", "Quit"));

    private KeyMap() {}

    /** The action for a key. {@code filtering} is true while the filter takes typed text. */
    public static Action actionFor(KeyEvent event, boolean filtering) {
        if (event.isCtrlC()) {
            return Command.QUIT;
        }
        if (event.isKey(KeyCode.ESCAPE)) {
            return Command.CLOSE_OVERLAY;
        }
        if (event.isKey(KeyCode.ENTER)) {
            return Command.OPEN;
        }
        if (event.isKey(KeyCode.UP)) {
            return Command.MOVE_UP;
        }
        if (event.isKey(KeyCode.DOWN)) {
            return Command.MOVE_DOWN;
        }
        if (filtering) {
            if (event.isKey(KeyCode.BACKSPACE)) {
                return Command.BACKSPACE;
            }
            if (event.hasCtrl() || event.hasAlt()) {
                return Command.NONE;
            }
            int codePoint = event.keyCodePoint();
            return isPrintable(codePoint) ? new Action.Type(codePoint) : Command.NONE;
        }
        if (event.hasCtrl() || event.hasAlt()) {
            return Command.NONE;
        }
        if (event.isChar('q') || event.isChar('Q')) {
            return Command.QUIT;
        }
        if (event.isChar('r') || event.isChar('R')) {
            return Command.REFRESH;
        }
        if (event.isChar('?')) {
            return Command.TOGGLE_HELP;
        }
        if (event.isChar('p') || event.isChar('P')) {
            return Command.SHOW_PICKER;
        }
        if (event.isChar('/')) {
            return Command.START_FILTER;
        }
        if (event.isChar('j')) {
            return Command.MOVE_DOWN;
        }
        if (event.isChar('k')) {
            return Command.MOVE_UP;
        }
        return Command.NONE;
    }

    static boolean isPrintable(int codePoint) {
        return codePoint >= 0x20
                && codePoint != 0x7f
                && Character.isDefined(codePoint)
                && !Character.isISOControl(codePoint);
    }
}
