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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the client against a local fake API: no network, no real token. */
class WorkClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    private HttpServer server;
    private final Map<String, String> bodies = new java.util.HashMap<>();
    private final List<String> queries = new ArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getQuery();
            if (query != null && path.startsWith("/search/")) {
                queries.add(query);
            }
            String body = bodies.getOrDefault(path, "{\"message\":\"Not Found\"}");
            int status = bodies.containsKey(path) ? 200 : 404;
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        bodies.put("/repos/octocat/gh-luna", repoJson());
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private WorkClient client(Optional<Token> token) {
        return new WorkClient(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String repoJson() {
        return """
                {"id":1,"name":"gh-luna","full_name":"octocat/gh-luna","private":false,"fork":false,
                 "owner":{"login":"octocat","id":1,"type":"User"},
                 "url":"https://api.github.com/repos/octocat/gh-luna","default_branch":"main"}""";
    }

    private static String pullJson(int number, String title, boolean draft, String mergedAt) {
        return """
                {"id":%1$d,"number":%1$d,"title":"%2$s","state":"%3$s","draft":%4$b,
                 "html_url":"https://github.com/octocat/gh-luna/pull/%1$d",
                 "repository_url":"https://api.github.com/repos/octocat/gh-luna",
                 "pull_request":{"url":"https://api.github.com/repos/octocat/gh-luna/pulls/%1$d"},
                 "url":"https://api.github.com/repos/octocat/gh-luna/pulls/%1$d",
                 "user":{"login":"octocat","id":1,"type":"User"},
                 "labels":[{"id":5,"name":"docs"}],
                 "head":{"ref":"feat/%1$d","sha":"abc","label":"octocat:feat/%1$d"},
                 "base":{"ref":"main","sha":"def"},
                 "updated_at":"2026-12-12T10:00:00Z","merged_at":%5$s}""".formatted(
                        number,
                        title,
                        mergedAt == null ? "open" : "closed",
                        draft,
                        mergedAt == null ? "null" : "\"" + mergedAt + "\"");
    }

    private static String issueJson(int number, String title, boolean pullRequest) {
        String marker = pullRequest
                ? ",\"pull_request\":{\"url\":\"https://api.github.com/repos/octocat/gh-luna/pulls/" + number + "\"}"
                : "";
        String kind = pullRequest ? "pull" : "issues";
        return """
                {"id":%1$d,"number":%1$d,"title":"%2$s","state":"open",
                 "html_url":"https://github.com/octocat/gh-luna/%3$s/%1$d",
                 "repository_url":"https://api.github.com/repos/octocat/gh-luna",
                 "user":{"login":"jdoe","id":2,"type":"User"},
                 "labels":[],"updated_at":"2026-12-11T08:00:00Z"%4$s}""".formatted(number, title, kind, marker);
    }

    @Test
    void pullRequestsKeepTheirFactsInGitHubsOrder() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/pulls",
                "[" + pullJson(42, "Add repository picker", true, null) + ","
                        + pullJson(39, "Document prek hooks", false, "2026-12-10T09:00:00Z") + "]");

        List<WorkItem> items = client(Optional.of(TOKEN)).pullRequests(GH_LUNA);

        assertEquals(2, items.size());
        WorkItem draft = items.get(0);
        assertEquals(WorkItem.Kind.PULL_REQUEST, draft.kind());
        assertEquals(42, draft.number());
        assertEquals("Add repository picker", draft.title());
        assertEquals("octocat", draft.author());
        assertEquals(WorkItem.State.OPEN, draft.state());
        assertTrue(draft.draft());
        assertEquals(Optional.of("feat/42"), draft.branch());
        assertEquals(List.of("docs"), draft.labels());
        assertEquals("https://github.com/octocat/gh-luna/pull/42", draft.url());
        assertEquals(GH_LUNA, draft.repo());
        assertEquals(WorkItem.State.MERGED, items.get(1).state());
    }

    @Test
    void issueListingLeavesPullRequestsOut() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + "," + issueJson(8, "A pull request", true) + "]");

        List<WorkItem> items = client(Optional.of(TOKEN)).issues(GH_LUNA);

        assertEquals(1, items.size());
        assertEquals(WorkItem.Kind.ISSUE, items.get(0).kind());
        assertEquals(7, items.get(0).number());
        assertEquals(Optional.empty(), items.get(0).branch());
    }

    @Test
    void dashboardSearchesAskForTheSignedInUsersWork() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":2,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + ","
                        + issueJson(7, "Crash on resize", false) + "]}");

        List<WorkItem> mine = client(Optional.of(TOKEN)).search(WorkClient.Query.MINE);
        List<WorkItem> assigned = client(Optional.of(TOKEN)).search(WorkClient.Query.ASSIGNED);

        assertEquals(WorkItem.Kind.PULL_REQUEST, mine.get(0).kind());
        assertEquals(GH_LUNA, mine.get(0).repo());
        assertEquals(WorkItem.Kind.ISSUE, assigned.get(1).kind());
        assertTrue(queries.get(0).contains("author%3A%40me") || queries.get(0).contains("author:@me"), queries.get(0));
        assertTrue(queries.get(1).contains("assignee"), queries.get(1));
    }

    @Test
    void withoutATokenNothingIsAskedAndTheCallerIsToldToSignIn() {
        WorkClient signedOut = client(Optional.empty());

        assertThrows(WorkClient.SignInRequired.class, () -> signedOut.pullRequests(GH_LUNA));
        assertThrows(WorkClient.SignInRequired.class, () -> signedOut.search(WorkClient.Query.REVIEW));
        assertTrue(queries.isEmpty());
    }

    @Test
    void aMissingRepositoryIsAReadableFailureNeverTheToken() {
        bodies.remove("/repos/octocat/gh-luna");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).pullRequests(GH_LUNA));

        assertTrue(failure.getMessage().contains("HTTP 404"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"));
    }
}
