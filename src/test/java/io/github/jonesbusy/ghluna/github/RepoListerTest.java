package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real repository lister against a local fake API: no network, no real token. */
class RepoListerTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");

    @TempDir
    Path cacheDir;

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private int userStatus;
    private int reposStatus;
    private int orgsStatus = 200;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String query =
                    Optional.ofNullable(exchange.getRequestURI().getQuery()).orElse("");
            requests.add(exchange.getRequestMethod() + " " + path);
            int status;
            String body;
            if (path.equals("/search/repositories")) {
                requests.add(exchange.getRequestURI().getRawQuery());
                search(exchange);
                return;
            }
            if (path.startsWith("/orgs/big")) {
                big(exchange, path, query);
                return;
            }
            if (path.equals("/user")) {
                status = userStatus;
                body = user();
            } else if (path.equals("/user/repos")) {
                status = reposStatus;
                body = repos();
            } else if (path.equals("/user/starred")) {
                status = 200;
                body = orgRepos();
            } else if (path.equals("/orgs/jenkins-infra")) {
                status = 200;
                body = org();
            } else if (path.equals("/orgs/jenkins-infra/repos")) {
                status = 200;
                body = orgRepos();
            } else if (path.equals("/orgs/nobody") || path.equals("/users/nobody")) {
                status = 404;
                body = "{\"message\":\"Not Found\"}";
            } else if (path.equals("/user/orgs")) {
                status = orgsStatus;
                if (query.contains("page=2")) {
                    body = "[{\"login\":\"Apache\",\"id\":4}]";
                } else {
                    body = "[" + org() + ",{\"login\":\"zeta\",\"id\":5}]";
                    exchange.getResponseHeaders()
                            .add(
                                    "Link",
                                    "<http://127.0.0.1:" + server.getAddress().getPort()
                                            + "/user/orgs?per_page=100&page=2>; rel=\"next\", "
                                            + "<http://127.0.0.1:"
                                            + server.getAddress().getPort()
                                            + "/user/orgs?per_page=100&page=2>; rel=\"last\"");
                }
            } else {
                status = 404;
                body = "{\"message\":\"Not Found\"}";
            }
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    /** Repositories of the organisation {@code big} in pages of {@link #SMALL}. */
    private static final int SMALL = 3;

    private int bigRepos;
    private boolean bigFailing;
    private final List<String> unchanged = new ArrayList<>();

    /**
     * The organisation {@code big}: {@link #bigRepos} repositories, the first page naming the last as GitHub does, each
     * page with an ETag that answers 304 when sent back.
     */
    private void big(HttpExchange exchange, String path, String query) throws IOException {
        if (path.equals("/orgs/big")) {
            send(exchange, 200, "{\"login\":\"big\",\"id\":3,\"type\":\"Organization\"}");
            return;
        }
        if (bigFailing) {
            send(exchange, 502, "{\"message\":\"Server Error\"}");
            return;
        }
        Matcher asked = Pattern.compile("(?:^|&)page=(\\d+)").matcher(query);
        int page = asked.find() ? Integer.parseInt(asked.group(1)) : 1;
        int last = (bigRepos + SMALL - 1) / SMALL;
        String etag = "\"page-" + page + "\"";
        exchange.getResponseHeaders().add("ETag", etag);
        if (page == 1 && last > 1) {
            exchange.getResponseHeaders()
                    .add("Link", "<http://x/orgs/big/repos?per_page=" + SMALL + "&page=" + last + ">; rel=\"last\"");
        }
        if (etag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"))) {
            unchanged.add(query);
            exchange.sendResponseHeaders(304, -1);
            exchange.close();
            return;
        }
        List<String> nodes = new ArrayList<>();
        for (int index = (page - 1) * SMALL; index < Math.min(bigRepos, page * SMALL); index++) {
            nodes.add("{\"name\":\"repo-" + index + "\",\"owner\":{\"login\":\"big\"},\"fork\":" + (index == 0)
                    + ",\"archived\":false,\"private\":false,\"pushed_at\":\"2026-12-01T10:00:00Z\"}");
        }
        send(exchange, 200, "[" + String.join(",", nodes) + "]");
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private int searchStatus = 200;

    /** GitHub's repository search: an original, one of its forks, then the same original again on a moved page. */
    private void search(HttpExchange exchange) throws IOException {
        String body = searchStatus != 200 ? "{\"message\":\"API rate limit exceeded\"}" : """
                {"total_count": 2417, "items": [
                  {"name": "opencode", "owner": {"login": "anomalyco"}, "fork": false, "archived": false,
                   "private": false, "stargazers_count": 41234, "pushed_at": "2026-12-19T10:00:00Z"},
                  {"name": "opencode", "owner": {"login": "someone"}, "fork": true, "archived": true,
                   "private": false, "stargazers_count": 3, "pushed_at": null},
                  {"name": "opencode", "owner": {"login": "anomalyco"}, "fork": false, "stargazers_count": 41234}
                ]}""";
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        if (searchStatus != 200) {
            exchange.getResponseHeaders().add("X-RateLimit-Remaining", "0");
            exchange.getResponseHeaders().add("X-RateLimit-Reset", "1797000000");
        }
        exchange.sendResponseHeaders(searchStatus, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @Test
    void searchFindsRepositoriesOfAnyOwnerInGitHubsOrder() throws IOException {
        FoundRepos found = smallPages().search("opencode fork:true");

        RepoRef original = new RepoRef("anomalyco", "opencode");
        RepoRef fork = new RepoRef("someone", "opencode");
        assertEquals(List.of(original, fork), found.repos());
        assertEquals(2417, found.total());
        assertEquals(41234, found.stars().get(original));
        assertEquals(new RepoFlags(true, true, false), found.flags().get(fork));
        assertFalse(found.flags().containsKey(original));
        assertEquals(
                java.time.Instant.parse("2026-12-19T10:00:00Z"), found.pushed().get(original));
        assertFalse(found.pushed().containsKey(fork));
        assertEquals(List.of("GET /search/repositories", "q=opencode+fork%3Atrue&per_page=100"), requests);
    }

    @Test
    void aSpentSearchLimitSaysWhenGitHubSearchesAgain() {
        searchStatus = 403;

        SearchLimited limited = org.junit.jupiter.api.Assertions.assertThrows(
                SearchLimited.class, () -> smallPages().search("x"));

        assertEquals(java.time.Instant.ofEpochSecond(1797000000), limited.resetAt());
    }

    @Test
    void searchWithoutATokenAsksToSignIn() {
        RepoLister signedOut = new RepoLister(
                Optional::empty,
                () -> {},
                "http://127.0.0.1:" + server.getAddress().getPort(),
                new ListCache(cacheDir),
                SMALL);

        org.junit.jupiter.api.Assertions.assertThrows(SignInRequired.class, () -> signedOut.search("x"));
        assertEquals(List.of(), requests);
    }

    private RepoLister smallPages() {
        return new RepoLister(
                () -> Optional.of(TOKEN),
                () -> {},
                "http://127.0.0.1:" + server.getAddress().getPort(),
                new ListCache(cacheDir),
                SMALL);
    }

    @Test
    void aLargeOrganisationIsReadSideBySideAndShownAsItsPagesArrive() {
        userStatus = 200;
        bigRepos = 40;
        List<RepoListing.Partial> partials = new ArrayList<>();

        RepoListing listing = smallPages().list(new RepoScope.Owner("big"), partials::add);

        RepoListing.Listed listed = assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(40, listed.repos().size());
        assertEquals(new RepoRef("big", "repo-39"), listed.repos().getLast());
        assertEquals(true, listed.flags().get(new RepoRef("big", "repo-0")).fork());
        assertEquals(Optional.empty(), listed.notice());
        assertEquals(SMALL, partials.getFirst().repos().size(), "the first page shows alone, at once");
        assertEquals(true, partials.size() >= 2, "the next pages arrive in batches: " + partials.size());
    }

    @Test
    void aSecondListShowsTheSavedCopyFirstAndAnUnchangedPageCostsNothing() {
        userStatus = 200;
        bigRepos = 40;
        smallPages().list(new RepoScope.Owner("big"));
        requests.clear();
        List<RepoListing.Partial> partials = new ArrayList<>();

        RepoListing listing = smallPages().list(new RepoScope.Owner("big"), partials::add);

        assertEquals(40, partials.getFirst().repos().size(), "the saved copy shows before GitHub answers");
        assertEquals(
                true,
                partials.stream().allMatch(partial -> partial.repos().size() == 40),
                "the list never shrinks while GitHub confirms it");
        assertEquals(
                40, assertInstanceOf(RepoListing.Listed.class, listing).repos().size());
        assertEquals(14, unchanged.size(), "every page was asked with its ETag: " + unchanged);
        assertFalse(requests.contains("GET /orgs/big"), "the saved list says the owner is an organisation");
    }

    @Test
    void aFailedListKeepsTheSavedCopyAndSaysWhy() {
        userStatus = 200;
        bigRepos = 7;
        smallPages().list(new RepoScope.Owner("big"));
        bigFailing = true;

        RepoListing listing = smallPages().list(new RepoScope.Owner("big"));

        RepoListing.Listed listed = assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(7, listed.repos().size());
        String notice = listed.notice().orElseThrow();
        assertEquals(true, notice.startsWith("Saved copy from "), notice);
        assertEquals(true, notice.contains("Server Error"), notice);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private RepoLister lister(Optional<Token> token) {
        return new RepoLister(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort(), new ListCache(cacheDir));
    }

    private static String user() {
        return """
                {"login":"octocat","name":"The Octocat","id":1,"type":"User",
                 "created_at":"2011-01-25T18:44:36Z","url":"https://api.github.com/users/octocat"}""";
    }

    private static String repos() {
        return """
                [{"id":10,"name":"gh-luna","full_name":"octocat/gh-luna","private":true,"fork":false,
                  "archived":false,"owner":{"login":"octocat","id":1,"type":"User"},
                  "url":"https://api.github.com/repos/octocat/gh-luna"},
                 {"id":11,"name":"plugin-modernizer","full_name":"jenkins-infra/plugin-modernizer","private":false,
                  "fork":false,"archived":false,"owner":{"login":"jenkins-infra","id":2,"type":"Organization"},
                  "url":"https://api.github.com/repos/jenkins-infra/plugin-modernizer"}]""";
    }

    private static String org() {
        return """
                {"login":"jenkins-infra","id":2,"type":"Organization",
                 "url":"https://api.github.com/orgs/jenkins-infra"}""";
    }

    private static String orgRepos() {
        return """
                [{"id":11,"name":"plugin-modernizer","full_name":"jenkins-infra/plugin-modernizer","private":false,
                  "fork":false,"archived":false,"owner":{"login":"jenkins-infra","id":2,"type":"Organization"},
                  "url":"https://api.github.com/repos/jenkins-infra/plugin-modernizer"}]""";
    }

    @Test
    void everythingListsTheOwnerAndEveryRepositoryTheTokenReaches() {
        userStatus = 200;
        reposStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());

        assertInstanceOf(RepoListing.Listed.class, listing);
        RepoListing.Listed listed = (RepoListing.Listed) listing;
        assertEquals("octocat", listed.login());
        assertEquals("GH_TOKEN", listed.tokenSource());
        assertEquals(
                List.of(new RepoRef("octocat", "gh-luna"), new RepoRef("jenkins-infra", "plugin-modernizer")),
                listed.repos());
        assertEquals(new RepoFlags(false, false, true), listed.flags().get(new RepoRef("octocat", "gh-luna")));
        assertFalse(
                listed.flags().containsKey(new RepoRef("jenkins-infra", "plugin-modernizer")),
                "a public repository that is neither a fork nor archived has nothing to show");
    }

    @Test
    void theLocalScopeAsksGitHubForNothing() {
        RepoListing listing = lister(Optional.empty()).list(new RepoScope.Local());
        assertInstanceOf(RepoListing.Skipped.class, listing);
        assertEquals(List.of(), requests);
    }

    @Test
    void personalScopeAsksOnlyForRepositoriesOwnedByTheUser() {
        userStatus = 200;
        reposStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Personal());
        assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(
                List.of(new RepoRef("octocat", "gh-luna"), new RepoRef("jenkins-infra", "plugin-modernizer")),
                ((RepoListing.Listed) listing).repos());
        assertEquals(
                List.of("GET /user", "GET /user/repos"),
                requests.stream().sorted().toList());
    }

    @Test
    void starredScopeListsTheUsersStarsOfAnyOwner() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Starred());
        RepoListing.Listed listed = assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(List.of(new RepoRef("jenkins-infra", "plugin-modernizer")), listed.repos());
        assertEquals(
                List.of("GET /user", "GET /user/starred"),
                requests.stream().sorted().toList());
    }

    @Test
    void ownerScopeLoadsOnlyThatOrganisation() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Owner("jenkins-infra"));
        RepoListing.Listed listed = assertInstanceOf(RepoListing.Listed.class, listing);
        assertEquals(List.of(new RepoRef("jenkins-infra", "plugin-modernizer")), listed.repos());
        assertEquals(true, requests.contains("GET /orgs/jenkins-infra/repos"), requests.toString());
    }

    @Test
    void unknownOwnerIsReportedWithoutListingRepositories() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Owner("nobody"));
        RepoListing.Failed failed = assertInstanceOf(RepoListing.Failed.class, listing);
        assertEquals(true, failed.message().contains("nobody"), failed.message());
    }

    @Test
    void ownersListsTheOrganisationsTheUserBelongsTo() {
        userStatus = 200;
        RepoListing listing = lister(Optional.of(TOKEN)).owners();
        RepoListing.Owners owners = assertInstanceOf(RepoListing.Owners.class, listing);
        assertEquals("octocat", owners.login());
        assertEquals(List.of("Apache", "jenkins-infra", "zeta"), owners.organisations());
    }

    @Test
    void ownersReadEveryPageOfOrganisationsAndNeverEachOrganisation() {
        userStatus = 200;
        lister(Optional.of(TOKEN)).owners();
        synchronized (requests) {
            assertEquals(2, requests.stream().filter("GET /user/orgs"::equals).count(), requests.toString());
            assertFalse(requests.stream().anyMatch(request -> request.startsWith("GET /orgs/")), requests.toString());
        }
    }

    @Test
    void ownersWithARejectedTokenDropIt() {
        userStatus = 401;
        orgsStatus = 401;
        AtomicInteger dropped = new AtomicInteger();
        RepoLister lister = new RepoLister(
                () -> Optional.of(TOKEN),
                dropped::incrementAndGet,
                "http://127.0.0.1:" + server.getAddress().getPort(),
                new ListCache(cacheDir),
                RepoLister.PAGE_SIZE);
        assertEquals(new RepoListing.Rejected("GH_TOKEN"), lister.owners());
        assertTrue(dropped.get() > 0);
    }

    @Test
    void ownersThatGitHubCannotListSayWhy() {
        userStatus = 200;
        orgsStatus = 500;
        RepoListing.Failed failed = assertInstanceOf(
                RepoListing.Failed.class, lister(Optional.of(TOKEN)).owners());
        assertFalse(failed.message().contains("fake-test-token"), failed.message());
    }

    @Test
    void noTokenMeansNoRequest() {
        assertEquals(new RepoListing.NoToken(), lister(Optional.empty()).list(new RepoScope.Everything()));
        assertEquals(List.of(), requests);
    }

    @Test
    void rejectedTokenIsReportedWithItsSource() {
        userStatus = 401;
        reposStatus = 401;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());
        assertEquals(new RepoListing.Rejected("GH_TOKEN"), listing);
    }

    @Test
    void serverErrorIsFailedAndNeverShowsTheToken() {
        userStatus = 200;
        reposStatus = 500;
        RepoListing listing = lister(Optional.of(TOKEN)).list(new RepoScope.Everything());
        RepoListing.Failed failed = assertInstanceOf(RepoListing.Failed.class, listing);
        assertFalse(failed.message().contains("fake-test-token"), failed.message());
        assertEquals(true, failed.message().contains("500"), failed.message());
    }
}
