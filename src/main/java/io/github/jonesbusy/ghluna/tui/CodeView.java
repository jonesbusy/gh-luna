package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.widgets.syntax.RegexSyntaxHighlighter;
import dev.tamboui.widgets.syntax.SyntaxTheme;
import dev.tamboui.widgets.syntax.TokenType;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * A file of the clone laid out for the viewer: its lines, coloured by TamboUI's highlighter in the colours of the
 * {@link Theme}, so a 256-colour, 16-colour or monochrome terminal gets a palette it can show. A file in a language the
 * highlighter does not know reads as plain text.
 */
final class CodeView {

    private static final RegexSyntaxHighlighter HIGHLIGHTER = RegexSyntaxHighlighter.defaults();

    /** File extensions, and a few whole names, by the highlighter's language id. */
    private static final Map<String, String> LANGUAGES = Map.ofEntries(
            Map.entry("java", "java"),
            Map.entry("kt", "kotlin"),
            Map.entry("kts", "kotlin"),
            Map.entry("xml", "xml"),
            Map.entry("pom", "xml"),
            Map.entry("html", "xml"),
            Map.entry("htm", "xml"),
            Map.entry("svg", "xml"),
            Map.entry("json", "json"),
            Map.entry("yaml", "yaml"),
            Map.entry("yml", "yaml"),
            Map.entry("properties", "properties"),
            Map.entry("py", "python"),
            Map.entry("js", "javascript"),
            Map.entry("mjs", "javascript"),
            Map.entry("cjs", "javascript"),
            Map.entry("ts", "typescript"),
            Map.entry("tsx", "typescript"),
            Map.entry("go", "go"),
            Map.entry("rs", "rust"),
            Map.entry("sh", "bash"),
            Map.entry("bash", "bash"),
            Map.entry("zsh", "bash"),
            Map.entry("envrc", "bash"),
            Map.entry("sql", "sql"),
            Map.entry("css", "css"));

    /** The last file coloured, by text and settings: each key press draws the screen again, the file has not changed. */
    private record Coloured(String text, String language, Theme theme, List<Line> lines) {}

    private static volatile Coloured last;

    private CodeView() {}

    /** The highlighter's language for a path, from its extension, or empty for plain text. */
    static Optional<String> language(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (name.equals("mvnw") || name.equals("gradlew")) {
            return Optional.of("bash");
        }
        int dot = name.lastIndexOf('.');
        String extension = dot < 0 ? name : name.substring(dot + 1);
        return Optional.ofNullable(LANGUAGES.get(extension));
    }

    /** One line per line of the text, tabs as four spaces, coloured when the language is known. */
    static List<Line> lines(String text, Optional<String> language, Theme theme) {
        // A file that ends with a line break has no last line to show
        String plain = TextEdit.normalised(text).replace("\t", "    ");
        if (plain.endsWith("\n")) {
            plain = plain.substring(0, plain.length() - 1);
        }
        String id = language.orElse("");
        Coloured cached = last;
        if (cached != null && cached.text().equals(plain) && cached.language().equals(id) && cached.theme() == theme) {
            return cached.lines();
        }
        List<String> rows = List.of(plain.split("\n", -1));
        List<Line> lines;
        if (language.isEmpty()) {
            lines = rows.stream().map(Line::from).toList();
        } else {
            List<Line> coloured = HIGHLIGHTER.highlight(plain, id, Style.EMPTY, syntaxTheme(theme));
            // The highlighter gives one line per line of text; anything else reads as plain text, never as a shift
            lines = coloured.size() == rows.size()
                    ? List.copyOf(coloured)
                    : rows.stream().map(Line::from).toList();
        }
        last = new Coloured(plain, id, theme, lines);
        return lines;
    }

    /** The token colours, taken from the theme: no colour leaves only bold keywords and dim comments. */
    static SyntaxTheme syntaxTheme(Theme theme) {
        SyntaxTheme.Builder builder = SyntaxTheme.builder();
        for (TokenType type : TokenType.values()) {
            builder.token(type, Style.EMPTY);
        }
        builder.token(TokenType.KEYWORD, Style.EMPTY.fg(theme.accent()).bold());
        builder.token(TokenType.COMMENT, theme.label().italic());
        if (theme.color()) {
            builder.token(TokenType.STRING, Style.EMPTY.fg(theme.success()));
            builder.token(TokenType.NUMBER, Style.EMPTY.fg(theme.warning()));
            builder.token(TokenType.CONSTANT, Style.EMPTY.fg(theme.warning()));
            builder.token(TokenType.TYPE, Style.EMPTY.fg(theme.merged()));
            builder.token(TokenType.ANNOTATION, Style.EMPTY.fg(theme.warning()));
            builder.token(TokenType.TAG, Style.EMPTY.fg(theme.accent()));
            builder.token(TokenType.ATTRIBUTE, Style.EMPTY.fg(theme.warning()));
            builder.token(TokenType.FUNCTION, Style.EMPTY.fg(theme.accent()));
        }
        return builder.build();
    }

    /** The plain text of a line, without its colours. */
    static String text(Line line) {
        StringBuilder text = new StringBuilder();
        line.spans().forEach(span -> text.append(span.content()));
        return text.toString();
    }

    /**
     * The part of {@code line} from display column {@code from}, at most {@code width} columns, with its colours. A
     * wide character cut by either edge is left out rather than split.
     */
    static Line slice(Line line, int from, int width) {
        List<Span> spans = new ArrayList<>();
        int column = 0;
        int used = 0;
        for (Span span : line.spans()) {
            StringBuilder kept = new StringBuilder();
            String content = span.content();
            int index = 0;
            while (index < content.length() && used < width) {
                int codePoint = content.codePointAt(index);
                int next = index + Character.charCount(codePoint);
                String character = content.substring(index, next);
                int cells = CharWidth.of(character);
                if (column >= from && used + cells <= width) {
                    kept.append(character);
                    used += cells;
                }
                column += cells;
                index = next;
            }
            if (!kept.isEmpty()) {
                spans.add(Span.styled(kept.toString(), span.style()));
            }
            if (used >= width) {
                break;
            }
        }
        return Line.from(spans);
    }
}
