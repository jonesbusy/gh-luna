package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CopilotFollowUpTest extends FakeGitHub {
    private static final String COMMENTS = "/repos/octocat/gh-luna/issues/42/comments";
    private static final String BODY = "@copilot Fix the tests\n\nKeep \"this\" intact.";
    private static final String TARGET = """
            {"data":{"repository":{"nameWithOwner":"octocat/gh-luna","viewerPermission":"WRITE",
                "pullRequest":{"number":42,"state":"OPEN","author":{"__typename":"User","login":"octocat"},
                "assignedActors":{"nodes":[{"__typename":"User"},{"__typename":"Bot","login":"copilot-swe-agent"}]}}}}}
            """;

    private PullClient client() {
        return new PullClient(() -> Optional.of(TOKEN), endpoint());
    }

    @Test
    void theCodingAgentAndReviewerHaveDistinctAuthorLogins() {
        assertTrue(CopilotTarget.isAgent("Copilot"));
        assertTrue(CopilotTarget.isAgent("copilot-swe-agent"));
        assertFalse(CopilotTarget.isAgent("copilot-pull-request-reviewer[bot]"));
        assertFalse(CopilotTarget.isAgent("copilot-pull-request-reviewer"));
    }

    @Test
    void checksTheOpenPullAndPostsOnlyTheConfirmedComment() throws IOException {
        reply("POST", "/graphql", 200, TARGET);
        reply("POST", COMMENTS, 201, "{\"id\":1}");
        client().copilotFollowUp(REPO, 42, BODY);
        assertEquals(List.of("POST /graphql", "POST " + COMMENTS), requests);
        var lookup = GitHubHttp.JSON.readTree(bodies.getFirst());
        assertEquals(42, lookup.path("variables").path("number").asInt());
        assertTrue(lookup.path("query").asText().contains("author { __typename login }"));
        assertEquals(GitHubHttp.JSON.createObjectNode().put("body", BODY), GitHubHttp.JSON.readTree(lastBody));
    }

    @Test
    void aPullRequestTheBotOpenedInItsOwnNameIsStillItsOwn() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"nameWithOwner":"octocat/gh-luna","viewerPermission":"WRITE",
                    "pullRequest":{"number":42,"state":"OPEN","author":{"__typename":"Bot","login":"copilot-swe-agent"},
                    "assignedActors":{"nodes":[]}}}}}
                """);
        reply("POST", COMMENTS, 201, "{\"id\":1}");
        client().copilotFollowUp(REPO, 42, BODY);
        assertEquals("POST " + COMMENTS, requests.getLast());
    }

    @Test
    void refusesChangedTargetsMissingAccessAndUnverifiedAuthors() {
        for (String stale : List.of(
                TARGET.replace("octocat/", "other/"),
                TARGET.replace("42", "43"),
                TARGET.replace("OPEN", "MERGED"),
                TARGET.replace("OPEN", "CLOSED"),
                TARGET.replace("Bot", "User"),
                TARGET.replace("copilot-swe-agent", "copilot-pull-request-reviewer"),
                TARGET.replace("WRITE", "TRIAGE"),
                TARGET.replace("assignedActors", "missing"),
                "{\"data\":{\"repository\":null}}")) {
            reply("POST", "/graphql", 200, stale);
            assertThrows(IOException.class, () -> client().copilotFollowUp(REPO, 42, BODY));
        }
        assertTrue(requests.stream().allMatch("POST /graphql"::equals));
    }

    @Test
    void anEmptyOrDifferentMentionCannotPost() {
        for (String invalid : List.of("", "@copilot", "@copilot  \n", "@copilot-other Fix it", "Fix it")) {
            assertThrows(IllegalArgumentException.class, () -> client().copilotFollowUp(REPO, 42, invalid));
        }
        assertTrue(requests.isEmpty());
    }

    @Test
    void neverRetriesAnUncertainComment() {
        reply("POST", "/graphql", 200, TARGET);
        reply("POST", COMMENTS, 504, "{\"message\":\"Gateway timeout\"}");
        assertThrows(IOException.class, () -> client().copilotFollowUp(REPO, 42, BODY));
        assertEquals(List.of("POST /graphql", "POST " + COMMENTS), requests);
    }
}
