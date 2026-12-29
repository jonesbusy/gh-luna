package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;

/** The draft query and the results of the last submitted GitHub search. */
public record GlobalSearch(ListFilter draft, String query, Items results, int cursor, long requestId) {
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
    static final GlobalSearch EMPTY = new GlobalSearch(ListFilter.initial(), "", new Items.Ready(List.of()), 0, 0);

    List<WorkItem> rows() {
        return results instanceof Items.Ready ready ? ready.items() : List.of();
    }

    Optional<WorkItem> selected() {
        return rows().isEmpty() ? Optional.empty() : Optional.of(rows().get(cursor));
    }

    GlobalSearch editing(ListFilter filter) {
        return new GlobalSearch(
                filter.typing() ? filter : filter.withKeyword(query, false), query, results, cursor, requestId);
    }

    GlobalSearch moved(int delta) {
        return new GlobalSearch(
                draft, query, results, Math.clamp((long) cursor + delta, 0, Math.max(0, rows().size() - 1)), requestId);
    }

    GlobalSearch requesting(String terms, long id, boolean more) {
        return new GlobalSearch(
                draft.withKeyword(terms, false), terms, more ? results : new Items.Loading(), more ? cursor : 0, id);
    }

    GlobalSearch answered(Items answer) {
        if (results instanceof Items.Ready previous) {
            answer = answer instanceof Items.Ready next
                    ? previous.extendedBy(next)
                    : new Items.Ready(
                            previous.items(),
                            Optional.of(
                                    answer instanceof Items.Failed failed ? failed.message() : "Sign in to load more"),
                            true,
                            previous.pages(),
                            false,
                            previous.total());
        }
        return new GlobalSearch(draft, query, answer, cursor, 0);
    }
}
