package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;

/**
 * What a picker ticks: the labels of a pull request or an issue ({@code l}), its assignees ({@code I}), or the users and
 * teams asked to review a pull request ({@code Q}).
 */
public enum Picking {
    LABELS("labels", "label", PullOperation.RELABEL),
    ASSIGNEES("assignees", "assignee", PullOperation.REASSIGN),
    REVIEWERS("reviewers", "reviewer", PullOperation.REQUEST_REVIEWS);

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
            case REQUEST_REVIEWS -> Optional.of(REVIEWERS);
            default -> Optional.empty();
        };
    }

    /** Copilot cloud needs its own confirmation, even when another marked issue already has it. */
    boolean editable(String name) {
        return this != ASSIGNEES || !CopilotTarget.isAgent(name);
    }

    /** What the item has of it now, as the list read it. A list does not read the review requests. */
    List<String> of(WorkItem item) {
        return switch (this) {
            case LABELS -> item.labels();
            case ASSIGNEES -> item.assignees();
            case REVIEWERS -> List.of();
        };
    }

    /** The change that adds {@code added} and removes {@code removed}, the others staying. */
    PullChange change(List<String> added, List<String> removed) {
        return switch (this) {
            case LABELS -> new PullChange.Labels(added, removed);
            case ASSIGNEES -> new PullChange.Assignees(added, removed);
            case REVIEWERS -> new PullChange.Reviewers(added, removed);
        };
    }
}
