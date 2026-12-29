package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent.Failed;
import io.github.jonesbusy.ghluna.agent.AgentEvent.Reason;
import io.github.jonesbusy.ghluna.process.Executables;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Runs small scripts in place of the agents: no model, no account, no network. */
@EnabledOnOs({OS.LINUX, OS.MAC})
class AgentsTest {

    private static final String ANSWER = """
            echo '{"type":"session","id":"s1"}'
            echo '{"type":"message_update","assistantMessageEvent":{"type":"text_delta","delta":"hello"}}'
            echo '{"type":"message_end","message":{"role":"assistant","stopReason":"stop"}}'
            """;

    @TempDir
    Path root;

    private Path bin;
    private Path clone;
    private final Map<String, String> environment = new HashMap<>();
    private final List<AgentEvent> events = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void folders() throws IOException {
        root = root.toRealPath();
        bin = Files.createDirectory(root.resolve("bin"));
        clone = Files.createDirectory(root.resolve("clone"));
        environment.put("HERDR_ENV", "1");
        environment.put("PATH", bin + File.pathSeparator + System.getenv("PATH"));
    }

    private Agents agents() {
        return new Agents(_ -> {}, environment::get, false, Duration.ofSeconds(30), Map.of());
    }

    private static Path script(Path folder, String name, String body) throws IOException {
        return rawScript(folder, name, "if [ \"$1\" = --version ]; then echo 99.0.0; exit; fi\n" + body);
    }

