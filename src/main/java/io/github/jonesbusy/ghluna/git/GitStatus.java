package io.github.jonesbusy.ghluna.git;

import java.util.List;
import java.util.Optional;

/**
 * The state of a local clone, read from {@code git status --porcelain=v2 --branch}.
 *
 * @param branch the checked-out branch, or {@link #DETACHED}
 * @param upstream the remote branch this one tracks, when it has one
 * @param ahead commits not yet pushed to the upstream
 * @param behind commits on the upstream not yet pulled
 * @param changes changed, added, deleted or untracked paths
 */
public record GitStatus(String branch, Optional<String> upstream, int ahead, int behind, int changes) {

    /** The branch name git prints when HEAD is not on a branch. */
    public static final String DETACHED = "(detached)";

    public GitStatus {
        upstream = upstream == null ? Optional.empty() : upstream;
    }

    public boolean detached() {
        return DETACHED.equals(branch);
    }

    public boolean clean() {
        return changes == 0;
    }

    /** Parses the lines of {@code git status --porcelain=v2 --branch}. Lines it does not know are ignored. */
    public static GitStatus parse(List<String> lines) {
        String branch = "(unknown)";
        Optional<String> upstream = Optional.empty();
        int ahead = 0;
        int behind = 0;
        int changes = 0;
        for (String line : lines) {
            if (line.startsWith("# branch.head ")) {
                branch = line.substring("# branch.head ".length()).trim();
            } else if (line.startsWith("# branch.upstream ")) {
                upstream = Optional.of(
                        line.substring("# branch.upstream ".length()).trim());
            } else if (line.startsWith("# branch.ab ")) {
                // "# branch.ab +2 -1": ahead and behind, each with a sign
                String[] counts = line.substring("# branch.ab ".length()).trim().split(" ");
                if (counts.length == 2) {
                    ahead = Math.abs(Integer.parseInt(counts[0]));
                    behind = Math.abs(Integer.parseInt(counts[1]));
                }
            } else if (!line.startsWith("#") && !line.isBlank()) {
                changes++;
            }
        }
        return new GitStatus(branch, upstream, ahead, behind, changes);
    }
}
