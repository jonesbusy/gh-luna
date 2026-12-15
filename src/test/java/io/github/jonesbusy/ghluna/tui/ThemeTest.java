package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.style.Color;
import dev.tamboui.style.Modifier;
import java.util.Map;
import java.util.Optional;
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

    @Test
    void thePaletteIsPickedByName() {
        assertEquals(
                Palette.DRACULA,
                Theme.detect(Map.of("COLORTERM", "truecolor", "GH_LUNA_THEME", " Dracula ")::get)
                        .palette());
        assertEquals(
                Palette.DEFAULT,
                Theme.detect(Map.of("GH_LUNA_THEME", "no-such-look")::get).palette());
        assertEquals(
                Palette.DEFAULT, Theme.detect(Map.<String, String>of()::get).palette());
    }

    @Test
    void everyPaletteHasItsOwnName() {
        assertEquals(
                Palette.ALL.size(),
                Palette.ALL.stream().map(Palette::name).distinct().count());
        for (Palette palette : Palette.ALL) {
            assertEquals(Optional.of(palette), Palette.named(palette.name()));
        }
    }

    @Test
    void twentyFourBitShowsThePaletteAsItIs() {
        Theme theme = new Theme(Theme.Depth.RGB, Palette.DRACULA);
        assertEquals(Color.rgb(0xBD, 0x93, 0xF9), theme.accent());
        assertEquals(Color.rgb(0x50, 0xFA, 0x7B), theme.success());
    }

    @Test
    void twoHundredFiftySixColoursUseTheNearestMatch() {
        assertEquals(16, Theme.nearestIndexed(0x000000));
        assertEquals(231, Theme.nearestIndexed(0xFFFFFF));
        assertEquals(196, Theme.nearestIndexed(0xFF0000));
        assertEquals(244, Theme.nearestIndexed(0x808080), "a grey goes to the grey ramp");
        assertEquals(Color.indexed(Theme.nearestIndexed(Palette.LUNA.accent())), Theme.INDEXED.accent());
    }

    @Test
    void sixteenColoursKeepOneColourPerRole() {
        Theme theme = new Theme(Theme.Depth.ANSI, Palette.DRACULA);
        assertEquals(Color.RED, theme.error());
        assertEquals(Color.GREEN, theme.success());
    }

    @Test
    void aPaletteNeedsEveryColour() {
        Palette.Builder partial = Palette.builder("half").accent(0x123456);
        assertThrows(IllegalStateException.class, partial::build);
        assertThrows(
                IllegalArgumentException.class, () -> Palette.builder("bad").accent(0x1000000));
    }
}
