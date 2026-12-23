package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.style.Color;
import dev.tamboui.style.Style;
import java.util.Optional;
import java.util.function.Function;

/**
 * Colours of the UI: a {@link Palette}, drawn at the depth the terminal supports. 24-bit shows the palette as it is, 256
 * colours its nearest match, and the 16 ANSI colours one colour per role. With {@code NO_COLOR} or {@code TERM=dumb}
 * the screen is monochrome: chips and the selection are drawn reversed, and every status also carries a symbol, so
 * nothing depends on colour alone.
 *
 * @param depth the colours the terminal can show
 * @param palette the look, picked with {@code GH_LUNA_THEME}
 */
public record Theme(Depth depth, Palette palette) {

    public enum Depth {
        MONO,
        ANSI,
        INDEXED,
        RGB
    }

    /** The variable that names the palette, such as {@code dracula}. */
    public static final String THEME_VARIABLE = "GH_LUNA_THEME";

    public static final Theme RGB = new Theme(Depth.RGB);
    public static final Theme INDEXED = new Theme(Depth.INDEXED);
    public static final Theme ANSI = new Theme(Depth.ANSI);
    public static final Theme MONO = new Theme(Depth.MONO);

    public Theme(Depth depth) {
        this(depth, Palette.DEFAULT);
    }

    /**
     * The depth from the terminal and the palette from {@code GH_LUNA_THEME}; an unknown name keeps the default. Inside
     * tmux, 24-bit colour is trusted only when {@code COLORTERM} made it through.
     */
    public static Theme detect(Function<String, String> env) {
        Palette palette = Palette.named(env.apply(THEME_VARIABLE)).orElse(Palette.DEFAULT);
        return new Theme(depth(env), palette);
    }

    private static Depth depth(Function<String, String> env) {
        String noColor = env.apply("NO_COLOR");
        if (noColor != null && !noColor.isEmpty()) {
            return Depth.MONO;
        }
        String term = env.apply("TERM");
        if ("dumb".equals(term)) {
            return Depth.MONO;
        }
        String colorTerm = env.apply("COLORTERM");
        if ("truecolor".equals(colorTerm) || "24bit".equals(colorTerm)) {
            return Depth.RGB;
        }
        return term != null && term.contains("256color") ? Depth.INDEXED : Depth.ANSI;
    }

    public boolean color() {
        return depth != Depth.MONO;
    }

    /** Titles, the focused tile and the active tab. */
    public Color accent() {
        return pick(palette.accent(), Color.CYAN);
    }

    public Color success() {
        return pick(palette.success(), Color.GREEN);
    }

    public Color warning() {
        return pick(palette.warning(), Color.YELLOW);
    }

    public Color error() {
        return pick(palette.error(), Color.RED);
    }

    /** Merged pull requests, as on GitHub. */
    public Color merged() {
        return pick(palette.merged(), Color.MAGENTA);
    }

    /** Borders of the tiles that do not hold the selection. */
    public Color border() {
        return pick(palette.border(), Color.DARK_GRAY);
    }

    /** Labels and secondary text. */
    public Color muted() {
        return pick(palette.muted(), Color.GRAY);
    }

    /** Names the user acts on: a branch, a repository, an upstream. */
    public Color reference() {
        return pick(palette.reference(), Color.CYAN);
    }

    /** A branch the clone has here, in the branch picker. */
    public Color localBranch() {
        return success();
    }

    /** A branch another worktree has checked out, which git keeps from deletion. */
    public Color worktreeBranch() {
        return number();
    }

    /**
     * The remote at {@code index} among a clone's remotes sorted by name: each remote keeps one colour in every row, so
     * origin and upstream tell apart at a glance. The name is always written too, so no colour reads the same.
     */
    public Color remote(int index) {
        return switch (Math.floorMod(index, 4)) {
            case 0 -> reference();
            case 1 -> restricted();
            case 2 -> type();
            default -> keyword();
        };
    }

    /** A lane of the commit graph: it keeps its colour from its first commit to its last. */
    public Color lane(int index) {
        return switch (Math.floorMod(index, 5)) {
            case 0 -> reference();
            case 1 -> number();
            case 2 -> string();
            case 3 -> type();
            default -> pick(palette.function(), Color.BLUE);
        };
    }

    /** What only some can see: a private repository. */
    public Color restricted() {
        return pick(palette.restricted(), Color.MAGENTA);
    }

    /**
     * A label in GitHub's colour, as its text. GitHub draws the colour as a badge behind dark or light text; here it is
     * the text on a dark screen, so a colour too dark to read is lightened first. The 16 colours and no colour show
     * the label as secondary text.
     */
    public Style labelColor(Optional<Integer> rgb) {
        if (rgb.isEmpty() || depth == Depth.ANSI || depth == Depth.MONO) {
            return label();
        }
        return Style.EMPTY.fg(pick(readable(rgb.get()), Color.GRAY));
    }

