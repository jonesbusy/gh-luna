package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

public sealed interface RepoInfo {

    record Details(RepoRef repo, boolean fork, Optional<RepoRef> parent, String defaultBranch) implements RepoInfo {

        public Details {
            parent = parent == null ? Optional.empty() : parent;
        }
    }

    /** GitHub could not answer: no token, a rejected token or a network error. */
    record Unavailable(String reason) implements RepoInfo {}
}
