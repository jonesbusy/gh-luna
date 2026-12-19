package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * Who last changed each line of a file: consecutive lines from one commit, in line order, from GitHub or from
 * {@code git blame} in a clone.
 */
public record Blame(List<Range> ranges) {

    public Blame {
        ranges = List.copyOf(ranges);
    }

    /**
     * Lines {@code start} to {@code end}, counted from 1 and both included, last changed by {@code commit}.
     *
     * @param commit the commit; in a clone, lines not committed yet carry a sha of zeros
     */
    public record Range(int start, int end, Commit commit) {

        /** Whether the lines are in a commit, rather than changed in the clone and not committed yet. */
        public boolean committed() {
            return !commit.sha().chars().allMatch(c -> c == '0');
        }
    }

    /** The range that holds line {@code line}, counted from 1. */
    public Optional<Range> at(int line) {
        int low = 0;
        int high = ranges.size() - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            Range range = ranges.get(middle);
            if (line < range.start()) {
                high = middle - 1;
            } else if (line > range.end()) {
                low = middle + 1;
            } else {
                return Optional.of(range);
            }
        }
        return Optional.empty();
    }
}
