package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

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
}
