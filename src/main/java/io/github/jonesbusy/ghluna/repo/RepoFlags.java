package io.github.jonesbusy.ghluna.repo;

/**
 * What GitHub says about a repository in a list: whether it is a fork, whether it is archived, and whether it is
 * private (only who was given access sees it).
 */
public record RepoFlags(boolean fork, boolean archived, boolean privateRepo) {

    public static final RepoFlags NONE = new RepoFlags(false, false, false);

    /** A public repository. */
    public RepoFlags(boolean fork, boolean archived) {
        this(fork, archived, false);
    }

    /** Whether there is anything to show for the repository. */
    public boolean any() {
        return fork || archived || privateRepo;
    }
}
