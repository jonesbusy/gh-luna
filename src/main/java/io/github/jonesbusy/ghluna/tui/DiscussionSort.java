package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The orders {@code S} offers on the discussions tab, the default first. Ties keep the most recently updated first.
 * gh-luna orders the discussions it holds: GitHub's list knows two of these orders only, and its search none.
 */
public enum DiscussionSort {
    /** The pinned ones first, as GitHub shows them: in any other order they take their place among the others. */
    UPDATED(
            "Recently updated",
            Comparator.comparing(Discussion::pinned)
                    .thenComparing(Discussion::updatedAt)
                    .reversed()),
    LEAST_UPDATED("Least recently updated", Comparator.comparing(Discussion::updatedAt)),
    NEWEST("Newest first", Comparator.comparing(Discussion::createdAt).reversed()),
    OLDEST("Oldest first", Comparator.comparing(Discussion::createdAt)),
    UPVOTES("Most upvoted", Comparator.comparing(Discussion::upvotes).reversed()),
    COMMENTS("Most commented", Comparator.comparing(Discussion::comments).reversed()),
    TITLE("Title", Comparator.comparing(discussion -> discussion.title().toLowerCase(Locale.ROOT))),
    CATEGORY(
            "Category",
            Comparator.comparing(discussion -> discussion.category().name().toLowerCase(Locale.ROOT)));

    private final String label;
    private final Comparator<Discussion> order;

    DiscussionSort(String label, Comparator<Discussion> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<Discussion> sorted(List<Discussion> discussions) {
        Comparator<Discussion> updated =
                Comparator.comparing(Discussion::updatedAt).reversed();
        return discussions.stream().sorted(order.thenComparing(updated)).toList();
    }
}
