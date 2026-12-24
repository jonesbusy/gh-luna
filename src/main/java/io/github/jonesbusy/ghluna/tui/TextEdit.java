package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import java.util.ArrayList;
import java.util.List;

/**
 * A multi-line text being edited: its lines and the cursor. Pure: each edit returns a new value. {@code column} is a
 * char index into the cursor's line that never splits a code point. Long lines wrap on screen, at {@code width}
 * columns, and up and down move by those screen rows.
 */
public record TextEdit(List<String> lines, int row, int column) {

    public TextEdit {
        lines = lines.isEmpty() ? List.of("") : List.copyOf(lines);
        row = Math.min(Math.max(row, 0), lines.size() - 1);
        String line = lines.get(row);
        column = Math.min(Math.max(column, 0), line.length());
        if (column > 0 && column < line.length() && Character.isLowSurrogate(line.charAt(column))) {
            column--;
        }
    }

    /** The text, with the cursor at its start. Windows line endings become plain line breaks. */
    public static TextEdit of(String text) {
        return new TextEdit(List.of(normalised(text).split("\n", -1)), 0, 0);
    }

    /** The text with Windows and old Mac line endings as plain line breaks, as the editor holds it. */
    static String normalised(String text) {
        return text.replace("\r\n", "\n").replace("\r", "\n");
    }

    public String text() {
        return String.join("\n", lines);
    }

    private String line() {
        return lines.get(row);
    }

    /** Inserts text at the cursor; a line break in it splits the line. Tabs become four spaces. */
    public TextEdit typed(String value) {
        String text = value.replace("\r\n", "\n").replace("\r", "\n").replace("\t", "    ");
        String before = line().substring(0, column);
        String after = line().substring(column);
        String[] parts = (before + text).split("\n", -1);
        List<String> next = new ArrayList<>(lines.subList(0, row));
        for (int index = 0; index < parts.length - 1; index++) {
            next.add(parts[index]);
        }
        String last = parts[parts.length - 1];
        next.add(last + after);
        next.addAll(lines.subList(row + 1, lines.size()));
        return new TextEdit(next, row + parts.length - 1, last.length());
    }

    public TextEdit newline() {
        return typed("\n");
    }

    /** Deletes the character before the cursor; at the start of a line, joins it to the line above. */
    public TextEdit backspace() {
        if (column > 0) {
            int start = line().offsetByCodePoints(column, -1);
            return withLine(line().substring(0, start) + line().substring(column), start);
        }
        if (row == 0) {
            return this;
        }
        List<String> next = new ArrayList<>(lines);
        String above = next.get(row - 1);
        next.set(row - 1, above + line());
        next.remove(row);
        return new TextEdit(next, row - 1, above.length());
    }

    /** Deletes the character after the cursor; at the end of a line, joins the line below to it. */
    public TextEdit delete() {
        if (column < line().length()) {
            int end = line().offsetByCodePoints(column, 1);
            return withLine(line().substring(0, column) + line().substring(end), column);
        }
        if (row == lines.size() - 1) {
            return this;
        }
        List<String> next = new ArrayList<>(lines);
        next.set(row, line() + next.get(row + 1));
        next.remove(row + 1);
        return new TextEdit(next, row, column);
    }

    private TextEdit withLine(String value, int newColumn) {
        List<String> next = new ArrayList<>(lines);
        next.set(row, value);
        return new TextEdit(next, row, newColumn);
    }

    public TextEdit left() {
        if (column > 0) {
            return new TextEdit(lines, row, line().offsetByCodePoints(column, -1));
        }
        return row == 0 ? this : new TextEdit(lines, row - 1, lines.get(row - 1).length());
    }

    public TextEdit right() {
        if (column < line().length()) {
            return new TextEdit(lines, row, line().offsetByCodePoints(column, 1));
        }
        return row == lines.size() - 1 ? this : new TextEdit(lines, row + 1, 0);
    }

