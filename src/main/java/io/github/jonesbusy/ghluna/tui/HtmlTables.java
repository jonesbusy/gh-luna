package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The HTML tables of a text, such as the contributors All Contributors writes in a README, as the Markdown table
 * {@link MarkdownTable} lays out. A table whose first row is no header gets an empty one, which is not drawn. A Markdown
 * table's cell holds one line, so the blocks of a cell (paragraphs, headings, lists, code, a table in the table) come as
 * its lines, a {@code <br>} between them; a Markdown table's own cells that hold such HTML are read the same way.
 *
 * <p>A table of one row that holds a {@code <details>} is there for its layout only: its cells read as the blocks they
 * hold. A cell that spans columns or rows shows in the first of them, and a column or a row with no text goes. A table
 * whose closing tag never comes stays as typed.
 */
final class HtmlTables {

    private static final Pattern TAG = Pattern.compile(
            "<(/?)(table|caption|colgroup|col|thead|tbody|tfoot|tr|td|th)(?![\\w-])([^<>]{0,2000})>",
            Pattern.CASE_INSENSITIVE);

    /** A table's tag that goes on on the next line. */
    private static final Pattern CUT = Pattern.compile(
            "<(?:table|caption|colgroup|col|thead|tbody|tfoot|tr|td|th)(?![\\w-])[^<>]{0,2000}$",
            Pattern.CASE_INSENSITIVE);

    private static final int CUT_LINES = 20;

    /** The tags of blocks {@link HtmlBlocks} leaves to the layout, each of which starts a line in a cell. */
    private static final Pattern BLOCK = Pattern.compile(
            "<(/?)(details|summary|blockquote|hr|dl|dt|dd)(?![\\w-])[^<>]{0,2000}>", Pattern.CASE_INSENSITIVE);

    private static final Pattern DETAILS =
            Pattern.compile("<details(?![\\w-])[^<>]{0,2000}>", Pattern.CASE_INSENSITIVE);

    /** Any tag a Markdown table's cell cannot show as it is. */
    private static final Pattern IN_CELL = Pattern.compile(
            "<(?:p|div|h[1-6]|ul|ol|li|pre|details|summary|blockquote|hr|dl|dt|dd)(?![\\w-])[^<>]{0,2000}>",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern COLSPAN =
            Pattern.compile("\\scolspan\\s*=\\s*[\"']?(\\d{1,4})(?!\\d)", Pattern.CASE_INSENSITIVE);

    private static final Pattern ROWSPAN =
            Pattern.compile("\\srowspan\\s*=\\s*[\"']?(\\d{1,4})(?!\\d)", Pattern.CASE_INSENSITIVE);

    /** The most columns a cell spans, and the columns a cell above may hold: no attribute makes thousands of them. */
    private static final int WIDEST_SPAN = 100;

    /** What stands between the cells of a table shown on the lines of another's cell. */
    private static final String BESIDE = " │ ";

    private static final char KEEP = '\u00A0';

    private HtmlTables() {}

    /** The lines with each HTML table outside fenced code, code spans and quotes written as a Markdown one. */
    static List<String> markdown(List<String> lines) {
        if (lines.stream().noneMatch(line -> line.contains("<"))) {
            return lines;
        }
        List<String> out = new ArrayList<>(lines.size());
        HtmlBlocks.Fences fences = new HtmlBlocks.Fences();
        Table table = null;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (fences.takes(line)) {
                if (table == null) {
                    out.add(line);
                } else {
                    table.typed.add(line);
                    table.text(line + "\n");
                }
                continue;
            }
            if (table == null) {
                if (line.stripLeading().startsWith(">")) {
                    out.add(line);
                    continue;
                }
                if (MarkdownTable.starts(line, lines, index)) {
                    int end = index + MarkdownTable.length(lines, index);
                    lines.subList(index, end).forEach(row -> out.add(cells(row)));
                    index = end - 1;
                    continue;
                }
            }
            for (int joined = 0; joined < CUT_LINES && index + 1 < lines.size() && cut(line); joined++) {
                line += " " + lines.get(++index).strip();
            }
            Matcher tag = TAG.matcher(line);
            HtmlBlocks.Ticks ticks = new HtmlBlocks.Ticks(line);
            int typed = 0;
            int from = 0;
            while (tag.find()) {
                if (!ticks.outside(tag.start())) {
                    continue;
                }
                boolean opens = tag.group(1).isEmpty() && tag.group(2).equalsIgnoreCase("table");
                if (table == null) {
                    if (opens) {
                        table = new Table(line.substring(from, tag.start()), tag.group(3));
                        typed = from;
                        from = tag.end();
                    }
                    continue;
                }
                table.text(line.substring(from, tag.start()));
                from = tag.end();
                if (opens && !table.inCell()) {
                    // As in a browser, a table right in another, outside its cells, ends it
                    table.typed.add(line.substring(typed, tag.start()));
                    table.end(false, out);
                    table = new Table("", tag.group(3));
                    typed = tag.start();
                } else if (table.closes(tag)) {
                    table.end(true, out);
                    table = null;
                }
            }
            if (table != null) {
                table.typed.add(line.substring(typed));
                table.text(line.substring(from) + "\n");
            } else if (from == 0 || !line.substring(from).isBlank()) {
                out.add(line.substring(from));
            }
        }
        if (table != null) {
            out.addAll(table.typed);
        }
        return out;
    }

