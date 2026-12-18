package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.ArrayList;
import java.util.List;

/**
 * The changed files of a pull request laid out for the terminal: an index of the files, then each file's patch. Every
 * row keeps its {@code +} or {@code -}, so a change reads without colour. A line wider than the popup is split, never
 * cut.
 */
public final class DiffText {

    /** How a row is shown: the view picks a style for each kind. */
    public enum Kind {
        INDEX,
        FILE,
        HUNK,
        ADDED,
        REMOVED,
        CONTEXT,
        NOTE
    }

    public record Row(String text, Kind kind) {}

    /** The rows, and the row each file's patch starts at: ← and → jump between them. */
    public record Layout(List<Row> rows, List<Integer> fileStarts) {

        public Layout {
            rows = List.copyOf(rows);
            fileStarts = List.copyOf(fileStarts);
        }

        /** The first file below {@code row}, or {@code row} when there is none. */
        public int nextFile(int row) {
            return fileStarts.stream().filter(start -> start > row).findFirst().orElse(row);
        }

        /** The last file above {@code row}, or the top when there is none. */
        public int previousFile(int row) {
            return fileStarts.stream()
                    .filter(start -> start < row)
                    .reduce((first, second) -> second)
                    .orElse(0);
        }
    }

    private DiffText() {}

    /** The files of a pull request: a file without a patch points to GitHub. */
    public static Layout layout(List<FileDiff> files, int width) {
        return layout(files, width, true);
    }

    /** @param onGitHub whether the files are on GitHub, where a file without a patch can still be seen */
    public static Layout layout(List<FileDiff> files, int width, boolean onGitHub) {
        int room = Math.max(8, width);
        List<Row> rows = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        if (files.isEmpty()) {
            rows.add(new Row("No files changed.", Kind.NOTE));
            return new Layout(rows, starts);
        }
        for (FileDiff file : files) {
            String counts = " +" + file.additions() + " -" + file.deletions();
            String name = symbol(file.status()) + " " + file.path();
            CommentText.split(name + counts, room).forEach(part -> rows.add(new Row(part, Kind.INDEX)));
        }
        for (FileDiff file : files) {
            rows.add(new Row("", Kind.CONTEXT));
            starts.add(rows.size());
            String renamed = file.previousPath().isEmpty() ? "" : " (from " + file.previousPath() + ")";
            String header = "▌ " + file.path() + renamed + "  +" + file.additions() + " -" + file.deletions();
            CommentText.split(header, room).forEach(part -> rows.add(new Row(part, Kind.FILE)));
            if (file.patch().isEmpty() || file.patch().get().isEmpty()) {
                CommentText.wrap(noPatch(file, onGitHub), "", "", room)
                        .forEach(part -> rows.add(new Row(part, Kind.NOTE)));
                continue;
            }
            for (String raw : file.patch().get().replace("\r", "").split("\n", -1)) {
                String line = raw.replace("\t", "    ");
                Kind kind = kindOf(line);
                CommentText.split(line.isEmpty() ? " " : line, room).forEach(part -> rows.add(new Row(part, kind)));
            }
        }
        return new Layout(rows, starts);
    }

    private static Kind kindOf(String line) {
        if (line.startsWith("@@")) {
            return Kind.HUNK;
        }
        if (line.startsWith("+")) {
            return Kind.ADDED;
        }
        if (line.startsWith("-")) {
            return Kind.REMOVED;
        }
        return line.startsWith("\\") ? Kind.NOTE : Kind.CONTEXT;
    }

    private static String noPatch(FileDiff file, boolean onGitHub) {
        if ("renamed".equals(file.status()) && file.additions() == 0 && file.deletions() == 0) {
            return "Renamed without changes.";
        }
        String text = "No text diff: a binary file, or too large to show here.";
        return onGitHub ? text + " Press o to see it on GitHub." : text;
    }

    /** One letter per status, as git shows it, so the index reads without colour. */
    static String symbol(String status) {
        return switch (status) {
            case "added" -> "A";
            case "removed" -> "D";
            case "renamed" -> "R";
            case "copied" -> "C";
            case "unchanged" -> " ";
            default -> "M";
        };
    }
}
