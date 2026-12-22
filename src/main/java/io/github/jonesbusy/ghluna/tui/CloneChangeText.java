package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.CloneChange;
import java.util.Optional;

/** The words of the confirmation for a change to the clone's stashes, remotes or worktrees. */
final class CloneChangeText {

    private CloneChangeText() {}

    static String question(CloneChange change) {
        return switch (change) {
            case CloneChange.Stash stash ->
                "Stash the changes" + (stash.untracked() ? ", untracked files included" : " to tracked files")
                        + (stash.message().isBlank()
                                ? ""
                                : " as “" + stash.message().strip() + "”") + "?";
            case CloneChange.ApplyStash apply ->
                (apply.pop()
                                ? "Apply " + apply.stash().ref() + " and drop it"
                                : "Apply " + apply.stash().ref()) + " (“"
                        + apply.stash().message() + "”)?";
            case CloneChange.DropStash drop ->
                "Drop " + drop.stash().ref() + " (“" + drop.stash().message() + "”)?";
            case CloneChange.AddRemote add -> "Add the remote " + add.name() + " at " + add.url() + " and fetch it?";
            case CloneChange.RemoveRemote remove ->
                "Remove the remote " + remove.name() + " and its remote branches from the clone?";
            case CloneChange.BlockRemote block ->
                block.block()
                        ? "Block pushes to " + block.remote().name() + "?"
                        : "Unblock " + block.remote().name() + ", so pushes go there again?";
            case CloneChange.AddWorktree add ->
                "Add a worktree for " + (add.create() ? "the new branch " : "") + add.branch() + " in " + add.path()
                        + "?";
            case CloneChange.RemoveWorktree remove ->
                "Remove the worktree " + remove.worktree().path() + " ("
                        + remove.worktree().what() + ")?";
            case CloneChange.PruneWorktrees ignored -> "Prune the worktrees whose folders are gone?";
        };
    }

    /** What the change cannot take back, or what else it does, said under the question. */
    static Optional<String> caution(CloneChange change) {
        return switch (change) {
            case CloneChange.ApplyStash apply ->
                Optional.of(
                        apply.pop()
                                ? "On a conflict, git keeps the stash: fix the files, then drop it."
                                : "The stash is kept: drop it once you no longer need it.");
            case CloneChange.DropStash ignored -> Optional.of("The stash is lost: gh-luna cannot bring it back.");
            case CloneChange.RemoveRemote ignored ->
                Optional.of("Local branches that track it keep their commits, but no longer have an upstream.");
            case CloneChange.BlockRemote block ->
                Optional.of(
                        block.block()
                                ? "Fetches still work. Pushes there, from gh-luna or a terminal, are refused until"
                                        + " you unblock it. Written in the clone's .git/config."
                                : "The push address it had before is put back.");
            case CloneChange.AddWorktree add ->
                Optional.of(
                        add.create()
                                ? "The branch starts at the commit checked out here."
                                : "The folder is beside the clone, so gh-luna lists the clone once.");
            case CloneChange.RemoveWorktree ignored ->
                Optional.of("Its folder is deleted. The branch it had stays in the clone.");
            default -> Optional.empty();
        };
    }

    static boolean dangerous(CloneChange change) {
        return change instanceof CloneChange.DropStash
                || change instanceof CloneChange.RemoveRemote
                || change instanceof CloneChange.RemoveWorktree;
    }
}
