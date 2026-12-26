package io.github.jonesbusy.ghluna.git;

import java.nio.file.Path;
import java.util.List;

/** A change to the clone that the stash, remotes or worktrees popup proposes, and that runs only once confirmed. */
public sealed interface CloneChange {

    /** Stashes the changes, untracked files too when {@code untracked}, with a message when it is not blank. */
    record Stash(String message, boolean untracked) implements CloneChange {}

    /** Applies a stash, and drops it once applied when {@code pop}. */
    record ApplyStash(GitStash stash, boolean pop) implements CloneChange {}

    record DropStash(GitStash stash) implements CloneChange {}

    /** Adds a remote, then fetches it so its branches can be picked. */
    record AddRemote(String name, String url) implements CloneChange {}

    record RemoveRemote(String name) implements CloneChange {}

    /** Blocks pushes to a remote, or allows them again. */
    record BlockRemote(GitRemote remote, boolean block) implements CloneChange {}

    /** Adds a worktree at {@code path} for {@code branch}, which is created from the checked-out commit when new. */
    record AddWorktree(Path path, String branch, boolean create) implements CloneChange {}

    /**
     * Removes the worktrees, their folders with the files in them, ignored ones too. Unless discard is confirmed a worktree with changes is left and
     * the others still go.
     */
    record RemoveWorktrees(List<GitWorktree> worktrees, boolean discard) implements CloneChange {
        public RemoveWorktrees(List<GitWorktree> worktrees) {
            this(worktrees, false);
        }

        public RemoveWorktrees {
            worktrees = List.copyOf(worktrees);
            if (discard && worktrees.size() != 1) throw new IllegalArgumentException("Discard one worktree at a time");
        }
    }

    /** Forgets the worktrees whose folders are gone. */
    record PruneWorktrees() implements CloneChange {}
}
