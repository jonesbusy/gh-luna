package io.github.jonesbusy.ghluna.git;

import java.util.List;
import java.util.Optional;

/**
 * A branch of a clone by name, and where it lives: here, on remotes, or both.
 *
 * @param name the branch's name, without a remote's prefix
 * @param local whether the clone has a local branch of that name
 * @param remotes the remotes the clone last saw with a branch of that name, sorted
 * @param gone whether the local branch tracks a remote branch that the last fetch found deleted
 * @param worktree the folder of another worktree that has the local branch checked out: git keeps it from deletion
 * @param tip the commit the branch points to: the local branch's, or a remote's when there is no local one
 */
public record GitBranch(
        String name,
        boolean local,
        List<String> remotes,
        boolean gone,
        Optional<String> worktree,
        Optional<String> tip) {

    public GitBranch {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A branch needs a name");
        }
        remotes = List.copyOf(remotes);
        worktree = worktree == null ? Optional.empty() : worktree;
        tip = tip == null ? Optional.empty() : tip;
    }

    /** A branch whose tip is not read. */
    public GitBranch(String name, boolean local, List<String> remotes, boolean gone, Optional<String> worktree) {
        this(name, local, remotes, gone, worktree, Optional.empty());
    }

    /** A branch no other worktree has checked out. */
    public GitBranch(String name, boolean local, List<String> remotes, boolean gone) {
        this(name, local, remotes, gone, Optional.empty());
    }

    /** The command that removes the worktree holding the branch, so the local branch can be deleted. */
    public Optional<String> worktreeRemoval() {
        return worktree.map(path -> "git worktree remove " + (path.contains(" ") ? "\"" + path + "\"" : path));
    }

    /** A local branch with no copy on any remote. */
    public static GitBranch local(String name) {
        return new GitBranch(name, true, List.of(), false);
    }
}
