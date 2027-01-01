package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import dev.tamboui.widgets.syntax.TokenType;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A comment body laid out for the terminal: the basic Markdown GitHub comments use, turned into plain lines wrapped to a
 * width. Headings, lists, quotes and fenced code keep their shape; links read as their text and address; HTML comments,
 * which bots use to hide metadata, are dropped. Fenced code in a language the highlighter knows carries its tokens, and a
 * {@code diff} block its added and removed lines, for the view to colour; the language a fence names shows above it.
 * Deleted text ({@code ~~}, {@code <del>}) loses its marks and carries them as struck runs. GitHub's
 * alerts ({@code > [!NOTE]} and the like) read as a labelled block
 * behind a heavy bar, so they stand apart from a quote without colour. Tables read as a grid ({@link MarkdownTable}), HTML ones too ({@link HtmlTables}).
 * A README's {@code <p>}, {@code <div>} and HTML headings read without their tags, aligned as their {@code align}
 * attribute says, its HTML lists and {@code <pre>} blocks read as Markdown lists and fenced code ({@link HtmlBlocks}),
 * and its inline HTML and character references as the Markdown they stand for ({@link HtmlInline}). Nothing of the visible text is lost: a word or a code line wider than the width
 * is split, never cut.
 */
public final class CommentText {

    /** How a row is shown: the view picks a style for each kind. */
    public enum Kind {
        TEXT,
        HEADING,
        CODE,
        /** The language of the fenced code under it, behind its {@link #FENCE_LABEL}. */
        CODE_LABEL,
        QUOTE,
        /** The first row of an alert: its bar and its label. */
        ALERT_TITLE,
        /** A row inside an alert, behind its bar. */
        ALERT,
        /** The summary of a {@code <details>} block, behind its {@link #DISCLOSURE}. */
        SUMMARY,
        /** A row of a table's header, its cells set apart from the body's. */
        TABLE_HEAD,
        /** A row of a table's body, or one of its borders. */
        TABLE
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

    /** What starts the summary of a {@code <details>} block, open since a terminal cannot fold it. */
    public static final String DISCLOSURE = "▾ ";

    /** What starts the row that names a fence's language, so it reads apart from the code without colour. */
    public static final String FENCE_LABEL = "  ─ ";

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
        META,
        /** The text of a link to a GitHub page. */
        LINK,
        MENTION,
        /** A badge's label. */
        BADGE,
        /** A badge's value, when it is no status. */
        BADGE_VALUE,
        /** A GitHub Actions badge whose workflow passed. */
        BADGE_PASSING,
        /** A GitHub Actions badge whose workflow failed. */
        BADGE_FAILING,
        /** A table's borders, drawn apart from its cells' text. */
        BORDER
    }

    /**
     * The next {@code length} characters of a row, in one tone.
     *
     * @param target the GitHub page they refer to, or empty
     * @param struck whether they are deleted text, shown struck through
     */
    public record Run(int length, Tone tone, String target, boolean struck) {

        public Run(int length, Tone tone) {
            this(length, tone, "");
        }

        public Run(int length, Tone tone, String target) {
            this(length, tone, target, false);
        }

        /** Whether {@code other} reads as this one does, so the two are one run when side by side. */
        boolean like(Run other) {
            return tone == other.tone && struck == other.struck && target.equals(other.target);
        }

        Run longer(int more) {
            return new Run(length + more, tone, target, struck);
        }
    }

    /**
     * Where the links of a text lead, and what its GitHub Actions badges say.
     *
     * @param root the GitHub page of the text's commit or branch, such as {@code https://github.com/o/r/blob/HEAD/},
     *     against which relative links resolve; empty when they cannot
     * @param path the text's file under the root, so a relative link starts from its folder and {@code #anchor} opens it
     * @param badges what each GitHub Actions badge says ({@code passing}, {@code failing}), by its image's address
     * @param repo the repository the text belongs to, such as {@code owner/name}, which a short reference such as
     *     {@code #12} or {@code GH-12} names; empty when unknown, and then only a reference naming its repository links
     * @param inCode whether a code span that holds a short reference and nothing else links too, as agents often write
     *     them; GitHub links none in code
     */
    public record Links(
            Optional<String> root, String path, Map<String, String> badges, Optional<String> repo, boolean inCode) {

        public static final Links NONE = new Links(Optional.empty(), "", Map.of(), Optional.empty(), false);

        /** Links of the file at {@code path} in {@code repo}, on {@code ref} (a branch, or {@code HEAD}). */
        public static Links of(String repo, String ref, String path) {
            return new Links(
                    Optional.of(Browser.GITHUB + repo + "/blob/" + ref + "/"),
                    path,
                    Map.of(),
                    Optional.of(repo),
                    false);
        }

        /** Links of a comment or a description in {@code repo}, such as {@code owner/name}: {@code #12} leads there. */
        public static Links in(String repo) {
            return new Links(Optional.empty(), "", Map.of(), Optional.of(repo), false);
        }

        /** Links of what a coding agent wrote about {@code repo}: a reference alone in a code span counts too. */
        static Links ofAgent(String repo) {
            return new Links(Optional.empty(), "", Map.of(), Optional.of(repo), true);
        }

        public Links withBadges(Map<String, String> value) {
            return new Links(root, path, Map.copyOf(value), repo, inCode);
        }

        /** The address a link leads to: as written when absolute, otherwise from the root and the file's folder. */
        String resolve(String target) {
            if (target.startsWith("//")) {
                return "https:" + target;
            }
            if (SCHEME.matcher(target).lookingAt() || root.isEmpty()) {
                return target;
            }
            if (target.startsWith("#")) {
                return root.get() + path + target;
            }
            String start = target.startsWith("/") ? "" : path.substring(0, path.lastIndexOf('/') + 1);
            List<String> parts = new ArrayList<>();
            for (String part : (start + target).split("/", -1)) {
                if (part.equals("..")) {
                    if (!parts.isEmpty()) {
                        parts.removeLast();
                    }
                } else if (!part.equals(".") && !(part.isEmpty() && parts.isEmpty())) {
                    parts.add(part);
                }
            }
            return root.get() + String.join("/", parts);
        }
    }

    /**
     * @param alert which alert the row belongs to, for an {@link Kind#ALERT_TITLE} or {@link Kind#ALERT} row
     * @param runs the tones of a code row from after its margin, none when the whole row reads in its kind's style
     * @param margin how many characters start the row to show which {@code <details>} and {@code <blockquote>} blocks
     *     hold it; the text may be shorter when the row is blank
     */
    public record Row(String text, Kind kind, Optional<Alert> alert, List<Run> runs, int margin) {

        public Row {
            text = HtmlInline.restore(text);
        }

        public Row(String text, Kind kind) {
            this(text, kind, Optional.empty(), List.of(), 0);
        }

        public Row(String text, Kind kind, Optional<Alert> alert) {
            this(text, kind, alert, List.of(), 0);
        }

        public Row(String text, Kind kind, Optional<Alert> alert, List<Run> runs) {
            this(text, kind, alert, runs, 0);
        }

        /** The row behind {@code prefix}, its runs left as they are since they start after the margin. */
        Row behind(String prefix) {
            String joined = prefix + text;
            return new Row(
                    text.isEmpty() ? joined.stripTrailing() : joined, kind, alert, runs, prefix.length() + margin);
        }

