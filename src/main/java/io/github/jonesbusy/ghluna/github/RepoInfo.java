package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public sealed interface RepoInfo {

    /**
     * @param parent the repository this one was forked from
     * @param source the root of the fork network, when it differs from the parent's
     * @param topics the repository's topics, once read: empty when they could not be, which is not "no topic"
     */
    record Details(
            RepoRef repo,
            boolean fork,
            Optional<RepoRef> parent,
            String defaultBranch,
            Optional<RepoRef> source,
            boolean archived,
            Optional<List<String>> topics)
            implements RepoInfo {

        public Details {
            parent = parent == null ? Optional.empty() : parent;
            source = source == null ? Optional.empty() : source;
            topics = topics == null ? Optional.empty() : topics.map(List::copyOf);
        }

        public Details(
                RepoRef repo,
                boolean fork,
                Optional<RepoRef> parent,
                String defaultBranch,
                Optional<RepoRef> source,
                boolean archived) {
            this(repo, fork, parent, defaultBranch, source, archived, Optional.empty());
        }

        public Details(RepoRef repo, boolean fork, Optional<RepoRef> parent, String defaultBranch) {
            this(repo, fork, parent, defaultBranch, Optional.empty(), false);
        }

        public Details withTopics(List<String> value) {
            return new Details(repo, fork, parent, defaultBranch, source, archived, Optional.of(value));
        }

        /** Where a fork comes from: the parent, then the source when it is another repository. Empty when not a fork. */
        public List<RepoRef> upstreams() {
            if (!fork) {
                return List.of();
            }
            List<RepoRef> found = new ArrayList<>();
            parent.ifPresent(found::add);
            source.filter(value -> !found.contains(value)).ifPresent(found::add);
            return List.copyOf(found);
        }
    }

    /**
     * GitHub answered "not found" to an accepted token: the repository was deleted, renamed away, or the token cannot see
     * it.
     */
    record Gone(RepoRef repo) implements RepoInfo {}

    /** GitHub could not answer: no token, a rejected token or a network error. */
    record Unavailable(String reason) implements RepoInfo {}
}
