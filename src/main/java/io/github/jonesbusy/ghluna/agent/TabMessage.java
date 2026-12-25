package io.github.jonesbusy.ghluna.agent;

/**
 * A message typed into an agent's own interface, where the first characters may mean a command: {@code !} runs a shell
 * command in Claude Code and pi whatever the read-only arguments, {@code /} is a command of the interface, and
 * {@code exit} alone quits it. What gh-luna sends is always text for the agent.
 */
public final class TabMessage {

    /** On the line of the message, not above it: an interface that takes a line at a time reads no command either. */
    static final String GUARD = "Question: ";

    private TabMessage() {}

    /**
     * {@code text} as an interface can only take for text: from its first visible character, without control characters,
     * which could end the paste it arrives in, and after {@link #GUARD} unless it starts with a word of several.
     * Empty when nothing visible is left.
     */
    static String plain(String text) {
        StringBuilder kept = new StringBuilder();
        text.replace("\r\n", "\n")
                .replace('\r', '\n')
                .codePoints()
                .filter(each -> each == '\n' || each == '\t' || !Character.isISOControl(each))
                .forEach(kept::appendCodePoint);
        int start = 0;
        while (start < kept.length() && invisible(kept.codePointAt(start))) {
            start += Character.charCount(kept.codePointAt(start));
        }
        int end = kept.length();
        while (end > start && invisible(kept.codePointBefore(end))) {
            end -= Character.charCount(kept.codePointBefore(end));
        }
        String visible = kept.substring(start, end);
        if (visible.isEmpty()) {
            return "";
        }
        boolean words = Character.isLetterOrDigit(visible.codePointAt(0))
                && visible.codePoints().anyMatch(Character::isWhitespace)
                && !visible.startsWith(GUARD);
        return words ? visible : GUARD + visible;
    }

    /** What the user typed, from a message as the agent's record holds it: without the {@link #GUARD} gh-luna added. */
    public static String typed(String sent) {
        if (sent.startsWith(GUARD)) {
            String rest = sent.substring(GUARD.length());
            if (plain(rest).equals(sent)) {
                return rest;
            }
        }
        return sent;
    }

    private static boolean invisible(int codePoint) {
        return Character.isWhitespace(codePoint)
                || Character.isSpaceChar(codePoint)
                || Character.getType(codePoint) == Character.FORMAT;
    }
}
