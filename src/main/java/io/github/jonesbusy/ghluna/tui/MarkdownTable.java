package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import io.github.jonesbusy.ghluna.tui.CommentText.Run;
import io.github.jonesbusy.ghluna.tui.CommentText.Tone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * A GitHub-flavoured Markdown table laid out for the terminal: a header line, a delimiter line ({@code |---|:---:|}),
 * then the body lines up to the first blank line or line without a pipe. Its columns are aligned as the delimiter says
 * and drawn in a box, the header bold above a double rule, so it reads as a table without colour. A cell keeps its
 * inline Markdown (links, code, emphasis) and its escaped pipes ({@code \|}), and {@code <br>} starts a new line in it.
 *
 * <p>A table wider than the room shrinks its widest columns first and wraps their cells, with a rule between the body's
 * rows so the wrapped lines read as one row. When even three columns of text per cell do not fit, each body row reads as
 * a record instead: one {@code header: value} line per cell, records apart by a rule. Nothing of the text is lost.
 *
 * <p>A table whose header is empty, as {@link HtmlTables} writes a grid of pictures or names, draws no header. With
 * several columns, it reads as its cells one under the other as soon as one would cut a word.
 */
final class MarkdownTable {

    private enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    /** The fewest columns of text a cell gets before the table reads as records. */
    private static final int NARROWEST = 3;

    private static final Run BORDER = new Run(0, Tone.BORDER);

    private static final Run PLAIN = new Run(0, Tone.PLAIN);

    private static final Pattern DELIMITER = Pattern.compile(":?-+:?");

    private static final Pattern WORD = Pattern.compile("\\s+");

    private MarkdownTable() {}

    /** Whether a table starts at {@code line}, the line at {@code index}: a header with a delimiter line under it. */
    static boolean starts(String line, List<String> lines, int index) {
        if (index + 1 >= lines.size() || !piped(line)) {
            return false;
        }
        String next = lines.get(index + 1);
        if (!piped(next)) {
            return false;
        }
        List<String> marks = cells(next);
        return marks.stream().allMatch(mark -> DELIMITER.matcher(mark).matches())
                && marks.size() == cells(line).size();
    }

    /** How many lines the table at {@code index} takes, its header and delimiter lines included. */
    static int length(List<String> lines, int index) {
        int end = index + 2;
        while (end < lines.size() && body(lines.get(end))) {
            end++;
        }
        return end - index;
    }

    /** A line goes on a table: not blank, with a pipe, and starting no quote nor fence. */
    private static boolean body(String line) {
        String stripped = line.strip();
        return piped(line) && !stripped.startsWith(">") && !stripped.startsWith("```") && !stripped.startsWith("~~~");
    }

    private static boolean piped(String line) {
        return !line.isBlank() && line.replace("\\|", "").contains("|");
    }

