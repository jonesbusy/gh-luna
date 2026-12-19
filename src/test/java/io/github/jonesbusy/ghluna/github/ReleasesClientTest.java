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

/** Runs the real releases client against a local fake API: no network, no real token. */
class ReleasesClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String LIST = "GET /repos/octocat/gh-luna/releases?per_page=30";
    private static final String LATEST = "GET /repos/octocat/gh-luna/releases/latest";

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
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

    private ReleasesClient client() {
        return new ReleasesClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static final String RELEASES = """
            [
             {"id":3,"tag_name":"v1.2.0","name":" gh-luna 1.2.0 ","body":"## Changes\\n- releases tab",
              "draft":false,"prerelease":false,"author":{"login":"alice"},"target_commitish":"main",
              "created_at":"2026-12-10T09:00:00Z","published_at":"2026-12-10T10:00:00Z",
              "html_url":"https://github.com/octocat/gh-luna/releases/tag/v1.2.0",
              "assets":[{"name":"gh-luna-linux-x86_64","size":12900000,"download_count":1204,
                "browser_download_url":"https://github.com/octocat/gh-luna/releases/download/v1.2.0/gh-luna-linux-x86_64"}]},
             {"id":4,"tag_name":"v1.3.0","name":null,"body":null,"draft":true,"prerelease":false,
              "author":{"login":"bob"},"created_at":"2026-12-15T09:00:00Z","published_at":null,
              "html_url":"https://github.com/octocat/gh-luna/releases/tag/untagged-1","assets":[]},
             {"id":2,"tag_name":"release/1.1","name":"Old","draft":false,"prerelease":true,
              "published_at":"2026-11-01T10:00:00Z","assets":[]}
            ]""";

    @Test
    void releasesAreReadWithTheirFilesAndTheLatestMarked() throws IOException {
        replies.put(LIST, new Reply(200, RELEASES));
        replies.put(LATEST, new Reply(200, "{\"id\":3,\"tag_name\":\"v1.2.0\"}"));

        List<Release> releases = client().releases(REPO);

        assertEquals(3, releases.size());
        Release stable = releases.getFirst();
        assertEquals("v1.2.0", stable.tag());
        assertEquals("gh-luna 1.2.0", stable.title());
        assertEquals("## Changes\n- releases tab", stable.notes());
        assertTrue(stable.latest());
        assertEquals("Latest", stable.kind());
        assertEquals("alice", stable.author());
        assertEquals(Instant.parse("2026-12-10T10:00:00Z"), stable.publishedAt());
        assertEquals(1204, stable.downloadCount());
        assertEquals(
                List.of(
                        "https://github.com/octocat/gh-luna/releases/download/v1.2.0/gh-luna-linux-x86_64",
                        "https://github.com/octocat/gh-luna/archive/refs/tags/v1.2.0.zip",
                        "https://github.com/octocat/gh-luna/archive/refs/tags/v1.2.0.tar.gz"),
                stable.downloads().stream().map(Release.Asset::url).toList());
        assertTrue(stable.downloads().getLast().source());
    }

    @Test
    void aDraftIsDatedByItsCreationAndHasNoSourceArchives() throws IOException {
        replies.put(LIST, new Reply(200, RELEASES));
        Release draft = client().releases(REPO).get(1);

        assertTrue(draft.draft());
        assertEquals("Draft", draft.kind());
        assertEquals("v1.3.0", draft.title(), "the tag stands for a missing name");
        assertEquals("", draft.notes());
        assertEquals(Instant.parse("2026-12-15T09:00:00Z"), draft.publishedAt());
        assertTrue(draft.downloads().isEmpty());
    }

    @Test
    void aTagWithASlashKeepsItInItsArchiveLinks() throws IOException {
        replies.put(LIST, new Reply(200, RELEASES));
        Release old = client().releases(REPO).get(2);
        assertEquals(
                "https://github.com/octocat/gh-luna/archive/refs/tags/release/1.1.zip",
                old.sources().getFirst().url());
        assertEquals("Pre-release", old.kind());
    }

    @Test
    void withoutALatestReleaseNoneIsMarked() throws IOException {
        replies.put(LIST, new Reply(200, RELEASES));

        List<Release> releases = client().releases(REPO);

        assertFalse(releases.stream().anyMatch(Release::latest));
        assertTrue(requests.contains(LATEST));
    }

    @Test
    void aRepositoryWithoutReleasesAsksNothingMore() throws IOException {
        replies.put(LIST, new Reply(200, "[]"));

        assertTrue(client().releases(REPO).isEmpty());
        assertEquals(List.of(LIST), requests);
    }

    @Test
    void aFailureNamesGitHubsReason() {
        replies.put(LIST, new Reply(403, "{\"message\":\"Resource not accessible by integration\"}"));

        IOException failure = assertThrows(IOException.class, () -> client().releases(REPO));
        assertTrue(failure.getMessage().contains("Resource not accessible by integration"), failure.getMessage());
    }

    @Test
    void withoutATokenNothingIsAsked() {
        ReleasesClient client = new ReleasesClient(
                Optional::empty, "http://127.0.0.1:" + server.getAddress().getPort());
        assertThrows(SignInRequired.class, () -> client.releases(REPO));
        assertTrue(requests.isEmpty());
    }

    @Test
    void oneReleaseIsReadByItsIdWithoutAskingForTheLatest() throws IOException {
        replies.put("GET /repos/octocat/gh-luna/releases/3", new Reply(200, """
                {"id":3,"tag_name":"v1.2.0","name":"gh-luna 1.2.0","body":"notes","draft":false,
                 "prerelease":false,"author":{"login":"alice"},"published_at":"2026-12-10T10:00:00Z",
                 "html_url":"https://github.com/octocat/gh-luna/releases/tag/v1.2.0","assets":[]}
                """));

        Release release = client().release(REPO, 3);

        assertEquals(3, release.id());
        assertEquals("v1.2.0", release.tag());
        assertEquals("notes", release.notes());
        assertFalse(release.latest());
        assertEquals(2, release.sources().size());
        assertEquals(List.of("GET /repos/octocat/gh-luna/releases/3"), requests);
    }

    @Test
    void aReleaseIdThatIsNotOneIsNotSent() {
        assertThrows(IOException.class, () -> client().release(REPO, 0));
        assertTrue(requests.isEmpty());
    }
}
