package io.github.jonesbusy.ghluna.git;

import java.util.List;

/**
 * A branch of a clone by name, and where it lives: here, on remotes, or both.
 *
 * @param name the branch's name, without a remote's prefix
 * @param local whether the clone has a local branch of that name
 * @param remotes the remotes the clone last saw with a branch of that name, sorted
 * @param gone whether the local branch tracks a remote branch that the last fetch found deleted
 */
public record GitBranch(String name, boolean local, List<String> remotes, boolean gone) {

    public GitBranch {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A branch needs a name");
        }
        remotes = List.copyOf(remotes);
    }

    /** A local branch with no copy on any remote. */
    public static GitBranch local(String name) {
        return new GitBranch(name, true, List.of(), false);
    }
}
