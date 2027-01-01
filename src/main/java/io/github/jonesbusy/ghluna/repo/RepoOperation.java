package io.github.jonesbusy.ghluna.repo;

/** Something gh-luna can do to a repository from its screen. Each one runs only after the user confirms it. */
public enum RepoOperation {
    /** Clone the repository into the scanned folder. */
    CLONE("Clone"),
    ADD_FORK_REMOTE("Add fork remote"),
    /** Bring the checked-out branch up to its upstream, when that needs no merge. */
    UPDATE("Update"),
    /** Check out the default branch, then update it. */
    SWITCH_AND_UPDATE("Switch and update"),
    /** Bring the checked-out branch up to its upstream, whichever branch it is, when that needs no merge. */
    PULL("Pull"),
    /** Bring the local default branch up to its upstream without switching to it. */
    UPDATE_DEFAULT("Update default branch"),
    /** Make the local default branch pull from a remote, when its configuration names none. */
    TRACK_DEFAULT("Set where the default branch pulls from"),
    /** Update the fork's default branch from the upstream, on GitHub. */
    SYNC_FORK("Sync fork"),
    /** Make the checked-out branch match its upstream, dropping local changes and commits not pushed. */
    RESET("Reset"),
    /** Check out a branch the user picked, then update it when it has an upstream. */
    SWITCH_BRANCH("Switch branch"),
    /** Create a branch the user named from the checked-out commit, and switch to it. */
    CREATE_BRANCH("Create branch"),
    /** Delete a branch the user picked: the local branch, its copy on a remote, or both. */
    DELETE_BRANCH("Delete branch"),
    /** Push the checked-out branch, and track it on the remote when it is new there. */
    PUSH("Push"),
    /** Star the repository on GitHub for the signed-in user. */
    STAR("Star"),
    /** Remove the signed-in user's star from the repository on GitHub. */
    UNSTAR("Unstar"),
    /** Run git in a clone whose own git configuration names a program or another work tree, now and in later runs. */
    TRUST("Trust folder");

    private final String label;

    RepoOperation(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
