package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the client against a local fake API: no network, no real token. */
class RepoInfoClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef FORK = new RepoRef("octocat", "dotfiles");

    private HttpServer server;
    private int mergeStatus = 200;
    private String mergeBody = "{\"message\":\"Successfully fetched and fast-forwarded from upstream\"}";
    private final List<String> merges = new ArrayList<>();
    private final List<String> asked = new ArrayList<>();
    private String graphqlBody =
            "{\"data\":{\"repository\":{\"viewerSubscription\":\"SUBSCRIBED\",\"licenseInfo\":{\"name\":\"MIT License\"}}}}";
    private final List<String> queries = new ArrayList<>();
    private final List<String> stars = new ArrayList<>();
    private int starStatus = 204;
    private boolean hasDiscussions;
    private int contributorsStatus = 200;
    private int hashStatus = 200;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            synchronized (asked) {
                asked.add(path);
            }
            int status = 200;
            String body;
            if (path.equals("/repos/octocat/dotfiles") || path.equals("/repositories/1")) {
                body = hasDiscussions
                        ? forkJson().replace("\"fork\":true,", "\"fork\":true,\"has_discussions\":true,")
                        : forkJson();
            } else if (path.equals("/repos/octocat/old-dotfiles")) {
                status = 301;
                body = "{\"message\":\"Moved Permanently\"}";
                exchange.getResponseHeaders()
                        .add(
                                "Location",
                                "http://127.0.0.1:" + server.getAddress().getPort() + "/repositories/1");
            } else if (path.equals("/repos/octocat/broken")) {
                status = 500;
                body = "{\"message\":\"Server Error\"}";
            } else if (path.equals("/repos/octocat/locked")) {
                status = 401;
                body = "{\"message\":\"Bad credentials\"}";
            } else if (path.equals("/repos/octocat/bare")) {
                body = repoJson("octocat", false).replace("\"default_branch\":\"main\"", """
                        "default_branch":"main","description":null,"homepage":null,"archived":true""");
            } else if (path.equals("/repos/octocat/orphan")) {
                body = repoJson("octocat", true);
            } else if (path.equals("/repos/someone/dotfiles")) {
                body = repoJson("someone", false);
            } else if (path.equals("/repos/someone/popular")) {
                body = repoJson("someone", false).replace("dotfiles", "popular");
            } else if (path.equals("/repos/someone/popular/forks")) {
                synchronized (asked) {
                    asked.add(exchange.getRequestURI().getQuery());
                }
                List<String> forks = new ArrayList<>();
                for (int index = 0; index < 60; index++) {
                    forks.add(repoJson("user" + index, true));
                }
                body = "[" + String.join(",", forks) + "]";
                exchange.getResponseHeaders()
                        .add(
                                "Link",
                                "<http://127.0.0.1:" + server.getAddress().getPort()
                                        + "/repos/someone/popular/forks?page=2>; rel=\"next\"");
            } else if (path.equals("/repos/someone/dotfiles/forks")) {
                body = "[" + repoJson("other", true) + "," + repoJson("octocat", true) + "]";
            } else if (path.equals("/graphql")) {
                queries.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                body = graphqlBody;
            } else if (path.equals("/repos/octocat/dotfiles/commits")) {
                synchronized (asked) {
                    asked.add(exchange.getRequestURI().getQuery());
                }
                body = "[{\"commit\":{\"author\":{\"date\":\"2020-01-02T03:04:05Z\"}}}]";
            } else if (path.equals("/repos/octocat/dotfiles/hash-algorithm")) {
                status = hashStatus;
                body = status == 200 ? "{\"hash_algorithm\":\"sha256\"}" : "{\"message\":\"Not Found\"}";
            } else if (path.equals("/repos/octocat/dotfiles/contributors")) {
                status = contributorsStatus;
                body = status == 200 ? "[{\"login\":\"octocat\"}]" : "{\"message\":\"too large\"}";
                exchange.getResponseHeaders()
                        .add("Link", "<http://127.0.0.1/x?per_page=1&anon=true&page=37>; rel=\"last\"");
            } else if (path.startsWith("/user/starred/")) {
                synchronized (stars) {
                    stars.add(exchange.getRequestMethod() + " " + path);
                }
                status = starStatus;
                body = starStatus == 204 ? "" : "{\"message\":\"Not Found\"}";
            } else if (path.equals("/repos/octocat/gh-luna/merge-upstream")) {
                merges.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                status = mergeStatus;
                body = mergeBody;
            } else {
                status = 404;
                body = "{\"message\":\"Not Found\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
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

    private RepoInfoClient client(Optional<Token> token) {
        return new RepoInfoClient(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String repoJson(String owner, boolean fork) {
        return """
                {"id":3,"name":"dotfiles","full_name":"%1$s/dotfiles","private":false,"fork":%2$s,
                 "owner":{"login":"%1$s","id":3,"type":"User"},
                 "url":"https://api.github.com/repos/%1$s/dotfiles","default_branch":"main"}""".formatted(owner, fork);
    }

    private static String forkJson() {
        return """
                {"id":1,"name":"dotfiles","full_name":"octocat/dotfiles","private":false,"fork":true,
                 "owner":{"login":"octocat","id":1,"type":"User"},
                 "url":"https://api.github.com/repos/octocat/dotfiles","default_branch":"main",
                 "topics":["dotfiles","zsh"],"description":"  My dotfiles  ","homepage":"",
                 "parent":{"id":2,"name":"dotfiles","full_name":"someone/dotfiles","private":false,"fork":false,
                   "owner":{"login":"someone","id":2,"type":"User"},
                   "url":"https://api.github.com/repos/someone/dotfiles","default_branch":"trunk"}}""";
    }

    @Test
    void aForkReportsItsParentAndDefaultBranch() {
        RepoInfo info = client(Optional.of(TOKEN)).details(FORK);
        RepoInfo.Details details = assertInstanceOf(RepoInfo.Details.class, info);
        assertEquals(true, details.fork());
        assertEquals(Optional.of(new RepoRef("someone", "dotfiles")), details.parent());
        assertEquals("main", details.defaultBranch());
    }

    @Test
    void theDiscussionsAreOnOnlyWhenGitHubSaysSo() {
        RepoInfo.Details silent = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(FORK));
        assertFalse(silent.discussions());
        hasDiscussions = true;
        RepoInfo.Details enabled = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(FORK));
        assertTrue(enabled.discussions());
        assertTrue(
                enabled.withTopics(List.of()).withLicence(Optional.empty()).discussions(), "facts read later keep it");
    }

    @Test
    void theDetailsCarryTheDescriptionAndLeaveOutABlankWebsite() {
        RepoInfo.Details details = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(FORK));
        assertEquals(Optional.of("My dotfiles"), details.description());
        assertEquals(Optional.of(List.of("dotfiles", "zsh")), details.topics());
        assertEquals(Optional.empty(), details.homepage());
        assertEquals(Optional.empty(), details.licence());
        assertEquals(RepoInfo.Watching.ASKING, details.watching());
    }

    @Test
    void theLicenceAndTheWatchStateAreOneGraphQlRead() throws IOException {
        RepoInfoClient.LicenceAndWatch read = client(Optional.of(TOKEN)).licenceAndWatch(FORK);

        assertEquals(Optional.of("MIT License"), read.licence());
        assertEquals(Optional.of(Subscription.SUBSCRIBED), read.watching());
        synchronized (asked) {
            assertEquals(List.of("/graphql"), asked);
        }
        assertTrue(queries.getFirst().contains("licenseInfo"), queries.getFirst());
    }

    private static final String STATS = """
            {"data":{"repository":{"isEmpty":false,"defaultBranchRef":{"name":"main"},
              "object":{"oid":"abc123","authoredDate":"2026-12-01T10:00:00Z","history":{"totalCount":492}},
              "heads":{"totalCount":5},"tags":{"totalCount":7}}}}""";

    @Test
    void theForksOfTheUserAreOneReadWithTheirOwnFirst() throws IOException {
        graphqlBody = """
                {"data":{"viewer":{"login":"octocat"},"repository":{"forks":{"nodes":[
                  {"nameWithOwner":"acme/dotfiles"},{"nameWithOwner":"Octocat/my-dotfiles"}]}}}}""";

        List<RepoRef> forks = client(Optional.of(TOKEN)).ownForks(new RepoRef("someone", "dotfiles"));

        assertEquals(List.of(new RepoRef("octocat", "my-dotfiles"), new RepoRef("acme", "dotfiles")), forks);
        assertEquals(1, queries.size());
        assertTrue(queries.getFirst().contains("affiliations: [OWNER"), queries.getFirst());
    }

    @Test
    void forksGitHubRefusesToGiveAreAFailure() {
        graphqlBody = "{\"errors\":[{\"message\":\"Not allowed\"}]}";

        IOException refused = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).ownForks(new RepoRef("someone", "dotfiles")));

        assertEquals("Not allowed", refused.getMessage());
    }

    @Test
    void theStatisticsAreOneGraphQlReadThenTheFirstCommitAndTheContributorsOnce() throws IOException {
        graphqlBody = STATS;
        RepoInfoClient client = client(Optional.of(TOKEN));
        List<RepoStats> parts = new ArrayList<>();

        RepoStats stats = client.stats(FORK, Optional.empty(), parts::add);

        assertFalse(stats.fromClone());
        assertEquals(Optional.of("main"), stats.branch());
        assertEquals(
                new RepoStats.History(
                        Optional.of(492L), Optional.of(Instant.parse("2020-01-02T03:04:05Z")), Optional.of(37)),
                stats.history());
        assertEquals(Optional.of(5), stats.branches());
        assertEquals(Optional.of(7), stats.tags());
        assertEquals(2, parts.size());
        assertEquals(Optional.of(RepoStats.HashAlgorithm.SHA256), stats.hash());
        synchronized (asked) {
            assertTrue(asked.contains("sha=abc123&per_page=1&page=492"), asked.toString());
            asked.clear();
        }

        assertEquals(stats, client.stats(FORK, Optional.empty(), parts::add));
        synchronized (asked) {
            assertEquals(List.of("/graphql"), asked, "the history of the same commit is not asked again");
        }
    }

    @Test
    void contributorsGitHubRefusesAreLeftOut() throws IOException {
        graphqlBody = STATS;
        contributorsStatus = 403;
        hashStatus = 404;

        RepoStats stats = client(Optional.of(TOKEN)).stats(FORK, Optional.of("dev"), ignored -> {});

        assertEquals(Optional.of("dev"), stats.branch());
        assertTrue(queries.getFirst().contains("refs/heads/dev"), queries.getFirst());
        assertEquals(Optional.empty(), stats.history().contributors());
        assertTrue(stats.history().first().isPresent());
        assertEquals(Optional.empty(), stats.hash(), "a hash GitHub does not give is not guessed");
    }

    @Test
    void anEmptyRepositoryHasNoCommitToAskAbout() throws IOException {
        graphqlBody = """
                {"data":{"repository":{"isEmpty":true,"defaultBranchRef":null,"object":null,
                  "heads":{"totalCount":0},"tags":{"totalCount":0}}}}""";

        RepoStats stats = client(Optional.of(TOKEN)).stats(FORK, Optional.empty(), ignored -> {});

        assertTrue(stats.empty());
        assertEquals(RepoStats.History.UNREAD, stats.history());
        assertEquals(Optional.of(RepoStats.HashAlgorithm.SHA256), stats.hash());
        synchronized (asked) {
            assertEquals(List.of("/graphql", "/repos/octocat/dotfiles/hash-algorithm"), asked);
        }
    }

    @Test
    void theStarsComeWithTheLicenceAndTheWatchState() throws IOException {
        graphqlBody = "{\"data\":{\"repository\":{\"viewerSubscription\":\"SUBSCRIBED\",\"licenseInfo\":null,"
                + "\"stargazerCount\":41234,\"viewerHasStarred\":true}}}";
        RepoInfoClient.LicenceAndWatch read = client(Optional.of(TOKEN)).licenceAndWatch(FORK);

        assertEquals(Optional.of(new RepoInfo.Stars(41234, true)), read.stars());
        assertTrue(queries.getFirst().contains("viewerHasStarred"), queries.getFirst());
    }

    @Test
    void starsGitHubDidNotGiveAreNotGuessed() throws IOException {
        assertEquals(
                Optional.empty(),
                client(Optional.of(TOKEN)).licenceAndWatch(FORK).stars());
    }

    @Test
    void starringPutsAndUnstarringDeletesTheUsersStar() throws IOException {
        RepoInfoClient client = client(Optional.of(TOKEN));
        client.star(FORK, true);
        client.star(FORK, false);
        synchronized (stars) {
            assertEquals(List.of("PUT /user/starred/octocat/dotfiles", "DELETE /user/starred/octocat/dotfiles"), stars);
        }
    }

    @Test
    void aRefusedStarSaysWhy() {
        starStatus = 404;
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).star(FORK, true));
        assertTrue(refused.getMessage().contains("star octocat/dotfiles"), refused.getMessage());
    }

    @Test
    void aRepositoryWithoutALicenceHasNone() throws IOException {
        graphqlBody = "{\"data\":{\"repository\":{\"viewerSubscription\":\"IGNORED\",\"licenseInfo\":null}}}";
        RepoInfoClient.LicenceAndWatch read = client(Optional.of(TOKEN)).licenceAndWatch(FORK);

        assertEquals(Optional.empty(), read.licence());
        assertEquals(Optional.of(Subscription.IGNORED), read.watching());
    }

    @Test
    void aNullWatchStateKeepsTheLicenceAndTheStars() throws IOException {
        graphqlBody =
                "{\"data\":{\"repository\":{\"viewerSubscription\":null,\"licenseInfo\":{\"name\":\"Apache License 2.0\"},"
                        + "\"stargazerCount\":16060,\"viewerHasStarred\":true}}}";
        RepoInfoClient.LicenceAndWatch read = client(Optional.of(TOKEN)).licenceAndWatch(FORK);

        assertEquals(Optional.of("Apache License 2.0"), read.licence());
        assertEquals(Optional.empty(), read.watching(), "a null state is unknown, never guessed");
        assertEquals(Optional.of(new RepoInfo.Stars(16060, true)), read.stars());
    }

    @Test
    void theDetailsAskForTheRepositoryAloneNotForTheUser() {
        client(Optional.of(TOKEN)).details(new RepoRef("someone", "dotfiles"));

        synchronized (asked) {
            assertEquals(List.of("/repos/someone/dotfiles"), asked);
        }
    }

    @Test
    void forksListTheUsersOwnFirstWithoutDuplicates() {
        RepoForks forks = client(Optional.of(TOKEN)).forks(new RepoRef("someone", "dotfiles"), Optional.of("octocat"));
        assertEquals(Optional.empty(), forks.failure());
        assertEquals(List.of(FORK, new RepoRef("other", "dotfiles")), forks.forks());
    }

    @Test
    void forksStopAtFiftyInOnePage() {
        RepoForks forks = client(Optional.of(TOKEN)).forks(new RepoRef("someone", "popular"), Optional.empty());
        assertEquals(Optional.empty(), forks.failure());
        assertEquals(50, forks.forks().size());
        assertEquals(
                1, asked.stream().filter("/repos/someone/popular/forks"::equals).count());
        assertTrue(asked.stream().anyMatch(query -> query != null && query.contains("per_page=50")));
    }

    @Test
    void forksOfAMissingRepositoryIsAReadableFailure() {
        RepoForks forks = client(Optional.of(TOKEN)).forks(new RepoRef("nobody", "nothing"), Optional.of("octocat"));
        assertEquals(
                Optional.of("Not Found (GitHub answered HTTP 404 for /repos/nobody/nothing/forks)"), forks.failure());
    }

    @Test
    void forksNeedAToken() {
        assertEquals(
                Optional.of("Sign in to look for forks"),
                client(Optional.empty()).forks(FORK, Optional.empty()).failure());
    }

    @Test
    void aRepositoryGitHubCannotFindIsGone() {
        RepoRef deleted = new RepoRef("octocat", "deleted");
        assertEquals(new RepoInfo.Gone(deleted), client(Optional.of(TOKEN)).details(deleted));
    }

    @Test
    void aRenamedRepositoryIsFollowedToItsNewName() {
        RepoRef old = new RepoRef("octocat", "old-dotfiles");
        RepoInfo.Details details = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(old));
        assertEquals(old, details.repo());
        assertEquals(Optional.of(new RepoRef("someone", "dotfiles")), details.parent());
        synchronized (asked) {
            assertEquals(List.of("/repos/octocat/old-dotfiles", "/repositories/1"), asked);
        }
    }

    @Test
    void aServerErrorIsUnavailableWithGitHubsReason() {
        RepoInfo info = client(Optional.of(TOKEN)).details(new RepoRef("octocat", "broken"));
        assertEquals(new RepoInfo.Unavailable("Server Error"), info);
    }

    @Test
    void aRejectedTokenIsUnavailableAndDropped() {
        AtomicInteger dropped = new AtomicInteger();
        RepoInfoClient client = new RepoInfoClient(
                () -> Optional.of(TOKEN),
                dropped::incrementAndGet,
                "http://127.0.0.1:" + server.getAddress().getPort());
        RepoInfo.Unavailable info =
                assertInstanceOf(RepoInfo.Unavailable.class, client.details(new RepoRef("octocat", "locked")));
        assertEquals("GitHub rejected the token from GH_TOKEN", info.reason());
        assertEquals(1, dropped.get());
    }

    @Test
    void aNullDescriptionAndHomepageStayEmpty() {
        RepoInfo.Details details = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(new RepoRef("octocat", "bare")));
        assertEquals(Optional.empty(), details.description());
        assertEquals(Optional.empty(), details.homepage());
        assertEquals(false, details.fork());
        assertEquals(true, details.archived());
    }

    @Test
    void aForkWithoutAParentHasNone() {
        RepoInfo.Details details = assertInstanceOf(
                RepoInfo.Details.class, client(Optional.of(TOKEN)).details(new RepoRef("octocat", "orphan")));
        assertEquals(true, details.fork());
        assertEquals(Optional.empty(), details.parent());
        assertEquals(Optional.empty(), details.source());
        assertEquals("main", details.defaultBranch());
    }

    @Test
    void forksDoNotReadTheRepositoryItself() {
        client(Optional.of(TOKEN)).forks(new RepoRef("someone", "popular"), Optional.empty());
        synchronized (asked) {
            assertFalse(asked.contains("/repos/someone/popular"), asked.toString());
        }
    }

    @Test
    void aReasonNeverCarriesTheUrlOrTheJsonBody() {
        String reason = RepoInfoClient.reason(
                new IOException("https://api.github.com/repos/o/r {\"message\":\"Server Error\"}"), TOKEN);
        assertEquals("GitHub did not answer as expected", reason);
        assertEquals("Connection refused", RepoInfoClient.reason(new IOException("Connection refused"), TOKEN));
    }

    @Test
    void withoutATokenNothingIsAskedAndTheReasonSaysSo() {
        RepoInfo info = client(Optional.empty()).details(FORK);
        assertInstanceOf(RepoInfo.Unavailable.class, info);
    }

    @Test
    void syncPostsTheBranchAndReturnsGitHubsMessage() throws IOException {
        String message = client(Optional.of(TOKEN)).syncFork(new RepoRef("octocat", "gh-luna"), "main");
        assertEquals("Successfully fetched and fast-forwarded from upstream", message);
        assertEquals(List.of("{\"branch\":\"main\"}"), merges);
    }

    @Test
    void aConflictIsAReadableFailureNeverTheToken() {
        mergeStatus = 409;
        mergeBody = "{\"message\":\"Merge conflict\"}";
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).syncFork(new RepoRef("octocat", "gh-luna"), "main"));
        assertEquals(true, failure.getMessage().contains("conflicts"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"));
    }

    @Test
    void syncNeedsATokenBeforeAnyRequest() {
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.empty()).syncFork(new RepoRef("octocat", "gh-luna"), "main"));
        assertEquals("No GitHub token", failure.getMessage());
        assertEquals(List.of(), merges);
    }
}