    private static boolean cut(String line) {
        return line.lastIndexOf('<') > line.lastIndexOf('>')
                && CUT.matcher(line).find();
    }

    /** One table being read, from its opening tag on. */
    private static final class Table {

        private record Cell(boolean head, Optional<String> align, int columns, int rows, StringBuilder text) {}

        private record Row(boolean head, Optional<String> align, List<Cell> cells) {}

        /** The lines it was read from, shown when it turns out to be no table. */
        private final List<String> typed = new ArrayList<>();

        private final String before;
        private final Optional<String> align;
        private final List<Row> rows = new ArrayList<>();
        /** The text outside the cells, a caption's above all, which shows above the table. */
        private final StringBuilder above = new StringBuilder();

        private Optional<Row> row = Optional.empty();
        private Optional<Cell> cell = Optional.empty();
        private boolean head;
        /** How many tables are open inside the cell, and whether the innermost's next cell starts a row. */
        private int inner;

        private boolean starts;

        Table(String before, String attributes) {
            this.before = before;
            this.align = HtmlBlocks.alignment(attributes);
        }

        boolean inCell() {
            return cell.isPresent();
        }

        void text(String text) {
            cell.map(Cell::text).orElse(above).append(text);
        }

        /** Takes a tag of the table; whether it closes it. */
        boolean closes(Matcher tag) {
            boolean closing = !tag.group(1).isEmpty();
            String name = tag.group(2).toLowerCase(Locale.ROOT);
            if (inner > 0 || (name.equals("table") && !closing)) {
                inner(name, closing);
                return false;
            }
            switch (name) {
                case "table" -> {
                    endRow();
                    return true;
                }
                case "thead", "tbody", "tfoot" -> {
                    endRow();
                    head = name.equals("thead") && !closing;
                }
                case "tr" -> {
                    endRow();
                    if (!closing) {
                        row = Optional.of(new Row(head, HtmlBlocks.alignment(tag.group(3)), new ArrayList<>()));
                    }
                }
                case "td", "th" -> {
                    cell = Optional.empty();
                    if (!closing) {
                        if (row.isEmpty()) {
                            row = Optional.of(new Row(head, Optional.empty(), new ArrayList<>()));
                        }
                        cell = Optional.of(new Cell(
                                name.equals("th"),
                                HtmlBlocks.alignment(tag.group(3))
                                        .or(() -> row.get().align()),
                                Math.min(WIDEST_SPAN, span(COLSPAN, tag.group(3))),
                                span(ROWSPAN, tag.group(3)),
                                new StringBuilder()));
                        row.get().cells().add(cell.get());
                    }
                }
                case "caption" -> {
                    endRow();
                    above.append("\n");
                }
                default -> {
                    // A column's tag holds no text
                }
            }
            return false;
        }

