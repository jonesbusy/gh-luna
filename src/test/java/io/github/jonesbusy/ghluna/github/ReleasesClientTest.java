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
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real releases client against a local fake API: no network, no real token. */
class ReleasesClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String LIST = "GET /repos/octocat/gh-luna/releases?per_page=100";
    private static final String FACTS = "POST /graphql";

    private record Reply(int status, String body, Optional<String> etag, Optional<String> link) {

        Reply(int status, String body) {
            this(status, body, Optional.empty(), Optional.empty());
        }
    }

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<String> unchanged = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
            String match = exchange.getRequestHeaders().getFirst("If-None-Match");
            if (match != null && reply.etag().isPresent() && reply.etag().get().equals(match)) {
                unchanged.add(key);
                exchange.sendResponseHeaders(304, -1);
                exchange.close();
                return;
            }
            reply.etag().ifPresent(etag -> exchange.getResponseHeaders().add("ETag", etag));
            reply.link().ifPresent(link -> exchange.getResponseHeaders().add("Link", link));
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

    @TempDir
    Path cacheDir;

    private ReleasesClient client() {
        return client(ReleasesClient.PER_PAGE);
    }

    private ReleasesClient client(int perPage) {
        return new ReleasesClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort(),
                new ListCache(cacheDir),
                perPage);
    }

    /** GitHub's GraphQL answer naming the latest release and counting them all. */
    private static String facts(long latest, int total) {
        return "{\"data\":{\"repository\":{\"latestRelease\":{\"databaseId\":" + latest
                + "},\"releases\":{\"totalCount\":" + total + "}}}}";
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
        replies.put(FACTS, new Reply(200, facts(3, 3)));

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
        assertTrue(requests.contains(FACTS));
    }

    @Test
    void aRepositoryWithoutReleasesAsksForOnePage() throws IOException {
        replies.put(LIST, new Reply(200, "[]"));

        assertTrue(client().releases(REPO).isEmpty());
        assertEquals(List.of(LIST, FACTS), requests.stream().sorted().toList());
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
                Optional::empty, "http://127.0.0.1:" + server.getAddress().getPort(), new ListCache(cacheDir), 100);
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
    void theTagsAReleaseUsesAreFoundWithOneQuestionEachAndANotFoundMeansNone() throws IOException {
        replies.put("GET /repos/octocat/gh-luna/releases/tags/v1.1.0", new Reply(200, "{\"id\":7}"));
        replies.put("GET /repos/octocat/gh-luna/releases/tags/release%2F2.0", new Reply(200, "{\"id\":8}"));

        assertEquals(
                List.of("v1.1.0", "release/2.0"),
                client().releasedTags(REPO, List.of("v1.1.0", "v1.0.0", "release/2.0")));
        assertEquals(3, requests.size(), "one question per tag");
    }

    @Test
    void aFailedReleaseCheckSaysWhy() {
        replies.put(
                "GET /repos/octocat/gh-luna/releases/tags/v1.1.0", new Reply(500, "{\"message\":\"Server Error\"}"));

        IOException failure = assertThrows(IOException.class, () -> client().releasedTags(REPO, List.of("v1.1.0")));
        assertTrue(failure.getMessage().contains("Server Error"), failure.getMessage());
    }

    @Test
    void theTagsAreAskedSideBySideAndTheFirstFailureInTheirOrderIsTheOneSaid() throws Exception {
        // Each answer waits for the other question: asked one after the other, both would fail with a time out
        CyclicBarrier both = new CyclicBarrier(2);
        server.stop(0);
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            boolean met;
            try {
                both.await(5, TimeUnit.SECONDS);
                met = true;
            } catch (InterruptedException | BrokenBarrierException | TimeoutException alone) {
                met = false;
            }
            String tag = exchange.getRequestURI().getPath().replaceAll(".*/", "");
            byte[] bytes = ("{\"message\":\"" + (met ? "Failed " + tag : "Asked alone") + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(500, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();

        IOException failure =
                assertThrows(IOException.class, () -> client().releasedTags(REPO, List.of("v2.0.0", "v1.0.0")));
        assertTrue(failure.getMessage().contains("Failed v2.0.0"), failure.getMessage());
    }

    @Test
    void aReleaseIdThatIsNotOneIsNotSent() {
        assertThrows(IOException.class, () -> client().release(REPO, 0));
        assertTrue(requests.isEmpty());
    }

    /** Releases numbered {@code from} down, {@code count} of them, newest first. */
    private static String page(int from, int count) {
        List<String> nodes = new ArrayList<>();
        for (int id = from; id > from - count; id--) {
            nodes.add("{\"id\":" + id + ",\"tag_name\":\"v" + id + "\",\"name\":\"Release " + id
                    + "\",\"draft\":false,\"prerelease\":false,\"published_at\":\"2026-12-01T10:00:00Z\","
                    + "\"assets\":[]}");
        }
        return "[" + String.join(",", nodes) + "]";
    }

    /** Seven releases in pages of two, as GitHub sends them: the first page names the last one. */
    private void sevenReleasesInPagesOfTwo() {
        String list = "GET /repos/octocat/gh-luna/releases?per_page=2";
        String last = "<http://x/repos/octocat/gh-luna/releases?per_page=2&page=4>; rel=\"last\"";
        replies.put(list, new Reply(200, page(7, 2), Optional.of("\"p1\""), Optional.of(last)));
        replies.put(list + "&page=2", new Reply(200, page(5, 2), Optional.of("\"p2\""), Optional.empty()));
        replies.put(list + "&page=3", new Reply(200, page(3, 2), Optional.of("\"p3\""), Optional.empty()));
        replies.put(list + "&page=4", new Reply(200, page(1, 1), Optional.of("\"p4\""), Optional.empty()));
        replies.put(FACTS, new Reply(200, facts(6, 7)));
    }

    @Test
    void aLongListShowsItsFirstPageAtOnceThenGrowsAsItsPagesArrive() throws IOException {
        sevenReleasesInPagesOfTwo();
        List<ReleasesClient.Listed> reports = Collections.synchronizedList(new ArrayList<>());

        client(2).releases(REPO, 10, reports::add);

        ReleasesClient.Listed first = reports.getFirst();
        assertEquals(List.of(7L, 6L), first.releases().stream().map(Release::id).toList());
        assertTrue(first.reading(), "more pages follow the first");
        ReleasesClient.Listed done = reports.getLast();
        assertEquals(
                List.of(7L, 6L, 5L, 4L, 3L, 2L, 1L),
                done.releases().stream().map(Release::id).toList());
        assertFalse(done.reading());
        assertFalse(done.more(), "the last page was not full");
        assertEquals(4, done.pages());
        assertEquals(OptionalInt.of(7), done.total());
        assertTrue(done.releases().get(1).latest(), "GraphQL names the latest release");
    }

    @Test
    void aSecondReadShowsTheSavedCopyFirstAndAnUnchangedPageCostsNothing() throws IOException {
        sevenReleasesInPagesOfTwo();
        client(2).releases(REPO, 10, listed -> {});
        requests.clear();
        List<ReleasesClient.Listed> reports = Collections.synchronizedList(new ArrayList<>());

        client(2).releases(REPO, 10, reports::add);

        ReleasesClient.Listed saved = reports.getFirst();
        assertTrue(saved.savedAt().isPresent());
        assertEquals(7, saved.releases().size(), "the saved copy holds every page read before");
        assertTrue(saved.releases().get(1).latest(), "the saved facts mark the latest at once");
        assertTrue(
                reports.stream().allMatch(listed -> listed.releases().size() == 7),
                "the list never shrinks while GitHub confirms it");
        assertEquals(4, unchanged.size(), "every page was asked with its ETag: " + unchanged);
    }

    @Test
    void olderPagesAreReadAfterTheOnesListedAndKeepTheLatestMarked() throws IOException {
        sevenReleasesInPagesOfTwo();
        String list = "GET /repos/octocat/gh-luna/releases?per_page=2";
        replies.put(list + "&page=5", new Reply(200, "[]"));
        replies.put(list + "&page=6", new Reply(200, "[]"));

        ReleasesClient.Listed more = client(2).moreReleases(REPO, 1, OptionalLong.of(6));

        assertEquals(
                List.of(5L, 4L, 3L, 2L, 1L),
                more.releases().stream().map(Release::id).toList());
        assertEquals(4, more.pages());
        assertFalse(more.more());
        assertFalse(requests.contains(list), "the pages already listed are not asked again");
        assertFalse(requests.contains(FACTS));
    }

    @Test
    void aFailedPageKeepsTheSavedCopyAndSaysWhy() throws IOException {
        sevenReleasesInPagesOfTwo();
        client(2).releases(REPO, 10, listed -> {});
        replies.put("GET /repos/octocat/gh-luna/releases?per_page=2", new Reply(502, "{\"message\":\"Server Error\"}"));
        List<ReleasesClient.Listed> reports = Collections.synchronizedList(new ArrayList<>());

        client(2).releases(REPO, 10, reports::add);

        ReleasesClient.Listed last = reports.getLast();
        assertEquals(7, last.releases().size());
        assertTrue(last.savedAt().isPresent());
        assertTrue(
                last.failure().orElseThrow().contains("Server Error"),
                last.failure().toString());
        assertFalse(last.reading());
    }
}
