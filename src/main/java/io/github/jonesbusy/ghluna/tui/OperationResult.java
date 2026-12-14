package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoOperation;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The outcome of a repository operation, reported back to the model.
 *
 * @param requestId the id the operation was started with
 * @param operation what ran
 * @param ok it succeeded
 * @param message what to show: git's or GitHub's last line, or the reason it failed
 * @param path the clone's location, when the operation created one
 */
public record OperationResult(
        long requestId, RepoOperation operation, boolean ok, String message, Optional<Path> path) {

    public OperationResult {
        path = path == null ? Optional.empty() : path;
    }
}