        /** A tag of a table inside the cell: each of its rows reads as one line of the cell. */
        private void inner(String name, boolean closing) {
            switch (name) {
                case "table" -> {
                    inner += closing ? -1 : 1;
                    starts = true;
                    text("\n\n");
                }
                case "tr" -> {
                    starts = true;
                    text("\n\n");
                }
                case "td", "th" -> {
                    if (!closing) {
                        text(starts ? "" : BESIDE);
                        starts = false;
                    }
                }
                default -> {
                    // Its rows alone make its lines
                }
            }
        }

        private void endRow() {
            row.ifPresent(rows::add);
            row = Optional.empty();
            cell = Optional.empty();
        }

        private static int span(Pattern pattern, String attributes) {
            Matcher matcher = pattern.matcher(attributes);
            return matcher.find() ? Math.max(1, Integer.parseInt(matcher.group(1))) : 1;
        }

        /** Adds the table as Markdown, or as typed when it ends with neither a closing tag nor a row. */
        void end(boolean closed, List<String> out) {
            endRow();
            if (!closed && rows.isEmpty()) {
                out.addAll(typed);
                return;
            }
            if (!before.isBlank()) {
                out.add(before);
            }
            List<String> text =
                    above.toString().lines().dropWhile(String::isBlank).toList();
            if (!text.isEmpty()) {
                HtmlBlocks.apart(out);
                out.addAll(text);
            }
            if (holdsLayout()) {
                HtmlBlocks.apart(out);
                align.ifPresent(value -> out.add("<div align=\"" + value + "\">"));
                for (Cell shown : rows.getFirst().cells()) {
                    shown.text().toString().lines().dropWhile(String::isBlank).forEach(out::add);
                }
                align.ifPresent(value -> out.add("</div>"));
                out.add("");
                return;
            }
            List<String> table = lines();
            if (table.isEmpty()) {
                return;
            }
            align.ifPresent(value -> out.add("<div align=\"" + value + "\">"));
            // Apart from what is around it, so no line with a pipe joins it
            out.add("");
            out.addAll(table);
            out.add("");
            align.ifPresent(value -> out.add("</div>"));
        }

        /**
         * Whether the table only places blocks side by side, as Updatecli's footer does its logo and its options: one
         * row, no header, and a {@code <details>} that a grid would flatten. Its cells read one under the other.
         */
        private boolean holdsLayout() {
            return rows.size() == 1
                    && !headed()
                    && rows.getFirst().cells().stream()
                            .anyMatch(shown -> HtmlBlocks.outsideCode(
                                            DETAILS, shown.text().toString())
                                    .isPresent());
        }

