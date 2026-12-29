package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class CloudLogsTest {
    private static final String TASK = "bbfa49d2-f164-4a56-ab99-498090b8fcdf";
    private static final String SESSION = "e2fa49d2-f164-4a56-ab99-498090b8fcdf";
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String ACCOUNT = "octocat";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    @TempDir
    Path folder;

    private CloudLogs fake(String output, Duration timeout) throws IOException {
        Path script = folder.resolve("gh");
        Files.writeString(script, """
                #!/bin/sh
                echo "$*" >> requests
                case "$*" in
                    "agent-task view --help") echo '--log --follow'; exit 0 ;;
                    "api --hostname github.com user --jq .login") echo octocat; exit 0 ;;
                    "agent-task view $3 --repo github.com/octocat/gh-luna --json id,repository --jq "*)
                        echo "$3 octocat/gh-luna"; exit 0 ;;
                    "agent-task view $3 --repo github.com/octocat/gh-luna --log --follow") ;;
                    *) exit 2 ;;
                esac
                """ + output + "\n");
        assertTrue(script.toFile().setExecutable(true));
        return new CloudLogs(script::toString, folder, timeout);
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aNullRepositoryNeedsTheSameSessionUnderTheTaskAndTheSameRepositoryId() throws Exception {
        for (String answer : List.of("99", "", "42")) {
            CloudLogs logs = fake("touch streamed", TIMEOUT);
            Path script = folder.resolve("gh");
            Files.writeString(
                    script,
                    Files.readString(script)
                            .replace("$3 octocat/gh-luna", "$3 -")
                            .replace("*) exit 2", """
                    "api --hostname github.com agents/tasks/%s "*"%s"*) echo '%s'; exit 0 ;;
                    "api --hostname github.com repos/octocat/gh-luna --jq .id") echo 42; exit 0 ;;
                    *) exit 2""".formatted(TASK, SESSION, answer)));
            if (answer.equals("42")) {
                logs.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {});
                assertTrue(Files.exists(folder.resolve("streamed")));
            } else {
                assertThrows(IOException.class, () -> logs.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {}));
                assertFalse(Files.exists(folder.resolve("streamed")));
            }
        }
    }

    @Test
    void onlyAFullSessionIdCanBeUsedEvenIfGhAcceptsOtherArguments() throws IOException {
        CloudLogs logs = new CloudLogs(() -> "", folder, TIMEOUT);
        assertTrue(CloudLogs.validSession(SESSION));
        for (String invalid : List.of("", "123", "deadbeef", "--help", "owner/name#3", "1-1-1-1-1", SESSION + "\n")) {
            assertFalse(CloudLogs.validSession(invalid));
        }
        assertThrows(IOException.class, () -> logs.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {}));
        logs.stop();
        logs.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {});
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void batchesTheTailAndRemovesEscapesAndTokens() throws Exception {
        CloudLogs logs = fake("""
                i=0
                while [ "$i" -lt 350 ]; do
                    echo "log $i"
                    i=$((i+1))
                done
                printf '%02048d\\n' 1
                printf '\\033[31mred\\033[0m \\033]0;hidden\\007ghp_secret\\n'
                """, TIMEOUT);
        List<List<String>> snapshots = new ArrayList<>();
        logs.follow(REPO, TASK, SESSION, "OctoCat", snapshots::add);
        assertTrue(snapshots.size() < CloudLogs.MAX_LINES);
        List<String> lines = snapshots.getLast();
        assertEquals(CloudLogs.MAX_LINES, lines.size());
        assertEquals("log 52", lines.getFirst());
        assertEquals(CloudLogs.MAX_CHARS, lines.get(lines.size() - 2).length());
        assertEquals("red ***", lines.getLast());
        assertEquals(
                "agent-task view " + SESSION + " --repo github.com/octocat/gh-luna --log --follow",
                Files.readAllLines(folder.resolve("requests")).getLast());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void oldCliWrongAccountOrDifferentSessionCannotStream() throws Exception {
        for (String change : List.of("--log --follow", "octocat; exit", "$3 octocat/gh-luna")) {
            var logs = fake("touch streamed", TIMEOUT);
            Path script = folder.resolve("gh");
            Files.writeString(
                    script,
                    Files.readString(script).replace(change, change.equals("octocat; exit") ? "other; exit" : "other"));
            assertThrows(IOException.class, () -> logs.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {}));
            assertFalse(Files.exists(folder.resolve("streamed")));
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aRefusalShowsNoPrivateOutputAndTheFollowerHasADeadline() throws Exception {
        CloudLogs failed = fake("echo private-message >&2; exit 1", TIMEOUT);
        IOException refusal =
                assertThrows(IOException.class, () -> failed.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {}));
        assertFalse(refusal.getMessage().contains("private-message"));
        CloudLogs late = fake("sleep 20", Duration.ofMillis(150));
        IOException timeout = assertThrows(IOException.class, () -> late.follow(REPO, TASK, SESSION, ACCOUNT, _ -> {}));
        assertTrue(timeout.getMessage().contains("timed out"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void theLastLineArrivesWhileRunningAndStopOnlyEndsTheFollower() throws Exception {
        var logs = fake("echo ready; sleep 20", TIMEOUT);
        CountDownLatch read = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var following = pool.submit(() -> {
                logs.follow(REPO, TASK, SESSION, ACCOUNT, snapshot -> {
                    if (snapshot.equals(List.of("ready"))) {
                        read.countDown();
                    }
                });
                return null;
            });
            try {
                assertTrue(read.await(5, TimeUnit.SECONDS));
                assertFalse(following.isDone());
            } finally {
                logs.stop();
            }
            following.get(5, TimeUnit.SECONDS);
        }
        assertEquals(4, Files.readAllLines(folder.resolve("requests")).size());
    }
}
