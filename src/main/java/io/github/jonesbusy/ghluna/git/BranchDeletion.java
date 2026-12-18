package io.github.jonesbusy.ghluna.git;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What one deletion of a branch removes: the local branch, its copy on one remote, or both.
 *
 * @param branch the branch's name, without a remote's prefix
 * @param local whether the local branch goes
 * @param remote the remote the branch is deleted on, if any
 */
public record BranchDeletion(String branch, boolean local, Optional<String> remote) {

    public BranchDeletion {
        // A name git could read as an option is never passed on
        if (branch == null || branch.isBlank() || branch.startsWith("-")) {
            throw new IllegalArgumentException("Not a branch name: " + branch);
        }
        if (remote.filter(name -> name.isBlank() || name.startsWith("-")).isPresent()) {
            throw new IllegalArgumentException("Not a remote: " + remote.get());
        }
        if (!local && remote.isEmpty()) {
            throw new IllegalArgumentException("A deletion removes the local branch, a remote one, or both");
        }
    }

    /** The refs the deletion removes from the clone: a remote branch's tracking ref goes with it. */
    public List<String> refs() {
        List<String> refs = new ArrayList<>();
        if (local) {
            refs.add("refs/heads/" + branch);
        }
        remote.ifPresent(name -> refs.add("refs/remotes/" + name + "/" + branch));
        return refs;
    }

    /** In words, for a choice or a question: "locally", "on origin" or "locally and on origin". */
    public String where() {
        if (remote.isEmpty()) {
            return "locally";
        }
        return (local ? "locally and on " : "on ") + remote.get();
    }
}
