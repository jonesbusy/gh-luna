package io.github.jonesbusy.ghluna.repo;

/** Something gh-luna can do to a repository from its screen. Each one runs only after the user confirms it. */
public enum RepoOperation {
    /** Clone the repository from GitHub into the scanned folder. */
    CLONE("Clone"),
    /** Fast-forward the local clone from its upstream. */
    PULL("Pull"),
    /** Merge the upstream's default branch into the fork, on GitHub. */
    SYNC_FORK("Sync fork");

    private final String label;

    RepoOperation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
