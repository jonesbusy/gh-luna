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
 * {@code <ol>} and {@code <li>} read as the Markdown lists they stand for ({@link #lists}).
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
            Pattern.compile("<(/?)(p|div|h[1-6])(?![\\w-])([^>]*)>", Pattern.CASE_INSENSITIVE);

    /** A tag {@link #split} puts on a line of its own: a block's, or a list's or a list item's. */
    private static final Pattern SPLIT =
            Pattern.compile("<(/?)(p|div|h[1-6]|ul|ol|li)(?![\\w-])([^>]*)>", Pattern.CASE_INSENSITIVE);

    /** A line that is one tag of a list or of a list item. */
    private static final Pattern LIST_TAG =
            Pattern.compile("<(/?)(ul|ol|li)(?![\\w-])([^>]*)>", Pattern.CASE_INSENSITIVE);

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
        Optional<String> fence = Optional.empty();
        for (String line : lines) {
            if (fence.isPresent()) {
                fence = closes(line, fence.get()) ? Optional.empty() : fence;
                out.add(line);
                continue;
            }
            Matcher opened = FENCE.matcher(line);
            if (opened.matches()
                    && !(opened.group(1).startsWith("`") && opened.group(2).contains("`"))) {
                fence = Optional.of(opened.group(1));
                out.add(line);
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

    /** One list open: whether it is numbered, the number of its next item, and the hang of its item open. */
    private static final class OpenList {
        private final boolean ordered;
        private int next;
        private String hang = "";

        OpenList(boolean ordered, int next) {
            this.ordered = ordered;
            this.next = next;
        }
    }

    /**
     * The lines {@link #split} gave, with the HTML lists outside fenced code written as Markdown ones: each item a
     * {@code -} or numbered line, two columns deeper per list it is nested in, the lines after its first hanging under
     * its text. A list stands apart from the text around it by a blank line, and the blank lines inside it go, as a
     * browser drops them.
     */
    static List<String> lists(List<String> lines) {
        List<String> out = new ArrayList<>(lines.size());
        List<OpenList> open = new ArrayList<>();
        Optional<String> fence = Optional.empty();
        // The mark of the item opened, until its first line of text
        Optional<String> mark = Optional.empty();
        for (String line : lines) {
            if (fence.isPresent()) {
                fence = closes(line, fence.get()) ? Optional.empty() : fence;
                out.add(line);
                continue;
            }
            Matcher opened = FENCE.matcher(line);
            if (opened.matches()
                    && !(opened.group(1).startsWith("`") && opened.group(2).contains("`"))) {
                fence = Optional.of(opened.group(1));
                out.add(line);
                continue;
            }
            Matcher tag = LIST_TAG.matcher(line.strip());
            if (!tag.matches()) {
                if (open.isEmpty()) {
                    out.add(line);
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
            if (name.equals("li")) {
                mark = Optional.empty();
                if (closing) {
                    continue;
                }
                if (open.isEmpty()) {
                    // An item outside a list reads as one of a list, never as its text alone
                    apart(out);
                    open.add(new OpenList(false, 1));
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
                mark = Optional.empty();
                if (open.isEmpty()) {
                    apart(out);
                }
                Matcher start = START.matcher(attributes);
                open.add(new OpenList(name.equals("ol"), start.find() ? Integer.parseInt(start.group(1)) : 1));
            } else {
                mark = Optional.empty();
                for (int index = open.size() - 1; index >= 0; index--) {
                    if (open.get(index).ordered == name.equals("ol")) {
                        open.subList(index, open.size()).clear();
                        if (open.isEmpty()) {
                            out.add("");
                        }
                        break;
                    }
                }
            }
        }
        return out;
    }

    /** Sets what comes next apart from the text above it by a blank line. */
    private static void apart(List<String> out) {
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
        Matcher matcher = SPLIT.matcher(text);
        while (matcher.find()) {
            long ticks = text.substring(0, matcher.start())
                    .chars()
                    .filter(c -> c == '`')
                    .count();
            if (ticks % 2 == 0) {
                return Optional.of(matcher);
            }
        }
        return Optional.empty();
    }

    private static boolean closes(String line, String fence) {
        String stripped = line.strip();
        int length = 0;
        while (length < stripped.length() && stripped.charAt(length) == fence.charAt(0)) {
            length++;
        }
        return length >= fence.length() && stripped.substring(length).isBlank();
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
            Matcher align = ALIGN.matcher(attributes);
            open.add(new Open(name, align.find() ? Optional.of(align(align.group(1))) : Optional.empty()));
        }
        return name.equals("p") ? Optional.of("") : Optional.empty();
    }

    private static Align align(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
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
            if (row.blank() || row.alert().isPresent() || row.kind() == CommentText.Kind.CODE) {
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