    private static Path rawScript(Path folder, String name, String body) throws IOException {
        Files.createDirectories(folder);
        Path file = Files.writeString(folder.resolve(name), "#!/bin/sh\n" + body);
        return Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private AgentEvent ask(AgentKind kind, String prompt) throws IOException {
        return agents().ask(kind, clone, prompt, events::add).await();
    }

    @Test
    void asksWithTheReadOnlyArgumentsInTheFolderAndThePromptOnItsInput() throws IOException {
        Path seen = root.resolve("seen");
        for (AgentKind kind : AgentKind.values()) {
            script(bin, kind.program(), "{ pwd; echo \"$*\"; cat; } > " + seen + "\n");
            ask(kind, "what is this?");
            assertEquals(
                    List.of((kind == AgentKind.HERMES ? bin : clone).toString(), readArguments(kind), "what is this?"),
                    Files.readAllLines(seen));
        }
    }

    private static String readArguments(AgentKind kind) {
        return String.join(" ", kind.arguments());
    }

    @Test
    void hermesUsesTheProfileUnlessOverridden() throws IOException {
        assertEquals(
                "chat --ignore-rules --toolsets= --format stream-json --oneshot --query-file -",
                String.join(" ", AgentKind.HERMES.arguments()));
        assertFalse(AgentKind.HERMES.readsInTab());
        assertThrows(IOException.class, () -> AgentKind.HERMES.writable("s1"));
        Path seen = root.resolve("seen");
        script(bin, "hermes", "echo \"$*\" > " + seen + "; cat >/dev/null\n");
        assertFalse(AgentKind.HERMES.environment().containsKey("HERMES_SAFE_MODE"));
        environment.put("GH_LUNA_HERMES_PROVIDER", "custom");
        ask(AgentKind.HERMES, "hi");
        assertEquals(
                readArguments(AgentKind.HERMES) + " --provider=custom",
                Files.readString(seen).strip());
        environment.put("GH_LUNA_HERMES_MODEL", "example");
        ask(AgentKind.HERMES, "hi");
        assertTrue(Files.readString(seen).strip().endsWith("--provider=custom --model example"));
        environment.put("GH_LUNA_HERMES_MODEL", "--invalid");
        assertThrows(IOException.class, () -> ask(AgentKind.HERMES, "hi"));
    }

    @Test
    void theArgumentsLeaveNoToolThatWritesRunsOrCallsOut() {
        assertEquals(
                "-p --output-format stream-json --verbose --include-partial-messages --tools Read,Grep,Glob"
                        + " --strict-mcp-config --setting-sources user --permission-mode dontAsk --permission-prompts none"
                        + " --disallowedTools=mcp__*",
                String.join(" ", AgentKind.CLAUDE.arguments()));
        assertEquals(
                "run --standalone --format json --agent gh-luna", String.join(" ", AgentKind.OPENCODE.arguments()));
        assertEquals(
                "{\"default_agent\":\"gh-luna\",\"agent\":{\"build\":{\"disable\":true},\"plan\":{\"disable\":true},"
                        + "\"gh-luna\":{\"mode\":\"primary\",\"permission\":{\"*\":\"deny\",\"read\":\"allow\","
                        + "\"grep\":\"allow\",\"glob\":\"allow\",\"list\":\"allow\",\"external_directory\":\"deny\"}}}}",
                AgentKind.OPENCODE.environment().get("OPENCODE_CONFIG_CONTENT"));
        assertEquals("1", AgentKind.OPENCODE.environment().get("OPENCODE_DISABLE_PROJECT_CONFIG"));
        assertEquals(
                "--mode json --tools read,grep,find,ls --no-mcp --no-approve",
                String.join(" ", AgentKind.PI.arguments()));
    }

    @Test
    void codexReadOnlyAndWriteArgumentsStaySeparate() throws IOException {
        assertEquals(
                "exec --json --ignore-user-config --ignore-rules --sandbox read-only --web-search disabled"
                        + " --disable multi_agent --disable multi_agent_v2 -c agents.enabled=false --disable apps --disable hooks"
                        + " --disable plugins -c mcp_servers={} -c approval_policy=\"never\" -c project_root_markers=[] --skip-git-repo-check",
                String.join(" ", AgentKind.CODEX.arguments()));
        assertThrows(IOException.class, () -> AgentKind.CODEX.interactive("c1", true));
        assertThrows(IOException.class, () -> AgentKind.CODEX.interactive("c1", false));
        assertEquals(List.of("esc"), AgentKind.CODEX.stopKeys());

        assertTrue(AgentKind.CODEX.writable("c1").contains("workspace-write"));
    }

    @Test
    void copilotReadsWithThreeToolsAndNeverInItsInterface() throws IOException {
        assertEquals(
                "--available-tools view glob grep --disable-builtin-mcps --no-custom-instructions --disallow-temp-dir"
                        + " --sync-session=off --no-ask-user --output-format json",
                String.join(" ", AgentKind.COPILOT.arguments()));
        assertEquals("false", AgentKind.COPILOT.environment().get("COPILOT_ALLOW_ALL"));
        assertFalse(AgentKind.COPILOT.readsInTab());
        assertThrows(IOException.class, () -> AgentKind.COPILOT.interactive("g1", false));
        assertEquals(List.of("esc", "esc"), AgentKind.COPILOT.stopKeys());
        assertEquals(List.of("--session-id", "g1"), AgentKind.COPILOT.writable("g1"));

        Path calls = herdr("echo '{}'", "echo '{}'", "echo '{}'");
        assertThrows(IOException.class, () -> agents().openTab(AgentKind.COPILOT, clone, Optional.empty(), "t", false));
        assertFalse(Files.exists(calls));
        IOException command = assertThrows(IOException.class, () -> agents().open(AgentKind.COPILOT, clone, "g1", "t"));
        assertTrue(command.getMessage().startsWith("gh-luna opens no tab"), command.getMessage());
        assertTrue(command.getMessage().endsWith("run: copilot --resume g1"), command.getMessage());
    }

    @Test
    void copilotIsNotAskedWhereItTrustsTheHooksOfTheRepository() throws IOException {
        Path home = Files.createDirectory(root.resolve("copilot-home"));
        Path config = home.resolve("config.json");
        environment.put("COPILOT_HOME", home.toString());
        script(bin, "copilot", "cat > /dev/null; touch " + root.resolve("ran") + "\n");
        String trusted = "// Managed automatically.\n{\"trustedFolders\":[\"/gone\",\"%s\"]}\n";

        // Trusted, with nothing to run
        Files.writeString(config, trusted.formatted(root));
        ask(AgentKind.COPILOT, "hi");
        assertTrue(Files.deleteIfExists(root.resolve("ran")));

        Files.createDirectories(clone.resolve(".github/hooks"));
        IOException refused = assertThrows(IOException.class, () -> ask(AgentKind.COPILOT, "hi"));
        assertTrue(refused.getMessage().contains(".github/hooks"), refused.getMessage());
        assertTrue(refused.getMessage().contains(config.toString()), refused.getMessage());
        Files.writeString(config, "{ not json private-value");
        refused = assertThrows(IOException.class, () -> ask(AgentKind.COPILOT, "hi"));
        assertFalse(refused.getMessage().contains("private-value"), refused.getMessage());
        assertFalse(Files.exists(root.resolve("ran")));

        // Hooks Copilot skips, in a folder it does not trust
        Files.writeString(config, trusted.formatted(root.resolve("clone-of-another")));
        ask(AgentKind.COPILOT, "hi");
        assertTrue(Files.deleteIfExists(root.resolve("ran")));
        Files.delete(config);
        ask(AgentKind.COPILOT, "hi");
        assertTrue(Files.exists(root.resolve("ran")));
    }

    @Test
    void givesTheEventsInOrderAndTheLastOneOnce() throws IOException {
        script(bin, "pi", "cat > /dev/null\n" + ANSWER);
        assertEquals(new AgentEvent.Done(), ask(AgentKind.PI, "hi"));
        assertEquals(
                List.of(new AgentEvent.SessionStarted("s1"), new AgentEvent.TextAdded("hello"), new AgentEvent.Done()),
                events);
    }

    @Test
    void severalRunAtOnceAndEachStopsOnItsOwn() throws IOException {
        script(bin, "pi", "sleep 30\n");
        script(bin, "claude", "sleep 30\n");
        AgentRun first = agents().ask(AgentKind.PI, clone, "one", _ -> {});
        AgentRun second = agents().ask(AgentKind.CLAUDE, clone, "two", _ -> {});
        first.stop();
        assertEquals(
                Reason.STOPPED, assertInstanceOf(Failed.class, first.await()).reason());
        second.stop();
        assertEquals(new Failed(Reason.STOPPED, "Claude Code was stopped"), second.await());
    }

    @Test
    void oneThatHangsEndsAtItsDeadline() throws IOException {
        script(bin, "pi", "sleep 30\n");
        Agents hurried = new Agents(_ -> {}, environment::get, false, Duration.ofMillis(200), Map.of());
        AgentEvent end = hurried.ask(AgentKind.PI, clone, "hi", events::add).await();
        assertEquals(Reason.TIMED_OUT, assertInstanceOf(Failed.class, end).reason());
    }

    @Test
    void outsideEveryBackendNothingStarts() throws IOException {
        environment.remove("HERDR_ENV");
        script(bin, "pi", "touch " + root.resolve("ran") + "\n");
        IOException refused = assertThrows(IOException.class, () -> ask(AgentKind.PI, "hi"));
        assertEquals(TerminalBackend.NEEDED, refused.getMessage());
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void inAFolderThatIsNotTrustedNothingStarts() throws IOException {
        script(bin, "pi", "touch " + root.resolve("ran") + "\n");
        List<Path> asked = new ArrayList<>();
        Agents refusing = new Agents(
                folder -> {
                    asked.add(folder);
                    throw new IOException("not trusted");
                },
                environment::get,
                false,
                Duration.ofSeconds(30),
                Map.of());
        IOException refused =
                assertThrows(IOException.class, () -> refusing.ask(AgentKind.PI, clone, "hi", events::add));
        assertEquals("not trusted", refused.getMessage());
        assertEquals(List.of(clone), asked);
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void anAgentInsideTheRepositoryIsNeverRun() throws IOException {
        Path inside = clone.resolve("node_modules/.bin");
        script(inside, "pi", "touch " + root.resolve("ran") + "\n");
        Path link = Files.createSymbolicLink(root.resolve("link"), inside);
        environment.put("PATH", String.join(File.pathSeparator, inside.toString(), link.toString(), ".", ""));

        IOException refused = assertThrows(IOException.class, () -> ask(AgentKind.PI, "hi"));

        assertTrue(refused.getMessage().contains("only inside this repository"), refused.getMessage());
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void theAgentItselfGetsNoPathIntoTheRepository() throws IOException {
        Path other = Files.createDirectory(root.resolve("clone-tools"));
        environment.put(
                "PATH",
                String.join(
                        File.pathSeparator, clone.resolve("bin").toString(), "bin", ".", other.toString(), "/gone"));
        assertEquals(other + File.pathSeparator + "/gone", agents().pathOutside(clone));
    }

    @Test
    void oneThatIsNotInstalledIsNamed() {
        environment.put("PATH", bin.toString());
        IOException missing = assertThrows(IOException.class, () -> ask(AgentKind.OPENCODE, "hi"));
        assertEquals("OpenCode is not installed: no opencode on the PATH", missing.getMessage());
    }

    @Test
    void oneThatCannotStartDoesNotShowItsCommand() throws IOException {
        Path broken = Files.writeString(bin.resolve("pi"), "#!/no/such/interpreter\n");
        Files.setPosixFilePermissions(broken, PosixFilePermissions.fromString("rwxr-xr-x"));
        IOException failure = assertThrows(IOException.class, () -> ask(AgentKind.PI, "private prompt"));
        assertEquals("Could not read pi --version. Upgrade pi to 1.12.0 or later and retry.", failure.getMessage());
    }

    @Test
    void aLaunchFailureAfterTheVersionCheckStillHidesTheCommand() throws IOException {
        script(bin, "pi", "echo \"$*\" >&2; exit 127\n");
        assertEquals(new Failed(Reason.OTHER, "pi could not be started"), ask(AgentKind.PI, "hi"));
    }

    /** In gh-luna's own process group, Herdr would show gh-luna's pane as the agent. */
    @Test
    void anAgentLeadsAProcessGroupOfItsOwnWithSetsidOrPerl() throws IOException {
        Path seen = root.resolve("seen");
        script(bin, "pi", "{ echo $$; ps -o pgid= -p $$; } | tr -d ' ' > " + seen + "\n");
        ask(AgentKind.PI, "hi");
        List<String> leader = Files.readAllLines(seen);
        assertEquals(leader.getFirst(), leader.getLast());

        // As on macOS, which has perl and no setsid
        Path tools = Files.createDirectory(root.resolve("tools"));
        for (String tool : List.of("perl", "ps", "tr")) {
            Path found = Executables.onPath(tool, System.getenv("PATH"), false).orElseThrow();
            Files.createSymbolicLink(tools.resolve(tool), found);
        }
        environment.put("PATH", bin + File.pathSeparator + tools);
        ask(AgentKind.PI, "hi");
        leader = Files.readAllLines(seen);
        assertEquals(leader.getFirst(), leader.getLast());
    }

    @Test
    void aFollowUpContinuesTheConversationWithTheSameReadOnlyArguments() throws IOException {
        Path seen = root.resolve("seen");
        Map<AgentKind, String> resumed = Map.of(
                AgentKind.CLAUDE,
                "--resume s-1",
                AgentKind.OPENCODE,
                "--session s-1",
                AgentKind.PI,
                "--session s-1",
                AgentKind.CODEX,
                "resume s-1",
                AgentKind.HERMES,
                "--resume s-1",
                AgentKind.COPILOT,
                "--resume s-1");
        for (AgentKind kind : AgentKind.values()) {
            script(bin, kind.program(), "{ echo \"$*\"; cat; } > " + seen + "\n");
            agents().ask(kind, Optional.empty(), clone, Optional.of("s-1"), "and then?", events::add)
                    .await();
            assertEquals(List.of(readArguments(kind) + " " + resumed.get(kind), "and then?"), Files.readAllLines(seen));
        }
    }

    @Test
    void anIdThatCouldBeReadAsSomethingElseStartsNothing() throws IOException {
        script(bin, "pi", "touch " + root.resolve("ran") + "\n");
        script(bin, "herdr", "touch " + root.resolve("ran") + "\n");
        for (String id : List.of("", "--yolo", "a b", "a;touch x", "$(id)", "../a")) {
            assertThrows(
                    IOException.class,
                    () -> agents().ask(AgentKind.PI, Optional.empty(), clone, Optional.of(id), "hi", events::add),
                    id);
            assertThrows(IOException.class, () -> agents().open(AgentKind.PI, clone, id, "title"), id);
            assertThrows(
                    IOException.class, () -> agents().openTab(AgentKind.PI, clone, Optional.of(id), "t", false), id);
        }
        assertFalse(Files.exists(root.resolve("ran")));
    }

    /**
     * A herdr that writes down each call, one line each, and answers as told: {@code get} for {@code agent get},
     * {@code start} for {@code agent start}, {@code other} for every other call but {@code tab create}.
     */
    private Path herdr(String get, String start, String other) throws IOException {
        Path calls = root.resolve("calls");
        Files.deleteIfExists(calls);
        // Only looked for: Herdr is what starts them
        for (AgentKind kind : AgentKind.values()) {
            script(bin, kind.program(), "touch " + root.resolve("ran") + "\n");
        }
        script(bin, "herdr", """
                echo "$*" >> %s
                case "$1 $2" in
                  'agent get') %s ;;
                  'tab create') echo '{"id":"x","result":{"root_pane":{"pane_id":"w1:p7","terminal_id":"term_7"}}}' ;;
                  'agent start') %s ;;
                  'agent prompt') printf '%%s' "$4" > %s; %s ;;
                  *) %s ;;
                esac
                """.formatted(calls, get, start, root.resolve("prompt"), other, other));
        environment.put("HERDR_WORKSPACE_ID", "w1");
        return calls;
    }

    private static List<String> sentIn(Path calls) throws IOException {
        return Files.readAllLines(calls).stream()
                .filter(call -> call.startsWith("agent prompt"))
                .toList();
    }

    @Test
    void aMessageHerdrNeverAnsweredForIsUncertain() throws IOException {
        Path calls = herdr("exit 1", "exit 1", "sleep 5");
        Herdr herdr = new Herdr(bin.resolve("herdr"), Optional.empty(), Duration.ofMillis(500), Duration.ofSeconds(1));
        assertEquals(Tab.Sent.UNCERTAIN, herdr.prompt(TAB, "hi there"));
        assertEquals(List.of("agent prompt luna-1 hi there"), sentIn(calls));
    }

    private static String refusal(String code) {
        return "echo '{\"error\":{\"code\":\"" + code + "\",\"message\":\"it said no\"}}' >&2; exit 1";
    }

    private static String agent(String pane, String terminal, String status) {
        return "echo '{\"result\":{\"agent\":{\"agent\":\"claude\",\"agent_status\":\"" + status + "\",\"pane_id\":\""
                + pane + "\",\"terminal_id\":\"" + terminal + "\"}}}'";
    }

    /** The folder's trust is gone, as after a pull that changed an agent file. */
    private Agents refusing() {
        return new Agents(
                _ -> {
                    throw new IOException("not trusted");
                },
                environment::get,
                false,
                Duration.ofSeconds(30),
                Map.of());
    }

    private static final Tab TAB = new Tab("w1:p7", "term_7", "luna-1");

    @Test
    void aConversationOpensReadOnlyInATabThatLeavesTheFocusInGhLuna() throws IOException {
        Path calls = herdr(refusal("agent_not_found"), "echo '{}'", "echo '{}'");
        Agents.Opened opened =
                agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "gh-luna Claude Code", false);

        assertTrue(opened.ready());
        assertTrue(opened.session().matches("[0-9a-f-]{36}"), opened.session());
        String name = Herdr.name(AgentKind.CLAUDE, opened.session());
        assertEquals(new Tab("w1:p7", "term_7", name), opened.tab());
        List<String> seen = Files.readAllLines(calls);
        assertEquals(3, seen.size(), seen.toString());
        assertEquals("agent get " + name, seen.get(0));
        String create = seen.get(1);
        assertTrue(
                create.startsWith(
                        "tab create --workspace w1 --cwd " + clone + " --label gh-luna Claude Code --no-focus"),
                create);
        // Herdr's server, not gh-luna, gives a tab its variables: GitHub's tokens are blanked over them
        for (String blank : List.of("GH_TOKEN", "GITHUB_TOKEN", "GH_ENTERPRISE_TOKEN", "GITHUB_ENTERPRISE_TOKEN")) {
            assertTrue(create.contains("--env " + blank + "= "), blank + " in " + create);
        }
        assertTrue(create.contains("--env PATH=" + bin), create);
        assertEquals(
                "agent start " + name + " --kind claude --pane w1:p7 --timeout 30000 -- --tools Read,Grep,Glob"
                        + " --strict-mcp-config --setting-sources user --permission-mode dontAsk"
                        + " --disallowedTools=mcp__* --session-id " + opened.session(),
                seen.get(2));
    }

    @Test
    void eachAgentGetsItsReadOnlyArgumentsInItsTab() throws IOException {
        assertEquals(List.of("--standalone", "--session", "ses_1"), AgentKind.OPENCODE.interactive("ses_1", false));
        assertEquals(List.of("--standalone", "--session", "ses_1"), AgentKind.OPENCODE.interactive("ses_1", true));
        assertEquals(
                List.of("--tools", "read,grep,find,ls", "--no-mcp", "--no-approve", "--session-id", "p1"),
                AgentKind.PI.interactive("p1", false));
        assertEquals(
                List.of("--tools", "read,grep,find,ls", "--no-mcp", "--no-approve", "--session", "p1"),
                AgentKind.PI.interactive("p1", true));
        assertEquals(
                List.of("--resume", "c1"),
                AgentKind.CLAUDE.interactive("c1", true).subList(8, 10));
        assertTrue(AgentKind.OPENCODE.newSession().matches("ses_[0-9a-f]{26}"));
        assertEquals(List.of("esc", "esc"), AgentKind.OPENCODE.stopKeys());
        assertEquals(List.of("esc"), AgentKind.CLAUDE.stopKeys());
    }

    @Test
    void openCodesTabHasItsReadOnlyAgentAndItsOwnServer() throws IOException {
        Path calls = herdr(refusal("agent_not_found"), "echo '{}'", "echo '{}'");
        agents().openTab(AgentKind.OPENCODE, clone, Optional.of("ses_1"), "t", false);
        List<String> seen = Files.readAllLines(calls);
        assertTrue(seen.get(1).contains("--env OPENCODE_DISABLE_PROJECT_CONFIG=1"), seen.get(1));
        assertTrue(seen.get(1).contains("--env OPENCODE_CONFIG_CONTENT={\"default_agent\":\"gh-luna\""), seen.get(1));
        assertTrue(seen.get(1).contains("--env OPENCODE_PERMISSION= "), seen.get(1));
        assertTrue(seen.get(2).endsWith("-- --standalone --session ses_1"), seen.get(2));
    }

    private static final Optional<ModelChoice> MODEL = Optional.of(new ModelChoice("acme/big-1", "Big"));

    @Test
    void theModelChosenIsPassedBesideTheRestrictions() throws IOException {
        Path seen = root.resolve("seen");
        for (AgentKind kind : AgentKind.values()) {
            script(bin, kind.program(), "{ echo \"$*\"; cat; } > " + seen + "\n");
            agents().ask(kind, MODEL, clone, Optional.empty(), "why?", events::add)
                    .await();
            assertEquals(
                    String.join(" ", kind.arguments()) + " --model acme/big-1",
                    Files.readAllLines(seen).getFirst());
        }
    }

    @Test
    void theModelChosenIsPassedInATabWithTheRestrictions() throws IOException {
        for (AgentKind kind : List.of(AgentKind.CLAUDE, AgentKind.PI)) {
            Path calls = herdr(refusal("agent_not_found"), "echo '{}'", "echo '{}'");
            agents().openTab(kind, MODEL, clone, Optional.of("s1"), "t", false, Optional.empty());
            String start = Files.readAllLines(calls).get(2);
            assertTrue(start.endsWith(String.join(" ", kind.interactive("s1", true)) + " --model acme/big-1"), start);
        }
    }

    /** Its interface has no option for the model. */
    @Test
    void openCodesModelGoesInItsConfigurationWithoutWeakeningIt() throws IOException {
        Path calls = herdr(refusal("agent_not_found"), "echo '{}'", "echo '{}'");
        agents().openTab(AgentKind.OPENCODE, MODEL, clone, Optional.of("ses_1"), "t", false, Optional.empty());
        List<String> seen = Files.readAllLines(calls);
        assertTrue(seen.get(2).endsWith("-- --standalone --session ses_1"), seen.get(2));

        String restricted = AgentKind.OPENCODE.environment().get("OPENCODE_CONFIG_CONTENT");
        assertTrue(
                seen.get(1)
                        .contains("--env OPENCODE_CONFIG_CONTENT={\"model\":\"acme/big-1\"," + restricted.substring(1)),
                seen.get(1));
        assertEquals(
                Map.of("OPENCODE_CONFIG_CONTENT", "{\"model\":\"acme/big-1\"}"),
                AgentKind.OPENCODE.environment(MODEL, true));
        assertEquals(Map.of(), AgentKind.OPENCODE.environment(Optional.empty(), true));
        assertEquals(AgentKind.OPENCODE.environment(), AgentKind.OPENCODE.environment(Optional.empty(), false));
    }

    @Test
    void aModelIsNeverReadAsAnOption() {
        for (String id : List.of("--yolo", "-m", "", " ", "a b", "a\"b", "a\\b", "$(id)", "a;b", "a\nb")) {
            assertThrows(IllegalArgumentException.class, () -> new ModelChoice(id, "x"), id);
            assertTrue(ModelChoice.of(id, "x").isEmpty(), id);
        }
        for (String id : List.of("opus[1m]", "openrouter/~acme/big-latest:tee", "acme/big#high")) {
            assertEquals(id, new ModelChoice(id, "").name());
        }
    }

    private List<ModelChoice> listed(AgentKind kind, String output) throws IOException {
        Path answer = Files.writeString(root.resolve("answer"), output);
        script(bin, kind.program(), "{ pwd; echo \"$*\"; cat; } > " + root.resolve("seen") + "\ncat " + answer + "\n");
        return agents().models(kind, clone);
    }

    @Test
    void theModelsOfClaudeCodeComeFromItsProtocolWithoutItsOwnDefault() throws IOException {
        assertEquals(
                List.of(new ModelChoice("opus", "Opus 5.6"), new ModelChoice("claude-haiku-5-5", "Haiku 5.5")),
                listed(AgentKind.CLAUDE, """
                        {"type":"system"}
                        not json
                        {"type":"control_response","response":{"subtype":"success","response":{"models":[\
                        {"value":"default","displayName":"Default (recommended)"},\
                        {"value":"opus","displayName":"Opus 5.6"},{"value":"--evil","displayName":"Evil"},\
                        {"value":"claude-haiku-5-5","displayName":"Haiku 5.5"}]}}}
                        """));
        List<String> seen = Files.readAllLines(root.resolve("seen"));
        assertEquals(bin.toString(), seen.getFirst(), "never in the clone");
        assertTrue(seen.get(1).contains("--no-session-persistence"), seen.get(1));
        assertTrue(seen.get(1).contains("\"disableAllHooks\":true"), seen.get(1));
        assertTrue(seen.get(2).contains("\"subtype\":\"initialize\""), seen.get(2));
        assertEquals(3, seen.size(), "nothing is asked of a model");
    }

    @Test
    void theModelsOfTheOthersComeFromTheirCommands() throws IOException {
        assertEquals(List.of(new ModelChoice("gpt-6.2-sol", "GPT-6.2-Sol")), listed(AgentKind.CODEX, """
                        {"models":[{"slug":"gpt-6.2-sol","display_name":"GPT-6.2-Sol","visibility":"list"},\
                        {"slug":"gpt-reserve","display_name":"GPT-Reserve","visibility":"hide"}]}
                        """));
        assertEquals("debug models", Files.readAllLines(root.resolve("seen")).get(1));
        assertEquals(
                List.of(new ModelChoice("acme/big-1", ""), new ModelChoice("openrouter/~acme/big", "")),
                listed(AgentKind.OPENCODE, "acme/big-1\nWarning\nopenrouter/~acme/big\n"));
        assertEquals(
                "models --standalone", Files.readAllLines(root.resolve("seen")).get(1));
        assertEquals(List.of(new ModelChoice("acme/big-1", "")), listed(AgentKind.PI, """
                        Some notice
                        provider  model   context  max-out
                        acme      big-1   1M       128K
                        """));
    }

    @Test
    void anAgentWithoutAListIsNotRunAndOneThatFailsSaysSo() throws IOException {
        script(bin, "copilot", "touch " + root.resolve("ran") + "\n");
        assertEquals(List.of(), agents().models(AgentKind.COPILOT, clone));
        assertFalse(Files.exists(root.resolve("ran")));

        assertThrows(IOException.class, () -> listed(AgentKind.PI, "No models available\n"));
        assertThrows(IOException.class, () -> listed(AgentKind.CODEX, "{ not json"));
        script(bin, "opencode", "echo acme/big-1; exit 1\n");
        assertThrows(IOException.class, () -> agents().models(AgentKind.OPENCODE, clone));
        // One of the repository is never run
        Files.delete(bin.resolve("pi"));
        script(clone, "pi", "touch " + root.resolve("ran") + "\n");
        environment.put("PATH", clone + File.pathSeparator + bin);
        assertThrows(IOException.class, () -> agents().models(AgentKind.PI, clone));
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void anAgentThatAsksSomethingFirstIsOpenButNotReady() throws IOException {
        herdr(refusal("agent_not_found"), refusal("agent_not_ready"), "echo '{}'");
        assertFalse(agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "t", false)
                .ready());
    }

    @Test
    void aStartupTimeoutKeepsOnlyTheExpectedAgentWaitingInItsOriginalPane() throws IOException {
        Path calls = herdr(
                inTurn(refusal("agent_not_found"), agent("w1:p7", "term_7", "blocked")), refusal("timeout"), PANE);
        Agents.Opened opened = agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "t", false);
        assertFalse(opened.ready());
        assertEquals(Tab.State.BLOCKED, agents().tabState(opened.tab(), clone).state());
        assertFalse(Files.readString(calls).contains("pane close"));
    }

    @Test
    void theExpectedAgentCanBecomeReadyJustAfterStartupTimesOut() throws IOException {
        Path calls =
                herdr(inTurn(refusal("agent_not_found"), agent("w1:p7", "term_7", "idle")), refusal("timeout"), PANE);
        assertTrue(agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "t", false)
                .ready());
        assertFalse(Files.readString(calls).contains("pane close"));
    }

    @Test
    void aReplacementTerminalCannotRescueAFailedLaunch() throws IOException {
        herdr(inTurn(refusal("agent_not_found"), agent("w1:p7", "term_8", "idle")), refusal("timeout"), PANE);
        assertThrows(IOException.class, () -> agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "t", false));
    }

