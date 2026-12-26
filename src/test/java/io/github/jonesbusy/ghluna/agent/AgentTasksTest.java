package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

@EnabledOnOs({OS.LINUX, OS.MAC})
class AgentTasksTest {
    @TempDir
    Path root;

    Path source;
    Git git = new Git();
    AgentTrust trust;
    Agents agents;
    AgentTasks tasks;

    String git(Path folder, String... args) throws IOException {
        var cmd = new ArrayList<>(List.of(
                "git", "-c", "user.name=test", "-c", "user.email=test@example.org", "-c", "commit.gpgsign=false"));
        cmd.addAll(List.of(args));
        var result = Processes.run(cmd, Optional.of(folder), Map.of(), true, Duration.ofSeconds(10));
        assertTrue(result.ok(), result.output());
        return result.output().strip();
    }

    @BeforeEach
    void setup() throws IOException {
        root = root.toRealPath();
        source = Files.createDirectory(root.resolve("source"));
        git(source, "init", "-b", "main");
        Files.writeString(source.resolve("file"), "first");
        git(source, "add", "file");
        git(source, "commit", "-m", "initial");
        Files.writeString(source.resolve("file"), "second");
        git(source, "commit", "-am", "second");
        trust = new AgentTrust(git, root.resolve("trust"));
        trust.trust(trust.inspect(source));
        var env = Map.of("HERDR_ENV", "1", "PATH", root + ":" + System.getenv("PATH"));
        agents = new Agents(trust::require, env::get, false, Duration.ofSeconds(10), Map.of());
        tasks = new AgentTasks(git, trust, agents);
        program("claude", "exit 1");
        program("herdr", "echo '{\"result\":{\"agents\":[]}}'");
    }

    void program(String name, String script) throws IOException {
        assertTrue(Files.writeString(root.resolve(name), "#!/bin/sh\n" + script + "\n")
                .toFile()
                .setExecutable(true));
    }

    AgentTask plan() {
        return AgentTask.plan(new RepoRef("octo", "repo"), source, AgentKind.CLAUDE, "Issue #5");
    }

