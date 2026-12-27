package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FeedClientTest {
    @Test
    void publicActivity() throws IOException {
        for (boolean org : List.of(false, true)) {
            String path = "GET " + (org ? "/orgs/Alice/events" : "/users/Alice/events/public") + "?per_page=100";
            replies.put(path, "[]");
            assertTrue(
                    client().events(new FeedSource.PublicProfile("Alice", org)).isEmpty());
            assertTrue(requests.contains(path));
        }
    }

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final String EVENTS = "GET /users/hubot/received_events?per_page=100";
    private static final String WEB = "https://github.com/octocat/gh-luna";

    private HttpServer server;
    private final Map<String, String> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private volatile String link = "";
    private volatile String query = "";
    private volatile String etag = "";
    private final List<String> conditions = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            if (key.equals("POST /graphql")) {
                query = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            }
            String reply = replies.get(key);
            byte[] bytes = (reply == null ? "{\"message\":\"Not Found\"}" : reply).getBytes(StandardCharsets.UTF_8);
            if (key.equals(EVENTS) && !link.isEmpty()) {
                exchange.getResponseHeaders().add("Link", link);
            }
            if (key.equals(EVENTS) && !etag.isEmpty()) {
                String condition = exchange.getRequestHeaders().getFirst("If-None-Match");
                conditions.add(condition == null ? "" : condition);
                exchange.getResponseHeaders().add("ETag", etag);
                exchange.getResponseHeaders().add("X-Poll-Interval", "90");
                if (etag.equals(condition)) {
                    exchange.sendResponseHeaders(304, -1);
                    exchange.close();
                    return;
                }
            }
            exchange.sendResponseHeaders(reply == null ? 404 : 200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        replies.put("GET /user", "{\"login\":\"hubot\"}");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private FeedClient client() {
        return new FeedClient(
                () -> Optional.of(new Token("fake-test-token", "test")),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String event(String id, String type, String at, String payload) {
        return """
                {"id":"%s","type":"%s","actor":{"login":"monalisa"},"repo":{"name":"octocat/gh-luna"},
                 "created_at":"%s","payload":%s}""".formatted(id, type, at, payload);
    }

    private FeedEvent only(String type, String payload) throws IOException {
        replies.put(EVENTS, "[" + event("1", type, "2026-12-12T10:00:00Z", payload) + "]");
        List<FeedEvent> events = client().received();
        assertEquals(1, events.size());
        return events.getFirst();
    }

    private static final String STARTED = "{\"action\":\"started\"}";

    @Test
    void readsThreePagesNewestFirstWithoutTheEventsListedTwice() throws IOException {
        link = "<https://api.github.com/user/1/received_events?per_page=100&page=9>; rel=\"last\"";
        replies.put(EVENTS, "[" + event("1", "WatchEvent", "2026-12-12T08:00:00Z", STARTED) + "]");
        replies.put(
                EVENTS + "&page=2",
                "[" + event("1", "WatchEvent", "2026-12-12T08:00:00Z", STARTED) + ","
                        + event("2", "WatchEvent", "2026-12-12T10:00:00Z", STARTED) + ",{\"id\":\"4\"}]");
        replies.put(EVENTS + "&page=3", "[" + event("3", "WatchEvent", "2026-12-12T09:00:00Z", STARTED) + "]");

        FeedClient client = client();
        assertEquals(
                List.of("2", "3", "1"),
                client.received().stream().map(FeedEvent::id).toList());
        assertEquals(4, requests.size(), "GitHub answers 422 to a fourth page: " + requests);

        client.received();
        assertEquals(1, Collections.frequency(requests, "GET /user"), "the login is asked once per token");
    }

    @Test
    void anUnchangedFeedIsAskedWithItsEtagAndKeepsTheEventsReadBefore() throws IOException {
        link = "<https://api.github.com/user/1/received_events?per_page=100&page=2>; rel=\"last\"";
        etag = "W/\"first\"";
        replies.put(EVENTS, "[" + event("1", "WatchEvent", "2026-12-12T10:00:00Z", STARTED) + "]");
        replies.put(EVENTS + "&page=2", "[" + event("2", "WatchEvent", "2026-12-12T09:00:00Z", STARTED) + "]");

        FeedClient client = client();
        FeedClient.Polled first = client.poll();
        assertTrue(first.changed());
        assertEquals(Duration.ofSeconds(90), first.interval(), "GitHub's X-Poll-Interval");

        requests.clear();
        FeedClient.Polled again = client.poll();
        assertFalse(again.changed());
        assertEquals(first.events(), again.events());
        assertEquals(Duration.ofSeconds(90), again.interval());
        assertEquals(List.of(EVENTS), requests, "a 304 asks no other page");
        assertEquals(List.of("", "W/\"first\""), conditions);

        etag = "W/\"second\"";
        replies.put(EVENTS, "[" + event("3", "WatchEvent", "2026-12-12T11:00:00Z", STARTED) + "]");
        FeedClient.Polled changed = client.poll();
        assertTrue(changed.changed());
        assertEquals(
                List.of("3", "2"), changed.events().stream().map(FeedEvent::id).toList());
    }

    @Test
    void withoutAnIntervalTheFeedWaitsAMinute() throws IOException {
        replies.put(EVENTS, "[]");
        FeedClient.Polled polled = client().poll();
        assertEquals(FeedClient.POLL_INTERVAL, polled.interval());
        assertEquals(Duration.ofSeconds(60), polled.interval());
    }

    @Test
    void aFailedReadIsReported() {
        assertTrue(assertThrows(IOException.class, () -> client().received())
                .getMessage()
                .contains("Not Found"));
    }

    @Test
    void aPullRequestEventHasItsNumberAndBranchButNoTitle() throws IOException {
        FeedEvent merged = only("PullRequestEvent", """
                {"action":"merged","number":42,"pull_request":{"number":42,"head":{"ref":"feat/feed"}}}""");
        assertEquals("monalisa", merged.actor());
        assertEquals("merged", merged.verb());
        assertEquals(new Subject.Item(true, 42, "feat/feed"), merged.subject());
        assertEquals("", merged.title());
        assertEquals(WEB + "/pull/42", merged.url());
        assertEquals("octocat/gh-luna#42", merged.itemKey());
    }

    @Test
    void aReviewSaysWhatItDecided() throws IOException {
        String payload = """
                {"action":"created","review":{"state":"%s","html_url":"https://github.com/r"},
                 "pull_request":{"number":42}}""";
        assertEquals(
                "approved",
                only("PullRequestReviewEvent", payload.formatted("approved")).verb());
        assertEquals(
                "requested changes",
                only("PullRequestReviewEvent", payload.formatted("changes_requested"))
                        .verb());
        FeedEvent commented = only("PullRequestReviewEvent", payload.formatted("commented"));
        assertEquals("reviewed", commented.verb());
        assertEquals("https://github.com/r", commented.url());
    }

    @Test
    void aCommentTellsAnIssueFromAPullRequest() throws IOException {
        FeedEvent issue = only("IssueCommentEvent", """
                {"action":"created","issue":{"number":7,"title":"Shell is slow"},"comment":{"html_url":"https://github.com/c"}}""");
        assertEquals(new Subject.Item(false, 7, ""), issue.subject());
        assertEquals("Shell is slow", issue.title());
        assertEquals("https://github.com/c", issue.url());
        FeedEvent pull = only("IssueCommentEvent", """
                {"action":"created","issue":{"number":8,"title":"Fix","pull_request":{}},"comment":{}}""");
        assertEquals(new Subject.Item(true, 8, ""), pull.subject());
        assertEquals(WEB + "/pull/8", pull.url());
    }

    @Test
    void aPushOpensTheCommitItEndedOnAndComparesUnlessItCreatedTheBranch() throws IOException {
        FeedEvent push = only("PushEvent", """
                {"ref":"refs/heads/fix/shell","before":"aaa","head":"bbb"}""");
        assertEquals("to fix/shell", push.title());
        assertEquals(new Subject.Commits("bbb"), push.subject());
        assertEquals(WEB + "/compare/aaa...bbb", push.url());
        assertEquals(WEB + "/commits/bbb", only("PushEvent", """
                {"ref":"refs/heads/fix/shell","before":"0000000000","head":"bbb"}""").url());
    }

    @Test
    void branchesReleasesForksAndUnknownEvents() throws IOException {
        FeedEvent created = only("CreateEvent", "{\"ref\":\"fix/a b\",\"ref_type\":\"branch\"}");
        assertEquals("branch fix/a b", created.title());
        assertEquals(WEB + "/tree/fix/a%20b", created.url());
        assertEquals(
                new Subject.Deleted("branch old"),
                only("DeleteEvent", "{\"ref\":\"old\",\"ref_type\":\"branch\"}").subject());
        FeedEvent release = only("ReleaseEvent", """
                {"action":"published","release":{"id":486,"tag_name":"v1","name":"v1","html_url":"https://github.com/t"}}""");
        assertEquals("released", release.verb());
        assertEquals("v1", release.title());
        assertEquals(new Subject.Release(486), release.subject());
        assertEquals(
                new Subject.Repository(new RepoRef("monalisa", "gh-luna")),
                only("ForkEvent", "{\"forkee\":{\"full_name\":\"monalisa/gh-luna\"}}")
                        .subject());
        FeedEvent unknown = only("SecurityAdvisoryEvent", "{}");
        assertEquals("security advisory", unknown.verb());
        assertEquals(new Subject.Repository(GH_LUNA), unknown.subject());
    }

    @Test
    void theMissingTitlesComeInOneQueryAndARepositoryThatIsGoneHidesNoOther() throws IOException {
        replies.put("POST /graphql", """
                {"data":{"r0":{"p42":{"number":42,"title":"Show the feed"},"p43":null},"r1":null},
                 "errors":[{"message":"Could not resolve to a Repository"}]}""");
        FeedEvent pull = only("PullRequestEvent", "{\"action\":\"merged\",\"pull_request\":{\"number\":42}}");
        FeedEvent other = only("PullRequestEvent", "{\"action\":\"opened\",\"pull_request\":{\"number\":43}}");
        FeedEvent gone = new FeedEvent(
                "9", "a", new RepoRef("octocat", "gone"), "opened", new Subject.Item(true, 1, ""), "", pull.at(), "");
        FeedEvent titled = only("IssuesEvent", "{\"action\":\"opened\",\"issue\":{\"number\":7,\"title\":\"Known\"}}");
        requests.clear();

        Map<String, String> titles = client().titles(List.of(pull, pull, other, gone, titled));

        assertEquals(Map.of("octocat/gh-luna#42", "Show the feed"), titles);
        assertEquals(List.of("POST /graphql"), requests);
        assertEquals(query.indexOf("p42:"), query.lastIndexOf("p42:"), "an item is asked once: " + query);
        assertTrue(!query.contains("p7:"), "a title GitHub gave is not asked: " + query);
    }

    @Test
    void noQueryWhenNoTitleIsMissing() throws IOException {
        FeedEvent star = only("WatchEvent", STARTED);
        requests.clear();
        assertEquals(Map.of(), client().titles(List.of(star)));
        assertEquals(List.of(), requests);
    }

    @Test
    void theEventsAreReadAgainAfterTheirTitlesCouldNotBe() throws IOException {
        etag = "W/\"first\"";
        replies.put(
                EVENTS,
                "[" + event("1", "PullRequestEvent", "2026-12-12T10:00:00Z", "{\"pull_request\":{\"number\":42}}")
                        + "]");
        FeedClient client = client();
        FeedClient.Polled first = client.poll();

        assertEquals(Map.of(), client.titles(first.events()), "GitHub refused the query");

        assertTrue(client.poll().changed(), "so their titles are asked again");
    }
}
