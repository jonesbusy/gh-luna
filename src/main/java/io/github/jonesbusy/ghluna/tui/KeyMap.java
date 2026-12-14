package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Maps keys to {@link Action}s. The single place to change a binding; the status bar and the help overlay read their
 * hints from here.
 */
public final class KeyMap {

    public record Hint(String key, String label) {}

    /** Which input the keys go to. Letters mean commands in {@link #BROWSE}, text in the other two modes. */
    public enum Mode {
        BROWSE,
        FILTER,
        CONTEXT
    }

    public static final List<Hint> PICKER_HINTS = List.of(
            new Hint("enter", "open"),
            new Hint("←→", "fold"),
            new Hint("/", "filter"),
            new Hint("c", "scope"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    public static final List<Hint> FILTER_HINTS =
            List.of(new Hint("type", "to filter"), new Hint("enter", "open"), new Hint("esc", "clear"));

    public static final List<Hint> CONTEXT_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("type", "a login"), new Hint("enter", "load"), new Hint("esc", "close"));

    /**
     * Status bar of a repository screen. Enter and s appear only when they do something: the plan decides, so the bar
     * never offers a key that would be refused.
     */
    public static List<Hint> repositoryHints(Optional<RepoOperation> update, boolean syncFork) {
        List<Hint> hints = new ArrayList<>();
        update.ifPresent(
                operation -> hints.add(new Hint("enter", operation.label().toLowerCase())));
        if (syncFork) {
            hints.add(new Hint("s", "sync fork"));
        }
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("p", "repositories"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    public static final List<Hint> CONFIRM_HINTS =
            List.of(new Hint("enter", "confirm"), new Hint("esc", "cancel"), new Hint("q", "quit"));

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
            new Hint("s", "Repository: sync the fork from its upstream"),
            new Hint("?", "Show or hide this help"),
            new Hint("esc", "Close help, clear the filter, or go back"),
            new Hint("q", "Quit"),
            new Hint("ctrl+c", "Quit"));

    private KeyMap() {}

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

    /** Backspace deletes; printable characters are typed; other keys are ignored. */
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
