package io.github.jonesbusy.ghluna.github;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/** A local fake API for the test of a client, which extends this: no network, no real token. */
abstract class FakeGitHub {

    static final Token TOKEN = new Token("fake-test-token", "test");
    static final RepoRef REPO = new RepoRef("octocat", "gh-luna");

    private record Reply(int status, String body) {}

    HttpServer server;
    final Map<String, Reply> replies = new HashMap<>();
    final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    final List<String> bodies = Collections.synchronizedList(new ArrayList<>());
    String lastBody;
    String lastQuery;
    final Map<String, String> links = new HashMap<>();
    /** GraphQL answers chosen by the request body: the first whose parts are all in it, before {@link #replies}. */
    final List<Map.Entry<List<String>, String>> graphqlWhen = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath();
            requests.add(key);
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            lastQuery = exchange.getRequestURI().getRawQuery();
            String body = lastBody;
            bodies.add(body);
            Reply reply = graphqlWhen.stream()
                    .filter(when -> key.equals("POST /graphql")
                            && when.getKey().stream().allMatch(body::contains))
                    .findFirst()
                    .map(when -> new Reply(200, when.getValue()))
                    .orElseGet(() -> replies.getOrDefault(
                            key + "?" + lastQuery,
                            replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"))));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (links.containsKey(key)) {
                exchange.getResponseHeaders().add("Link", links.get(key));
            }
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

    void reply(String method, String path, int status, String body) {
        replies.put(method + " " + path, new Reply(status, body));
    }

    String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }
}
