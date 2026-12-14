package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import java.util.function.Function;

/**
 * Colours of the UI, at the depth the terminal supports: 24-bit, 256 colours, the 16 ANSI colours, or none when
 * {@code NO_COLOR} is set or {@code TERM=dumb}. Without colour, chips and the selection are drawn reversed, and every
 * status also carries a symbol, so nothing depends on colour alone.
 *
 * @param depth the colours the terminal can show
 */
public record Theme(Depth depth) {

    public enum Depth {
        MONO,
        ANSI,
        INDEXED,
        RGB
    }

    public static final Theme RGB = new Theme(Depth.RGB);
    public static final Theme INDEXED = new Theme(Depth.INDEXED);
    public static final Theme ANSI = new Theme(Depth.ANSI);
    public static final Theme MONO = new Theme(Depth.MONO);

    /** Inside tmux, 24-bit colour is trusted only when {@code COLORTERM} made it through. */
    public static Theme detect(Function<String, String> env) {
        String noColor = env.apply("NO_COLOR");
        if (noColor != null && !noColor.isEmpty()) {
            return MONO;
        }
        String term = env.apply("TERM");
        if ("dumb".equals(term)) {
            return MONO;
        }
        String colorTerm = env.apply("COLORTERM");
        if ("truecolor".equals(colorTerm) || "24bit".equals(colorTerm)) {
            return RGB;
        }
        return term != null && term.contains("256color") ? INDEXED : ANSI;
    }

    public boolean color() {
        return depth != Depth.MONO;
    }

    /** Titles, the focused tile and the active tab. */
    public Color accent() {
        return pick(Color.rgb(125, 196, 228), 117, Color.CYAN);
    }

    public Color success() {
        return pick(Color.rgb(134, 204, 140), 114, Color.GREEN);
    }

    public Color warning() {
        return pick(Color.rgb(230, 180, 80), 179, Color.YELLOW);
    }

    public Color error() {
        return pick(Color.rgb(235, 110, 100), 203, Color.RED);
    }

    /** Merged pull requests, as on GitHub. */
    public Color merged() {
        return pick(Color.rgb(180, 140, 230), 141, Color.MAGENTA);
    }

    /** Borders of the tiles that do not hold the selection. */
    public Color border() {
        return pick(Color.rgb(75, 85, 99), 240, Color.DARK_GRAY);
    }

    /** Labels and secondary text. */
    public Color muted() {
        return pick(Color.rgb(140, 150, 165), 245, Color.GRAY);
    }

    /** The header and its band behind the tabs. */
    public Style band() {
        return color()
                ? Style.EMPTY.bg(pick(Color.rgb(30, 41, 59), 236, Color.BLUE)).fg(Color.WHITE)
                : Style.EMPTY;
    }

    public Style brand() {
        return band().fg(accent()).bold();
    }

    public Style activeTab() {
        return color()
                ? Style.EMPTY.bg(accent()).fg(Color.BLACK).bold()
                : Style.EMPTY.reversed().bold();
    }

    public Style inactiveTab() {
        return color() ? band().fg(pick(Color.rgb(160, 175, 190), 250, Color.WHITE)) : Style.EMPTY;
    }

    /** A key in the status bar, drawn as a chip. */
    public Style keyChip() {
        return color()
                ? Style.EMPTY
                        .bg(pick(Color.rgb(45, 105, 160), 25, Color.BLUE))
                        .fg(Color.WHITE)
                        .bold()
                : Style.EMPTY.reversed().bold();
    }

    /** What a key does, after its chip. */
    public Style keyLabel() {
        return color() ? Style.EMPTY.fg(muted()) : Style.EMPTY;
    }

    /** The row under the cursor. The 16 colours have no quiet background, so they reverse it like no colour. */
    public Style selected() {
        return switch (depth) {
            case RGB -> Style.EMPTY.bg(Color.rgb(40, 62, 86)).bold();
            case INDEXED -> Style.EMPTY.bg(Color.indexed(237)).bold();
            case ANSI, MONO -> Style.EMPTY.reversed().bold();
        };
    }

    public Style label() {
        return color() ? Style.EMPTY.fg(muted()) : Style.EMPTY.dim();
    }

    private Color pick(Color rgb, int indexed, Color ansi) {
        return switch (depth) {
            case RGB -> rgb;
            case INDEXED -> Color.indexed(indexed);
            case ANSI -> ansi;
            case MONO -> Color.RESET;
        };
    }
}
