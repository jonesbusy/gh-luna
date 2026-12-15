package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The order of a pull request or issue list. {@link #UPDATED} is GitHub's own order, so it is the default and the
 * list's note does not name it. {@code S} offers them in a popup; {@link #REPOSITORY} is left out where every item comes
 * from the same repository.
 */
public enum ListSort {
    UPDATED("recently updated"),
    STALEST("least recently updated"),
    NUMBER("number"),
    TITLE("title"),
    AUTHOR("author"),
    LABELS("labels"),
    REPOSITORY("repository");

    private final String label;

    ListSort(String label) {
        this.label = label;
    }

    /** How the note after a list's title names the order. */
    public String label() {
        return label;
    }

    /** The orders {@code S} offers, the default first. {@code acrossRepos} is whether the list mixes repositories. */
    public static List<ListSort> choices(boolean acrossRepos) {
        return Arrays.stream(values())
                .filter(sort -> acrossRepos || sort != REPOSITORY)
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
            case NUMBER -> Comparator.comparingInt(WorkItem::number).reversed();
            case TITLE -> Comparator.comparing(WorkItem::title, String.CASE_INSENSITIVE_ORDER);
            case AUTHOR -> Comparator.comparing(WorkItem::author, String.CASE_INSENSITIVE_ORDER);
            // Unlabelled items go last: the point of this order is to bring the labelled ones together
            case LABELS ->
                Comparator.comparing(
                        (WorkItem item) -> firstLabel(item),
                        Comparator.<Optional<String>, Boolean>comparing(Optional::isEmpty)
                                .thenComparing(label -> label.orElse(""), String.CASE_INSENSITIVE_ORDER));
            case REPOSITORY ->
                Comparator.comparing((WorkItem item) -> item.repo().fullName(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(Comparator.comparingInt(WorkItem::number).reversed());
        };
    }

    private static Optional<String> firstLabel(WorkItem item) {
        return item.labels().stream().min(String.CASE_INSENSITIVE_ORDER);
    }
}
