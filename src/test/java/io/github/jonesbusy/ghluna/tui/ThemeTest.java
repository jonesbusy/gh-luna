package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.tamboui.style.Color;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThemeTest {

    @Test
    void colorByDefault() {
        assertEquals(Theme.COLOR, Theme.detect(Map.of("TERM", "xterm-256color")::get));
        assertNotEquals(Color.RESET, Theme.COLOR.success());
    }

    @Test
    void monochromeWithNoColorOrDumbTerminal() {
        assertEquals(Theme.MONO, Theme.detect(Map.of("NO_COLOR", "1")::get));
        assertEquals(Theme.MONO, Theme.detect(Map.of("TERM", "dumb")::get));
        assertEquals(Color.RESET, Theme.MONO.error());
    }

    @Test
    void emptyNoColorIsIgnored() {
        // https://no-color.org: only a non-empty value disables colour
        assertEquals(Theme.COLOR, Theme.detect(Map.of("NO_COLOR", "")::get));
    }
}
