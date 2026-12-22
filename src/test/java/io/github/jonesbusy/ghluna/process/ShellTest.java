package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ShellTest {

    private static Shell shell(Map<String, String> environment, boolean windows) {
        return new Shell(environment::get, windows);
    }

    @Test
    void theUsersShell() {
        assertEquals(
                List.of("/bin/zsh"), shell(Map.of("SHELL", " /bin/zsh "), false).command());
    }

    @Test
    void shWithoutShellOrWithABlankOne() {
        assertEquals(List.of("sh"), shell(Map.of(), false).command());
        assertEquals(List.of("sh"), shell(Map.of("SHELL", " "), false).command());
    }

    @Test
    void comspecOnWindows() {
        assertEquals(
                List.of("C:\\Windows\\system32\\cmd.exe"),
                shell(Map.of("COMSPEC", "C:\\Windows\\system32\\cmd.exe"), true).command());
    }

    @Test
    void cmdFromTheSystemWhenComspecIsMissingOrRelative() {
        assertEquals(
                List.of("D:\\Win\\System32\\cmd.exe"),
                shell(Map.of("SystemRoot", "D:\\Win"), true).command());
        // A bare name would be looked for in the clone first
        assertEquals(
                List.of("C:\\Windows\\System32\\cmd.exe"),
                shell(Map.of("COMSPEC", "cmd.exe"), true).command());
    }

    @Test
    void theShellKnowsGhLunaWaits() {
        assertEquals(Map.of("GH_LUNA_SHELL", "1"), shell(Map.of(), false).environment());
        assertEquals(Map.of("GH_LUNA_SHELL", "1"), shell(Map.of(), true).environment());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void printsTheBannerAndRunsInTheClone(@TempDir Path clone) throws IOException {
        Path script = Files.writeString(
                clone.resolve("fake-shell"), "#!/bin/sh\npwd > where\necho \"$GH_LUNA_SHELL\" > marker\nexit 3\n");
        assertTrue(script.toFile().setExecutable(true));
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        // The shell's exit code is the last command's: it is no failure
        assertEquals(
                Optional.empty(),
                shell(Map.of("SHELL", script.toString()), false)
                        .open(clone, new PrintStream(out, true, StandardCharsets.UTF_8)));

        assertEquals(
                "gh-luna: type exit to come back",
                out.toString(StandardCharsets.UTF_8).strip());
        assertEquals(
                clone.toRealPath().toString(),
                Files.readString(clone.resolve("where")).strip());
        assertEquals("1", Files.readString(clone.resolve("marker")).strip());
    }

    @Test
    void reportsAShellThatCannotStart(@TempDir Path clone) {
        Optional<String> failure = shell(Map.of("SHELL", "/no/such/shell"), false)
                .open(clone, new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
        assertTrue(failure.orElseThrow().startsWith("Cannot start /no/such/shell"), failure.toString());
    }
}