        /** The table's Markdown lines, none when no cell holds text. */
        private List<String> lines() {
            List<Map<Integer, String>> texts = new ArrayList<>();
            Map<Integer, String> aligns = new HashMap<>();
            Map<Integer, String> headAligns = new HashMap<>();
            Map<Integer, Integer> held = new HashMap<>();
            boolean headed = headed();
            for (int index = 0; index < rows.size(); index++) {
                Map<Integer, String> shown = new HashMap<>();
                Map<Integer, Integer> holding = new HashMap<>();
                int column = 0;
                for (Cell cell : rows.get(index).cells()) {
                    while (held.getOrDefault(column, 0) > 0) {
                        column++;
                    }
                    String text = flat(List.of(cell.text().toString().split("\n", -1)));
                    if (!text.isEmpty()) {
                        shown.put(column, text);
                    }
                    if (cell.align().isPresent()) {
                        (headed && index == 0 ? headAligns : aligns)
                                .putIfAbsent(column, cell.align().get());
                    }
                    for (int spanned = 0; spanned < cell.columns(); spanned++) {
                        if (cell.rows() > 1 && column < WIDEST_SPAN) {
                            holding.put(column, cell.rows());
                        }
                        column++;
                    }
                }
                held.putAll(holding);
                held.replaceAll((at, left) -> left - 1);
                held.values().removeIf(left -> left <= 0);
                if (!shown.isEmpty()) {
                    texts.add(shown);
                } else if (headed && index == 0) {
                    headed = false;
                }
            }
            List<Integer> columns = texts.stream()
                    .flatMap(row -> row.keySet().stream())
                    .distinct()
                    .sorted()
                    .toList();
            if (columns.isEmpty()) {
                return List.of();
            }
            List<String> lines = new ArrayList<>();
            lines.add(line(columns, headed ? texts.getFirst()::get : column -> ""));
            lines.add(
                    line(columns, column -> switch (aligns.getOrDefault(column, headAligns.getOrDefault(column, ""))) {
                        case "center" -> ":-:";
                        case "right" -> "-:";
                        default -> "-";
                    }));
            texts.stream().skip(headed ? 1 : 0).forEach(row -> lines.add(line(columns, row::get)));
            return lines;
        }

        /** Whether the first row is a header: in a {@code <thead>}, or the one row whose cells are all {@code <th>}. */
        private boolean headed() {
            if (rows.isEmpty() || rows.getFirst().head()) {
                return !rows.isEmpty();
            }
            return heads(rows.getFirst()) && (rows.size() == 1 || !rows.stream().allMatch(Table::heads));
        }

        private static boolean heads(Row row) {
            return row.cells().stream().allMatch(Cell::head);
        }
    }

    private static String line(List<Integer> columns, Function<Integer, String> cell) {
        return columns.stream()
                .map(column -> Optional.ofNullable(cell.apply(column)).orElse(""))
                .map(text -> text.replace("|", "\\|"))
                .collect(Collectors.joining(" | ", "| ", " |"));
    }

    /** A Markdown table's line, each cell that holds block HTML written as its lines. */
    private static String cells(String line) {
        if (!blocks(line)) {
            return line;
        }
        return MarkdownTable.cells(line).stream()
                .map(cell -> blocks(cell) ? flat(HtmlBlocks.pres(lines(cell))) : cell)
                .map(cell -> cell.replace("|", "\\|"))
                .collect(Collectors.joining(" | ", "| ", " |"));
    }

    private static boolean blocks(String text) {
        return text.contains("<") && HtmlBlocks.outsideCode(IN_CELL, text).isPresent();
    }

    private static List<String> lines(String cell) {
        return List.of(CommentText.BREAK.split(cell, -1));
    }

