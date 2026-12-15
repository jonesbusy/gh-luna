package io.github.jonesbusy.ghluna.tui;

/**
 * A change gh-luna can make to a pull request. Each one runs only after the user confirms it. Assign and unassign also
 * apply to an issue.
 */
public enum PullOperation {
    APPROVE("Approve", "Approving", "approved"),
    MERGE("Merge", "Merging", "merged"),
    /** A merge past branch protection, which GitHub allows only to an admin. */
    ADMIN_MERGE("Admin merge", "Merging as an admin", "merged"),
    /** Closes the pull request without merging it. */
    CLOSE("Close", "Closing", "closed"),
    /** Adds the signed-in user as an assignee; the other assignees stay. */
    ASSIGN("Assign to you", "Assigning you", "assigned to you"),
    /** Removes the signed-in user from the assignees; the other assignees stay. */
    UNASSIGN("Unassign you", "Unassigning you", "unassigned from you"),
    /** Gives the pull request the title typed in the editor. */
    RENAME("Rename", "Renaming", "renamed"),
    /** Adds and removes the labels changed in the picker; the others stay. */
    RELABEL("Change labels", "Changing the labels", "relabelled"),
    /** Replaces the description with the text typed in the editor. */
    EDIT_BODY("Edit description", "Editing the description", "edited");

    private final String label;
    private final String progressive;
    private final String pastTense;

    PullOperation(String label, String progressive, String pastTense) {
        this.label = label;
        this.progressive = progressive;
        this.pastTense = pastTense;
    }

    public String label() {
        return label;
    }

    /** What the screen says while the change runs. */
    public String progressive() {
        return progressive;
    }

    /** What the summary says once it is done. */
    public String pastTense() {
        return pastTense;
    }

    /** Whether the change comes from an editor, which waits behind the confirm line with what it will write. */
    public boolean edit() {
        return this == RENAME || this == RELABEL || this == EDIT_BODY;
    }
}
