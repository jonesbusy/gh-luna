package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent.Failed;
import io.github.jonesbusy.ghluna.agent.AgentEvent.Reason;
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
                    List.of(clone.toString(), String.join(" ", kind.arguments()), "what is this?"),
                    Files.readAllLines(seen));
        }
    }

    @Test
    void theArgumentsLeaveNoToolThatWritesRunsOrCallsOut() {
        assertEquals(
                "-p --output-format stream-json --verbose --include-partial-messages --tools Read,Grep,Glob"
                        + " --strict-mcp-config --setting-sources user --permission-mode dontAsk --permission-prompts none",
                String.join(" ", AgentKind.CLAUDE.arguments()));
        assertEquals(
                "run --standalone --format json --agent gh-luna", String.join(" ", AgentKind.OPENCODE.arguments()));
        assertEquals(
                "{\"agent\":{\"gh-luna\":{\"mode\":\"primary\",\"permission\":{\"*\":\"deny\",\"read\":\"allow\","
                        + "\"grep\":\"allow\",\"glob\":\"allow\",\"list\":\"allow\",\"external_directory\":\"deny\"}}}}",
                AgentKind.OPENCODE.environment().get("OPENCODE_CONFIG_CONTENT"));
        assertEquals("1", AgentKind.OPENCODE.environment().get("OPENCODE_DISABLE_PROJECT_CONFIG"));
        assertEquals(
                "--mode json --tools read,grep,find,ls --no-mcp --no-approve",
                String.join(" ", AgentKind.PI.arguments()));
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
        IOException failed = assertThrows(IOException.class, () -> ask(AgentKind.PI, "hi"));
        assertEquals("pi could not be started", failed.getMessage());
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
    void theVersionIsReadAwayFromTheCurrentFolder() throws IOException {
        script(bin, "pi", "echo; echo \"$1 $(pwd)\"\n");
        assertEquals(Optional.of("--version " + bin), agents().version(AgentKind.PI));
        script(bin, "claude", "echo broken; exit 1\n");
        assertEquals(Optional.empty(), agents().version(AgentKind.CLAUDE));
    }
}