    /** The lowest relative luminance a label's colour keeps as text: below it, it is mixed with white. */
    static final double LABEL_LUMINANCE = 0.15;

    /** {@code rgb} mixed with white in small steps until it is light enough to read on a dark background. */
    static int readable(int rgb) {
        int mixed = rgb;
        for (int step = 1; luminance(mixed) < LABEL_LUMINANCE && step <= 10; step++) {
            mixed = mix(rgb, 0xFFFFFF, step / 10.0);
        }
        return mixed;
    }

    private static int mix(int rgb, int other, double share) {
        int red = (int) Math.round(((rgb >> 16) & 0xFF) * (1 - share) + ((other >> 16) & 0xFF) * share);
        int green = (int) Math.round(((rgb >> 8) & 0xFF) * (1 - share) + ((other >> 8) & 0xFF) * share);
        int blue = (int) Math.round((rgb & 0xFF) * (1 - share) + (other & 0xFF) * share);
        return (red << 16) | (green << 8) | blue;
    }

    /** The WCAG relative luminance, from 0 for black to 1 for white. */
    static double luminance(int rgb) {
        return 0.2126 * linear((rgb >> 16) & 0xFF) + 0.7152 * linear((rgb >> 8) & 0xFF) + 0.0722 * linear(rgb & 0xFF);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    // The file viewer's tokens

    public Color keyword() {
        return pick(palette.keyword(), Color.CYAN);
    }

    public Color string() {
        return pick(palette.string(), Color.GREEN);
    }

    public Color number() {
        return pick(palette.number(), Color.YELLOW);
    }

    public Color type() {
        return pick(palette.type(), Color.MAGENTA);
    }

    public Color function() {
        return pick(palette.function(), Color.CYAN);
    }

    /** The header and its band behind the tabs. */
    public Style band() {
        return color()
                ? Style.EMPTY.bg(pick(palette.band(), Color.BLUE)).fg(pick(palette.bandText(), Color.WHITE))
                : Style.EMPTY;
    }

    public Style brand() {
        return band().fg(accent()).bold();
    }

    public Style activeTab() {
        return color()
                ? Style.EMPTY.bg(accent()).fg(pick(palette.band(), Color.BLACK)).bold()
                : Style.EMPTY.reversed().bold();
    }

    public Style inactiveTab() {
        return color() ? band() : Style.EMPTY;
    }

    /** A key in the status bar, drawn as a chip. */
    public Style keyChip() {
        return color()
                ? Style.EMPTY
                        .bg(pick(palette.chip(), Color.BLUE))
                        .fg(pick(palette.chipText(), Color.WHITE))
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
            case RGB, INDEXED ->
                Style.EMPTY.bg(pick(palette.selection(), Color.RESET)).bold();
            case ANSI, MONO -> Style.EMPTY.reversed().bold();
        };
    }

    public Style label() {
        return color() ? Style.EMPTY.fg(muted()) : Style.EMPTY.dim();
    }

    private Color pick(int rgb, Color ansi) {
        return switch (depth) {
            case RGB -> Color.rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
            case INDEXED -> Color.indexed(nearestIndexed(rgb));
            case ANSI -> ansi;
            case MONO -> Color.RESET;
        };
    }

    /** The six levels of each channel in the 256-colour cube (indexes 16 to 231). */
    private static final int[] CUBE = {0, 95, 135, 175, 215, 255};

    /**
     * The nearest of the 256 colours: the closest in the colour cube or on the grey ramp (232 to 255), whichever is
     * nearer. The first 16 are left out, since terminals redefine them.
     */
    static int nearestIndexed(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        int r = nearestLevel(red);
        int g = nearestLevel(green);
        int b = nearestLevel(blue);
        int cube = 16 + 36 * r + 6 * g + b;
        int cubeDistance = distance(red, green, blue, CUBE[r], CUBE[g], CUBE[b]);
        int average = (red + green + blue) / 3;
        int step = Math.min(23, Math.max(0, Math.round((average - 8) / 10f)));
        int grey = 8 + 10 * step;
        int greyDistance = distance(red, green, blue, grey, grey, grey);
        return greyDistance < cubeDistance ? 232 + step : cube;
    }

    private static int nearestLevel(int channel) {
        int best = 0;
        for (int level = 1; level < CUBE.length; level++) {
            if (Math.abs(CUBE[level] - channel) < Math.abs(CUBE[best] - channel)) {
                best = level;
            }
        }
        return best;
    }

    private static int distance(int r1, int g1, int b1, int r2, int g2, int b2) {
        return (r1 - r2) * (r1 - r2) + (g1 - g2) * (g1 - g2) + (b1 - b2) * (b1 - b2);
    }
}