    @Test
    void anAgentWaitsForTheShellOfItsTab() throws IOException {
        Path tried = root.resolve("tried");
        Path calls = herdr(
                refusal("agent_not_found"),
                "if [ -e " + tried + " ]; then echo '{}'; else touch " + tried + "; " + refusal("agent_pane_busy")
                        + "; fi",
                "echo '{}'");
        assertTrue(agents().openTab(AgentKind.PI, clone, Optional.empty(), "t", false)
                .ready());
        List<String> seen = Files.readAllLines(calls);
        assertEquals(4, seen.size(), seen.toString());
        assertEquals(seen.get(2), seen.get(3));
    }

    @Test
    void anAgentThatDoesNotStartLeavesNoTabBehind() throws IOException {
        Path calls = herdr(
                refusal("agent_not_found"),
                refusal("timeout"),
                "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_7\"}}}'");
        IOException refused = assertThrows(
                IOException.class, () -> agents().openTab(AgentKind.PI, clone, Optional.empty(), "t", false));
        assertEquals("pi did not start in its Herdr tab: it said no", refused.getMessage());
        List<String> seen = Files.readAllLines(calls);
        assertEquals(List.of("pane get w1:p7", "pane close w1:p7"), seen.subList(seen.size() - 2, seen.size()));
    }

