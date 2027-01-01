package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * The draft query and the results of the last submitted GitHub search.
 *
 * @param requestId id of the search on its way, 0 when none is
 * @param growing whether that search reads the page after the results, rather than replacing them
 * @param note what a copy or the browser reported, until the next key
 */
public record GlobalSearch(
        ListFilter draft,
        String query,
        Items results,
        int cursor,
        long requestId,
        boolean growing,
        Optional<Note> note) {
    static final List<String> QUALIFIERS = List.of(
            "is:pr",
            "is:issue",
            "is:open",
            "is:closed",
            "author:",
            "label:",
            "repo:",
            "org:",
            "user:",
            "assignee:",
            "in:title",
            "sort:");
    static final GlobalSearch EMPTY =
            new GlobalSearch(ListFilter.initial(), "", new Items.Ready(List.of()), 0, 0, false, Optional.empty());

    List<WorkItem> rows() {
        return results instanceof Items.Ready ready ? ready.items() : List.of();
    }

    Optional<WorkItem> selected() {
        return rows().isEmpty() ? Optional.empty() : Optional.of(rows().get(cursor));
    }

    boolean loading() {
        return requestId != 0;
    }

    GlobalSearch editing(ListFilter filter) {
        return new GlobalSearch(
                filter.typing() ? filter : filter.withKeyword(query, false),
                query,
                results,
                cursor,
                requestId,
                growing,
                note);
    }

    GlobalSearch moved(int delta) {
        return withRows(results, Math.clamp((long) cursor + delta, 0, Math.max(0, rows().size() - 1)));
    }

    GlobalSearch withNote(Optional<Note> value) {
        return new GlobalSearch(draft, query, results, cursor, requestId, growing, value);
    }

    /** A new search: nothing found before answers it. */
    GlobalSearch searching(String terms, long id) {
        return new GlobalSearch(
                draft.withKeyword(terms, false), terms, new Items.Loading(), 0, id, false, Optional.empty());
    }

    /** The page after the results, or the same search again: the results stay until the answer comes. */
    GlobalSearch reading(long id, boolean more) {
        return new GlobalSearch(draft, query, results, cursor, id, more, Optional.empty());
    }

    GlobalSearch answered(Items answer) {
        Items next = answer;
        int row = 0;
        if (results instanceof Items.Ready previous) {
            row = cursor;
            if (!(answer instanceof Items.Ready found)) {
                String unread = growing ? "Sign in to load more" : "Sign in to refresh";
                next = new Items.Ready(
                        previous.items(),
                        Optional.of(answer instanceof Items.Failed failed ? failed.message() : unread),
                        previous.more() || growing,
                        previous.pages(),
                        false,
                        previous.total());
            } else if (growing) {
                next = previous.extendedBy(found);
            } else {
                row = rowOf(found.items());
            }
        }
        return new GlobalSearch(draft, query, next, row, 0, false, note);
    }

    /** Where {@code items} has the result under the cursor; its row, kept inside the list, when it is gone. */
    private int rowOf(List<WorkItem> items) {
        Optional<ItemRef> chosen = selected().map(ItemRef::of);
        for (int index = 0; index < items.size(); index++) {
            if (chosen.equals(Optional.of(ItemRef.of(items.get(index))))) {
                return index;
            }
        }
        return Math.clamp(cursor, 0, Math.max(0, items.size() - 1));
    }

    /** The results after a change made here: GitHub's search takes a while to see it. */
    GlobalSearch mapped(UnaryOperator<WorkItem> change) {
        return withRows(Items.mapped(results, change), cursor);
    }

    /** The results without those of {@code gone}, the cursor on its result while it stays. */
    GlobalSearch without(Predicate<WorkItem> gone) {
        Items kept = Items.filtered(results, gone.negate());
        return withRows(kept, kept instanceof Items.Ready ready ? rowOf(ready.items()) : cursor);
    }

    private GlobalSearch withRows(Items items, int row) {
        return new GlobalSearch(draft, query, items, row, requestId, growing, note);
    }
}
