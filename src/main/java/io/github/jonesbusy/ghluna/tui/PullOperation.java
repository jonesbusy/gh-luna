package io.github.jonesbusy.ghluna.tui;

/**
 * A change gh-luna can make to a pull request. Each one runs only after the user confirms it. Assign, unassign, the
 * editors and the comment also apply to an issue.
 */
public enum PullOperation {
    APPROVE("Approve", "Approving", "approved"),
    /**
     * Dismisses the user's approval or change request. A withdrawn approval also asks for their review again: the pull
     * request waits for them once more.
     */
    WITHDRAW_REVIEW("Withdraw review", "Withdrawing your review", "no longer reviewed by you"),
    MERGE("Merge", "Merging", "merged"),
    /** A merge past branch protection, which GitHub allows only to an admin. */
    ADMIN_MERGE("Admin merge", "Merging as an admin", "merged"),
    /** Asks GitHub to merge once the required reviews and checks pass. */
    AUTO_MERGE("Enable auto-merge", "Enabling auto-merge", "set to merge automatically"),
    /** Turns auto-merge off again: the pull request waits for someone to merge it. */
    DISABLE_AUTO_MERGE("Disable auto-merge", "Disabling auto-merge", "no longer set to merge automatically"),
    /**
     * Brings the base branch into the pull request's branch, with a merge commit or by rebasing, as chosen in the update
     * popup.
     */
    UPDATE_BRANCH("Update branch", "Updating the branch", "updated with its base branch"),
    /**
     * Moves the pull request onto another base branch of its repository, as GitHub's "Edit" next to the title does: its
     * diff, commits, checks and mergeability are then those against the new base.
     */
    CHANGE_BASE("Change base", "Changing the base branch", "moved onto its new base branch"),
    /** Fetches the pull request into the clone and switches to its branch. Nothing changes on GitHub. */
    CHECK_OUT("Check out", "Checking it out", "checked out"),
    /**
     * Deletes the head branch of a merged pull request, as GitHub's "Delete branch" does. GitHub can restore it from the
     * pull request.
     */
    DELETE_BRANCH("Delete branch", "Deleting the branch", "branch deleted"),
    /**
     * Opens a new pull request that reverts a merged one, as GitHub's "Revert" button does. The merged pull request
     * itself does not change.
     */
    REVERT("Revert", "Opening a pull request that reverts it", "reverted by a new pull request"),
    /** Marks a draft ready for review, so it can merge. */
    MARK_READY("Mark ready for review", "Marking it ready for review", "ready for review"),
    /** Turns the pull request back into a draft, which cannot merge. */
    CONVERT_TO_DRAFT("Convert to draft", "Converting it to a draft", "a draft again"),
    /** Closes the pull request without merging it, or the issue as completed. */
    CLOSE("Close", "Closing", "closed"),
    /** Closes the issue as not planned. A pull request has no reason: it closes without merging. */
    CLOSE_NOT_PLANNED("Close as not planned", "Closing as not planned", "closed as not planned"),
    /** Opens a closed issue, or a closed pull request that was not merged, again. */
    REOPEN("Reopen", "Reopening", "reopened"),
    TRANSFER("Transfer", "Transferring", "transferred"),
    /** Pins the issue to its repository, as GitHub's "Pin issue" does: it is listed first. */
    PIN("Pin", "Pinning", "pinned"),
    /** Unpins the issue: it takes its place in the list again. */
    UNPIN("Unpin", "Unpinning", "unpinned"),
    /**
     * Locks the conversation, with the reason chosen in the lock popup or none: only collaborators may comment or react
     * then.
     */
    LOCK("Lock conversation", "Locking the conversation", "locked"),
    /** Unlocks the conversation: anyone may comment and react again. */
    UNLOCK("Unlock conversation", "Unlocking the conversation", "unlocked"),
    /** Subscribes the user to the thread, as GitHub's "Subscribe" does: they are notified of all its activity. */
    SUBSCRIBE("Subscribe", "Subscribing you", "subscribed"),
    /** Unsubscribes the user: they are notified again only when they take part or are mentioned. */
    UNSUBSCRIBE("Unsubscribe", "Unsubscribing you", "unsubscribed"),
    /** Adds the signed-in user as an assignee; the other assignees stay. */
    ASSIGN("Assign to you", "Assigning you", "assigned to you"),
    /** Removes the signed-in user from the assignees; the other assignees stay. */
    UNASSIGN("Unassign you", "Unassigning you", "unassigned from you"),
    /** Adds and removes the assignees changed in the assignee picker; the others stay. */
    REASSIGN("Change assignees", "Changing the assignees", "reassigned"),
    /** Asks the users and teams ticked in the reviewer picker to review, and withdraws the unticked requests. */
    REQUEST_REVIEWS("Change review requests", "Changing the review requests", "review requests changed"),
    /** Gives the pull request the title typed in the editor. */
    RENAME("Rename", "Renaming", "renamed"),
    /** Adds and removes the labels changed in the picker; the others stay. */
    RELABEL("Change labels", "Changing the labels", "relabelled"),
    /** Replaces the description with the text typed in the editor. */
    EDIT_BODY("Edit description", "Editing the description", "edited"),
    /** Adds the comment typed in the composer to the conversation. */
    COMMENT("Comment", "Posting the comment", "commented"),
    /** Replaces the text of one of the user's own comments with the text typed in the editor. */
    EDIT_COMMENT("Edit comment", "Editing the comment", "edited"),
    /** Hides a comment for a reason, as GitHub's "Hide" does: it stays, folded. */
    HIDE_COMMENT("Hide comment", "Hiding the comment", "hidden"),
    /** Shows a hidden comment again. */
    UNHIDE_COMMENT("Unhide comment", "Unhiding the comment", "shown again"),
    /** Deletes a comment for good. */
    DELETE_COMMENT("Delete comment", "Deleting the comment", "deleted"),
    /** Adds and removes the user's reactions ticked in the reaction popup, on the description or a comment. */
    REACT("React", "Reacting", "reacted"),
    /** Asks Copilot for a review at the effort chosen in the Copilot popup. It uses Copilot credits. */
    COPILOT_REVIEW("Request Copilot review", "Asking Copilot for a review", "sent to Copilot for review"),
    /**
     * Approves the workflow runs GitHub holds for a maintainer, as listed in the checks popup: they then run the pull
     * request's code.
     */
    APPROVE_RUNS("Approve workflow runs", "Approving the workflow runs", "workflow runs approved"),
    /** Runs the check under the cursor of the checks popup again on the same commit, as GitHub's "Re-run" does. */
    RERUN_CHECK("Re-run check", "Re-running the check", "check started again"),
    /** Adds or removes a parent, a sub-issue or a dependency of the issue, as chosen in the relationships popup. */
    RELATE("Change relationship", "Changing the relationship", "relationship changed"),
    /**
     * Creates a branch on GitHub linked to the issue, in its repository or the user's fork, forked first when there is
     * none, then switches the clone to it when it can.
     */
    LINK_BRANCH("Create branch", "Creating the branch", "branch created"),
    /** Fetches a branch linked to the issue into the clone and switches to it. Nothing changes on GitHub. */
    SWITCH_BRANCH("Switch branch", "Switching the clone", "switched to its branch");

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

