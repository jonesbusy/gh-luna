package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CopilotAssignmentTest extends FakeGitHub {
    @Test
    void templatesCannotAssignCopilotWithoutConfirmation() {
        var template = new IssueTemplate(
                "bug.md", "Bug", "", "", "", List.of(), List.of("bob", "copilot-swe-agent[bot]"), Optional.empty());
        assertEquals(List.of("bob"), IssueDraft.of(template, "Bug", "").assignees());
    }

    private static final String ISSUE = "/repos/octocat/gh-luna/issues/7";
    private static final String ADD = ISSUE + "/assignees";
    private static final String TARGET = """
            {"data":{"repository":{"id":"R1","nameWithOwner":"octocat/gh-luna","viewerPermission":"WRITE",
              "defaultBranchRef":{"name":"main"},"issue":{"id":"I7"},
              "suggestedActors":{"nodes":[{"__typename":"Bot","login":"copilot-swe-agent"}]}}}}
            """;
    private static final String OPEN = """
            {"node_id":"I7","number":7,"state":"open","assignees":[{"login":"alice"}]}
            """;
    private static final String ASSIGNED = OPEN.replace("alice", "copilot-swe-agent[bot]");
    private static final CopilotTarget CONFIRMED = new CopilotTarget("main", false, "R1", "I7");

    private IssueClient client() {
        return new IssueClient(() -> Optional.of(TOKEN), endpoint());
    }

    @Test
    void addsOnlyTheAgentEvenWhenAnotherPersonJoinedDuringConfirmation() throws IOException {
        reply("POST", "/graphql", 200, TARGET);
        reply("GET", ISSUE, 200, OPEN);
        IssueClient client = client();
        CopilotTarget target = client.copilotTarget(REPO, 7);
        assertEquals(CONFIRMED, target);
        assertTrue(bodies.getFirst().contains("suggestedActors(capabilities: [CAN_BE_ASSIGNED], first: 100)"));
        String changed = OPEN.replace("]", """
                ,{"login":"bob"}]""");
        reply("GET", ISSUE, 200, changed);
        reply("POST", ADD, 201, changed.replace("]", """
                ,{"login":"copilot-swe-agent[bot]"}]"""));
        client.assignCopilot(REPO, 7, target, "Fix the tests");
        assertEquals(
                List.of("POST /graphql", "GET " + ISSUE, "POST /graphql", "GET " + ISSUE, "POST " + ADD), requests);
        assertEquals(GitHubHttp.JSON.readTree("""
                {"assignees":["copilot-swe-agent[bot]"],"agent_assignment":{
                  "target_repo":"octocat/gh-luna","base_branch":"main","custom_instructions":"Fix the tests"}}
                """), GitHubHttp.JSON.readTree(lastBody));
    }

    @Test
    void requiresSignInWriteAccessAndTheCodingBot() {
        assertThrows(SignInRequired.class, () -> new IssueClient(Optional::empty, endpoint()).copilotTarget(REPO, 7));
        assertTrue(requests.isEmpty());
        reply("GET", ISSUE, 200, OPEN);
        for (String response : List.of(
                TARGET.replace("WRITE", "READ"),
                TARGET.replace("Bot", "User"),
                TARGET.replace("copilot-swe-agent", "copilot-pull-request-reviewer"),
                TARGET.replace("nodes", "missing"),
                TARGET.replace("octocat", "someone"),
                TARGET.replace("I7", "I8"))) {
            reply("POST", "/graphql", 200, response);
            assertThrows(IOException.class, () -> client().assignCopilot(REPO, 7, CONFIRMED, ""));
        }
        assertTrue(requests.stream().noneMatch(request -> request.endsWith(ADD)));
    }

    @Test
    void refusesAChangedTargetClosedIssueOrExistingAssignment() throws IOException {
        reply("POST", "/graphql", 200, TARGET);
        reply("GET", ISSUE, 200, OPEN);
        for (CopilotTarget stale : List.of(
                new CopilotTarget("old", false, "R1", "I7"),
                new CopilotTarget("main", false, "R2", "I7"),
                new CopilotTarget("main", false, "R1", "I8"))) {
            assertThrows(IOException.class, () -> client().assignCopilot(REPO, 7, stale, ""));
        }
        reply("GET", ISSUE, 200, OPEN.replace("open", "closed"));
        assertThrows(IOException.class, () -> client().assignCopilot(REPO, 7, CONFIRMED, ""));
        reply("GET", ISSUE, 200, ASSIGNED);
        assertTrue(client().copilotTarget(REPO, 7).assigned());
        assertThrows(IOException.class, () -> client().assignCopilot(REPO, 7, CONFIRMED, ""));
        assertTrue(requests.stream().noneMatch(request -> request.endsWith(ADD)));
    }

    @Test
    void aLostReplyCanStillBeVerifiedWithoutRepeatingTheAssignment() throws IOException {
        reply("POST", "/graphql", 200, TARGET);
        reply("GET", ISSUE, 200, OPEN);
        server.createContext(ADD, exchange -> {
            try (exchange) {
                requests.add(exchange.getRequestMethod() + " " + ADD);
                exchange.getRequestBody().readAllBytes();
                reply("GET", ISSUE, 200, ASSIGNED);
                // Close the connection after accepting the assignment but before returning headers.
            }
        });
        client().assignCopilot(REPO, 7, CONFIRMED, "");
        assertEquals(List.of("POST /graphql", "GET " + ISSUE, "POST " + ADD, "GET " + ISSUE), requests);
    }

    @Test
    void reportsAnIgnoredAssignmentAfterCheckingAndNeverRetriesAWrite() {
        reply("POST", "/graphql", 200, TARGET);
        reply("GET", ISSUE, 200, OPEN);
        for (int status : List.of(201, 504, 403, 404, 422)) {
            requests.clear();
            reply("POST", ADD, status, status == 201 ? OPEN : "{\"message\":\"refused\"}");
            assertThrows(IOException.class, () -> client().assignCopilot(REPO, 7, CONFIRMED, ""));
            assertEquals(
                    status == 201 || status == 504
                            ? List.of("POST /graphql", "GET " + ISSUE, "POST " + ADD, "GET " + ISSUE)
                            : List.of("POST /graphql", "GET " + ISSUE, "POST " + ADD),
                    requests);
        }
    }
}
