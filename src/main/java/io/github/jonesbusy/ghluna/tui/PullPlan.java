package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a pull request screen can do now, and why it cannot do the rest. Pure: the view shows it and the model enforces
 * it, so a key is never offered that would be refused.
 */
public final class PullPlan {

    /** The colour family of a status. Every status also carries a symbol, so it reads without colour. */
    public enum Tone {
        SUCCESS,
        WARNING,
        ERROR,
        MERGED,
        MUTED
    }

    public record Status(String symbol, String text, Tone tone) {}

    private PullPlan() {}

    /** The merge status in one line, for the status tile. */
    public static Status status(PullDetail detail) {
        PullRequest pull = detail.pull();
        if (pull.state() == WorkItem.State.MERGED) {
            return new Status("◆", "Merged", Tone.MERGED);
        }
        if (pull.state() == WorkItem.State.CLOSED) {
            return new Status("✗", "Closed without merging", Tone.ERROR);
        }
        if (pull.draft()) {
            return new Status("◌", "Draft: mark it ready for review to merge", Tone.MUTED);
        }
        if (conflicts(pull)) {
            return new Status("✗", "Conflicts with the base branch", Tone.ERROR);
        }
        return switch (pull.mergeState()) {
            case "clean", "has_hooks" -> new Status("✓", "Ready to merge", Tone.SUCCESS);
            case "unstable" -> new Status("!", "Mergeable, but some checks are failing", Tone.WARNING);
            case "behind" -> new Status("!", "Behind the base branch: update the branch", Tone.WARNING);
            case "blocked" -> blocked(pull);
            default -> new Status("⋯", "GitHub is still checking whether it can merge", Tone.MUTED);
        };
    }

    private static Status blocked(PullRequest pull) {
        return pull.adminAccess()
                ? new Status("!", "Blocked by branch protection: you can admin merge", Tone.WARNING)
                : new Status("✗", "Blocked by branch protection", Tone.ERROR);
    }

    /** The write the merge key proposes: an admin merge only where branch protection is what blocks it. */
    public static PullOperation mergeOperation(PullDetail detail) {
        PullRequest pull = detail.pull();
        return "blocked".equals(pull.mergeState()) && pull.adminAccess()
                ? PullOperation.ADMIN_MERGE
                : PullOperation.MERGE;
    }

    /** Empty when the operation may be proposed now, otherwise the reason in words. */
    public static Optional<String> refusal(Optional<PullDetail> detail, PullOperation operation) {
        return refusal(detail, operation, Optional.empty());
    }

    /**
     * Same as {@link #refusal(Optional, PullOperation)}. With the signed-in {@code login} known, assign is refused when
     * the user is already assigned, and unassign when they are not; without it, both are offered.
     */
    public static Optional<String> refusal(
            Optional<PullDetail> detail, PullOperation operation, Optional<String> login) {
        if (detail.isEmpty()) {
            return Optional.of("Still loading the pull request");
        }
        if (operation == PullOperation.CLOSE_NOT_PLANNED) {
            return Optional.of("A pull request closes without a reason: not planned is for issues");
        }
        PullRequest pull = detail.get().pull();
        String name = "#" + pull.number();
        // GitHub lets a closed or merged pull request be renamed, relabelled and commented on
        if (operation.edit()) {
            return Optional.empty();
        }
        if (pull.state() != WorkItem.State.OPEN) {
            return Optional.of(
                    pull.state() == WorkItem.State.MERGED
                            ? name + " is already merged"
                            : name + " is closed: reopen it on GitHub first");
        }
        if (operation == PullOperation.ASSIGN || operation == PullOperation.UNASSIGN) {
            boolean assign = operation == PullOperation.ASSIGN;
            return login.filter(user -> pull.assigned(user) == assign)
                    .map(ignored -> assign ? "You are already assigned to " + name : "You are not assigned to " + name);
        }
        if (operation == PullOperation.APPROVE || operation == PullOperation.CLOSE) {
            return Optional.empty();
        }
        if (pull.draft()) {
            return Optional.of("A draft cannot be merged: mark it ready for review first");
        }
        if (pull.mergeable().isEmpty() && !conflicts(pull)) {
            return Optional.of("GitHub is still checking whether " + name + " can merge: press r");
        }
        if (conflicts(pull)) {
            return Optional.of(name + " conflicts with its base branch: resolve the conflicts first");
        }
        if ("behind".equals(pull.mergeState())) {
            return Optional.of(name + " is behind its base branch: update the branch first");
        }
        if (operation == PullOperation.ADMIN_MERGE && !pull.adminAccess()) {
            return Optional.of("Only an admin can merge past branch protection");
        }
        if (operation == PullOperation.MERGE && "blocked".equals(pull.mergeState())) {
            return Optional.of("Blocked by branch protection: a required review or check is missing");
        }
        return Optional.empty();
    }

    /** The question the confirm line asks, naming the exact change. */
    public static String question(PullDetail detail, PullOperation operation) {
        PullRequest pull = detail.pull();
        return switch (operation) {
            case APPROVE -> "Approve #" + pull.number() + " as your review?";
            case MERGE -> "Merge #" + pull.number() + " into " + pull.base() + " with a merge commit?";
            case ADMIN_MERGE ->
                "Admin merge #" + pull.number() + " into " + pull.base() + ", bypassing branch protection?";
            case CLOSE, CLOSE_NOT_PLANNED -> "Close #" + pull.number() + " without merging it?";
            case ASSIGN -> "Assign #" + pull.number() + " to you?";
            case UNASSIGN -> "Remove you from the assignees of #" + pull.number() + "?";
            case RENAME -> "Rename #" + pull.number() + "?";
            case RELABEL -> "Change the labels of #" + pull.number() + "?";
            case EDIT_BODY -> "Change the description of #" + pull.number() + "?";
            case COMMENT -> "Post a comment on #" + pull.number() + "?";
        };
    }

    /** The question for a rename or a label change, naming what it writes. */
    public static String question(PullDetail detail, PullChange change) {
        return question(detail.pull().number(), change);
    }

    /** The question for a rename or a label change of #{@code number}, pull request or issue. */
    public static String question(int number, PullChange change) {
        return switch (change) {
            case PullChange.Title title -> "Rename #" + number + " to \"" + title.title() + "\"?";
            case PullChange.Body body ->
                body.body().isBlank()
                        ? "Remove the description of #" + number + "?"
                        : "Replace the description of #" + number + " ("
                                + body.body().lines().count() + " lines)?";
            case PullChange.Comment comment ->
                comment.replyTo().map(author -> "Post your reply to " + author).orElse("Post your comment") + " on #"
                        + number + " (" + lines(comment.body()) + ")?";
            case PullChange.Labels labels -> {
                List<String> parts = new ArrayList<>();
                if (!labels.added().isEmpty()) {
                    parts.add("add " + String.join(", ", labels.added()));
                }
                if (!labels.removed().isEmpty()) {
                    parts.add("remove " + String.join(", ", labels.removed()));
                }
                yield "On #" + number + ", " + String.join(" and ", parts) + "?";
            }
        };
    }

    private static String lines(String text) {
        long count = text.lines().count();
        return count == 1 ? "1 line" : count + " lines";
    }

    private static boolean conflicts(PullRequest pull) {
        return pull.mergeable().map(mergeable -> !mergeable).orElse(false) || "dirty".equals(pull.mergeState());
    }
}
