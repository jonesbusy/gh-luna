package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import dev.tamboui.widgets.syntax.TokenType;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A comment body laid out for the terminal: the basic Markdown GitHub comments use, turned into plain lines wrapped to a
 * width. Headings, lists, quotes and fenced code keep their shape; links read as their text and address; HTML comments,
 * which bots use to hide metadata, are dropped. Fenced code in a language the highlighter knows carries its tokens, and a
 * {@code diff} block its added and removed lines, for the view to colour. GitHub's alerts ({@code > [!NOTE]} and the like) read as a labelled block
 * behind a heavy bar, so they stand apart from a quote without colour. Nothing of the visible text is lost: a word or a
 * code line wider than the width is split, never cut.
 */
public final class CommentText {

    /** How a row is shown: the view picks a style for each kind. */
    public enum Kind {
        TEXT,
        HEADING,
        CODE,
        QUOTE,
        /** The first row of an alert: its bar and its label. */
        ALERT_TITLE,
        /** A row inside an alert, behind its bar. */
        ALERT
    }

    /** GitHub's five alerts, each with the label it shows. */
    public enum Alert {
        NOTE("Note"),
        TIP("Tip"),
        IMPORTANT("Important"),
        WARNING("Warning"),
        CAUTION("Caution");

        private final String label;

