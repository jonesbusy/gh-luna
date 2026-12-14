package io.github.jonesbusy.ghluna.tui;

/** A change gh-luna can make to a pull request. Each one runs only after the user confirms it. */
public enum PullOperation {
    APPROVE("Approve"),
    MERGE("Merge"),
    /** A merge past branch protection, which GitHub allows only to an admin. */
    ADMIN_MERGE("Admin merge"),
    /** Closes the pull request without merging it. */
    CLOSE("Close");

    private final String label;

    PullOperation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
