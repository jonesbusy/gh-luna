package io.github.jonesbusy.ghluna.repo;

/** Something gh-luna can do to a repository from its screen. Each one runs only after the user confirms it. */
public enum RepoOperation {
    /** Clone the repository into the scanned folder. */
    CLONE("Clone"),
    /** Bring the checked-out branch up to its upstream, when that needs no merge. */
    UPDATE("Update"),
    /** Check out the default branch, then update it. */
    SWITCH_AND_UPDATE("Switch and update"),
    /** Update the fork's default branch from the upstream, on GitHub. */
    SYNC_FORK("Sync fork");

    private final String label;

    RepoOperation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
