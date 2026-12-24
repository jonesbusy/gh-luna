package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A list GitHub gives oldest first is read from its last pages, so the newest entries show, or read whole. */
class GitHubHttpTest {

    private HttpServer server;
    private int pages;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final AtomicInteger mostInFlight = new AtomicInteger();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String query =
                    Optional.ofNullable(exchange.getRequestURI().getQuery()).orElse("");
            int page = query.contains("page=") && !query.endsWith("per_page=2")
                    ? Integer.parseInt(query.substring(query.lastIndexOf('=') + 1))
                    : 1;
            if (pages > 1) {
                exchange.getResponseHeaders()
                        .add(
                                "Link",
                                "<http://x/list?per_page=2&page=" + (page + 1) + ">; rel=\"next\", "
                                        + "<http://x/list?per_page=2&page=" + pages + ">; rel=\"last\"");
            }
            // Held a moment, so requests sent together overlap and are counted
            mostInFlight.accumulateAndGet(inFlight.incrementAndGet(), Math::max);
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            inFlight.decrementAndGet();
            byte[] bytes =
                    ("[{\"n\":" + (page * 2 - 1) + "},{\"n\":" + (page * 2) + "}]").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        // Many requests at once, as GitHub takes them
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private GitHubHttp http() {
        return new GitHubHttp(
                () -> Optional.of(new Token("fake-test-token", "test")),
                () -> {},
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static List<Integer> numbers(JsonNode nodes) {
        List<Integer> numbers = new ArrayList<>();
        nodes.forEach(node -> numbers.add(node.path("n").asInt()));
        return numbers;
    }

    private List<Integer> newest(int maxPages) throws IOException {
        return numbers(http().newest("/list", 2, maxPages));
    }

    /** Answers every request with {@code body}, packed with gzip when {@code encoding} says so. */
    private AtomicReference<String> answering(int status, String encoding, String body) {
        AtomicReference<String> asked = new AtomicReference<>();
        server.createContext("/one", exchange -> {
            asked.set(exchange.getRequestHeaders().getFirst("Accept-Encoding"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            if (!encoding.isEmpty()) {
                exchange.getResponseHeaders().add("Content-Encoding", encoding);
                if (bytes.length > 0) {
                    ByteArrayOutputStream packed = new ByteArrayOutputStream();
                    try (OutputStream gzip = new GZIPOutputStream(packed)) {
                        gzip.write(bytes);
                    }
                    bytes = packed.toByteArray();
                }
            }
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        return asked;
    }

    @Test
    void aCompressedAnswerIsAskedAndUnpacked() throws IOException {
        AtomicReference<String> asked = answering(200, "gzip", "{\"name\":\"é\"}");

        assertEquals(
                "é", http().send("GET", "/one", Optional.empty()).path("name").asText());
        assertEquals("gzip", asked.get());
    }

    @Test
    void anAnswerThatIsNotCompressedIsReadAsItIs() throws IOException {
        answering(200, "", "{\"name\":\"é\"}");

        assertEquals(
                "é", http().send("GET", "/one", Optional.empty()).path("name").asText());
    }

    @Test
    void theReasonOfACompressedErrorIsKept() {
        answering(403, "gzip", "{\"message\":\"API rate limit exceeded\"}");

        IOException refused = assertThrows(IOException.class, () -> http().send("GET", "/one", Optional.empty()));
        assertEquals("API rate limit exceeded", refused.getMessage());
    }

    @Test
    void anAnswerWithoutABodyMayStillNameACompression() throws IOException {
        answering(304, "gzip", "");

        assertEquals("", http().get("/one").body());
    }

    @Test
    void aBrokenCompressedAnswerIsAnError() {
        server.createContext("/broken", exchange -> {
            exchange.getResponseHeaders().add("Content-Encoding", "gzip");
            exchange.sendResponseHeaders(200, 3);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(new byte[] {1, 2, 3});
            }
        });

        assertThrows(IOException.class, () -> http().get("/broken"));
    }

    @Test
    void everyPageIsReadInOrder() throws IOException {
        pages = 5;
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), numbers(http().every("/list", 2, 100)));
    }

    @Test
    void aLongListIsReadSideBySideButNeverWithTooManyRequestsAtOnce() throws IOException {
        pages = 80;

        List<Integer> numbers = numbers(http().every("/list", 2, 100));

        assertEquals(160, numbers.size());
        assertEquals(numbers.stream().sorted().toList(), numbers, "the pages keep GitHub's order");
        assertTrue(mostInFlight.get() > 1, "pages are read side by side");
        assertTrue(
                mostInFlight.get() <= GitHubHttp.MAX_CONCURRENT,
                "at most " + GitHubHttp.MAX_CONCURRENT + " at once: " + mostInFlight.get());
    }

    @Test
    void everyStopsAtTheMostPagesAsked() throws IOException {
        pages = 5;
        assertEquals(List.of(1, 2, 3, 4, 5, 6), numbers(http().every("/list", 2, 3)));
    }

    @Test
    void everyReadsASinglePageOnce() throws IOException {
        pages = 1;
        assertEquals(List.of(1, 2), numbers(http().every("/list", 2, 100)));
    }

    @Test
    void aListGivenOldestFirstIsReadWhole() throws IOException {
        pages = 5;
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), newest(100));
    }

    @Test
    void aListLongerThanTheMostPagesKeepsItsNewestPages() throws IOException {
        pages = 5;
        assertEquals(List.of(5, 6, 7, 8, 9, 10), newest(3));
    }

    @Test
    void twoPagesAreBothKept() throws IOException {
        pages = 2;
        assertEquals(List.of(1, 2, 3, 4), newest(100));
    }

    @Test
    void aSinglePageIsReadOnce() throws IOException {
        pages = 1;
        assertEquals(List.of(1, 2), newest(100));
    }

    @Test
    void theLastPageComesFromTheLinkHeader() {
        assertEquals(
                34,
                GitHubHttp.lastPage("<https://api.github.com/r?per_page=30&page=2>; rel=\"next\", "
                        + "<https://api.github.com/r?per_page=30&page=34>; rel=\"last\""));
        assertEquals(1, GitHubHttp.lastPage("<https://api.github.com/r?page=1>; rel=\"prev\""));
    }

    /** Sends the first bytes of an answer at {@code path}, then nothing more until the test ends. */
    private void stalling(String path) {
        server.createContext(path, exchange -> {
            exchange.sendResponseHeaders(200, 0);
            OutputStream out = exchange.getResponseBody();
            out.write("{\"name\":\n".getBytes(StandardCharsets.UTF_8));
            out.flush();
            try {
                Thread.sleep(Duration.ofMinutes(1));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
        });
    }

    @Test
    void anAnswerThatStopsInItsMiddleIsGivenUp() {
        stalling("/stalled");
        Token token = new Token("fake-test-token", "test");

        assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> assertThrows(
                        HttpTimeoutException.class,
                        () -> http().exchange(
                                        token, "GET", "/stalled", Optional.empty(), Map.of(), Duration.ofMillis(200))));
    }

    @Test
    void aLogThatStopsInItsMiddleIsGivenUp() {
        server.createContext("/log", exchange -> {
            exchange.getResponseHeaders()
                    .add("Location", "http://127.0.0.1:" + server.getAddress().getPort() + "/storage");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        stalling("/storage");

        assertTimeoutPreemptively(
                Duration.ofSeconds(20),
                () -> assertThrows(
                        HttpTimeoutException.class, () -> http().download("/log", 10, Duration.ofMillis(500))));
    }

    @Test
    void aRefusedPageStopsThePagesStillWaiting() {
        AtomicInteger asked = new AtomicInteger();
        server.createContext("/refused", exchange -> {
            asked.incrementAndGet();
            boolean first = !exchange.getRequestURI().getQuery().contains("&page=");
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.getResponseHeaders().add("Link", "<http://x/refused?per_page=2&page=400>; rel=\"last\"");
            byte[] bytes =
                    (first ? "[]" : "{\"message\":\"API rate limit exceeded\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(first ? 200 : 403, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });

        IOException refused = assertThrows(IOException.class, () -> http().every("/refused", 2, 400));

        assertEquals("API rate limit exceeded", refused.getMessage());
        assertTrue(asked.get() < 300, "asked " + asked.get() + " pages");
    }
}
