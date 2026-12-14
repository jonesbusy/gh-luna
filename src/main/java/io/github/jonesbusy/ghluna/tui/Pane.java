package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One list and the row under the cursor. {@link #rows()} is what the list shows: the items the filter keeps. The cursor
 * is clamped when read, so a shorter list never points past its end.
 */
public record Pane(Items items, int cursor, ListFilter filter) {

    public static Pane loading() {
        return new Pane(new Items.Loading(), 0, ListFilter.initial());
    }

    /** Every item GitHub listed, before the filter. */
    public List<WorkItem> allRows() {
        return items instanceof Items.Ready ready ? ready.items() : List.of();
    }

    /** The items the filter keeps, in GitHub's order. */
    public List<WorkItem> rows() {
        return allRows().stream().filter(filter::keeps).toList();
    }

    /** How many items are left out only because they are stale. */
    public int staleHidden() {
        return (int) allRows().stream()
                .filter(item -> filter.hideStale() && filter.stale(item))
                .count();
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<WorkItem> selected() {
        List<WorkItem> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public Pane moved(int delta) {
        return new Pane(items, clampedCursor() + delta, filter);
    }

    /** New items from GitHub: the filter is kept, and the lists are read now. */
    public Pane withItems(Items value, Instant readAt) {
        return new Pane(value, cursor, filter.readAt(readAt));
    }

    public Pane withFilter(ListFilter value) {
        return new Pane(items, value.keyword().equals(filter.keyword()) ? cursor : 0, value);
    }
}