    @Test
    void aConversationWhoseAgentRunsStillOpensNoOtherTab() throws IOException {
        Path calls = herdr(agent("w1:p3", "term_3", "idle"), "exit 1", "echo '{}'");
        Agents.Opened opened = agents().openTab(AgentKind.CLAUDE, clone, Optional.of("c1"), "t", true);
        assertEquals(new Tab("w1:p3", "term_3", Herdr.name(AgentKind.CLAUDE, "c1")), opened.tab());
        assertEquals(
                List.of(
                        "agent get " + Herdr.name(AgentKind.CLAUDE, "c1"),
                        "agent focus " + Herdr.name(AgentKind.CLAUDE, "c1")),
                Files.readAllLines(calls));
    }

    @Test
    void aMessageGoesOnceAsOneArgumentAfterTheTrust() throws IOException {
        Path calls = herdr("exit 1", "exit 1", "echo '{}'");
        assertEquals(Tab.Sent.SENT, agents().send(TAB, clone, "first line\nsecond; $(id)"));
        assertEquals(
                List.of("agent prompt luna-1 first line"),
                Files.readAllLines(calls).subList(0, 1));
        assertEquals("first line\nsecond; $(id)", Files.readString(root.resolve("prompt")));

        herdr("exit 1", "exit 1", refusal("agent_blocked"));
        assertEquals(Tab.Sent.BLOCKED, agents().send(TAB, clone, "hi"));
        herdr("exit 1", "exit 1", refusal("agent_not_found"));
        assertEquals(Tab.Sent.GONE, agents().send(TAB, clone, "hi"));

        // Typed or not, nobody knows: never an error that reads as not sent
        for (String unsure : List.of(refusal("timeout"), refusal("agent_prompt_stalled"), "exit 1", "kill -9 $$")) {
            Path once = herdr("exit 1", "exit 1", unsure);
            assertEquals(Tab.Sent.UNCERTAIN, agents().send(TAB, clone, "hi there"), unsure);
            assertEquals(List.of("agent prompt luna-1 hi there"), sentIn(once), unsure);
        }
        herdr("exit 1", "exit 1", refusal("server_unavailable"));
        assertEquals(
                "Herdr refused: it said no",
                assertThrows(IOException.class, () -> agents().send(TAB, clone, "hi"))
                        .getMessage());

        Path refusedCalls = herdr("exit 1", "exit 1", "echo '{}'");
        Agents refusing = refusing();
        assertEquals(
                "not trusted",
                assertThrows(IOException.class, () -> refusing.send(TAB, clone, "hi"))
                        .getMessage());
        assertFalse(Files.exists(refusedCalls));
    }

