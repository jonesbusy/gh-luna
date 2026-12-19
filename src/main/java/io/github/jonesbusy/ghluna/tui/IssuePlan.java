package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.Optional;

/**
 * What an issue screen can do now, and why it cannot do the rest. Pure: the view shows it and the model enforces it, so
 * a key is never offered that would be refused.
 */
public final class IssuePlan {

    private IssuePlan() {}

    /** The state in one line. Every state carries a symbol, so it reads without colour. */
    public static PullPlan.Status status(Issue issue) {
        if (issue.state() == WorkItem.State.OPEN) {
            return new PullPlan.Status("●", "Open", PullPlan.Tone.SUCCESS);
        }
        return switch (issue.stateReason()) {
            case "completed" -> new PullPlan.Status("✓", "Closed as completed", PullPlan.Tone.MERGED);
            case "not_planned" -> new PullPlan.Status("✗", "Closed as not planned", PullPlan.Tone.MUTED);
            case "duplicate" -> new PullPlan.Status("✗", "Closed as a duplicate", PullPlan.Tone.MUTED);
            default -> new PullPlan.Status("✗", "Closed", PullPlan.Tone.ERROR);
        };
    }

    /**
     * Empty when the operation may be proposed now, otherwise the reason in words. A closed issue can still be renamed,
     * relabelled, assigned and commented on, as on GitHub. With the signed-in {@code login} known, assign is refused when the user is
     * already assigned, and unassign when they are not.
     */
    public static Optional<String> refusal(Optional<Issue> issue, PullOperation operation, Optional<String> login) {
        if (issue.isEmpty()) {
            return Optional.of("Still loading the issue");
        }
        String name = "#" + issue.get().number();
        return switch (operation) {
            case RENAME, RELABEL, EDIT_BODY, COMMENT, HIDE_COMMENT, UNHIDE_COMMENT, DELETE_COMMENT, REACT, RELATE ->
                Optional.empty();
            case CLOSE, CLOSE_NOT_PLANNED ->
                issue.get().state() == WorkItem.State.OPEN
                        ? Optional.empty()
                        : Optional.of(name + " is already closed");
            case REOPEN ->
                issue.get().state() == WorkItem.State.OPEN ? Optional.of(name + " is already open") : Optional.empty();
            case ASSIGN, UNASSIGN -> {
                boolean assign = operation == PullOperation.ASSIGN;
                yield login.filter(user -> issue.get().assigned(user) == assign)
                        .map(ignored ->
                                assign ? "You are already assigned to " + name : "You are not assigned to " + name);
            }
            case APPROVE,
                    UNAPPROVE,
                    MERGE,
                    ADMIN_MERGE,
                    AUTO_MERGE,
                    DISABLE_AUTO_MERGE,
                    UPDATE_BRANCH,
                    DELETE_BRANCH,
                    MARK_READY,
                    CONVERT_TO_DRAFT,
                    COPILOT_REVIEW,
                    APPROVE_RUNS,
                    RERUN_CHECK -> Optional.of(operation.label() + " is for pull requests");
        };
    }

    /** The question the confirmation asks, naming the exact change. */
    public static String question(Issue issue, PullOperation operation, Optional<PullChange> change) {
        if (change.isPresent()) {
            return PullPlan.question(issue.number(), change.get());
        }
        return switch (operation) {
            case ASSIGN -> "Assign #" + issue.number() + " to you?";
            case CLOSE -> "Close #" + issue.number() + " as completed?";
            case CLOSE_NOT_PLANNED -> "Close #" + issue.number() + " as not planned?";
            case UNASSIGN -> "Remove you from the assignees of #" + issue.number() + "?";
            default -> operation.label() + " #" + issue.number() + "?";
        };
    }
}
