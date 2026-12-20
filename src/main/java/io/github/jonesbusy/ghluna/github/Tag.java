package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A tag of a repository, in a clone or on GitHub, and the commit it points to.
 *
 * @param commit the full id of the commit the tag points to, through its annotation when it has one
 * @param date when the tag was made: the annotation's date, or the commit's for a lightweight tag
 * @param annotated whether the tag carries a message of its own
 * @param remote in a clone, whether the remote has it; empty for a tag read from GitHub
 */
public record Tag(String name, String commit, Optional<Instant> date, boolean annotated, Optional<Remote> remote) {

    public Tag {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A tag needs a name");
        }
    }

    /** A tag read from GitHub, which is where it lives. */
    public static Tag onGitHub(String name, String commit, Optional<Instant> date, boolean annotated) {
        return new Tag(name, commit, date, annotated, Optional.empty());
    }

    /** The first seven characters of the commit, as git abbreviates it. */
    public String shortCommit() {
        return commit.length() > 7 ? commit.substring(0, 7) : commit;
    }

    /** Whether a push may add the tag to the remote: the clone has it and the remote lacks it, or could not be read. */
    public boolean pushable() {
        return remote.filter(where -> where == Remote.MISSING || where == Remote.UNKNOWN)
                .isPresent();
    }

    public Tag withRemote(Remote value) {
        return new Tag(name, commit, date, annotated, Optional.of(value));
    }

    /** Where a tag of the clone stands against the remote pushes go to. */
    public enum Remote {
        /** The remote has the tag, on the same commit. */
        PUSHED,
        /** The remote has no tag of that name: a push adds it. */
        MISSING,
        /** The remote has a tag of that name on another commit: a push without force is refused. */
        MOVED,
        /** The remote could not be read. */
        UNKNOWN
    }

    /**
     * The tags of a clone, the newest first, and where each stands on the remote.
     *
     * @param remote the remote a push goes to
     * @param unreachable why the remote could not be read, when it could not
     */
    public record Local(List<Tag> tags, String remote, Optional<String> unreachable) {

        public Local {
            tags = List.copyOf(tags);
        }
    }

    /**
     * Tags read from GitHub, the newest first.
     *
     * @param more whether GitHub has tags after them
     */
    public record Page(List<Tag> tags, boolean more) {

        public Page {
            tags = List.copyOf(tags);
        }
    }
}
