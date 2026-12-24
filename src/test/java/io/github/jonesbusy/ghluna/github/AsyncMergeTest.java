package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The asynchronous merge against a local fake API: no network, no real token, and never a real merge. */
class AsyncMergeTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String MERGE = "/repos/octocat/gh-luna/pulls/43/merge-async";
    private static final String UUID = "5f1c4a2e-6d0b-4e8a-9a7e-1b2c3d4e5f60";

    private record Reply(int status, String body) {}

    private HttpServer server;
    /** The answers of each path, in turn: the last one repeats. */
    private final Map<String, Deque<Reply>> replies = new HashMap<>();

    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<String> bodies = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath();
            asked.add(key);
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Deque<Reply> queue = replies.get(key);
            Reply reply = queue == null
                    ? new Reply(404, "{\"message\":\"Not Found\"}")
                    : queue.size() > 1 ? queue.removeFirst() : queue.getFirst();
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(reply.status(), bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private PullClient client() {
        return new PullClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void reply(String key, Reply... answers) {
        replies.put(key, new ArrayDeque<>(List.of(answers)));
    }

    private static Reply pending(int status) {
        return new Reply(status, """
                {"status":"pending","details":{"message":"Merge requested","uuid":"%s","merge_method":"squash",
                 "merge_action":"default","expected_head_sha":"abc123"}}""".formatted(UUID));
    }

    @Test
    void aMergeAsksForTheMethodTheDefaultActionAndTheHeadSeen() throws IOException {
        reply("PUT " + MERGE, pending(202));

        AsyncMerge started = client().mergeAsync(REPO, 43, "abc123", MergeMethod.SQUASH);

        assertEquals(AsyncMerge.Status.PENDING, started.status());
        assertEquals(Optional.of(UUID), started.uuid());
        JsonNode body = GitHubHttp.JSON.readTree(bodies.getFirst());
        assertEquals("squash", body.path("merge_method").asText());
        assertEquals("default", body.path("merge_action").asText());
        assertEquals("abc123", body.path("sha").asText());
        assertFalse(asked.contains("PUT /repos/octocat/gh-luna/pulls/43/merge"), "never the legacy endpoint");
    }

    @Test
    void aPendingMergeIsAskedAgainUntilItIsMerged() throws IOException {
        reply("PUT " + MERGE, pending(202));
        reply(
                "GET " + MERGE + "/" + UUID,
                pending(200),
                new Reply(200, "{\"status\":\"merged\",\"details\":{\"message\":\"Merged\",\"sha\":\"m3rg3d\"}}"));
        PullClient client = client();

        AsyncMerge result = client.mergeAsync(REPO, 43, "abc123", MergeMethod.SQUASH);
        int polls = 0;
        while (!result.done()) {
            result = client.asyncMergeResult(REPO, 43, result.uuid().orElseThrow());
            polls++;
        }

        assertEquals(2, polls);
        assertEquals(AsyncMerge.Status.MERGED, result.status());
        assertEquals(Optional.of("m3rg3d"), result.sha());
    }

    @Test
    void aMergeQueueEnqueuesIt() throws IOException {
        reply(
                "GET " + MERGE + "/" + UUID,
                new Reply(200, "{\"status\":\"enqueued\",\"details\":{\"message\":\"Queued\"}}"));

        AsyncMerge result = client().asyncMergeResult(REPO, 43, UUID);

        assertEquals(AsyncMerge.Status.ENQUEUED, result.status());
        assertTrue(result.done());
    }

    @Test
    void aFailureIsFinalAndKeepsGitHubsMessage() throws IOException {
        reply(
                "GET " + MERGE + "/" + UUID,
                new Reply(
                        200, "{\"status\":\"failed\",\"details\":{\"message\":\"Required status check is failing\"}}"));

        AsyncMerge result = client().asyncMergeResult(REPO, 43, UUID);

        assertEquals(AsyncMerge.Status.FAILED, result.status());
        assertEquals("Required status check is failing", result.message());
    }

    @Test
    void aPullRequestThatCannotMergeIsRefusedAtOnce() throws IOException {
        reply(
                "PUT " + MERGE,
                new Reply(400, "{\"status\":\"failed\",\"details\":{\"message\":\"Pull request is a draft\"}}"));

        AsyncMerge result = client().mergeAsync(REPO, 43, "abc123", MergeMethod.MERGE);

        assertEquals(AsyncMerge.Status.FAILED, result.status());
        assertEquals("Pull request is a draft", result.message());
    }

    @Test
    void aMergeAlreadyRequestedIsFollowedWithItsId() throws IOException {
        reply("PUT " + MERGE, pending(409));

        AsyncMerge result = client().mergeAsync(REPO, 43, "abc123", MergeMethod.MERGE);

        assertEquals(AsyncMerge.Status.PENDING, result.status());
        assertEquals(Optional.of(UUID), result.uuid());
    }

    @Test
    void aRepositoryWithoutAsyncMergeSaysSo() throws IOException {
        AsyncMerge result = client().mergeAsync(REPO, 43, "abc123", MergeMethod.MERGE);

        assertEquals(AsyncMerge.Status.UNAVAILABLE, result.status());
        assertTrue(result.message().contains("not available"), result.message());
    }

    @Test
    void aResultGitHubNoLongerKeepsHasExpired() throws IOException {
        AsyncMerge result = client().asyncMergeResult(REPO, 43, UUID);

        assertEquals(AsyncMerge.Status.EXPIRED, result.status());
    }

    @Test
    void aRefusalNamesThePermissionsButNeverTheToken() {
        reply("PUT " + MERGE, new Reply(403, "{\"message\":\"Resource not accessible by personal access token\"}"));

        IOException refused =
                assertThrows(IOException.class, () -> client().mergeAsync(REPO, 43, "abc123", MergeMethod.MERGE));

        assertTrue(refused.getMessage().contains("Resource not accessible"), refused.getMessage());
        assertTrue(refused.getMessage().contains("\"Pull requests\""), refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void anIdThatIsNotOneNeverReachesAPath() {
        assertThrows(IOException.class, () -> client().asyncMergeResult(REPO, 43, "../../merge"));
        assertTrue(asked.isEmpty());
    }

    @Test
    void aMergeGitHubMayHaveTakenIsNeverSaidToHaveFailed() throws IOException {
        reply("PUT " + MERGE, new Reply(502, "{\"message\":\"Server Error\"}"));

        AsyncMerge answer = client().mergeAsync(REPO, 43, "abc123", MergeMethod.SQUASH);

        assertEquals(AsyncMerge.Status.EXPIRED, answer.status());
        assertEquals("Server Error", answer.message());
    }
}
