package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AuthorCountTest extends FakeGitHub {

    @TempDir
    Path cache;

    private AuthorCount openBy(String login) throws IOException {
        return new WorkClient(() -> Optional.of(TOKEN), endpoint(), new ListCache(cache)).openBy(REPO, login);
    }

    private void counts(int pulls, int issues) {
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"pulls\":{\"issueCount\":" + pulls + "},\"issues\":{\"issueCount\":" + issues + "}}}");
    }

    @Test
    void oneQueryCountsThePullRequestsAndTheIssues() throws IOException {
        counts(2, 5);

        assertEquals(new AuthorCount(2, 5), openBy("alice"));

        assertEquals(List.of("POST /graphql"), requests);
        assertTrue(lastBody.contains("repo:octocat/gh-luna is:open author:alice is:pr"), lastBody);
        assertTrue(lastBody.contains("repo:octocat/gh-luna is:open author:alice is:issue"), lastBody);
    }

    @Test
    void theCodingAgentIsSearchedByTheNameOfItsApp() throws IOException {
        counts(3, 0);

        openBy("Copilot");

        assertTrue(lastBody.contains("author:app/copilot-swe-agent"), lastBody);
    }

    @Test
    void anAnswerWithoutCountsIsAFailureNotZero() {
        reply("POST", "/graphql", 200, "{\"data\":{\"pulls\":null,\"issues\":null}}");

        assertThrows(IOException.class, () -> openBy("alice"));
    }
}
