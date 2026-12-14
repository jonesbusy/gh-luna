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
 * @param changed tracked files with changes, staged or not
 * @param untracked new files git does not track yet
 */
public record GitStatus(String branch, Optional<String> upstream, int ahead, int behind, int changed, int untracked) {

    /** Branch name git prints for a detached HEAD. */
    public static final String DETACHED = "(detached)";

    public GitStatus {
        upstream = upstream == null ? Optional.empty() : upstream;
    }

    public boolean detached() {
        return DETACHED.equals(branch);
    }

    public boolean clean() {
        return changed == 0 && untracked == 0;
    }

    /** Unknown lines are ignored. */
    public static GitStatus parse(List<String> lines) {
        String branch = "(unknown)";
        Optional<String> upstream = Optional.empty();
        int ahead = 0;
        int behind = 0;
        int changed = 0;
        int untracked = 0;
        for (String line : lines) {
            if (line.startsWith("# branch.head ")) {
                branch = line.substring("# branch.head ".length()).trim();
            } else if (line.startsWith("# branch.upstream ")) {
                upstream = Optional.of(
                        line.substring("# branch.upstream ".length()).trim());
            } else if (line.startsWith("# branch.ab ")) {
                // Format: "# branch.ab +AHEAD -BEHIND"
                String[] counts = line.substring("# branch.ab ".length()).trim().split(" ");
                if (counts.length == 2) {
                    ahead = Math.abs(Integer.parseInt(counts[0]));
                    behind = Math.abs(Integer.parseInt(counts[1]));
                }
            } else if (line.startsWith("? ")) {
                untracked++;
            } else if (line.startsWith("1 ") || line.startsWith("2 ") || line.startsWith("u ")) {
                changed++;
            }
        }
        return new GitStatus(branch, upstream, ahead, behind, changed, untracked);
    }
}
