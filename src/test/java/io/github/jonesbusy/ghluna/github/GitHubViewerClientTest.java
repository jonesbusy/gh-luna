package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the client against a local fake API: no network, no real token. */
class GitHubViewerClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private int status;
    private String body;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            requests.add(
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath() + " "
                            + exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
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

    /** A /user payload with the fields the client needs, so it never re-fetches the profile. */
    private String user(String name) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        return """
                {"login":"octocat","name":%s,"id":1,"type":"User","created_at":"2011-01-25T18:44:36Z",
                 "url":"%s/users/octocat"}""".formatted(name, base);
    }

    private GitHubViewerClient client() {
        return new GitHubViewerClient("http://127.0.0.1:" + server.getAddress().getPort());
    }

    @Test
    void readsTheViewerWithAGetOnUser() throws IOException {
        status = 200;
        body = user("\"The Octocat\"");
        Viewer viewer = client().viewer(TOKEN);
        assertEquals(new Viewer("octocat", "The Octocat"), viewer);
        assertEquals(List.of("GET /user Bearer fake-test-token"), requests, "exactly one call");
    }

    @Test
    void viewerWithoutANameHasANullName() throws IOException {
        status = 200;
        body = user("null");
        assertNull(client().viewer(TOKEN).name());
    }

    @Test
    void unauthorizedMeansRejectedToken() {
        status = 401;
        body = """
                {"message":"Bad credentials"}""";
        ViewerClient.RejectedTokenException e =
                assertThrows(ViewerClient.RejectedTokenException.class, () -> client().viewer(TOKEN));
        assertFalse(e.getMessage().contains("fake-test-token"));
    }

    @Test
    void serverErrorIsAnIoException() {
        status = 500;
        body = """
                {"message":"boom"}""";
        IOException e = assertThrows(IOException.class, () -> client().viewer(TOKEN));
        assertFalse(e instanceof ViewerClient.RejectedTokenException);
        assertFalse(e.getMessage().contains("fake-test-token"));
        assertEquals("boom (GitHub answered HTTP 500 for /user)", e.getMessage());
    }

    @Test
    void anAnswerWithoutALoginIsAnIoException() {
        status = 200;
        body = "{}";
        IOException e = assertThrows(IOException.class, () -> client().viewer(TOKEN));
        assertEquals("GitHub did not say who the token belongs to", e.getMessage());
    }
}
