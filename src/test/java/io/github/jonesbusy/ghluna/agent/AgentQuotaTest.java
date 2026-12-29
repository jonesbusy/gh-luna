package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The quotas the agents say, from recorded answers given by scripts in their place: no account, no network. */
@EnabledOnOs({OS.LINUX, OS.MAC})
class AgentQuotaTest {

    private static final Path RECORDED = Path.of("src/test/resources/agents").toAbsolutePath();

    @TempDir
    Path root;

    private Path bin;
    private Path clone;
    private final Map<String, String> environment = new HashMap<>();

    @BeforeEach
    void folders() throws IOException {
        root = root.toRealPath();
        bin = Files.createDirectory(root.resolve("bin"));
        clone = Files.createDirectory(root.resolve("clone"));
        environment.put("PATH", bin + File.pathSeparator + System.getenv("PATH"));
    }

    private Agents agents() {
        return new Agents(_ -> {}, environment::get, false, Duration.ofSeconds(30), Map.of());
    }

    private static void script(Path folder, AgentKind kind, String body) throws IOException {
        Path file = Files.writeString(
                folder.resolve(kind.program()),
                "#!/bin/sh\nif [ \"$1\" = --version ]; then echo 99.0.0; exit; fi\n" + body);
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    private Quota quota(AgentKind kind) {
        return agents().quota(kind, Optional.of(clone), true);
    }

    /** What {@code kind} makes of the answer {@code output}, given once its whole request arrived. */
    private Quota said(AgentKind kind, Path output) throws IOException {
        String request = switch (kind) {
            case CLAUDE -> "read a; read b; printf '%s\\n' \"$a\" \"$b\"";
            case CODEX -> "read a; read b; read c; printf '%s\\n' \"$a\" \"$b\" \"$c\"";
            default -> "cat";
        };
        script(
                bin,
                kind,
                "{ pwd; echo \"$*\"; " + request + "; } > " + root.resolve("seen") + "\n"
                        + (kind == AgentKind.COPILOT ? framed(output) : "cat " + output + "\n")
                        // As the real ones: they stay until their input closes
                        + "cat > /dev/null\n");
        return quota(kind);
    }

    /** Prints {@code output} as Copilot CLI does: a header with its length, and no line break after it. */
    private static String framed(Path output) {
        return "body=$(cat " + output + ")\nprintf 'Content-Length: %s\\r\\n\\r\\n%s' \"${#body}\" \"$body\"\n";
    }

    private Quota recorded(AgentKind kind, String name) throws IOException {
        return said(kind, RECORDED.resolve(name));
    }

    private Quota answer(AgentKind kind, String output) throws IOException {
        return said(kind, Files.writeString(root.resolve("answer"), output));
    }

    private static Quota.Window window(String label, int percent, String resets) {
        return new Quota.Window(label, percent, Optional.empty(), Optional.of(Instant.parse(resets)));
    }

    @Test
    void claudeCodeSaysWhatIsUsedAndGhLunaWhatIsLeft() throws IOException {
        assertEquals(
                new Quota.Left(
                        List.of(window("5h", 82, "2026-08-01T15:00:00Z"), window("week", 61, "2026-08-05T09:00:00Z"))),
                recorded(AgentKind.CLAUDE, "claude-quota.jsonl"));
        List<String> seen = Files.readAllLines(root.resolve("seen"));
        assertEquals(bin.toString(), seen.getFirst(), "never in the clone");
        assertTrue(seen.get(1).contains("--no-session-persistence"), seen.get(1));
        assertTrue(seen.get(2).contains("\"initialize\""), seen.get(2));
        assertTrue(seen.get(3).contains("\"get_usage\""), seen.get(3));
        assertEquals(4, seen.size(), "nothing is asked of a model");
    }

    @Test
    void codexNamesItsWindowsByTheirLength() throws IOException {
        assertEquals(
                new Quota.Left(List.of(
                        new Quota.Window("5h", 45, Optional.empty(), Optional.of(Instant.ofEpochSecond(1785596400))),
                        new Quota.Window(
                                "week", 75, Optional.empty(), Optional.of(Instant.ofEpochSecond(1785920400))))),
                recorded(AgentKind.CODEX, "codex-quota.jsonl"));
        assertEquals("app-server", Files.readAllLines(root.resolve("seen")).get(1));

        Quota.Left swapped = assertInstanceOf(Quota.Left.class, answer(AgentKind.CODEX, """
                {"id":1,"result":{"rateLimits":{"primary":{"usedPercent":100,"windowDurationMins":10080},\
                "secondary":{"usedPercent":99.7,"windowDurationMins":4320}}}}
                """));
        assertEquals(
                List.of("3d", "week"),
                swapped.windows().stream().map(Quota.Window::label).toList());
        assertEquals(1, swapped.windows().getFirst().percent(), "a little left is never 0%");
        assertTrue(swapped.windows().getLast().exhausted());
        assertEquals(Optional.empty(), swapped.back(), "it did not say when");
    }

    @Test
    void copilotSaysItsCreditsInAnAnswerWithoutALineBreak() throws IOException {
        assertEquals(
                new Quota.Left(List.of(new Quota.Window(
                        "credits",
                        69,
                        Optional.of(new Quota.Amount(1043, 1500)),
                        Optional.of(Instant.parse("2026-09-01T00:00:00Z"))))),
                recorded(AgentKind.COPILOT, "copilot-quota.json"));
        List<String> seen = Files.readAllLines(root.resolve("seen"));
        assertEquals("--server --stdio", seen.get(1));
        assertEquals("Content-Length: " + seen.getLast().length(), seen.get(2));
    }

    @Test
    void anUnlimitedPlanSaysSo() throws IOException {
        assertEquals(new Quota.Unlimited(), answer(AgentKind.COPILOT, """
                {"id":1,"result":{"quotaSnapshots":{"premium_interactions":{"isUnlimitedEntitlement":true,\
                "entitlementRequests":0,"usedRequests":0,"remainingPercentage":100}}}}"""));
        assertEquals(new Quota.Unlimited(), answer(AgentKind.CODEX, """
                {"id":1,"result":{"rateLimits":{"primary":null,"secondary":null,"credits":{"unlimited":true}}}}
                """));
    }

    @Test
    void theExhaustedWindowThatEndsLastSaysWhenItWorksAgain() throws IOException {
        Quota.Left left = assertInstanceOf(Quota.Left.class, answer(AgentKind.CLAUDE, """
                {"response":{"subtype":"success","request_id":"quota","response":{"rate_limits_available":true,"rate_limits":{\
                "five_hour":{"utilization":104,"resets_at":"2026-12-29T01:10:00+00:00"},\
                "seven_day":{"utilization":100,"resets_at":"2027-01-03T14:00:00+00:00"}}}}}
                """));
        assertEquals(
                List.of(0, 0),
                left.windows().stream().map(Quota.Window::percent).toList());
        assertEquals(Optional.of(Instant.parse("2027-01-03T14:00:00Z")), left.back());
    }

    @Test
    void signedOutIsNoNumber() throws IOException {
        assertEquals(QuotaRequest.SIGNED_OUT, recorded(AgentKind.CLAUDE, "claude-quota-signed-out.jsonl"));
        assertEquals(QuotaRequest.SIGNED_OUT, recorded(AgentKind.CODEX, "codex-quota-signed-out.jsonl"));
        assertEquals(QuotaRequest.SIGNED_OUT, recorded(AgentKind.COPILOT, "copilot-quota-signed-out.json"));
    }

    @Test
    void anAnswerOfAnotherShapeIsNoNumber() throws IOException {
        assertEquals(QuotaRequest.UNKNOWN, answer(AgentKind.CLAUDE, """
                {"response":{"subtype":"success","request_id":"quota","response":{"rate_limits":{"five_hour":{"utilization":"5"}}}}}
                """));
        assertEquals(QuotaRequest.UNKNOWN, answer(AgentKind.CODEX, "{\"id\":1,\"result\":{}}\n"));
        // A plan without credits: a share of nothing means nothing
        assertEquals(QuotaRequest.UNKNOWN, answer(AgentKind.COPILOT, """
                {"id":1,"result":{"quotaSnapshots":{"premium_interactions":{"entitlementRequests":0,"usedRequests":0,\
                "remainingPercentage":100}}}}"""));
    }

    @Test
    void anOlderVersionOrARefusalSaysWhyWithoutTheAgentsOwnWords() throws IOException {
        assertEquals(
                QuotaRequest.UNSUPPORTED,
                answer(AgentKind.CODEX, "{\"id\":1,\"error\":{\"code\":-32601,\"message\":\"no\"}}\n"));
        assertEquals(
                QuotaRequest.UNSUPPORTED,
                answer(AgentKind.CLAUDE, "{\"response\":{\"subtype\":\"error\",\"request_id\":\"quota\"}}\n"));
        assertEquals(
                QuotaRequest.REFUSED,
                answer(
                        AgentKind.CODEX,
                        "{\"id\":1,\"error\":{\"code\":-32603,\"message\":\"octocat@example.com: offline\"}}\n"));
        assertEquals(
                QuotaRequest.REFUSED,
                answer(
                        AgentKind.CLAUDE,
                        "{\"response\":{\"subtype\":\"success\",\"request_id\":\"quota\",\"response\":"
                                + "{\"rate_limits_available\":true,\"rate_limits\":null}}}\n"));
        script(bin, AgentKind.COPILOT, "echo 'unknown option --server' >&2; exit 1\n");
        assertEquals(QuotaRequest.UNSUPPORTED, quota(AgentKind.COPILOT));
    }

    @Test
    void oneThatHangsEndsAtItsDeadline() throws IOException {
        script(bin, AgentKind.CODEX, "sleep 30\n");
        assertEquals(
                new Quota.Unread("no answer in time"),
                agents().askQuota(
                                AgentKind.CODEX,
                                QuotaRequest.of(AgentKind.CODEX).orElseThrow(),
                                Optional.of(clone),
                                Duration.ofMillis(300)));
    }

    @Test
    void anAgentBehindAProviderIsNotRunNorOneOfTheRepository() throws IOException {
        for (AgentKind kind : List.of(AgentKind.OPENCODE, AgentKind.PI, AgentKind.HERMES)) {
            script(bin, kind, "touch " + root.resolve("ran") + "\n");
            assertEquals(new Quota.ByProvider(), quota(kind));
            assertFalse(kind.hasQuota());
        }
        script(clone, AgentKind.CODEX, "touch " + root.resolve("ran") + "\n");
        environment.put("PATH", clone.toString());
        assertInstanceOf(Quota.Unread.class, quota(AgentKind.CODEX));
        assertFalse(Files.exists(root.resolve("ran")));
    }

    @Test
    void openingTheListAgainStartsNoProcess() throws IOException {
        script(
                bin,
                AgentKind.COPILOT,
                "echo ran >> " + root.resolve("ran") + "\n" + framed(RECORDED.resolve("copilot-quota.json")));
        Agents agents = agents();
        Quota first = agents.quota(AgentKind.COPILOT, Optional.of(clone), false);
        assertEquals(first, agents.quota(AgentKind.COPILOT, Optional.empty(), false));
        assertEquals(1, Files.readAllLines(root.resolve("ran")).size());
        agents.quota(AgentKind.COPILOT, Optional.of(clone), true);
        assertEquals(2, Files.readAllLines(root.resolve("ran")).size(), "r in the doctor asks again");
    }
}