        Alert(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /** The bar in front of every row of an alert, heavier than a quote's. */
    public static final String ALERT_BAR = "┃ ";

    /** What a piece of a code row is: a token of its language, or a line of a diff. */
    public enum Tone {
        PLAIN,
        KEYWORD,
        COMMENT,
        STRING,
        NUMBER,
        TYPE,
        ANNOTATION,
        FUNCTION,
        /** A diff's line that starts with {@code +}. */
        ADDED,
        /** A diff's line that starts with {@code -}. */
        REMOVED,
        /** A diff's {@code @@} line. */
        HUNK,
        /** A diff's file lines: {@code diff --git}, {@code index}, {@code ---} and {@code +++}. */
        META
    }

    /** The next {@code length} characters of a row, in one tone. */
    public record Run(int length, Tone tone) {}

    /**
     * @param alert which alert the row belongs to, for an {@link Kind#ALERT_TITLE} or {@link Kind#ALERT} row
     * @param runs the tones of a code row from its start, none when the whole row reads in its kind's style
     */
    public record Row(String text, Kind kind, Optional<Alert> alert, List<Run> runs) {

        public Row(String text, Kind kind) {
            this(text, kind, Optional.empty(), List.of());
        }

        public Row(String text, Kind kind, Optional<Alert> alert) {
            this(text, kind, alert, List.of());
        }
    }

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern FENCE = Pattern.compile("^\\s*(`{3,}|~{3,})(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\s*)(\\d+[.)])\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])]\\s+(.*)$");
    private static final String[] BULLETS = {"• ", "◦ ", "▪ "};
    private static final Pattern RULE = Pattern.compile("^\\s*([-*_])(\\s*\\1){2,}\\s*$");
    private static final Pattern IMAGE = Pattern.compile("!\\[([^]]*)]\\(([^)\\s]+)[^)]*\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^]]+)]\\(([^)\\s]+)[^)]*\\)");
    private static final Pattern ALERT =
            Pattern.compile("^>\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern EMPHASIS = Pattern.compile("(\\*\\*|__|~~)(\\S(?:.*?\\S)?)\\1");

    private CommentText() {}

    /** The texts laid out lately, by text and width: each key press draws the screen again, a text has not changed. */
    private record Laid(String body, int width) {}

    private static final int LAID_TEXTS = 256;

    private static final int LAID_CHARS = 4_000_000;

    private static final Map<Laid, List<Row>> LAID = new LinkedHashMap<>(64, 0.75f, true);

    private static int laidChars;

    public static List<Row> layout(String body, int width) {
        Laid key = new Laid(body == null ? "" : body, width);
        synchronized (LAID) {
            List<Row> cached = LAID.get(key);
            if (cached != null) {
                return cached;
            }
        }
        List<Row> rows = List.copyOf(laidOut(key.body(), width));
        synchronized (LAID) {
            if (LAID.put(key, rows) == null) {
                laidChars += key.body().length();
            }
            Iterator<Laid> eldest = LAID.keySet().iterator();
            while ((LAID.size() > LAID_TEXTS || laidChars > LAID_CHARS) && LAID.size() > 1) {
                laidChars -= eldest.next().body().length();
                eldest.remove();
            }
        }
        return rows;
    }

    private static List<Row> laidOut(String body, int width) {
        int room = Math.max(4, width);
        List<Row> rows = new ArrayList<>();
        String text = HTML_COMMENT.matcher(body == null ? "" : body).replaceAll("");
        Optional<String> fence = Optional.empty();
        String info = "";
        int fenceIndent = 0;
        List<String> code = new ArrayList<>();
        Optional<Alert> alert = Optional.empty();
        boolean alertCode = false;
        // The hang of the list item above, so a line indented under it, or right after it, stays inside it
        Optional<String> hang = Optional.empty();
        boolean blank = false;
        for (String raw : text.replace("\r", "").split("\n", -1)) {
            String line = raw.replace("\t", "    ");
            if (fence.isPresent()) {
                if (closes(line, fence.get())) {
                    code(code, info, room, rows);
                    code.clear();
                    fence = Optional.empty();
                } else {
                    int strip = 0;
                    while (strip < fenceIndent && strip < line.length() && line.charAt(strip) == ' ') {
                        strip++;
                    }
                    code.add(line.substring(strip));
                }
                continue;
            }
            Matcher opened = ALERT.matcher(line.strip());
            if (opened.matches()) {
                alert = Optional.of(Alert.valueOf(opened.group(1).toUpperCase(Locale.ROOT)));
                alertCode = false;
                hang = Optional.empty();
                rows.add(new Row(ALERT_BAR + alert.get().label(), Kind.ALERT_TITLE, alert));
                continue;
            }
            if (alert.isPresent()) {
                if (line.stripLeading().startsWith(">")) {
                    String inside = line.stripLeading().substring(1);
                    inside = inside.startsWith(" ") ? inside.substring(1) : inside;
                    Optional<Alert> current = alert;
                    if (inside.strip().startsWith("```") || inside.strip().startsWith("~~~")) {
                        alertCode = !alertCode;
                    } else if (alertCode) {
                        split(ALERT_BAR + "  " + inside, room)
                                .forEach(part -> rows.add(new Row(part, Kind.ALERT, current)));
                    } else if (inside.isBlank()) {
                        rows.add(new Row(ALERT_BAR.strip(), Kind.ALERT, current));
                    } else {
                        block(inside, ALERT_BAR, room).forEach(part -> rows.add(new Row(part, Kind.ALERT, current)));
                    }
                    continue;
                }
                alert = Optional.empty();
            }
            Matcher matcher = FENCE.matcher(line);
            if (matcher.matches()
                    && !(matcher.group(1).startsWith("`") && matcher.group(2).contains("`"))) {
                fence = Optional.of(matcher.group(1));
                info = matcher.group(2);
                fenceIndent = line.length() - line.stripLeading().length();
                if (!line.startsWith(" ")) {
                    hang = Optional.empty();
                }
                continue;
            }
            if (line.isBlank()) {
                if (!rows.isEmpty() && !rows.getLast().text().isEmpty()) {
                    rows.add(new Row("", Kind.TEXT));
                }
                blank = true;
                continue;
            }
            boolean under = hang.isPresent() && (!blank || line.startsWith("  "));
            blank = false;
            Optional<Item> item;
            if ((matcher = HEADING.matcher(line.strip())).matches()) {
                hang = Optional.empty();
                wrap(inline(matcher.group(1)), "", "", room).forEach(part -> rows.add(new Row(part, Kind.HEADING)));
            } else if (RULE.matcher(line).matches()) {
                hang = Optional.empty();
                rows.add(new Row("─".repeat(Math.min(room, 40)), Kind.TEXT));
            } else if (line.stripLeading().startsWith(">")) {
                hang = Optional.empty();
                String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
                wrap(inline(quoted), "│ ", "│ ", room).forEach(part -> rows.add(new Row(part, Kind.QUOTE)));
            } else if ((item = item(line)).isPresent()) {
                hang = Optional.of(item.get().rest());
                wrap(inline(item.get().text()), item.get().first(), item.get().rest(), room)
                        .forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            } else if (under) {
                wrap(inline(line.strip()), hang.get(), hang.get(), room)
                        .forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            } else {
                hang = Optional.empty();
                wrap(inline(line.strip()), "", "", room).forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            }
        }
        if (fence.isPresent()) {
            // An unclosed fence runs to the end of the text, as on GitHub
            code(code, info, room, rows);
        }
        while (!rows.isEmpty() && rows.getLast().text().isEmpty()) {
            rows.removeLast();
        }
        if (rows.isEmpty()) {
            rows.add(new Row("(no text)", Kind.TEXT));
        }
        return List.copyOf(rows);
    }

    /**
     * One line of text inside an alert, behind {@code bar}: a heading, a rule, a list item or a paragraph line, wrapped
     * so the bar starts every row.
     */
    private static List<String> block(String line, String bar, int room) {
        Matcher matcher;
        if ((matcher = HEADING.matcher(line.strip())).matches()) {
            return wrap(inline(matcher.group(1)), bar, bar, room);
        }
        if (RULE.matcher(line).matches()) {
            return List.of(bar + "─".repeat(Math.max(1, Math.min(room, 40) - CharWidth.of(bar))));
        }
        Optional<Item> item = item(line);
        if (item.isPresent()) {
            return wrap(
                    inline(item.get().text()),
                    bar + item.get().first(),
                    bar + item.get().rest(),
                    room);
        }
        if (line.stripLeading().startsWith(">")) {
            String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
            return wrap(inline(quoted), bar + "│ ", bar + "│ ", room);
        }
        return wrap(inline(line.strip()), bar, bar, room);
    }

    /**
     * A list item: its mark ({@code •}, {@code ◦} or {@code ▪} by depth, or its number), then a box for a task.
     *
     * @param first what starts its first row
     * @param rest what starts the rows it wraps onto, so they hang under its text
     */
    private record Item(String first, String rest, String text) {}

    private static Optional<Item> item(String line) {
        Matcher matcher;
        String indent;
        String mark;
        String item;
        if ((matcher = BULLET.matcher(line)).matches()) {
            indent = nested(matcher.group(1));
            mark = BULLETS[Math.min(BULLETS.length - 1, indent.length() / 2)];
            item = matcher.group(2);
        } else if ((matcher = NUMBERED.matcher(line)).matches()) {
            indent = nested(matcher.group(1));
            mark = matcher.group(2) + " ";
            item = matcher.group(3);
        } else {
            return Optional.empty();
        }
        String rest = indent + " ".repeat(mark.length());
        Matcher task = TASK.matcher(item);
        if (task.matches()) {
            mark += task.group(1).isBlank() ? "☐ " : "☑ ";
            item = task.group(2);
        }
        return Optional.of(new Item(indent + mark, rest, item));
    }

    /** Whether {@code line} closes a fence opened by {@code fence}: the same mark, at least as long, and nothing after. */
    private static boolean closes(String line, String fence) {
        String stripped = line.strip();
        int length = 0;
        while (length < stripped.length() && stripped.charAt(length) == fence.charAt(0)) {
            length++;
        }
        return length >= fence.length() && stripped.substring(length).isBlank();
    }

    /**
     * The rows of a fenced code block, each line split rather than wrapped. A line keeps the tones of its language's
     * tokens, or of a diff's lines, on every row it is split across.
     */
    private static void code(List<String> lines, String info, int room, List<Row> rows) {
        String word = info.strip().split("\\s+", -1)[0].toLowerCase(Locale.ROOT);
        boolean diff = word.equals("diff") || word.equals("patch");
        Optional<List<List<CodeView.Token>>> tokens = diff || lines.isEmpty()
                ? Optional.empty()
                : CodeView.fenceLanguage(info).flatMap(language -> CodeView.tokens(String.join("\n", lines), language));
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.isEmpty()) {
                rows.add(new Row(" ", Kind.CODE));
                continue;
            }
            List<Run> runs = new ArrayList<>();
            if (diff) {
                runs.add(new Run(2, Tone.PLAIN));
                runs.add(new Run(line.length(), diffTone(line)));
            } else if (tokens.isPresent()) {
                runs.add(new Run(2, Tone.PLAIN));
                runs.addAll(runs(tokens.get().get(index), line));
            }
            int from = 0;
            for (String part : split("  " + line, room)) {
                rows.add(new Row(part, Kind.CODE, Optional.empty(), slice(runs, from, part.length())));
                from += part.length();
            }
        }
    }