    /**
     * The cells of a table line: split at each pipe but an escaped one, which reads as a pipe, the pipes at its ends
     * dropped.
     */
    static List<String> cells(String line) {
        String text = line.strip();
        if (text.startsWith("|")) {
            text = text.substring(1);
        }
        if (text.endsWith("|") && !text.endsWith("\\|")) {
            text = text.substring(0, text.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        for (int at = 0; at < text.length(); at++) {
            char c = text.charAt(at);
            if (c == '\\' && at + 1 < text.length() && text.charAt(at + 1) == '|') {
                cell.append('|');
                at++;
            } else if (c == '|') {
                cells.add(cell.toString().strip());
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        cells.add(cell.toString().strip());
        return cells;
    }

    /** One line of a cell, as laid out: its text and the runs of its links and badges, none when it has neither. */
    private record Line(String text, List<Run> runs) {}

    /** A cell's text laid out: each piece between {@code <br>} tags, as {@link CommentText#marked} lays it out. */
    private record Cell(String source, List<CommentText.Marked> pieces) {

        static Cell of(String text, Links links) {
            return new Cell(
                    text,
                    CommentText.BREAK
                            .splitAsStream(text)
                            .map(piece -> CommentText.marked(piece.strip(), links))
                            .toList());
        }

        int width() {
            return pieces.stream()
                    .mapToInt(piece -> CharWidth.of(piece.text()))
                    .max()
                    .orElse(0);
        }

        /** The columns its longest word takes. */
        int word() {
            return pieces.stream()
                    .flatMap(piece -> WORD.splitAsStream(piece.text()))
                    .mapToInt(CharWidth::of)
                    .max()
                    .orElse(0);
        }

        boolean blank() {
            return pieces.stream().allMatch(piece -> piece.text().isBlank());
        }

        /** Whether it holds lines of code, which never join into one. */
        boolean code() {
            return pieces.size() > 1
                    && CommentText.BREAK.splitAsStream(source).anyMatch(piece -> piece.startsWith("<code>"));
        }

        List<Line> lines(int width) {
            List<Line> lines = new ArrayList<>();
            for (CommentText.Marked piece : pieces) {
                for (CommentText.Wrapped wrapped : CommentText.wrapped(piece.text(), "", "", Math.max(1, width))) {
                    lines.add(new Line(wrapped.text(), CommentText.runs(wrapped.source(), piece.marks())));
                }
            }
            return lines.isEmpty() ? List.of(new Line("", List.of())) : lines;
        }
    }

    /**
     * The rows of a table: {@code header}, then the delimiter line and the body lines in {@code rest}, laid out in
     * {@code room} columns.
     */
    static List<Row> layout(String header, List<String> rest, int room, Links links) {
        List<Align> aligns =
                cells(rest.getFirst()).stream().map(MarkdownTable::align).toList();
        int columns = aligns.size();
        List<Cell> head = row(header, columns, links);
        List<List<Cell>> body = rest.subList(1, rest.size()).stream()
                .map(line -> row(line, columns, links))
                .toList();
        int[] natural = new int[columns];
        for (int column = 0; column < columns; column++) {
            natural[column] = head.get(column).width();
            for (List<Cell> cells : body) {
                natural[column] = Math.max(natural[column], cells.get(column).width());
            }
        }
        int free = room - (3 * columns + 1);
        int wanted = IntStream.of(natural).sum();
        if (wanted > free && free < NARROWEST * columns) {
            return records(head, body, room, links);
        }
        int[] widths = wanted <= free ? natural : shrunk(natural, free);
        boolean headless = !body.isEmpty() && head.stream().allMatch(Cell::blank);
        if (headless && columns > 1 && wanted > free && cutsAWord(body, widths)) {
            return records(head, body, room, links);
        }
        List<List<Line>> headLines = lines(head, widths);
        List<List<List<Line>>> bodyLines =
                body.stream().map(cells -> lines(cells, widths)).toList();
        boolean wrapped = bodyLines.stream().anyMatch(cells -> height(cells) > 1);
        List<Row> rows = new ArrayList<>();
        rows.add(rule(widths, "┌", "─", "┬", "┐"));
        if (!headless) {
            rows.addAll(grid(headLines, widths, aligns, Kind.TABLE_HEAD));
            rows.add(rule(widths, "╞", "═", "╪", "╡"));
        }
        for (int index = 0; index < bodyLines.size(); index++) {
            if (index > 0 && wrapped) {
                rows.add(rule(widths, "├", "─", "┼", "┤"));
            }
            rows.addAll(grid(bodyLines.get(index), widths, aligns, Kind.TABLE));
        }
        if (bodyLines.isEmpty()) {
            rows.set(rows.size() - 1, rule(widths, "└", "─", "┴", "┘"));
        } else {
            rows.add(rule(widths, "└", "─", "┴", "┘"));
        }
        return rows;
    }

    private static boolean cutsAWord(List<List<Cell>> body, int[] widths) {
        return body.stream()
                .anyMatch(cells -> IntStream.range(0, widths.length)
                        .anyMatch(column -> cells.get(column).word() > widths[column]));
    }

    private static Align align(String mark) {
        boolean left = mark.startsWith(":");
        boolean right = mark.endsWith(":");
        if (left && right) {
            return Align.CENTER;
        }
        return right ? Align.RIGHT : Align.LEFT;
    }

    /** The cells of a line, as many as the table has columns: those missing are empty, those over are dropped. */
    private static List<Cell> row(String line, int columns, Links links) {
        List<String> texts = cells(line.replace("\t", "    "));
        List<Cell> cells = new ArrayList<>();
        for (int column = 0; column < columns; column++) {
            cells.add(Cell.of(column < texts.size() ? texts.get(column) : "", links));
        }
        return cells;
    }

    /**
     * Widths that fit in {@code free} columns: the narrowest columns keep their width, the others share what is left
     * evenly, so a long column wraps before a short one does.
     */
    private static int[] shrunk(int[] natural, int free) {
        int[] widths = new int[natural.length];
        List<Integer> order = IntStream.range(0, natural.length)
                .boxed()
                .sorted(Comparator.comparingInt(column -> natural[column]))
                .toList();
        int left = free;
        for (int at = 0; at < order.size(); at++) {
            int column = order.get(at);
            int width = Math.min(natural[column], left / (order.size() - at));
            widths[column] = width;
            left -= width;
        }
        return widths;
    }

    private static List<List<Line>> lines(List<Cell> cells, int[] widths) {
        List<List<Line>> lines = new ArrayList<>();
        for (int column = 0; column < cells.size(); column++) {
            lines.add(cells.get(column).lines(widths[column]));
        }
        return lines;
    }

    private static int height(List<List<Line>> cells) {
        return cells.stream().mapToInt(List::size).max().orElse(1);
    }

    /** The rows of one table row: as many as its tallest cell takes, each cell padded to its column's width. */
    private static List<Row> grid(List<List<Line>> cells, int[] widths, List<Align> aligns, Kind kind) {
        List<Row> rows = new ArrayList<>();
        for (int at = 0; at < height(cells); at++) {
            Builder row = new Builder();
            for (int column = 0; column < cells.size(); column++) {
                List<Line> lines = cells.get(column);
                Line line = at < lines.size() ? lines.get(at) : new Line("", List.of());
                int pad = Math.max(0, widths[column] - CharWidth.of(line.text()));
                int before = switch (aligns.get(column)) {
                    case LEFT -> 0;
                    case CENTER -> pad / 2;
                    case RIGHT -> pad;
                };
                row.add("│", BORDER);
                row.add(" ".repeat(1 + before), PLAIN);
                if (line.runs().isEmpty()) {
                    row.add(line.text(), PLAIN);
                } else {
                    int from = 0;
                    for (Run run : line.runs()) {
                        row.add(line.text().substring(from, from + run.length()), run);
                        from += run.length();
                    }
                }
                row.add(" ".repeat(pad - before + 1), PLAIN);
            }
            row.add("│", BORDER);
            rows.add(row.row(kind));
        }
        return rows;
    }

    private static Row rule(int[] widths, String left, String line, String cross, String right) {
        StringBuilder text = new StringBuilder(left);
        for (int column = 0; column < widths.length; column++) {
            text.append(column > 0 ? cross : "").append(line.repeat(widths[column] + 2));
        }
        text.append(right);
        return border(text.toString());
    }

    private static Row border(String text) {
        return new Row(text, Kind.TABLE, Optional.empty(), List.of(new Run(text.length(), Tone.BORDER)));
    }

    /**
     * The table as records, for a room too narrow for its columns: each body row as one {@code header: value} line per
     * cell, a rule between rows. A cell under no header reads alone, and an empty one not at all. A table with no body
     * reads as its header.
     */
    private static List<Row> records(List<Cell> head, List<List<Cell>> body, int room, Links links) {
        List<Row> rows = new ArrayList<>();
        if (body.isEmpty()) {
            for (Cell cell : head) {
                rows.addAll(flowed(source(cell), "", Kind.TABLE_HEAD, room, links));
            }
            return rows;
        }
        for (int index = 0; index < body.size(); index++) {
            if (index > 0) {
                rows.add(border("─".repeat(Math.min(room, 40))));
            }
            for (int column = 0; column < head.size(); column++) {
                Cell header = head.get(column);
                Cell cell = body.get(index).get(column);
                if (header.blank() && cell.blank()) {
                    continue;
                }
                rows.addAll(record(header.blank() ? "" : source(header) + ": ", cell, room, links));
            }
        }
        return rows;
    }

    /** One cell of a record: on one line after its header, or as its own lines when they would not read as one. */
    private static List<Row> record(String header, Cell cell, int room, Links links) {
        List<Row> joined = flowed(header + source(cell), "  ", Kind.TABLE, room, links);
        if (!cell.code() && (!header.isEmpty() || joined.size() == 1)) {
            return joined;
        }
        List<Row> rows = new ArrayList<>();
        if (!header.isEmpty()) {
            rows.addAll(flowed(header, "  ", Kind.TABLE, room, links));
        }
        CommentText.BREAK
                .splitAsStream(cell.source())
                .forEach(piece -> rows.addAll(CommentText.flow(
                        piece.strip(), rows.isEmpty() ? "" : "  ", "  ", room, Kind.TABLE, Optional.empty(), links)));
        return rows;
    }

    /** A cell's Markdown on one line, its {@code <br>} tags read as spaces. */
    private static String source(Cell cell) {
        return CommentText.BREAK.matcher(cell.source()).replaceAll(" ").strip();
    }

    /** Markdown text wrapped as a paragraph, its links and badges kept. */
    private static List<Row> flowed(String text, String rest, Kind kind, int room, Links links) {
        return CommentText.flow(text, "", rest, room, kind, Optional.empty(), links);
    }

    /** A row put together piece by piece, its runs merged where a piece goes on in the tone of the one before. */
    private static final class Builder {

        private final StringBuilder text = new StringBuilder();
        private final List<Run> runs = new ArrayList<>();

        /** Adds {@code piece} as {@code like} reads, whatever its length. */
        void add(String piece, Run like) {
            if (piece.isEmpty()) {
                return;
            }
            text.append(piece);
            if (!runs.isEmpty() && runs.getLast().like(like)) {
                runs.add(runs.removeLast().longer(piece.length()));
            } else {
                runs.add(new Run(piece.length(), like.tone(), like.target(), like.struck()));
            }
        }

        Row row(Kind kind) {
            return new Row(text.toString(), kind, Optional.empty(), List.copyOf(runs));
        }
    }
}
