package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The output of {@code git diff}, run with {@link #PREFIXES}, read into one {@link FileDiff} per file, in the words GitHub uses for
 * a change.
 */
final class LocalDiff {

    /** A larger patch is left out, as GitHub leaves out a file too large to show. */
    static final int MAX_PATCH_CHARS = 1024 * 1024;

    /** The prefixes of the paths read here, whatever the user's {@code diff.noprefix} or {@code diff.mnemonicPrefix}. */
    static final List<String> PREFIXES = List.of("--src-prefix=a/", "--dst-prefix=b/");

    private LocalDiff() {}

    static List<FileDiff> parse(List<String> lines) {
        List<FileDiff> files = new ArrayList<>();
        Builder current = null;
        for (String line : lines) {
            if (line.startsWith("diff --git ")) {
                if (current != null) {
                    files.add(current.build());
                }
                current = new Builder(headerPath(line.substring("diff --git ".length())));
            } else if (current != null) {
                current.read(line);
            }
        }
        if (current != null) {
            files.add(current.build());
        }
        return files;
    }

    /** An untracked file as a new one: every line added, or no patch when it cannot be shown as text. */
    static FileDiff untracked(String path, Optional<String> text) {
        if (text.isEmpty() || text.get().isEmpty()) {
            return new FileDiff(path, "", "added", 0, 0, Optional.empty());
        }
        String body = text.get();
        boolean newline = body.endsWith("\n");
        List<String> lines =
                (newline ? body.substring(0, body.length() - 1) : body).lines().toList();
        StringBuilder patch = new StringBuilder("@@ -0,0 +1," + lines.size() + " @@");
        lines.forEach(line -> patch.append("\n+").append(line));
        if (!newline) {
            patch.append("\n\\ No newline at end of file");
        }
        return new FileDiff(path, "", "added", lines.size(), 0, Optional.of(patch.toString()));
    }

    /** The path of {@code a/X b/Y}: X when both name the same file, which holds for any change but a rename. */
    private static String headerPath(String names) {
        if (names.startsWith("a/") && (names.length() - 5) % 2 == 0) {
            int length = (names.length() - 5) / 2;
            String before = names.substring(2, 2 + length);
            if (names.substring(2 + length).equals(" b/" + before)) {
                return before;
            }
        }
        int split = names.lastIndexOf(" b/");
        return split < 0 ? names : names.substring(split + 3);
    }

    private static String unquoted(String path) {
        return path.length() > 1 && path.startsWith("\"") && path.endsWith("\"")
                ? path.substring(1, path.length() - 1)
                : path;
    }

    private static final class Builder {
        private String path;
        private String previousPath = "";
        private String status = "modified";
        private int additions;
        private int deletions;
        private boolean inHunk;
        private final StringBuilder patch = new StringBuilder();

        Builder(String path) {
            this.path = unquoted(path);
        }

        void read(String line) {
            if (inHunk) {
                char first = line.isEmpty() ? ' ' : line.charAt(0);
                if (first == '+' || first == '-' || first == ' ' || first == '\\') {
                    if (first == '+') {
                        additions++;
                    } else if (first == '-') {
                        deletions++;
                    }
                    patch.append('\n').append(line);
                    return;
                }
                if (!line.startsWith("@@")) {
                    // A warning git printed among the patch, not a line of it
                    return;
                }
            }
            if (line.startsWith("@@")) {
                inHunk = true;
                patch.append(patch.isEmpty() ? "" : "\n").append(line);
            } else if (line.startsWith("new file mode")) {
                status = "added";
            } else if (line.startsWith("deleted file mode")) {
                status = "removed";
            } else if (line.startsWith("rename from ")) {
                status = "renamed";
                previousPath = unquoted(line.substring("rename from ".length()));
            } else if (line.startsWith("rename to ")) {
                path = unquoted(line.substring("rename to ".length()));
            } else if (line.startsWith("+++ b/")) {
                // Git ends a path that holds a space with a tab, for tools that cut it at the space
                String named = line.substring("+++ b/".length());
                path = unquoted(named.endsWith("\t") ? named.substring(0, named.length() - 1) : named);
            }
        }

        FileDiff build() {
            Optional<String> text = patch.isEmpty() || patch.length() > MAX_PATCH_CHARS
                    ? Optional.empty()
                    : Optional.of(patch.toString());
            return new FileDiff(path, previousPath, status, additions, deletions, text);
        }
    }
}