    public TextEdit home() {
        return new TextEdit(lines, row, 0);
    }

    public TextEdit end() {
        return new TextEdit(lines, row, line().length());
    }

    /** Up one screen row: within a wrapped line first, then to the last row of the line above. */
    public TextEdit up(int width) {
        List<Integer> starts = starts(line(), width);
        int chunk = chunkOf(starts, column);
        int offset = column - starts.get(chunk);
        if (chunk > 0) {
            return new TextEdit(lines, row, at(line(), starts, chunk - 1, offset));
        }
        if (row == 0) {
            return new TextEdit(lines, 0, 0);
        }
        String above = lines.get(row - 1);
        List<Integer> aboveStarts = starts(above, width);
        return new TextEdit(lines, row - 1, at(above, aboveStarts, aboveStarts.size() - 1, offset));
    }

    /** Down one screen row: within a wrapped line first, then to the first row of the line below. */
    public TextEdit down(int width) {
        List<Integer> starts = starts(line(), width);
        int chunk = chunkOf(starts, column);
        int offset = column - starts.get(chunk);
        if (chunk < starts.size() - 1) {
            return new TextEdit(lines, row, at(line(), starts, chunk + 1, offset));
        }
        if (row == lines.size() - 1) {
            return end();
        }
        String below = lines.get(row + 1);
        return new TextEdit(lines, row + 1, at(below, starts(below, width), 0, offset));
    }

    public TextEdit up(int width, int rows) {
        TextEdit edit = this;
        for (int index = 0; index < rows; index++) {
            edit = edit.up(width);
        }
        return edit;
    }

    public TextEdit down(int width, int rows) {
        TextEdit edit = this;
        for (int index = 0; index < rows; index++) {
            edit = edit.down(width);
        }
        return edit;
    }

    /** The char index in {@code line} at {@code offset} into the chunk, kept inside it and on a code point. */
    private static int at(String line, List<Integer> starts, int chunk, int offset) {
        int start = starts.get(chunk);
        int end = chunk + 1 < starts.size() ? starts.get(chunk + 1) : line.length();
        int index = Math.min(start + offset, end);
        // A wrapped chunk ends where the next begins: stay on this row, before its last character
        if (chunk + 1 < starts.size() && index == end && end > start) {
            index = line.offsetByCodePoints(end, -1);
        }
        while (index > 0 && index < line.length() && Character.isLowSurrogate(line.charAt(index))) {
            index--;
        }
        return index;
    }

    /** The chunk that holds the char index: the last chunk whose start is not after it. */
    static int chunkOf(List<Integer> starts, int column) {
        int chunk = 0;
        for (int index = 0; index < starts.size(); index++) {
            if (starts.get(index) <= column) {
                chunk = index;
            }
        }
        return chunk;
    }

    /**
     * Where each screen row of {@code line} starts, as char indexes, when it wraps at {@code width} display columns.
     * A row breaks after its last space, as prose wraps; a word longer than the row is split. An empty line is one
     * row. Wide characters never split across rows.
     */
    public static List<Integer> starts(String line, int width) {
        int room = Math.max(1, width);
        List<Integer> starts = new ArrayList<>();
        starts.add(0);
        int start = 0;
        int index = 0;
        // At least the width of the row so far: the row itself is measured only once it may be full
        int atMost = 0;
        while (index < line.length()) {
            int codePoint = line.codePointAt(index);
            int next = index + Character.charCount(codePoint);
            atMost += codePoint < 0x7F ? 1 : 2;
            if (index > start && atMost > room && CharWidth.of(line.substring(start, next)) > room) {
                int space = line.lastIndexOf(' ', index - 1);
                start = space >= start && space + 1 < index ? space + 1 : index;
                starts.add(start);
                index = start;
                atMost = 0;
                continue;
            }
            index = next;
        }
        return starts;
    }
}
