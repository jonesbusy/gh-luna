package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.process.LiveCommand.End;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@EnabledOnOs({OS.LINUX, OS.MAC})
class LiveCommandTest {

    private static final Duration LONG = Duration.ofSeconds(30);

    @TempDir
    Path dir;

    private final List<String> lines = Collections.synchronizedList(new ArrayList<>());

    private LiveCommand.Request request(String script, String input, Duration timeout) {
        return new LiveCommand.Request(List.of("sh", "-c", script), dir, Map.of(), _ -> false, input, timeout);
    }

    private LiveCommand start(String script) throws IOException {
        return LiveCommand.start(request(script, "", LONG), lines::add);
    }

    private static void eventually(String what, BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, what);
            Thread.sleep(20);
        }
    }

    @Test
    void givesTheLinesTheExitCodeAndTheErrors() throws IOException {
        LiveCommand.Ending ending =
                start("pwd; echo two; printf last; echo oops >&2; exit 3").await();
        assertEquals(new LiveCommand.Ending(End.FINISHED, 3, "oops\n"), ending);
        assertEquals(List.of(dir.toRealPath().toString(), "two", "last"), lines);
    }

    @Test
    void aLineArrivesBeforeTheCommandEnds() throws Exception {
        CountDownLatch first = new CountDownLatch(1);
        LiveCommand command = LiveCommand.start(request("echo now; sleep 30", "", LONG), _ -> first.countDown());
        assertTrue(first.await(10, TimeUnit.SECONDS));
        command.stop();
        assertEquals(End.STOPPED, command.await().end());
    }

    @Test
    void anInputLargerThanAPipeIsPassedWhole() throws IOException {
        String input = "é".repeat(500_000);
        LiveCommand.start(request("wc -c", input, LONG), lines::add).await();
        assertEquals("1000000", lines.getFirst().strip());
    }

    @Test
    void anInputHeldOpenClosesOnceAsked() throws Exception {
        CountDownLatch answered = new CountDownLatch(1);
        // Leaves at the end of its input, as Codex does
        LiveCommand command = LiveCommand.start(
                new LiveCommand.Request(
                        List.of("sh", "-c", "read line; echo $line; cat; echo closed"),
                        dir,
                        Map.of(),
                        _ -> false,
                        "asked\n",
                        true,
                        LONG),
                line -> {
                    lines.add(line);
                    answered.countDown();
                });
        assertTrue(answered.await(10, TimeUnit.SECONDS));
        assertEquals(List.of("asked"), lines);
        command.endInput();
        assertEquals(End.FINISHED, command.await().end());
        assertEquals(List.of("asked", "closed"), lines);
    }

    @Test
    void aCommandThatNeverReadsItsInputStillEnds() throws IOException {
        LiveCommand command = LiveCommand.start(request("echo done", "x".repeat(2_000_000), LONG), lines::add);
        assertEquals(End.FINISHED, command.await().end());
        assertEquals(List.of("done"), lines);
    }

    @Test
    void manyErrorsNeitherBlockItNorAreKeptWhole() throws IOException {
        LiveCommand.Ending ending =
                start("head -c 1000000 /dev/zero | tr '\\0' e >&2; echo done").await();
        assertEquals(List.of("done"), lines);
        assertEquals(LiveCommand.MAX_ERRORS, ending.errors().length());
    }

    @Test
    void stoppingItStopsItsChildrenAndLeavesTheOthersRunning() throws Exception {
        LiveCommand other = start("sleep 30");
        LiveCommand command = start("sleep 30 & echo $!; wait");
        eventually("the child started", () -> !lines.isEmpty());
        long child = Long.parseLong(lines.getFirst());

        command.stop();

        assertEquals(End.STOPPED, command.await().end());
        // The system may list the child a moment longer than its parent; left alone, it would sleep past this wait
        eventually(
                "the child stopped",
                () -> !ProcessHandle.of(child).map(ProcessHandle::isAlive).orElse(false));
        assertTrue(LiveCommand.running().contains(other));
        other.stop();
        other.await();
    }

    @Test
    void oneThatIgnoresTheRequestIsKilled() throws Exception {
        LiveCommand command = start("trap '' TERM; echo ready; while :; do sleep 0.1; done");
        eventually("it started", () -> !lines.isEmpty());
        command.stop();
        assertEquals(End.STOPPED, command.await().end());
    }

    @Test
    void itsDeadlineStopsIt() throws IOException {
        LiveCommand command = LiveCommand.start(request("sleep 30", "", Duration.ofMillis(200)), lines::add);
        assertEquals(End.TIMED_OUT, command.await().end());
    }

    @Test
    void aChildThatKeepsTheOutputOpenDoesNotHoldTheEndBack() throws IOException {
        long start = System.nanoTime();
        LiveCommand.Ending ending = start("echo one; sleep 20 &").await();
        assertEquals(0, ending.exitCode());
        assertEquals(List.of("one"), lines);
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 15);
    }

    @Test
    void nothingArrivesOnceItWasStopped() throws Exception {
        LiveCommand command = start("trap 'echo late; exit' TERM; echo ready; while :; do sleep 0.1; done");
        eventually("it started", () -> !lines.isEmpty());
        command.stop();
        command.await();
        assertEquals(List.of("ready"), lines);
    }

    @Test
    void aFailureOfTheReaderStopsTheCommand() throws IOException {
        LiveCommand command = LiveCommand.start(request("echo one; sleep 30", "", LONG), _ -> {
            throw new IllegalStateException("broken");
        });
        assertEquals(End.BROKEN, command.await().end());
    }

    @Test
    void stopAllLeavesNoneRunning() throws IOException {
        List<LiveCommand> all = List.of(start("sleep 30"), start("sleep 30"));
        LiveCommand.stopAll();
        for (LiveCommand command : all) {
            assertEquals(End.STOPPED, command.await().end());
        }
        assertEquals(List.of(), LiveCommand.running());
    }

    @Test
    void theWithheldVariablesAndGitsAreNotPassedOn() {
        Map<String, String> inherited =
                new HashMap<>(Map.of("SECRET", "x", "KEPT", "y", "GIT_DIR", "/elsewhere", "Path", "/old"));
        LiveCommand.Request request =
                new LiveCommand.Request(List.of("true"), dir, Map.of("PATH", "/new"), "SECRET"::equals, "", LONG);
        LiveCommand.environment(inherited, request, true);
        assertEquals(Map.of("KEPT", "y", "PATH", "/new"), inherited);
    }

    @Test
    void aLineOverTheLimitIsDroppedAndTheNextOnesAreRead() throws IOException {
        LiveCommand.eachLine(new StringReader("12345\r\n123456789\n\nok"), 6, lines::add);
        assertEquals(List.of("12345", "", "ok"), lines);
    }

    @Test
    void aCommandThatCannotStartFails() {
        LiveCommand.Request missing = new LiveCommand.Request(
                List.of(dir.resolve("missing").toString()), dir, Map.of(), _ -> false, "", LONG);
        assertThrows(IOException.class, () -> LiveCommand.start(missing, lines::add));
    }
}
