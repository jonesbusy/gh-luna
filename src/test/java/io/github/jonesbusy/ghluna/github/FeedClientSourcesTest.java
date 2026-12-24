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
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The events of the user, of a repository and of an organisation, read from their own addresses. */
class FeedClientSourcesTest {

    private HttpServer server;
    private final Map<String, String> replies = new HashMap<>();
    private final Map<String, Integer> statuses = new HashMap<>();
    private final Map<String, String> etags = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            String reply = replies.get(key);
            int status = statuses.getOrDefault(key, reply == null ? 404 : 200);
            String etag = etags.get(key);
            if (etag != null) {
                exchange.getResponseHeaders().add("ETag", etag);
                if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
                    exchange.sendResponseHeaders(304, -1);
                    exchange.close();
                    return;
                }
            }
            byte[] bytes = (reply == null ? "{\"message\":\"Not Found\"}" : reply).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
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
        return client(InstantSource.system());
    }

    private FeedClient client(InstantSource clock) {
        return new FeedClient(
                () -> Optional.of(new Token("fake-test-token", "test")),
                "http://127.0.0.1:" + server.getAddress().getPort(),
                clock);
    }

    private static String events(String id, String at) {
        return """
                [{"id":"%s","type":"WatchEvent","actor":{"login":"monalisa"},"repo":{"name":"octo-org/tools"},
                  "created_at":"%s","payload":{"action":"started"}}]""".formatted(id, at);
    }

    private static List<String> ids(List<FeedEvent> events) {
        return events.stream().map(FeedEvent::id).toList();
    }

    @Test
    void yourOwnActivityIsReadFromYourEvents() throws IOException {
        replies.put("GET /users/hubot/events?per_page=100", events("1", "2026-12-12T10:00:00Z"));
        assertEquals(List.of("1"), ids(client().events(FeedSource.MINE)));
    }

    @Test
    void aRepositorysActivityIsReadFromItsEvents() throws IOException {
        replies.put("GET /repos/octo-org/tools/events?per_page=100", events("2", "2026-12-12T10:00:00Z"));
        assertEquals(List.of("2"), ids(client().events(new FeedSource.Repository(new RepoRef("octo-org", "tools")))));
        assertFalse(requests.contains("GET /user"), "a repository's events need no login");
    }

    @Test
    void anOrganisationIsReadAsItsMemberSeesIt() throws IOException {
        replies.put("GET /users/hubot/events/orgs/octo-org?per_page=100", events("3", "2026-12-12T10:00:00Z"));
        assertEquals(List.of("3"), ids(client().events(new FeedSource.Organisation("octo-org"))));
        assertFalse(requests.stream().anyMatch(request -> request.startsWith("GET /orgs/")));
    }

    @Test
    void anOrganisationRefusingTheMembersViewListsItsPublicEvents() throws IOException {
        replies.put("GET /orgs/octo-org/events?per_page=100", events("4", "2026-12-12T10:00:00Z"));
        assertEquals(List.of("4"), ids(client().events(new FeedSource.Organisation("octo-org"))));
        assertTrue(requests.contains("GET /users/hubot/events/orgs/octo-org?per_page=100"));
    }

    @Test
    void anotherFailureOfTheMembersViewIsReported() {
        String member = "GET /users/hubot/events/orgs/octo-org?per_page=100";
        replies.put(member, "{\"message\":\"Server Error\"}");
        statuses.put(member, 500);
        IOException failure =
                assertThrows(IOException.class, () -> client().events(new FeedSource.Organisation("octo-org")));
        assertTrue(failure.getMessage().contains("Server Error"), failure.getMessage());
    }

    @Test
    void theFallbackOfAnOrganisationIsAskedWithItsEtagNext() throws IOException {
        String publicEvents = "GET /orgs/octo-org/events?per_page=100";
        replies.put(publicEvents, events("4", "2026-12-12T10:00:00Z"));
        etags.put(publicEvents, "W/\"public\"");
        FeedClient client = client();
        FeedSource source = new FeedSource.Organisation("octo-org");
        client.poll(source);
        requests.clear();

        FeedClient.Polled again = client.poll(source);

        assertFalse(again.changed());
        assertEquals(List.of("4"), ids(again.events()));
        assertEquals(List.of(publicEvents), requests, "the refused view is not asked again");
    }

    @Test
    void theMembersViewOfAnOrganisationIsAskedAgainAfterAWhile() throws IOException {
        String publicEvents = "GET /orgs/octo-org/events?per_page=100";
        String member = "GET /users/hubot/events/orgs/octo-org?per_page=100";
        replies.put(publicEvents, events("4", "2026-12-12T10:00:00Z"));
        etags.put(publicEvents, "W/\"public\"");
        AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-12T10:00:00Z"));
        FeedClient client = client(now::get);
        FeedSource source = new FeedSource.Organisation("octo-org");
        client.poll(source);
        replies.put(member, events("5", "2026-12-12T10:00:00Z"));

        now.updateAndGet(at -> at.plus(FeedClient.PUBLIC_FOR));

        assertEquals(List.of("5"), ids(client.poll(source).events()), "the token was given access since");
    }
}
