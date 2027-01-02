package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import java.util.List;

/**
 * Where the keys type in a one-line input: a filter, a search or a name. One input at most takes the keys, so the model
 * holds a single caret beside the texts. It names the text it was put in: in any other text it is at the end, so an
 * input that opens, or one changed by something else than the keys, never starts with the caret of another.
 *
 * @param cursor a char index into {@code text} that never splits a code point
 */
public record Caret(String text, int cursor) {

    static final String MARK = "▏";

    /** At the end of every text. */
    public static final Caret END = new Caret("", 0);

    /** A text around the caret, cut to the room there is. */
    record Shown(String before, String after) {
        @Override
        public String toString() {
            return before + MARK + after;
        }
    }

    public Caret {
        cursor = Math.clamp(cursor, 0, text.length());
        if (cursor > 0 && cursor < text.length() && Character.isLowSurrogate(text.charAt(cursor))) {
            cursor--;
        }
    }

    /** The caret's place in {@code value}: its end, unless the caret was put in that very text. */
    int in(String value) {
        return value.equals(text) ? cursor : value.length();
    }

    boolean atEnd(String value) {
        return in(value) == value.length();
    }

    Caret left(String value) {
        int at = in(value);
        return new Caret(value, at == 0 ? 0 : value.offsetByCodePoints(at, -1));
    }

    Caret right(String value) {
        int at = in(value);
        return new Caret(value, at == value.length() ? at : value.offsetByCodePoints(at, 1));
    }

    /** {@link #text} is then {@code value} with {@code added} at the caret, which goes after it. */
    Caret typed(String value, String added) {
        int at = in(value);
        return new Caret(value.substring(0, at) + added + value.substring(at), at + added.length());
    }

    /** {@link #text} is then {@code value} without the character before the caret. */
    Caret erased(String value) {
        int at = in(value);
        int start = at == 0 ? 0 : value.offsetByCodePoints(at, -1);
        return new Caret(value.substring(0, start) + value.substring(at), start);
    }

    /** {@code value} up to the end of the word the caret is in. */
    String throughWord(String value) {
        int end = value.indexOf(' ', in(value));
        return end < 0 ? value : value.substring(0, end);
    }

    /** {@link #text} is then {@code value} with the word at the caret completed, the words after it kept. */
    Caret completed(String value, List<String> vocabulary) {
        String head = throughWord(value);
        String completed = FilterQuery.complete(head, vocabulary);
        if (completed.equals(head)) {
            return new Caret(value, in(value));
        }
        String tail = value.substring(head.length());
        // A whole qualifier comes with a space, which the next word has already
        String joined = completed.endsWith(" ") && tail.startsWith(" ") ? tail.substring(1) : tail;
        return new Caret(completed + joined, completed.length());
    }

    /** {@code value} around the caret, its ends cut to {@code room} columns so the caret is always in view. */
    Shown shown(String value, int room) {
        int at = in(value);
        String before = value.substring(0, at);
        String after = value.substring(at);
        int columns = Math.max(4, room);
        if (CharWidth.of(value) <= columns) {
            return new Shown(before, after);
        }
        // What follows the caret keeps a third of the room, and more when there is little before it
        int behind = Math.min(CharWidth.of(after), Math.max(columns / 3, columns - CharWidth.of(before)));
        return new Shown(cutStart(before, columns - behind), cutEnd(after, behind));
    }

    private static String cutStart(String text, int room) {
        return CharWidth.truncateWithEllipsis(text, room, CharWidth.TruncatePosition.START);
    }

    private static String cutEnd(String text, int room) {
        return CharWidth.truncateWithEllipsis(text, room, CharWidth.TruncatePosition.END);
    }
}