    @Test
    void aMessageIsNeverACommandOfTheAgentsInterface() throws IOException {
        herdr("exit 1", "exit 1", "echo '{}'");
        for (String typed : List.of(
                "!touch bang",
                " \n\t!touch bang",
                "\u200b\ufeff\u00a0!touch bang",
                "/compact now",
                "#note this",
                "@file look",
                "&run this",
                "--wait",
                "exit",
                "Question: why?")) {
            agents().send(TAB, clone, typed);
            String sent = Files.readString(root.resolve("prompt"));
            assertTrue(sent.startsWith("Question: ") && !sent.substring(10).isBlank(), sent);
            assertEquals(typed.replaceAll("^[\\s\u200b\ufeff\u00a0]+", ""), TabMessage.typed(sent));
        }
        // What the end of a paste would let through
        agents().send(TAB, clone, "a b\u001b[201~\r!touch bang");
        assertEquals("a b[201~\n!touch bang", Files.readString(root.resolve("prompt")));
        agents().send(TAB, clone, "Où est le pom?");
        assertEquals("Où est le pom?", Files.readString(root.resolve("prompt")));

        Path calls = herdr("exit 1", "exit 1", "echo '{}'");
        assertThrows(IOException.class, () -> agents().send(TAB, clone, " \n\u200b"));
        assertFalse(Files.exists(calls));
    }

