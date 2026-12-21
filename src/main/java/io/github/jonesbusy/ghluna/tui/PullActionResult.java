package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.PullClient;
import java.util.Optional;

/**
 * The outcome of an approval or a merge: GitHub's message, or the reason it was refused. {@code number} tells the model
 * which pull request the change was for, since the user may have opened another one meanwhile. {@code reverted} is the
 * pull request a revert opened.
 */
public record PullActionResult(
        long requestId,
        PullOperation operation,
        int number,
        boolean ok,
        String message,
        Optional<PullClient.Reverted> reverted) {

    public PullActionResult(long requestId, PullOperation operation, int number, boolean ok, String message) {
        this(requestId, operation, number, ok, message, Optional.empty());
    }

    public PullActionResult withReverted(PullClient.Reverted value) {
        return new PullActionResult(requestId, operation, number, ok, message, Optional.of(value));
    }
}
