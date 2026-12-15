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

    /** The items the filter keeps, in the order it chose. */
    public List<WorkItem> rows() {
        return filter.apply(allRows());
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

    /**
     * New items from GitHub: the filter is kept, and the lists are read now. The cursor stays on the item it was on, so
     * an item that moved up does not leave space or Enter acting on another one.
     */
    public Pane withItems(Items value, Instant readAt) {
        Pane next = new Pane(value, cursor, filter.readAt(readAt));
        int index = selected().map(item -> indexOf(next.rows(), item)).orElse(-1);
        return index < 0 ? next : new Pane(value, index, next.filter());
    }

    /** Where the same pull request or issue is in {@code rows}, whatever changed about it, or -1. */
    static int indexOf(List<WorkItem> rows, WorkItem item) {
        for (int index = 0; index < rows.size(); index++) {
            WorkItem row = rows.get(index);
            if (row.number() == item.number() && row.repo().equals(item.repo())) {
                return index;
            }
        }
        return -1;
    }

    /** A new keyword starts at the top; a new order keeps the cursor on the item it was on. */
    public Pane withFilter(ListFilter value) {
        if (!value.keyword().equals(filter.keyword())) {
            return new Pane(items, 0, value);
        }
        Pane next = new Pane(items, cursor, value);
        if (value.sort() == filter.sort()) {
            return next;
        }
        int index = selected().map(item -> indexOf(next.rows(), item)).orElse(-1);
        return index < 0 ? next : new Pane(items, index, value);
    }
}
