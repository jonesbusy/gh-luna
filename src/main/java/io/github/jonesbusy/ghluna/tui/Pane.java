package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * One list and the row under the cursor. {@link #rows()} is what the list shows: the items the filter keeps. The cursor
 * is clamped when read, so a shorter list never points past its end.
 *
 * @param growing the read of the pages after the ones listed, while it runs: the list grows when it answers
 * @param found what GitHub's search found for the keyword, shown beside the items while the keyword is the one searched
 */
public record Pane(Items items, int cursor, ListFilter filter, OptionalLong growing, Found found) {

    /** How close to the end of a list the cursor gets before the next pages are read: about a screen of rows. */
    static final int LOOKAHEAD = 30;

    public Pane(Items items, int cursor, ListFilter filter) {
        this(items, cursor, filter, OptionalLong.empty(), Found.NONE);
    }

    public Pane(Items items, int cursor, ListFilter filter, OptionalLong growing) {
        this(items, cursor, filter, growing, Found.NONE);
    }

    public static Pane loading() {
        return new Pane(new Items.Loading(), 0, ListFilter.initial());
    }

    /** Every item GitHub listed, before the filter. */
    public List<WorkItem> allRows() {
        return items instanceof Items.Ready ready ? ready.items() : List.of();
    }

    /**
     * The items the filter keeps, with what GitHub's search found for its keyword, in the order it chose. Asked by every
     * frame and every key, so a list of thousands is filtered and sorted once until it or the filter changes.
     */
    public List<WorkItem> rows() {
        return Rows.of(allRows(), shownFilter(), found.itemsFor(filter.keyword()));
    }

    /** How many items are left out only because they are stale. */
    public int staleHidden() {
        return Rows.staleHidden(allRows(), shownFilter(), found.itemsFor(filter.keyword()));
    }

    /** Whether GitHub's search answered the keyword: its items show, and the list grows by reading more of them. */
    public boolean searchShown() {
        return found.shownFor(filter.keyword());
    }

    /**
     * The filter the rows go through: stale items are hidden as the list opens, but not among what was searched for on
     * purpose, nor while the same keyword is searched again and what it found stays on screen.
     */
    private ListFilter shownFilter() {
        boolean searched = searchShown()
                || (found.isSearching() && !found.itemsFor(filter.keyword()).isEmpty());
        return searched && filter.hideStale() ? filter.toggledStale() : filter;
    }

    /**
     * Whether Enter should ask GitHub's search for the keyword: the list holds only part of what GitHub has, the
     * keyword has terms GitHub answers, and the same search is not already on its way. A keyword searched before is
     * searched again, so Enter while typing always searches.
     */
    public boolean wantsSearch() {
        return items instanceof Items.Ready ready
                && ready.more()
                && RepoSearch.searchable(filter.keyword())
                && !(found.answers(filter.keyword()) && found.isSearching());
    }

    /** The keyword is being searched on GitHub under {@code requestId}. */
    public Pane searching(long requestId) {
        return new Pane(items, cursor, filter, growing, found.searching(filter.keyword(), requestId));
    }

    /** The answer to the search {@code requestId}, the cursor on the item it was on. */
    public Pane searched(long requestId, Items answer) {
        return anchored(new Pane(items, cursor, filter, growing, found.answered(requestId, answer)));
    }

    /**
     * Whether the pages after what GitHub's search found should be read now: it found more, and the cursor is within
     * {@link #LOOKAHEAD} rows of the end, as for the list's own pages ({@link #wantsMore}).
     */
    public boolean wantsMoreFound() {
        return searchShown() && found.canGrow() && clampedCursor() >= rows().size() - LOOKAHEAD;
    }

    /** The pages after what GitHub's search found are being read under {@code requestId}. */
    public Pane growingFound(long requestId) {
        return new Pane(items, cursor, filter, growing, found.growing(requestId));
    }

    /** The answer to the read {@code requestId} of more of what GitHub found: added at the end, the cursor where it was. */
    public Pane grownFound(long requestId, Items answer) {
        return anchored(new Pane(items, cursor, filter, growing, found.grown(requestId, answer)));
    }

    /** {@code change} applied to every item, those GitHub's search found included, as after a change made here. */
    public Pane mapped(UnaryOperator<WorkItem> change, Instant readAt) {
        return new Pane(items, cursor, filter, growing, found.mapped(change))
                .withItems(Items.mapped(items, change), readAt);
    }

    /** The items for which {@code keep} holds, those GitHub's search found included, as after a change made here. */
    public Pane filtered(Predicate<WorkItem> keep, Instant readAt) {
        return new Pane(items, cursor, filter, growing, found.filtered(keep))
                .withItems(Items.filtered(items, keep), readAt);
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<WorkItem> selected() {
        List<WorkItem> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public Pane moved(int delta) {
        return new Pane(items, clampedCursor() + delta, filter, growing, found);
    }

    /**
     * New items from GitHub: the filter is kept, and the lists are read now. The cursor stays on the item it was on, so
     * an item that moved up does not leave space or Enter acting on another one.
     */
    public Pane withItems(Items value, Instant readAt) {
        if (items instanceof Items.Ready ready && !(value instanceof Items.Ready)) {
            // A refresh never blanks the list: what it shows stays, with the reason it could not be read again
            String reason = switch (value) {
                case Items.Failed failed -> "Cannot refresh: " + failed.message();
                case Items.NeedsSignIn ignored -> "Cannot refresh: sign in to GitHub";
                default -> null;
            };
            if (reason != null) {
                return new Pane(
                        new Items.Ready(
                                ready.items(), Optional.of(reason), ready.more(), ready.pages(), false, ready.total()),
                        cursor,
                        filter,
                        growing,
                        found);
            }
        }
        return anchored(new Pane(value, cursor, filter.readAt(readAt), growing, found));
    }

    /**
     * Whether the pages after the ones listed should be read now: GitHub has more, nothing is read already, and the
     * cursor is within {@link #LOOKAHEAD} rows of the end of what the filter shows. A filter that keeps few rows asks
     * as soon as the cursor moves, so scrolling through a narrow filter reads further back.
     */
    public boolean wantsMore() {
        return growing.isEmpty()
                && !searchShown()
                && items instanceof Items.Ready ready
                && ready.canGrow()
                && clampedCursor() >= rows().size() - LOOKAHEAD;
    }

    /** The list is being read again: it does not grow until that read answers. */
    public Pane rereading() {
        if (!(items instanceof Items.Ready ready) || ready.reading()) {
            return this;
        }
        return new Pane(
                new Items.Ready(ready.items(), ready.notice(), ready.more(), ready.pages(), true, ready.total()),
                cursor,
                filter,
                growing,
                found);
    }

    /** The pages after the ones listed are being read under {@code requestId}. */
    public Pane growing(long requestId) {
        return new Pane(items, cursor, filter, OptionalLong.of(requestId), found);
    }

    /**
     * The answer to the read {@code requestId}: its items added at the end, the cursor on the item it was on. An answer
     * to an earlier read, or one that failed, only ends the wait.
     */
    public Pane grown(long requestId, Optional<Items.Ready> next) {
        if (growing.isEmpty() || growing.getAsLong() != requestId) {
            return this;
        }
        if (next.isEmpty() || !(items instanceof Items.Ready ready)) {
            return new Pane(items, cursor, filter, OptionalLong.empty(), found);
        }
        return anchored(new Pane(ready.extendedBy(next.get()), cursor, filter, OptionalLong.empty(), found));
    }

    /** {@code next} with its cursor on the item this pane's cursor is on, when it still lists it. */
    private Pane anchored(Pane next) {
        int index = selected().map(item -> indexOf(next.rows(), item)).orElse(-1);
        return index < 0 ? next : new Pane(next.items(), index, next.filter(), next.growing(), next.found());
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
            return new Pane(items, 0, value, growing, found);
        }
        Pane next = new Pane(items, cursor, value, growing, found);
        if (value.sort() == filter.sort()) {
            return next;
        }
        int index = selected().map(item -> indexOf(next.rows(), item)).orElse(-1);
        return index < 0 ? next : new Pane(items, index, value, growing, found);
    }

    /**
     * The last lists filtered, by the identity of the items and the filter. A few entries: the pull requests, the issues
     * and the dashboard's lists are asked in turn while one frame is drawn.
     */
    private static final class Rows {

        private record Entry(
                List<WorkItem> items, List<WorkItem> found, ListFilter filter, List<WorkItem> rows, int staleHidden) {}

        private static final int SIZE = 8;
        private static final Entry[] ENTRIES = new Entry[SIZE];
        private static int next;

        static List<WorkItem> of(List<WorkItem> items, ListFilter filter, List<WorkItem> found) {
            return entry(items, filter, found).rows();
        }

        static int staleHidden(List<WorkItem> items, ListFilter filter, List<WorkItem> found) {
            return entry(items, filter, found).staleHidden();
        }

        private static synchronized Entry entry(List<WorkItem> items, ListFilter filter, List<WorkItem> found) {
            if (items.isEmpty() && found.isEmpty()) {
                return new Entry(items, found, filter, List.of(), 0);
            }
            for (Entry entry : ENTRIES) {
                if (entry != null
                        && entry.items() == items
                        && entry.found() == found
                        && entry.filter().equals(filter)) {
                    return entry;
                }
            }
            Entry made = new Entry(items, found, filter, filter.apply(items, found), filter.staleHidden(items, found));
            ENTRIES[next] = made;
            next = (next + 1) % SIZE;
            return made;
        }
    }
}
