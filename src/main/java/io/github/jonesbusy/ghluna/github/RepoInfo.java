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
     * @param stars how many people starred the repository and whether the user did: empty until GitHub says
     * @param starsRefused whether the read that brings the stars and the licence failed, so the stars are not coming
     * @param discussions whether GitHub said that discussions are enabled: the repository has a tab for them only then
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
            Watching watching,
            Optional<Stars> stars,
            boolean starsRefused,
            boolean discussions)
            implements RepoInfo {

        public Details {
            parent = parent == null ? Optional.empty() : parent;
            source = source == null ? Optional.empty() : source;
            topics = topics == null ? Optional.empty() : topics.map(List::copyOf);
            description = present(description);
            homepage = present(homepage);
            licence = present(licence);
            watching = watching == null ? Watching.ASKING : watching;
            stars = stars == null ? Optional.empty() : stars;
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
                    Watching.ASKING,
                    Optional.empty(),
                    false,
                    false);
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
                    watching,
                    stars,
                    starsRefused,
                    discussions);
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
                    watching,
                    stars,
                    starsRefused,
                    discussions);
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
                    watching,
                    stars,
                    starsRefused,
                    discussions);
        }

        public Details withWatching(Watching value) {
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
                    value,
                    stars,
                    starsRefused,
                    discussions);
        }

        public Details withStars(Stars value) {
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
                    watching,
                    Optional.of(value),
                    false,
                    discussions);
        }

        /** The read that brings the stars failed: the overview says so instead of asking GitHub again. */
        public Details withStarsRefused() {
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
                    watching,
                    stars,
                    true,
                    discussions);
        }

        /** The stars are asked for again: the refresh that starts it clears the refusal of the last read. */
        public Details withStarsAsking() {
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
                    watching,
                    stars,
                    false,
                    discussions);
        }

        public Details withDiscussions(boolean value) {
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
                    watching,
                    stars,
                    starsRefused,
                    value);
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

        /** GitHub's answer: the state it gave, or {@link #UNKNOWN} when it gave none. */
        public static Watching read(Optional<Subscription> value) {
            return value.map(Watching::of).orElse(UNKNOWN);
        }
    }

    /**
     * How many people starred the repository, and whether the signed-in user is one of them.
     *
     * @param count the stargazers GitHub counts
     * @param starred whether the user starred it
     */
    record Stars(int count, boolean starred) {

        public Stars {
            count = Math.max(0, count);
        }

        /** The stars once the user starred the repository, or with {@code value} false unstarred it. */
        public Stars starred(boolean value) {
            return value == starred ? this : new Stars(count + (value ? 1 : -1), value);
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
