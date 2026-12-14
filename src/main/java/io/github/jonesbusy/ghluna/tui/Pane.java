package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;

/** One list and the row under the cursor. The cursor is clamped when read, so a shorter list never points past its end. */
public record Pane(Items items, int cursor) {

    public static Pane loading() {
        return new Pane(new Items.Loading(), 0);
    }

    public List<WorkItem> rows() {
        return items instanceof Items.Ready ready ? ready.items() : List.of();
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<WorkItem> selected() {
        List<WorkItem> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public Pane moved(int delta) {
        return new Pane(items, clampedCursor() + delta);
    }

    public Pane withItems(Items value) {
        return new Pane(value, cursor);
    }
}
