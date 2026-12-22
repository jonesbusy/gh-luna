package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The order of a pull request or issue list. {@link #UPDATED} is GitHub's own order, so it is the default and the
 * list's note does not name it. {@code S} offers them in a popup; {@link #REPOSITORY} is left out where every item comes
 * from the same repository, and {@link #READY} where the list holds only issues.
 *
 * <p>Every order sorts on a field each row already carries, read with the list: the review state, the checks and the
 * conflicts of a pull request are not in GitHub's listings, so they are not orders here. A list GitHub has more of is
 * sorted as far as it is read: the items read as the cursor nears the end take their place in the order.
 */
public enum ListSort {
    UPDATED("recently updated"),
    STALEST("least recently updated"),
    NEWEST("newest"),
    OLDEST("oldest"),
    TITLE("title"),
    AUTHOR("author"),
    ASSIGNEE("assignee"),
    LABELS("labels"),
    READY("ready for review"),
    REPOSITORY("repository");

    private final String label;

    ListSort(String label) {
        this.label = label;
    }

    /** How the note after a list's title names the order, and the popup lists it. */
    public String label() {
        return label;
    }

    /**
     * The orders {@code S} offers, the default first. {@code acrossRepos} is whether the list mixes repositories,
     * {@code pullRequests} whether it can hold pull requests.
     */
    public static List<ListSort> choices(boolean acrossRepos, boolean pullRequests) {
        return Arrays.stream(values())
                .filter(sort -> acrossRepos || sort != REPOSITORY)
                .filter(sort -> pullRequests || sort != READY)
                .toList();
    }

    /** The items in this order. The sort is stable, so ties keep GitHub's order. */
    public List<WorkItem> sorted(List<WorkItem> items) {
        return this == UPDATED ? items : items.stream().sorted(comparator()).toList();
    }

    private Comparator<WorkItem> comparator() {
        return switch (this) {
            case UPDATED -> Comparator.comparing(WorkItem::updatedAt).reversed();
            case STALEST -> Comparator.comparing(WorkItem::updatedAt);
            // Inside one repository the numbers follow the creation, so this is also the order of the numbers
            case NEWEST ->
                Comparator.comparing(WorkItem::createdAt)
                        .thenComparingInt(WorkItem::number)
                        .reversed();
            case OLDEST -> Comparator.comparing(WorkItem::createdAt).thenComparingInt(WorkItem::number);
            case TITLE -> Comparator.comparing(WorkItem::title, String.CASE_INSENSITIVE_ORDER);
            case AUTHOR -> Comparator.comparing(WorkItem::author, String.CASE_INSENSITIVE_ORDER);
            // Items nobody is assigned to, or nothing labelled, go last: the point is to bring the others together
            case ASSIGNEE -> lastWhenEmpty(item -> first(item.assignees()));
            case LABELS -> lastWhenEmpty(item -> first(item.labels()));
            // Drafts last, an issue counts as ready: what can be reviewed now comes first
            case READY -> Comparator.comparing(WorkItem::draft);
            case REPOSITORY ->
                Comparator.comparing((WorkItem item) -> item.repo().fullName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingInt(WorkItem::number).reversed());
        };
    }

    private static Comparator<WorkItem> lastWhenEmpty(Function<WorkItem, Optional<String>> key) {
        return Comparator.comparing(
                key,
                Comparator.<Optional<String>, Boolean>comparing(Optional::isEmpty)
                        .thenComparing(name -> name.orElse(""), String.CASE_INSENSITIVE_ORDER));
    }

    private static Optional<String> first(List<String> names) {
        return names.stream().min(String.CASE_INSENSITIVE_ORDER);
    }
}
