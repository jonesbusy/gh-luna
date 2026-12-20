package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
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
 * which bots use to hide metadata, are dropped. GitHub's alerts ({@code > [!NOTE]} and the like) read as a labelled block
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

    /** @param alert which alert the row belongs to, for an {@link Kind#ALERT_TITLE} or {@link Kind#ALERT} row */
    public record Row(String text, Kind kind, Optional<Alert> alert) {

        public Row(String text, Kind kind) {
            this(text, kind, Optional.empty());
        }
    }

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    private static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\s*)(\\d+[.)])\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])]\\s+(.*)$");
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
        boolean code = false;
        Optional<Alert> alert = Optional.empty();
        boolean alertCode = false;
        for (String raw : text.replace("\r", "").split("\n", -1)) {
            String line = raw.replace("\t", "    ");
            Matcher opened = ALERT.matcher(line.strip());
            if (!code && opened.matches()) {
                alert = Optional.of(Alert.valueOf(opened.group(1).toUpperCase(Locale.ROOT)));
                alertCode = false;
                rows.add(new Row(ALERT_BAR + alert.get().label(), Kind.ALERT_TITLE, alert));
                continue;
            }
            if (alert.isPresent()) {
                if (!code && line.stripLeading().startsWith(">")) {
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
            if (line.strip().startsWith("```") || line.strip().startsWith("~~~")) {
                code = !code;
                continue;
            }
            if (code) {
                split(line.isEmpty() ? " " : "  " + line, room).forEach(part -> rows.add(new Row(part, Kind.CODE)));
                continue;
            }
            if (line.isBlank()) {
                if (!rows.isEmpty() && !rows.getLast().text().isEmpty()) {
                    rows.add(new Row("", Kind.TEXT));
                }
                continue;
            }
            Matcher matcher;
            if ((matcher = HEADING.matcher(line.strip())).matches()) {
                wrap(inline(matcher.group(1)), "", "", room).forEach(part -> rows.add(new Row(part, Kind.HEADING)));
            } else if (RULE.matcher(line).matches()) {
                rows.add(new Row("─".repeat(Math.min(room, 40)), Kind.TEXT));
            } else if (line.stripLeading().startsWith(">")) {
                String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
                wrap(inline(quoted), "│ ", "│ ", room).forEach(part -> rows.add(new Row(part, Kind.QUOTE)));
            } else if ((matcher = BULLET.matcher(line)).matches()) {
                String indent = nested(matcher.group(1));
                String item = matcher.group(2);
                Matcher task = TASK.matcher(item);
                String mark = "• ";
                if (task.matches()) {
                    mark = task.group(1).isBlank() ? "☐ " : "☑ ";
                    item = task.group(2);
                }
                wrap(inline(item), indent + mark, indent + "  ", room)
                        .forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            } else if ((matcher = NUMBERED.matcher(line)).matches()) {
                String indent = nested(matcher.group(1));
                String number = matcher.group(2) + " ";
                wrap(inline(matcher.group(3)), indent + number, indent + " ".repeat(number.length()), room)
                        .forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            } else {
                wrap(inline(line.strip()), "", "", room).forEach(part -> rows.add(new Row(part, Kind.TEXT)));
            }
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
        if ((matcher = BULLET.matcher(line)).matches()) {
            String indent = bar + nested(matcher.group(1));
            String item = matcher.group(2);
            Matcher task = TASK.matcher(item);
            String mark = "• ";
            if (task.matches()) {
                mark = task.group(1).isBlank() ? "☐ " : "☑ ";
                item = task.group(2);
            }
            return wrap(inline(item), indent + mark, indent + "  ", room);
        }
        if ((matcher = NUMBERED.matcher(line)).matches()) {
            String indent = bar + nested(matcher.group(1));
            String number = matcher.group(2) + " ";
            return wrap(inline(matcher.group(3)), indent + number, indent + " ".repeat(number.length()), room);
        }
        if (line.stripLeading().startsWith(">")) {
            String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
            return wrap(inline(quoted), bar + "│ ", bar + "│ ", room);
        }
        return wrap(inline(line.strip()), bar, bar, room);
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
