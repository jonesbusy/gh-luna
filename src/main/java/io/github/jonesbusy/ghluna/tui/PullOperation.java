package io.github.jonesbusy.ghluna.tui;

/**
 * A change gh-luna can make to a pull request. Each one runs only after the user confirms it. Assign and unassign also
 * apply to an issue.
 */
public enum PullOperation {
    APPROVE("Approve"),
    MERGE("Merge"),
    /** A merge past branch protection, which GitHub allows only to an admin. */
    ADMIN_MERGE("Admin merge"),
    /** Closes the pull request without merging it. */
    CLOSE("Close"),
    /** Adds the signed-in user as an assignee; the other assignees stay. */
    ASSIGN("Assign to you"),
    /** Removes the signed-in user from the assignees; the other assignees stay. */
    UNASSIGN("Unassign you"),
    /** Gives the pull request the title typed in the editor. */
    RENAME("Rename"),
    /** Adds and removes the labels changed in the picker; the others stay. */
    RELABEL("Change labels"),
    /** Replaces the description with the text typed in the editor. */
    EDIT_BODY("Edit description");

    private final String label;

    PullOperation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Whether the change comes from an editor, which waits behind the confirm line with what it will write. */
    public boolean edit() {
        return this == RENAME || this == RELABEL || this == EDIT_BODY;
    }
}
