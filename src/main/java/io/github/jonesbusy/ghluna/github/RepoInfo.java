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
     * @param description the repository's description, empty when it has none
     * @param homepage the website the repository names, empty when it has none
     * @param licence the licence GitHub recognises, by its name: empty when it has none or it is not read yet
     * @param watching how the user watches the repository
     */
    record Details(
            RepoRef repo,
            boolean fork,
            Optional<RepoRef> parent,
            String defaultBranch,
            Optional<RepoRef> source,
            boolean archived,
            Optional<List<String>> topics,
            Optional<String> description,
            Optional<String> homepage,
            Optional<String> licence,
            Watching watching)
            implements RepoInfo {

        public Details {
            parent = parent == null ? Optional.empty() : parent;
            source = source == null ? Optional.empty() : source;
            topics = topics == null ? Optional.empty() : topics.map(List::copyOf);
            description = present(description);
            homepage = present(homepage);
            licence = present(licence);
            watching = watching == null ? Watching.ASKING : watching;
        }

        public Details(
                RepoRef repo,
                boolean fork,
                Optional<RepoRef> parent,
                String defaultBranch,
                Optional<RepoRef> source,
                boolean archived,
                Optional<List<String>> topics) {
            this(
                    repo,
                    fork,
                    parent,
                    defaultBranch,
                    source,
                    archived,
                    topics,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Watching.ASKING);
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
            return new Details(
                    repo,
                    fork,
                    parent,
                    defaultBranch,
                    source,
                    archived,
                    Optional.of(value),
                    description,
                    homepage,
                    licence,
                    watching);
        }

        public Details withAbout(Optional<String> description, Optional<String> homepage) {
            return new Details(
                    repo,
                    fork,
                    parent,
                    defaultBranch,
                    source,
                    archived,
                    topics,
                    description,
                    homepage,
                    licence,
                    watching);
        }

        public Details withLicence(Optional<String> value) {
            return new Details(
                    repo,
                    fork,
                    parent,
                    defaultBranch,
                    source,
                    archived,
                    topics,
                    description,
                    homepage,
                    value,
                    watching);
        }

        public Details withWatching(Watching value) {
            return new Details(
                    repo, fork, parent, defaultBranch, source, archived, topics, description, homepage, licence, value);
        }

        /** A blank text from GitHub is no text: the overview leaves its line out. */
        private static Optional<String> present(Optional<String> value) {
            return value == null ? Optional.empty() : value.map(String::strip).filter(text -> !text.isEmpty());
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
     * How the user watches the repository, as the overview shows it: {@link #ASKING} while GitHub is asked, then the
     * state it gave, or none when it could not say.
     */
    record Watching(boolean answered, Optional<Subscription> state) {

        public static final Watching ASKING = new Watching(false, Optional.empty());
        public static final Watching UNKNOWN = new Watching(true, Optional.empty());

        public Watching {
            state = state == null ? Optional.empty() : state;
        }

        public static Watching of(Subscription value) {
            return new Watching(true, Optional.of(value));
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