    private static Tone diffTone(String line) {
        if (line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff ") || line.startsWith("index ")) {
            return Tone.META;
        }
        if (line.startsWith("@@")) {
            return Tone.HUNK;
        }
        return switch (line.charAt(0)) {
            case '+' -> Tone.ADDED;
            case '-' -> Tone.REMOVED;
            default -> Tone.PLAIN;
        };
    }

    /** The tones of a highlighted line; none when its tokens do not spell the line, so nothing is coloured amiss. */
    private static List<Run> runs(List<CodeView.Token> tokens, String line) {
        List<Run> runs = new ArrayList<>();
        StringBuilder spelled = new StringBuilder();
        for (CodeView.Token token : tokens) {
            spelled.append(token.text());
            Tone tone = tone(token.type());
            if (!runs.isEmpty() && runs.getLast().tone() == tone) {
                runs.set(
                        runs.size() - 1,
                        new Run(runs.getLast().length() + token.text().length(), tone));
            } else if (!token.text().isEmpty()) {
                runs.add(new Run(token.text().length(), tone));
            }
        }
        if (!spelled.toString().equals(line)) {
            return List.of(new Run(line.length(), Tone.PLAIN));
        }
        return runs;
    }

    private static Tone tone(TokenType type) {
        return switch (type) {
            case KEYWORD -> Tone.KEYWORD;
            case COMMENT -> Tone.COMMENT;
            case STRING -> Tone.STRING;
            case NUMBER, CONSTANT -> Tone.NUMBER;
            case TYPE -> Tone.TYPE;
            case ANNOTATION, ATTRIBUTE -> Tone.ANNOTATION;
            case FUNCTION, TAG -> Tone.FUNCTION;
            case PLAIN, OPERATOR, PUNCTUATION -> Tone.PLAIN;
        };
    }

