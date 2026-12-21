package io.github.jonesbusy.ghluna.tui;

/**
 * The keyboard help popup: whether it is open, the keyword typed after {@code /} that narrows the shortcuts it lists,
 * and the row it starts from. {@code typing} says whether the keys go to the keyword; Enter ends the typing and keeps
 * the keyword, and Esc clears it before it closes the popup.
 *
 * @param visible whether the popup covers the screen
 * @param keyword the words the shortcuts must match, empty for all of them
 * @param typing whether the keys go to the keyword
 * @param scroll the first row shown, counted from the top of the list the keyword leaves
 */
public record KeyHelp(boolean visible, String keyword, boolean typing, int scroll) {

    public static final KeyHelp CLOSED = new KeyHelp(false, "", false, 0);

    public KeyHelp {
        keyword = keyword == null ? "" : keyword;
        scroll = Math.max(0, scroll);
    }

    /** Open, with every shortcut shown from the top. */
    public static KeyHelp opened() {
        return new KeyHelp(true, "", false, 0);
    }

    /** Whether a keyword is typed or set: the line with it shows then, and Esc clears it first. */
    public boolean active() {
        return typing || !keyword.isEmpty();
    }

    /** The rows the popup lists in a terminal this tall: the borders take two, and the keyword line one while it shows. */
    public int visibleRows(int height) {
        return Math.max(1, height - 2 - (active() ? 1 : 0));
    }

    /** A new keyword starts the list again from its top. */
    public KeyHelp withKeyword(String value) {
        return new KeyHelp(visible, value, typing, 0);
    }

    public KeyHelp withTyping(boolean stillTyping) {
        return new KeyHelp(visible, keyword, stillTyping, scroll);
    }

    public KeyHelp withScroll(int value) {
        return new KeyHelp(visible, keyword, typing, value);
    }
}
