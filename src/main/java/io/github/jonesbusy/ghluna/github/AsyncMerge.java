package io.github.jonesbusy.ghluna.github;

import java.util.Objects;
import java.util.Optional;

/**
 * Where an asynchronous merge stands, as GitHub answers {@code PUT .../pulls/{n}/merge-async} and {@code GET
 * .../merge-async/{uuid}}. Only {@link Status#PENDING} goes on: it carries the {@code uuid} to ask again with.
 *
 * @param message GitHub's words, empty when it gave none
 * @param sha the merge commit, for a merge
 */
public record AsyncMerge(Status status, Optional<String> uuid, String message, Optional<String> sha) {

    public enum Status {
        /** GitHub is still merging, or is about to: ask again with the {@code uuid}. */
        PENDING,
        /** Merged into the base branch, with every pull request below it in its stack. */
        MERGED,
        /** Added to the base branch's merge queue, which merges it later. */
        ENQUEUED,
        /** Refused or failed: nothing was merged, since GitHub merges a stack whole or not at all. */
        FAILED,
        /** GitHub answered 404: asynchronous merge is not available for the repository. */
        UNAVAILABLE,
        /** GitHub no longer has the result: it keeps one 24 hours. */
        EXPIRED
    }

    public AsyncMerge {
        Objects.requireNonNull(status, "status");
        uuid = uuid == null ? Optional.empty() : uuid;
        message = message == null ? "" : message;
        sha = sha == null ? Optional.empty() : sha;
    }

    /** Whether GitHub has finished with it: polling stops. */
    public boolean done() {
        return status != Status.PENDING;
    }
}