        /** Whether the row shows nothing but its margin. */
        boolean blank() {
            return text.length() <= margin;
        }
    }

    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);
    static final Pattern HEADING = Pattern.compile("^#{1,6}\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern BULLET = Pattern.compile("^(\\s*)[-*+]\\s+(.*)$");
    private static final Pattern FENCE = Pattern.compile("^\\s*(`{3,}|~{3,})(.*)$");
    private static final Pattern NUMBERED = Pattern.compile("^(\\s*)(\\d+[.)])\\s+(.*)$");
    private static final Pattern TASK = Pattern.compile("^\\[([ xX])]\\s+(.*)$");
    private static final String[] BULLETS = {"• ", "◦ ", "▪ "};
    private static final Pattern RULE = Pattern.compile("^\\s*([-*_])(\\s*\\1){2,}\\s*$");
    /** A linked image, an image, a link, an autolink or a bare address, in the order they are tried. */
    private static final Pattern INLINE = Pattern.compile("\\[!\\[(?<linkedAlt>[^]]*)]" + address("linkedImage") + "]"
            + address("linkedTarget")
            + "|!\\[(?<alt>[^]]*)]" + address("image")
            + "|\\[(?<text>[^]]+)]" + address("target")
            + "|<(?<auto>https?://[^>\\s]+)>"
            + "|(?<bare>https?://[^\\s<>()\\[\\]\uFDED\uFDEE]*[^\\s<>()\\[\\].,;:!?'\"\uFDED\uFDEE])");

    /**
     * A short reference GitHub links: {@code #12}, {@code GH-12} or {@code owner/name#12} for an issue or a pull request,
     * {@code owner@sha} or {@code owner/name@sha} for a commit. Never inside a word, a path or an address.
     */
    private static final Pattern REFERENCE = Pattern.compile("(?<![\\w/@#&.-])(?:"
            + "@(?<person>[a-zA-Z0-9](?:-?[a-zA-Z0-9]){0,38})(?!/)"
            + "|(?:(?<owner>[A-Za-z0-9][A-Za-z0-9-]*)/(?<name>[\\w.-]+))?#(?<number>[0-9]{1,9})"
            + "|GH-(?<gh>[0-9]{1,9})"
            + "|(?<commitOwner>[A-Za-z0-9][A-Za-z0-9-]*)(?:/(?<commitName>[\\w.-]+))?@(?<sha>[0-9a-fA-F]{7,40})"
            + "|(?<![:=+%\\p{L}\\p{N}])(?<bareSha>[0-9a-fA-F]{7,40})(?![/@=\\p{L}\\p{N}])"
            + ")(?![\\w-]|\\.\\w)");

    private static final Pattern HTML_LINKED_IMAGE = Pattern.compile(
            "<a\\s[^<>]{0,2000}?href\\s*=\\s*[\"']([^\"'<>]{1,2000})[\"'][^<>]{0,2000}>\\s*(<img\\s[^<>]{0,2000}>)\\s*</a>",
            Pattern.CASE_INSENSITIVE);
    // Bounded and stopped by the next tag, so a line full of unclosed tags stays linear
    static final Pattern HTML_IMAGE = Pattern.compile("<img\\s[^<>]{0,2000}>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML_SRC =
            Pattern.compile("\\ssrc\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);
    static final Pattern HTML_ALT = Pattern.compile("\\salt\\s*=\\s*[\"']([^\"']*)[\"']", Pattern.CASE_INSENSITIVE);
    /** An issue or a pull request page, an anchor or a query after it: a comment of its conversation still names it. */
    private static final Pattern ISSUE_PAGE = Pattern.compile(
            "https://github\\.com/([A-Za-z0-9-]+/[\\w.-]+)/(?:issues|pull|discussions)/([1-9][0-9]{0,8})/?(?:[?#]\\S*)?");

    /**
     * A GitHub address GitHub shows as a short reference: an issue or a pull request, a comment of its conversation,
     * the files or a commit of a pull request, or a commit.
     */
    private static final Pattern SHORT_PAGE = Pattern.compile("https://github\\.com/(?<repo>[A-Za-z0-9-]+/[\\w.-]+)/(?:"
            + "(?:issues|pull)/(?<number>[1-9][0-9]{0,8})(?:/(?<files>files)|/commits/(?<pullSha>[0-9a-f]{7,64}))?"
            + "|commit/(?<sha>[0-9a-f]{7,64})"
            + ")/?(?:\\?[^#]*)?(?:#(?<anchor>[\\w-]*))?");

    private static final Pattern SCHEME = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*:");
    private static final Pattern WORD = Pattern.compile("\\S+");
    /** Keeps the words of a badge together when its line wraps. */
    private static final char KEEP = '\u00A0';

    private static final Pattern ALERT =
            Pattern.compile("^>\\s*\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)]\\s*$", Pattern.CASE_INSENSITIVE);
    /** An HTML tag that opens or closes a block GitHub folds or indents. */
    private static final Pattern HTML_BLOCK =
            Pattern.compile("<(/?)(details|summary|blockquote)\\b[^>]*>", Pattern.CASE_INSENSITIVE);

    static final Pattern BREAK = Pattern.compile("<br\\s*/?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern SUMMARY_END = Pattern.compile("</summary\\s*>", Pattern.CASE_INSENSITIVE);
    /** The HTML tags a summary's text drops, all but an image and deleted text, which {@link #marked} lays out. */
    private static final Pattern INLINE_TAG =
            Pattern.compile("</?(?!(?:img|del|s|strike)(?![\\w-]))[A-Za-z][^>]*>", Pattern.CASE_INSENSITIVE);

    private static final Pattern EMPHASIS = Pattern.compile("(\\*\\*|__)(\\S(?:.*?\\S)?)\\1");

    /** The address of a link or an image, or one written bare: a tilde in it strikes nothing, nor is an emoji read. */
    private static final Pattern ADDRESS =
            Pattern.compile("]\\([^)]{0,2000}\\)|https?://[^\\s<>()\\[\\]]*[^\\s<>()\\[\\].,;:!?'\"~]");

    private CommentText() {}

    /** A link's address in parentheses, perhaps in angle brackets or followed by a title, as the group {@code name}. */
    private static String address(String name) {
        return "\\(<?(?<" + name + ">[^)\\s>]+)>?[^)]*\\)";
    }

    /** The texts laid out lately, by text and width: each key press draws the screen again, a text has not changed. */
    private record Laid(String body, int width, Links links) {}

    private static final int LAID_TEXTS = 256;

    private static final int LAID_CHARS = 4_000_000;

    private static final Map<Laid, List<Row>> LAID = new LinkedHashMap<>(64, 0.75f, true);

    private static int laidChars;

    public static List<Row> layout(String body, int width) {
        return layout(body, width, Links.NONE);
    }

    /** The text laid out with its links resolved, and its GitHub Actions badges saying what {@code links} knows. */
    public static List<Row> layout(String body, int width, Links links) {
        Laid key = new Laid(body == null ? "" : body, width, links);
        synchronized (LAID) {
            List<Row> cached = LAID.get(key);
            if (cached != null) {
                return cached;
            }
        }
        List<Row> rows = List.copyOf(laidOut(key.body(), width, links));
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

    /** The text laid out without keeping it: for a text that grows, whose every state would push others out. */
    static List<Row> layoutUncached(String body, int width, Links links) {
        return List.copyOf(laidOut(body == null ? "" : body, width, links));
    }

    private static List<Row> laidOut(String body, int width, Links links) {
        List<Row> rows = new ArrayList<>();
        Nesting nesting = new Nesting(width, links);
        String text = HTML_COMMENT
                .matcher(HtmlInline.strip(TerminalText.clean(body == null ? "" : body)))
                .replaceAll("");
        Optional<String> fence = Optional.empty();
        String info = "";
        int fenceIndent = 0;
        List<String> code = new ArrayList<>();
        Optional<Alert> alert = Optional.empty();
        boolean alertCode = false;
        // The hang of the list item above, so a line indented under it, or right after it, stays inside it
        Optional<String> hang = Optional.empty();
        boolean blank = false;
        List<String> lines = new ArrayList<>(
                HtmlBlocks.prepared(List.of(text.replace("\r", "").split("\n", -1))));
        HtmlBlocks html = new HtmlBlocks();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).replace("\t", "    ");
            Matcher broken = BREAK.matcher(line);
            boolean table = fence.isEmpty() && MarkdownTable.starts(line, lines, index);
            if (fence.isEmpty() && !table && broken.find()) {
                // A line break goes on as the next line, so a list item's text stays under its item
                String after = line.substring(broken.end());
                line = line.substring(0, broken.start());
                // The end of the line breaks it already: only a break alone on its line leaves a blank row
                if (line.isBlank() || !after.isBlank()) {
                    lines.add(index + 1, after);
                }
                if (line.isBlank()) {
                    continue;
                }
            }
            if (fence.isEmpty()) {
                Optional<String> shown = html.read(line);
                if (shown.isEmpty()) {
                    continue;
                }
                line = table ? line : html.inside(shown.get());
            }
            if (fence.isEmpty() && !(alert.isPresent() && line.stripLeading().startsWith(">"))) {
                Optional<String> rest = nesting.read(line, rows);
                if (rest.isEmpty()) {
                    hang = Optional.empty();
                    alert = Optional.empty();
                    continue;
                }
                line = rest.get();
            }
            // Rows laid out for this line go behind the margin of the blocks that hold it
            String margin = nesting.margin();
            int room = Math.max(4, width - CharWidth.of(margin));
            int from = rows.size();
            try {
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
                            if (alertCode) {
                                fenceLabel(inside.strip().replaceFirst("^(`+|~+)", ""))
                                        .ifPresent(label -> split(ALERT_BAR + label, room)
                                                .forEach(part -> rows.add(new Row(part, Kind.ALERT, current))));
                            }
                        } else if (alertCode) {
                            split(ALERT_BAR + "  " + inside, room)
                                    .forEach(part -> rows.add(new Row(part, Kind.ALERT, current)));
                        } else if (inside.isBlank()) {
                            rows.add(new Row(ALERT_BAR.strip(), Kind.ALERT, current));
                        } else {
                            rows.addAll(block(inside, ALERT_BAR, room, current, links));
                        }
                        continue;
                    }
                    alert = Optional.empty();
                }
                Matcher matcher = FENCE.matcher(line);
                if (matcher.matches()
                        && !(matcher.group(1).startsWith("`")
                                && matcher.group(2).contains("`"))) {
                    fence = Optional.of(matcher.group(1));
                    info = matcher.group(2);
                    fenceIndent = line.length() - line.stripLeading().length();
                    if (!line.startsWith(" ")) {
                        hang = Optional.empty();
                    }
                    continue;
                }
                if (line.isBlank()) {
                    // A summary keeps its text right under it
                    if (!rows.isEmpty()
                            && !rows.getLast().blank()
                            && rows.getLast().kind() != Kind.SUMMARY) {
                        rows.add(new Row("", Kind.TEXT));
                    }
                    blank = true;
                    continue;
                }
                boolean under = hang.isPresent() && (!blank || line.startsWith("  "));
                blank = false;
                Optional<Item> item;
                if (MarkdownTable.starts(line, lines, index)) {
                    hang = Optional.empty();
                    int length = MarkdownTable.length(lines, index);
                    rows.addAll(MarkdownTable.layout(line, lines.subList(index + 1, index + length), room, links));
                    index += length - 1;
                } else if ((matcher = HEADING.matcher(line.strip())).matches()) {
                    hang = Optional.empty();
                    rows.addAll(flow(matcher.group(1), "", "", room, Kind.HEADING, Optional.empty(), links));
                } else if (RULE.matcher(line).matches()) {
                    hang = Optional.empty();
                    rows.add(new Row("─".repeat(Math.min(room, 40)), Kind.TEXT));
                } else if (line.stripLeading().startsWith(">")) {
                    hang = Optional.empty();
                    String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
                    rows.addAll(flow(quoted, "│ ", "│ ", room, Kind.QUOTE, Optional.empty(), links));
                } else if ((item = item(line)).isPresent()) {
                    hang = Optional.of(item.get().rest());
                    rows.addAll(flow(
                            item.get().text(),
                            item.get().first(),
                            item.get().rest(),
                            room,
                            Kind.TEXT,
                            Optional.empty(),
                            links));
                } else if (under) {
                    rows.addAll(flow(line.strip(), hang.get(), hang.get(), room, Kind.TEXT, Optional.empty(), links));
                } else {
                    hang = Optional.empty();
                    // A row of badges spread over several lines reads as one, as on GitHub
                    StringBuilder paragraph = new StringBuilder(line.strip());
                    while (badges(line) && index + 1 < lines.size() && badges(lines.get(index + 1))) {
                        line = lines.get(++index);
                        paragraph.append(' ').append(line.strip());
                    }
                    rows.addAll(flow(paragraph.toString(), "", "", room, Kind.TEXT, Optional.empty(), links));
                }
            } finally {
                html.align(rows, from, room);
                behind(rows, from, margin);
            }
        }
        if (fence.isPresent()) {
            // An unclosed fence runs to the end of the text, as on GitHub
            String margin = nesting.margin();
            int from = rows.size();
            code(code, info, Math.max(4, width - CharWidth.of(margin)), rows);
            behind(rows, from, margin);
        }
        while (!rows.isEmpty() && rows.getLast().blank()) {
            rows.removeLast();
        }
        if (rows.isEmpty()) {
            rows.add(new Row("(no text)", Kind.TEXT));
        }
        return List.copyOf(rows);
    }

    /** Puts the rows from {@code from} on behind {@code margin}. */
    private static void behind(List<Row> rows, int from, String margin) {
        if (margin.isEmpty()) {
            return;
        }
        for (int index = from; index < rows.size(); index++) {
            rows.set(index, rows.get(index).behind(margin));
        }
    }

    /**
     * The {@code <details>} and {@code <blockquote>} blocks open at a line, as GitHub writes them in a Renovate
     * dashboard or a long log pasted in a comment. A {@code <details>} block reads open, since a terminal cannot fold
     * it: its summary behind {@link #DISCLOSURE}, then its text indented under it. A {@code <blockquote>} block reads
     * behind a quote's bar. The tags themselves are dropped.
     */
    private static final class Nesting {

        /** One block: what starts each of its rows, and whether it is a {@code <details>} block. */
        private record Block(String prefix, boolean details) {}

        private final int width;
        private final Links links;
        private final List<Block> blocks = new ArrayList<>();
        /** A {@code <details>} opened whose summary has not come yet. */
        private boolean unnamed;
        /** The text of a summary that runs over several lines, until its closing tag. */
        private Optional<StringBuilder> summary = Optional.empty();

        Nesting(int width, Links links) {
            this.width = width;
            this.links = links;
        }

        /** What starts every row of the blocks open now. */
        String margin() {
            StringBuilder margin = new StringBuilder();
            blocks.forEach(block -> margin.append(block.prefix()));
            return margin.toString();
        }

        /**
         * Takes the block tags at the start of {@code line}, adding the summary rows they show; what is left of the
         * line to lay out, or empty when nothing is.
         */
        Optional<String> read(String line, List<Row> rows) {
            String rest = line;
            if (summary.isPresent()) {
                Matcher end = SUMMARY_END.matcher(rest);
                if (!end.find()) {
                    summary.get().append(' ').append(rest.strip());
                    return Optional.empty();
                }
                summary.get().append(' ').append(rest, 0, end.start());
                summarise(summary.get().toString(), rows);
                summary = Optional.empty();
                rest = rest.substring(end.end());
                if (rest.isBlank()) {
                    return Optional.empty();
                }
            }
            String stripped = rest.strip();
            boolean tagged = false;
            Matcher tag = HTML_BLOCK.matcher(stripped);
            while (tag.lookingAt()) {
                tagged = true;
                boolean closing = !tag.group(1).isEmpty();
                String name = tag.group(2).toLowerCase(Locale.ROOT);
                stripped = stripped.substring(tag.end()).strip();
                switch (name) {
                    case "details" -> {
                        if (closing) {
                            close();
                        } else {
                            name(rows);
                            unnamed = true;
                        }
                    }
                    case "summary" -> {
                        if (!closing) {
                            Matcher end = SUMMARY_END.matcher(stripped);
                            if (!end.find()) {
                                summary = Optional.of(new StringBuilder(stripped));
                                return Optional.empty();
                            }
                            summarise(stripped.substring(0, end.start()), rows);
                            stripped = stripped.substring(end.end()).strip();
                        }
                    }
                    default -> {
                        name(rows);
                        if (closing) {
                            if (!blocks.isEmpty() && !blocks.getLast().details()) {
                                blocks.removeLast();
                            }
                        } else {
                            open("│ ", false);
                        }
                    }
                }
                tag = HTML_BLOCK.matcher(stripped);
            }
            if (tagged && stripped.isEmpty()) {
                return Optional.empty();
            }
            if (!stripped.isEmpty()) {
                name(rows);
            }
            return Optional.of(tagged ? stripped : rest);
        }

        /** The summary row of the {@code <details>} opened last, then the block its text goes in. */
        private void summarise(String text, List<Row> rows) {
            String margin = margin();
            String plain = INLINE_TAG.matcher(text).replaceAll("").strip();
            int room = Math.max(4, width - CharWidth.of(margin));
            int from = rows.size();
            rows.addAll(flow(
                    plain.isEmpty() ? "Details" : plain,
                    DISCLOSURE,
                    " ".repeat(DISCLOSURE.length()),
                    room,
                    Kind.SUMMARY,
                    Optional.empty(),
                    links));
            behind(rows, from, margin);
            if (unnamed) {
                unnamed = false;
                open(" ".repeat(DISCLOSURE.length()), true);
            }
        }

        /** A {@code <details>} with no summary reads as GitHub names it. */
        private void name(List<Row> rows) {
            if (unnamed) {
                summarise("Details", rows);
            }
        }

        /** Closes the last {@code <details>}, and any block left open inside it. */
        private void close() {
            if (unnamed) {
                // An empty <details> shows nothing worth a row
                unnamed = false;
                return;
            }
            while (!blocks.isEmpty()) {
                if (blocks.removeLast().details()) {
                    return;
                }
            }
        }

        /** Opens a block, without indenting it once the margin would take half the width. */
        private void open(String prefix, boolean details) {
            boolean room = CharWidth.of(margin() + prefix) <= width / 2;
            blocks.add(new Block(room ? prefix : "", details));
        }
    }

    /**
     * One line of text inside an alert, behind {@code bar}: a heading, a rule, a list item or a paragraph line, wrapped
     * so the bar starts every row.
     */
    private static List<Row> block(String line, String bar, int room, Optional<Alert> alert, Links links) {
        Matcher matcher;
        if ((matcher = HEADING.matcher(line.strip())).matches()) {
            return flow(matcher.group(1), bar, bar, room, Kind.ALERT, alert, links);
        }
        if (RULE.matcher(line).matches()) {
            return List.of(new Row(
                    bar + "─".repeat(Math.max(1, Math.min(room, 40) - CharWidth.of(bar))), Kind.ALERT, alert));
        }
        Optional<Item> item = item(line);
        if (item.isPresent()) {
            return flow(
                    item.get().text(),
                    bar + item.get().first(),
                    bar + item.get().rest(),
                    room,
                    Kind.ALERT,
                    alert,
                    links);
        }
        if (line.stripLeading().startsWith(">")) {
            String quoted = line.stripLeading().replaceFirst("^(>\\s?)+", "");
            return flow(quoted, bar + "│ ", bar + "│ ", room, Kind.ALERT, alert, links);
        }
        return flow(line.strip(), bar, bar, room, Kind.ALERT, alert, links);
    }

    /**
     * A line of Markdown text as wrapped rows of one kind: links, images and badges laid out by {@link #marked}, each
     * row carrying the runs of the links and badges it shows.
     */
    static List<Row> flow(
            String line, String first, String rest, int room, Kind kind, Optional<Alert> alert, Links links) {
        Marked marked = marked(line, links);
        List<Row> rows = new ArrayList<>();
        for (Wrapped wrapped : wrapped(marked.text(), first, rest, room)) {
            rows.add(new Row(wrapped.text(), kind, alert, runs(wrapped.source(), marked.marks())));
        }
        return rows;
    }

    /** The runs of a wrapped row, from the marks of the text it shows; none when it shows no link, badge nor deleted text. */
    static List<Run> runs(int[] source, List<Mark> marks) {
        List<Run> runs = new ArrayList<>();
        boolean marked = false;
        for (int at : source) {
            Mark mark = null;
            for (Mark candidate : marks) {
                if (at >= candidate.start() && at < candidate.end()) {
                    mark = candidate;
                    break;
                }
            }
            Run run = mark == null ? new Run(1, Tone.PLAIN) : new Run(1, mark.tone(), mark.target(), mark.struck());
            marked |= mark != null;
            if (!runs.isEmpty() && runs.getLast().like(run)) {
                runs.set(runs.size() - 1, runs.getLast().longer(1));
            } else {
                runs.add(run);
            }
        }
        return marked ? List.copyOf(runs) : List.of();
    }

    /**
     * A list item: its mark ({@code •}, {@code ◦} or {@code ▪} by depth, or its number), then a box for a task.
     *
     * @param first what starts its first row
     * @param rest what starts the rows it wraps onto, so they hang under its text
     */
    record Item(String first, String rest, String text) {}

    static Optional<Item> item(String line) {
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
    static boolean closes(String line, String fence) {
        String stripped = line.strip();
        int length = 0;
        while (length < stripped.length() && stripped.charAt(length) == fence.charAt(0)) {
            length++;
        }
        return length >= fence.length() && stripped.substring(length).isBlank();
    }

    /**
     * What names the language of a fenced code block above it, as its info string writes it, or empty when it names
     * none.
     */
    static Optional<String> fenceLabel(String info) {
        String word = CodeView.fenceWord(info);
        return word.isEmpty() ? Optional.empty() : Optional.of(FENCE_LABEL + word);
    }

    /**
     * The rows of a fenced code block, under the one that names its language, each line split rather than
     * wrapped. A line keeps the tones of its language's tokens, or of a diff's lines, on every row it is split across.
     */
    private static void code(List<String> lines, String info, int room, List<Row> rows) {
        String word = info.strip().split("\\s+", -1)[0].toLowerCase(Locale.ROOT);
        boolean diff = word.equals("diff") || word.equals("patch");
        Optional<List<List<CodeView.Token>>> tokens = diff || lines.isEmpty()
                ? Optional.empty()
                : CodeView.fenceLanguage(info).flatMap(language -> CodeView.tokens(String.join("\n", lines), language));
        if (!lines.isEmpty()) {
            fenceLabel(info)
                    .ifPresent(label -> split(label, room).forEach(part -> rows.add(new Row(part, Kind.CODE_LABEL))));
        }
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

    /**
     * Where a link shows: the row, and the run of the row that holds its text.
     *
     * @param row the row's index in the laid out text
     * @param run the run's index in the row's runs
     */
    public record Place(int row, int run) {}

    /**
     * A link of a laid out text, a reference or a badge that opens a GitHub page, in reading order.
     *
     * @param target the GitHub page it opens
     * @param places the runs that show it: more than one when its text wraps, or for a badge's label and value
     */
    public record Link(String target, List<Place> places, boolean mention) {
        public Link(String target, List<Place> places) {
            this(target, places, false);
        }

        String login() {
            return target.substring(Browser.GITHUB.length());
        }

        public Link {
            places = List.copyOf(places);
        }

        /** The first row that shows it. */
        public int row() {
            return places.getFirst().row();
        }
    }

    /**
     * The links of laid out rows, in reading order, each once: the runs of a link that wraps onto the next row, or of a
     * badge's label and value, are one link, while the same address written twice is two.
     */
    public static List<Link> links(List<Row> rows) {
        List<String> targets = new ArrayList<>();
        List<List<Place>> places = new ArrayList<>();
        Place last = null;
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            if (row.kind() == Kind.CODE) {
                continue;
            }
            List<Run> runs = row.runs();
            for (int at = 0; at < runs.size(); at++) {
                String target = runs.get(at).target();
                if (target.isEmpty()) {
                    continue;
                }
                Place place = new Place(index, at);
                if (last != null && targets.getLast().equals(target) && continues(rows, last, place)) {
                    places.getLast().add(place);
                } else {
                    targets.add(target);
                    places.add(new ArrayList<>(List.of(place)));
                }
                last = place;
            }
        }
        List<Link> links = new ArrayList<>();
        for (int index = 0; index < targets.size(); index++) {
            Place first = places.get(index).getFirst();
            links.add(new Link(
                    targets.get(index),
                    places.get(index),
                    rows.get(first.row()).runs().get(first.run()).tone() == Tone.MENTION));
        }
        return List.copyOf(links);
    }

    /** Whether {@code next} goes on from {@code last}: the run right after it, or the start of the next row's text. */
    private static boolean continues(List<Row> rows, Place last, Place next) {
        if (next.row() == last.row()) {
            return next.run() == last.run() + 1;
        }
        if (next.row() != last.row() + 1) {
            return false;
        }
        Row before = rows.get(last.row());
        Row after = rows.get(next.row());
        String end = text(before);
        String start = text(after);
        return words(end.substring(Math.min(end.length(), offset(before, last.run() + 1))))
                        .isEmpty()
                && words(start.substring(0, Math.min(start.length(), offset(after, next.run()))))
                        .isEmpty();
    }

    /** A row's text after its margin, where its runs start. */
    private static String text(Row row) {
        return row.text().substring(Math.min(row.margin(), row.text().length()));
    }

    private static int offset(Row row, int run) {
        int at = 0;
        for (int index = 0; index < run && index < row.runs().size(); index++) {
            at += row.runs().get(index).length();
        }
        return at;
    }

    private static String words(String text) {
        return text.codePoints()
                .filter(Character::isLetterOrDigit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    /** A text's links and images as plain text, as {@link #marked} lays them out with nothing to resolve against. */
    static String inline(String text) {
        return HtmlInline.restore(marked(text, Links.NONE).text());
    }

    /** Characters {@code start} to {@code end} of a laid out text, in one tone, with link destination {@code target}. */
    record Mark(int start, int end, Tone tone, String target, boolean struck) {

        Mark(int start, int end, Tone tone, String target) {
            this(start, end, tone, target, false);
        }
    }

    record Marked(String text, List<Mark> marks) {}

    /**
     * A line's inline Markdown laid out: emphasis and code marks go, deleted text is marked as
     * struck; a link to a GitHub page reads as its text, and any other link as its text then its address; an image reads as its alt text, as a link to
     * itself or to the link around it; a badge reads as a chip, its label then what it says, when that is known.
     */
    static Marked marked(String line, Links links) {
        String ticked = EMPHASIS.matcher(emoji(htmlImages(HtmlInline.apply(HtmlInline.strip(line), links))))
                .replaceAll("$2");
        BitSet code = new BitSet();
        String text = unticked(strikes(ticked), code);
        StringBuilder out = new StringBuilder();
        List<Mark> marks = new ArrayList<>();
        Matcher matcher = INLINE.matcher(text);
        int from = 0;
        while (matcher.find()) {
            references(out, marks, text, from, matcher.start(), code, links);
            from = matcher.end();
            if (matcher.group("linkedImage") != null) {
                String image = HtmlInline.restore(matcher.group("linkedImage"));
                String target = links.resolve(HtmlInline.restore(matcher.group("linkedTarget")));
                if (badge(image)) {
                    chip(out, marks, matcher.group("linkedAlt"), image, target, links);
                } else {
                    link(out, marks, alt(matcher.group("linkedAlt")), target);
                }
            } else if (matcher.group("image") != null) {
                String image = HtmlInline.restore(matcher.group("image"));
                if (badge(image)) {
                    chip(out, marks, matcher.group("alt"), image, "", links);
                } else {
                    link(out, marks, alt(matcher.group("alt")), links.resolve(image));
                }
            } else if (matcher.group("text") != null) {
                link(out, marks, matcher.group("text"), links.resolve(HtmlInline.restore(matcher.group("target"))));
            } else {
                String address = HtmlInline.restore(
                        matcher.group("auto") != null ? matcher.group("auto") : matcher.group("bare"));
                // An address in code reads as typed; elsewhere one GitHub shortens reads as GitHub shows it
                String shown = code.get(matcher.start(), matcher.end()).isEmpty()
                        ? shortened(address, links).orElse(address)
                        : address;
                link(out, marks, shown, address);
            }
        }
        references(out, marks, text, from, text.length(), code, links);
        return struck(out.toString(), marks);
    }

    /** The text with its emoji shortcodes read, but those of a code span or an address, which stay as typed. */
    private static String emoji(String text) {
        if (text.indexOf(':') < 0) {
            return text;
        }
        BitSet address = addresses(text);
        HtmlBlocks.Ticks ticks = new HtmlBlocks.Ticks(text);
        return Emoji.read(text, at -> !address.get(at) && ticks.outside(at));
    }

    /** The characters of a text that belong to an address. */
    private static BitSet addresses(String text) {
        BitSet address = new BitSet();
        Matcher addresses = ADDRESS.matcher(text);
        while (addresses.find()) {
            address.set(addresses.start(), addresses.end());
        }
        return address;
    }

    /**
     * The text with the tildes around its deleted text, one or two on each side as GitHub reads them, replaced by
     * {@link HtmlInline#STRIKE} and {@link HtmlInline#UNSTRIKE}. Those of a code span or an address stay as typed.
     */
    private static String strikes(String text) {
        if (text.indexOf('~') < 0) {
            return text;
        }
        BitSet address = addresses(text);
        HtmlBlocks.Ticks ticks = new HtmlBlocks.Ticks(text);
        // Where the last run of one tilde, and of two, that may open deleted text starts
        int[] open = {-1, -1};
        Map<Integer, Character> marks = new HashMap<>();
        int at = text.indexOf('~');
        while (at >= 0) {
            int end = at;
            while (end < text.length() && text.charAt(end) == '~') {
                end++;
            }
            int length = end - at;
            if (length <= 2 && !address.get(at) && ticks.outside(at)) {
                char before = at == 0 ? ' ' : text.charAt(at - 1);
                char after = end == text.length() ? ' ' : text.charAt(end);
                int from = open[length - 1];
                if (from >= 0 && flanks(before, after)) {
                    marks.put(from, HtmlInline.STRIKE);
                    marks.put(at, HtmlInline.UNSTRIKE);
                    open[length - 1] = -1;
                    // One opened inside what this closes cannot close after it
                    open[2 - length] = open[2 - length] > from ? -1 : open[2 - length];
                } else if (before != '\\' && flanks(after, before)) {
                    open[length - 1] = at;
                }
            }
            at = text.indexOf('~', end);
        }
        if (marks.isEmpty()) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            Character mark = marks.get(index);
            if (mark == null) {
                out.append(text.charAt(index));
                continue;
            }
            out.append(mark.charValue());
            index += index + 1 < text.length() && text.charAt(index + 1) == '~' ? 1 : 0;
        }
        return out.toString();
    }

    /** Whether a mark is against the text on its {@code inner} side, as CommonMark's flanking rule has it. */
    private static boolean flanks(char inner, char outer) {
        return !Character.isWhitespace(inner)
                && (Character.isLetterOrDigit(inner)
                        || Character.isSurrogate(inner)
                        || Character.isWhitespace(outer)
                        || !(Character.isLetterOrDigit(outer) || Character.isSurrogate(outer)));
    }

    /**
     * A laid out text without the {@link HtmlInline#STRIKE} and {@link HtmlInline#UNSTRIKE} in it, what each pair holds
     * marked as struck, over the {@code marks} already there. One without the other strikes nothing.
     */
    private static Marked struck(String text, List<Mark> marks) {
        if (text.indexOf(HtmlInline.STRIKE) < 0 && text.indexOf(HtmlInline.UNSTRIKE) < 0) {
            return new Marked(text, List.copyOf(marks));
        }
        StringBuilder out = new StringBuilder(text.length());
        BitSet struck = new BitSet();
        Deque<Integer> open = new ArrayDeque<>();
        int[] moved = new int[text.length() + 1];
        for (int index = 0; index < text.length(); index++) {
            moved[index] = out.length();
            char c = text.charAt(index);
            if (c == HtmlInline.STRIKE) {
                open.push(out.length());
            } else if (c != HtmlInline.UNSTRIKE) {
                out.append(c);
            } else if (!open.isEmpty()) {
                struck.set(open.pop(), out.length());
            }
        }
        moved[text.length()] = out.length();
        List<Mark> all = new ArrayList<>();
        int at = 0;
        for (Mark mark : marks) {
            int start = moved[mark.start()];
            int end = moved[mark.end()];
            cut(at, start, Tone.PLAIN, "", struck, all);
            cut(start, end, mark.tone(), mark.target(), struck, all);
            at = end;
        }
        cut(at, out.length(), Tone.PLAIN, "", struck, all);
        return new Marked(out.toString(), List.copyOf(all));
    }

    /** Adds the marks of characters {@code from} to {@code to}, cut where deleted text starts or ends. */
    private static void cut(int from, int to, Tone tone, String target, BitSet struck, List<Mark> marks) {
        int at = from;
        while (at < to) {
            boolean deleted = struck.get(at);
            int next = deleted ? struck.nextClearBit(at) : struck.nextSetBit(at);
            int end = next < 0 ? to : Math.min(to, next);
            if (deleted || tone != Tone.PLAIN) {
                marks.add(new Mark(at, end, tone, target, deleted));
            }
            at = end;
        }
    }

    /**
     * The text without its backticks, the characters of its code spans set in {@code code}. A run of backticks with no
     * closing run of the same length opens no span, and goes as every backtick does.
     */
    private static String unticked(String text, BitSet code) {
        StringBuilder out = new StringBuilder(text.length());
        int at = 0;
        while (at < text.length()) {
            if (text.charAt(at) != '`') {
                out.append(text.charAt(at++));
                continue;
            }
            int run = at;
            while (run < text.length() && text.charAt(run) == '`') {
                run++;
            }
            String ticks = text.substring(at, run);
            int close = closingTicks(text, ticks, run);
            if (close < 0) {
                at = run;
                continue;
            }
            int start = out.length();
            out.append(text.substring(run, close).replace("`", ""));
            code.set(start, out.length());
            at = close + ticks.length();
        }
        return out.toString();
    }

    /** Where the run of exactly {@code ticks} that closes a code span starts, from {@code from}, or -1. */
    static int closingTicks(String text, String ticks, int from) {
        int at = text.indexOf(ticks, from);
        while (at >= 0) {
            int end = at + ticks.length();
            boolean longer = end < text.length() && text.charAt(end) == '`';
            if (!longer) {
                return at;
            }
            while (end < text.length() && text.charAt(end) == '`') {
                end++;
            }
            at = text.indexOf(ticks, end);
        }
        return -1;
    }

    /**
     * Characters {@code from} to {@code to} of a text no link took, its short references outside code marked as links:
     * an issue or a pull request at its {@code /issues/} page, which GitHub sends on to a pull request, a commit at its
     * own. A reference to its own repository links only when {@code links} knows the repository.
     */
    private static void references(
            StringBuilder out, List<Mark> marks, String text, int from, int to, BitSet code, Links links) {
        Matcher matcher = REFERENCE.matcher(text).region(from, to);
        matcher.useTransparentBounds(true).useAnchoringBounds(false);
        int at = from;
        while (matcher.find()) {
            boolean linked = code.get(matcher.start(), matcher.end()).isEmpty()
                    || matcher.group("bareSha") == null
                            && links.inCode()
                            && isCodeSpan(code, matcher.start(), matcher.end());
            String target = linked ? reference(matcher, links) : "";
            if (target.isEmpty()) {
                continue;
            }
            out.append(text, at, matcher.start());
            int start = out.length();
            out.append(matcher.group());
            marks.add(
                    new Mark(start, out.length(), matcher.group("person") == null ? Tone.LINK : Tone.MENTION, target));
            at = matcher.end();
        }
        out.append(text, at, to);
    }

    /** Whether characters {@code from} to {@code to} are a whole code span, rather than a part of one. */
    private static boolean isCodeSpan(BitSet code, int from, int to) {
        return code.nextClearBit(from) == to && (from == 0 || !code.get(from - 1));
    }

    /** The GitHub page a matched reference names, or empty when it names none. */
    private static String reference(Matcher matcher, Links links) {
        if (matcher.group("person") != null)
            return !links.inCode() && links.repo().isPresent() ? Browser.GITHUB + matcher.group("person") : "";
        if (matcher.group("bareSha") != null)
            return links.repo()
                    .map(name -> Browser.GITHUB + name + "/commit/" + matcher.group("bareSha"))
                    .orElse("");
        if (matcher.group("sha") != null) {
            Optional<String> repo = matcher.group("commitName") != null
                    ? Optional.of(matcher.group("commitOwner") + "/" + matcher.group("commitName"))
                    : links.repo().map(own -> matcher.group("commitOwner") + own.substring(own.indexOf('/')));
            return repo.map(name -> Browser.GITHUB + name + "/commit/" + matcher.group("sha"))
                    .orElse("");
        }
        String number = matcher.group("number") != null ? matcher.group("number") : matcher.group("gh");
        if (Integer.parseInt(number) == 0) {
            return "";
        }
        Optional<String> repo = matcher.group("owner") != null
                ? Optional.of(matcher.group("owner") + "/" + matcher.group("name"))
                : links.repo();
        return repo.map(name -> Browser.GITHUB + name + "/issues/" + number).orElse("");
    }

    /**
     * A GitHub address as GitHub shows it in a comment: {@code #12} for an issue or a pull request of the text's own
     * repository and {@code owner/name#12} for another's, with {@code (comment)} for a comment of its conversation,
     * {@code (review)} for a review and {@code (files)} for a pull request's files; {@code abc1234} for a commit of the
     * repository and {@code owner/name@abc1234} for another's. Empty for any other address, which reads in full.
     */
    static Optional<String> shortened(String address, Links links) {
        Matcher matcher = SHORT_PAGE.matcher(address);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String repo = matcher.group("repo");
        boolean own = links.repo().filter(repo::equalsIgnoreCase).isPresent();
        String sha = matcher.group("sha") != null ? matcher.group("sha") : matcher.group("pullSha");
        if (sha != null) {
            String commit = sha.substring(0, 7);
            return Optional.of(own ? commit : repo + "@" + commit);
        }
        String reference = (own ? "" : repo) + "#" + matcher.group("number");
        String anchor = matcher.group("anchor") == null ? "" : matcher.group("anchor");
        if (anchor.startsWith("issuecomment-") || anchor.startsWith("discussion_r")) {
            return Optional.of(reference + " (comment)");
        }
        if (anchor.startsWith("pullrequestreview-")) {
            return Optional.of(reference + " (review)");
        }
        if (matcher.group("files") != null) {
            return Optional.of(reference + " (files)");
        }
        return Optional.of(reference);
    }

    /**
     * The repository and number of an issue or pull request page, {@code https://github.com/owner/name/issues/12} or
     * {@code …/pull/12}, as a short reference leads to: {@code owner/name} and {@code 12}.
     */
    static Optional<Numbered> numbered(String url) {
        Matcher matcher = ISSUE_PAGE.matcher(url);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.of(new Numbered(matcher.group(1), Integer.parseInt(matcher.group(2))));
    }

    /** An issue or a pull request, by the full name of its repository and its number. */
    record Numbered(String repo, int number) {}

    /**
     * The pull requests and issues a text of {@code repo} names, each once in reading order: its short references and
     * its links to their pages, outside code, as they read as links. A commit is not one.
     */
    static List<Numbered> mentions(String body, String repo) {
        return mentions(body, Links.in(repo));
    }

    /** The same, as {@code links} reads them. */
    static List<Numbered> mentions(String body, Links links) {
        return links(layout(body, MENTIONS_WIDTH, links)).stream()
                .map(link -> numbered(link.target()))
                .flatMap(Optional::stream)
                .distinct()
                .toList();
    }

    /** The width the mentions are read at: any would do, a wide one lays out fewer rows. */
    private static final int MENTIONS_WIDTH = 200;

    private static String alt(String alt) {
        return alt.isBlank() ? "image" : alt;
    }

    /** A link to a GitHub page as its text, marked to open it; any other as its text and address, as before. */
    private static void link(StringBuilder out, List<Mark> marks, String name, String target) {
        if (Browser.accepts(target)) {
            int start = out.length();
            out.append(name);
            marks.add(new Mark(start, out.length(), Tone.LINK, target));
        } else {
            out.append(name.isEmpty() || name.equals(target) ? target : name + " (" + untracked(target) + ")");
        }
    }

    /**
     * An address without the {@code utm_} parameters that only tell its site where a visitor comes from. Codecov's own
     * lose their whole query: what is left of it only says which link was followed and what the page unfolds.
     */
    static String untracked(String address) {
        int query = address.indexOf('?');
        if (query < 0) {
            return address;
        }
        int anchor = address.indexOf('#', query);
        String page = address.substring(0, query);
        String end = anchor < 0 ? "" : address.substring(anchor);
        if (page.startsWith("https://app.codecov.io/")) {
            return page + end;
        }
        String kept = Pattern.compile("&")
                .splitAsStream(address.substring(query + 1, anchor < 0 ? address.length() : anchor))
                .filter(parameter -> !parameter.startsWith("utm_"))
                .collect(Collectors.joining("&"));
        return page + (kept.isEmpty() ? "" : "?" + kept) + end;
    }

    /**
     * A badge as a chip: its label, then what it says when known, its words kept together so a wrap never splits it. A
     * static shields.io badge says what its address spells; a GitHub Actions badge what {@code links} read for it.
     */
    private static void chip(
            StringBuilder out, List<Mark> marks, String alt, String image, String target, Links links) {
        Optional<String[]> spelled = spelled(image);
        String label;
        Optional<String> value;
        if (spelled.isPresent()) {
            // A badge with a message only shows it alone, as shields.io draws it
            boolean alone = spelled.get()[0].isBlank();
            label = alone ? spelled.get()[1] : spelled.get()[0];
            value = alone ? Optional.empty() : Optional.of(spelled.get()[1]);
        } else {
            label = alt.isBlank() ? "badge" : alt;
            value = Optional.ofNullable(links.badges().get(image));
        }
        String link = Browser.accepts(target) ? target : "";
        if (!out.isEmpty() && !Character.isWhitespace(out.charAt(out.length() - 1))) {
            out.append(' ');
        }
        int start = out.length();
        out.append(kept(" " + label + " "));
        marks.add(new Mark(start, out.length(), Tone.BADGE, link));
        if (value.isPresent() && !value.get().isBlank()) {
            Tone tone = switch (value.get()) {
                case "passing" -> Tone.BADGE_PASSING;
                case "failing" -> Tone.BADGE_FAILING;
                default -> Tone.BADGE_VALUE;
            };
            String symbol = switch (tone) {
                case BADGE_PASSING -> "✓ ";
                case BADGE_FAILING -> "✗ ";
                default -> "";
            };
            start = out.length();
            out.append(kept(" " + symbol + value.get() + " "));
            marks.add(new Mark(start, out.length(), tone, link));
        }
    }

    /**
     * The label and the message a static shields.io badge spells in its address
     * ({@code https://img.shields.io/badge/license-MIT-blue}), the label empty when it has none.
     */
    static Optional<String[]> spelled(String image) {
        String prefix = "https://img.shields.io/badge/";
        if (!image.startsWith(prefix)) {
            return Optional.empty();
        }
        String content =
                image.substring(prefix.length()).replaceFirst("[?#].*$", "").replaceFirst("\\.(svg|png)$", "");
        // shields.io writes a dash as -- and an underscore as __; a lone underscore is a space
        String[] parts = content.replace("--", "\u0000").split("-", -1);
        if (parts.length < 2) {
            return Optional.empty();
        }
        String label = parts.length >= 3 ? badgeWords(parts[0]) : "";
        String message = badgeWords(parts[parts.length >= 3 ? 1 : 0]);
        return message.isBlank() ? Optional.empty() : Optional.of(new String[] {label, message});
    }

    private static String badgeWords(String part) {
        String words = part.replace("\u0000", "-")
                .replace("__", "\u0001")
                .replace('_', ' ')
                .replace('\u0001', '_');
        try {
            words = URLDecoder.decode(words.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException malformed) {
            // Kept as written
        }
        return words.strip().replaceAll("\\s+", " ");
    }

    private static String kept(String text) {
        return text.replace(' ', KEEP);
    }

    /**
     * HTML images, linked or not, written as Markdown ones, so a badge written in HTML
     * ({@code <a href="…"><img src="…" alt="…"></a>}) reads as one written in Markdown.
     */
    static String htmlImages(String line) {
        if (!line.contains("<")) {
            return line;
        }
        String linked = HTML_LINKED_IMAGE
                .matcher(line)
                .replaceAll(match ->
                        Matcher.quoteReplacement("[" + markdownImage(match.group(2)) + "](" + match.group(1) + ")"));
        return HTML_IMAGE.matcher(linked).replaceAll(match -> Matcher.quoteReplacement(markdownImage(match.group())));
    }

    private static String markdownImage(String tag) {
        Matcher src = HTML_SRC.matcher(tag);
        if (!src.find()) {
            return tag;
        }
        Matcher alt = HTML_ALT.matcher(tag);
        return "![" + (alt.find() ? alt.group(1).replace("]", "") : "") + "](" + src.group(1) + ")";
    }

    /** GitHub Actions badges read at most per text, so a README full of them does not flood GitHub with reads. */
    static final int WORKFLOW_BADGES = 8;

    /** The images of a text's GitHub Actions badges, outside its code, each once, the first {@link #WORKFLOW_BADGES}. */
    static List<String> workflowBadges(String body) {
        Set<String> images = new LinkedHashSet<>();
        Optional<String> fence = Optional.empty();
        for (String line : HTML_COMMENT.matcher(body).replaceAll("").split("\n")) {
            if (fence.isPresent()) {
                fence = closes(line, fence.get()) ? Optional.empty() : fence;
                continue;
            }
            Matcher opened = FENCE.matcher(line);
            if (opened.matches()) {
                fence = Optional.of(opened.group(1));
                continue;
            }
            Matcher matcher = INLINE.matcher(htmlImages(line));
            while (matcher.find() && images.size() < WORKFLOW_BADGES) {
                String image =
                        matcher.group("linkedImage") != null ? matcher.group("linkedImage") : matcher.group("image");
                if (image != null && image.startsWith(Browser.GITHUB) && image.contains("/badge.svg")) {
                    images.add(image);
                }
            }
        }
        return List.copyOf(images);
    }

    /** Whether an image is a badge: shields.io and its like, or any address that names a badge. */
    static boolean badge(String image) {
        String lower = image.toLowerCase(Locale.ROOT);
        return lower.contains("badge")
                || lower.startsWith("https://img.shields.io/")
                || lower.startsWith("https://badgen.net/");
    }

    /** Whether a line holds badges and nothing else, so it joins the line of badges next to it. */
    private static boolean badges(String line) {
        if (line.isBlank()) {
            return false;
        }
        line = htmlImages(line);
        Matcher matcher = INLINE.matcher(line.strip());
        StringBuilder rest = new StringBuilder();
        int from = 0;
        boolean any = false;
        while (matcher.find()) {
            String image = matcher.group("linkedImage") != null ? matcher.group("linkedImage") : matcher.group("image");
            if (image == null || !badge(image)) {
                return false;
            }
            any = true;
            rest.append(line.strip(), from, matcher.start());
            from = matcher.end();
        }
        rest.append(line.strip().substring(from));
        return any && rest.toString().isBlank();
    }

    private static String nested(String spaces) {
        return "  ".repeat(Math.min(4, spaces.length() / 2));
    }

    /**
     * Word wrap to {@code width} display columns. The first row starts with {@code first}, the next ones with
     * {@code rest}, so list items hang under their bullet. A word longer than a row is split across rows.
     */
    static List<String> wrap(String text, String first, String rest, int width) {
        return wrapped(text, first, rest, width).stream().map(Wrapped::text).toList();
    }

    /** A wrapped row and, for each of its characters, where it was in the text: -1 for the hang in front. */
    record Wrapped(String text, int[] source) {}

    static List<Wrapped> wrapped(String text, String first, String rest, int width) {
        List<Wrapped> rows = new ArrayList<>();
        StringBuilder current = new StringBuilder(first);
        List<Integer> source = new ArrayList<>(Collections.nCopies(first.length(), -1));
        int used = CharWidth.of(first);
        boolean empty = true;
        Matcher words = WORD.matcher(text);
        while (words.find()) {
            String word = words.group();
            int at = words.start();
            int wordWidth = CharWidth.of(word);
            if (!empty && used + 1 + wordWidth > width) {
                rows.add(wrappedRow(current, source));
                current = new StringBuilder(rest);
                source = new ArrayList<>(Collections.nCopies(rest.length(), -1));
                used = CharWidth.of(rest);
                empty = true;
            }
            if (!empty) {
                current.append(' ');
                source.add(at - 1);
                used++;
            }
            int from = 0;
            while (width - used > 0 && wider(word, from, width - used)) {
                int to = fitting(word, from, width - used);
                if (to == from) {
                    break;
                }
                current.append(word, from, to);
                for (int index = from; index < to; index++) {
                    source.add(at + index);
                }
                rows.add(wrappedRow(current, source));
                current = new StringBuilder(rest);
                source = new ArrayList<>(Collections.nCopies(rest.length(), -1));
                used = CharWidth.of(rest);
                from = to;
            }
            current.append(word, from, word.length());
            for (int index = from; index < word.length(); index++) {
                source.add(at + index);
            }
            used += from == 0 ? wordWidth : CharWidth.of(word.substring(from));
            if (from < word.length()) {
                empty = false;
            }
        }
        if (!empty || rows.isEmpty()) {
            rows.add(wrappedRow(current, source));
        }
        return rows;
    }

    private static Wrapped wrappedRow(StringBuilder current, List<Integer> source) {
        String text = current.toString().stripTrailing();
        int[] where = new int[text.length()];
        for (int index = 0; index < where.length; index++) {
            where[index] = source.get(index);
        }
        return new Wrapped(text, where);
    }

    /** Splits a line that must keep its spaces, such as code, into rows of at most {@code width} columns. */
    static List<String> split(String line, int width) {
        List<String> rows = new ArrayList<>();
        int from = 0;
        while (wider(line, from, width)) {
            int to = fitting(line, from, width);
            if (to == from) {
                break;
            }
            rows.add(line.substring(from, to));
            from = to;
        }
        rows.add(line.substring(from));
        return rows;
    }

    /**
     * Whether {@code text} takes more than {@code width} columns past {@code from}. A long line, such as a minified file,
     * is asked once per row it fills: a short stretch nearly always tells, so the rest of the line is not measured.
     */
    private static boolean wider(String text, int from, int width) {
        int stretch = from + 8 * Math.max(1, width);
        if (stretch < text.length() && CharWidth.of(text.substring(from, stretch)) > 2 * Math.max(1, width)) {
            return true;
        }
        return CharWidth.of(text.substring(from)) > width;
    }

    /** Where the longest part of {@code text} from {@code from} that fits in {@code width} columns ends. */
    private static int fitting(String text, int from, int width) {
        int used = 0;
        int index = from;
        while (index < text.length()) {
            int next = index + Character.charCount(text.codePointAt(index));
            used += CharWidth.of(text.substring(index, next));
            if (used > width) {
                break;
            }
            index = next;
        }
        return index;
    }
}
