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

    /** Which input the keys go to. Letters mean commands in {@link #BROWSE}, text in the other two modes. */
    public enum Mode {
        /** Normal browsing: letters are commands. */
        BROWSE,
        /** The name filter is open: letters are typed into it. */
        FILTER,
        /** The scope dialog is open: letters are typed into the login field. */
        CONTEXT
    }

    /** Status bar of the repository picker. */
    public static final List<Hint> PICKER_HINTS = List.of(
            new Hint("enter", "open"),
            new Hint("←→", "fold"),
            new Hint("/", "filter"),
            new Hint("c", "scope"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    /** Status bar while the filter is open. */
    public static final List<Hint> FILTER_HINTS =
            List.of(new Hint("type", "to filter"), new Hint("enter", "open"), new Hint("esc", "clear"));

    /** Status bar while the scope dialog is open. */
    public static final List<Hint> CONTEXT_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("type", "a login"), new Hint("enter", "load"), new Hint("esc", "close"));

    /** Status bar of a repository screen. */
    public static final List<Hint> REPO_HINTS = List.of(
            new Hint("enter", "clone or pull"),
            new Hint("u", "pull"),
            new Hint("s", "sync fork"),
            new Hint("r", "refresh"),
            new Hint("p", "repositories"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    /** Status bar while an operation waits for Enter. */
    public static final List<Hint> CONFIRM_HINTS =
            List.of(new Hint("enter", "confirm"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** Every binding, for the help overlay. */
    public static final List<Hint> ALL_HINTS = List.of(
            new Hint("↑ ↓ j k", "Move the selection"),
            new Hint("PgUp PgDn", "Move a screen at a time"),
            new Hint("Home End", "First or last row"),
            new Hint("enter", "Open the selected repository, or fold a group"),
            new Hint("← →", "Fold or unfold the group under the cursor"),
            new Hint("/", "Filter by name (esc clears)"),
            new Hint("c", "Change scope (organisation or login)"),
            new Hint("r", "Scan folders and ask GitHub again"),
            new Hint("p", "Back to the repository list"),
            new Hint("u", "Repository: pull the clone (fast-forward only)"),
            new Hint("s", "Repository: sync the fork from its upstream"),
            new Hint("?", "Show or hide this help"),
            new Hint("esc", "Close help, clear the filter, or go back"),
            new Hint("q", "Quit"),
            new Hint("ctrl+c", "Quit"));

    private KeyMap() {}

    /** The action for a key in the given mode. */
    public static Action actionFor(KeyEvent event, Mode mode) {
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
        if (event.isKey(KeyCode.LEFT)) {
            return mode == Mode.CONTEXT ? Command.NONE : Command.FOLD;
        }
        if (event.isKey(KeyCode.RIGHT)) {
            return mode == Mode.CONTEXT ? Command.NONE : Command.UNFOLD;
        }
        if (mode == Mode.CONTEXT) {
            return textKey(event, true);
        }
        if (mode == Mode.FILTER) {
            return textKey(event, false);
        }
        if (event.isKey(KeyCode.PAGE_UP)) {
            return Command.PAGE_UP;
        }
        if (event.isKey(KeyCode.PAGE_DOWN)) {
            return Command.PAGE_DOWN;
        }
        if (event.isKey(KeyCode.HOME)) {
            return Command.HOME;
        }
        if (event.isKey(KeyCode.END)) {
            return Command.END;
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
        if (event.isChar('u') || event.isChar('U')) {
            return Command.PULL;
        }
        if (event.isChar('s') || event.isChar('S')) {
            return Command.SYNC_FORK;
        }
        if (event.isChar('c') || event.isChar('C')) {
            return Command.CHANGE_SCOPE;
        }
        if (event.isChar('j')) {
            return Command.MOVE_DOWN;
        }
        if (event.isChar('k')) {
            return Command.MOVE_UP;
        }
        return Command.NONE;
    }

    /** Keys for a text field: backspace deletes, printable characters are typed, everything else is ignored. */
    private static Action textKey(KeyEvent event, boolean dialog) {
        if (event.isKey(KeyCode.BACKSPACE)) {
            return Command.BACKSPACE;
        }
        // The filter list can still be paged while typing; the dialog has no list to page
        if (!dialog && event.isKey(KeyCode.PAGE_UP)) {
            return Command.PAGE_UP;
        }
        if (!dialog && event.isKey(KeyCode.PAGE_DOWN)) {
            return Command.PAGE_DOWN;
        }
        if (event.hasCtrl() || event.hasAlt()) {
            return Command.NONE;
        }
        int codePoint = event.keyCodePoint();
        return isPrintable(codePoint) ? new Action.Type(codePoint) : Command.NONE;
    }

    static boolean isPrintable(int codePoint) {
        return codePoint >= 0x20
                && codePoint != 0x7f
                && Character.isDefined(codePoint)
                && !Character.isISOControl(codePoint);
    }
}
