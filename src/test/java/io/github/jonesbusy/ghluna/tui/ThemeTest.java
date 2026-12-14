package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.style.Color;
import dev.tamboui.style.Modifier;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ThemeTest {

    @Test
    void depthFollowsTheTerminal() {
        assertEquals(Theme.RGB, Theme.detect(Map.of("TERM", "xterm-256color", "COLORTERM", "truecolor")::get));
        assertEquals(Theme.RGB, Theme.detect(Map.of("TERM", "tmux-256color", "COLORTERM", "24bit")::get));
        assertEquals(Theme.INDEXED, Theme.detect(Map.of("TERM", "xterm-256color")::get));
        assertEquals(Theme.ANSI, Theme.detect(Map.of("TERM", "xterm")::get));
        assertEquals(Theme.ANSI, Theme.detect(Map.<String, String>of()::get));
    }

    @Test
    void everyColourDepthHasColours() {
        for (Theme theme : new Theme[] {Theme.RGB, Theme.INDEXED, Theme.ANSI}) {
            assertNotEquals(Color.RESET, theme.success(), theme.toString());
            assertNotEquals(Color.RESET, theme.accent(), theme.toString());
        }
    }

    @Test
    void monochromeWithNoColorOrDumbTerminal() {
        assertEquals(Theme.MONO, Theme.detect(Map.of("NO_COLOR", "1")::get));
        assertEquals(Theme.MONO, Theme.detect(Map.of("TERM", "dumb", "COLORTERM", "truecolor")::get));
        assertEquals(Color.RESET, Theme.MONO.error());
    }

    @Test
    void withoutColourChipsAndSelectionAreReversed() {
        assertTrue(Theme.MONO.keyChip().addModifiers().contains(Modifier.REVERSED));
        assertTrue(Theme.MONO.selected().addModifiers().contains(Modifier.REVERSED));
        assertTrue(Theme.MONO.activeTab().addModifiers().contains(Modifier.REVERSED));
    }

    @Test
    void emptyNoColorIsIgnored() {
        // https://no-color.org: only a non-empty value disables colour
        assertEquals(Theme.INDEXED, Theme.detect(Map.of("NO_COLOR", "", "TERM", "xterm-256color")::get));
    }
}
