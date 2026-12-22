package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.buffer.Cell;
import dev.tamboui.layout.Rect;
import java.util.regex.Pattern;

/**
 * Text from outside, made safe to draw: files, READMEs, diffs, job logs, comments, names and error messages can hold
 * control characters, and a terminal acts on them rather than showing them. TamboUI turns most C0 controls into a space,
 * but not one that follows a zero-width joiner, and it writes C1 controls as they are. Removing them here keeps a
 * crafted file from moving the cursor, changing the window title or asking the terminal a question whose answer
 * arrives as key presses.
 */
public final class TerminalText {

    /**
     * The escape sequences a log may carry, removed whole so no part of them shows as text: CSI ({@code ESC [}), the
     * string sequences OSC, DCS, SOS, PM and APC up to their terminator (BEL or {@code ESC \}, or the end of the line),
     * and the two-character escapes. The C1 forms of CSI and OSC are removed the same way.
     */
    private static final Pattern ESCAPE = Pattern.compile("(?:\u001B\\[|\u009B)[0-?]*[ -/]*[@-~]?"
            + "|(?:\u001B[\\]PX^_]|[\u009D\u0090\u0098\u009E\u009F])[^\u0007\u001B\u009C]*(?:\u0007|\u001B\\\\|\u009C)?"
            + "|\u001B[ -/]*[0-~]?");

    private TerminalText() {}

    /**
     * {@code text} without control characters: C0 but line breaks and tabs, DEL, C1, and the bidirectional overrides
     * and isolates that can make code in a diff read in another order than it runs. The same string when there is
     * nothing to remove.
     */
    public static String clean(String text) {
        int first = firstUnsafe(text);
        if (first < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        out.append(text, 0, first);
        for (int i = first; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!unsafe(c)) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** {@code text} without its ANSI escape sequences, then {@linkplain #clean cleaned}: for logs, which colour their lines. */
    public static String withoutEscapes(String text) {
        return clean(ESCAPE.matcher(text).replaceAll(""));
    }

    /** Whether {@code c} would reach the terminal as something other than text. */
    static boolean unsafe(char c) {
        return (c < 0x20 && c != '\n' && c != '\t')
                || (c >= 0x7F && c <= 0x9F)
                || (c >= 0x202A && c <= 0x202E)
                || (c >= 0x2066 && c <= 0x2069);
    }

    private static int firstUnsafe(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (unsafe(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Cleans every cell of {@code area} in {@code buffer}: the last guard before a frame reaches the terminal, for text
     * that entered without passing through {@link #clean}. A cell left with nothing reads as a space.
     */
    static void scrub(Buffer buffer, Rect area) {
        Rect within = area.intersection(buffer.area());
        for (int y = within.top(); y < within.bottom(); y++) {
            for (int x = within.left(); x < within.right(); x++) {
                Cell cell = buffer.get(x, y);
                String symbol = cell.symbol();
                // Line breaks and tabs are text in a string, not in a cell
                if (firstUnsafe(symbol) >= 0 || symbol.indexOf('\n') >= 0 || symbol.indexOf('\t') >= 0) {
                    String kept = clean(symbol).replace("\n", "").replace("\t", "");
                    buffer.set(x, y, cell.symbol(kept.isEmpty() ? " " : kept));
                }
            }
        }
    }
}
