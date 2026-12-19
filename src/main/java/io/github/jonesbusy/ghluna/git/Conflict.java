package io.github.jonesbusy.ghluna.git;

import java.util.ArrayList;
import java.util.List;

/**
 * One file that a three-way merge cannot settle on its own. {@code ours} is the side being merged into (a pull
 * request's branch), {@code theirs} the side merged in (its base branch).
 *
 * @param hunks the conflicting regions of a {@link Kind#CONTENT} conflict, empty for the other kinds
 */
public record Conflict(String path, Kind kind, List<Hunk> hunks) {

    /** Lines of the merged file shown around each conflicting region. */
    public static final int CONTEXT = 3;

    public enum Kind {
        /** Both sides changed the same lines. */
        CONTENT,
        /** Ours deleted the file, theirs changed it. */
        DELETED_BY_OURS,
        /** Theirs deleted the file, ours changed it. */
        DELETED_BY_THEIRS,
        /** Both sides changed a binary file differently. */
        BINARY
    }

    /**
     * One conflicting region, with the lines of each side and of their merge base.
     *
     * @param before up to {@link #CONTEXT} merged lines above the region
     * @param after up to {@link #CONTEXT} merged lines below it
     */
    public record Hunk(
            List<String> before, List<String> ours, List<String> base, List<String> theirs, List<String> after) {

        public Hunk {
            before = List.copyOf(before);
            ours = List.copyOf(ours);
            base = List.copyOf(base);
            theirs = List.copyOf(theirs);
            after = List.copyOf(after);
        }
    }

    public Conflict {
        hunks = List.copyOf(hunks);
    }

    static final String OURS = "<<<<<<< ours";
    static final String BASE = "||||||| base";
    static final String SPLIT = "=======";
    static final String THEIRS = ">>>>>>> theirs";

    /**
     * The conflicting regions of a file merged with {@code git merge-file --diff3 -L ours -L base -L theirs}. A line
     * that only looks like a marker outside a region is text, not a marker.
     */
    static List<Hunk> hunks(String merged) {
        List<String> lines = List.of(merged.replace("\r", "").split("\n", -1));
        List<Hunk> hunks = new ArrayList<>();
        int index = 0;
        while (index < lines.size()) {
            if (!lines.get(index).equals(OURS)) {
                index++;
                continue;
            }
            int start = index;
            List<String> ours = new ArrayList<>();
            List<String> base = new ArrayList<>();
            List<String> theirs = new ArrayList<>();
            List<String> side = ours;
            index++;
            while (index < lines.size() && !lines.get(index).equals(THEIRS)) {
                String line = lines.get(index);
                if (side == ours && line.equals(BASE)) {
                    side = base;
                } else if (side != theirs && line.equals(SPLIT)) {
                    side = theirs;
                } else {
                    side.add(line);
                }
                index++;
            }
            int end = Math.min(index + 1, lines.size());
            List<String> before = before(lines, start);
            List<String> after = after(lines, end);
            hunks.add(new Hunk(before, ours, base, theirs, after));
            index = end;
        }
        return hunks;
    }

    /** Up to {@link #CONTEXT} merged lines above a region, stopping at the end of the region before it. */
    private static List<String> before(List<String> lines, int start) {
        List<String> context = new ArrayList<>();
        for (int index = start - 1; index >= 0 && context.size() < CONTEXT; index--) {
            if (lines.get(index).equals(THEIRS)) {
                break;
            }
            context.addFirst(lines.get(index));
        }
        return context;
    }

    /** Up to {@link #CONTEXT} merged lines below a region, stopping at the start of the region after it. */
    private static List<String> after(List<String> lines, int end) {
        List<String> context = new ArrayList<>();
        for (int index = end; index < lines.size() && context.size() < CONTEXT; index++) {
            if (lines.get(index).equals(OURS)) {
                break;
            }
            context.add(lines.get(index));
        }
        // The text after the last newline is empty: it is not a line of the file
        if (end + context.size() == lines.size()
                && !context.isEmpty()
                && context.getLast().isEmpty()) {
            context.removeLast();
        }
        return context;
    }
}
