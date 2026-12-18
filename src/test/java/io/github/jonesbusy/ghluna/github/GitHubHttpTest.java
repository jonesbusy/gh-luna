package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.fasterxml.jackson.databind.JsonNode;
import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A list GitHub gives oldest first is read from its last pages, so the newest entries show, or read whole. */
class GitHubHttpTest {

    private HttpServer server;
    private int pages;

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
            byte[] bytes =
                    ("[{\"n\":" + (page * 2 - 1) + "},{\"n\":" + (page * 2) + "}]").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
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

    private List<Integer> newest() throws IOException {
        return numbers(http().newest("/list", 2));
    }

    @Test
    void everyPageIsReadInOrder() throws IOException {
        pages = 5;
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), numbers(http().every("/list", 2, 100)));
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
    void oneLastPageAndTheOneBeforeIt() throws IOException {
        pages = 5;
        assertEquals(List.of(7, 8, 9, 10), newest());
    }

    @Test
    void twoPagesAreBothKept() throws IOException {
        pages = 2;
        assertEquals(List.of(1, 2, 3, 4), newest());
    }

    @Test
    void aSinglePageIsReadOnce() throws IOException {
        pages = 1;
        assertEquals(List.of(1, 2), newest());
    }

    @Test
    void theLastPageComesFromTheLinkHeader() {
        assertEquals(
                34,
                GitHubHttp.lastPage("<https://api.github.com/r?per_page=30&page=2>; rel=\"next\", "
                        + "<https://api.github.com/r?per_page=30&page=34>; rel=\"last\""));
        assertEquals(1, GitHubHttp.lastPage("<https://api.github.com/r?page=1>; rel=\"prev\""));
    }
}
