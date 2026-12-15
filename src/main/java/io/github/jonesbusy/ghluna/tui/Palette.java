package io.github.jonesbusy.ghluna.tui;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The colours of one look, as 24-bit RGB values ({@code 0xRRGGBB}). {@link Theme} draws them at the depth the terminal
 * supports: as they are, as the nearest of the 256 colours, or as the 16 ANSI colours by role. A new look is one more
 * constant here, built with {@link #builder(String)} and added to {@link #ALL}; {@code GH_LUNA_THEME} picks it by name.
 *
 * @param name what {@code GH_LUNA_THEME} is set to, in lower case
 * @param accent titles, the focused tile, the active tab and links
 * @param success a passing check, an approval, a done change
 * @param warning something that needs the user: a proposal, a pending check
 * @param error a failing check, a failed change
 * @param merged merged pull requests, as on GitHub
 * @param border the tiles that do not hold the selection
 * @param muted labels and secondary text
 * @param reference names the user acts on: a branch, a repository, an upstream
 * @param restricted what only some can see: a private repository
 * @param band the background of the header
 * @param bandText the text of the header
 * @param chip the background of a key in the status bar
 * @param chipText the key on its chip
 * @param selection the background of the row under the cursor
 * @param keyword keywords in the file viewer
 * @param string strings in the file viewer
 * @param number numbers and constants in the file viewer
 * @param type types in the file viewer
 * @param function functions and tags in the file viewer
 */
public record Palette(
        String name,
        int accent,
        int success,
        int warning,
        int error,
        int merged,
        int border,
        int muted,
        int reference,
        int restricted,
        int band,
        int bandText,
        int chip,
        int chipText,
        int selection,
        int keyword,
        int string,
        int number,
        int type,
        int function) {

    /** The default: cool blues with bright statuses that are easy to tell apart, after Tokyo Night Moon. */
    public static final Palette LUNA = builder("luna")
            .accent(0x82AAFF)
            .success(0xC3E88D)
            .warning(0xFFC777)
            .error(0xFF757F)
            .merged(0xC099FF)
            .border(0x3B4261)
            .muted(0x828BB8)
            .reference(0x86E1FC)
            .restricted(0xFCA7EA)
            .band(0x1E2030)
            .bandText(0xC8D3F5)
            .chip(0x3E68D7)
            .chipText(0xFFFFFF)
            .selection(0x2F334D)
            .keyword(0xC099FF)
            .string(0xC3E88D)
            .number(0xFF966C)
            .type(0x65BCFF)
            .function(0x82AAFF)
            .build();

    /** The Dracula colours (draculatheme.com): purple and pink on a dark grey. */
    public static final Palette DRACULA = builder("dracula")
            .accent(0xBD93F9)
            .success(0x50FA7B)
            .warning(0xFFB86C)
            .error(0xFF5555)
            .merged(0xFF79C6)
            .border(0x44475A)
            .muted(0x6272A4)
            .reference(0x8BE9FD)
            .restricted(0xFF79C6)
            .band(0x21222C)
            .bandText(0xF8F8F2)
            .chip(0xBD93F9)
            .chipText(0x282A36)
            .selection(0x44475A)
            .keyword(0xFF79C6)
            .string(0xF1FA8C)
            .number(0xBD93F9)
            .type(0x8BE9FD)
            .function(0x50FA7B)
            .build();

    /** Catppuccin Mocha (catppuccin.com): soft pastels on a dark base. */
    public static final Palette CATPPUCCIN = builder("catppuccin")
            .accent(0x89B4FA)
            .success(0xA6E3A1)
            .warning(0xF9E2AF)
            .error(0xF38BA8)
            .merged(0xCBA6F7)
            .border(0x45475A)
            .muted(0x9399B2)
            .reference(0x94E2D5)
            .restricted(0xF5C2E7)
            .band(0x181825)
            .bandText(0xCDD6F4)
            .chip(0x89B4FA)
            .chipText(0x1E1E2E)
            .selection(0x313244)
            .keyword(0xCBA6F7)
            .string(0xA6E3A1)
            .number(0xFAB387)
            .type(0xF9E2AF)
            .function(0x89B4FA)
            .build();

    /** The colours gh-luna had first: muted blues on slate. */
    public static final Palette CLASSIC = builder("classic")
            .accent(0x7DC4E4)
            .success(0x86CC8C)
            .warning(0xE6B450)
            .error(0xEB6E64)
            .merged(0xB48CE6)
            .border(0x4B5563)
            .muted(0x8C96A5)
            .reference(0x9CCFD8)
            .restricted(0xE6A0C4)
            .band(0x1E293B)
            .bandText(0xA0AFBE)
            .chip(0x2D69A0)
            .chipText(0xFFFFFF)
            .selection(0x283E56)
            .keyword(0x7DC4E4)
            .string(0x86CC8C)
            .number(0xE6B450)
            .type(0xB48CE6)
            .function(0x7DC4E4)
            .build();

    /** Njord (github.com/mefechoel/njord), after Nord Deep: frost blues and arctic pastels on a deep slate. */
    public static final Palette NJORD = builder("njord")
            .accent(0x88C0D0)
            .success(0xA3BE8C)
            .warning(0xEBCB8B)
            .error(0xBF616A)
            .merged(0xB48EAD)
            .border(0x3B4252)
            .muted(0x78849B)
            .reference(0x8FBCBB)
            .restricted(0xD08770)
            .band(0x232731)
            .bandText(0xD8DEE9)
            .chip(0x88C0D0)
            .chipText(0x232731)
            .selection(0x3B4252)
            .keyword(0x81A1C1)
            .string(0xA3BE8C)
            .number(0xBF616A)
            .type(0x8FBCBB)
            .function(0x88C0D0)
            .build();

    /** Carbonfox from nightfox.nvim: IBM Carbon colours on near black. Its yellow is a teal, used here for warnings. */
    public static final Palette CARBONFOX = builder("carbonfox")
            .accent(0x78A9FF)
            .success(0x25BE6A)
            .warning(0x08BDBA)
            .error(0xEE5396)
            .merged(0xBE95FF)
            .border(0x525253)
            .muted(0x6E6F70)
            .reference(0x33B1FF)
            .restricted(0xFF7EB6)
            .band(0x161616)
            .bandText(0xF2F4F8)
            .chip(0x78A9FF)
            .chipText(0x161616)
            .selection(0x2A2A2A)
            .keyword(0xBE95FF)
            .string(0x25BE6A)
            .number(0x3DDBD9)
            .type(0x08BDBA)
            .function(0x78A9FF)
            .build();

    public static final Palette DEFAULT = LUNA;

    /** Every look {@code GH_LUNA_THEME} can name. */
    public static final List<Palette> ALL = List.of(LUNA, DRACULA, CATPPUCCIN, NJORD, CARBONFOX, CLASSIC);

    public Palette {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A palette needs a name");
        }
    }

    /** The palette with this name, ignoring case and spaces around it. */
    public static Optional<Palette> named(String name) {
        if (name == null) {
            return Optional.empty();
        }
        String wanted = name.strip().toLowerCase(Locale.ROOT);
        return ALL.stream().filter(palette -> palette.name().equals(wanted)).findFirst();
    }

    /** Starts a palette: every colour must be given before {@link Builder#build()}. */
    public static Builder builder(String name) {
        return new Builder(name);
    }

    /** Names each colour, so a new palette reads as a list of roles rather than seventeen numbers in a row. */
    public static final class Builder {

        private final String name;
        private final Map<String, Integer> colours = new HashMap<>();

        private Builder(String name) {
            this.name = name;
        }

        public Builder accent(int rgb) {
            return set("accent", rgb);
        }

        public Builder success(int rgb) {
            return set("success", rgb);
        }

        public Builder warning(int rgb) {
            return set("warning", rgb);
        }

        public Builder error(int rgb) {
            return set("error", rgb);
        }

        public Builder merged(int rgb) {
            return set("merged", rgb);
        }

        public Builder border(int rgb) {
            return set("border", rgb);
        }

        public Builder muted(int rgb) {
            return set("muted", rgb);
        }

        public Builder reference(int rgb) {
            return set("reference", rgb);
        }

        public Builder restricted(int rgb) {
            return set("restricted", rgb);
        }

        public Builder band(int rgb) {
            return set("band", rgb);
        }

        public Builder bandText(int rgb) {
            return set("bandText", rgb);
        }

        public Builder chip(int rgb) {
            return set("chip", rgb);
        }

        public Builder chipText(int rgb) {
            return set("chipText", rgb);
        }

        public Builder selection(int rgb) {
            return set("selection", rgb);
        }

        public Builder keyword(int rgb) {
            return set("keyword", rgb);
        }

        public Builder string(int rgb) {
            return set("string", rgb);
        }

        public Builder number(int rgb) {
            return set("number", rgb);
        }

        public Builder type(int rgb) {
            return set("type", rgb);
        }

        public Builder function(int rgb) {
            return set("function", rgb);
        }

        private Builder set(String role, int rgb) {
            if (rgb < 0 || rgb > 0xFFFFFF) {
                throw new IllegalArgumentException(role + " is not a 0xRRGGBB colour: " + Integer.toHexString(rgb));
            }
            colours.put(role, rgb);
            return this;
        }

        private int get(String role) {
            Integer rgb = colours.get(role);
            if (rgb == null) {
                throw new IllegalStateException("The palette " + name + " has no " + role + " colour");
            }
            return rgb;
        }

        public Palette build() {
            return new Palette(
                    name,
                    get("accent"),
                    get("success"),
                    get("warning"),
                    get("error"),
                    get("merged"),
                    get("border"),
                    get("muted"),
                    get("reference"),
                    get("restricted"),
                    get("band"),
                    get("bandText"),
                    get("chip"),
                    get("chipText"),
                    get("selection"),
                    get("keyword"),
                    get("string"),
                    get("number"),
                    get("type"),
                    get("function"));
        }
    }
}
