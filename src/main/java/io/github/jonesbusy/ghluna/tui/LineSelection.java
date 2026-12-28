package io.github.jonesbusy.ghluna.tui;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

/** A range of original lines, independent of how a popup wraps them on screen. */
record LineSelection(int anchor, int cursor) {
    LineSelection to(int line) {
        return new LineSelection(anchor, line);
    }

    int first() {
        return Math.min(anchor, cursor);
    }

    int last() {
        return Math.max(anchor, cursor);
    }

    boolean contains(int line) {
        return line >= first() && line <= last();
    }

    static <T> String copy(List<T> lines, int first, int last, Function<T, String> text) {
        if (lines.isEmpty()) {
            return "";
        }
        return lines.subList(first, last + 1).stream().map(text).collect(Collectors.joining("\n"));
    }
}
