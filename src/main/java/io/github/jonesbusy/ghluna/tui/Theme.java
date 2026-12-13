package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.style.Color;
import java.util.function.Function;

/**
 * Colours of the UI. Monochrome when {@code NO_COLOR} is set or {@code TERM=dumb}; every status also carries a symbol,
 * so nothing depends on colour alone.
 *
 * @param color whether to use colours
 */
public record Theme(boolean color) {

    public static final Theme COLOR = new Theme(true);
    public static final Theme MONO = new Theme(false);

    public static Theme detect(Function<String, String> env) {
        String noColor = env.apply("NO_COLOR");
        if (noColor != null && !noColor.isEmpty()) {
            return MONO;
        }
        return "dumb".equals(env.apply("TERM")) ? MONO : COLOR;
    }

    /** Titles and the app name. */
    public Color accent() {
        return color ? Color.CYAN : Color.RESET;
    }

    public Color success() {
        return color ? Color.GREEN : Color.RESET;
    }

    public Color warning() {
        return color ? Color.YELLOW : Color.RESET;
    }

    public Color error() {
        return color ? Color.RED : Color.RESET;
    }

    /** Panel borders. */
    public Color border() {
        return color ? Color.DARK_GRAY : Color.RESET;
    }
}