    /** The runs that cover characters {@code from} to {@code from + length} of a line. */
    static List<Run> slice(List<Run> runs, int from, int length) {
        List<Run> sliced = new ArrayList<>();
        int start = 0;
        for (Run run : runs) {
            int end = start + run.length();
            int left = Math.max(start, from);
            int right = Math.min(end, from + length);
            if (right > left) {
                sliced.add(new Run(right - left, run.tone()));
            }
            start = end;
        }
        return List.copyOf(sliced);
    }

    /** Links and images read as their text then their address; emphasis and code marks go. */
    static String inline(String text) {
        String result = IMAGE.matcher(text).replaceAll(match -> Matcher.quoteReplacement(label(match, "image")));
        result = LINK.matcher(result).replaceAll(match -> Matcher.quoteReplacement(label(match, "")));
        result = EMPHASIS.matcher(result).replaceAll("$2");
        return result.replace("`", "");
    }

    private static String label(MatchResult match, String fallback) {
        String name = match.group(1).isBlank() ? fallback : match.group(1);
        String url = match.group(2);
        return name.isEmpty() || name.equals(url) ? url : name + " (" + url + ")";
    }

    private static String nested(String spaces) {
        return "  ".repeat(Math.min(4, spaces.length() / 2));
    }

    /**
     * Word wrap to {@code width} display columns. The first row starts with {@code first}, the next ones with
     * {@code rest}, so list items hang under their bullet. A word longer than a row is split across rows.
     */
    static List<String> wrap(String text, String first, String rest, int width) {
        List<String> rows = new ArrayList<>();
        StringBuilder current = new StringBuilder(first);
        int used = CharWidth.of(first);
        boolean empty = true;
        for (String word : text.strip().split("\\s+")) {
            if (word.isEmpty()) {
                continue;
            }
            int wordWidth = CharWidth.of(word);
            if (!empty && used + 1 + wordWidth > width) {
                rows.add(current.toString());
                current = new StringBuilder(rest);
                used = CharWidth.of(rest);
                empty = true;
            }
            if (!empty) {
                current.append(' ');
                used++;
            }
            while (used + wordWidth > width && width - used > 0) {
                String head = take(word, width - used);
                if (head.isEmpty()) {
                    break;
                }
                current.append(head);
                rows.add(current.toString());
                current = new StringBuilder(rest);
                used = CharWidth.of(rest);
                word = word.substring(head.length());
                wordWidth = CharWidth.of(word);
            }
            current.append(word);
            used += wordWidth;
            if (!word.isEmpty()) {
                empty = false;
            }
        }
        if (!empty || rows.isEmpty()) {
            rows.add(current.toString().stripTrailing());
        }
        return rows;
    }

    /** Splits a line that must keep its spaces, such as code, into rows of at most {@code width} columns. */
    static List<String> split(String line, int width) {
        List<String> rows = new ArrayList<>();
        String rest = line;
        while (CharWidth.of(rest) > width) {
            String head = take(rest, width);
            if (head.isEmpty()) {
                break;
            }
            rows.add(head);
            rest = rest.substring(head.length());
        }
        rows.add(rest);
        return rows;
    }

    /** The longest prefix of {@code text} that fits in {@code width} columns, without splitting a code point. */
    private static String take(String text, int width) {
        int used = 0;
        int index = 0;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            int next = index + Character.charCount(codePoint);
            int cw = CharWidth.of(text.substring(index, next));
            if (used + cw > width) {
                break;
            }
            used += cw;
            index = next;
        }
        return text.substring(0, index);
    }
}
