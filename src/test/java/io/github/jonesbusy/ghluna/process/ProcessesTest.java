package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@EnabledOnOs({OS.LINUX, OS.MAC})
class ProcessesTest {

    @Test
    void returnsTheExitCodeAndTheOutput() throws IOException {
        Processes.Result result = Processes.run(
                List.of("sh", "-c", "echo one; echo two; exit 3"),
                Optional.empty(),
                Map.of(),
                false,
                Duration.ofSeconds(10));
        assertEquals(3, result.exitCode());
        assertFalse(result.ok());
        assertEquals(List.of("one", "two"), result.lines());
    }

    @Test
    void errorsAreKeptOnlyWhenAskedFor() throws IOException {
        List<String> command = List.of("sh", "-c", "echo oops >&2");
        assertEquals(
                "",
                Processes.run(command, Optional.empty(), Map.of(), false, Duration.ofSeconds(10))
                        .output());
        assertEquals(
                "oops\n",
                Processes.run(command, Optional.empty(), Map.of(), true, Duration.ofSeconds(10))
                        .output());
    }

    @Test
    void theEnvironmentIsPassedOn() throws IOException {
        Processes.Result result = Processes.run(
                List.of("sh", "-c", "echo $GH_LUNA_TEST"),
                Optional.empty(),
                Map.of("GH_LUNA_TEST", "set"),
                false,
                Duration.ofSeconds(10));
        assertEquals("set\n", result.output());
    }

    @Test
    void gitsRepositoryVariablesAreNeverPassedOnButItsOtherSettingsAre() throws IOException {
        List<String> command = List.of(
                "sh",
                "-c",
                "echo ${GIT_DIR-unset} ${GIT_WORK_TREE-unset} ${Git_Index_File-unset} ${GIT_SSH_COMMAND-unset}");
        Map<String, String> environment = Map.of(
                "GIT_DIR", "/elsewhere/.git",
                "GIT_WORK_TREE", "/elsewhere",
                "Git_Index_File", "/elsewhere/.git/index",
                "GIT_SSH_COMMAND", "kept");
        assertEquals(
                "unset unset unset kept\n",
                Processes.run(command, Optional.empty(), environment, false, Duration.ofSeconds(10))
                        .output());
        assertEquals(
                List.of("unset unset unset kept"),
                Processes.head(command, Optional.empty(), environment, 10, Duration.ofSeconds(10))
                        .lines());
    }

    @Test
    void aCommandThatHangsIsStoppedAtItsDeadline() {
        long start = System.nanoTime();
        assertThrows(
                Processes.TimedOut.class,
                () -> Processes.run(List.of("sleep", "30"), Optional.empty(), Map.of(), false, Duration.ofMillis(200)));
        assertTrue(Duration.ofNanos(System.nanoTime() - start).compareTo(Duration.ofSeconds(10)) < 0);
    }

    @Test
    void aCommandThatCannotStartFails() {
        assertThrows(
                IOException.class,
                () -> Processes.run(
                        List.of("gh-luna-no-such-command"), Optional.empty(), Map.of(), false, Duration.ofSeconds(1)));
    }

    @Test
    void feedPassesTheInputAndReturnsTheExitCode(@TempDir Path dir) throws IOException {
        Path out = dir.resolve("copied");
        int code = Processes.feed(
                List.of("sh", "-c", "cat > \"$0\"; exit 4", out.toString()),
                "https://github.com/octocat/gh-luna",
                Duration.ofSeconds(10));
        assertEquals(4, code);
        assertEquals("https://github.com/octocat/gh-luna", Files.readString(out));
    }

    @Test
    void feedDoesNotWaitForAChildThatKeepsRunning() throws IOException {
        long start = System.nanoTime();
        // Like xclip: the command exits at once and leaves a child behind
        int code = Processes.feed(List.of("sh", "-c", "cat >/dev/null; sleep 30 &"), "text", Duration.ofSeconds(10));
        assertEquals(0, code);
        assertTrue(Duration.ofNanos(System.nanoTime() - start).compareTo(Duration.ofSeconds(5)) < 0);
    }
}
