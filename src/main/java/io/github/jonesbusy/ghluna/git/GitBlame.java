package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.Commit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the output of {@code git blame --porcelain} into a {@link Blame}. */
final class GitBlame {

    /** A line's header: the commit, its line there, its line in the file, and on a group's first line its size. */
    private static final Pattern HEADER = Pattern.compile("^([0-9a-f]{40}|[0-9a-f]{64}) \\d+ (\\d+)(?: \\d+)?$");

    private GitBlame() {}

    /** Git prints a commit's details once, on its first line: the lines after it name only the sha. */
    static Blame parse(List<String> lines) {
        Map<String, Details> details = new HashMap<>();
        List<Blame.Range> ranges = new ArrayList<>();
        String sha = null;
        int line = 0;
        for (String text : lines) {
            Matcher header = HEADER.matcher(text);
            if (header.matches()) {
                sha = header.group(1);
                line = Integer.parseInt(header.group(2));
                details.computeIfAbsent(sha, ignored -> new Details());
            } else if (sha != null && text.startsWith("\t")) {
                add(ranges, line, sha, details.get(sha));
            } else if (sha != null) {
                details.get(sha).read(text);
            }
        }
        return new Blame(ranges);
    }

    /** A line joins the range before it when both come from the same commit and follow each other. */
    private static void add(List<Blame.Range> ranges, int line, String sha, Details details) {
        if (!ranges.isEmpty()) {
            Blame.Range last = ranges.getLast();
            if (last.commit().sha().equals(sha) && last.end() == line - 1) {
                ranges.set(ranges.size() - 1, new Blame.Range(last.start(), line, last.commit()));
                return;
            }
        }
        ranges.add(new Blame.Range(line, line, new Commit(sha, details.summary, details.author, details.time)));
    }

    private static final class Details {
        private String author = "";
        private String summary = "";
        private Instant time = Instant.EPOCH;

        void read(String text) {
            if (text.startsWith("author ")) {
                author = text.substring("author ".length());
            } else if (text.startsWith("author-time ")) {
                try {
                    time = Instant.ofEpochSecond(Long.parseLong(text.substring("author-time ".length())));
                } catch (NumberFormatException unreadable) {
                    time = Instant.EPOCH;
                }
            } else if (text.startsWith("summary ")) {
                summary = text.substring("summary ".length());
            }
        }
    }
}
