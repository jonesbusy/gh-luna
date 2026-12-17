package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Objects;

/**
 * A pull request or an issue GitHub links to the one on screen: an issue the pull request closes when it merges, or a
 * pull request that closes the issue. GitHub links them from a closing keyword in the description or by hand in the
 * sidebar; a bare mention is not a link. The linked item may live in another repository.
 */
public record Linked(WorkItem.Kind kind, RepoRef repo, int number, String title, WorkItem.State state, String url) {

    public Linked {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(repo, "repo");
        Objects.requireNonNull(state, "state");
        title = title == null ? "" : title;
        url = url == null ? "" : url;
    }

    /** {@code #12} in its own repository, {@code owner/name#12} in another one. */
    public String reference(RepoRef from) {
        return (repo.equals(from) ? "" : repo.fullName()) + "#" + number;
    }
}