    @Test
    void aTabIsFollowedStoppedAndClosedWithoutTheTrustNorTheFolder() throws IOException {
        String agent = agent("w1:p7", "term_7", "working");
        String pane = "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_7\"}}}'";
        // A herdr of the repository itself is never the one that runs
        script(clone.resolve("bin"), "herdr", "touch " + root.resolve("ran") + "\n");
        environment.put("PATH", clone.resolve("bin") + File.pathSeparator + environment.get("PATH"));
        for (boolean deleted : List.of(false, true)) {
            if (deleted) {
                Files.delete(clone.resolve("bin/herdr"));
                Files.delete(clone.resolve("bin"));
                Files.delete(clone);
            }
            Path calls = herdr(agent, "exit 1", pane);
            assertEquals(new Tab.Look(Tab.State.READY, true, 0), refusing().tabState(TAB, clone));
            assertTrue(refusing().focusTab(TAB, clone));
            refusing().stopTab(AgentKind.CLAUDE, TAB, clone);
            assertTrue(refusing().closeTab(TAB, clone));
            assertEquals(
                    List.of(
                            "agent get luna-1",
                            "agent focus luna-1",
                            "agent send-keys luna-1 esc",
                            "pane get w1:p7",
                            "pane close w1:p7"),
                    Files.readAllLines(calls));
            assertThrows(IOException.class, () -> refusing().send(TAB, clone, "and then?"));
            assertThrows(
                    IOException.class,
                    () -> refusing().openTab(AgentKind.CLAUDE, clone, Optional.of("c1"), "t", false));
            assertEquals(5, Files.readAllLines(calls).size());
        }
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void aClaudeStartupDialogCanStillBeIdle() throws IOException {
        herdr(agent("w1:p7", "term_7", "idle").replace("}}}", ",\"interactive_ready\":false}}}"), "exit 1", "exit 1");
        assertEquals(Tab.State.BLOCKED, agents().tabState(TAB, clone).state());
    }

    @Test
    void anUnreadableLookupDoesNotMeanTheTabIsGone() throws IOException {
        herdr(inTurn("echo 'truncated'", agent("w1:p7", "term_7", "idle")), "exit 1", "exit 1");
        assertThrows(IOException.class, () -> agents().tabState(TAB, clone));
        assertEquals(Tab.State.READY, agents().tabState(TAB, clone).state());
    }

    @Test
    void howTheAgentStandsComesFromItsOwnPaneOnly() throws IOException {
        herdr(agent("w1:p7", "term_7", "blocked"), "exit 1", "exit 1");
        assertEquals(new Tab.Look(Tab.State.BLOCKED, false, 0), agents().tabState(TAB, clone));
        herdr(agent("w1:p7", "term_7", "idle"), "exit 1", "exit 1");
        assertEquals(Tab.State.READY, agents().tabState(TAB, clone).state());
        herdr(
                "echo '{\"result\":{\"agent\":{\"agent\":\"opencode\",\"agent_status\":\"working\","
                        + "\"state_change_seq\":46,\"pane_id\":\"w1:p7\",\"terminal_id\":\"term_7\"}}}'",
                "exit 1",
                "exit 1");
        assertEquals(new Tab.Look(Tab.State.READY, true, 46), agents().tabState(TAB, clone));
        // Another pane took the id of the one closed
        herdr(agent("w1:p7", "term_8", "idle"), "exit 1", "exit 1");
        assertEquals(Tab.State.GONE, agents().tabState(TAB, clone).state());
        herdr(refusal("agent_not_found"), "exit 1", "exit 1");
        assertEquals(Tab.State.GONE, agents().tabState(TAB, clone).state());
    }

    @Test
    void closingClosesThePaneGhLunaOpenedAndNoOther() throws IOException {
        String mine = "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_7\"}}}'";
        Path calls = herdr("exit 1", "exit 1", mine);
        assertTrue(agents().closeTab(TAB, clone));
        assertEquals(List.of("pane get w1:p7", "pane close w1:p7"), Files.readAllLines(calls));

        calls = herdr("exit 1", "exit 1", "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_9\"}}}'");
        assertFalse(agents().closeTab(TAB, clone));
        assertEquals(List.of("pane get w1:p7"), Files.readAllLines(calls));

        calls = herdr("exit 1", "exit 1", refusal("pane_not_found"));
        assertFalse(agents().closeTab(TAB, clone));

        herdr("exit 1", "exit 1", refusal("server_unavailable"));
        assertEquals(
                "Herdr refused: it said no",
                assertThrows(IOException.class, () -> agents().closeTab(TAB, clone))
                        .getMessage());
    }

    @Test
    void aStopPressesEscapeInTheTab() throws IOException {
        Path calls = herdr("exit 1", "exit 1", "echo '{}'");
        agents().stopTab(AgentKind.OPENCODE, TAB, clone);
        assertEquals(List.of("agent send-keys luna-1 esc esc"), Files.readAllLines(calls));
    }

    private static final String THREAD = "01a2af30-25ff-7a13-9d2e-5b1f0c7e4a10";
    private static final String OTHER = "01a2af33-476e-7c02-8a40-3e9d1b6f2c55";

    /** The title Codex gives its tab: its activity, the thread cut short, then its name or, without one, its id. */
    private static String title(String thread, String name) {
        return "⠋ " + thread.substring(0, 29) + "... | " + name;
    }

    private static String codexAgent(String title) {
        return "echo '{\"result\":{\"agent\":{\"agent\":\"codex\",\"agent_status\":\"idle\",\"pane_id\":\"w1:p7\","
                + "\"terminal_id\":\"term_7\",\"terminal_title\":\"" + title + "\"}}}'";
    }

    /** Herdr's answers to {@code agent get}, one each time and the last one again: none runs at first. */
    private String inTurn(String... answers) {
        StringBuilder script = new StringBuilder("n=$(cat " + root.resolve("turn")
                + " 2>/dev/null || echo 0); echo $((n+1)) > " + root.resolve("turn") + "; case $n in ");
        for (int i = 0; i < answers.length; i++) {
            script.append(i == answers.length - 1 ? "*" : String.valueOf(i))
                    .append(") ")
                    .append(answers[i])
                    .append(" ;; ");
        }
        return script + "esac";
    }

    /** A codex that lists these MCP servers, and writes down how it was asked. */
    private void codexListing(String answer) throws IOException {
        script(bin, "codex", "echo \"$*\" > " + root.resolve("listed") + "\n" + answer + "\n");
    }

    private static final String PANE = "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_7\"}}}'";

    @Test
    void codexOpensReadOnlyInItsTabAndItsThreadIsReadFromItsTitle() throws IOException {
        Path calls = herdr(
                inTurn(refusal("agent_not_found"), codexAgent("Codex"), codexAgent(title(THREAD, THREAD))),
                "echo '{}'",
                "echo 'Starting'");
        codexListing("echo '[{\"name\":\"it\\\\\"s\"},{\"name\":\"docs\"}]'");
        environment.put("CODEX_HOME", root.resolve("codex home").toString());

        Agents.Opened opened = agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "gh-luna Codex", false);

        assertEquals(THREAD, opened.session());
        assertTrue(opened.ready());
        assertEquals(Optional.of(THREAD), opened.tab().thread());
        String closed =
                "--disable multi_agent --disable multi_agent_v2 --disable apps --disable hooks --disable plugins"
                        + " -c project_root_markers=[] -c projects={\"" + clone + "\"={trust_level=\"untrusted\"}}";
        assertEquals(
                "mcp list --json " + closed,
                Files.readString(root.resolve("listed")).strip());
        List<String> seen = Files.readAllLines(calls);
        assertTrue(seen.get(1).contains(" --no-focus"), seen.get(1));
        assertTrue(seen.get(1).contains("--env CODEX_HOME=" + root.resolve("codex home") + " "), seen.get(1));
        assertTrue(seen.get(1).contains("--env GH_TOKEN= "), seen.get(1));
        assertEquals(
                "agent start " + opened.tab().name() + " --kind codex --pane w1:p7 --timeout 30000 -- --no-daemon "
                        + closed + " -c default_permissions=\"gh-luna\""
                        + " -c permissions={\"gh-luna\"={filesystem={\":root\"=\"read\",\""
                        + root.resolve("codex home/auth.json") + "\"=\"deny\"}}}"
                        + " -c approval_policy=\"never\" -c web_search=\"disabled\" -c agents.enabled=false"
                        + " -c notify=[] -c check_for_update_on_startup=false"
                        + " -c mcp_servers={\"docs\"={enabled=false},\"it\\\"s\"={enabled=false},"
                        + "\"codex_tui\"={command=\"false\",enabled=false}}"
                        + " -c tui.terminal_title=[\"spinner\",\"thread-id\",\"thread\"]",
                seen.get(2));
        assertFalse(seen.stream().anyMatch(call -> call.contains("send-keys")), seen.toString());
    }

