package io.github.jonesbusy.ghluna.tui;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The log of a GitHub Actions job laid out for the terminal. GitHub's raw lines carry a timestamp, ANSI colours and
 * workflow commands ({@code ##[group]}, {@code ##[error]}); each line keeps its words and loses the noise, and a
 * command becomes the kind of the line, so an error still reads as one without colour.
 */
public final class LogText {

    /** How a line is shown: the view picks a style for each kind. */
    public enum Kind {
        /** The start of a group: in a job log, usually a step. */
        GROUP,
        ERROR,
        WARNING,
        NOTICE,
        /** A command the runner ran, or a debug line: secondary text. */
        COMMAND,
        TEXT
    }

    public record Line(String text, Kind kind) {}

    public record Row(String text, Kind kind) {}

    /** The rows, the row each group starts at, and the row each error is on. */
    public record Layout(List<Row> rows, List<Integer> groupStarts, List<Integer> errors) {

        public Layout {
            rows = List.copyOf(rows);
            groupStarts = List.copyOf(groupStarts);
            errors = List.copyOf(errors);
        }

        /** The first group below {@code row}, or {@code row} when there is none. */
        public int nextGroup(int row) {
            return groupStarts.stream().filter(start -> start > row).findFirst().orElse(row);
        }

        /** The last group above {@code row}, or the top when there is none. */
        public int previousGroup(int row) {
            return groupStarts.stream()
                    .filter(start -> start < row)
                    .reduce((first, second) -> second)
                    .orElse(0);
        }
    }

    private static final Pattern TIMESTAMP = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z ");

    /** Colours and cursor moves: the screen draws its own colours, so the log's would only show as noise. */
    private static final Pattern ANSI = Pattern.compile("\u001B\\[[0-9;?]*[ -/]*[@-~]");

    private LogText() {}

    /** The lines of a raw log, cleaned once when it arrives; {@code ##[endgroup]} lines are dropped. */
    public static List<Line> parse(List<String> raw) {
        List<Line> lines = new ArrayList<>(raw.size());
        for (String original : raw) {
            String text = ANSI.matcher(
                            TIMESTAMP.matcher(original.replace("﻿", "")).replaceFirst(""))
                    .replaceAll("")
                    .replace("\r", "")
                    .replace("\t", "    ");
            if (text.startsWith("##[endgroup]")) {
                continue;
            }
            lines.add(line(text));
        }
        return lines;
    }

    private static Line line(String text) {
        if (text.startsWith("##[group]")) {
            return new Line("▸ " + text.substring("##[group]".length()), Kind.GROUP);
        }
        if (text.startsWith("##[error]")) {
            return new Line("✗ " + text.substring("##[error]".length()), Kind.ERROR);
        }
        if (text.startsWith("##[warning]")) {
            return new Line("! " + text.substring("##[warning]".length()), Kind.WARNING);
        }
        if (text.startsWith("##[notice]")) {
            return new Line("i " + text.substring("##[notice]".length()), Kind.NOTICE);
        }
        if (text.startsWith("##[debug]")) {
            return new Line(text.substring("##[debug]".length()), Kind.COMMAND);
        }
        if (text.startsWith("[command]")) {
            return new Line("$ " + text.substring("[command]".length()), Kind.COMMAND);
        }
        return new Line(text, Kind.TEXT);
    }

    /** The lines split to {@code width}: a line wider than the popup is split, never cut. */
    public static Layout layout(List<Line> lines, int width) {
        Laid cached = last;
        if (cached != null && cached.lines() == lines && cached.width() == width) {
            return cached.layout();
        }
        Layout layout = laidOut(lines, width);
        last = new Laid(lines, width, layout);
        return layout;
    }

    /** The last log laid out, by its lines and width: each key press draws the screen again, the log has not changed. */
    private record Laid(List<Line> lines, int width, Layout layout) {}

    private static volatile Laid last;

    private static Layout laidOut(List<Line> lines, int width) {
        int room = Math.max(8, width);
        List<Row> rows = new ArrayList<>();
        List<Integer> groups = new ArrayList<>();
        List<Integer> errors = new ArrayList<>();
        if (lines.isEmpty()) {
            rows.add(new Row("The log is empty.", Kind.COMMAND));
            return new Layout(rows, groups, errors);
        }
        for (Line line : lines) {
            if (line.kind() == Kind.GROUP) {
                groups.add(rows.size());
            }
            if (line.kind() == Kind.ERROR) {
                errors.add(rows.size());
            }
            for (String part : CommentText.split(line.text().isEmpty() ? " " : line.text(), room)) {
                rows.add(new Row(part, line.kind()));
            }
        }
        return new Layout(rows, groups, errors);
    }
}
