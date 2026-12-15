package io.github.jonesbusy.ghluna.repo;

/**
 * What GitHub says about a repository in a list: whether it is a fork, whether it is archived, whether it is private
 * (only who was given access sees it), and whether it is gone (a local clone whose repository GitHub cannot find).
 */
public record RepoFlags(boolean fork, boolean archived, boolean privateRepo, boolean gone) {

    public static final RepoFlags NONE = new RepoFlags(false, false, false, false);

    public RepoFlags(boolean fork, boolean archived, boolean privateRepo) {
        this(fork, archived, privateRepo, false);
    }

    /** A public repository. */
    public RepoFlags(boolean fork, boolean archived) {
        this(fork, archived, false);
    }

    public RepoFlags withGone() {
        return new RepoFlags(fork, archived, privateRepo, true);
    }

    /** Whether there is anything to show for the repository. */
    public boolean any() {
        return fork || archived || privateRepo || gone;
    }
}
