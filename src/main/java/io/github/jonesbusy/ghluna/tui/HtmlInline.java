package io.github.jonesbusy.ghluna.tui;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The inline HTML a line of {@link CommentText} may hold, written as the Markdown it stands for: {@code <a href>} as a
 * link, {@code <code>} as a code span, {@code <b>}, {@code <em>}, {@code <kbd>}, {@code <sub>} and the like as their text
 * (the layout drops emphasis marks too), a number raised or lowered after a word in the characters Unicode has for it
 * ({@code 10²}, {@code H₂O}), and its character references decoded once. What a decode gives is never read again:
 * each character the layout would take for a mark comes out as a stand-in, a Unicode noncharacter of the same width,
 * that {@link #restore} turns back once the line is laid out. Markdown code spans keep their tags and references as
 * typed, as on GitHub.
 */
final class HtmlInline {

    /** The first stand-in: a noncharacter, which no text should hold and {@link #strip} removes from any that does. */
    private static final char FIRST = '\uFDD0';

    /** The characters the layout reads as marks, each at the offset of its stand-in after {@link #FIRST}. */
    private static final String MARKS = "<>*_`[]()~#!&|\\@:/";

    /** Stand in for the start and the end of deleted text until {@link CommentText#marked} marks it as struck. */
    static final char STRIKE = '\uFDED';

    static final char UNSTRIKE = '\uFDEE';

    private static final Set<String> DELETED = Set.of("del", "s", "strike");

    /** An opening or closing tag this class lays out; the bound keeps a line full of {@code <} linear. */
    private static final Pattern TAG = Pattern.compile(
            "<(/?)(a|code|b|strong|em|i|sub|sup|kbd|samp|var|tt|small|big|span|font|u|ins|s|del|strike|mark"
                    + "|picture|source|center|g-emoji)(?![\\w-])([^<>]{0,2000})>",
            Pattern.CASE_INSENSITIVE);

    /** What {@code <sup>} or {@code <sub>} holds when Unicode has a raised and a lowered form of it. */
    private static final Pattern SHIFTED = Pattern.compile("([0-9+=()-]{1,20})</su[bp]\\s*>", Pattern.CASE_INSENSITIVE);

    private static final String LEVEL = "0123456789+-=()";
    private static final String RAISED = "⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾";
    private static final String LOWERED = "₀₁₂₃₄₅₆₇₈₉₊₋₌₍₎";

    private static final Pattern ANY_TAG = Pattern.compile("</?[A-Za-z][\\w-]*(?:\\s[^<>]{0,2000})?/?>");

    private static final Pattern CODE_END = Pattern.compile("</code\\s*>", Pattern.CASE_INSENSITIVE);

    private static final Pattern LINK_END = Pattern.compile("</a\\s*>", Pattern.CASE_INSENSITIVE);

    private static final Pattern HREF =
            Pattern.compile("(?:^|\\s)href\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s\"'>]+))", Pattern.CASE_INSENSITIVE);

    private static final Pattern SCHEME = Pattern.compile("([A-Za-z][A-Za-z0-9+.-]*):");

    private static final Set<String> SAFE_SCHEMES = Set.of("http", "https", "mailto");

    private static final Pattern ENTITY =
            Pattern.compile("&(?:#([0-9]{1,8})|#[xX]([0-9a-fA-F]{1,8})|([A-Za-z][A-Za-z0-9]{1,31}));");

    private static final Map<String, String> NAMED = Map.ofEntries(
            Map.entry("amp", "&"),
            Map.entry("lt", "<"),
            Map.entry("gt", ">"),
            Map.entry("quot", "\""),
            Map.entry("apos", "'"),
            Map.entry("nbsp", "\u00A0"),
            Map.entry("ensp", " "),
            Map.entry("emsp", " "),
            Map.entry("thinsp", " "),
            Map.entry("shy", ""),
            Map.entry("ndash", "–"),
            Map.entry("mdash", "—"),
            Map.entry("hellip", "…"),
            Map.entry("lsquo", "‘"),
            Map.entry("rsquo", "’"),
            Map.entry("sbquo", "‚"),
            Map.entry("ldquo", "“"),
            Map.entry("rdquo", "”"),
            Map.entry("bdquo", "„"),
            Map.entry("laquo", "«"),
            Map.entry("raquo", "»"),
            Map.entry("lsaquo", "‹"),
            Map.entry("rsaquo", "›"),
            Map.entry("bull", "•"),
            Map.entry("middot", "·"),
            Map.entry("prime", "′"),
            Map.entry("dagger", "†"),
            Map.entry("copy", "©"),
            Map.entry("reg", "®"),
            Map.entry("trade", "™"),
            Map.entry("deg", "°"),
            Map.entry("times", "×"),
            Map.entry("divide", "÷"),
            Map.entry("plusmn", "±"),
            Map.entry("minus", "−"),
            Map.entry("le", "≤"),
            Map.entry("ge", "≥"),
            Map.entry("ne", "≠"),
            Map.entry("larr", "←"),
            Map.entry("rarr", "→"),
            Map.entry("uarr", "↑"),
            Map.entry("darr", "↓"),
            Map.entry("harr", "↔"),
            Map.entry("check", "✓"),
            Map.entry("para", "¶"),
            Map.entry("sect", "§"),
            Map.entry("euro", "€"),
            Map.entry("pound", "£"),
            Map.entry("yen", "¥"),
            Map.entry("cent", "¢"));

    private HtmlInline() {}

    /** The line with its inline HTML as Markdown and its references decoded, what they gave standing in for itself. */
    static String apply(String line, CommentText.Links links) {
        if (line.indexOf('<') < 0 && line.indexOf('&') < 0) {
            return line;
        }
        return new Scan(line, links).run(0, line.length());
    }

    /** The text with its stand-ins turned back into the characters they stand for. */
    static String restore(String text) {
        int first = firstStandIn(text);
        if (first < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text);
        for (int index = first; index < out.length(); index++) {
            char c = out.charAt(index);
            if (c >= FIRST && c < FIRST + MARKS.length()) {
                out.setCharAt(index, MARKS.charAt(c - FIRST));
            }
        }
        return out.toString();
    }

    /** The text without any stand-in, so none it brings is ever taken for one. */
    static String strip(String text) {
        if (firstStandIn(text) < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        text.chars().filter(c -> c < FIRST || c > '\uFDEF').forEach(c -> out.append((char) c));
        return out.toString();
    }

    /** The text with each character the layout reads as a mark replaced by its stand-in. */
    static String protect(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            int mark = MARKS.indexOf(c);
            out.append(mark < 0 ? c : (char) (FIRST + mark));
        }
        return out.toString();
    }

    /** The text with its character references decoded, as they are; unknown ones stay as typed. */
    static String decode(String text) {
        if (text.indexOf('&') < 0) {
            return text;
        }
        StringBuilder out = new StringBuilder(text.length());
        Matcher matcher = ENTITY.matcher(text);
        int from = 0;
        while (matcher.find()) {
            Optional<String> decoded = entity(matcher);
            if (decoded.isPresent()) {
                out.append(text, from, matcher.start()).append(decoded.get());
                from = matcher.end();
            }
        }
        return out.append(text, from, text.length()).toString();
    }

    /** The text of the HTML tags in it removed, as code shows no formatting. */
    static String untagged(String text) {
        return text.indexOf('<') < 0 ? text : ANY_TAG.matcher(text).replaceAll("");
    }

    private static int firstStandIn(String text) {
        for (int index = 0; index < text.length(); index++) {
            char c = text.charAt(index);
            if (c >= FIRST && c <= '\uFDEF') {
                return index;
            }
        }
        return -1;
    }

    private static Optional<String> entity(Matcher matcher) {
        if (matcher.group(3) != null) {
            return Optional.ofNullable(NAMED.get(matcher.group(3)));
        }
        long code = matcher.group(1) != null ? Long.parseLong(matcher.group(1)) : Long.parseLong(matcher.group(2), 16);
        return Optional.of(character(code));
    }

    /** A numeric reference's character; one that would reach the terminal as anything but text reads as U+FFFD. */
    private static String character(long code) {
        if (code == '\t' || code == '\n' || code == '\r') {
            return " ";
        }
        boolean unsafe = code == 0
                || code > Character.MAX_CODE_POINT
                || (code >= Character.MIN_SURROGATE && code <= Character.MAX_SURROGATE)
                || (code >= FIRST && code <= '\uFDEF')
                || (code < Character.MIN_SUPPLEMENTARY_CODE_POINT && TerminalText.unsafe((char) code));
        return unsafe ? "\uFFFD" : Character.toString((int) code);
    }

    /** One pass over a line, remembering where a closing tag was looked for in vain so no search is repeated. */
    private static final class Scan {

        private final String line;
        private final CommentText.Links links;
        private int noCodeEnd = Integer.MAX_VALUE;
        private int noLinkEnd = Integer.MAX_VALUE;

        Scan(String line, CommentText.Links links) {
            this.line = line;
            this.links = links;
        }

        String run(int from, int to) {
            StringBuilder out = new StringBuilder(to - from);
            Matcher tag = TAG.matcher(line);
            Matcher entity = ENTITY.matcher(line);
            int at = from;
            while (at < to) {
                char c = line.charAt(at);
                if (c == '`') {
                    int run = at;
                    while (run < to && line.charAt(run) == '`') {
                        run++;
                    }
                    String ticks = line.substring(at, run);
                    int close = CommentText.closingTicks(line, ticks, run);
                    if (close >= 0 && close + ticks.length() <= to) {
                        // A Markdown code span keeps its tags and references as typed
                        out.append(line, at, close + ticks.length());
                        at = close + ticks.length();
                    } else {
                        // A run no span closes goes, as the layout drops it anyway, so no backtick here pairs with one
                        // of ours
                        at = run;
                    }
                    continue;
                }
                if (c == '&' && entity.region(at, to).lookingAt()) {
                    Optional<String> decoded = entity(entity);
                    if (decoded.isPresent()) {
                        out.append(protect(decoded.get()));
                        at = entity.end();
                        continue;
                    }
                }
                if (c == '<' && tag.region(at, to).lookingAt()) {
                    at = tag(tag, to, out);
                    continue;
                }
                out.append(c);
                at++;
            }
            return out.toString();
        }

        /** Lays out the tag {@code tag} matched; where the scan goes on. */
        private int tag(Matcher tag, int to, StringBuilder out) {
            boolean closing = !tag.group(1).isEmpty();
            String name = tag.group(2).toLowerCase(Locale.ROOT);
            String attributes = tag.group(3);
            int end = tag.end();
            if (DELETED.contains(name)) {
                out.append(closing ? UNSTRIKE : STRIKE);
                return end;
            }
            if (!closing && name.startsWith("su")) {
                return shifted(name.equals("sup") ? RAISED : LOWERED, end, to, out);
            }
            if (closing || !(name.equals("a") || name.equals("code"))) {
                return end;
            }
            boolean code = name.equals("code");
            if (end >= (code ? noCodeEnd : noLinkEnd)) {
                return end;
            }
            Matcher close = (code ? CODE_END : LINK_END).matcher(line).region(end, to);
            if (!close.find()) {
                // An element left open loses its tag, never its text; only a search to the line's end is remembered
                if (to < line.length()) {
                    return end;
                }
                if (code) {
                    noCodeEnd = end;
                } else {
                    noLinkEnd = end;
                }
                return end;
            }
            String inside = line.substring(end, close.start());
            if (code) {
                String text = protect(decode(untagged(inside)));
                if (!text.isEmpty()) {
                    out.append('`').append(text).append('`');
                }
            } else {
                Optional<String> worded = worded(inside);
                String text = worded.map(words -> new Scan(words, links).run(0, words.length()))
                        .orElseGet(() -> run(end, close.start()))
                        .replace("[", protect("["))
                        .replace("]", protect("]"));
                Optional<String> href = href(attributes);
                if (href.isPresent() && !text.isBlank()) {
                    out.append('[').append(text).append("](").append(href.get()).append(')');
                } else {
                    out.append(text);
                }
            }
            return close.end();
        }

        /** A raised or lowered number right after a word, which would read as part of it: {@code 10<sup>2</sup>}. */
        private int shifted(String shapes, int from, int to, StringBuilder out) {
            Matcher number = SHIFTED.matcher(line).region(from, to);
            if (out.isEmpty() || Character.isWhitespace(out.charAt(out.length() - 1)) || !number.lookingAt()) {
                return from;
            }
            number.group(1).chars().forEach(c -> out.append(shapes.charAt(LEVEL.indexOf(c))));
            return number.end();
        }

        /**
         * A link's content with its images as their words, when it holds more than one image: a Markdown link cannot hold
         * both. An image that says what the text beside it does, as a contributor's picture over their name, goes.
         */
        private static Optional<String> worded(String inside) {
            Matcher image = CommentText.HTML_IMAGE.matcher(inside);
            if (!image.find()) {
                return Optional.empty();
            }
            String beside = words(CommentText.HTML_IMAGE.matcher(inside).replaceAll(" "));
            if (beside.isEmpty() && !image.find()) {
                return Optional.empty();
            }
            String worded = CommentText.HTML_IMAGE.matcher(inside).replaceAll(match -> {
                Matcher alt = CommentText.HTML_ALT.matcher(match.group());
                String words = alt.find() ? words(alt.group(1)) : "";
                return words.equalsIgnoreCase(beside) ? " " : Matcher.quoteReplacement(" " + protect(words) + " ");
            });
            return Optional.of(words(worded).isEmpty() ? "image" : worded.strip());
        }

        private static String words(String text) {
            return decode(untagged(text)).strip().replaceAll("\\s+", " ");
        }

        /**
         * Whether a link's address may read as one: a web or mail address, or one in the repository, which reads as a
         * Markdown link's does; never a script, data or other scheme a browser would run, nor nothing.
         */
        private static boolean safe(String target) {
            if (target.isEmpty() || target.chars().anyMatch(c -> c < ' ' || c == 0x7f)) {
                return false;
            }
            Matcher scheme = SCHEME.matcher(target);
            return !scheme.lookingAt() || SAFE_SCHEMES.contains(scheme.group(1).toLowerCase(Locale.ROOT));
        }

        /** The address of a link's tag, written so a Markdown link takes it whole; empty when no link may open it. */
        private Optional<String> href(String attributes) {
            Matcher matcher = HREF.matcher(attributes);
            if (!matcher.find()) {
                return Optional.empty();
            }
            String value = matcher.group(1) != null
                    ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2) : matcher.group(3);
            String target = decode(value).strip();
            if (!safe(links.resolve(target))) {
                return Optional.empty();
            }
            StringBuilder out = new StringBuilder(target.length());
            for (char c : target.toCharArray()) {
                switch (c) {
                    case ' ' -> out.append("%20");
                    case '(' -> out.append("%28");
                    case ')' -> out.append("%29");
                    case '<' -> out.append("%3C");
                    case '>' -> out.append("%3E");
                    case '[' -> out.append("%5B");
                    case ']' -> out.append("%5D");
                    case '`' -> out.append("%60");
                    default -> out.append(c);
                }
            }
            return Optional.of(out.toString());
        }
    }
}
