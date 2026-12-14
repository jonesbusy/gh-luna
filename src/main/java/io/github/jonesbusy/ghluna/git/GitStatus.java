package io.github.jonesbusy.ghluna.git;

import java.util.List;
import java.util.Optional;

public record GitStatus(String branch, Optional<String> upstream, int ahead, int behind, int changes) {

    /** Branch name git prints for a detached HEAD. */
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

    /** Unknown lines are ignored. */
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
                // Format: "# branch.ab +AHEAD -BEHIND"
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