    @Test
    void concurrentCheckoutsLeaveTheIndexAndWorkingCopyAlone() throws Exception {
        Files.writeString(source.resolve("file"), "staged");
        git(source, "add", "file");
        Files.writeString(source.resolve("file"), "dirty");
        AgentTask a = plan(), b = plan();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> tasks.prepare(a, "HEAD~1"));
            var second = pool.submit(() -> tasks.prepare(b, "HEAD"));
            assertTrue(first.get().trusted());
            assertTrue(second.get().trusted());
        }
        assertEquals("first", Files.readString(a.folder().resolve("file")));
        assertEquals("second", Files.readString(b.folder().resolve("file")));
        assertEquals("main", git(source, "branch", "--show-current"));
        assertEquals("staged", git(source, "show", ":file"));
        assertEquals("dirty", Files.readString(source.resolve("file")));
        Files.writeString(a.folder().resolve("extra"), "keep");
        assertEquals("keep", Files.readString(a.folder().resolve("extra")));
        assertEquals(a.branch(), git(a.folder(), "branch", "--show-current"));
        assertTrue(Files.exists(b.folder()));
    }

    @Test
    void aWorktreeInheritsTheTrustOfItsCloneOnlyForTheAgentFilesSeenThere() throws IOException {
        Files.writeString(source.resolve(".mcp.json"), "{}");
        git(source, "add", ".mcp.json");
        git(source, "commit", "-m", "agents");
        trust.trust(trust.inspect(source));
        AgentTask same = plan();
        assertTrue(tasks.prepare(same, "HEAD").trusted());
        // Kept, so the next start of gh-luna does not ask either
        assertTrue(new AgentTrust(git, root.resolve("trust"))
                .inspect(same.folder())
                .trusted());

        // What the agent changes there afterwards is asked about
        Files.writeString(same.folder().resolve(".mcp.json"), "{\"mcpServers\":{}}");
        assertFalse(trust.inspect(same.folder()).trusted());

        // The clone's own edit was trusted, the committed file the worktree gets was not
        Files.writeString(source.resolve(".mcp.json"), "{\"edited\":true}");
        trust.trust(trust.inspect(source));
        AgentTask other = plan();
        assertFalse(tasks.prepare(other, "HEAD").trusted());
        assertThrows(IOException.class, () -> tasks.launch(other));
    }

    @Test
    void collisionAndFailedLaunchNeverStartInSource() throws IOException {
        AgentTask collision = plan();
        git(source, "branch", collision.branch());
        assertThrows(IOException.class, () -> tasks.prepare(collision, "HEAD"));
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        program("herdr", "exit 1");
        assertThrows(IOException.class, () -> tasks.launch(task));
        assertTrue(Files.exists(task.folder()));
        assertTrue(Files.exists(source));
    }

    @Test
    void restartChecksTheTokenAndCloseKeepsTheCheckout() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        String fake = fakeHerdr(task);
        program("herdr", fake);
        var opened = tasks.launch(task);
        var restarted = new AgentTasks(git, trust, agents);
        assertEquals(opened.tab(), restarted.recover().getFirst().tab());
        tasks.send(opened.tab(), task.folder(), "continue");
        git(task.folder(), "switch", "-c", "changed");
        assertThrows(IOException.class, () -> tasks.send(opened.tab(), task.folder(), "continue"));
        agents.stopTab(task.kind(), opened.tab(), task.folder());
        program("herdr", fake.replace("\"claude\"", "\"pi\""));
        assertTrue(restarted.recover().isEmpty());
        assertThrows(IOException.class, () -> agents.closeTab(opened.tab(), task.folder()));
        program("herdr", fake.replace("term7", "replacement"));
        assertTrue(restarted.recover().isEmpty());
        assertFalse(agents.closeTab(opened.tab(), task.folder()));
        String calls = Files.readString(root.resolve("calls"));
        assertTrue(calls.contains("--cwd " + task.folder() + " --label repo " + task.branch() + " --no-focus"));
        assertTrue(calls.contains("pane report-metadata p7 --source custom:gh-luna --token luna="));
        assertTrue(calls.contains("-- --session-id " + task.session()));
        assertFalse(calls.contains("--tools"));
        assertFalse(calls.contains("pane close"));
        program("herdr", fake);
        assertTrue(agents.closeTab(opened.tab(), task.folder()));
        assertTrue(Files.exists(task.folder()));
        assertFalse(Files.exists(root.resolve("agent-tasks")));
    }

    @Test
    void twoInstancesFindTheSameReadOnlyTabWithoutHistoryOrTrust() throws IOException {
        AgentTask task = plan();
        String fake = fakeHerdr(task)
                .replace(task.folder().toString(), source.toString())
                .replace("\"done\"", "\"working\"");
        program("herdr", fake);
        var opened = agents.openTab(
                task.kind(), source, Optional.of(task.session()), "Review", false, Optional.of(task.repo()));
        var found = tasks.recover().getFirst();
        assertEquals(found, new AgentTasks(git, trust, agents).recover().getFirst());
        assertFalse(found.write());
        assertEquals(source, found.task().source());
        assertEquals(task.repo(), found.task().repo());
        assertTrue(found.look().working());
        Tab tab = found.tab();
        assertEquals(opened.tab(), tab);
        Files.writeString(source.resolve(".mcp.json"), "{}");
        assertThrows(IOException.class, () -> agents.send(tab, source, "continue"));
        assertTrue(agents.focusTab(tab, source));
        agents.stopTab(task.kind(), tab, source);
        Files.move(source, root.resolve("moved"));
        assertEquals(found, tasks.recover().getFirst());
        assertThrows(IOException.class, () -> agents.send(tab, source, "continue"));
        assertTrue(agents.closeTab(tab, source));
        Files.writeString(root.resolve("tokens"), "");
        assertTrue(tasks.recover().isEmpty());
        assertThrows(IOException.class, () -> agents.focusTab(tab, source));
        assertThrows(IOException.class, () -> agents.closeTab(tab, source));
    }

    private String fakeHerdr(AgentTask task) {
        return """
            echo "$*" >> '%s'
            metadata='%s'
            case "$1 $2" in
              'pane report-metadata') shift 5; echo -n '' > "$metadata"
                while [ "$#" -gt 0 ]; do
                  echo -n '\"'"${2%%%%=*}"'\":\"'"${2#*=}"'\",' >> "$metadata"; shift 2
                done ;;

              'agent get') if [ ! -f '%s' ]; then echo '{"error":{"code":"agent_not_found"}}' >&2; exit 1; fi ;;
              'agent start') touch '%s' ;;
              'pane list') echo '{"result":{"agents":[]}}'; exit 0 ;;
            esac
            pane='{"name":"%s","cwd":"%s","agent":"claude","agent_status":"done","terminal_id":"term7","pane_id":"p7","tokens":{'$(cat "$metadata" 2>/dev/null)'"end":"x"}}'
            if [ "$1 $2" = "agent list" ]; then echo "{\\"result\\":{\\"agents\\":[$pane]}}"; exit 0; fi
            echo "{\\"result\\":{\\"agent\\":$pane,\\"pane\\":$pane,\\"root_pane\\":$pane}}"
            """.formatted(
                        root.resolve("calls"),
                        root.resolve("tokens"),
                        root.resolve("started"),
                        root.resolve("started"),
                        Herdr.name(task.kind(), task.session()),
                        task.folder());
    }

    @Test
    void codexRecoversTheActualThread() throws IOException {
        program("codex", "exit 1");
        AgentTask task = AgentTask.plan(plan().repo(), source, AgentKind.CODEX, "");
        trust.trust(tasks.prepare(task, "main"));
        String id = "01a2af33-476e-7c02-8a40-3e9d1b6f2c55";
        program(
                "herdr",
                fakeHerdr(task)
                        .replace("claude", "codex")
                        .replace(
                                "done\"",
                                "done\",\"terminal_title\":\"⠋ " + id.substring(0, 29) + "... | " + id + "\""));
        var opened = tasks.launch(task);
        assertEquals(id, opened.session());
        assertEquals(Optional.of(id), opened.tab().thread());
        assertEquals(
                opened.tab(),
                new AgentTasks(git, trust, agents).recover().getFirst().tab());
        program("herdr", fakeHerdr(task).replace("term7", "replacement"));
        assertTrue(tasks.recover().isEmpty());
    }

    @Test
    void discoveryLeavesUnlaunchedCheckoutsAndIgnoredFilesAlone() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "main");
        git(task.folder(), "switch", "-c", "replacement");
        Files.writeString(task.folder().resolve(".gitignore"), "output");
        Path output = Files.writeString(task.folder().resolve("output"), "important");
        assertTrue(tasks.recover().isEmpty());
        assertEquals("important", Files.readString(output));
        assertTrue(Files.isDirectory(task.folder()));
    }

    @Test
    void anAgentFoundOnlyInTheRepositoryIsSaidAsSuch() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        Path inside = Files.createDirectory(task.folder().resolve("bin"));
        Files.move(root.resolve("claude"), inside.resolve("claude"));
        var env = Map.of("HERDR_ENV", "1", "PATH", inside + ":" + root);
        var hostile = new Agents(_ -> {}, env::get, false, Duration.ofSeconds(10), Map.of());
        IOException refused = assertThrows(IOException.class, () -> hostile.delegate(task));
        assertEquals(
                "Claude Code was found only inside this repository, where gh-luna runs nothing", refused.getMessage());
    }
}