    /** Whether the change closes the item, for either reason. */
    public boolean closes() {
        return this == CLOSE || this == CLOSE_NOT_PLANNED;
    }

    /** The other reason to close an issue: completed and not planned swap. Any other operation stays as it is. */
    public PullOperation otherReason() {
        return switch (this) {
            case CLOSE -> CLOSE_NOT_PLANNED;
            case CLOSE_NOT_PLANNED -> CLOSE;
            default -> this;
        };
    }

    /** Whether the change pins or unpins an issue. */
    public boolean pins() {
        return this == PIN || this == UNPIN;
    }

    /** Whether the change subscribes the user to the thread or unsubscribes them. */
    public boolean subscribes() {
        return this == SUBSCRIBE || this == UNSUBSCRIBE;
    }

    /** Whether the change locks or unlocks a conversation. */
    public boolean locks() {
        return this == LOCK || this == UNLOCK;
    }

    /** Whether the change is one of the merge popup's choices: a merge, or auto-merge turned on or off. */
    public boolean merges() {
        return this == MERGE || this == ADMIN_MERGE || this == AUTO_MERGE || this == DISABLE_AUTO_MERGE;
    }

    /**
     * Whether the change comes from a popup that holds what it will write: an editor, the comment popup, the reaction
     * popup, the Copilot popup, the update popup, the base popup, the lock popup, the relationships popup, the branch popup, the linked items for a branch, or the checks popup for the runs it approves or the check it re-runs. The popup waits behind the confirm line.
     */
    public boolean edit() {
        return this == RENAME
                || this == RELABEL
                || this == REASSIGN
                || this == REQUEST_REVIEWS
                || this == EDIT_BODY
                || this == EDIT_COMMENT
                || this == COMMENT
                || this == REACT
                || this == COPILOT_REVIEW
                || this == UPDATE_BRANCH
                || this == TRANSFER
                || this == CHANGE_BASE
                || this == APPROVE_RUNS
                || this == RERUN_CHECK
                || this == RELATE
                || this == LINK_BRANCH
                || this == SWITCH_BRANCH
                || this == LOCK
                || moderates();
    }

    /** Whether the change hides, unhides or deletes one comment. */
    public boolean moderates() {
        return this == HIDE_COMMENT || this == UNHIDE_COMMENT || this == DELETE_COMMENT;
    }
}
