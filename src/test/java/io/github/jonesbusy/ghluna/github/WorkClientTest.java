package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the client against a local fake API: no network, no real token. */
class WorkClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final String PULLS = "/repos/octocat/gh-luna/pulls";

    @TempDir
    Path cacheDir;

    private HttpServer server;
    private ListCache cache;
    private final Map<String, String> bodies = new HashMap<>();
    private final Map<String, String> etags = new HashMap<>();
    private final List<String> queries = new CopyOnWriteArrayList<>();
    private final List<String> ifNoneMatch = new CopyOnWriteArrayList<>();
    private final List<String> asked = new CopyOnWriteArrayList<>();
    private final Set<String> failing = new HashSet<>();

    /** The answer to a query for review decisions, or a server error while it is null. */
    private String reviewAnswer;

    /** The queries for review decisions the client sent, as JSON. */
    private final List<String> reviewQueries = new CopyOnWriteArrayList<>();

    /** Set to hold the review decisions back until it opens. */
    private volatile CountDownLatch reviewGate;

    /** Opens when the first query for review decisions arrives. */
    private final CountDownLatch reviewAsked = new CountDownLatch(1);

    /** When set, only the query for review decisions that asks this pull request waits for the gate. */
    private volatile String gated = "";

    private void awaitGate(String request) {
        if (reviewGate != null && request.contains(gated)) {
            try {
                reviewGate.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @BeforeEach
    void startServer() throws IOException {
        cache = new ListCache(cacheDir);
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        // One request at a time by default: a query held at the gate would hold every other
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/", exchange -> {
            String query = exchange.getRequestURI().getQuery();
            // A later page has its own body and ETag, under the path and its page
            Matcher page = Pattern.compile("(?:^|&)page=(\\d+)").matcher(query == null ? "" : query);
            String path = exchange.getRequestURI().getPath() + (page.find() ? "&page=" + page.group(1) : "");
            if (query != null && path.startsWith("/search/")) {
                queries.add(query);
            }
            asked.add(path + (query == null ? "" : "?" + query));
            if (path.equals("/graphql")) {
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (request.contains("reviewDecision")) {
                    reviewQueries.add(request);
                    reviewAsked.countDown();
                    awaitGate(request);
                    if (reviewAnswer == null) {
                        respond(exchange, 502, "{\"message\":\"Server Error\"}");
                    } else {
                        respond(exchange, 200, reviewAnswer);
                    }
                    return;
                }
            }
            String sent = exchange.getRequestHeaders().getFirst("If-None-Match");
            if (sent != null) {
                ifNoneMatch.add(sent);
            }
            if (failing.contains(path)) {
                respond(exchange, 502, "{\"message\":\"Server Error\"}");
                return;
            }
            if (searchSpent && path.startsWith("/search/")) {
                exchange.getResponseHeaders().add("X-RateLimit-Remaining", "0");
                exchange.getResponseHeaders().add("X-RateLimit-Reset", String.valueOf(SEARCH_RESET.getEpochSecond()));
                respond(exchange, 403, "{\"message\":\"API rate limit exceeded\"}");
                return;
            }
            if (unsearchable && path.startsWith("/search/")) {
                respond(exchange, 422, "{\"message\":\"Validation Failed\"}");
                return;
            }
            if (!bodies.containsKey(path)) {
                respond(exchange, 404, "{\"message\":\"Not Found\"}");
                return;
            }
            String etag = etags.get(path);
            if (etag != null) {
                exchange.getResponseHeaders().add("ETag", etag);
            }
            link(exchange.getRequestURI().getPath(), query)
                    .ifPresent(link -> exchange.getResponseHeaders().add("Link", link));
            if (etag != null && etag.equals(sent)) {
                exchange.sendResponseHeaders(304, -1);
                exchange.close();
                return;
            }
            respond(exchange, 200, bodies.get(path));
        });
        server.start();
        bodies.put("/repos/octocat/gh-luna", repoJson());
    }

    /**
     * The {@code Link} header GitHub sends with a page of a list of several: the next page and the last one, or for a
     * list too large to count ({@link #uncounted}), the next page only.
     */
    private Optional<String> link(String base, String query) {
        if (query == null || !query.contains("per_page=")) {
            return Optional.empty();
        }
        Matcher asked = Pattern.compile("(?:^|&)page=(\\d+)").matcher(query);
        int page = asked.find() ? Integer.parseInt(asked.group(1)) : 1;
        int last = 1;
        while (bodies.containsKey(base + "&page=" + (last + 1))) {
            last++;
        }
        if (page >= last) {
            return Optional.empty();
        }
        String address = "<http://127.0.0.1" + base + "?" + query.replaceAll("&page=\\d+", "") + "&page=";
        return Optional.of(address + (page + 1) + ">; rel=\"next\""
                + (uncounted ? "" : ", " + address + last + ">; rel=\"last\""));
    }

    /** Whether the searches name an account GitHub does not have. */
    private volatile boolean unsearchable;

    /** Whether lists leave out their last page, as GitHub does for a very large one. */
    private boolean uncounted;

    /** Whether the search rate limit is spent: a search answers 403 until {@link #SEARCH_RESET}. */
    private boolean searchSpent;

    private static final Instant SEARCH_RESET = Instant.parse("2026-12-20T10:15:30Z");

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private WorkClient client(Optional<Token> token) {
        return new WorkClient(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort(), cache);
    }

    /** Every report of one pull request list, in the order the client gave them. */
    private static List<WorkClient.Listed> pulls(WorkClient client) throws IOException {
        List<WorkClient.Listed> reports = new ArrayList<>();
        client.pullRequests(GH_LUNA, false, true, reports::add);
        return reports;
    }

    private static WorkClient.Listed last(List<WorkClient.Listed> reports) {
        return reports.get(reports.size() - 1);
    }

    private static String repoJson() {
        return """
                {"id":1,"name":"gh-luna","full_name":"octocat/gh-luna","private":false,"fork":false,
                 "owner":{"login":"octocat","id":1,"type":"User"},
                 "url":"https://api.github.com/repos/octocat/gh-luna","default_branch":"main"}""";
    }

    private static String pullJson(int number, String title, boolean draft, String mergedAt) {
        return """
                {"id":%1$d,"number":%1$d,"title":"%2$s","state":"%3$s","draft":%4$b,
                 "html_url":"https://github.com/octocat/gh-luna/pull/%1$d",
                 "repository_url":"https://api.github.com/repos/octocat/gh-luna",
                 "pull_request":{"url":"https://api.github.com/repos/octocat/gh-luna/pulls/%1$d"},
                 "url":"https://api.github.com/repos/octocat/gh-luna/pulls/%1$d",
                 "user":{"login":"octocat","id":1,"type":"User"},
                 "labels":[{"id":5,"name":"docs"}],
                 "assignees":[{"login":"alice"},{"login":"bob"}],
                 "head":{"ref":"feat/%1$d","sha":"abc","label":"octocat:feat/%1$d"},
                 "base":{"ref":"main","sha":"def"},
                 "created_at":"2026-11-30T10:00:00Z",
                 "updated_at":"2026-12-12T10:00:00Z","merged_at":%5$s}""".formatted(
                        number,
                        title,
                        mergedAt == null ? "open" : "closed",
                        draft,
                        mergedAt == null ? "null" : "\"" + mergedAt + "\"");
    }

    private static String issueJson(int number, String title, boolean pullRequest) {
        String marker = pullRequest
                ? ",\"pull_request\":{\"url\":\"https://api.github.com/repos/octocat/gh-luna/pulls/" + number + "\"}"
                : "";
        String kind = pullRequest ? "pull" : "issues";
        return """
                {"id":%1$d,"number":%1$d,"title":"%2$s","state":"open",
                 "html_url":"https://github.com/octocat/gh-luna/%3$s/%1$d",
                 "repository_url":"https://api.github.com/repos/octocat/gh-luna",
                 "user":{"login":"jdoe","id":2,"type":"User"},
                 "labels":[],"updated_at":"2026-12-11T08:00:00Z"%4$s}""".formatted(number, title, kind, marker);
    }

    @Test
    void pullRequestsKeepTheirFactsInGitHubsOrder() throws IOException {
        bodies.put(
                PULLS,
                "[" + pullJson(42, "Add repository picker", true, null) + ","
                        + pullJson(39, "Document prek hooks", false, "2026-12-10T09:00:00Z") + "]");

        List<WorkItem> items = last(pulls(client(Optional.of(TOKEN)))).items();

        assertEquals(2, items.size());
        WorkItem draft = items.get(0);
        assertEquals(WorkItem.Kind.PULL_REQUEST, draft.kind());
        assertEquals(42, draft.number());
        assertEquals("Add repository picker", draft.title());
        assertEquals("octocat", draft.author());
        assertEquals(WorkItem.State.OPEN, draft.state());
        assertTrue(draft.draft());
        assertEquals(Optional.of("feat/42"), draft.branch());
        assertEquals(List.of("docs"), draft.labels());
        assertEquals(List.of("alice", "bob"), draft.assignees());
        assertEquals("https://github.com/octocat/gh-luna/pull/42", draft.url());
        assertEquals(GH_LUNA, draft.repo());
        assertEquals(Instant.parse("2026-11-30T10:00:00Z"), draft.createdAt());
        assertEquals(WorkItem.State.MERGED, items.get(1).state());
    }

    @Test
    void aPullRequestSaysWhetherItsBranchIsInAFork() throws IOException {
        String base = "\"base\":{\"repo\":{\"full_name\":\"octocat/gh-luna\"},";
        bodies.put(
                PULLS,
                "[" + headIn(42, "{\"full_name\":\"Octocat/gh-luna\"}", base) + ","
                        + headIn(41, "{\"full_name\":\"jdoe/gh-luna\"}", base) + "," + headIn(40, "null", base) + "]");

        List<WorkItem> items = last(pulls(client(Optional.of(TOKEN)))).items();

        assertEquals(
                List.of(false, true, true), items.stream().map(WorkItem::fork).toList());
    }

    private static String headIn(int number, String repo, String base) {
        return pullJson(number, "Topic", false, null)
                .replace("\"head\":{", "\"head\":{\"repo\":" + repo + ",")
                .replace("\"base\":{", base);
    }

    /** {@code count} open issues from {@code first} down, as one JSON array. */
    private static String issuePage(int first, int count) {
        List<String> issues = new ArrayList<>();
        for (int number = first; number > first - count; number--) {
            issues.add(issueJson(number, "Issue " + number, false));
        }
        return "[" + String.join(",", issues) + "]";
    }

    @Test
    void everyPageOfTheIssuesIsRead() throws IOException {
        String issues = "/repos/octocat/gh-luna/issues";
        bodies.put(issues, issuePage(173, WorkClient.PER_PAGE));
        bodies.put(issues + "&page=2", issuePage(73, 73));

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);

        assertEquals(173, last(reports).items().size());
        assertFalse(last(reports).more(), "the second page was not full: GitHub has no more");
        assertFalse(last(reports).reading());
        assertEquals(2, reports.size(), "the first page shows at once, then the list with every page");
        assertEquals(100, reports.get(0).items().size());
        assertTrue(reports.get(0).reading(), "more of the list is on its way");
        List<String> asks =
                asked.stream().filter(path -> path.startsWith(issues)).toList();
        assertEquals(2, asks.size(), asks.toString());
        assertTrue(asks.get(0).contains("per_page=" + WorkClient.PER_PAGE), asks.get(0));
        assertTrue(asks.get(1).contains("page=2"), asks.get(1));
    }

    @Test
    void pullRequestsOnTheIssuePagesDoNotStopTheReading() throws IOException {
        String issues = "/repos/octocat/gh-luna/issues";
        List<String> first = new ArrayList<>();
        for (int number = 200; number > 200 - WorkClient.PER_PAGE; number--) {
            first.add(issueJson(number, "Item " + number, number % 2 == 0));
        }
        bodies.put(issues, "[" + String.join(",", first) + "]");
        bodies.put(issues + "&page=2", issuePage(100, 10));

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);

        assertEquals(WorkClient.PER_PAGE / 2 + 10, last(reports).items().size());
    }

    @Test
    void theListSaysWhenGitHubHasMoreThanItReads() throws IOException {
        for (int page = 1; page <= WorkClient.FIRST_PAGES + 1; page++) {
            bodies.put(
                    PULLS + (page == 1 ? "" : "&page=" + page),
                    issuePage(10_000 - (page - 1) * WorkClient.PER_PAGE, WorkClient.PER_PAGE));
        }

        WorkClient.Listed listed = last(pulls(client(Optional.of(TOKEN))));

        assertEquals(
                WorkClient.FIRST_PAGES * WorkClient.PER_PAGE, listed.items().size());
        assertTrue(listed.more());
        assertFalse(
                asked.stream().anyMatch(path -> path.endsWith("page=" + (WorkClient.FIRST_PAGES + 1))),
                "no page past the last one allowed is asked");
    }

    @Test
    void anItemThatMovedBetweenPagesIsListedOnce() throws IOException {
        String issues = "/repos/octocat/gh-luna/issues";
        bodies.put(issues, issuePage(200, WorkClient.PER_PAGE));
        // #101 was updated while the pages were read: it shows at the end of the first page and again on the second
        bodies.put(issues + "&page=2", issuePage(101, 5));

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);

        List<Integer> numbers =
                last(reports).items().stream().map(WorkItem::number).toList();
        assertEquals(104, numbers.size());
        assertEquals(numbers.size(), numbers.stream().distinct().count());
    }

    @Test
    void aSavedListOfSeveralPagesShowsFirstAndEachPageSendsItsETag() throws IOException {
        String issues = "/repos/octocat/gh-luna/issues";
        bodies.put(issues, issuePage(150, WorkClient.PER_PAGE));
        etags.put(issues, "W/\"p1\"");
        bodies.put(issues + "&page=2", issuePage(50, 50));
        etags.put(issues + "&page=2", "W/\"p2\"");
        WorkClient client = client(Optional.of(TOKEN));
        client.issues(GH_LUNA, false, true, listed -> {});

        List<WorkClient.Listed> reports = new ArrayList<>();
        client.issues(GH_LUNA, false, true, reports::add);

        assertEquals(150, reports.get(0).items().size());
        assertTrue(reports.get(0).savedAt().isPresent(), "the saved pages come first");
        assertEquals(150, last(reports).items().size());
        assertEquals(List.of("W/\"p1\"", "W/\"p2\""), ifNoneMatch);
    }

    private static final String REVIEWS = """
            {"data":{"r0":{"p42":{"reviewDecision":"APPROVED"},"p43":{"reviewDecision":null},
             "p44":{"reviewDecision":"REVIEW_REQUIRED"},"p45":null}},
             "errors":[{"type":"NOT_FOUND","message":"Could not resolve to a PullRequest with the number of 45."}]}""";

    private static ReviewDecision review(WorkClient.Listed listed, int number) {
        return listed.items().stream()
                .filter(item -> item.number() == number)
                .findFirst()
                .orElseThrow()
                .review();
    }

    @Test
    void theOpenPullRequestsCarryTheirReviewDecisionReadInOneQuery() throws IOException {
        bodies.put(
                PULLS,
                "[" + pullJson(42, "Add repository picker", false, null) + ","
                        + pullJson(43, "Fix the header", false, null) + ","
                        + pullJson(44, "Draft idea", true, null) + ","
                        + pullJson(45, "Gone", false, null) + ","
                        + pullJson(39, "Document prek hooks", false, "2026-12-10T09:00:00Z") + "]");
        reviewAnswer = REVIEWS;

        WorkClient.Listed listed = last(pulls(client(Optional.of(TOKEN))));

        assertEquals(ReviewDecision.APPROVED, review(listed, 42));
        assertEquals(ReviewDecision.NONE, review(listed, 43));
        assertEquals(ReviewDecision.REQUIRED, review(listed, 44));
        assertEquals(ReviewDecision.UNKNOWN, review(listed, 45), "GitHub could not find it: nothing to show");
        assertEquals(ReviewDecision.UNKNOWN, review(listed, 39), "a merged pull request is not asked");
        assertEquals(1, reviewQueries.size());
        String query = reviewQueries.getFirst();
        assertTrue(query.contains("p42: pullRequest(number: 42)"), query);
        assertFalse(query.contains("p39"), query);
        // The owner and the name travel as variables, never inside the query's text
        assertTrue(query.contains("\"o0\":\"octocat\"") && query.contains("\"n0\":\"gh-luna\""), query);
    }

    @Test
    void aRefreshKeepsTheDecisionsWhileGitHubCannotGiveThemAgain() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = REVIEWS;
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);
        reviewAnswer = null;

        List<WorkClient.Listed> reports = pulls(client);

        assertEquals(2, reviewQueries.size());
        reports.forEach(report -> assertEquals(ReviewDecision.APPROVED, review(report, 42)));
    }

    @Test
    void aFailedReadOfTheDecisionsStillShowsTheList() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");

        WorkClient.Listed listed = last(pulls(client(Optional.of(TOKEN))));

        assertEquals(1, reviewQueries.size());
        assertEquals(ReviewDecision.UNKNOWN, review(listed, 42));
    }

    @Test
    void theIssuesListAsksNoDecision() throws IOException {
        bodies.put("/repos/octocat/gh-luna/issues", issuePage(3, 3));
        reviewAnswer = REVIEWS;

        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, listed -> {});

        assertTrue(reviewQueries.isEmpty());
    }

    private static final String CHECKED = """
            {"data":{"r0":{
              "p42":{"reviewDecision":"APPROVED","statusCheckRollup":{"state":"FAILURE","contexts":{"totalCount":4,
                "checkRunCountsByState":[{"state":"SUCCESS","count":2},{"state":"FAILURE","count":1}],
                "statusContextCountsByState":[{"state":"SUCCESS","count":1}]}}},
              "p43":{"reviewDecision":null,"statusCheckRollup":null},"p44":null}}}""";

    private static final CheckRollup FAILED = new CheckRollup(CheckRollup.State.FAILURE, 3, 4);

    private static WorkItem item(WorkClient.Listed listed, int number) {
        return listed.items().stream()
                .filter(item -> item.number() == number)
                .findFirst()
                .orElseThrow();
    }

    private static Optional<CheckRollup> checks(WorkClient.Listed listed, int number) {
        return listed.items().stream()
                .filter(item -> item.number() == number)
                .findFirst()
                .orElseThrow()
                .checks();
    }

    @Test
    void theChecksComeInTheQueryOfTheReviewDecisions() throws IOException {
        bodies.put(
                PULLS,
                "[" + pullJson(42, "Add repository picker", false, null) + ","
                        + pullJson(43, "Fix the header", false, null) + ","
                        + pullJson(44, "Gone", false, null) + ","
                        + pullJson(39, "Document prek hooks", false, "2026-12-10T09:00:00Z") + "]");
        reviewAnswer = CHECKED;

        WorkClient.Listed listed = last(pulls(client(Optional.of(TOKEN))));

        assertEquals(1, reviewQueries.size(), "one query for the reviews and the checks of the page");
        assertTrue(reviewQueries.getFirst().contains("statusCheckRollup"), reviewQueries.getFirst());
        assertEquals(1, asked.stream().filter(path -> path.startsWith(PULLS)).count(), "no request per pull request");
        assertEquals(Optional.of(FAILED), checks(listed, 42));
        assertEquals(ReviewDecision.APPROVED, review(listed, 42));
        assertEquals(Optional.of(CheckRollup.NONE), checks(listed, 43), "read, and it has none");
        assertEquals(Optional.empty(), checks(listed, 44), "GitHub could not find it: nothing is known");
        assertEquals(Optional.empty(), checks(listed, 39), "a merged pull request is not asked");
    }

    @Test
    void aStackedPullRequestKnowsItsPlaceFromTheListItself() throws IOException {
        String stacked = pullJson(42, "Add repository picker", false, null)
                .replace(
                        "\"merged_at\":null",
                        "\"merged_at\":null,"
                                + "\"stack\":{\"base\":{\"ref\":\"main\"},\"id\":1,\"number\":7,\"position\":3,\"size\":5}");
        bodies.put(PULLS, "[" + stacked + "," + pullJson(43, "Fix the header", false, null) + "]");

        WorkClient.Listed listed = last(pulls(client(Optional.of(TOKEN))));

        assertEquals(
                Optional.of(new StackPlace(7, 3, 5, "main")), item(listed, 42).stack());
        assertEquals(Optional.empty(), item(listed, 43).stack());
        assertEquals(1, asked.stream().filter(path -> path.startsWith(PULLS)).count(), "no request per pull request");
    }

    @Test
    void aSearchedPullRequestTakesItsPlaceFromTheQueryOfTheReviewDecisions() {
        searchFinds(pullJson(42, "Add repository picker", false, null), pullJson(43, "Fix the header", false, null));
        reviewAnswer = """
                {"data":{"r0":{
                  "p42":{"reviewDecision":"APPROVED","stack":{"number":7,"size":5,"baseRefName":"main"},
                         "stackEntry":{"position":2}},
                  "p43":{"reviewDecision":null,"stack":null,"stackEntry":null}}}}""";

        DashboardReports reports = dashboard(client(Optional.of(TOKEN)), true);

        assertTrue(reviewQueries.getFirst().contains("stackEntry"), reviewQueries.getFirst());
        Map<Integer, Optional<StackPlace>> places = new HashMap<>();
        reports.decided.getFirst().forEach(pull -> places.put(pull.number(), pull.stack()));
        assertEquals(Optional.of(new StackPlace(7, 2, 5, "main")), places.get(42));
        assertEquals(Optional.empty(), places.get(43));
    }

    @Test
    void theFirstRowsShowTheirChecksWhileThoseOfLaterPagesAreRead() throws Exception {
        for (int page = 1; page <= 2; page++) {
            List<String> rows = new ArrayList<>();
            for (int number = 0; number < SMALL; number++) {
                rows.add(pullJson(page == 1 ? 42 + number : 142 + number, "Change", false, null));
            }
            bodies.put(page == 1 ? PULLS : PULLS + "&page=2", "[" + String.join(",", rows) + "]");
        }
        reviewAnswer = CHECKED;
        gated = "p142:";
        reviewGate = new CountDownLatch(1);
        CountDownLatch checked = new CountDownLatch(1);
        WorkClient client = smallPages();

        Thread load = Thread.ofVirtual().start(() -> {
            try {
                client.pullRequests(GH_LUNA, false, true, listed -> {
                    if (checks(listed, 42).equals(Optional.of(FAILED))) {
                        checked.countDown();
                    }
                });
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
        try {
            assertTrue(checked.await(5, TimeUnit.SECONDS), "the first page waits for no other");
        } finally {
            reviewGate.countDown();
        }
        load.join();
    }

    @Test
    void aRefreshKeepsTheChecksUntilGitHubGivesNewOnes() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = CHECKED;
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);

        reviewAnswer = null;
        pulls(client).forEach(report -> assertEquals(Optional.of(FAILED), checks(report, 42)));

        // A new commit without checks yet clears the mark of the one before it
        reviewAnswer = REVIEWS;
        assertEquals(Optional.of(CheckRollup.NONE), checks(last(pulls(client)), 42));
    }

    @Test
    void theNextLaunchShowsTheSavedChecksWithTheSavedRows() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = CHECKED;
        pulls(client(Optional.of(TOKEN)));
        reviewAnswer = null;

        WorkClient.Listed first = pulls(client(Optional.of(TOKEN))).getFirst();

        assertTrue(first.savedAt().isPresent());
        assertEquals(Optional.of(FAILED), checks(first, 42));
        assertEquals(ReviewDecision.APPROVED, review(first, 42));
    }

    @Test
    void theDecisionsAnEarlierVersionSavedAreReadWithoutChecks() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        client(Optional.of(TOKEN)).pullRequests(GH_LUNA, false, true, listed -> {});
        String list = asked.stream()
                .filter(path -> path.startsWith(PULLS))
                .findFirst()
                .orElseThrow();
        cache.write(
                TOKEN,
                "/graphql#reviewDecisions" + list,
                new ListCache.Entry(
                        Optional.empty(),
                        Instant.parse("2026-12-12T10:00:00Z"),
                        GitHubHttp.JSON.readTree("{\"octocat/gh-luna\":{\"42\":\"APPROVED\"}}")));

        WorkClient.Listed first = pulls(client(Optional.of(TOKEN))).getFirst();

        assertEquals(ReviewDecision.APPROVED, review(first, 42));
        assertEquals(Optional.empty(), checks(first, 42));
    }

    @Test
    void theFirstDashboardAndMorePagesCarryTheChecks() throws IOException {
        searchFinds(pullJson(42, "Add repository picker", false, null), issueJson(7, "A problem", false));
        bodies.put(PULLS + "&page=2", "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = CHECKED;

        DashboardReports reports = dashboard(client(Optional.of(TOKEN)), false);

        assertEquals(1, reviewQueries.size(), "one query for the four searches");
        assertEquals(Optional.of(FAILED), reports.decided.getFirst().getFirst().checks());
        assertEquals(Optional.of(FAILED), checks(client(Optional.of(TOKEN)).morePages(GH_LUNA, true, false, 1), 42));
    }

    /** What the dashboard reported, in order: the rows of each search, then the decisions. */
    private static final class DashboardReports implements WorkClient.DashboardReporter {

        private final List<WorkClient.Listed> rows = Collections.synchronizedList(new ArrayList<>());
        private final List<WorkClient.Query> failed = Collections.synchronizedList(new ArrayList<>());
        private final List<Exception> failures = Collections.synchronizedList(new ArrayList<>());
        private final List<List<WorkItem>> decided = new ArrayList<>();

        @Override
        public void listed(WorkClient.Query query, WorkClient.Listed listed) {
            assertTrue(decided.isEmpty(), "the decisions come last");
            rows.add(listed);
        }

        @Override
        public void failed(WorkClient.Query query, Exception failure) {
            failed.add(query);
            failures.add(failure);
        }

        @Override
        public void decided(List<WorkItem> pulls) {
            decided.add(pulls);
        }

        private Map<Integer, ReviewDecision> decisions() {
            assertEquals(1, decided.size());
            Map<Integer, ReviewDecision> decisions = new HashMap<>();
            decided.getFirst().forEach(pull -> decisions.put(pull.number(), pull.review()));
            assertEquals(decided.getFirst().size(), decisions.size(), "each pull request once");
            return decisions;
        }
    }

    private static DashboardReports dashboard(WorkClient client, boolean refresh) {
        DashboardReports reports = new DashboardReports();
        client.dashboard(Optional.empty(), refresh, reports);
        return reports;
    }

    private void searchFinds(String... items) {
        bodies.put(
                "/search/issues",
                "{\"total_count\":" + items.length + ",\"incomplete_results\":false,\"items\":["
                        + String.join(",", items) + "]}");
    }

    @Test
    void theFirstDashboardOfALaunchReadsTheDecisionsOfItsReusedSearches() throws IOException {
        searchFinds(pullJson(42, "Add repository picker", false, null), issueJson(7, "A problem", false));
        for (WorkClient.Query query : WorkClient.Query.values()) {
            client(Optional.of(TOKEN)).search(query, true, listed -> {});
        }
        queries.clear();
        reviewAnswer = REVIEWS;

        DashboardReports reports = dashboard(client(Optional.of(TOKEN)), false);

        assertTrue(queries.isEmpty(), "the searches are recent: none is asked again");
        assertEquals(4, reports.rows.size());
        assertEquals(Map.of(42, ReviewDecision.APPROVED), reports.decisions());
        assertEquals(1, reviewQueries.size(), "one query for the four searches");
        assertEquals(2, reviewQueries.getFirst().split("p42:", -1).length, "each pull request is asked once");
    }

    @Test
    void theDashboardShowsItsRowsWhileTheDecisionsAreRead() throws Exception {
        searchFinds(pullJson(42, "Add repository picker", false, null));
        reviewAnswer = REVIEWS;
        reviewGate = new CountDownLatch(1);
        DashboardReports reports = new DashboardReports();
        WorkClient client = client(Optional.of(TOKEN));

        Thread load = Thread.ofVirtual().start(() -> client.dashboard(Optional.empty(), true, reports));
        try {
            assertTrue(reviewAsked.await(10, TimeUnit.SECONDS));
            assertEquals(4, reports.rows.size(), "the rows do not wait for the decisions");
            reports.rows.forEach(rows -> assertEquals(ReviewDecision.UNKNOWN, review(rows, 42)));
            assertTrue(reports.decided.isEmpty());
        } finally {
            reviewGate.countDown();
        }
        load.join();

        assertEquals(4, reports.rows.size(), "the rows are not reported again");
        assertEquals(Map.of(42, ReviewDecision.APPROVED), reports.decisions());
    }

    @Test
    void theNextLaunchShowsTheSavedDecisionsUntilGitHubGivesNewOnes() throws IOException {
        searchFinds(pullJson(42, "Add repository picker", false, null));
        reviewAnswer = REVIEWS;
        dashboard(client(Optional.of(TOKEN)), false);
        reviewAnswer = REVIEWS.replace("APPROVED", "CHANGES_REQUESTED");

        DashboardReports reports = dashboard(client(Optional.of(TOKEN)), false);

        reports.rows.forEach(rows -> assertEquals(ReviewDecision.APPROVED, review(rows, 42)));
        assertEquals(Map.of(42, ReviewDecision.CHANGES_REQUESTED), reports.decisions());

        reviewAnswer = null;
        DashboardReports offline = dashboard(client(Optional.of(TOKEN)), false);
        assertEquals(Map.of(42, ReviewDecision.CHANGES_REQUESTED), offline.decisions(), "the newest saved one stays");
    }

    @Test
    void savedDecisionsNeverReplaceNewerOnes() throws IOException {
        searchFinds(pullJson(42, "Add repository picker", false, null));
        reviewAnswer = REVIEWS.replace("APPROVED", "CHANGES_REQUESTED");
        dashboard(client(Optional.of(TOKEN)), false);
        // The repository's list reads a newer decision, and the dashboard's saved one is now the older
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = REVIEWS;
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);
        reviewAnswer = null;

        DashboardReports reports = dashboard(client, false);

        reports.rows.forEach(rows -> assertEquals(ReviewDecision.APPROVED, review(rows, 42)));
        assertEquals(Map.of(42, ReviewDecision.APPROVED), reports.decisions());
    }

    @Test
    void aSavedPullRequestListCarriesItsSavedDecisions() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = REVIEWS;
        pulls(client(Optional.of(TOKEN)));

        List<WorkClient.Listed> reports = pulls(client(Optional.of(TOKEN)));

        assertTrue(reports.getFirst().savedAt().isPresent());
        assertEquals(ReviewDecision.APPROVED, review(reports.getFirst(), 42));
    }

    @Test
    void aDashboardOfIssuesAsksNoDecisionAndOneWithoutATokenAsksNothing() {
        searchFinds(issueJson(7, "A problem", false));
        reviewAnswer = REVIEWS;

        assertTrue(dashboard(client(Optional.of(TOKEN)), true).decided.isEmpty());
        assertTrue(reviewQueries.isEmpty());

        asked.clear();
        assertEquals(4, dashboard(client(Optional.empty()), true).failed.size());
        assertTrue(asked.isEmpty());
    }

    @Test
    void morePagesCarryTheirDecisions() throws IOException {
        bodies.put(PULLS, "[" + pullJson(43, "Fix the header", false, null) + "]");
        bodies.put(PULLS + "&page=2", "[" + pullJson(42, "Add repository picker", false, null) + "]");
        reviewAnswer = REVIEWS;

        WorkClient.Listed more = client(Optional.of(TOKEN)).morePages(GH_LUNA, true, false, 1);

        assertEquals(ReviewDecision.APPROVED, review(more, 42));
    }

    @Test
    void aSearchSaysWhenGitHubFoundMoreThanItsPage() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":45,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");
        List<WorkClient.Listed> reports = new ArrayList<>();

        client(Optional.of(TOKEN)).search(WorkClient.Query.MINE, true, reports::add);

        assertTrue(last(reports).more());
    }

    @Test
    void closedPullRequestsAreListedOnlyWhenAsked() throws IOException {
        bodies.put(PULLS, "[" + pullJson(39, "Document prek hooks", false, "2026-12-10T09:00:00Z") + "]");
        WorkClient client = client(Optional.of(TOKEN));
        client.pullRequests(GH_LUNA, false, true, listed -> {});
        client.pullRequests(GH_LUNA, true, true, listed -> {});
        List<String> pulls =
                asked.stream().filter(path -> path.startsWith(PULLS)).toList();
        assertEquals(2, pulls.size(), asked.toString());
        assertTrue(pulls.get(0).contains("state=open"), pulls.get(0));
        assertTrue(pulls.get(1).contains("state=all"), pulls.get(1));
    }

    /** A client whose pages hold {@link #SMALL} items, so a test reads many of them. */
    private WorkClient smallPages() {
        return new WorkClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort(),
                cache,
                SMALL);
    }

    private static final int SMALL = 10;

    /** {@code pages} full pages of issues, the newest first, numbered down from {@code pages * SMALL}. */
    private void issuePages(int pages) {
        String issues = "/repos/octocat/gh-luna/issues";
        for (int page = 1; page <= pages; page++) {
            bodies.put(page == 1 ? issues : issues + "&page=" + page, issuePage((pages - page + 1) * SMALL, SMALL));
        }
    }

    @Test
    void aLargeListGrowsAsItsPagesArriveAndStopsAtItsFirstPages() throws IOException {
        issuePages(40);

        List<WorkClient.Listed> reports = new ArrayList<>();
        smallPages().issues(GH_LUNA, false, true, reports::add);

        List<Integer> sizes =
                reports.stream().map(listed -> listed.items().size()).toList();
        assertEquals(SMALL, sizes.getFirst(), "the first page shows alone, at once");
        for (int index = 1; index < sizes.size(); index++) {
            assertTrue(sizes.get(index) >= sizes.get(index - 1), "the list never shrinks: " + sizes);
        }
        assertTrue(sizes.size() > 2, "the pages after the first arrive in batches: " + sizes);
        WorkClient.Listed listed = last(reports);
        assertEquals(WorkClient.FIRST_PAGES * SMALL, listed.items().size());
        assertEquals(WorkClient.FIRST_PAGES, listed.pages());
        assertTrue(listed.more(), "GitHub has older issues");
        assertFalse(listed.reading());
        assertFalse(
                asked.stream().anyMatch(path -> path.contains("&page=" + (WorkClient.FIRST_PAGES + 1) + "?")),
                "no page past the first ones is asked: " + asked);
    }

    @Test
    void theNextPagesHoldOnlyTheOlderItems() throws IOException {
        issuePages(40);

        WorkClient.Listed more = smallPages().morePages(GH_LUNA, false, false, WorkClient.FIRST_PAGES);

        assertEquals(WorkClient.MORE_PAGES * SMALL, more.items().size());
        assertEquals(
                (40 - WorkClient.FIRST_PAGES) * SMALL, more.items().getFirst().number());
        assertEquals(WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES, more.pages());
        assertTrue(more.more());
    }

    @Test
    void olderPagesReadAgainSendTheirETagAndCostNothingWhenUnchanged() throws IOException {
        issuePages(40);
        String issues = "/repos/octocat/gh-luna/issues";
        for (int page = WorkClient.FIRST_PAGES + 1; page <= WorkClient.FIRST_PAGES + WorkClient.MORE_PAGES; page++) {
            etags.put(issues + "&page=" + page, "\"older-" + page + "\"");
        }
        smallPages().morePages(GH_LUNA, false, false, WorkClient.FIRST_PAGES);
        ifNoneMatch.clear();

        WorkClient.Listed again = smallPages().morePages(GH_LUNA, false, false, WorkClient.FIRST_PAGES);

        assertEquals(WorkClient.MORE_PAGES * SMALL, again.items().size(), "a 304 answers with the saved page");
        assertEquals(
                WorkClient.MORE_PAGES, ifNoneMatch.size(), "each saved page is asked with its ETag: " + ifNoneMatch);
    }

    @Test
    void theNextPagesStopAtTheEndOfTheList() throws IOException {
        issuePages(12);
        bodies.put("/repos/octocat/gh-luna/issues&page=13", issuePage(1003, 3));

        WorkClient.Listed more = smallPages().morePages(GH_LUNA, false, false, WorkClient.FIRST_PAGES);

        assertEquals(2 * SMALL + 3, more.items().size());
        assertEquals(13, more.pages());
        assertFalse(more.more(), "the last page was not full");
    }

    @Test
    void aListTooLargeToCountIsStillReadToItsFirstPages() throws IOException {
        // GitHub names only the next page of a very large list, never the last
        uncounted = true;
        issuePages(15);

        List<WorkClient.Listed> reports = new ArrayList<>();
        smallPages().issues(GH_LUNA, true, true, reports::add);

        assertEquals(WorkClient.FIRST_PAGES * SMALL, last(reports).items().size());
        assertTrue(last(reports).more());
    }

    @Test
    void aSavedListDoesNotShrinkWhileGitHubIsAskedAgain() throws IOException {
        issuePages(WorkClient.FIRST_PAGES);
        WorkClient client = smallPages();
        client.issues(GH_LUNA, false, true, listed -> {});

        List<WorkClient.Listed> reports = new ArrayList<>();
        client.issues(GH_LUNA, false, true, reports::add);

        assertTrue(reports.getFirst().savedAt().isPresent(), "the saved copy comes first");
        for (WorkClient.Listed listed : reports) {
            assertEquals(WorkClient.FIRST_PAGES * SMALL, listed.items().size(), "the saved pages fill the end");
        }
    }

    @Test
    void aRefreshReadsAsManyPagesAsTheListHolds() throws IOException {
        issuePages(30);

        List<WorkClient.Listed> reports = new ArrayList<>();
        smallPages().issues(GH_LUNA, false, 17, true, reports::add);

        assertEquals(17 * SMALL, last(reports).items().size());
        assertEquals(17, last(reports).pages());
    }

    @Test
    void aFailurePartwayKeepsThePagesRead() throws IOException {
        issuePages(5);
        // The fourth page cannot be read: the three before it stay, and the list says it has more to read
        failing.add("/repos/octocat/gh-luna/issues&page=4");

        List<WorkClient.Listed> reports = new ArrayList<>();
        smallPages().issues(GH_LUNA, false, true, reports::add);

        WorkClient.Listed listed = last(reports);
        assertEquals(3 * SMALL, listed.items().size());
        assertTrue(listed.failure().isPresent());
        assertTrue(listed.savedAt().isEmpty());
        assertTrue(listed.more());
        assertEquals(3, listed.pages());
    }

    @Test
    void theIssueCountComesFromGitHubWithoutThePullRequests() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + "," + issueJson(8, "A pull request", true) + "]");
        bodies.put("/graphql", """
                {"data":{"repository":{"open":{"totalCount":3047},"every":{"totalCount":37742},
                  "pinnedIssues":{"nodes":[]}}}}""");

        List<WorkClient.Listed> open = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, open::add);
        List<WorkClient.Listed> every = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, true, true, every::add);

        assertEquals(OptionalInt.of(3047), last(open).total());
        assertEquals(OptionalInt.of(37742), last(every).total());
        // The next open shows the saved count at once, before GitHub answers
        List<WorkClient.Listed> again = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, again::add);
        assertEquals(OptionalInt.of(3047), again.getFirst().total());
    }

    @Test
    void thePullRequestCountComesFromGitHub() throws IOException {
        bodies.put(PULLS, "[" + issueJson(7, "Fix", false) + "]");
        bodies.put("/graphql", """
                {"data":{"repository":{"open":{"totalCount":1482},"every":{"totalCount":20000}}}}""");

        assertEquals(
                OptionalInt.of(1482), last(pulls(client(Optional.of(TOKEN)))).total());
    }

    @Test
    void closedIssuesAreListedOnlyWhenAsked() throws IOException {
        String issues = "/repos/octocat/gh-luna/issues";
        bodies.put(issues, "[" + issueJson(7, "Crash on resize", false) + "]");
        WorkClient client = client(Optional.of(TOKEN));
        client.issues(GH_LUNA, false, true, listed -> {});
        client.issues(GH_LUNA, true, true, listed -> {});
        List<String> asks =
                asked.stream().filter(path -> path.startsWith(issues)).toList();
        assertEquals(2, asks.size(), asked.toString());
        assertTrue(asks.get(0).contains("state=open"), asks.get(0));
        assertTrue(asks.get(1).contains("state=all"), asks.get(1));
    }

    @Test
    void issueListingLeavesPullRequestsOut() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + "," + issueJson(8, "A pull request", true) + "]");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);
        List<WorkItem> items = last(reports).items();

        assertEquals(1, items.size());
        assertEquals(WorkItem.Kind.ISSUE, items.get(0).kind());
        assertEquals(7, items.get(0).number());
        assertEquals(Optional.empty(), items.get(0).branch());
    }

    @Test
    void issuesKnowTheirOpenBlockersAndTheIssuesTheyBlock() throws IOException {
        String blocked = issueJson(12, "Read the config", false)
                .replace(
                        "\"labels\":[]",
                        "\"labels\":[],\"issue_dependencies_summary\":"
                                + "{\"blocked_by\":1,\"blocking\":0,\"total_blocked_by\":2,\"total_blocking\":3}");
        bodies.put("/repos/octocat/gh-luna/issues", "[" + blocked + "," + issueJson(7, "Crash on resize", false) + "]");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);
        List<WorkItem> items = last(reports).items();

        assertEquals(new Family(Optional.empty(), 0, 0, 1, 3), items.get(0).family());
        assertTrue(items.get(0).family().isBlocked());
        assertEquals(Family.NONE, items.get(1).family());
    }

    @Test
    void issuesKnowTheirParentAndTheirSubIssues() throws IOException {
        String parent = issueJson(31, "Better repositories", false)
                .replace("\"labels\":[]", "\"labels\":[],\"sub_issues_summary\":{\"total\":4,\"completed\":3}");
        String child = issueJson(104, "Better file explorer", false)
                .replace(
                        "\"labels\":[]",
                        "\"labels\":[],\"parent_issue_url\":\"https://api.github.com/repos/octocat/other/issues/9\"");
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + parent + "," + child + "," + issueJson(7, "Crash on resize", false) + "]");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);
        List<WorkItem> items = last(reports).items();

        assertEquals(new Family(Optional.empty(), 4, 3), items.get(0).family());
        assertEquals(
                new Family(Optional.of(new Family.Parent(new RepoRef("octocat", "other"), 9)), 0, 0),
                items.get(1).family());
        assertEquals(
                "octocat/other#9", items.get(1).family().parent().orElseThrow().reference(GH_LUNA));
        assertEquals(Family.NONE, items.get(2).family());
    }

    @Test
    void pinnedIssuesComeFirstEvenWhenNotRecentlyUpdated() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + ","
                        + issueJson(9, "Dependency Dashboard", false)
                                .replace(
                                        "\"labels\":[]",
                                        "\"labels\":[{\"name\":\"deps\",\"color\":\"0366d6\"}],"
                                                + "\"issue_dependencies_summary\":{\"blocked_by\":2,\"blocking\":1}")
                        + "]");
        bodies.put("/graphql", """
                {"data":{"repository":{"pinnedIssues":{"nodes":[
                  {"issue":{"number":9,"title":"Dependency Dashboard","state":"OPEN",
                    "createdAt":"2024-05-01T09:00:00Z","updatedAt":"2026-12-01T09:00:00Z","url":"https://github.com/octocat/gh-luna/issues/9",
                    "author":{"login":"renovate"},"labels":{"nodes":[]}}},
                  {"issue":{"number":3,"title":"Roadmap","state":"OPEN","createdAt":"2024-05-01T09:00:00Z",
                    "assignees":{"nodes":[{"login":"carol"}]},"updatedAt":"2025-01-01T09:00:00Z","url":"https://github.com/octocat/gh-luna/issues/3",
                    "author":{"__typename":"Bot","login":"renovate"},"labels":{"nodes":[]}}},
                  {"issue":{"number":2,"title":"Closed but pinned","state":"CLOSED",
                    "updatedAt":"2025-01-01T09:00:00Z","url":"https://github.com/octocat/gh-luna/issues/2",
                    "author":{"login":"octocat"},"labels":{"nodes":[]}}}]}}}}""");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);

        List<Integer> numbers =
                last(reports).items().stream().map(WorkItem::number).toList();
        assertEquals(List.of(9, 3, 7), numbers);
        assertEquals(
                List.of(true, true, false),
                last(reports).items().stream().map(WorkItem::pinned).toList());
        assertEquals("renovate[bot]", last(reports).items().get(1).author(), "as REST names a bot");
        assertEquals(List.of("carol"), last(reports).items().get(1).assignees());
        // A pinned issue the list holds keeps what only REST says
        assertEquals(Map.of("deps", 0x0366d6), last(reports).items().get(0).labelColors());
        assertEquals(2, last(reports).items().get(0).family().blockedBy());
        assertEquals(
                Instant.parse("2024-05-01T09:00:00Z"),
                last(reports).items().get(1).createdAt());
        // An issue listed without its creation counts its last update
        assertEquals(
                last(reports).items().get(2).updatedAt(),
                last(reports).items().get(2).createdAt());

        // A second open shows the saved pinned issues at once, before GitHub answers
        List<WorkClient.Listed> again = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, again::add);
        assertEquals(
                List.of(9, 3, 7),
                again.get(0).items().stream().map(WorkItem::number).toList());
    }

    @Test
    void aReadAfterAChangeDoesNotPutTheSavedPinnedIssuesBack() throws IOException {
        bodies.put("/repos/octocat/gh-luna/issues", "[" + issueJson(7, "Crash on resize", false) + "]");
        bodies.put("/graphql", """
                {"data":{"repository":{"pinnedIssues":{"nodes":[
                  {"issue":{"number":3,"title":"Roadmap","state":"OPEN",
                    "updatedAt":"2025-01-01T09:00:00Z","url":"https://github.com/octocat/gh-luna/issues/3",
                    "author":null,"labels":{"nodes":[]}}}]}}}}""");
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, listed -> {});

        // #3 was closed here: GitHub no longer pins it, and the list read after the change must not show it first
        bodies.put("/graphql", "{\"data\":{\"repository\":{\"pinnedIssues\":{\"nodes\":[]}}}}");
        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, false, reports::add);
        for (WorkClient.Listed listed : reports) {
            assertEquals(
                    List.of(7), listed.items().stream().map(WorkItem::number).toList());
        }
    }

    @Test
    void aReadAfterAChangeReportsTheListOnceWithItsPinnedIssuesFirst() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + "," + issueJson(9, "Dependency Dashboard", false) + "]");
        bodies.put("/graphql", """
                {"data":{"repository":{"pinnedIssues":{"nodes":[
                  {"issue":{"number":9,"title":"Dependency Dashboard","state":"OPEN",
                    "updatedAt":"2026-12-01T09:00:00Z","url":"https://github.com/octocat/gh-luna/issues/9",
                    "author":{"login":"renovate"},"labels":{"nodes":[]}}}]}}}}""");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, false, reports::add);

        // Never the list without its pinned issue first: the row would drop down, then jump back
        assertEquals(1, reports.size());
        assertEquals(
                List.of(9, 7),
                reports.get(0).items().stream().map(WorkItem::number).toList());
    }

    @Test
    void aFailedPinnedRequestLeavesTheListAsGitHubOrdersIt() throws IOException {
        bodies.put(
                "/repos/octocat/gh-luna/issues",
                "[" + issueJson(7, "Crash on resize", false) + "," + issueJson(9, "Dependency Dashboard", false) + "]");

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).issues(GH_LUNA, false, true, reports::add);

        assertEquals(
                List.of(7, 9),
                last(reports).items().stream().map(WorkItem::number).toList());
        assertTrue(last(reports).failure().isEmpty());
    }

    @Test
    void dashboardSearchesAskForTheSignedInUsersWork() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":2,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + ","
                        + issueJson(7, "Crash on resize", false) + "]}");

        List<WorkClient.Listed> mine = new ArrayList<>();
        List<WorkClient.Listed> assigned = new ArrayList<>();
        client(Optional.of(TOKEN)).search(WorkClient.Query.MINE, true, mine::add);
        client(Optional.of(TOKEN)).search(WorkClient.Query.ASSIGNED, true, assigned::add);

        assertEquals(WorkItem.Kind.PULL_REQUEST, last(mine).items().get(0).kind());
        assertEquals(GH_LUNA, last(mine).items().get(0).repo());
        assertEquals(WorkItem.Kind.ISSUE, last(assigned).items().get(1).kind());
        assertTrue(queries.get(0).contains("author%3A%40me") || queries.get(0).contains("author:@me"), queries.get(0));
        assertTrue(queries.get(1).contains("assignee"), queries.get(1));
    }

    @Test
    void withoutATokenNothingIsAskedAndTheCallerIsToldToSignIn() {
        WorkClient signedOut = client(Optional.empty());

        assertThrows(SignInRequired.class, () -> signedOut.pullRequests(GH_LUNA, false, true, report -> {}));
        assertThrows(SignInRequired.class, () -> signedOut.search(WorkClient.Query.REVIEW, true, report -> {}));
        assertTrue(queries.isEmpty());
    }

    @Test
    void aMissingRepositoryIsAReadableFailureNeverTheToken() {
        bodies.remove("/repos/octocat/gh-luna");

        IOException failure = assertThrows(IOException.class, () -> pulls(client(Optional.of(TOKEN))));

        assertTrue(failure.getMessage().contains("HTTP 404"), failure.getMessage());
        assertTrue(
                failure.getMessage().startsWith("Not Found"), "GitHub's reason comes first: " + failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"));
    }

    @Test
    void aSavedListShowsFirstAndAnUnchangedAnswerIsNotDownloadedAgain() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        etags.put(PULLS, "W/\"v1\"");
        WorkClient client = client(Optional.of(TOKEN));
        assertEquals(1, pulls(client).size(), "nothing is saved yet: one answer from GitHub");

        List<WorkClient.Listed> reports = pulls(client);

        assertEquals(2, reports.size());
        assertTrue(reports.get(0).savedAt().isPresent(), "the saved copy comes first");
        assertTrue(reports.get(0).failure().isEmpty());
        assertEquals(reports.get(0).items(), last(reports).items());
        assertTrue(last(reports).savedAt().isEmpty(), "GitHub's own answer is not a saved copy");
        assertEquals(List.of("W/\"v1\""), ifNoneMatch, "the saved ETag is sent with the request");
    }

    @Test
    void aChangedListReplacesTheSavedOne() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        etags.put(PULLS, "W/\"v1\"");
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);

        bodies.put(PULLS, "[" + pullJson(43, "Add the issue list", false, null) + "]");
        etags.put(PULLS, "W/\"v2\"");
        List<WorkClient.Listed> reports = pulls(client);

        assertEquals(42, reports.get(0).items().get(0).number());
        assertEquals(43, last(reports).items().get(0).number());
        assertTrue(last(reports).failure().isEmpty());
    }

    @Test
    void afterAChangeTheSavedListIsNotShownFirst() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        etags.put(PULLS, "W/\"v1\"");
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);

        bodies.put(PULLS, "[" + pullJson(43, "Add the issue list", false, null) + "]");
        etags.put(PULLS, "W/\"v2\"");
        List<WorkClient.Listed> reports = new ArrayList<>();
        client.pullRequests(GH_LUNA, false, false, reports::add);

        assertEquals(1, reports.size(), "only GitHub's answer: the saved list predates the change");
        assertEquals(43, reports.getFirst().items().getFirst().number());
    }

    @Test
    void aFailedRefreshShowsTheSavedListWithItsReason() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        etags.put(PULLS, "W/\"v1\"");
        WorkClient client = client(Optional.of(TOKEN));
        pulls(client);

        bodies.remove(PULLS);
        etags.remove(PULLS);
        List<WorkClient.Listed> reports = pulls(client);

        WorkClient.Listed shown = last(reports);
        assertEquals(42, shown.items().get(0).number());
        assertTrue(shown.savedAt().isPresent());
        assertTrue(
                shown.failure().orElseThrow().contains("HTTP 404"),
                shown.failure().toString());
        assertFalse(shown.failure().orElseThrow().contains("fake-test-token"));
    }

    @Test
    void aSavedSearchShowsWhenTheSearchFails() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");
        WorkClient client = client(Optional.of(TOKEN));
        client.search(WorkClient.Query.MINE, true, report -> {});

        bodies.remove("/search/issues");
        List<WorkClient.Listed> reports = new ArrayList<>();
        client.search(WorkClient.Query.MINE, true, reports::add);

        assertEquals(42, last(reports).items().get(0).number());
        assertTrue(last(reports).failure().isPresent());
    }

    @Test
    void savedListsBelongToOneAccount() throws IOException {
        bodies.put(PULLS, "[" + pullJson(42, "Add repository picker", false, null) + "]");
        etags.put(PULLS, "W/\"v1\"");
        pulls(client(Optional.of(TOKEN)));

        List<WorkClient.Listed> other = pulls(client(Optional.of(new Token("other-fake-token", "GH_TOKEN"))));

        assertEquals(1, other.size(), "another account starts with no saved copy");
        assertTrue(other.get(0).savedAt().isEmpty());
    }

    @Test
    void anOwnerNarrowsTheFourSearchesAndIsSavedApart() {
        searchFinds(pullJson(42, "Add repository picker", false, null));
        WorkClient client = client(Optional.of(TOKEN));
        client.dashboard(Optional.empty(), false, new DashboardReports());
        queries.clear();

        client.dashboard(Optional.of("Octo-Org"), false, new DashboardReports());

        assertEquals(4, queries.size(), "the searches of everything are not reused");
        for (WorkClient.Query query : WorkClient.Query.values()) {
            String terms = "q=" + (query.terms() + " user:octo-org").replace(' ', '+') + "&";
            assertTrue(queries.stream().anyMatch(asked -> asked.startsWith(terms)), queries.toString());
        }

        queries.clear();
        client.dashboard(Optional.of("octo-org"), false, new DashboardReports());
        client.dashboard(Optional.empty(), false, new DashboardReports());
        assertTrue(queries.isEmpty(), "each context reuses its own recent searches");
    }

    @Test
    void anOwnerGitHubCannotSearchIsNamed() {
        unsearchable = true;

        DashboardReports reports = new DashboardReports();
        client(Optional.of(TOKEN)).dashboard(Optional.of("nobody"), false, reports);

        assertEquals(4, reports.failed.size());
        reports.failures.forEach(failure -> assertEquals(
                "GitHub has no account named nobody, or this token cannot search its repositories",
                failure.getMessage()));
    }

    private static final String MINE_SEARCH = "/search/issues?q="
            + URLEncoder.encode(WorkClient.Query.MINE.terms(), StandardCharsets.UTF_8)
            + "&sort=updated&order=desc&per_page=" + WorkClient.LIMIT;

    @Test
    void aRecentSearchIsReusedUntilTheUserRefreshes() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");
        WorkClient client = client(Optional.of(TOKEN));
        client.search(WorkClient.Query.MINE, false, report -> {});
        assertEquals(1, queries.size());

        List<WorkClient.Listed> reused = new ArrayList<>();
        client.search(WorkClient.Query.MINE, false, reused::add);

        assertEquals(1, queries.size(), "a recent search is not asked again");
        assertEquals(1, reused.size());
        assertTrue(reused.get(0).savedAt().isPresent());
        assertEquals(42, reused.get(0).items().get(0).number());

        client.search(WorkClient.Query.MINE, true, report -> {});
        assertEquals(2, queries.size(), "a refresh always asks GitHub");
    }

    @Test
    void aRefreshDoesNotShowTheSavedSearchFirst() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");
        WorkClient client = client(Optional.of(TOKEN));
        client.search(WorkClient.Query.MINE, true, report -> {});

        List<WorkClient.Listed> refreshed = new ArrayList<>();
        client.search(WorkClient.Query.MINE, true, refreshed::add);

        assertEquals(1, refreshed.size(), "a merged pull request must not come back from the saved copy");
        assertTrue(refreshed.get(0).savedAt().isEmpty());
    }

    @Test
    void anOldSearchIsAskedAgain() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");
        cache.write(
                TOKEN,
                MINE_SEARCH,
                new ListCache.Entry(
                        Optional.empty(),
                        Instant.now().minus(WorkClient.SEARCH_WINDOW.plusSeconds(60)),
                        new ObjectMapper().readTree("{\"items\":[]}")));

        List<WorkClient.Listed> reports = new ArrayList<>();
        client(Optional.of(TOKEN)).search(WorkClient.Query.MINE, false, reports::add);

        assertEquals(1, queries.size(), "an expired search is asked again");
        assertEquals(42, last(reports).items().get(0).number());
    }

    @Test
    void searchKeepsTheSameNumberInDifferentRepositories() throws IOException {
        String first = pullJson(42, "First", false, null);
        String second = first.replace("octocat/gh-luna", "other/project");
        bodies.put("/search/issues", "{\"total_count\":2,\"items\":[" + first + "," + second + "]}");
        assertEquals(
                List.of("octocat/gh-luna", "other/project"),
                client(Optional.of(TOKEN)).find("is:pr").items().stream()
                        .map(item -> item.repo().fullName())
                        .toList());
    }

    @Test
    void aRepositorySearchSendsItsTermsAndSaysHowManyItFound() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":148,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");

        WorkClient.Listed found =
                client(Optional.of(TOKEN)).find("repo:octocat/gh-luna is:pr label:\"good first issue\"");

        assertEquals(List.of(42), found.items().stream().map(WorkItem::number).toList());
        assertEquals(OptionalInt.of(148), found.total());
        assertTrue(found.more());
        String query = URLDecoder.decode(queries.getFirst(), StandardCharsets.UTF_8);
        assertTrue(
                query.startsWith("q=repo:octocat/gh-luna is:pr label:\"good first issue\"&sort=updated&order=desc"),
                query);
        assertTrue(query.contains("per_page=" + WorkClient.FOUND), query);
        assertTrue(cache.read(TOKEN, "/search/issues?" + queries.getFirst()).isEmpty(), "a search is not saved");
    }

    @Test
    void theReferencesOfARepositoryAreOneSearchOfItsLatestItems() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":["
                        + pullJson(42, "Add repository picker", false, null) + "]}");

        List<WorkItem> found = client(Optional.of(TOKEN)).references(new RepoRef("octocat", "gh-luna"));

        assertEquals(List.of(42), found.stream().map(WorkItem::number).toList());
        assertEquals(1, asked.size(), "one request, without the reviews");
        String query = URLDecoder.decode(queries.getFirst(), StandardCharsets.UTF_8);
        assertEquals("q=repo:octocat/gh-luna&sort=updated&order=desc&per_page=" + WorkClient.FOUND, query);
    }

    @Test
    void aNumberTypedAfterAHashIsReadByItsNumberAndAMissingOneIsNoFailure() throws IOException {
        bodies.put("/repos/octocat/gh-luna/issues/12", issueJson(12, "An old pull request", true));
        WorkClient client = client(Optional.of(TOKEN));

        List<WorkItem> found = client.references(GH_LUNA, "12");
        assertEquals(1, found.size());
        assertEquals(WorkItem.Kind.PULL_REQUEST, found.getFirst().kind());
        assertEquals("An old pull request", found.getFirst().title());
        assertTrue(queries.isEmpty(), "a number costs no search");

        assertEquals(List.of(), client.references(GH_LUNA, "13"), "GitHub has no #13");
    }

    @Test
    void wordsTypedAfterAHashSearchTheTitlesOfTheRepository() throws IOException {
        bodies.put(
                "/search/issues",
                "{\"total_count\":1,\"incomplete_results\":false,\"items\":[" + issueJson(3, "Slow list", false)
                        + "]}");

        List<WorkItem> found = client(Optional.of(TOKEN)).references(GH_LUNA, "slow_list");

        assertEquals(List.of(3), found.stream().map(WorkItem::number).toList());
        String query = URLDecoder.decode(queries.getFirst(), StandardCharsets.UTF_8);
        assertEquals(
                "q=repo:octocat/gh-luna slow list in:title&sort=updated&order=desc&per_page=" + WorkClient.REFERENCES,
                query);
    }

    @Test
    void aSpentSearchLimitStopsTheWordsOfAReference() {
        searchSpent = true;

        SearchLimited limited = assertThrows(
                SearchLimited.class, () -> client(Optional.of(TOKEN)).references(GH_LUNA, "crash"));

        assertEquals(SEARCH_RESET, limited.resetAt());
    }

    @Test
    void aSpentSearchLimitSaysWhenGitHubSearchesAgain() {
        searchSpent = true;

        SearchLimited limited = assertThrows(
                SearchLimited.class, () -> client(Optional.of(TOKEN)).find("repo:octocat/gh-luna is:pr"));

        assertEquals(SEARCH_RESET, limited.resetAt());
    }

    @Test
    void aRepositorySearchReadsFromTheAskedPageAndStopsAtAShortOne() throws IOException {
        StringBuilder items = new StringBuilder();
        for (int number = 1; number <= 3; number++) {
            items.append(number > 1 ? "," : "").append(pullJson(number, "Crash " + number, false, null));
        }
        bodies.put(
                "/search/issues&page=2",
                "{\"total_count\":103,\"incomplete_results\":false,\"items\":[" + items + "]}");

        WorkClient.Listed found = client(Optional.of(TOKEN)).find("repo:octocat/gh-luna is:pr crash", 2, 3);

        assertEquals(1, queries.size(), "a short page is the last: " + queries);
        assertTrue(queries.getFirst().contains("page=2"), queries.getFirst());
        assertEquals(2, found.pages());
        assertEquals(3, found.items().size());
        assertFalse(found.more());
    }
}
