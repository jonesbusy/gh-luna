package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoOperation;
import java.nio.file.Path;
import java.util.Optional;

/**
 * @param message git's or GitHub's last line, or the reason it failed
 * @param path the clone's location, when the operation created one
 */
public record OperationResult(
        long requestId, RepoOperation operation, boolean ok, String message, Optional<Path> path) {

    public OperationResult {
        path = path == null ? Optional.empty() : path;
    }
}
