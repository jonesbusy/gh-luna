package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.process.Executables;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ClipboardTest {

    @Test
    void eachSystemHasItsCommand() {
        assertEquals(List.of(List.of("pbcopy")), Clipboard.commands("Mac OS X", Map.of()));
        assertEquals(List.of(List.of(Executables.system("clip"))), Clipboard.commands("Windows 11", Map.of()));
        assertEquals(List.of(List.of("wl-copy")), Clipboard.commands("Linux", Map.of("WAYLAND_DISPLAY", "wayland-0")));
        assertEquals(
                List.of(List.of("xclip", "-selection", "clipboard"), List.of("xsel", "--clipboard", "--input")),
                Clipboard.commands("Linux", Map.of("DISPLAY", ":0")));
    }

    @Test
    void wslUsesTheWindowsClipboardFirst() {
        assertEquals(
                List.of(List.of("clip.exe"), List.of("wl-copy")),
                Clipboard.commands("Linux", Map.of("WSL_DISTRO_NAME", "Ubuntu", "WAYLAND_DISPLAY", "wayland-0")));
    }

    @Test
    void overSshTheTerminalCopiesInstead() {
        assertTrue(Clipboard.commands("Linux", Map.of("SSH_CONNECTION", "1 2 3 4", "DISPLAY", ":0"))
                .isEmpty());
        assertTrue(
                Clipboard.commands("Mac OS X", Map.of("SSH_TTY", "/dev/pts/1")).isEmpty());
        assertTrue(Clipboard.commands("Linux", Map.of()).isEmpty(), "a console has no clipboard command");
    }

    @Test
    void osc52CarriesTheTextInBase64() {
        assertEquals(
                "\u001b]52;c;aHR0cHM6Ly9naXRodWIuY29tLw==\u0007", Clipboard.osc52("https://github.com/", Map.of()));
    }

    @Test
    void insideTmuxItIsAlsoPassedThrough() {
        String sent = Clipboard.osc52("hi", Map.of("TMUX", "/tmp/tmux-1000/default,1,0"));
        assertEquals("\u001b]52;c;aGk=\u0007" + "\u001bPtmux;\u001b\u001b]52;c;aGk=\u0007\u001b\\", sent);
    }
}
