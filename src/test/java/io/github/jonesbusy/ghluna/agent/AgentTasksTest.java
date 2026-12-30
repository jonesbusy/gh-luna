package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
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
        assertTrue(Files.writeString(
                        root.resolve(name),
                        "#!/bin/sh\nif [ \"$1\" = --version ]; then echo 99.0.0; exit; fi\n" + script + "\n")
                .toFile()
                .setExecutable(true));
    }

    AgentTask plan() {
        return AgentTask.plan(
                new RepoRef("octo", "repo"),
                source,
                AgentKind.CLAUDE,
                "Issue #5",
                new WorktreeFolders(root.resolve("worktrees")));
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
    void aTaskWaitsForTheTrustOfItsCloneAndGoesOnWithTheCheckoutItMade() throws IOException {
        AgentTask task = plan();
        Files.writeString(source.resolve(".mcp.json"), "{}");
        UntrustedForAgentsException changed =
                assertThrows(UntrustedForAgentsException.class, () -> tasks.prepare(task, "HEAD"));
        assertEquals(List.of(".mcp.json"), changed.seen().changed());
        assertFalse(Files.exists(task.folder()), "nothing is made before the clone is trusted");

        trust.trust(changed.seen());
        assertTrue(tasks.prepare(task, "HEAD").trusted());
        Files.writeString(task.folder().resolve("extra"), "keep");
        assertTrue(tasks.prepare(task, "HEAD").trusted());
        assertEquals("keep", Files.readString(task.folder().resolve("extra")));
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
        assertThrows(IOException.class, () -> tasks.launch(other, Optional.empty()));
    }

    @Test
    void theWorktreeIsInTheDataFolderAndNothingIsAddedBesideTheClone() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        assertEquals(
                new WorktreeFolders(root.resolve("worktrees")).of(source),
                task.folder().getParent());
        try (var beside = Files.list(root)) {
            assertTrue(beside.noneMatch(path -> path.getFileName().toString().startsWith("luna-")));
        }
    }

    @Test
    void aTaskIsFoundInItsWorktreeAlsoBesideTheCloneFromAnOlderGhLuna() throws IOException {
        AgentTask placed = plan();
        AgentTask older =
                new AgentTask(placed.key(), placed.repo(), source, placed.kind(), placed.session(), placed.context());
        assertEquals(root.resolve("luna-" + placed.id()), older.folder());
        for (AgentTask task : List.of(placed, older)) {
            Tab tab = new Tab("p7", "term7", Herdr.name(task.kind(), task.session()));
            String token = new PaneIdentity(task, true).encode(tab);
            assertTrue(token.startsWith(task == placed ? "W2." : "W1."), token);
            assertTrue(new Tab(tab.pane(), tab.terminal(), tab.name(), Optional.of(token)).writable());
            PaneIdentity found = PaneIdentity.decode(
                            new Tab(tab.pane(), tab.terminal(), tab.name(), Optional.of(token)))
                    .identity();
            assertEquals(new PaneIdentity(task, true), found);
        }
    }

    @Test
    void collisionAndFailedLaunchNeverStartInSource() throws IOException {
        AgentTask collision = plan();
        git(source, "branch", collision.branch());
        assertThrows(IOException.class, () -> tasks.prepare(collision, "HEAD"));
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        program("herdr", "exit 1");
        assertThrows(IOException.class, () -> tasks.launch(task, Optional.empty()));
        assertTrue(Files.exists(task.folder()));
        assertTrue(Files.exists(source));
    }

    @Test
    void steeringRejectsAReplacementWorktreeEvenOnTheOriginalBranch() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        program("herdr", fakeHerdr(task));
        Tab tab = tasks.launch(task, Optional.empty()).tab();
        git(source, "worktree", "remove", task.folder().toString());
        git(source, "worktree", "add", task.folder().toString(), task.branch());
        assertThrows(IOException.class, () -> tasks.send(tab, task.folder(), "continue"));
    }

    private static final String THREAD = "01a2af30-25ff-7a13-9d2e-5b1f0c7e4a10";
    private static final String OTHER = "01a2af33-476e-7c02-8a40-3e9d1b6f2c55";

    AgentTask codexPlan() {
        return AgentTask.plan(
                new RepoRef("octo", "repo"),
                source,
                AgentKind.CODEX,
                "Issue #5",
                new WorktreeFolders(root.resolve("worktrees")));
    }

    /** Codex in {@code folder}, waiting for an approval, under the name its tab was started with. */
    private String waitingCodex(AgentTask task, Path folder) {
        return fakeHerdr(task)
                .replace("touch '" + root.resolve("started") + "'", "echo \"$3\" > '" + root.resolve("started") + "'")
                .replace(
                        "\"name\":\"" + Herdr.name(task.kind(), task.session()) + "\"",
                        "\"name\":\"'$(cat '" + root.resolve("started") + "' 2>/dev/null)'\"")
                .replace("\"cwd\":\"" + task.folder(), "\"cwd\":\"" + folder)
                .replace("\"claude\"", "\"codex\"")
                .replace("\"done\"", "\"blocked\"");
    }

    private static String showing(String waiting, String thread) {
        return waiting.replace(
                "\"blocked\"", "\"done\",\"terminal_title\":\"⠋ " + thread.substring(0, 29) + "... | " + thread + "\"");
    }

    private Tab writing(AgentTask task) throws IOException {
        trust.trust(tasks.prepare(task, "main"));
        program("codex", "exit 1");
        program("herdr", waitingCodex(task, task.folder()));
        return tasks.launch(task, Optional.empty()).tab();
    }

    private Tab reading(AgentTask task, Optional<String> session) throws IOException {
        program("codex", "echo '[]'");
        program("herdr", waitingCodex(task, source));
        return agents.openTab(
                        AgentKind.CODEX,
                        Optional.empty(),
                        source,
                        session,
                        "Review",
                        false,
                        Optional.of(new AgentSubject(task.repo(), "Issue #5")))
                .tab();
    }

    private int marks() throws IOException {
        return (int) calls().lines()
                .filter(call -> call.startsWith("pane report-metadata"))
                .count();
    }

    @Test
    void aCodexTabWaitingForApprovalIsFoundAgainAndGetsItsThread() throws IOException {
        AgentTask task = codexPlan();
        for (boolean write : List.of(true, false)) {
            Path folder = write ? task.folder() : source;
            Tab pending = write ? writing(task) : reading(task, Optional.empty());
            AgentTasks.Recovered found =
                    new AgentTasks(git, trust, agents).recover().getFirst();
            assertEquals(pending, found.tab());
            assertTrue(found.tab().awaitingThread());
            assertEquals(write, found.write());
            assertEquals(Tab.State.BLOCKED, found.look().state());
            assertEquals(pending, agents.checkThread(found.tab(), folder));

            program("herdr", showing(waitingCodex(task, folder), THREAD));
            // Approved while gh-luna was closed: still pending until the watch binds it
            Tab approved = tasks.recover().getFirst().tab();
            assertEquals(pending, approved);
            Tab shown = agents.checkThread(approved, folder);
            assertEquals(Optional.of(THREAD), shown.thread());
            assertFalse(shown.awaitingThread());
            assertEquals(
                    List.of(shown),
                    tasks.recover().stream().map(AgentTasks.Recovered::tab).toList());
            assertFalse(calls().contains("agent prompt"));
            Files.delete(root.resolve("started"));
            Files.delete(root.resolve("tokens"));
        }
    }

    @Test
    void aResumedCodexTabIsFoundAgainOnlyOnTheThreadAskedFor() throws IOException {
        AgentTask task = codexPlan();
        Tab pending = reading(task, Optional.of(THREAD));
        assertEquals(Optional.of(THREAD), pending.thread());
        assertEquals(pending, tasks.recover().getFirst().tab());

        String waiting = waitingCodex(task, source);
        program("herdr", showing(waiting, OTHER));
        assertTrue(tasks.recover().isEmpty());
        assertThrows(IOException.class, () -> agents.checkThread(pending, source));
        assertEquals(1, marks());

        program("herdr", showing(waiting, THREAD));
        Tab found = tasks.recover().getFirst().tab();
        assertEquals(Optional.of(THREAD), agents.checkThread(found, source).thread());
    }

    @Test
    void aReplacedTerminalOrWorktreeOfAPendingCodexTabIsNotMarked() throws IOException {
        AgentTask task = codexPlan();
        Tab pending = writing(task);
        String shown = showing(waitingCodex(task, task.folder()), THREAD);
        program("herdr", shown.replace("term7", "replacement"));
        assertTrue(tasks.recover().isEmpty());
        assertThrows(IOException.class, () -> agents.checkThread(pending, task.folder()));

        program("herdr", shown);
        git(source, "worktree", "remove", task.folder().toString());
        git(source, "worktree", "add", task.folder().toString(), task.branch());
        IOException changed = assertThrows(IOException.class, () -> agents.checkThread(pending, task.folder()));
        assertTrue(changed.getMessage().startsWith("Worktree changed"), changed.getMessage());
        assertEquals(1, marks());
    }

    @Test
    void aThreadHerdrTookWhileTheLastCheckFailedIsAdoptedByTheNextOne() throws IOException {
        AgentTask task = codexPlan();
        Tab pending = writing(task);
        String waiting = waitingCodex(task, task.folder());
        String shown = showing(waiting, THREAD);
        // The pane is asked about once before the update and once after it
        program(
                "herdr",
                "if [ \"$1 $2\" = 'pane get' ] && [ $(grep -c '^pane report-metadata' '" + root.resolve("calls")
                        + "') -gt 1 ]; then echo '{\"error\":{\"code\":\"internal_error\"}}' >&2; exit 1; fi\n"
                        + shown);
        assertThrows(IOException.class, () -> agents.checkThread(pending, task.folder()));
        assertEquals(2, marks());

        // The update named a thread: another one in the tab since is the user's
        program("herdr", showing(waiting, OTHER));
        assertThrows(IOException.class, () -> agents.checkThread(pending, task.folder()));
        assertEquals(2, marks());

        program("herdr", shown);
        assertEquals(Tab.State.BLOCKED, agents.tabState(pending, task.folder()).state());
        Tab adopted = agents.checkThread(pending, task.folder());
        assertEquals(Optional.of(THREAD), adopted.thread());
        assertEquals(adopted, tasks.recover().getFirst().tab());
    }

    @Test
    void aCodexTabOfAnOlderGhLunaWithoutItsThreadIsLeftAlone() {
        AgentTask task = codexPlan();
        Tab tab = new Tab("p7", "term7", Herdr.name(task.kind(), task.session()));
        String token = new PaneIdentity(task, true).encode(tab);
        assertThrows(
                IOException.class,
                () -> PaneIdentity.decode(new Tab(tab.pane(), tab.terminal(), tab.name(), Optional.of(token))));
    }

    @Test
    void aWriteTaskCanWaitForCodexBeforeItHasAThread() throws IOException {
        AgentTask task = codexPlan();
        trust.trust(tasks.prepare(task, "main"));
        program("codex", "exit 1");
        String fake = fakeHerdr(task).replace("\"claude\"", "\"codex\"");
        program("herdr", fake.replace("\"done\"", "\"blocked\""));
        Tab pending = tasks.launch(task, Optional.empty()).tab();
        assertTrue(pending.awaitingThread());
        assertEquals(pending, tasks.recover().getFirst().tab());
        assertTrue(agents.focusTab(pending, task.folder()));
        assertEquals(Tab.Sent.BLOCKED, tasks.send(pending, task.folder(), "go"));
        String ready = showing(fake.replace("\"done\"", "\"blocked\""), THREAD);
        program("herdr", ready);
        Tab shown = agents.checkThread(pending, task.folder());
        assertEquals(Optional.of(THREAD), shown.thread());
        assertEquals(shown, tasks.recover().getFirst().tab());
        program("herdr", ready.replace("\"done\"", "\"blocked\""));
        assertEquals(Tab.Sent.BLOCKED, tasks.send(shown, task.folder(), "go"));
        assertFalse(calls().contains("agent prompt"));
        program("herdr", ready);
        assertEquals(Tab.Sent.SENT, tasks.send(shown, task.folder(), "go"));
    }

    @Test
    void aWriteTaskGetsItsModelAndNoRestriction() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        program("herdr", fakeHerdr(task));
        tasks.launch(task, Optional.of(new ModelChoice("opus", "Opus 5.6")));
        String start = calls().lines()
                .filter(call -> call.contains("agent start"))
                .findFirst()
                .orElseThrow();
        assertTrue(start.endsWith("--session-id " + task.session() + " --model opus"), start);
    }

    @Test
    void aDialogThatAppearedSinceTheLastPollReceivesNoStopKeys() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        String fake = fakeHerdr(task);
        program("herdr", fake.replace("\"done\"", "\"working\""));
        Tab tab = tasks.launch(task, Optional.empty()).tab();
        assertTrue(agents.tabState(tab, task.folder()).working());
        program("herdr", fake.replace("\"done\"", "\"blocked\""));
        agents.stopTab(task.kind(), tab, task.folder());
        assertFalse(calls().contains("agent send-keys"));
    }

    @Test
    void restartChecksTheTokenAndCloseKeepsTheCheckout() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        String fake = fakeHerdr(task);
        program("herdr", fake);
        var opened = tasks.launch(task, Optional.empty());
        var restarted = new AgentTasks(git, trust, agents);
        assertEquals(opened.tab(), restarted.recover().getFirst().tab());
        tasks.send(opened.tab(), task.folder(), "continue");
        git(source, "update-ref", "refs/remotes/origin/main", "main");
        git(task.folder(), "switch", "-c", "feat/worktrees-data-folder", "origin/main");
        assertThrows(IOException.class, () -> tasks.launch(task, Optional.empty()));
        assertEquals(
                Tab.Sent.SENT, restarted.send(restarted.recover().getFirst().tab(), task.folder(), "continue"));
        program("herdr", fake.replace("term7", "replacement"));
        assertThrows(IOException.class, () -> tasks.send(opened.tab(), task.folder(), "continue"));
        program("herdr", fake);
        agents.stopTab(task.kind(), opened.tab(), task.folder());
        program("herdr", fake.replace("\"claude\"", "\"pi\""));
        assertTrue(restarted.recover().isEmpty());
        assertThrows(IOException.class, () -> agents.closeTab(opened.tab(), task.folder()));
        program("herdr", fake.replace("term7", "replacement"));
        assertTrue(restarted.recover().isEmpty());
        assertFalse(agents.closeTab(opened.tab(), task.folder()));
        String calls = Files.readString(root.resolve("calls"));
        assertTrue(calls.contains("worktree open --cwd " + source + " --path " + task.folder()
                + " --label repo Write Issue #5 --no-focus"));
        assertTrue(calls.contains(
                "tab create --workspace w7 --cwd " + task.folder() + " --label Claude Code --no-focus --env"));
        assertTrue(calls.contains("pane report-metadata p7 --source custom:gh-luna --token luna="));
        assertTrue(calls.contains("-- --session-id " + task.session()));
        assertFalse(calls.contains("--tools"));
        assertFalse(calls.contains("pane close p7"));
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
                task.kind(),
                Optional.empty(),
                source,
                Optional.of(task.session()),
                "Review",
                false,
                Optional.of(new AgentSubject(task.repo(), "Issue #5")));
        var found = tasks.recover().getFirst();
        assertEquals(found, new AgentTasks(git, trust, agents).recover().getFirst());
        assertFalse(found.write());
        assertEquals(source, found.task().source());
        assertEquals(task.repo(), found.task().repo());
        assertEquals("Issue #5", found.task().context());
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
            space='{"workspace_id":"w7","worktree":{"checkout_path":"%s","is_linked_worktree":true}}'
            case "$1 $2" in
              'pane report-metadata') shift 5; : > "$metadata"
                while [ "$#" -gt 0 ]; do
                  printf '"%%s":"%%s",' "${2%%%%=*}" "${2#*=}" >> "$metadata"; shift 2
                done ;;

              'agent get') if [ ! -f '%s' ]; then echo '{"error":{"code":"agent_not_found"}}' >&2; exit 1; fi ;;
              'agent start') touch '%s' ;;
              'worktree open')
                echo '{"result":{"already_open":false,"root_pane":{"pane_id":"p1","terminal_id":"term1"},"workspace":'"$space"'}}'
                exit 0 ;;
              'pane get') if [ "$3" = p1 ]; then
                echo '{"result":{"pane":{"pane_id":"p1","terminal_id":"term1"}}}'; exit 0; fi ;;
              'pane list') echo '{"result":{"agents":[]}}'; exit 0 ;;
            esac
            pane='{"name":"%s","cwd":"%s","agent":"claude","agent_status":"done","terminal_id":"term7","pane_id":"p7","tokens":{'$(cat "$metadata" 2>/dev/null)'"end":"x"}}'
            if [ "$1 $2" = "agent list" ]; then echo "{\\"result\\":{\\"agents\\":[$pane]}}"; exit 0; fi
            echo "{\\"result\\":{\\"agent\\":$pane,\\"pane\\":$pane,\\"root_pane\\":$pane}}"
            """.formatted(
                        root.resolve("calls"),
                        root.resolve("tokens"),
                        task.folder(),
                        root.resolve("started"),
                        root.resolve("started"),
                        Herdr.name(task.kind(), task.session()),
                        task.folder());
    }

    /**
     * A Herdr that keeps one workspace, as 0.9.5 answers: its state is in files, and it removes a worktree with git.
     *
     * @param list the workspaces it lists besides, with a trailing comma
     */
    private String workspaces(AgentTask task, String list, String status) {
        return """
            echo "$*" >> '%1$s/calls'
            space='{"active_tab_id":"w3:t1","agent_status":"%5$s","focused":false,"label":"b","number":2,"pane_count":1,"tab_count":1,"workspace_id":"w3","worktree":{"checkout_path":"%2$s","is_linked_worktree":true,"repo_key":"%3$s/.git","repo_name":"source","repo_root":"%3$s"}}'
            case "$1 $2" in
              'workspace list')
                if [ -f '%1$s/closed' ]; then space='{"workspace_id":"w9"}'; fi
                echo '{"id":"cli:workspace:list","result":{"type":"workspace_list","workspaces":[%4$s'"$space"']}}' ;;
              'workspace close') touch '%1$s/closed'; echo '{"id":"cli:workspace:close","result":{"type":"ok"}}' ;;
              'worktree remove')
                if git -C '%3$s' worktree remove $5 '%2$s' 2>/dev/null; then
                  touch '%1$s/closed'
                  echo '{"id":"cli:worktree:remove","result":{"forced":false,"path":"%2$s","type":"worktree_removed","workspace_id":"w3"}}'
                else
                  echo '{"error":{"code":"dirty_worktree_requires_force","message":"fatal: contains modified or untracked files, use --force to delete it"},"id":"cli:worktree:remove"}' >&2
                  exit 1
                fi ;;
              *) echo '{"error":{"code":"agent_not_found","message":"no"}}' >&2; exit 1 ;;
            esac
            """.formatted(root, task.folder(), source, list, status);
    }

    private String calls() throws IOException {
        Path calls = root.resolve("calls");
        return Files.exists(calls) ? Files.readString(calls) : "";
    }

    @Test
    void theAgentsShellHasNoTokenAndTheFirstTabOfItsWorkspaceCloses() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        program("herdr", fakeHerdr(task));
        tasks.launch(task, Optional.empty());
        List<String> calls = calls().lines().toList();
        String tab = calls.stream()
                .filter(call -> call.startsWith("tab create"))
                .findFirst()
                .orElseThrow();
        for (String token : List.of("GH_TOKEN", "GITHUB_TOKEN", "GH_ENTERPRISE_TOKEN", "GITHUB_ENTERPRISE_TOKEN")) {
            assertTrue((tab + " ").contains("--env " + token + "= "), tab);
        }
        int opened = index(calls, "worktree open");
        int created = index(calls, "tab create");
        int closed = index(calls, "pane close p1");
        int started = index(calls, "agent start");
        assertTrue(opened < created && created < closed && closed < started, calls.toString());
        assertTrue(calls.get(started).contains("--pane p7"));
        assertTrue(calls.stream().noneMatch(call -> call.contains(" --focus")));
    }

    private static int index(List<String> calls, String start) {
        for (int at = 0; at < calls.size(); at++) {
            if (calls.get(at).startsWith(start)) {
                return at;
            }
        }
        throw new AssertionError(start + " not in " + calls);
    }

    @Test
    void aFailedStartKeepsItsPaneAndNoEmptyTab() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        String fake = fakeHerdr(task);
        program(
                "herdr",
                fake.replace(
                        "'agent start')",
                        "'agent start') echo '{\"error\":{\"code\":\"agent_start_failed\",\"message\":\"no\"}}' >&2; exit 1;"));
        IOException failed = assertThrows(IOException.class, () -> tasks.launch(task, Optional.empty()));
        assertTrue(failed.getMessage().contains("Inspect Herdr pane p7"), failed.getMessage());
        assertTrue(failed.getMessage().contains("No message sent"));
        assertTrue(failed.getMessage().contains("MCP server"));
        assertTrue(calls().contains("pane close p1"));
        assertFalse(calls().contains("pane close p7"));

        // The tab could not open: the workspace goes with its only tab
        Files.delete(root.resolve("calls"));
        program(
                "herdr",
                fake.replace(
                        "'agent start')",
                        "'tab create') echo '{\"error\":{\"code\":\"x\",\"message\":\"no\"}}' >&2; exit 1 ;;\n'agent start')"));
        assertThrows(IOException.class, () -> tasks.launch(task, Optional.empty()));
        assertTrue(calls().contains("pane close p1"));
        assertTrue(Files.isDirectory(task.folder()));
    }

    @Test
    void aWorkspaceOpenAlreadyKeepsItsTabsAndAnotherFolderIsRefused() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        String fake = fakeHerdr(task);
        program("herdr", fake.replace("\"already_open\":false", "\"already_open\":true"));
        tasks.launch(task, Optional.empty());
        assertFalse(calls().contains("pane close"));

        Files.delete(root.resolve("calls"));
        Files.delete(root.resolve("started"));
        program("herdr", fake.replace("\"checkout_path\":\"" + task.folder(), "\"checkout_path\":\"" + source));
        assertThrows(IOException.class, () -> tasks.launch(task, Optional.empty()));
        assertFalse(calls().contains("tab create"));
        assertTrue(calls().contains("pane close p1"));
    }

    @Test
    void theWorktreeGoesWithItsWorkspaceAndTheBranchStays() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        program("herdr", workspaces(task, "", "idle"));
        assertEquals(new AgentTasks.Removal.Removed(), tasks.remove(task, Optional.empty(), false));
        assertFalse(Files.exists(task.folder()));
        assertTrue(calls().contains("worktree remove --workspace w3"));
        assertFalse(calls().contains("--force"));
        assertFalse(git(source, "branch", "--list", task.branch()).isEmpty());
        // Again, as when it was removed from Herdr meanwhile
        assertEquals(new AgentTasks.Removal.Removed(), tasks.remove(task, Optional.empty(), false));
    }

    @Test
    void uncommittedWorkIsNamedAndOnlyGoesOnceConfirmed() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        git(source, "config", "status.showUntrackedFiles", "no");
        Files.writeString(task.folder().resolve("file"), "changed");
        Files.writeString(task.folder().resolve("new file"), "new");
        program("herdr", workspaces(task, "", "idle"));
        assertEquals(
                new AgentTasks.Removal.Uncommitted(List.of("file", "new file")),
                tasks.remove(task, Optional.empty(), false));
        assertFalse(calls().contains("worktree remove"), "asked about before Herdr is");
        assertTrue(Files.exists(task.folder().resolve("new file")));
        assertEquals(new AgentTasks.Removal.Removed(), tasks.remove(task, Optional.empty(), true));
        assertTrue(calls().contains("worktree remove --workspace w3 --force"));
        assertFalse(Files.exists(task.folder()));
    }

    @Test
    void aTaskWithoutAWorkspaceIsRemovedByGit() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        Files.createFile(root.resolve("closed"));
        program("herdr", workspaces(task, "", "idle"));
        assertEquals(new AgentTasks.Removal.Removed(), tasks.remove(task, Optional.empty(), false));
        assertFalse(calls().contains("worktree remove"));
        assertFalse(Files.exists(task.folder()));
    }

    @Test
    void anythingUnclearKeepsTheWorktree() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        program("herdr", workspaces(task, "", "working"));
        assertThrows(IOException.class, () -> tasks.remove(task, Optional.empty(), true));
        // Two workspaces on it: which one is the task's is not known
        program("herdr", workspaces(task, "'\"$space\"',", "idle"));
        assertThrows(IOException.class, () -> tasks.remove(task, Optional.empty(), true));
        // The one gh-luna runs in
        program("herdr", workspaces(task, "", "idle"));
        var env = Map.of("HERDR_ENV", "1", "HERDR_WORKSPACE_ID", "w3", "PATH", root + ":" + System.getenv("PATH"));
        var inside = new Agents(trust::require, env::get, false, Duration.ofSeconds(10), Map.of());
        assertThrows(IOException.class, () -> new AgentTasks(git, trust, inside).remove(task, Optional.empty(), true));
        git(source, "worktree", "lock", task.folder().toString());
        assertThrows(IOException.class, () -> tasks.remove(task, Optional.empty(), true));
        git(source, "worktree", "unlock", task.folder().toString());
        git(task.folder(), "switch", "--detach");
        assertThrows(IOException.class, () -> tasks.remove(task, Optional.empty(), true));
        assertFalse(calls().contains("worktree remove"));
        assertTrue(Files.isDirectory(task.folder()));
    }

    @Test
    void onlyTheWorkspaceOfAWorktreeThatIsGoneCloses() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "HEAD");
        program("herdr", workspaces(task, "", "idle"));
        tasks.closeRemoved(List.of(task.folder()));
        assertEquals("", calls());
        git(source, "worktree", "remove", "--force", task.folder().toString());
        tasks.closeRemoved(List.of(task.folder(), root.resolve("other")));
        assertTrue(calls().contains("workspace close w3"));
        assertEquals(
                1,
                calls().lines()
                        .filter(call -> call.startsWith("workspace close"))
                        .count());
    }

    @Test
    void copilotWriteTabSurvivesRestartWithItsOriginalSessionAndWorktree() throws IOException {
        program("copilot", "exit 1");
        AgentTask task = AgentTask.plan(
                plan().repo(), source, AgentKind.COPILOT, "Issue #5", new WorktreeFolders(root.resolve("worktrees")));
        trust.trust(tasks.prepare(task, "main"));
        String fake = fakeHerdr(task).replace("\"claude\"", "\"copilot\"");
        program("herdr", fake);
        var opened = tasks.launch(task, Optional.empty());
        assertTrue(calls().contains("--kind copilot"));
        assertTrue(calls().contains("-- --session-id " + task.session()));

        var env = Map.of("HERDR_ENV", "1", "PATH", root + ":" + System.getenv("PATH"));
        var restarted = new AgentTasks(
                git, trust, new Agents(trust::require, env::get, false, Duration.ofSeconds(10), Map.of()));
        program("herdr", fake.replace("\"done\"", "\"blocked\""));
        assertEquals(
                List.of(new AgentTasks.Recovered(task, true, opened.tab(), new Tab.Look(Tab.State.BLOCKED, false, 0))),
                restarted.recover());
        assertEquals(
                1,
                calls().lines().filter(line -> line.startsWith("agent start")).count());
        assertFalse(calls().contains("agent prompt"));
        program("herdr", fake.replace("term7", "replacement"));
        assertTrue(restarted.recover().isEmpty());
    }

    @Test
    void codexRecoversTheActualThread() throws IOException {
        program("codex", "exit 1");
        AgentTask task = AgentTask.plan(
                plan().repo(), source, AgentKind.CODEX, "", new WorktreeFolders(root.resolve("worktrees")));
        trust.trust(tasks.prepare(task, "main"));
        String id = "01a2af33-476e-7c02-8a40-3e9d1b6f2c55";
        program(
                "herdr",
                fakeHerdr(task)
                        .replace("claude", "codex")
                        .replace(
                                "done\"",
                                "done\",\"terminal_title\":\"⠋ " + id.substring(0, 29) + "... | " + id + "\""));
        var opened = tasks.launch(task, Optional.empty());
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
        IOException refused = assertThrows(IOException.class, () -> hostile.delegate(task, Optional.empty()));
        assertEquals(
                "Claude Code was found only inside this repository, where gh-luna runs nothing", refused.getMessage());
    }

    /** A Herdr that lists {@code agents} and moves the focus to any of them. */
    private void listing(String... agents) throws IOException {
        program("herdr", """
                echo "$*" >> '%s'
                case "$1 $2" in
                  'agent list') echo '{"result":{"agents":[%s]}}' ;;
                  'agent get') echo '{"result":{"agent":%s}}' ;;
                  *) echo '{"result":{}}' ;;
                esac
                """.formatted(root.resolve("calls"), String.join(",", agents), agents[0]));
    }

    private static String pane(int id, Path folder, String status) {
        return """
                {"agent":"claude","agent_status":"%s","cwd":"/","foreground_cwd":"%s","pane_id":"w1:p%d",\
                "terminal_id":"term_%d","terminal_title":"x Fix it","terminal_title_stripped":"Fix it"}""".formatted(status, folder, id, id);
    }

    @Test
    void onlyAgentsResumedInTheWorktreeOfAWriteTaskAreFound() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "main");
        git(task.folder(), "switch", "-c", "feat/topic");
        Path inside = Files.createDirectory(task.folder().resolve("docs"));
        Path other = root.resolve("worktrees/mine");
        git(source, "worktree", "add", other.toString());
        Path gone = plan().folder();
        listing(
                pane(1, task.folder(), "working"),
                pane(2, inside, "blocked"),
                pane(3, source, "working"),
                pane(4, other, "working"),
                pane(5, gone, "working"),
                pane(6, task.folder(), "idle").replace("claude", "unheard-of"));

        List<ResumedAgent> found = tasks.resumed(_ -> Optional.of(task.repo()));

        assertEquals(
                List.of("w1:p1", "w1:p2"),
                found.stream().map(each -> each.pane().id()).toList());
        ResumedAgent first = found.getFirst();
        assertEquals(task.folder(), first.worktree());
        assertEquals(task.folder(), found.getLast().worktree(), "from a folder inside it");
        assertEquals(Optional.of(source), first.source());
        assertEquals(Optional.of("feat/topic"), first.branch());
        assertEquals("Fix it", first.pane().title());
        assertTrue(first.pane().look().working());
        assertTrue(tasks.recover().isEmpty(), "a folder never gives control");
        assertTrue(tasks.resumed(_ -> Optional.empty()).isEmpty());

        assertEquals("w1:p1", tasks.busyIn(task.folder()).orElseThrow().id());
        assertEquals(Optional.empty(), tasks.busyIn(source));
        listing(pane(1, task.folder(), "idle"));
        assertEquals(Optional.empty(), tasks.busyIn(task.folder()));
    }

    @Test
    void aTabWithItsIdentityIsNotAlsoAResumedAgent() throws IOException {
        AgentTask task = plan();
        trust.trust(tasks.prepare(task, "main"));
        program("herdr", fakeHerdr(task));
        tasks.launch(task, Optional.empty());
        assertEquals(1, tasks.recover().size());
        assertTrue(tasks.resumed(_ -> Optional.of(task.repo())).isEmpty());

        // As after a crash: Herdr has the pane, without what gh-luna wrote on it
        Files.writeString(root.resolve("tokens"), "");
        assertTrue(tasks.recover().isEmpty());
        assertEquals(1, tasks.resumed(_ -> Optional.of(task.repo())).size());
    }

    @Test
    void theFocusGoesToAResumedAgentOnlyWhileItsTerminalIsTheSame() throws IOException {
        AgentTask task = plan();
        tasks.prepare(task, "main");
        listing(pane(1, task.folder(), "idle"));
        ResumedAgent.Pane pane =
                tasks.resumed(_ -> Optional.of(task.repo())).getFirst().pane();
        assertTrue(tasks.focus(pane));
        assertTrue(calls().contains("agent focus w1:p1"));

        Files.delete(root.resolve("calls"));
        listing(pane(1, task.folder(), "idle").replace("term_1", "term_9"));
        assertFalse(tasks.focus(pane));
        assertFalse(calls().contains("agent focus"));
    }
}
