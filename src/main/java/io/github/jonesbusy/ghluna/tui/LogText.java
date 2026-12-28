package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.JobLog;
import io.github.jonesbusy.ghluna.github.RunJob;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.List;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * The log of a GitHub Actions job laid out for the terminal. GitHub's raw lines carry a timestamp, ANSI colours and
 * workflow commands ({@code ##[group]}, {@code ##[error]}); each line keeps its words and loses the noise, and a
 * command becomes the kind of the line, so an error still reads as one without colour. Escape sequences go whole, and
 * any control character left with them, since the screen draws its own colours and a log is written by anyone.
 */
public final class LogText {

    /** How a line is shown: the view picks a style for each kind. */
    public enum Kind {
        /** The heading of a step, above its lines. */
        STEP,
        FAILED_STEP,
        /** The start of a group: a step usually has several. */
        GROUP,
        ERROR,
        WARNING,
        NOTICE,
        /** A command the runner ran, or a debug line: secondary text. */
        COMMAND,
        TEXT
    }

    /** {@code groupDepth} is 0 outside a group, and 1 more for each group the line is in. */
    public record Line(String text, Kind kind, int groupDepth) {
        public Line(String text, Kind kind) {
            this(text, kind, 0);
        }
    }

    public record Row(String text, Kind kind, int line) {}

    /** The rows, the row each step and each group starts at, and the row each error is on. */
    public record Layout(
            List<Row> rows,
            List<Integer> stepStarts,
            List<Integer> groupStarts,
            List<Integer> errors,
            List<Integer> lineStarts) {

        public Layout {
            rows = List.copyOf(rows);
            stepStarts = List.copyOf(stepStarts);
            groupStarts = List.copyOf(groupStarts);
            errors = List.copyOf(errors);
            lineStarts = List.copyOf(lineStarts);
        }

        /** The first step below {@code row}, or {@code row} when there is none. */
        public int nextStep(int row) {
            return jumps().stream().filter(start -> start > row).findFirst().orElse(row);
        }

        /** The last step above {@code row}, or the top when there is none. */
        public int previousStep(int row) {
            return jumps().stream()
                    .filter(start -> start < row)
                    .reduce((first, second) -> second)
                    .orElse(0);
        }

        /** The groups stand in for the steps of a job GitHub gave none for. */
        private List<Integer> jumps() {
            return stepStarts.isEmpty() ? groupStarts : stepStarts;
        }

        /** The step {@code row} belongs to, by its place in the job. */
        public OptionalInt stepAt(int row) {
            int step = -1;
            while (step + 1 < stepStarts.size() && stepStarts.get(step + 1) <= row) {
                step++;
            }
            return step < 0 ? OptionalInt.empty() : OptionalInt.of(step);
        }

        /** The first error of step {@code index}, if it has one. */
        OptionalInt errorIn(int index) {
            int start = stepStarts.get(index);
            int end = index + 1 < stepStarts.size() ? stepStarts.get(index + 1) : rows.size();
            return errors.stream()
                    .mapToInt(Integer::intValue)
                    .filter(row -> row >= start && row < end)
                    .findFirst();
        }
    }

    private static final Pattern TIMESTAMP = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z ");

    private LogText() {}

    /** A log ready to show. A long one takes a while to clean: it is done before the answer reaches the screen. */
    record Cleaned(List<Line> lines, List<String> steps, int dropped) {}

    static Cleaned clean(JobLog log) {
        List<String> steps = log.steps().stream()
                .map(RunJob.Step::name)
                .map(TerminalText::withoutEscapes)
                .toList();
        return new Cleaned(parse(log), steps, log.dropped());
    }

    /**
     * The lines of a raw log, cleaned once when it arrives, each step of the job under a heading;
     * {@code ##[endgroup]} lines are dropped.
     */
    public static List<Line> parse(JobLog log) {
        List<String> raw = log.lines();
        int[] starts = LogSteps.starts(raw, log.steps(), log.dropped() > 0);
        List<String> texts = raw.stream().map(LogText::cleaned).toList();
        BitSet closed = closedGroups(texts, starts);
        List<Line> lines = new ArrayList<>(raw.size() + starts.length);
        int step = 0;
        int depth = 0;
        boolean unclosed = false;
        for (int index = 0; index < raw.size(); index++) {
            while (step < starts.length && starts[step] == index) {
                lines.add(heading(log.steps().get(step++)));
                depth = 0;
            }
            String text = texts.get(index);
            if (text.startsWith("##[endgroup]")) {
                depth = Math.max(0, depth - 1);
                continue;
            }
            if (text.startsWith("##[group]")) {
                // A group left open ends where the next one starts, rather than taking it in
                depth = unclosed ? 1 : depth + 1;
                unclosed = !closed.get(index);
            }
            Line line = line(text);
            lines.add(new Line(line.text(), line.kind(), depth));
        }
        while (step < starts.length) {
            lines.add(heading(log.steps().get(step++)));
        }
        // Kept as it is by LogView: the layout is remembered by the list it is made from
        return List.copyOf(lines);
    }

    private static String cleaned(String raw) {
        return TerminalText.withoutEscapes(
                        TIMESTAMP.matcher(raw.replace("﻿", "")).replaceFirst(""))
                .replace("\t", "    ");
    }

    /** The lines that start a group which an {@code ##[endgroup]} of the same step closes. */
    private static BitSet closedGroups(List<String> texts, int[] starts) {
        BitSet closed = new BitSet(texts.size());
        Deque<Integer> open = new ArrayDeque<>();
        int step = 0;
        for (int index = 0; index < texts.size(); index++) {
            while (step < starts.length && starts[step] == index) {
                open.clear();
                step++;
            }
            if (texts.get(index).startsWith("##[group]")) {
                open.push(index);
            } else if (texts.get(index).startsWith("##[endgroup]") && !open.isEmpty()) {
                closed.set(open.pop());
            }
        }
        return closed;
    }

    private static Line heading(RunJob.Step step) {
        return new Line(
                "━━ " + AppView.checkSymbol(step.outcome()) + " " + TerminalText.withoutEscapes(step.name()) + " · "
                        + step.took().map(AppView::took).orElse(step.state()),
                step.outcome() == Check.Outcome.FAILING ? Kind.FAILED_STEP : Kind.STEP);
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
        List<Integer> steps = new ArrayList<>();
        List<Integer> groups = new ArrayList<>();
        List<Integer> errors = new ArrayList<>();
        List<Integer> lineStarts = new ArrayList<>();
        if (lines.isEmpty()) {
            rows.add(new Row("The log is empty.", Kind.COMMAND, -1));
            return new Layout(rows, steps, groups, errors, lineStarts);
        }
        for (int index = 0; index < lines.size(); index++) {
            Line line = lines.get(index);
            lineStarts.add(rows.size());
            if (line.kind() == Kind.STEP || line.kind() == Kind.FAILED_STEP) {
                steps.add(rows.size());
            }
            if (line.kind() == Kind.GROUP) {
                groups.add(rows.size());
            }
            if (line.kind() == Kind.ERROR) {
                errors.add(rows.size());
            }
            for (String part : CommentText.split(line.text().isEmpty() ? " " : line.text(), room)) {
                rows.add(new Row(part, line.kind(), index));
            }
        }
        return new Layout(rows, steps, groups, errors, lineStarts);
    }
}