    /** The text of a cell on one line, its blocks apart by {@code <br>}; empty when it holds none. */
    private static String flat(List<String> cell) {
        List<String> lines = HtmlBlocks.lists(HtmlBlocks.split(cell));
        Pieces pieces = new Pieces();
        HtmlBlocks.Fences fences = new HtmlBlocks.Fences();
        int indent = 0;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).replace("\t", "    ");
            boolean inside = fences.inside();
            if (fences.takes(line)) {
                pieces.end();
                int start = line.length() - line.stripLeading().length();
                if (!inside) {
                    indent = start;
                    CommentText.fenceLabel(line.strip().replaceFirst("^(`+|~+)", ""))
                            .ifPresent(label -> pieces.add(code(label.strip())));
                } else if (fences.inside()) {
                    pieces.add(code(line.substring(Math.min(indent, start))));
                }
                continue;
            }
            Matcher heading = CommentText.HEADING.matcher(line.strip());
            Optional<CommentText.Item> item = CommentText.item(line);
            if (line.isBlank() || HtmlBlocks.block(line)) {
                pieces.end();
            } else if (MarkdownTable.starts(line, lines, index)) {
                pieces.end();
                int end = index + MarkdownTable.length(lines, index);
                List<List<String>> rows = new ArrayList<>();
                for (int at = index; at < end; at++) {
                    if (at != index + 1) {
                        rows.add(MarkdownTable.cells(lines.get(at)));
                    }
                }
                beside(rows).forEach(pieces::add);
                index = end - 1;
            } else if (heading.matches()) {
                pieces.end();
                pieces.add(heading.group(1));
            } else if (item.isPresent()) {
                pieces.end();
                String first = item.get().first();
                String mark = first.stripLeading();
                pieces.text(String.valueOf(KEEP).repeat(first.length() - mark.length())
                        + mark
                        + item.get().text());
            } else {
                pieces.text(line.strip());
            }
        }
        pieces.end();
        return pieces.joined();
    }

    /** The rows of a table in a cell, each on one line, its columns under each other. */
    private static List<String> beside(List<List<String>> rows) {
        Map<Integer, Integer> widths = new HashMap<>();
        for (List<String> row : rows) {
            for (int column = 0; column < row.size(); column++) {
                widths.merge(column, width(row.get(column)), Math::max);
            }
        }
        List<String> lines = new ArrayList<>();
        for (List<String> row : rows) {
            StringBuilder line = new StringBuilder();
            for (int column = 0; column < row.size(); column++) {
                String text = row.get(column);
                boolean last = column == row.size() - 1;
                line.append(text)
                        .append(last ? "" : String.valueOf(KEEP).repeat(widths.get(column) - width(text)) + BESIDE);
            }
            lines.add(line.toString());
        }
        return lines;
    }

    private static int width(String cell) {
        return CharWidth.of(CommentText.inline(cell));
    }

    /** A line of code as a code span a cell keeps as typed: its indentation, and every mark and tag in it. */
    private static String code(String line) {
        StringBuilder out = new StringBuilder("<code>");
        for (int index = 0; index < line.length(); index++) {
            char c = line.charAt(index);
            boolean spaced = index == 0 || line.charAt(index - 1) == ' ';
            if (c == ' ' && spaced) {
                out.append(KEEP);
            } else if ("&<>|\\`".indexOf(c) >= 0) {
                out.append("&#").append((int) c).append(';');
            } else {
                out.append(c);
            }
        }
        return out.append(line.isBlank() ? String.valueOf(KEEP) : "")
                .append("</code>")
                .toString();
    }

    /** The lines of a cell, a paragraph's own lines joined into one. */
    private static final class Pieces {

        private final List<String> pieces = new ArrayList<>();
        private final StringBuilder paragraph = new StringBuilder();

        void add(String piece) {
            pieces.add(piece);
        }

        void text(String line) {
            Matcher tag = BLOCK.matcher(line);
            HtmlBlocks.Ticks ticks = new HtmlBlocks.Ticks(line);
            int from = 0;
            while (tag.find()) {
                if (ticks.outside(tag.start())) {
                    append(line.substring(from, tag.start()));
                    end();
                    if (tag.group(1).isEmpty() && tag.group(2).equalsIgnoreCase("summary")) {
                        paragraph.append(CommentText.DISCLOSURE.strip());
                    }
                    from = tag.end();
                }
            }
            append(line.substring(from));
        }

        private void append(String text) {
            if (!text.isBlank()) {
                paragraph.append(paragraph.isEmpty() ? "" : " ").append(text);
            }
        }

        void end() {
            if (!paragraph.isEmpty()) {
                pieces.add(paragraph.toString());
                paragraph.setLength(0);
            }
        }

        String joined() {
            return pieces.stream()
                    .flatMap(CommentText.BREAK::splitAsStream)
                    .map(String::strip)
                    .filter(piece -> !piece.isEmpty())
                    .collect(Collectors.joining("<br>"));
        }
    }
}
