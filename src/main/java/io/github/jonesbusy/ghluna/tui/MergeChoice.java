package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.MergeMethod;
import java.util.Optional;

/**
 * One row of the merge popup: a merge, an admin merge or auto-merge with one of the repository's methods, or turning
 * auto-merge off, which takes no method.
 */
public record MergeChoice(PullOperation operation, Optional<MergeMethod> method) {

    public MergeChoice {
        if (!operation.merges()) {
            throw new IllegalArgumentException(operation + " is not a merge");
        }
        if (method.isEmpty() != (operation == PullOperation.DISABLE_AUTO_MERGE)) {
            throw new IllegalArgumentException(operation + " needs a method, and only it");
        }
    }

    static MergeChoice of(PullOperation operation, MergeMethod method) {
        return new MergeChoice(operation, Optional.of(method));
    }

    static MergeChoice disableAutoMerge() {
        return new MergeChoice(PullOperation.DISABLE_AUTO_MERGE, Optional.empty());
    }

    /** The row as the popup lists it. */
    public String label() {
        return switch (operation) {
            case MERGE -> method.orElseThrow().label();
            case ADMIN_MERGE -> "Admin merge: " + lower(method.orElseThrow().label());
            case AUTO_MERGE ->
                "Auto-merge when ready: " + lower(method.orElseThrow().label());
            default -> "Disable auto-merge";
        };
    }

    /** What the merge writes: the method, or nothing when auto-merge is turned off. */
    Optional<PullChange> change() {
        return method.map(PullChange.Merge::new);
    }

    private static String lower(String text) {
        return Character.toLowerCase(text.charAt(0)) + text.substring(1);
    }
}
