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
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real contents client against a local fake API: no network, no real token. */
class ContentClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String TREE_SHA = "fedcba9876543210fedcba9876543210fedcba98";
    private static final String HEAD = "GET /repos/octocat/gh-luna/commits?per_page=1";
    private static final String TREE = "GET /repos/octocat/gh-luna/git/trees/" + TREE_SHA + "?recursive=1";

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath()
                            + (exchange.getRequestURI().getRawQuery() == null
                                    ? ""
                                    : "?" + exchange.getRequestURI().getRawQuery());
            requests.add(key);
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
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

    private ContentClient client() {
        return new ContentClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String head() {
        return "[{\"sha\":\"" + SHA + "\",\"commit\":{\"tree\":{\"sha\":\"" + TREE_SHA + "\"}}}]";
    }

    private static String file(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return "{\"type\":\"file\",\"path\":\"README.md\",\"size\":" + bytes.length
                + ",\"encoding\":\"base64\",\"content\":\""
                + Base64.getMimeEncoder().encodeToString(bytes).replace("\r\n", "\\n") + "\"}";
    }

    @Test
    void theTreeOfTheDefaultBranchListsItsFilesAtItsLastCommit() throws IOException {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(TREE, new Reply(200, """
                        {"sha":"%s","truncated":false,"tree":[
                         {"path":"src","type":"tree"},
                         {"path":"src/App.java","type":"blob","size":120},
                         {"path":"README.md","type":"blob","size":40},
                         {"path":"vendor/lib","type":"commit"}]}
                        """.formatted(TREE_SHA)));

        ContentClient.Tree tree = client().tree(REPO, Optional.empty());

        assertEquals(SHA, tree.commit());
        assertEquals(List.of("src/App.java", "README.md"), tree.paths());
        assertFalse(tree.truncated());
    }

    @Test
    void aBranchWithASlashIsAskedAsAQueryAndATruncatedTreeSaysSo() throws IOException {
        replies.put(HEAD + "&sha=feat%2Fpicker", new Reply(200, head()));
        replies.put(TREE, new Reply(200, "{\"truncated\":true,\"tree\":[{\"path\":\"a\",\"type\":\"blob\"}]}"));

        ContentClient.Tree tree = client().tree(REPO, Optional.of("feat/picker"));

        assertTrue(tree.truncated());
        assertEquals(List.of("a"), tree.paths());
    }

    @Test
    void anEmptyRepositoryAndAnUnknownBranchAreSaidInWords() {
        replies.put(HEAD, new Reply(409, "{\"message\":\"Git Repository is empty.\"}"));
        IOException empty = assertThrows(IOException.class, () -> client().tree(REPO, Optional.empty()));
        assertEquals("The repository is empty: it has no files yet", empty.getMessage());

        IOException unknown = assertThrows(IOException.class, () -> client().tree(REPO, Optional.of("gone")));
        assertEquals("No branch or tag named gone", unknown.getMessage());
    }

    @Test
    void aFileIsReadAtTheCommitWithItsPathEncoded() throws IOException {
        replies.put(
                "GET /repos/octocat/gh-luna/contents/docs/read%20me.md?ref=" + SHA,
                new Reply(200, file("# Title\r\nText\r\n")));

        assertEquals("# Title\nText\n", client().file(REPO, "docs/read me.md", SHA));
    }

    @Test
    void aFileTooLargeABinaryFileALinkAndAFolderAreRefused() {
        String path = "GET /repos/octocat/gh-luna/contents/big.bin?ref=" + SHA;
        replies.put(
                path, new Reply(200, "{\"type\":\"file\",\"size\":5242880,\"encoding\":\"none\",\"content\":\"\"}"));
        assertEquals(
                "Too large to show here (5120 KB)",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, file("a\u0000b")));
        assertEquals(
                "A binary file: nothing to show",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, "{\"type\":\"symlink\",\"target\":\"../other\"}"));
        assertEquals(
                "A link to ../other: nothing to show",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, "[]"));
        assertEquals(
                "big.bin is a folder",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());
    }

    @Test
    void theReadmeComesWithItsPathAndIsEmptyWhenThereIsNone() throws IOException {
        replies.put("GET /repos/octocat/gh-luna/readme?ref=" + SHA, new Reply(200, file("# gh-luna\n")));

        assertEquals(Optional.of(new ContentClient.Readme("README.md", "# gh-luna\n")), client().readme(REPO, SHA));
        assertEquals(Optional.empty(), client().readme(REPO, "abc"));
    }

    @Test
    void theBlameOfAFileAtTheCommitNamesEachRangeWithItsAuthorsLogin() throws IOException {
        replies.put("POST /graphql", new Reply(200, """
                        {"data":{"repository":{"object":{"blame":{"ranges":[
                         {"startingLine":1,"endingLine":3,"commit":{"oid":"%s","messageHeadline":"first",
                          "authoredDate":"2026-12-01T10:00:00Z","author":{"name":"Alice A.","user":{"login":"alice"}}}},
                         {"startingLine":4,"endingLine":4,"commit":{"oid":"%s","messageHeadline":"second",
                          "authoredDate":"2026-12-10T10:00:00Z","author":{"name":"Bob B.","user":null}}}]}}}}}
                        """.formatted(SHA, TREE_SHA)));

        Blame blame = client().blame(REPO, "README.md", SHA);

        assertEquals(2, blame.ranges().size());
        assertEquals("alice", blame.at(2).orElseThrow().commit().author());
        assertEquals("Bob B.", blame.at(4).orElseThrow().commit().author());
        assertEquals(TREE_SHA, blame.at(4).orElseThrow().commit().sha());
    }

    @Test
    void aBlameGitHubRefusesIsAnError() {
        replies.put("POST /graphql", new Reply(200, "{\"errors\":[{\"message\":\"Could not resolve file\"}]}"));

        IOException failure = assertThrows(IOException.class, () -> client().blame(REPO, "gone.md", SHA));

        assertEquals("Could not resolve file", failure.getMessage());
    }

    @Test
    void theTokenNeverAppearsInAFailure() {
        replies.put(HEAD, new Reply(500, "{\"message\":\"boom\"}"));

        IOException failure = assertThrows(IOException.class, () -> client().tree(REPO, Optional.empty()));

        assertFalse(failure.getMessage().contains(TOKEN.value()));
    }
}
