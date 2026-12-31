package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The HTML blocks a README wraps its text in, as {@link CommentText} reads them: {@code <p>}, {@code <div>} and the
 * headings {@code <h1>} to {@code <h6>}, with their {@code align} attribute. The tags never show: a paragraph is set apart
 * by a blank row, a heading reads as a Markdown one, and the rows inside an {@code align="center"} or {@code "right"}
 * block are padded to the middle or the right of the width, which reads the same without colour. Its {@code <ul>},
 * {@code <ol>} and {@code <li>} read as the Markdown lists they stand for ({@link #lists}), and its {@code <pre>} blocks as
 * fenced code ({@link #pres}). The {@code <Actions>} and {@code <action>} Updatecli puts around what it changed read as a
 * {@code <div>} does, and the line breaks it writes as references as line breaks ({@link #breaks}). Its tables are read by {@link HtmlTables}.
 */
final class HtmlBlocks {

    /** Where the rows of a block go. */
    enum Align {
        LEFT,
        CENTER,
        RIGHT
    }

    /** A tag of a block GitHub keeps, opening or closing. */
    private static final Pattern TAG =
            Pattern.compile("<(/?)(p|div|h[1-6]|actions?)(?![\\w-])([^<>]{0,2000})>", Pattern.CASE_INSENSITIVE);

    /** A tag {@link #split} puts on a line of its own: a block's, or a list's or a list item's. */
    private static final Pattern SPLIT = Pattern.compile(
            "<(/?)(p|div|h[1-6]|actions?|ul|ol|li)(?![\\w-])([^<>]{0,2000})>", Pattern.CASE_INSENSITIVE);

    /** A line that is one tag of a list or of a list item. */
    private static final Pattern LIST_TAG =
            Pattern.compile("<(/?)(ul|ol|li)(?![\\w-])([^<>]{0,2000})>", Pattern.CASE_INSENSITIVE);

    private static final String XML_BREAK = "&#xA;";

    private static final Pattern XML_BREAKS = Pattern.compile(XML_BREAK);

    private static final Pattern PRE = Pattern.compile("<pre(?![\\w-])[^<>]{0,2000}>", Pattern.CASE_INSENSITIVE);

    private static final Pattern PRE_END = Pattern.compile("</pre\\s*>", Pattern.CASE_INSENSITIVE);

    private static final Pattern CODE_START =
            Pattern.compile("^\\s*<code(?![\\w-])[^<>]{0,2000}>", Pattern.CASE_INSENSITIVE);

    private static final Pattern CODE_CLOSE = Pattern.compile("</code\\s*>\\s*$", Pattern.CASE_INSENSITIVE);

    /** The start of a link's tag, perhaps cut by the end of its line. */
    private static final Pattern LINK_OPEN = Pattern.compile("<a(?=[\\s>]|$)", Pattern.CASE_INSENSITIVE);

    private static final Pattern LINK_CLOSE = Pattern.compile("</a\\s*>", Pattern.CASE_INSENSITIVE);

    /** The lines after a link's line looked at for its closing tag. */
    private static final int LINK_LINES = 5;

    private static final Pattern HEADING = Pattern.compile("^#{1,6}(?:\\s.*)?$");

    private static final Pattern START =
            Pattern.compile("\\s(?:start|value)\\s*=\\s*[\"']?(-?\\d{1,9})(?!\\d)", Pattern.CASE_INSENSITIVE);

    private static final Pattern ALIGN =
            Pattern.compile("\\salign\\s*=\\s*[\"']?(left|center|right|justify)(?![\\w-])", Pattern.CASE_INSENSITIVE);

    private static final Pattern FENCE = Pattern.compile("^\\s*(`{3,}|~{3,})(.*)$");

    /** One block open: its tag's name and the alignment it sets, empty when it keeps the one around it. */
    private record Open(String name, Optional<Align> align) {}

    private final List<Open> open = new ArrayList<>();

    /**
     * The lines with every block or list tag outside fenced code and code spans on a line of its own, so a tag that opens a
     * block, the text inside it and the tag that closes it each come as one line.
     */
    static List<String> split(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        Fences fences = new Fences();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (fences.takes(line)) {
                out.add(line);
                continue;
            }
            if (MarkdownTable.starts(line, lines, index)) {
                // A table's line holds its cells: cut, it would be no table any more
                int end = index + MarkdownTable.length(lines, index);
                out.addAll(lines.subList(index, end));
                index = end - 1;
                continue;
            }
            // A quote's line stays whole, so its text stays behind its bar
            if (!line.contains("<") || line.stripLeading().startsWith(">")) {
                out.add(line);
                continue;
            }
            splitLine(line, out);
        }
        return out;
    }

    /** The lines of a text as {@link CommentText} reads them: {@link #breaks}, {@link #pres}, {@link #links}, {@link HtmlTables}, {@link #split}, {@link #lists}. */
    static List<String> prepared(List<String> lines) {
        return lists(split(HtmlTables.markdown(links(pres(breaks(lines))))));
    }

    /**
     * The lines cut at each line break written as {@code &#xA;} outside code, as an XML writer such as Updatecli's
     * writes those of a text: the list of files it updated, or a whole changelog in a {@code <pre>}. One outside the
     * line's code spans tells such a writer, and all of them count then: a fence in the changelog looks like a code span
     * until the line is cut. A table's line and a quote's stay whole.
     */
    static List<String> breaks(List<String> lines) {
        if (lines.stream().noneMatch(line -> line.contains(XML_BREAK))) {
            return lines;
        }
        List<String> out = new ArrayList<>(lines.size());
        Fences fences = new Fences();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (fences.takes(line) || line.stripLeading().startsWith(">")) {
                out.add(line);
                continue;
            }
            if (MarkdownTable.starts(line, lines, index)) {
                int end = index + MarkdownTable.length(lines, index);
                out.addAll(lines.subList(index, end));
                index = end - 1;
                continue;
            }
            if (outsideCode(XML_BREAKS, line).isEmpty()) {
                out.add(line);
                continue;
            }
            out.addAll(List.of(line.replace("&#xD;", "").replace("&#x9;", "\t").split(XML_BREAK, -1)));
        }
        return out;
    }

    /** Which fenced code a line is in, line after line. */
    static final class Fences {

        private Optional<String> fence = Optional.empty();

        boolean inside() {
            return fence.isPresent();
        }

        /** Whether the line is fenced code: a fence, or a line between two. */
        boolean takes(String line) {
            if (fence.isPresent()) {
                if (CommentText.closes(line, fence.get())) {
                    fence = Optional.empty();
                }
                return true;
            }
            Matcher opened = FENCE.matcher(line);
            if (opened.matches()
                    && !(opened.group(1).startsWith("`") && opened.group(2).contains("`"))) {
                fence = Optional.of(opened.group(1));
                return true;
            }
            return false;
        }
    }

    /**
     * The lines with each {@code <pre>} block outside fenced code and code spans written as fenced code, as GitHub
     * shows it: its tags and a {@code <code>} right inside it gone, the tags in it dropped, its references decoded, its
     * indentation and blank lines kept, behind a fence longer than any run of backticks it holds. One never closed runs
     * to the end of the text, as an unclosed fence does.
     */
    static List<String> pres(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        Fences fences = new Fences();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (fences.takes(line) || line.stripLeading().startsWith(">")) {
                out.add(line);
                continue;
            }
            if (MarkdownTable.starts(line, lines, index)) {
                int end = index + MarkdownTable.length(lines, index);
                out.addAll(lines.subList(index, end));
                index = end - 1;
                continue;
            }
            boolean cut = false;
            while (true) {
                Optional<Matcher> pre = outsideCode(PRE, line);
                if (pre.isEmpty()) {
                    if (!cut || !line.isBlank()) {
                        out.add(line);
                    }
                    break;
                }
                String before = line.substring(0, pre.get().start());
                if (!before.isBlank()) {
                    out.add(before);
                }
                StringBuilder content = new StringBuilder();
                String rest = line.substring(pre.get().end());
                String after = "";
                while (true) {
                    Matcher close = PRE_END.matcher(rest);
                    if (close.find()) {
                        content.append(rest, 0, close.start());
                        after = rest.substring(close.end());
                        break;
                    }
                    content.append(rest);
                    if (++index >= lines.size()) {
                        break;
                    }
                    content.append('\n');
                    rest = lines.get(index);
                }
                fenced(content.toString(), out);
                if (after.isBlank()) {
                    break;
                }
                line = after;
                cut = true;
            }
        }
        return out;
    }

    /** The text of a {@code <pre>} block as fenced code. */
    private static void fenced(String content, List<String> out) {
        String text = CODE_START.matcher(content).replaceFirst("");
        text = CODE_CLOSE.matcher(text).replaceFirst("");
        // As in a browser, the line break right after the tag starts no line
        if (text.startsWith("\n")) {
            text = text.substring(1);
        }
        text = HtmlInline.decode(HtmlInline.untagged(text));
        List<String> code = new ArrayList<>(List.of(text.split("\n", -1)));
        if (code.size() > 1 && code.getLast().isBlank()) {
            code.removeLast();
        }
        if (code.stream().allMatch(String::isBlank)) {
            return;
        }
        int ticks = 0;
        int run = 0;
        for (int index = 0; index < text.length(); index++) {
            run = text.charAt(index) == '`' ? run + 1 : 0;
            ticks = Math.max(ticks, run);
        }
        String fence = "`".repeat(Math.max(3, ticks + 1));
        out.add(fence);
        out.addAll(code);
        out.add(fence);
    }

    /**
     * The lines with a link whose tag opens on one line and closes on one of the next few joined into one line, so its
     * text and its address read as one link. A {@code <br>} inside a link reads as a space, as a break would cut it in
     * two.
     */
    static List<String> links(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        Fences fences = new Fences();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (fences.takes(line) || line.stripLeading().startsWith(">")) {
                out.add(line);
                continue;
            }
            if (!opensLink(line)) {
                out.add(unbroken(line));
                continue;
            }
            int last = -1;
            for (int next = index + 1; next < lines.size() && next <= index + LINK_LINES; next++) {
                String candidate = lines.get(next);
                if (candidate.isBlank() || FENCE.matcher(candidate).matches()) {
                    break;
                }
                if (outsideCode(LINK_CLOSE, candidate).isPresent()) {
                    last = next;
                    break;
                }
            }
            if (last < 0) {
                out.add(unbroken(line));
                continue;
            }
            StringBuilder joined = new StringBuilder(line);
            for (int next = index + 1; next <= last; next++) {
                joined.append(' ').append(lines.get(next).strip());
            }
            out.add(unbroken(joined.toString()));
            index = last;
        }
        return out;
    }

    /** The line with each {@code <br>} between a link's tags read as a space. */
    private static String unbroken(String line) {
        if (!line.contains("<") || !CommentText.BREAK.matcher(line).find()) {
            return line;
        }
        StringBuilder out = new StringBuilder(line.length());
        Matcher open = LINK_OPEN.matcher(line);
        Matcher close = LINK_CLOSE.matcher(line);
        Ticks ticks = new Ticks(line);
        int from = 0;
        while (open.find(from) && close.find(open.end())) {
            boolean link = ticks.outside(open.start());
            int end = link ? close.end() : open.end();
            String text = line.substring(open.start(), end);
            out.append(line, from, open.start())
                    .append(link ? CommentText.BREAK.matcher(text).replaceAll(" ") : text);
            from = end;
        }
        return out.append(line, from, line.length()).toString();
    }

    /** Whether a link's tag opens on the line, outside its code spans, and does not close there. */
    private static boolean opensLink(String line) {
        if (!line.contains("<")) {
            return false;
        }
        int open = last(LINK_OPEN, line);
        return open >= 0 && open > last(LINK_CLOSE, line);
    }

    /** Where the last match of a pattern outside the line's code spans starts, or -1. */
    private static int last(Pattern pattern, String line) {
        Matcher matcher = pattern.matcher(line);
        Ticks ticks = new Ticks(line);
        int last = -1;
        while (matcher.find()) {
            if (ticks.outside(matcher.start())) {
                last = matcher.start();
            }
        }
        return last;
    }

    /** One list open: whether it is numbered, whether its closing tag comes, its next number and its item's hang. */
    private static final class OpenList {
        private final boolean ordered;
        private final int id;
        private final boolean closed;
        private int next;
        private String hang = "";

        OpenList(boolean ordered, int id, boolean closed, int next) {
            this.ordered = ordered;
            this.id = id;
            this.closed = closed;
            this.next = next;
        }
    }

    /**
     * Which {@code <ul>} and {@code <ol>} tags pair, in the order they come: a closing tag closes the nearest list of
     * its kind left open, and the lists opened inside that one with it.
     *
     * @param closed for each opening tag, whether a closing tag pairs with it
     * @param targets for each closing tag, the opening tag it pairs with, or -1
     */
    private record Pairing(List<Boolean> closed, List<Integer> targets) {

        static Pairing of(List<String> lines) {
            List<Boolean> closed = new ArrayList<>();
            List<Integer> targets = new ArrayList<>();
            List<int[]> open = new ArrayList<>();
            Fences fences = new Fences();
            for (String line : lines) {
                if (fences.takes(line)) {
                    continue;
                }
                Matcher tag = LIST_TAG.matcher(line.strip());
                if (!tag.matches() || tag.group(2).equalsIgnoreCase("li")) {
                    continue;
                }
                int ordered = tag.group(2).equalsIgnoreCase("ol") ? 1 : 0;
                if (tag.group(1).isEmpty()) {
                    open.add(new int[] {ordered, closed.size()});
                    closed.add(false);
                    continue;
                }
                int target = -1;
                for (int index = open.size() - 1; index >= 0; index--) {
                    if (open.get(index)[0] == ordered) {
                        target = open.get(index)[1];
                        closed.set(target, true);
                        open.subList(index, open.size()).clear();
                        break;
                    }
                }
                targets.add(target);
            }
            return new Pairing(closed, targets);
        }
    }

    /**
     * The lines {@link #split} gave, with the HTML lists outside fenced code written as Markdown ones: each item a
     * {@code -} or numbered line, two columns deeper per list it is nested in, the lines after its first hanging under
     * its text, fenced code in an item indented under it. A list stands apart from the text around it by a blank line,
     * and the blank lines inside it go, as a browser drops them.
     *
     * <p>A list whose closing tag never comes (an item outside any list is one) ends, with every list inside it, at a
     * heading, Markdown or HTML, or at a blank line whose next line is neither indented nor a list's tag: the text after
     * it then reads as text, its blank lines kept.
     */
    static List<String> lists(List<String> lines) {
        Pairing pairing = Pairing.of(lines);
        int opened = 0;
        int closedTags = 0;
        List<String> out = new ArrayList<>(lines.size());
        List<OpenList> open = new ArrayList<>();
        Fences fences = new Fences();
        String fenceHang = "";
        // The mark of the item opened, until its first line of text
        Optional<String> mark = Optional.empty();
        // Whether a list just closed: the HTML indentation of the text after it would put it under the last item
        boolean left = false;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            boolean inFence = fences.inside();
            if (fences.takes(line)) {
                if (!inFence) {
                    fenceHang = open.isEmpty() ? "" : open.getLast().hang;
                    if (mark.isPresent()) {
                        // An item that starts with code shows its mark alone above it
                        out.add(mark.get());
                        mark = Optional.empty();
                    }
                }
                out.add(fenceHang + line);
                continue;
            }
            if (!open.isEmpty() && MarkdownTable.starts(line, lines, index)) {
                if (mark.isPresent()) {
                    // Its mark in front would make another cell of it
                    out.add(mark.get());
                    mark = Optional.empty();
                }
                int end = index + MarkdownTable.length(lines, index);
                out.addAll(lines.subList(index, end));
                out.add("");
                index = end - 1;
                continue;
            }
            Matcher tag = LIST_TAG.matcher(line.strip());
            if (!tag.matches()) {
                if (!open.isEmpty() && ends(lines, index) && endUnclosed(open, out)) {
                    mark = Optional.empty();
                }
                if (open.isEmpty()) {
                    out.add(left ? line.stripLeading() : line);
                    left &= line.isBlank() || TAG.matcher(line.strip()).matches();
                } else if (!line.isBlank()) {
                    String text = line.strip();
                    boolean block = TAG.matcher(text).matches();
                    if (mark.isPresent() && !block) {
                        out.add(mark.get() + text);
                        mark = Optional.empty();
                    } else {
                        out.add(open.getLast().hang + text);
                    }
                }
                continue;
            }
            boolean closing = !tag.group(1).isEmpty();
            String name = tag.group(2).toLowerCase(Locale.ROOT);
            String attributes = tag.group(3);
            mark = Optional.empty();
            if (name.equals("li")) {
                if (closing) {
                    continue;
                }
                if (open.isEmpty()) {
                    // An item outside a list reads as one of a list, never as its text alone
                    apart(out);
                    open.add(new OpenList(false, -1, false, 1));
                }
                OpenList list = open.getLast();
                String indent = "  ".repeat(open.size() - 1);
                Matcher value = START.matcher(attributes);
                if (value.find()) {
                    list.next = Integer.parseInt(value.group(1));
                }
                String shown = list.ordered ? list.next++ + ". " : "- ";
                list.hang = indent + " ".repeat(shown.length());
                mark = Optional.of(indent + shown);
            } else if (!closing) {
                if (open.isEmpty()) {
                    apart(out);
                }
                Matcher start = START.matcher(attributes);
                int id = opened++;
                open.add(new OpenList(
                        name.equals("ol"),
                        id,
                        pairing.closed().get(id),
                        start.find() ? Integer.parseInt(start.group(1)) : 1));
            } else {
                int target = pairing.targets().get(closedTags++);
                for (int at = open.size() - 1; at >= 0; at--) {
                    if (open.get(at).id == target) {
                        open.subList(at, open.size()).clear();
                        if (open.isEmpty()) {
                            left = true;
                            out.add("");
                        }
                        break;
                    }
                }
            }
        }
        return out;
    }

    /** Whether the line ends the lists open whose closing tag never comes: a heading, or a blank line before text. */
    private static boolean ends(List<String> lines, int index) {
        String line = lines.get(index);
        if (HEADING.matcher(line).matches()) {
            return true;
        }
        Matcher block = TAG.matcher(line.strip());
        if (block.matches()
                && block.group(1).isEmpty()
                && block.group(2).toLowerCase(Locale.ROOT).startsWith("h")) {
            return true;
        }
        if (!line.isBlank()) {
            return false;
        }
        for (int next = index + 1; next < lines.size(); next++) {
            String after = lines.get(next);
            if (!after.isBlank()) {
                return !Character.isWhitespace(after.charAt(0))
                        && !LIST_TAG.matcher(after.strip()).matches();
            }
        }
        return false;
    }

    /** Closes the outermost list open whose closing tag never comes, with the lists inside it; whether one was. */
    private static boolean endUnclosed(List<OpenList> open, List<String> out) {
        for (int index = 0; index < open.size(); index++) {
            if (!open.get(index).closed) {
                open.subList(index, open.size()).clear();
                if (open.isEmpty()) {
                    out.add("");
                }
                return true;
            }
        }
        return false;
    }

    /** Sets what comes next apart from the text above it by a blank line. */
    static void apart(List<String> out) {
        if (!out.isEmpty() && !out.getLast().isBlank()) {
            out.add("");
        }
    }

    private static void splitLine(String line, List<String> out) {
        String rest = line;
        boolean cut = false;
        while (true) {
            Optional<Matcher> tag = tag(rest);
            if (tag.isEmpty()) {
                if (!cut || !rest.isBlank()) {
                    out.add(rest);
                }
                return;
            }
            String before = rest.substring(0, tag.get().start());
            if (!before.isBlank()) {
                out.add(before);
            }
            out.add(tag.get().group());
            rest = rest.substring(tag.get().end());
            cut = true;
        }
    }

    /** The first block tag of a text outside its code spans. */
    private static Optional<Matcher> tag(String text) {
        return outsideCode(SPLIT, text);
    }

    /** The first match of a pattern in a text outside its code spans. */
    static Optional<Matcher> outsideCode(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        Ticks ticks = new Ticks(text);
        while (matcher.find()) {
            if (ticks.outside(matcher.start())) {
                return Optional.of(matcher);
            }
        }
        return Optional.empty();
    }

    /** The code spans of a text, asked about places that only move forward, so a line full of tags stays linear. */
    static final class Ticks {

        private final List<int[]> spans = new ArrayList<>();
        private int span;

        Ticks(String text) {
            int at = text.indexOf('`');
            while (at >= 0 && at < text.length()) {
                int run = at;
                while (run < text.length() && text.charAt(run) == '`') {
                    run++;
                }
                String ticks = text.substring(at, run);
                int close = CommentText.closingTicks(text, ticks, run);
                if (close < 0) {
                    at = text.indexOf('`', run);
                } else {
                    spans.add(new int[] {at, close + ticks.length()});
                    at = text.indexOf('`', close + ticks.length());
                }
            }
        }

        /** Whether a place, no earlier than the one asked before, is outside the text's code spans. */
        boolean outside(int at) {
            while (span < spans.size() && spans.get(span)[1] <= at) {
                span++;
            }
            return span >= spans.size() || at < spans.get(span)[0];
        }
    }

    /**
     * Takes a line that is one block tag, opening or closing its block; what the line reads as: a blank line for a
     * paragraph's tag, which sets it apart, or empty when it shows nothing. A line that is no tag reads as it is.
     */
    Optional<String> read(String line) {
        Matcher matcher = TAG.matcher(line.strip());
        if (!matcher.matches()) {
            return Optional.of(line);
        }
        boolean closing = !matcher.group(1).isEmpty();
        String name = matcher.group(2).toLowerCase(Locale.ROOT);
        String attributes = matcher.group(3);
        if (closing) {
            for (int index = open.size() - 1; index >= 0; index--) {
                if (open.get(index).name().equals(name)) {
                    open.subList(index, open.size()).clear();
                    break;
                }
            }
        } else if (!attributes.strip().endsWith("/")) {
            // A paragraph cannot hold another: a new one closes the one open, as a browser does
            if (name.equals("p") && !open.isEmpty() && open.getLast().name().equals("p")) {
                open.removeLast();
            }
            open.add(new Open(name, alignment(attributes).map(HtmlBlocks::align)));
        }
        return name.equals("p") ? Optional.of("") : Optional.empty();
    }

    /** The {@code align} attribute among a tag's, in lower case. */
    static Optional<String> alignment(String attributes) {
        Matcher align = ALIGN.matcher(attributes);
        return align.find() ? Optional.of(align.group(1).toLowerCase(Locale.ROOT)) : Optional.empty();
    }

    /** Whether the line is one tag of a paragraph, a division, a heading or an Updatecli action. */
    static boolean block(String line) {
        return TAG.matcher(line.strip()).matches();
    }

    private static Align align(String value) {
        return switch (value) {
            case "center" -> Align.CENTER;
            case "right" -> Align.RIGHT;
            default -> Align.LEFT;
        };
    }

    /** The line as it reads inside the blocks open: a Markdown heading inside an HTML one. */
    String inside(String line) {
        for (int index = open.size() - 1; index >= 0; index--) {
            String name = open.get(index).name();
            if (name.startsWith("h") && !line.isBlank()) {
                return "#".repeat(name.charAt(1) - '0') + " " + line.strip();
            }
        }
        return line;
    }

    /** Where the rows of the blocks open now go: the alignment of the innermost block that sets one. */
    Align align() {
        for (int index = open.size() - 1; index >= 0; index--) {
            if (open.get(index).align().isPresent()) {
                return open.get(index).align().get();
            }
        }
        return Align.LEFT;
    }

    /**
     * Pads the rows from {@code from} on to the middle or the right of {@code room} columns, as the blocks open now
     * align them. Code and alerts keep their left edge, so their bars and indentation still line up.
     */
    void align(List<CommentText.Row> rows, int from, int room) {
        Align align = align();
        if (align == Align.LEFT) {
            return;
        }
        for (int index = from; index < rows.size(); index++) {
            CommentText.Row row = rows.get(index);
            if (row.blank()
                    || row.alert().isPresent()
                    || row.kind() == CommentText.Kind.CODE
                    || row.kind() == CommentText.Kind.CODE_LABEL) {
                continue;
            }
            int free = room - CharWidth.of(row.text());
            int pad = align == Align.CENTER ? free / 2 : free;
            if (pad > 0) {
                rows.set(index, row.behind(" ".repeat(pad)));
            }
        }
    }
}
