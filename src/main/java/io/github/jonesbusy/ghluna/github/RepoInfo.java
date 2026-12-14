package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/** What GitHub says about one repository, for the repository screen. */
public sealed interface RepoInfo {

    /**
     * The repository's facts.
     *
     * @param repo the repository
     * @param fork the repository is a fork
     * @param parent the repository it was forked from, when it is a fork
     * @param defaultBranch the branch GitHub treats as the default
     */
    record Details(RepoRef repo, boolean fork, Optional<RepoRef> parent, String defaultBranch) implements RepoInfo {

        public Details {
            parent = parent == null ? Optional.empty() : parent;
        }
    }

    /**
     * GitHub could not answer: no token, a rejected token, or a network error.
     *
     * @param reason what to show instead of the facts
     */
    record Unavailable(String reason) implements RepoInfo {}
}