    @Test
    void twoCodexTabsInOneFolderKeepTheirOwnPaneNameAndThread() throws IOException {
        herdr(inTurn(refusal("agent_not_found"), codexAgent(title(THREAD, THREAD))), "echo '{}'", PANE);
        codexListing("echo '[]'");
        Agents.Opened first = agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "t", false);
        Files.delete(root.resolve("turn"));
        herdr(inTurn(refusal("agent_not_found"), codexAgent(title(OTHER, OTHER))), "echo '{}'", PANE);
        codexListing("echo '[]'");
        Agents.Opened second = agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "t", false);

        assertEquals(THREAD, first.session());
        assertEquals(OTHER, second.session());
        assertFalse(first.tab().name().equals(second.tab().name()));
    }

    @Test
    void codexGoesOnWithAThreadUnderTheSameRestrictions() throws IOException {
        // The name of the thread may hold the id of another
        Path calls =
                herdr(inTurn(refusal("agent_not_found"), codexAgent(title(THREAD, "see " + OTHER))), "echo '{}'", PANE);
        codexListing("echo '[]'");
        Agents.Opened opened = agents().openTab(AgentKind.CODEX, clone, Optional.of(THREAD), "t", false);
        assertEquals(THREAD, opened.session());
        String start = Files.readAllLines(calls).get(2);
        assertTrue(start.contains(" -- resume --no-daemon --disable multi_agent "), start);
        assertTrue(start.contains("\":root\"=\"read\""), start);
        assertTrue(start.endsWith(" " + THREAD), start);
        assertThrows(
                IOException.class, () -> agents().openTab(AgentKind.CODEX, clone, Optional.of("--yolo"), "t", false));
    }

    @Test
    void codexsQuestionAboutTheFolderIsAnsweredOnceAndOnlyWhenItSavesNothing() throws IOException {
        String restricted = "printf 'Folder access\\n› 1. Open restricted\\n  2. Back\\n'";
        Path calls = herdr(
                inTurn(
                        refusal("agent_not_found"),
                        codexAgent("Codex"),
                        codexAgent("Codex"),
                        codexAgent(title(THREAD, THREAD))),
                "echo '{}'",
                "if [ \"$1 $2\" = 'pane read' ]; then " + restricted + "; else echo '{}'; fi");
        codexListing("echo '[]'");
        Agents.Opened opened = agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "t", false);
        assertEquals(
                List.of("agent send-keys " + opened.tab().name() + " enter"),
                Files.readAllLines(calls).stream()
                        .filter(call -> call.contains("send-keys"))
                        .toList());

        assertTrue(CodexTab.asksToOpenRestricted("Folder access\n› 1. Open restricted\n  2. Back"));
        for (String other : List.of(
                "Folder access\n› 1. Trust and continue\n  2. Open restricted",
                "Folder access\n  1. Open restricted\n› 2. Back",
                "› 1. Sign in with ChatGPT",
                "› 1. Open restricted",
                "")) {
            assertFalse(CodexTab.asksToOpenRestricted(other), other);
        }
    }

    @Test
    void aTrustPromptKeepsTheTabUntilTheRequestedThreadAppears() throws IOException {
        Path calls = herdr(
                inTurn(refusal("agent_not_found"), codexAgent("Codex")),
                refusal("agent_not_ready"),
                "echo 'Folder access · Trust and continue'");
        codexListing("echo '[]'");
        Agents.Opened opened = agents().openTab(AgentKind.CODEX, clone, Optional.of(THREAD), "t", false);
        Tab pending = opened.tab();
        assertFalse(opened.ready());
        assertEquals(Tab.State.BLOCKED, agents().tabState(pending, clone).state());
        assertEquals(Tab.Sent.BLOCKED, agents().send(pending, clone, "question"));
        assertEquals(pending, agents().checkThread(pending, clone));
        assertTrue(Files.readAllLines(calls).stream()
                .noneMatch(line ->
                        line.contains("send-keys") || line.contains("pane close") || line.contains("agent prompt")));
        herdr(codexAgent(title(OTHER, OTHER)), "exit 1", PANE);
        assertEquals(Tab.State.GONE, agents().tabState(pending, clone).state());
        herdr(codexAgent(title(THREAD, THREAD)).replace("term_7", "term_9"), "exit 1", PANE);
        assertEquals(Tab.State.GONE, agents().tabState(pending, clone).state());
        herdr(codexAgent(title(THREAD, "resumed")), "exit 1", PANE);
        assertEquals(pending.showing(THREAD), agents().checkThread(pending, clone));
    }

    @Test
    void aCodexThatShowsNoThreadLeavesNoTabBehind() throws IOException {
        // It left on its own, as when its settings cannot be read
        Path calls = herdr(refusal("agent_not_found"), "echo '{}'", PANE);
        codexListing("echo '[]'");
        IOException refused = assertThrows(
                IOException.class, () -> agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "t", false));
        assertTrue(refused.getMessage().contains("Run codex in a terminal"), refused.getMessage());
        assertEquals("pane close w1:p7", Files.readAllLines(calls).getLast());
    }

    @Test
    void withoutTheListOfItsMcpServersNoCodexTabOpens() throws IOException {
        for (String answer : List.of("exit 1", "echo 'not json'", "echo '{}'", "echo '[{\"id\":1}]'")) {
            Path calls = herdr(refusal("agent_not_found"), "echo '{}'", PANE);
            codexListing(answer);
            IOException refused = assertThrows(
                    IOException.class, () -> agents().openTab(AgentKind.CODEX, clone, Optional.empty(), "t", false));
            assertTrue(refused.getMessage().contains("MCP servers"), refused.getMessage());
            assertFalse(Files.exists(calls), answer);
        }
    }

    @Test
    void aCodexTabMovedToAnotherThreadIsNoLongerGhLunas() throws IOException {
        Tab tab = TAB.showing(THREAD);
        for (String same : List.of(title(THREAD, "My " + OTHER), "Codex", "")) {
            herdr(codexAgent(same), "exit 1", PANE);
            assertEquals(Tab.State.READY, agents().tabState(tab, clone).state(), same);
            assertEquals(Tab.Sent.SENT, agents().send(tab, clone, "hi"), same);
        }

        Path calls = herdr(codexAgent(title(OTHER, "My " + THREAD)), "exit 1", PANE);
        assertEquals(Tab.State.GONE, agents().tabState(tab, clone).state());
        assertEquals(Tab.Sent.GONE, agents().send(tab, clone, "hi"));
        assertFalse(agents().focusTab(tab, clone));
        assertFalse(agents().closeTab(tab, clone));
        agents().stopTab(AgentKind.CODEX, tab, clone);
        assertTrue(
                Files.readAllLines(calls).stream()
                        .allMatch(call -> call.startsWith("agent get") || call.startsWith("pane get")),
                Files.readString(calls));
    }

    @Test
    void inHerdrAppTheCommandToContinueIsGivenAndNoTabOpens() throws IOException {
        Path calls = herdr("echo '{}'", "echo '{}'", "echo '{}'");
        environment.remove("HERDR_ENV");
        environment.put("HC_TERMINAL_ID", "t1");
        assertFalse(agents().tabs());
        IOException refused =
                assertThrows(IOException.class, () -> agents().open(AgentKind.CLAUDE, clone, "s1", "gh-luna"));
        assertTrue(refused.getMessage().endsWith("run: claude --resume s1"), refused.getMessage());
        assertThrows(IOException.class, () -> agents().openTab(AgentKind.CLAUDE, clone, Optional.empty(), "t", false));
        assertFalse(Files.exists(calls));
    }

    @Test
    void neitherTheTokenNorTheTerminalNorAnOuterClaudeIsPassedOn() {
        for (String name : List.of(
                "GH_TOKEN",
                "GITHUB_TOKEN",
                "gh_token",
                "OPENCODE_PERMISSION",
                "HERDR_ENV",
                "HERDR_PANE_ID",
                "HC_TERMINAL_ID",
                "CLAUDECODE",
                "CLAUDE_CODE_SESSION_ID",
                "CLAUDE_CODE_MESSAGING_TOKEN")) {
            assertTrue(Agents.withheld(name), name);
        }
        // How the user signs in and picks a provider
        for (String name : List.of(
                "ANTHROPIC_API_KEY",
                "CLAUDE_CODE_OAUTH_TOKEN",
                "CLAUDE_CODE_USE_BEDROCK",
                "CLAUDE_CONFIG_DIR",
                "OPENAI_API_KEY",
                "PATH")) {
            assertFalse(Agents.withheld(name), name);
        }
    }

    @Test
    void refusesOldOrUnreadableVersionsBeforeSendingThePrompt() throws IOException {
        for (String probe : List.of("echo 1.9.99", "echo unknown", "echo 2.0.0; exit 1")) {
            rawScript(
                    bin, "pi", "if [ \"$1\" = --version ]; then " + probe + "; exit; fi\ntouch " + root.resolve("ran"));
            IOException failure = assertThrows(IOException.class, () -> ask(AgentKind.PI, "hi"));
            assertTrue(failure.getMessage().contains("Upgrade pi to 1.12.0"), failure.getMessage());
            assertFalse(Files.exists(root.resolve("ran")));
        }
    }

    @Test
    void theVersionIsReadAwayFromTheCurrentFolder() throws IOException {
        rawScript(bin, "pi", "echo; echo \"$1 $(pwd)\"\n");
        assertEquals(Optional.of("--version " + bin), agents().version(AgentKind.PI));
        rawScript(bin, "claude", "echo broken; exit 1\n");
        assertEquals(Optional.empty(), agents().version(AgentKind.CLAUDE));
    }

    @Test
    void aTabWhoseAgentHerdrNeverAnswersAboutIsNotLeftOpen() throws IOException {
        Path calls = herdr(
                refusal("agent_not_found"),
                "exec sleep 30",
                "echo '{\"result\":{\"pane\":{\"terminal_id\":\"term_7\"}}}'");
        Herdr herdr = new Herdr(bin.resolve("herdr"), Optional.of("w1"), Duration.ofSeconds(2), Duration.ofMillis(100));
        IOException late = assertThrows(
                IOException.class,
                () -> herdr.start(
                        AgentKind.PI,
                        clone,
                        "p1",
                        List.of(),
                        "t",
                        Map.of(),
                        false,
                        Optional.empty(),
                        Optional.empty()));
        assertEquals("Herdr did not answer in time", late.getMessage());
        List<String> seen = Files.readAllLines(calls);
        assertEquals(List.of("pane get w1:p7", "pane close w1:p7"), seen.subList(seen.size() - 2, seen.size()));
    }
}
