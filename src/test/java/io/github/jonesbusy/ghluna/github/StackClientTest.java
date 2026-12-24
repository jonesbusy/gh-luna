package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the client against a local fake API: no network, no real token. */
class StackClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String STACKS = "/repos/octocat/gh-luna/stacks";

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final List<String> graphql = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String> links = new HashMap<>();

    private String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getRawQuery();
            String key = exchange.getRequestURI().getRawPath() + (query == null ? "" : "?" + query);
            asked.add(key);
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (key.equals("/graphql")) {
                key = "/graphql";
                graphql.add(body);
            }
            if (links.containsKey(key)) {
                exchange.getResponseHeaders().add("Link", links.get(key).replace("{endpoint}", endpoint()));
            }
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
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

    private StackClient client() {
        return new StackClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String pull(int number, String title, String head, String base, String state, String mergedAt) {
        return """
                {"number":%d,"title":"%s","state":"%s","draft":false,"merged_at":%s,
                 "html_url":"https://github.com/octocat/gh-luna/pull/%1$d","user":{"login":"octocat"},
                 "head":{"ref":"%s","sha":"sha%1$d"},"base":{"ref":"%s","sha":"base%1$d"}}""".formatted(number, title, state, mergedAt == null ? "null" : "\"" + mergedAt + "\"", head, base);
    }

    /** An open stack of three: the bottom one merged, the next two open, as GitHub lists them, bottom first. */
    static final String OPEN_STACK = """
            {"id":1,"number":7,"node_id":"PRS_1","url":"https://api.github.com/repos/octocat/gh-luna/stacks/7",
             "base":{"ref":"main"},"open":true,"created_at":"2026-12-20T10:00:00Z","pull_requests":[%s,%s,%s]}""".formatted(
                    pull(11, "Model", "feat/model", "main", "closed", "2026-12-21T10:00:00Z"),
                    pull(12, "Lists", "feat/lists", "main", "open", null),
                    pull(13, "Screen", "feat/screen", "feat/lists", "open", null));

    @Test
    void aStackListsItsPullRequestsFromTheBottomToTheTop() throws IOException {
        replies.put(STACKS + "/7", new Reply(200, OPEN_STACK));

        Stack stack = client().stack(REPO, 7);

        assertEquals(7, stack.number());
        assertEquals("main", stack.base());
        assertTrue(stack.open());
        assertEquals(
                List.of(11, 12, 13),
                stack.pulls().stream().map(Stack.Pull::number).toList());
        Stack.Pull top = stack.pulls().getLast();
        assertEquals("Screen", top.title());
        assertEquals("feat/screen", top.head());
        assertEquals("feat/lists", top.base());
        assertEquals("sha13", top.headSha());
        assertEquals("base13", top.baseSha());
        assertEquals("octocat", top.author());
        assertEquals(WorkItem.State.OPEN, top.state());
        assertEquals(WorkItem.State.MERGED, stack.pulls().getFirst().state());
        assertFalse(stack.complete());
    }

    @Test
    void aMergedStackStaysReadable() throws IOException {
        replies.put(STACKS + "/397", new Reply(200, """
                        {"number":397,"base":{"ref":"main"},"open":false,"pull_requests":[%s,%s]}""".formatted(
                        pull(392, "Dependabot", "feat/a", "main", "closed", "2026-12-24T04:17:03Z"),
                        pull(393, "Code scanning", "feat/b", "main", "closed", "2026-12-24T04:18:49Z"))));

        Stack stack = client().stack(REPO, 397);

        assertFalse(stack.open());
        assertTrue(stack.complete());
        assertEquals(2, stack.merged());
        assertTrue(stack.pulls().stream().allMatch(Stack.Pull::merged));
    }

    @Test
    void thePullRequestsStackIsFoundByItsNumberThenReadWhole() throws IOException {
        replies.put(STACKS + "?pull_request=12", new Reply(200, """
                [{"number":7,"base":{"ref":"main"},"open":true,"pull_requests":[
                  {"number":11,"state":"closed","draft":false,"merged_at":"2026-12-21T10:00:00Z",
                   "head":{"ref":"feat/model","sha":"sha11"}}]}]"""));
        replies.put(STACKS + "/7", new Reply(200, OPEN_STACK));

        Optional<Stack> stack = client().stackOf(REPO, 12);

        assertEquals(Optional.of(7), stack.map(Stack::number));
        assertEquals("Lists", stack.orElseThrow().pulls().get(1).title(), "the whole stack, with its titles");
        assertEquals(List.of(STACKS + "?pull_request=12", STACKS + "/7"), asked);
    }

    @Test
    void aPullRequestOutsideAStackHasNoStack() throws IOException {
        replies.put(STACKS + "?pull_request=30", new Reply(200, "[]"));

        assertEquals(Optional.empty(), client().stackOf(REPO, 30));
        assertEquals(1, asked.size());
    }

    @Test
    void aRefusalKeepsGitHubsMessageAndNamesThePermissionButNeverTheToken() {
        replies.put(
                STACKS + "/7", new Reply(403, "{\"message\":\"Resource not accessible by personal access token\"}"));

        IOException refused = assertThrows(IOException.class, () -> client().stack(REPO, 7));

        assertTrue(
                refused.getMessage().contains("Resource not accessible by personal access token"),
                refused.getMessage());
        assertTrue(refused.getMessage().contains("\"Pull requests\" read permission"), refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void aMissingStackSaysWhatMayLack() {
        IOException missing = assertThrows(IOException.class, () -> client().stack(REPO, 8));

        assertTrue(missing.getMessage().contains("stack #8"), missing.getMessage());
        assertTrue(missing.getMessage().contains("Not Found"), missing.getMessage());
        assertTrue(missing.getMessage().contains("\"Pull requests\" read permission"), missing.getMessage());
    }

    @Test
    void aPullRequestsPlaceComesFromItsRestAndGraphQlFields() throws IOException {
        assertEquals(Optional.of(new StackPlace(397, 3, 5, "main")), StackClient.place(GitHubHttp.JSON.readTree("""
                        {"number":394,"stack":{"base":{"ref":"main","sha":null},"id":5730836,"number":397,
                         "position":3,"size":5}}""")));
        assertEquals(Optional.empty(), StackClient.place(GitHubHttp.JSON.readTree("{\"number\":430,\"stack\":null}")));
        assertEquals(Optional.empty(), StackClient.place(GitHubHttp.JSON.readTree("{\"number\":430}")));
        assertEquals(
                Optional.of(new StackPlace(397, 3, 5, "main")),
                StackClient.placeOfGraph(GitHubHttp.JSON.readTree("""
                        {"stack":{"number":397,"size":5,"baseRefName":"main"},"stackEntry":{"position":3}}""")));
        assertEquals(
                Optional.empty(),
                StackClient.placeOfGraph(GitHubHttp.JSON.readTree("{\"stack\":null,\"stackEntry\":null}")));
        assertEquals(
                Optional.empty(),
                StackClient.place(GitHubHttp.JSON.readTree("{\"stack\":{\"number\":1,\"position\":4,\"size\":3}}")),
                "a place outside the stack is no place");
    }

    private static String listed(int number, boolean open, String created, int top) {
        return """
                {"number":%d,"base":{"ref":"main"},"open":%b,"created_at":"%s","pull_requests":[
                  {"number":%d,"state":"%s","draft":false,"merged_at":%s,"head":{"ref":"feat/%4$d","sha":"s"}}]}""".formatted(
                number, open, created, top, open ? "open" : "closed", open ? "null" : "\"2026-12-20T10:00:00Z\"");
    }

    @Test
    void theRepositorysStacksAreReadPageAfterPageWithTheirTopTitles() throws IOException {
        replies.put(STACKS + "?per_page=100", new Reply(200, "[" + listed(7, true, "2026-12-20T10:00:00Z", 13) + "]"));
        links.put(STACKS + "?per_page=100", "<{endpoint}" + STACKS + "?per_page=100&page=2>; rel=\"next\"");
        replies.put(
                STACKS + "?per_page=100&page=2",
                new Reply(200, "[" + listed(5, false, "2026-12-01T10:00:00Z", 9) + "]"));
        replies.put("/graphql", new Reply(200, """
                {"data":{"repository":{"p13":{"title":"Screen","author":{"login":"alice"}},"p9":null}}}"""));

        StackClient.Listed listed = client().stacks(REPO);

        assertEquals(
                List.of(7, 5),
                listed.stacks().stream().map(entry -> entry.stack().number()).toList());
        assertFalse(listed.more());
        StackClient.Entry first = listed.stacks().getFirst();
        assertEquals("Screen", first.topTitle());
        assertEquals("alice", first.topAuthor());
        assertEquals(Instant.parse("2026-12-20T10:00:00Z"), first.createdAt());
        assertEquals("", listed.stacks().get(1).topTitle(), "a title GitHub did not give stays empty");
        assertEquals(1, graphql.size(), "one query for every top pull request");
    }

    @Test
    void aNextPageElsewhereThanTheApiIsNotFollowed() throws IOException {
        replies.put(STACKS + "?per_page=100", new Reply(200, "[" + listed(7, true, "2026-12-20T10:00:00Z", 13) + "]"));
        links.put(STACKS + "?per_page=100", "<https://evil.example/repos/octocat/gh-luna/stacks?page=2>; rel=\"next\"");
        replies.put("/graphql", new Reply(200, "{\"data\":{\"repository\":{}}}"));

        StackClient.Listed listed = client().stacks(REPO);

        assertEquals(1, listed.stacks().size());
        assertTrue(asked.stream().noneMatch(path -> path.contains("evil")));
    }

    @Test
    void aRefusedListSaysWhatIsMissing() {
        replies.put(STACKS + "?per_page=100", new Reply(403, "{\"message\":\"Resource not accessible\"}"));

        IOException refused = assertThrows(IOException.class, () -> client().stacks(REPO));

        assertTrue(refused.getMessage().contains("\"Pull requests\" read permission"), refused.getMessage());
    }
}
