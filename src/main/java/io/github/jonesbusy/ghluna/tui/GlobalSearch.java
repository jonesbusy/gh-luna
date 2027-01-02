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
 * @param code the same tab on code, with a query and results of its own
 */
public record GlobalSearch(
        ListFilter draft,
        String query,
        Items results,
        int cursor,
        long requestId,
        boolean growing,
        Optional<Note> note,
        CodeSearch code) {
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
    static final GlobalSearch EMPTY = new GlobalSearch(
            ListFilter.initial(), "", new Items.Ready(List.of()), 0, 0, false, Optional.empty(), CodeSearch.EMPTY);

    List<WorkItem> rows() {
        return results instanceof Items.Ready ready ? ready.items() : List.of();
    }

    Optional<WorkItem> selected() {
        return rows().isEmpty() ? Optional.empty() : Optional.of(rows().get(cursor));
    }

    boolean loading() {
        return requestId != 0;
    }

    GlobalSearch withCode(CodeSearch value) {
        return new GlobalSearch(draft, query, results, cursor, requestId, growing, note, value);
    }

    /** The query of what the tab is on: code, or issues and pull requests. */
    ListFilter typed() {
        return code.shown() ? code.draft() : draft;
    }

    /** The last query sent, of what the tab is on. */
    String sent() {
        return code.shown() ? code.query() : query;
    }

    /** Nothing typed and nothing found, in what the tab is on. */
    GlobalSearch cleared() {
        return code.shown() ? withCode(code.cleared()) : EMPTY.withCode(code);
    }

    GlobalSearch editing(ListFilter filter) {
        if (code.shown()) {
            return withCode(code.editing(filter));
        }
        return new GlobalSearch(
                filter.typing() ? filter : filter.withKeyword(query, false),
                query,
                results,
                cursor,
                requestId,
                growing,
                note,
                code);
    }

    GlobalSearch moved(int delta) {
        return withRows(results, Math.clamp((long) cursor + delta, 0, Math.max(0, rows().size() - 1)));
    }

    GlobalSearch withNote(Optional<Note> value) {
        return new GlobalSearch(draft, query, results, cursor, requestId, growing, value, code);
    }

    /** A new search: nothing found before answers it. */
    GlobalSearch searching(String terms, long id) {
        return new GlobalSearch(
                draft.withKeyword(terms, false), terms, new Items.Loading(), 0, id, false, Optional.empty(), code);
    }

    /** The page after the results, or the same search again: the results stay until the answer comes. */
    GlobalSearch reading(long id, boolean more) {
        return new GlobalSearch(draft, query, results, cursor, id, more, Optional.empty(), code);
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
        return new GlobalSearch(draft, query, next, row, 0, false, note, code);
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
        return new GlobalSearch(draft, query, items, row, requestId, growing, note, code);
    }
}
