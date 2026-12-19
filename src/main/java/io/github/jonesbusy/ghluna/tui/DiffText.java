package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.Conflict;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
        NOTE,
        /** A file that conflicts with the base branch. */
        CONFLICT,
        /** A line of the pull request's side of a conflict. */
        OURS,
        /** A line of the merge base in a conflict. */
        BASE,
        /** A line of the base branch's side of a conflict. */
        THEIRS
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
        return layout(files, Optional.empty(), width, onGitHub);
    }

    /** The files of a diff popup, with the conflicts of its pull request first. */
    public static Layout layout(PullPopup.Diff diff, int width, boolean onGitHub) {
        return layout(diff.files().orElse(List.of()), diff.conflicts(), width, onGitHub);
    }

    /** The last diff laid out, by its files and settings: each key press draws the screen again, the diff has not changed. */
    private record Laid(
            List<FileDiff> files,
            Optional<PullPopup.Conflicts> conflicts,
            int width,
            boolean onGitHub,
            Layout layout) {}

    private static volatile Laid last;

    private static Layout layout(
            List<FileDiff> files, Optional<PullPopup.Conflicts> conflicts, int width, boolean onGitHub) {
        Laid cached = last;
        if (cached != null
                && cached.files() == files
                && cached.conflicts() == conflicts
                && cached.width() == width
                && cached.onGitHub() == onGitHub) {
            return cached.layout();
        }
        Layout layout = laidOut(files, conflicts, width, onGitHub);
        last = new Laid(files, conflicts, width, onGitHub, layout);
        return layout;
    }

    private static Layout laidOut(
            List<FileDiff> files, Optional<PullPopup.Conflicts> conflicts, int width, boolean onGitHub) {
        int room = Math.max(8, width);
        List<Row> rows = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        conflicts.ifPresent(value -> conflictSummary(value, room, rows));
        if (files.isEmpty()) {
            rows.add(new Row("No files changed.", Kind.NOTE));
            return new Layout(rows, starts);
        }
        for (FileDiff file : files) {
            String counts = " +" + file.additions() + " -" + file.deletions();
            String name = symbol(file.status()) + " " + file.path();
            CommentText.split(name + counts, room).forEach(part -> rows.add(new Row(part, Kind.INDEX)));
        }
        conflicts
                .flatMap(PullPopup.Conflicts::report)
                .ifPresent(report -> report.conflicts().stream()
                        .filter(conflict -> conflict.kind() == Conflict.Kind.CONTENT)
                        .forEach(conflict ->
                                conflictSection(conflict, conflicts.get().base(), room, rows, starts)));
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

    /** Which files conflict with the base branch, above the index, or why that is not known yet. */
    private static void conflictSummary(PullPopup.Conflicts conflicts, int room, List<Row> rows) {
        String base = conflicts.base();
        if (conflicts.failure().isPresent()) {
            note(
                    "Cannot tell which files conflict with " + base + ": "
                            + conflicts.failure().get(),
                    room,
                    rows);
        } else if (conflicts.report().isEmpty()) {
            note("⋯ Finding the files that conflict with " + base, room, rows);
        } else {
            MergeConflicts.Report report = conflicts.report().get();
            List<Conflict> found = report.conflicts();
            if (found.isEmpty()) {
                note(
                        "GitHub says this pull request conflicts with " + base + ", but no file changed on both"
                                + " sides conflicts line by line: a renamed or moved file may.",
                        room,
                        rows);
            } else {
                String files = found.size() == 1 ? "1 file" : found.size() + " files";
                CommentText.split("✗ Conflicts with " + base + ": " + files, room)
                        .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
                for (Conflict conflict : found) {
                    CommentText.split("  ✗ " + conflict.path() + "  " + why(conflict, base), room)
                            .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
                }
            }
            if (report.unchecked() > 0) {
                note(
                        report.unchecked() + " more " + (report.unchecked() == 1 ? "file" : "files")
                                + " changed on both sides not checked.",
                        room,
                        rows);
            }
            if (!conflicts.complete()) {
                note(
                        base + " changed more files than GitHub lists in a comparison: some conflicts may be"
                                + " missing.",
                        room,
                        rows);
            }
        }
        rows.add(new Row("", Kind.CONTEXT));
    }

    private static String why(Conflict conflict, String base) {
        return switch (conflict.kind()) {
            case CONTENT ->
                conflict.hunks().size() == 1 ? "1 conflict" : conflict.hunks().size() + " conflicts";
            case DELETED_BY_OURS -> "deleted here, changed on " + base;
            case DELETED_BY_THEIRS -> "changed here, deleted on " + base;
            case BINARY -> "binary, changed on both sides";
        };
    }

    /**
     * Each conflicting region of a file as git writes it in a merge with {@code --diff3}: the pull request's lines, the
     * merge base's, then the base branch's, between markers that read without colour.
     */
    private static void conflictSection(
            Conflict conflict, String base, int room, List<Row> rows, List<Integer> starts) {
        rows.add(new Row("", Kind.CONTEXT));
        starts.add(rows.size());
        CommentText.split("▌ ✗ " + conflict.path() + "  " + why(conflict, base) + " with " + base, room)
                .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
        List<Conflict.Hunk> hunks = conflict.hunks();
        for (int index = 0; index < hunks.size(); index++) {
            Conflict.Hunk hunk = hunks.get(index);
            code("@@ conflict " + (index + 1) + " of " + hunks.size(), Kind.HUNK, room, rows);
            hunk.before().forEach(line -> code(" " + line, Kind.CONTEXT, room, rows));
            code("<<<<<<< this pull request", Kind.HUNK, room, rows);
            hunk.ours().forEach(line -> code(" " + line, Kind.OURS, room, rows));
            code("||||||| merge base", Kind.HUNK, room, rows);
            hunk.base().forEach(line -> code(" " + line, Kind.BASE, room, rows));
            code("=======", Kind.HUNK, room, rows);
            hunk.theirs().forEach(line -> code(" " + line, Kind.THEIRS, room, rows));
            code(">>>>>>> " + base, Kind.HUNK, room, rows);
            hunk.after().forEach(line -> code(" " + line, Kind.CONTEXT, room, rows));
        }
    }

    private static void code(String line, Kind kind, int room, List<Row> rows) {
        String text = line.replace("\t", "    ");
        CommentText.split(text.isEmpty() ? " " : text, room).forEach(part -> rows.add(new Row(part, kind)));
    }

    private static void note(String text, int room, List<Row> rows) {
        CommentText.wrap(text, "", "", room).forEach(part -> rows.add(new Row(part, Kind.NOTE)));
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
