package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;

/** What a picker ticks: the labels of a pull request or an issue ({@code l}), or its assignees ({@code I}). */
public enum Picking {
    LABELS("labels", "label", PullOperation.RELABEL),
    ASSIGNEES("assignees", "assignee", PullOperation.REASSIGN);

    private final String plural;
    private final String singular;
    private final PullOperation operation;

    Picking(String plural, String singular, PullOperation operation) {
        this.plural = plural;
        this.singular = singular;
        this.operation = operation;
    }

    /** "labels" or "assignees". */
    public String plural() {
        return plural;
    }

    /** "label" or "assignee". */
    public String singular() {
        return singular;
    }

    /** The change a confirmed choice makes. */
    public PullOperation operation() {
        return operation;
    }

    /** The picker whose choice {@code operation} writes, if any. */
    static Optional<Picking> changedBy(PullOperation operation) {
        return switch (operation) {
            case RELABEL -> Optional.of(LABELS);
            case REASSIGN -> Optional.of(ASSIGNEES);
            default -> Optional.empty();
        };
    }

    /** What the item has of it now, as the list read it. */
    List<String> of(WorkItem item) {
        return this == LABELS ? item.labels() : item.assignees();
    }

    /** The change that adds {@code added} and removes {@code removed}, the others staying. */
    PullChange change(List<String> added, List<String> removed) {
        return this == LABELS ? new PullChange.Labels(added, removed) : new PullChange.Assignees(added, removed);
    }
}
