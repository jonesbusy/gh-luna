package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Runs the real client of the labels of a repository, and how many issues and pull requests carry one against a local fake API: no network, no real token. */
class LabelClientTest extends FakeGitHub {

    private LabelClient client(Optional<Token> token) {
        return new LabelClient(() -> token, endpoint());
    }

    @Test
    void labelsListsTheRepositorysLabelNames() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/labels", 200, """
                [{"name":"bug","color":"d73a4a"},{"name":"needs review","color":"ededed"}]
                """);
        LabelClient.RepoLabels labels = client(Optional.of(TOKEN)).labels(REPO);
        assertEquals(List.of("bug", "needs review"), labels.names());
        assertEquals(Map.of("bug", 0xD73A4A, "needs review", 0xEDEDED), labels.colors());
    }

    @Test
    void createLabelSendsOnlyTheNameAndGivesBackGitHubsColour() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/labels", 201, """
                {"name":"needs triage","color":"c5def5"}
                """);
        LabelClient.RepoLabels created = client(Optional.of(TOKEN)).createLabel(REPO, "needs triage");
        assertEquals("{\"name\":\"needs triage\"}", lastBody);
        assertEquals(List.of("needs triage"), created.names());
        assertEquals(Map.of("needs triage", 0xC5DEF5), created.colors());
    }

    @Test
    void createLabelWithoutPushAccessSaysSo() {
        reply("POST", "/repos/octocat/gh-luna/labels", 403, "{\"message\":\"Forbidden\"}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).createLabel(REPO, "x"));
        assertEquals("Changing the labels of octocat/gh-luna needs push access", refused.getMessage());
    }

    @Test
    void deleteLabelEncodesTheNameInThePath() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/labels/good%20first%20issue%2Fui", 204, "");
        client(Optional.of(TOKEN)).deleteLabel(REPO, "good first issue/ui");
        assertEquals(List.of("DELETE /repos/octocat/gh-luna/labels/good%20first%20issue%2Fui"), requests);
    }

    @Test
    void labelUsesAddsIssuesAndPullRequestsByState() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"label":{"openIssues":{"totalCount":2},"closedIssues":{"totalCount":5},
                 "openPulls":{"totalCount":1},"closedPulls":{"totalCount":4}}}}}
                """);
        LabelClient.LabelUses uses = client(Optional.of(TOKEN)).labelUses(REPO, "bug");
        assertEquals(new LabelClient.LabelUses(3, 9), uses);
        assertTrue(lastBody.contains("\"label\":\"bug\""));
    }

    @Test
    void labelsReadsEveryPage() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/labels?per_page=100", 200, "[{\"name\":\"a\",\"color\":\"000000\"}]");
        reply(
                "GET",
                "/repos/octocat/gh-luna/labels?per_page=100&page=2",
                200,
                "[{\"name\":\"b\",\"color\":\"ffffff\"}]");
        links.put(
                "GET /repos/octocat/gh-luna/labels",
                "<http://127.0.0.1/repos/octocat/gh-luna/labels?per_page=100&page=2>; rel=\"next\", "
                        + "<http://127.0.0.1/repos/octocat/gh-luna/labels?per_page=100&page=2>; rel=\"last\"");
        assertEquals(List.of("a", "b"), client(Optional.of(TOKEN)).labels(REPO).names());
    }
}
