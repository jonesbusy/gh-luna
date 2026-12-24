package io.github.jonesbusy.ghluna.git;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A worktree of the clone, as {@code git worktree list --porcelain} describes it.
 *
 * @param path its folder
 * @param branch the branch checked out there, empty on a detached commit
 * @param head the commit checked out
 * @param main whether it is the main worktree, the one the others belong to
 * @param locked why it is locked, when it is: git refuses to remove it
 * @param prunable why git would prune it, when its folder is gone
 */
public record GitWorktree(
        Path path,
        Optional<String> branch,
        String head,
        boolean main,
        Optional<String> locked,
        Optional<String> prunable) {

    /** The branch, or the short commit of a detached one. */
    public String what() {
        return branch.orElse(head.length() > 7 ? head.substring(0, 7) + " (detached)" : head);
    }

    /**
     * Reads the porcelain records: one per worktree, separated by an empty line. The first is the main worktree, unless
     * it is a bare repository, which is left out: every worktree listed is then a linked one.
     */
    static List<GitWorktree> parse(List<String> lines) {
        List<GitWorktree> worktrees = new ArrayList<>();
        String path = null;
        String head = "";
        Optional<String> branch = Optional.empty();
        Optional<String> locked = Optional.empty();
        Optional<String> prunable = Optional.empty();
        boolean bare = false;
        boolean first = true;
        List<String> padded = new ArrayList<>(lines);
        padded.add("");
        for (String line : padded) {
            if (line.isBlank()) {
                if (path != null) {
                    if (!bare) {
                        worktrees.add(new GitWorktree(Path.of(path), branch, head, first, locked, prunable));
                    }
                    first = false;
                }
                path = null;
                head = "";
                branch = Optional.empty();
                locked = Optional.empty();
                prunable = Optional.empty();
                bare = false;
            } else if (line.startsWith("worktree ")) {
                path = line.substring("worktree ".length());
            } else if (line.startsWith("HEAD ")) {
                head = line.substring("HEAD ".length()).strip();
            } else if (line.startsWith("branch ")) {
                String ref = line.substring("branch ".length()).strip();
                branch = Optional.of(ref.startsWith("refs/heads/") ? ref.substring("refs/heads/".length()) : ref);
            } else if (line.equals("bare")) {
                bare = true;
            } else if (line.equals("locked") || line.startsWith("locked ")) {
                locked = Optional.of(line.length() > "locked ".length() ? line.substring("locked ".length()) : "");
            } else if (line.equals("prunable") || line.startsWith("prunable ")) {
                prunable =
                        Optional.of(line.length() > "prunable ".length() ? line.substring("prunable ".length()) : "");
            }
        }
        return worktrees;
    }
}
