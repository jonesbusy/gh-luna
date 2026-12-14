package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Optional;

/**
 * Forks of a repository that GitHub lists, as far as gh-luna reads them.
 *
 * @param forks the forks found, the user's own first; empty when there is none or the lookup failed
 * @param failure why GitHub could not be asked, empty on success
 */
public record RepoForks(List<RepoRef> forks, Optional<String> failure) {

    public RepoForks {
        forks = List.copyOf(forks);
    }

    public static RepoForks of(List<RepoRef> forks) {
        return new RepoForks(forks, Optional.empty());
    }

    public static RepoForks failed(String reason) {
        return new RepoForks(List.of(), Optional.of(reason));
    }
}
