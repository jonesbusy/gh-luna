package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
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
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real pull request client against a local fake API: no network, no real token. */
class PullClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String PULL = "/repos/octocat/gh-luna/pulls/42";
    private static final String CHECK_RUNS = "/repos/octocat/gh-luna/commits/abc123/check-runs";
    private static final String STATUSES = "/repos/octocat/gh-luna/commits/abc123/status";

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<String> bodies = Collections.synchronizedList(new ArrayList<>());
    private String lastBody;
    private String lastQuery;
    private final Map<String, String> links = new HashMap<>();
    /** GraphQL answers chosen by the request body: the first whose parts are all in it, before {@link #replies}. */
    private final List<Map.Entry<List<String>, String>> graphqlWhen = Collections.synchronizedList(new ArrayList<>());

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

    /** Every part the pull request screen reads, as the app reads them: the checks follow the head. */
    private static PullDetail load(PullClient client, RepoRef repo, int number) throws IOException {
        PullRequest pull = client.pull(repo, number);
        return new PullDetail(
                pull, client.reviews(repo, number), client.comments(repo, number), client.checks(repo, pull.headSha()));
    }

    private PullClient client(Optional<Token> token) {
        return new PullClient(
                () -> token, "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private void reply(String method, String path, int status, String body) {
        replies.put(method + " " + path, new Reply(status, body));
    }

    private void replyWithAFullPull() {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","merged_at":null,"draft":false,
                 "mergeable":true,"mergeable_state":"blocked","user":{"login":"alice"},
                 "author_association":"FIRST_TIME_CONTRIBUTOR",
                 "head":{"ref":"feature","sha":"abc123"},"base":{"ref":"main","repo":{"permissions":{"admin":true}}},
                 "html_url":"https://github.com/octocat/gh-luna/pull/42",
                 "labels":[{"name":"bug"},{"name":"performance"}]}""");
        reply("GET", PULL + "/reviews", 200, """
                [{"user":{"login":"bob"},"state":"APPROVED","submitted_at":"2026-12-01T10:00:00Z"},
                 {"user":{"login":"bob"},"state":"CHANGES_REQUESTED","submitted_at":"2026-12-02T10:00:00Z"},
                 {"user":{"login":"carol"},"state":"APPROVED","submitted_at":"2026-12-03T10:00:00Z"}]""");
        reply("GET", "/repos/octocat/gh-luna/issues/42/comments", 200, """
                [{"user":{"login":"dave"},"created_at":"2026-12-04T09:00:00Z","body":"Looks good\\nthanks"}]""");
        reply("GET", PULL + "/comments", 200, """
                [{"user":{"login":"erin"},"created_at":"2026-12-05T09:00:00Z","body":"Nit: rename"}]""");
    }

    @Test
    void aStackedPullRequestKnowsItsPlaceWithNoOtherRequest() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","merged_at":null,"draft":false,
                 "user":{"login":"alice"},"head":{"ref":"feature","sha":"abc123"},"base":{"ref":"lower"},
                 "stack":{"base":{"ref":"main","sha":null},"id":5,"number":40,"position":2,"size":3}}""");

        PullRequest pull = client(Optional.of(TOKEN)).pull(REPO, 42);

        assertEquals(Optional.of(new StackPlace(40, 2, 3, "main")), pull.stack());
        assertEquals("lower", pull.base(), "the base is the branch below, the stack's base the trunk");
        assertEquals(List.of("GET " + PULL), requests);
    }

    @Test
    void aPullRequestOutsideAStackHasNoPlace() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","merged_at":null,"draft":false,
                 "user":{"login":"alice"},"head":{"ref":"feature","sha":"abc123"},"base":{"ref":"main"},
                 "stack":null}""");

        assertEquals(Optional.empty(), client(Optional.of(TOKEN)).pull(REPO, 42).stack());
    }

    @Test
    void loadReadsThePullReviewsAndBothKindsOfCommentsNewestFirst() throws IOException {
        replyWithAFullPull();
        PullDetail detail = load(client(Optional.of(TOKEN)), REPO, 42);

        PullRequest pull = detail.pull();
        assertEquals(42, pull.number());
        assertEquals("Add the thing", pull.title());
        assertEquals("alice", pull.author());
        assertEquals(Association.FIRST_TIME_CONTRIBUTOR, pull.association());
        assertEquals(WorkItem.State.OPEN, pull.state());
        assertEquals("feature", pull.head());
        assertEquals("abc123", pull.headSha());
        assertEquals("main", pull.base());
        assertEquals(Optional.of(true), pull.mergeable());
        assertEquals("blocked", pull.mergeState());
        assertTrue(pull.adminAccess());
        assertEquals(List.of("bug", "performance"), pull.labels());

        assertEquals(
                List.of("erin", "dave"),
                detail.comments().stream().map(Comment::author).toList());
        assertTrue(detail.comments().get(0).inline());
        assertFalse(detail.comments().get(1).inline());
        assertEquals("Looks good\nthanks", detail.comments().get(1).body());

        assertEquals(List.of("carol"), detail.reviewSummary().approvedBy());
        assertEquals(List.of("bob"), detail.reviewSummary().changesRequestedBy());
        // The reads run side by side, so only the checks have an order: they need the head commit
        assertEquals(
                Set.of(
                        "GET " + PULL,
                        "GET " + PULL + "/reviews",
                        "GET /repos/octocat/gh-luna/issues/42/comments",
                        "GET " + PULL + "/comments",
                        "GET " + CHECK_RUNS,
                        "GET " + STATUSES),
                Set.copyOf(requests),
                "exactly six reads");
        assertEquals(6, requests.size());
        assertTrue(requests.indexOf("GET " + CHECK_RUNS) > requests.indexOf("GET " + PULL), requests.toString());
    }

    @Test
    void checksOfTheHeadCommitAreSortedWithWhatNeedsAttentionFirst() throws IOException {
        replyWithAFullPull();
        reply("GET", CHECK_RUNS, 200, """
                {"total_count":4,"check_runs":[
                 {"name":"build","status":"completed","conclusion":"failure"},
                 {"name":"lint","status":"in_progress","conclusion":null},
                 {"name":"test","status":"completed","conclusion":"success"},
                 {"name":"docs","status":"completed","conclusion":"skipped"}]}""");
        reply("GET", STATUSES, 200, """
                {"state":"failure","statuses":[
                 {"context":"ci/jenkins","state":"pending"},
                 {"context":"deploy","state":"error"}]}""");

        PullDetail.Checks checks = load(client(Optional.of(TOKEN)), REPO, 42).checks();

        assertEquals(Optional.empty(), checks.failure());
        assertEquals(
                List.of(
                        "build FAILING failure",
                        "deploy FAILING error",
                        "lint PENDING in progress",
                        "ci/jenkins PENDING pending",
                        "test PASSING success",
                        "docs NEUTRAL skipped"),
                checks.items().stream()
                        .map(check -> check.name() + " " + check.outcome() + " " + check.state())
                        .toList());
    }

    @Test
    void requiredChecksThatHaveNotReportedAreExpected() {
        reply("GET", CHECK_RUNS, 200, """
                {"total_count":1,"check_runs":[{"name":"build","status":"completed","conclusion":"success"}]}""");
        reply("GET", STATUSES, 200, """
                {"state":"success","statuses":[{"context":"ci/jenkins","state":"success"}]}""");
        reply("GET", "/repos/octocat/gh-luna/branches/release/1.x", 200, """
                {"name":"release/1.x","protection":{"enabled":true,"required_status_checks":{
                 "contexts":["CI Sanity Check","build"],"checks":[{"context":"CI Sanity Check","app_id":null}]}}}""");
        reply("GET", "/repos/octocat/gh-luna/rules/branches/release/1.x", 200, """
                [{"type":"pull_request","parameters":{}},
                 {"type":"required_status_checks","parameters":{"required_status_checks":[
                  {"context":"ci/jenkins"},{"context":"lint"}]}}]""");

        PullDetail.Checks checks = client(Optional.of(TOKEN)).checks(REPO, "abc123", Optional.of("release/1.x"));

        assertEquals(Optional.empty(), checks.failure());
        assertEquals(
                List.of(
                        "CI Sanity Check PENDING " + Check.EXPECTED,
                        "lint PENDING " + Check.EXPECTED,
                        "build PASSING success",
                        "ci/jenkins PASSING success"),
                checks.items().stream()
                        .map(check -> check.name() + " " + check.outcome() + " " + check.state())
                        .toList());
        assertTrue(requests.contains("GET /repos/octocat/gh-luna/rules/branches/release/1.x"));
    }

    @Test
    void unreadableRequiredChecksLeaveTheReportedOnes() {
        reply("GET", CHECK_RUNS, 200, """
                {"total_count":1,"check_runs":[{"name":"build","status":"completed","conclusion":"success"}]}""");
        reply("GET", STATUSES, 200, "{\"state\":\"success\",\"statuses\":[]}");
        reply("GET", "/repos/octocat/gh-luna/branches/main", 403, "{\"message\":\"Resource not accessible\"}");
        reply("GET", "/repos/octocat/gh-luna/rules/branches/main", 500, "{\"message\":\"Server Error\"}");

        PullDetail.Checks checks = client(Optional.of(TOKEN)).checks(REPO, "abc123", Optional.of("main"));

        assertEquals(Optional.empty(), checks.failure());
        assertEquals(List.of("build"), checks.items().stream().map(Check::name).toList());
    }

    @Test
    void theChecksOfACommitAskForNoRequiredChecks() {
        reply("GET", CHECK_RUNS, 200, "{\"total_count\":0,\"check_runs\":[]}");
        reply("GET", STATUSES, 200, "{\"state\":\"pending\",\"statuses\":[]}");

        client(Optional.of(TOKEN)).checks(REPO, "abc123");

        assertTrue(requests.stream().noneMatch(path -> path.contains("/branches/")));
    }

    @Test
    void aChecksFailureIsReportedAndTheRestOfThePullRequestStillLoads() throws IOException {
        replyWithAFullPull();
        reply("GET", CHECK_RUNS, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        reply("GET", STATUSES, 200, "{\"statuses\":[]}");

        PullDetail detail = load(client(Optional.of(TOKEN)), REPO, 42);

        assertEquals(42, detail.pull().number());
        assertEquals(2, detail.comments().size());
        assertEquals(
                Optional.of("Resource not accessible by personal access token"),
                detail.checks().failure());
        assertTrue(detail.checks().items().isEmpty());
    }

    @Test
    void pullReadsOnlyThePullRequestItself() throws IOException {
        replyWithAFullPull();
        PullRequest pull = client(Optional.of(TOKEN)).pull(REPO, 42);
        assertEquals("abc123", pull.headSha());
        assertEquals(List.of("GET " + PULL), requests);
    }

    @Test
    void aMaintainerARulesetLetsBypassIsOfferedTheAdminMerge() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"node_id":"PR_abc","title":"t","state":"open","mergeable":true,
                 "mergeable_state":"blocked","user":{"login":"alice"},"head":{"ref":"h","sha":"s"},
                 "base":{"ref":"main","repo":{"permissions":{"admin":false,"maintain":true}}}}""");
        reply("POST", "/graphql", 200, "{\"data\":{\"node\":{\"viewerCanMergeAsAdmin\":true}}}");
        assertTrue(client(Optional.of(TOKEN)).pull(REPO, 42).adminAccess());
        assertTrue(lastBody.contains("viewerCanMergeAsAdmin"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
    }

    @Test
    void aRulesetBypassLimitedToPullRequestsOffersTheAdminMerge() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"node_id":"PR_abc","title":"t","state":"open","mergeable":true,
                 "mergeable_state":"blocked","user":{"login":"alice"},"head":{"ref":"h","sha":"s"},
                 "base":{"ref":"release/1.x","repo":{}}}""");
        reply("GET", "/repos/octocat/gh-luna/rules/branches/release/1.x", 200, """
                [{"type":"pull_request","ruleset_id":7},{"type":"deletion","ruleset_id":7},
                 {"type":"required_status_checks","ruleset_id":8}]""");
        reply("GET", "/repos/octocat/gh-luna/rulesets/7", 200, "{\"current_user_can_bypass\":\"pull_requests_only\"}");
        reply("GET", "/repos/octocat/gh-luna/rulesets/8", 200, "{\"current_user_can_bypass\":\"always\"}");
        assertTrue(client(Optional.of(TOKEN)).pull(REPO, 42).adminAccess());
        assertFalse(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void oneRulesetTheUserCannotBypassLeavesTheAnswerToGraphql() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"node_id":"PR_abc","title":"t","state":"open","mergeable":true,
                 "mergeable_state":"blocked","user":{"login":"alice"},"head":{"ref":"h","sha":"s"},
                 "base":{"ref":"main","repo":{}}}""");
        reply("GET", "/repos/octocat/gh-luna/rules/branches/main", 200, """
                [{"type":"pull_request","ruleset_id":7},{"type":"required_signatures","ruleset_id":9}]""");
        reply("GET", "/repos/octocat/gh-luna/rulesets/7", 200, "{\"current_user_can_bypass\":\"always\"}");
        reply("GET", "/repos/octocat/gh-luna/rulesets/9", 200, "{\"current_user_can_bypass\":\"never\"}");
        reply("POST", "/graphql", 200, "{\"data\":{\"node\":{\"viewerCanMergeAsAdmin\":false}}}");
        assertFalse(client(Optional.of(TOKEN)).pull(REPO, 42).adminAccess());
        assertTrue(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void whenGitHubCannotTellWhetherTheUserMayBypassNoAdminMergeIsOffered() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"node_id":"PR_abc","title":"t","state":"open","mergeable":true,
                 "mergeable_state":"blocked","user":{"login":"alice"},"head":{"ref":"h","sha":"s"},
                 "base":{"ref":"main","repo":{"permissions":{"admin":false}}}}""");
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Something went wrong\"}]}");
        assertFalse(client(Optional.of(TOKEN)).pull(REPO, 42).adminAccess());
    }

    @Test
    void aPullRequestBranchProtectionDoesNotBlockNeedsNoBypassQuestion() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"node_id":"PR_abc","title":"t","state":"open","mergeable":true,
                 "mergeable_state":"clean","user":{"login":"alice"},"head":{"ref":"h","sha":"s"},
                 "base":{"ref":"main","repo":{"permissions":{"admin":false}}}}""");
        assertFalse(client(Optional.of(TOKEN)).pull(REPO, 42).adminAccess());
        assertEquals(List.of("GET " + PULL), requests);
    }

    @Test
    void mergeableIsEmptyWhileGitHubIsStillComputingIt() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"t","state":"open","mergeable":null,"mergeable_state":"unknown",
                 "user":{"login":"alice"},"head":{"ref":"h","sha":"s"},"base":{"ref":"main"}}""");
        reply("GET", PULL + "/reviews", 200, "[]");
        reply("GET", "/repos/octocat/gh-luna/issues/42/comments", 200, "[]");
        reply("GET", PULL + "/comments", 200, "[]");
        PullDetail detail = load(client(Optional.of(TOKEN)), REPO, 42);
        assertEquals(Optional.empty(), detail.pull().mergeable());
        assertFalse(detail.pull().adminAccess());
    }

    @Test
    void approveSendsAnApprovalReview() throws IOException {
        reply("POST", PULL + "/reviews", 200, "{\"state\":\"APPROVED\"}");
        client(Optional.of(TOKEN)).approve(REPO, 42);
        assertEquals(List.of("POST " + PULL + "/reviews"), requests);
        assertEquals("{\"event\":\"APPROVE\"}", lastBody);
    }

    @Test
    void withdrawReviewDismissesTheLatestApprovalThenRequestsTheReviewAgain() throws IOException {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("GET", PULL + "/reviews", 200, """
                [{"id":1,"user":{"login":"me"},"state":"APPROVED"},
                 {"id":2,"user":{"login":"bob"},"state":"APPROVED"},
                 {"id":3,"user":{"login":"me"},"state":"APPROVED"},
                 {"id":4,"user":{"login":"me"},"state":"COMMENTED"}]""");
        reply("PUT", PULL + "/reviews/3/dismissals", 200, "{\"state\":\"DISMISSED\"}");
        reply("POST", PULL + "/requested_reviewers", 201, "{}");

        assertTrue(client(Optional.of(TOKEN)).withdrawReview(REPO, 42));

        assertEquals(
                List.of(
                        "GET /user",
                        "GET " + PULL + "/reviews",
                        "PUT " + PULL + "/reviews/3/dismissals",
                        "POST " + PULL + "/requested_reviewers"),
                requests);
        assertEquals("{\"reviewers\":[\"me\"]}", lastBody);
    }

    /** Reviews of {@code PULL} in three pages of 100, as GitHub lists them: oldest first. */
    private void replyWithThreePagesOfReviews(String first, String last) {
        String path = PULL + "/reviews";
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + path + "?per_page=100&page=";
        links.put("GET " + path, "<" + base + "2>; rel=\"next\", <" + base + "3>; rel=\"last\"");
        reply("GET", path, 200, "[" + first + "]");
        reply("GET", path + "?per_page=100&page=2", 200, "[]");
        reply("GET", path + "?per_page=100&page=3", 200, "[" + last + "]");
    }

    @Test
    void theTimelineIsReadWholeAcrossItsPages() throws IOException {
        String path = "/repos/octocat/gh-luna/issues/7/timeline";
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + path + "?per_page=100&page=";
        links.put("GET " + path, "<" + base + "2>; rel=\"next\", <" + base + "2>; rel=\"last\"");
        reply("GET", path, 200, """
                [{"event":"labeled","actor":{"login":"alice"},"created_at":"2026-12-01T10:00:00Z","label":{"name":"bug"}}]""");
        reply("GET", path + "?per_page=100&page=2", 200, """
                [{"event":"closed","actor":{"login":"bob"},"created_at":"2026-12-02T10:00:00Z"}]""");

        List<TimelineEvent> events = client(Optional.of(TOKEN)).timeline(REPO, 7);

        assertEquals(
                List.of("bob closed this", "alice labelled bug"),
                events.stream()
                        .map(event -> event.actor() + " " + event.words())
                        .toList());
        assertEquals(List.of("GET " + path, "GET " + path), requests);
    }

    @Test
    void reviewsAreReadWholeSoAnOldDecisionCounts() throws IOException {
        // kubernetes/kubernetes#140186: the change request is review 200 of 267, followed by replies in threads
        replyWithThreePagesOfReviews(
                "{\"id\":200,\"user\":{\"login\":\"deads2k\"},\"state\":\"CHANGES_REQUESTED\"}",
                "{\"id\":267,\"user\":{\"login\":\"bob\"},\"state\":\"COMMENTED\"}");

        List<Review> reviews = client(Optional.of(TOKEN)).reviews(REPO, 42);

        assertEquals(
                List.of("deads2k CHANGES_REQUESTED", "bob COMMENTED"),
                reviews.stream()
                        .map(review -> review.author() + " " + review.state())
                        .toList(),
                "oldest first, none left out");
    }

    @Test
    void withdrawReviewFindsAnApprovalFarFromTheNewestReviews() throws IOException {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        replyWithThreePagesOfReviews(
                "{\"id\":3,\"user\":{\"login\":\"me\"},\"state\":\"APPROVED\"}",
                "{\"id\":250,\"user\":{\"login\":\"bob\"},\"state\":\"COMMENTED\"}");
        reply("PUT", PULL + "/reviews/3/dismissals", 200, "{\"state\":\"DISMISSED\"}");
        reply("POST", PULL + "/requested_reviewers", 201, "{}");

        client(Optional.of(TOKEN)).withdrawReview(REPO, 42);

        assertTrue(requests.contains("PUT " + PULL + "/reviews/3/dismissals"), requests.toString());
    }

    @Test
    void withdrawReviewDismissesTheLatestChangeRequestWithoutRequestingTheReviewAgain() throws IOException {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("GET", PULL + "/reviews", 200, """
                [{"id":1,"user":{"login":"me"},"state":"APPROVED"},
                 {"id":2,"user":{"login":"me"},"state":"CHANGES_REQUESTED"},
                 {"id":3,"user":{"login":"me"},"state":"COMMENTED"}]""");
        reply("PUT", PULL + "/reviews/2/dismissals", 200, "{\"state\":\"DISMISSED\"}");

        boolean requested = client(Optional.of(TOKEN)).withdrawReview(REPO, 42);

        assertFalse(requested);
        assertEquals(
                List.of("GET /user", "GET " + PULL + "/reviews", "PUT " + PULL + "/reviews/2/dismissals"), requests);
        assertEquals("{\"message\":\"Change request withdrawn.\",\"event\":\"DISMISS\"}", lastBody);
    }

    @Test
    void withdrawReviewWithNoStandingDecisionChangesNothing() {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("GET", PULL + "/reviews", 200, """
                [{"id":1,"user":{"login":"me"},"state":"APPROVED"},
                 {"id":2,"user":{"login":"me"},"state":"DISMISSED"}]""");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).withdrawReview(REPO, 42));

        assertEquals("You have no approval or change request on #42 to withdraw", failure.getMessage());
        assertEquals(List.of("GET /user", "GET " + PULL + "/reviews"), requests);
    }

    @Test
    void aRefusedReviewRequestSaysTheApprovalIsWithdrawnAnyway() {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("GET", PULL + "/reviews", 200, "[{\"id\":3,\"user\":{\"login\":\"me\"},\"state\":\"APPROVED\"}]");
        reply("PUT", PULL + "/reviews/3/dismissals", 200, "{\"state\":\"DISMISSED\"}");
        reply(
                "POST",
                PULL + "/requested_reviewers",
                422,
                "{\"message\":\"Reviews may only be requested from collaborators\"}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).withdrawReview(REPO, 42));

        assertEquals(
                "Approval on #42 withdrawn, but GitHub did not ask for your review again: "
                        + "Reviews may only be requested from collaborators",
                failure.getMessage());
    }

    @Test
    void copilotReviewSendsTheEffort() throws IOException {
        reply("POST", PULL + "/copilot-code-review", 201, "{\"node_id\":\"CCR_a\",\"state\":\"PENDING\"}");
        client(Optional.of(TOKEN)).requestCopilotReview(REPO, 42, CopilotEffort.BALANCED);
        assertEquals(List.of("POST " + PULL + "/copilot-code-review"), requests);
        assertEquals("{\"review_effort\":\"balanced\"}", lastBody);
    }

    @Test
    void copilotReviewAtTheDefaultEffortSendsNoLevel() throws IOException {
        reply("POST", PULL + "/copilot-code-review", 201, "{\"node_id\":\"CCR_a\",\"state\":\"PENDING\"}");
        client(Optional.of(TOKEN)).requestCopilotReview(REPO, 42, CopilotEffort.DEFAULT);
        assertEquals("{}", lastBody);
    }

    @Test
    void aPendingCopilotReviewIsSaidInWords() {
        reply("POST", PULL + "/copilot-code-review", 409, "{\"message\":\"Conflict\"}");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).requestCopilotReview(REPO, 42, CopilotEffort.LITE));
        assertEquals("Copilot has not finished the review requested on #42", failure.getMessage());
    }

    @Test
    void aRefusedEffortShowsGitHubsReason() {
        reply(
                "POST",
                PULL + "/copilot-code-review",
                422,
                "{\"message\":\"Review effort max is not available. Available: lite, balanced\","
                        + "\"failure_reason\":\"INVALID_REVIEW_EFFORT\"}");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).requestCopilotReview(REPO, 42, CopilotEffort.MAX));
        assertEquals("Review effort max is not available. Available: lite, balanced", failure.getMessage());
    }

    @Test
    void aCheckRunIsRerequestedOfItsApp() throws IOException {
        String path = "/repos/octocat/gh-luna/check-runs/144893448962/rerequest";
        reply("POST", path, 201, "{}");

        client(Optional.of(TOKEN)).rerequestCheck(REPO, 144893448962L);

        assertEquals(List.of("POST " + path), requests);
    }

    @Test
    void aRefusedRerequestShowsGitHubsReason() {
        reply(
                "POST",
                "/repos/octocat/gh-luna/check-runs/7/rerequest",
                403,
                "{\"message\":\"Resource not accessible by integration\"}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).rerequestCheck(REPO, 7));
        assertEquals("Resource not accessible by integration", failure.getMessage());
    }

    @Test
    void approvingOwnPullRequestShowsGitHubsReason() {
        reply("POST", PULL + "/reviews", 422, "{\"message\":\"Can not approve your own pull request\"}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).approve(REPO, 42));
        assertEquals("Can not approve your own pull request", failure.getMessage());
    }

    private static final String ASSIGNEES = "/repos/octocat/gh-luna/issues/42/assignees";

    @Test
    void assignAddsTheSignedInUserAndAsksForTheLoginOnce() throws IOException {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("POST", ASSIGNEES, 200, "{\"assignees\":[{\"login\":\"bob\"},{\"login\":\"me\"}]}");
        PullClient client = client(Optional.of(TOKEN));
        client.assign(REPO, 42);
        client.assign(REPO, 42);
        assertEquals(List.of("GET /user", "POST " + ASSIGNEES, "POST " + ASSIGNEES), requests);
        assertEquals("{\"assignees\":[\"me\"]}", lastBody);
    }

    @Test
    void anAssignmentGitHubDoesNotShowIsReportedAsFailed() {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("POST", ASSIGNEES, 200, "{\"assignees\":[]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).assign(REPO, 42));
        assertTrue(failure.getMessage().contains("did not assign"), failure.getMessage());
    }

    @Test
    void unassignRemovesOnlyTheSignedInUser() throws IOException {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("DELETE", ASSIGNEES, 200, "{\"assignees\":[{\"login\":\"bob\"}]}");
        client(Optional.of(TOKEN)).unassign(REPO, 42);
        assertEquals(List.of("GET /user", "DELETE " + ASSIGNEES), requests);
        assertEquals("{\"assignees\":[\"me\"]}", lastBody);
    }

    @Test
    void anUnassignmentGitHubDoesNotShowIsReportedAsFailed() {
        reply("GET", "/user", 200, "{\"login\":\"me\"}");
        reply("DELETE", ASSIGNEES, 200, "{\"assignees\":[{\"login\":\"Me\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).unassign(REPO, 42));
        assertTrue(failure.getMessage().contains("did not remove"), failure.getMessage());
    }

    @Test
    void assignableReadsTheLoginsGitHubLetsBeAssigned() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/assignees", 200, "[{\"login\":\"alice\"},{\"login\":\"bob\"}]");
        assertEquals(List.of("alice", "bob"), client(Optional.of(TOKEN)).assignable(REPO));
        assertEquals("per_page=100", lastQuery);
    }

    @Test
    void reassignAddsAndRemovesOnlyTheChangedLogins() throws IOException {
        reply("POST", ASSIGNEES, 201, "{\"assignees\":[{\"login\":\"alice\"},{\"login\":\"bob\"}]}");
        reply("DELETE", ASSIGNEES, 200, "{\"assignees\":[{\"login\":\"alice\"}]}");
        client(Optional.of(TOKEN)).reassign(REPO, 42, List.of("alice", "bob"), List.of("carol"));
        assertEquals(List.of("POST " + ASSIGNEES, "DELETE " + ASSIGNEES), requests);
        assertEquals("{\"assignees\":[\"carol\"]}", lastBody);
    }

    @Test
    void reassignSendsTheAddedLoginsInOneRequest() throws IOException {
        reply("POST", ASSIGNEES, 201, "{\"assignees\":[{\"login\":\"Alice\"},{\"login\":\"bob\"}]}");
        client(Optional.of(TOKEN)).reassign(REPO, 42, List.of("alice", "bob"), List.of());
        assertEquals(List.of("POST " + ASSIGNEES), requests);
        assertEquals("{\"assignees\":[\"alice\",\"bob\"]}", lastBody);
    }

    @Test
    void aLoginGitHubSilentlyDoesNotAssignIsReported() {
        reply("POST", ASSIGNEES, 201, "{\"assignees\":[{\"login\":\"alice\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).reassign(REPO, 42, List.of("alice", "mallory"), List.of()));
        assertEquals("GitHub did not assign #42 to mallory", failure.getMessage());
    }

    @Test
    void aLoginGitHubKeepsAfterTheRemovalIsReported() {
        reply("DELETE", ASSIGNEES, 200, "{\"assignees\":[{\"login\":\"bob\"}]}");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).reassign(REPO, 42, List.of(), List.of("bob")));
        assertEquals("GitHub did not remove bob from #42", failure.getMessage());
    }

    private static final String REVIEW_REQUESTS = PULL + "/requested_reviewers";

    @Test
    void thePullRequestListsTheUsersThenTheTeamsAskedToReviewIt() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","user":{"login":"alice"},
                 "head":{"ref":"feature","sha":"abc123"},"base":{"ref":"main"},
                 "requested_reviewers":[{"login":"bob"}],"requested_teams":[{"slug":"core","name":"Core"}]}""");

        assertEquals(
                List.of("bob", "octocat/core"),
                client(Optional.of(TOKEN)).pull(REPO, 42).reviewRequests());
    }

    @Test
    void requestReviewsAsksUsersAndTeamsThenWithdrawsTheRemovedOnes() throws IOException {
        reply("POST", REVIEW_REQUESTS, 201, """
                {"requested_reviewers":[{"login":"Bob"},{"login":"carol"}],"requested_teams":[{"slug":"core"}]}""");
        reply("DELETE", REVIEW_REQUESTS, 200, """
                {"requested_reviewers":[{"login":"Bob"}],"requested_teams":[{"slug":"core"}]}""");

        client(Optional.of(TOKEN))
                .requestReviews(REPO, 42, List.of("bob", "octocat/core"), List.of("carol", "octocat/docs"));

        assertEquals(List.of("POST " + REVIEW_REQUESTS, "DELETE " + REVIEW_REQUESTS), requests);
        assertEquals("{\"reviewers\":[\"carol\"],\"team_reviewers\":[\"docs\"]}", lastBody);
    }

    @Test
    void aReviewerGitHubSilentlyDoesNotAskIsReported() {
        reply("POST", REVIEW_REQUESTS, 201, "{\"requested_reviewers\":[{\"login\":\"bob\"}]}");

        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).requestReviews(REPO, 42, List.of("bob", "octocat/core"), List.of()));

        assertEquals("GitHub did not ask octocat/core to review #42", failure.getMessage());
        assertEquals("{\"reviewers\":[\"bob\"],\"team_reviewers\":[\"core\"]}", lastBody);
    }

    @Test
    void theTeamsOfTheRepositoryAreNamedWithTheirOwner() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/teams", 200, "[{\"slug\":\"core\"},{\"slug\":\"docs\"}]");

        assertEquals(
                List.of("octocat/core", "octocat/docs"),
                client(Optional.of(TOKEN)).reviewerTeams(REPO));
    }

    @Test
    void theTeamsAreReadPastTheFirstPageWhichIsAskedOnce() throws IOException {
        String teams = "/repos/octocat/gh-luna/teams";
        reply("GET", teams + "?per_page=100", 200, "[{\"slug\":\"core\"}]");
        reply("GET", teams + "?per_page=100&page=2", 200, "[{\"slug\":\"docs\"}]");
        links.put(
                "GET " + teams,
                "<http://127.0.0.1" + teams + "?per_page=100&page=2>; rel=\"next\", <http://127.0.0.1" + teams
                        + "?per_page=100&page=2>; rel=\"last\"");

        assertEquals(
                List.of("octocat/core", "octocat/docs"),
                client(Optional.of(TOKEN)).reviewerTeams(REPO));
        assertEquals(List.of("GET " + teams, "GET " + teams), requests);
    }

    @Test
    void aRepositoryWhoseTeamsGitHubDoesNotListHasNone() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/teams", 403, "{\"message\":\"Must have admin rights\"}");

        assertEquals(List.of(), client(Optional.of(TOKEN)).reviewerTeams(REPO));
    }

    @Test
    void closeSendsAStateChangeWithoutMerging() throws IOException {
        reply("PATCH", PULL, 200, "{\"state\":\"closed\"}");
        client(Optional.of(TOKEN)).close(REPO, 42);
        assertEquals(List.of("PATCH " + PULL), requests);
        assertEquals("{\"state\":\"closed\"}", lastBody);
    }

    @Test
    void reopenSendsAStateChangeToOpen() throws IOException {
        reply("PATCH", PULL, 200, "{\"state\":\"open\"}");
        client(Optional.of(TOKEN)).reopen(REPO, 42);
        assertEquals(List.of("PATCH " + PULL), requests);
        assertEquals("{\"state\":\"open\"}", lastBody);
    }

    @Test
    void mergeSendsTheHeadItWasShownAndReturnsGitHubsMessage() throws IOException {
        reply(
                "PUT",
                PULL + "/merge",
                200,
                "{\"sha\":\"def\",\"merged\":true,\"message\":\"Pull Request successfully merged\"}");
        String message = client(Optional.of(TOKEN)).merge(REPO, 42, "abc123", MergeMethod.MERGE);
        assertEquals("Pull Request successfully merged", message);
        assertEquals("{\"sha\":\"abc123\",\"merge_method\":\"merge\"}", lastBody);
    }

    @Test
    void mergeSendsTheChosenMethod() throws IOException {
        reply("PUT", PULL + "/merge", 200, "{\"merged\":true}");
        assertEquals("Merged #42", client(Optional.of(TOKEN)).merge(REPO, 42, "abc123", MergeMethod.SQUASH));
        assertEquals("{\"sha\":\"abc123\",\"merge_method\":\"squash\"}", lastBody);
    }

    @Test
    void mergeSettingsReadWhatTheRepositoryAllows() throws IOException {
        reply("GET", "/repos/octocat/gh-luna", 200, """
                {"allow_merge_commit":false,"allow_squash_merge":true,"allow_rebase_merge":true,
                 "allow_auto_merge":true}""");
        assertEquals(
                new MergeSettings(Set.of(MergeMethod.SQUASH, MergeMethod.REBASE), true),
                client(Optional.of(TOKEN)).mergeSettings(REPO));
    }

    @Test
    void mergeSettingsHiddenFromAUserWhoCannotPushOfferEveryMethod() throws IOException {
        reply("GET", "/repos/octocat/gh-luna", 200, "{\"allow_forking\":true}");
        assertEquals(MergeSettings.UNKNOWN, client(Optional.of(TOKEN)).mergeSettings(REPO));
    }

    @Test
    void autoMergeOnIsReadWithItsMethod() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"t","state":"open","mergeable":true,"mergeable_state":"blocked",
                 "auto_merge":{"merge_method":"squash"},
                 "user":{"login":"alice"},"head":{"ref":"h","sha":"s"},"base":{"ref":"main"}}""");
        assertEquals(
                Optional.of(MergeMethod.SQUASH),
                client(Optional.of(TOKEN)).pull(REPO, 42).autoMerge());
    }

    @Test
    void enableAutoMergeSendsTheMethodAndTheHeadItWasShown() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{\"enablePullRequestAutoMerge\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).enableAutoMerge(REPO, 42, "abc123", MergeMethod.REBASE);
        assertTrue(lastBody.contains("enablePullRequestAutoMerge"), lastBody);
        assertTrue(
                lastBody.contains("\"variables\":{\"id\":\"PR_abc\",\"method\":\"REBASE\",\"head\":\"abc123\"}")
                        || (lastBody.contains("\"id\":\"PR_abc\"")
                                && lastBody.contains("\"method\":\"REBASE\"")
                                && lastBody.contains("\"head\":\"abc123\"")),
                lastBody);
    }

    @Test
    void aRefusedAutoMergeCarriesGitHubsReason() {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Pull request is in clean status\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).enableAutoMerge(REPO, 42, "abc123", MergeMethod.MERGE));
        assertEquals("Pull request is in clean status", failure.getMessage());
    }

    @Test
    void disableAutoMergeNamesThePullRequestById() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).disableAutoMerge(REPO, 42);
        assertTrue(lastBody.contains("disablePullRequestAutoMerge"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
    }

    @Test
    void markReadyNamesThePullRequestById() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).markReady(REPO, 42);
        assertTrue(lastBody.contains("markPullRequestReadyForReview"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
    }

    @Test
    void convertToDraftNamesThePullRequestById() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).convertToDraft(REPO, 42);
        assertTrue(lastBody.contains("convertPullRequestToDraft"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
    }

    @Test
    void revertNamesThePullRequestByIdAndAnswersTheNewOne() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"revertPullRequest\":{\"revertPullRequest\":{\"number\":57,"
                        + "\"title\":\"Revert \\\"Add the thing\\\"\",\"url\":\"https://github.com/octocat/gh-luna/pull/57\"}}}}");
        assertEquals(
                new PullClient.Reverted(57, "Revert \"Add the thing\"", "https://github.com/octocat/gh-luna/pull/57"),
                client(Optional.of(TOKEN)).revert(REPO, 42));
        assertTrue(lastBody.contains("revertPullRequest"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
    }

    @Test
    void aRevertWithoutANewPullRequestFails() {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{\"revertPullRequest\":null}}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).revert(REPO, 42));
        assertEquals("GitHub did not say which pull request reverts #42", failure.getMessage());
    }

    @Test
    void updateBranchRebasesOnlyTheHeadTheUserSaw() throws IOException {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).updateBranch(REPO, 42, "abc123", UpdateMethod.REBASE);
        assertTrue(lastBody.contains("updatePullRequestBranch"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"PR_abc\""), lastBody);
        assertTrue(lastBody.contains("\"method\":\"REBASE\""), lastBody);
        assertTrue(lastBody.contains("\"head\":\"abc123\""), lastBody);
    }

    @Test
    void updateBranchWithoutAHeadShaSendsNothing() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client(Optional.of(TOKEN)).updateBranch(REPO, 42, "", UpdateMethod.MERGE));
        assertTrue(requests.isEmpty());
    }

    /** GraphQL's answer for the head branch of #42: {@code feature} of alice's fork, at {@code sha}. */
    private static String headRef(String sha) {
        return """
                {"data":{"repository":{"pullRequest":{"viewerCanDeleteHeadRef":true,"headRef":{"id":"REF_1",\
                "name":"feature","target":{"oid":"%s"},"branchProtectionRule":null,"rules":{"nodes":[]},\
                "associatedPullRequests":{"totalCount":0},"repository":{"nameWithOwner":"alice/gh-luna",\
                "defaultBranchRef":{"name":"main"},"pullRequests":{"totalCount":0}}}}}}}""".formatted(sha);
    }

    @Test
    void headBranchReadsWhatDecidesItsDeletion() throws IOException {
        reply("POST", "/graphql", 200, headRef("abc123"));
        HeadBranch branch = client(Optional.of(TOKEN)).headBranch(REPO, 42, "feature");
        assertEquals(
                new HeadBranch.Present(
                        "REF_1", "feature", new RepoRef("alice", "gh-luna"), "abc123", true, false, false, 0),
                branch);
        assertTrue(lastBody.contains("\"branch\":\"feature\""), lastBody);
        assertTrue(lastBody.contains("\"number\":42"), lastBody);
    }

    @Test
    void aDeletionRuleOrAnOpenPullRequestKeepsTheBranch() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"pullRequest":{"viewerCanDeleteHeadRef":true,"headRef":{"id":"REF_1",\
                "name":"main","target":{"oid":"abc123"},"branchProtectionRule":null,\
                "rules":{"nodes":[{"type":"PULL_REQUEST"},{"type":"DELETION"}]},\
                "associatedPullRequests":{"totalCount":1},"repository":{"nameWithOwner":"octocat/gh-luna",\
                "defaultBranchRef":{"name":"main"},"pullRequests":{"totalCount":2}}}}}}}""");
        HeadBranch.Present branch = assertInstanceOf(
                HeadBranch.Present.class, client(Optional.of(TOKEN)).headBranch(REPO, 42, "main"));
        assertTrue(branch.protectedBranch());
        assertTrue(branch.defaultBranch());
        assertEquals(3, branch.openPulls());
    }

    @Test
    void aDeletedHeadBranchIsGone() throws IOException {
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"repository\":{\"pullRequest\":{\"viewerCanDeleteHeadRef\":false,\"headRef\":null}}}}");
        assertEquals(HeadBranch.GONE, client(Optional.of(TOKEN)).headBranch(REPO, 42, "feature"));
    }

    @Test
    void deleteHeadBranchDeletesTheRefItReadAgain() throws IOException {
        reply(
                "GET",
                PULL,
                200,
                "{\"number\":42,\"merged_at\":\"2026-12-01T10:00:00Z\",\"state\":\"closed\","
                        + "\"head\":{\"ref\":\"feature\",\"sha\":\"abc123\"}}");
        reply("POST", "/graphql", 200, headRef("abc123"));
        HeadBranch.Present deleted = client(Optional.of(TOKEN)).deleteHeadBranch(REPO, 42, "abc123");
        assertEquals("feature", deleted.name());
        assertTrue(lastBody.contains("deleteRef"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"REF_1\""), lastBody);
    }

    @Test
    void aBranchWithNewCommitsIsNotDeleted() {
        reply(
                "GET",
                PULL,
                200,
                "{\"number\":42,\"merged_at\":\"2026-12-01T10:00:00Z\",\"state\":\"closed\","
                        + "\"head\":{\"ref\":\"feature\",\"sha\":\"abc123\"}}");
        reply("POST", "/graphql", 200, headRef("def456"));
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).deleteHeadBranch(REPO, 42, "abc123"));
        assertTrue(failure.getMessage().contains("new commits"), failure.getMessage());
        assertFalse(lastBody.contains("deleteRef"), lastBody);
    }

    @Test
    void theBranchOfAnOpenPullRequestIsNotDeleted() {
        reply("GET", PULL, 200, "{\"number\":42,\"state\":\"open\",\"head\":{\"ref\":\"feature\",\"sha\":\"abc123\"}}");
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).deleteHeadBranch(REPO, 42, "abc123"));
        assertFalse(requests.stream().anyMatch(request -> request.contains("graphql")), requests.toString());
    }

    @Test
    void aRefusedBranchUpdateCarriesGitHubsReason() {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Rebase failed: conflicts\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).updateBranch(REPO, 42, "abc123", UpdateMethod.REBASE));
        assertEquals("Rebase failed: conflicts", failure.getMessage());
    }

    @Test
    void aRefusedDraftChangeCarriesGitHubsReason() {
        reply("GET", PULL, 200, "{\"number\":42,\"node_id\":\"PR_abc\"}");
        reply(
                "POST",
                "/graphql",
                200,
                "{\"errors\":[{\"message\":\"Draft pull requests are not supported in this repository.\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).convertToDraft(REPO, 42));
        assertEquals("Draft pull requests are not supported in this repository.", failure.getMessage());
    }

    @Test
    void aRefusedMergeCarriesGitHubsReason() {
        reply("PUT", PULL + "/merge", 405, "{\"message\":\"Pull Request is not mergeable\"}");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).merge(REPO, 42, "abc123", MergeMethod.MERGE));
        assertEquals("Pull Request is not mergeable", failure.getMessage());
    }

    @Test
    void aRejectedTokenIsReportedAsSuch() {
        reply("GET", PULL, 401, "{\"message\":\"Bad credentials\"}");
        assertThrows(ViewerClient.RejectedTokenException.class, () -> load(client(Optional.of(TOKEN)), REPO, 42));
    }

    @Test
    void withoutATokenNothingIsSent() {
        assertThrows(SignInRequired.class, () -> load(client(Optional.empty()), REPO, 42));
        assertTrue(requests.isEmpty());
    }

    @Test
    void anErrorNeverContainsTheToken() {
        reply("PUT", PULL + "/merge", 500, "");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).merge(REPO, 42, "abc123", MergeMethod.MERGE));
        assertFalse(failure.getMessage().contains("fake-test-token"), failure.getMessage());
        assertEquals("GitHub answered HTTP 500 for /repos/octocat/gh-luna/pulls/42/merge", failure.getMessage());
    }

    @Test
    void thePullRequestNamesTheRepositoryOfItsHeadBranchUnlessTheForkIsDeleted() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","user":{"login":"alice"},
                 "head":{"ref":"feature","sha":"abc123","repo":{"full_name":"alice/gh-luna"}},"base":{"ref":"main"}}
                """);
        assertEquals(
                Optional.of(new RepoRef("alice", "gh-luna")),
                client(Optional.of(TOKEN)).pull(REPO, 42).headRepo());
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","user":{"login":"alice"},
                 "head":{"ref":"feature","sha":"abc123","repo":null},"base":{"ref":"main"}}
                """);
        assertEquals(Optional.empty(), client(Optional.of(TOKEN)).pull(REPO, 42).headRepo());
    }

    @Test
    void thePullRequestCarriesItsDescription() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","user":{"login":"alice"},
                 "body":"## Why\\nIt was missing","head":{"ref":"feature","sha":"abc123"},"base":{"ref":"main"}}
                """);
        assertEquals(
                "## Why\nIt was missing",
                client(Optional.of(TOKEN)).pull(REPO, 42).body());
    }

    @Test
    void aPullRequestWithoutADescriptionHasAnEmptyBody() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","user":{"login":"alice"},"body":null,
                 "head":{"ref":"feature","sha":"abc123"},"base":{"ref":"main"}}
                """);
        assertEquals("", client(Optional.of(TOKEN)).pull(REPO, 42).body());
    }

    @Test
    void filesListsEachChangedFileWithItsPatch() throws IOException {
        reply("GET", PULL + "/files", 200, """
                [{"filename":"src/App.java","status":"modified","additions":2,"deletions":1,
                  "patch":"@@ -1,2 +1,3 @@\\n-old\\n+new\\n+more"},
                 {"filename":"logo.png","status":"added","additions":0,"deletions":0},
                 {"filename":"b.txt","previous_filename":"a.txt","status":"renamed","additions":0,"deletions":0}]
                """);
        List<FileDiff> files = client(Optional.of(TOKEN)).files(REPO, 42);
        assertEquals(3, files.size());
        assertEquals(
                new FileDiff("src/App.java", "", "modified", 2, 1, Optional.of("@@ -1,2 +1,3 @@\n-old\n+new\n+more")),
                files.get(0));
        assertTrue(files.get(1).patch().isEmpty());
        assertEquals("a.txt", files.get(2).previousPath());
    }

    @Test
    void baseChangesFindTheMergeBaseThenWhatTheBaseBranchChangedSince() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/main...abc123", 200, """
                {"base_commit":{"sha":"tip1"},"merge_base_commit":{"sha":"mb1"},"files":[]}
                """);
        reply("GET", "/repos/octocat/gh-luna/compare/mb1...tip1", 200, """
                {"files":[{"filename":"src/App.java","status":"modified","additions":1,"deletions":1}]}
                """);

        PullClient.BaseChanges changes = client(Optional.of(TOKEN)).baseChanges(REPO, "main", "abc123");

        assertEquals("mb1", changes.mergeBase());
        assertEquals("tip1", changes.tip());
        assertEquals(
                List.of("src/App.java"),
                changes.files().stream().map(FileDiff::path).toList());
        assertTrue(changes.complete());
        assertEquals("per_page=1", lastQuery);
    }

    @Test
    void compareReadsTheStandingTheCommitsNewestFirstAndTheFiles() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/v1.0...feat%2Fx", 200, """
                {"status":"diverged","ahead_by":2,"behind_by":5,"total_commits":2,
                 "base_commit":{"sha":"base1"},
                 "commits":[
                   {"sha":"old1","commit":{"message":"Older","author":{"name":"A","date":"2026-12-01T10:00:00Z"}}},
                   {"sha":"new2","commit":{"message":"Newer","author":{"name":"B","date":"2026-12-02T10:00:00Z"}}}],
                 "files":[{"filename":"src/App.java","status":"modified","additions":1,"deletions":1}]}
                """);

        Comparison comparison = client(Optional.of(TOKEN)).compare(REPO, "v1.0", "feat/x");

        assertEquals(Comparison.Status.DIVERGED, comparison.status());
        assertEquals(2, comparison.ahead());
        assertEquals(5, comparison.behind());
        assertEquals(2, comparison.total());
        assertEquals("base1", comparison.baseSha());
        // GitHub lists a comparison oldest first: the popup lists it newest first, as the history does
        assertEquals(
                List.of("new2", "old1"),
                comparison.commits().stream().map(Commit::sha).toList());
        assertEquals(Optional.of("new2"), comparison.headSha());
        assertEquals(
                List.of("src/App.java"),
                comparison.files().stream().map(FileDiff::path).toList());
        assertFalse(comparison.filesCut());
        assertNull(lastQuery, "asked without a page, GitHub lists the newest commits");
    }

    @Test
    void compareCommitsReadsOnePageOfTheComparisonOldestFirst() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/base1...new2", 200, """
                {"commits":[
                   {"sha":"a","commit":{"message":"A","author":{"name":"A","date":"2026-12-01T10:00:00Z"}}},
                   {"sha":"b","commit":{"message":"B","author":{"name":"B","date":"2026-12-02T10:00:00Z"}}}]}
                """);

        List<Commit> page = client(Optional.of(TOKEN)).compareCommits(REPO, "base1", "new2", 3);

        assertEquals("per_page=100&page=3", lastQuery);
        assertEquals(List.of("a", "b"), page.stream().map(Commit::sha).toList());
    }

    @Test
    void compareReportsGitHubsReason() {
        reply("GET", "/repos/octocat/gh-luna/compare/main...nope", 404, "{\"message\":\"Not Found\"}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).compare(REPO, "main", "nope"));

        assertTrue(failure.getMessage().contains("Not Found"), failure.getMessage());
    }

    @Test
    void baseChangesSayWhenGitHubListedOnlyPartOfTheFiles() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/main...abc123", 200, """
                {"base_commit":{"sha":"tip1"},"merge_base_commit":{"sha":"mb1"}}
                """);
        StringBuilder files = new StringBuilder();
        for (int index = 0; index < PullClient.COMPARE_FILE_LIMIT; index++) {
            files.append(index == 0 ? "" : ",")
                    .append("{\"filename\":\"f")
                    .append(index)
                    .append("\"}");
        }
        reply("GET", "/repos/octocat/gh-luna/compare/mb1...tip1", 200, "{\"files\":[" + files + "]}");

        assertFalse(
                client(Optional.of(TOKEN)).baseChanges(REPO, "main", "abc123").complete());
    }

    @Test
    void fileAtReadsOneVersionAndAMissingFileIsEmpty() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/contents/docs/my%20notes.md", 200, "line one\n");
        PullClient client = client(Optional.of(TOKEN));

        assertEquals(Optional.of("line one\n"), client.fileAt(REPO, "docs/my notes.md", "abc123"));
        assertEquals("ref=abc123", lastQuery);
        assertEquals(Optional.empty(), client.fileAt(REPO, "gone.txt", "abc123"));
    }

    @Test
    void commitsListsEachCommitWithItsHeadlineAndAuthor() throws IOException {
        reply("GET", PULL + "/commits", 200, """
                [{"sha":"0123456789abcdef","author":{"login":"alice"},
                  "commit":{"message":"Add the thing\\n\\nWith a body","author":{"name":"Alice A","date":"2026-12-01T10:00:00Z"}}},
                 {"sha":"fedcba9876543210","author":null,
                  "commit":{"message":"Fix it","author":{"name":"Bob B"}}}]
                """);
        List<Commit> commits = client(Optional.of(TOKEN)).commits(REPO, 42);
        assertEquals(
                List.of(
                        new Commit("fedcba9876543210", "Fix it", "Bob B", Instant.EPOCH),
                        new Commit("0123456789abcdef", "Add the thing", "alice", Instant.parse("2026-12-01T10:00:00Z"))
                                .withBody("With a body")),
                commits,
                "GitHub lists them oldest first: the newest comes first");
        assertEquals("0123456", commits.get(1).shortSha());
    }

    @Test
    void commitsOfALongPullRequestAreItsNewestHundredNewestFirst() throws IOException {
        // 250 commits, GitHub's limit, in pages of 100 oldest first: c0 the oldest, c249 the newest
        String path = PULL + "/commits";
        String base = "http://127.0.0.1:" + server.getAddress().getPort() + path + "?per_page=100&page=";
        links.put("GET " + path, "<" + base + "2>; rel=\"next\", <" + base + "3>; rel=\"last\"");
        reply("GET", path, 200, commitPage(0, 100));
        reply("GET", path + "?per_page=100&page=2", 200, commitPage(100, 100));
        reply("GET", path + "?per_page=100&page=3", 200, commitPage(200, 50));

        List<Commit> commits = client(Optional.of(TOKEN)).commits(REPO, 42);

        assertEquals(100, commits.size());
        assertEquals("c249", commits.getFirst().sha(), "the newest commit first");
        assertEquals("c150", commits.getLast().sha(), "down to the hundredth newest");
    }

    /** {@code count} commits named from {@code c<from>}, oldest first as GitHub lists them. */
    private static String commitPage(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(i -> "{\"sha\":\"c" + i + "\",\"commit\":{\"message\":\"Commit " + i
                        + "\",\"author\":{\"name\":\"A\"}}}")
                .collect(Collectors.joining(",", "[", "]"));
    }

    @Test
    void commitsSayWhetherEachIsSignedAndWhyGitHubDoesNotVerifyIt() throws IOException {
        reply("GET", PULL + "/commits", 200, """
                [{"sha":"a1","commit":{"message":"Signed","author":{"name":"A"},
                  "verification":{"verified":true,"reason":"valid","signature":"-----BEGIN PGP"}}},
                 {"sha":"b2","commit":{"message":"Unknown key","author":{"name":"B"},
                  "verification":{"verified":false,"reason":"unknown_key","signature":"-----BEGIN PGP"}}},
                 {"sha":"c3","commit":{"message":"Plain","author":{"name":"C"},
                  "verification":{"verified":false,"reason":"unsigned","signature":null}}},
                 {"sha":"d4","commit":{"message":"Not said","author":{"name":"D"}}}]
                """);

        List<Commit> commits = client(Optional.of(TOKEN)).commits(REPO, 42);

        assertEquals(
                List.of(
                        Optional.<Signature>empty(),
                        Optional.of(Signature.UNSIGNED),
                        Optional.of(Signature.unverified("unknown_key")),
                        Optional.of(Signature.VERIFIED)),
                commits.stream().map(Commit::signature).toList());
        assertEquals(
                "Unverified: the key is on no GitHub account",
                commits.get(2).signature().orElseThrow().describe());
    }

    @Test
    void branchCommitsReadsOnePageOfTheBranchNewestFirstAndSaysWhetherMoreFollow() throws IOException {
        String path = "/repos/octocat/gh-luna/commits";
        reply("GET", path, 200, """
                [{"sha":"0123456789abcdef","author":{"login":"alice"},
                  "parents":[{"sha":"aaa"},{"sha":"bbb"}],
                  "commit":{"message":"Newest\\n\\nbody","author":{"name":"Alice A","date":"2026-12-01T10:00:00Z"}}}]
                """);
        links.put(
                "GET " + path,
                "<https://api.github.com/x?page=3>; rel=\"next\", <https://api.github.com/x?page=9>; rel=\"last\"");

        PullClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "feat/a b", 2);

        assertEquals("sha=feat%2Fa+b&per_page=100&page=2", lastQuery);
        assertEquals(
                List.of(new Commit("0123456789abcdef", "Newest", "alice", Instant.parse("2026-12-01T10:00:00Z"))
                        .withParents(List.of("aaa", "bbb"))
                        .withBody("body")),
                page.commits());
        assertTrue(page.more());
    }

    @Test
    void searchCommitsAsksForTheWordsInARowInTheRepository() throws IOException {
        String path = "/search/commits";
        reply("GET", path, 200, """
                {"total_count":1,"items":[{"sha":"a1","commit":{"message":"Fix\\n\\nwhy",
                  "author":{"name":"A","date":"2026-01-01T00:00:00Z"}}}]}""");
        links.put("GET " + path, "<https://api.github.com/x?page=2>; rel=\"next\"");

        PullClient.CommitPage page = client(Optional.of(TOKEN)).searchCommits(REPO, "fix \"author:x", 1);

        assertEquals(
                "q=%22fix++author%3Ax%22+repo%3Aoctocat%2Fgh-luna&sort=committer-date&order=desc&per_page=100&page=1",
                lastQuery);
        assertEquals("why", page.commits().getFirst().body());
        assertTrue(page.more());
        assertFalse(client(Optional.of(TOKEN))
                .searchCommits(REPO, "fix", PullClient.SEARCH_PAGES)
                .more());
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).searchCommits(REPO, "\"", 1));
    }

    @Test
    void commitsByShaLeavesOutTheOnesGitHubDoesNotKnow() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"c0":{"oid":"a1","message":"One\\n\\nmore","authoredDate":"2026-01-01T00:00:00Z",
                  "author":{"name":"A","user":{"login":"alice"}},"parents":{"nodes":[{"oid":"p1"}]},
                  "comments":{"totalCount":2}},"c1":null}}}""");

        assertEquals(
                List.of(new Commit("a1", "One", "alice", Instant.parse("2026-01-01T00:00:00Z"))
                        .withComments(2)
                        .withParents(List.of("p1"))
                        .withBody("more")),
                client(Optional.of(TOKEN)).commitsBySha(REPO, List.of("a1", "b2")));
    }

    @Test
    void aPageOfTagsNamesTheNextOne() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":true,"endCursor":"c9"},"nodes":[
                  {"name":"v1","target":{"__typename":"Commit","oid":"c1"}}]}}}}""");

        PullClient.TagPage page = client(Optional.of(TOKEN)).tags(REPO, Optional.of("c8"));

        assertEquals(Optional.of("c9"), page.next());
        assertTrue(lastBody.contains("\"after\":\"c8\""), lastBody);
    }

    @Test
    void branchCommitsHasNoMoreOnTheLastPage() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits", 200, "[]");

        PullClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1);

        assertEquals(List.of(), page.commits());
        assertFalse(page.more());
    }

    @Test
    void branchCommitsCountTheCommentsOfEachCommit() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits", 200, """
                [{"sha":"a1","commit":{"message":"One","comment_count":3,"author":{"name":"A","date":"2026-01-01T00:00:00Z"}}},
                 {"sha":"b2","commit":{"message":"Two","author":{"name":"B","date":"2026-01-01T00:00:00Z"}}}]
                """);

        PullClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1);

        assertEquals(
                List.of(3, 0), page.commits().stream().map(Commit::comments).toList());
    }

    @Test
    void editCommitCommentSendsOnlyTheNewText() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/comments/7", 200, "{}");
        client(Optional.of(TOKEN)).editCommitComment(REPO, 7, "Better");
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/comments/7"), requests);
        assertEquals("{\"body\":\"Better\"}", lastBody);
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).editCommitComment(REPO, 7, ""));
    }

    @Test
    void branchCommitsReportsGitHubsReason() {
        reply("GET", "/repos/octocat/gh-luna/commits", 409, "{\"message\":\"Git Repository is empty.\"}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1));

        assertTrue(failure.getMessage().contains("Git Repository is empty."), failure.getMessage());
        assertFalse(failure.getMessage().contains("sha="), failure.getMessage());
    }

    @Test
    void branchesCountHowFarEachBranchIsAheadOfAndBehindTheDefaultBranch() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":false},"nodes":[
                  {"name":"main","target":{"committedDate":"2026-01-01T00:00:00Z"},
                   "compare":{"aheadBy":0,"behindBy":0}},
                  {"name":"feat/x","target":{"committedDate":"2026-02-01T00:00:00Z"},
                   "compare":{"aheadBy":4,"behindBy":2}},
                  {"name":"orphan","compare":null}]}}}}""");

        PullClient.BranchPage page = client(Optional.of(TOKEN)).branches(REPO, "main");

        // The branch is the base of GitHub's comparison: aheadBy counts what the default branch has over it
        assertEquals(
                List.of(
                        new Branch("feat/x", Optional.of(new Branch.Gap(2, 4))),
                        new Branch("main", Optional.of(new Branch.Gap(0, 0))),
                        new Branch("orphan", Optional.empty())),
                page.branches(),
                "the latest commit first, though GitHub lists branches by name");
        assertEquals(PullClient.BranchPage.Cut.NOTHING, page.cut());
        assertEquals(1, requests.size(), "one page of branches takes one request");
        assertTrue(lastBody.contains("refs/heads/"), lastBody);
        assertTrue(lastBody.contains("\"base\":\"main\""), lastBody);
        assertTrue(lastBody.contains("\"limit\":100"), lastBody);
    }

    @Test
    void branchesReportGitHubsReason() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).branches(REPO, "main"));

        assertEquals("Could not resolve to a Repository", failure.getMessage());
    }

    @Test
    void tagsNameTheCommitEachPointsToThroughItsAnnotation() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":true,"endCursor":"c1"},"nodes":[
                  {"name":"v2.0.0","target":{"__typename":"Tag","oid":"tag1",
                    "tagger":{"date":"2026-12-01T10:00:00Z"},"target":{"oid":"c2"}}},
                  {"name":"v1.0.0","target":{"__typename":"Commit","oid":"c1",
                    "committedDate":"2026-01-01T10:00:00Z"}},
                  {"name":"tree","target":{"__typename":"Tag","oid":"tag2","tagger":null,"target":{}}},
                  {"name":"","target":{"__typename":"Commit","oid":"c3"}}]}}}}""");

        Tag.Page page = client(Optional.of(TOKEN)).tags(REPO);

        assertEquals(
                List.of(
                        Tag.onGitHub("v2.0.0", "c2", Optional.of(Instant.parse("2026-12-01T10:00:00Z")), true),
                        Tag.onGitHub("v1.0.0", "c1", Optional.of(Instant.parse("2026-01-01T10:00:00Z")), false)),
                page.tags());
        assertTrue(page.more());
        assertTrue(lastBody.contains("refs/tags/"), lastBody);
        assertTrue(lastBody.contains("TAG_COMMIT_DATE"), lastBody);
    }

    @Test
    void tagsReportGitHubsReason() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).tags(REPO));

        assertEquals("Could not resolve to a Repository", failure.getMessage());
    }

    @Test
    void closingIssuesListsTheIssuesAPullRequestCloses() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"nodes":[
                  {"number":7,"title":"Crash on start","state":"OPEN",
                   "url":"https://github.com/octocat/gh-luna/issues/7","repository":{"nameWithOwner":"octocat/gh-luna"}},
                  {"number":3,"title":"Upstream bug","state":"CLOSED",
                   "url":"https://github.com/octocat/other/issues/3","repository":{"nameWithOwner":"octocat/other"}}
                ]}}}}}""");
        List<Linked> links = client(Optional.of(TOKEN)).closingIssues(REPO, 42);
        assertEquals(
                List.of(
                        new Linked(
                                WorkItem.Kind.ISSUE,
                                REPO,
                                7,
                                "Crash on start",
                                WorkItem.State.OPEN,
                                "https://github.com/octocat/gh-luna/issues/7"),
                        new Linked(
                                WorkItem.Kind.ISSUE,
                                new RepoRef("octocat", "other"),
                                3,
                                "Upstream bug",
                                WorkItem.State.CLOSED,
                                "https://github.com/octocat/other/issues/3")),
                links);
        assertTrue(lastBody.contains("closingIssuesReferences"), lastBody);
        assertTrue(lastBody.contains("\"number\":42"), lastBody);
        assertTrue(lastBody.contains("\"owner\":\"octocat\""), lastBody);
        assertEquals("octocat/other#3", links.get(1).reference(REPO));
        assertEquals("#7", links.get(0).reference(REPO));
    }

    private static String linkedNodes(int from, int to, String state) {
        StringBuilder nodes = new StringBuilder();
        for (int number = from; number <= to; number++) {
            nodes.append(number == from ? "" : ",")
                    .append("{\"number\":%d,\"title\":\"t\",\"state\":\"%s\",\"url\":\"u\",".formatted(number, state))
                    .append("\"repository\":{\"nameWithOwner\":\"octocat/gh-luna\"}}");
        }
        return nodes.toString();
    }

    @Test
    void issueLinksFollowTheCursorsOfEveryKindPastTheFirstPage() throws IOException {
        // The first query: 100 sub-issues and 100 closing pull requests, each with more to read
        graphqlWhen.add(Map.entry(List.of("\"after\":\"sub-1\""), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"sub-2"},"nodes":[%s]}}}}}""".formatted(linkedNodes(201, 230, "OPEN"))));
        graphqlWhen.add(Map.entry(List.of("closedByPullRequestsReferences(first: $limit, after: $after"), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"pr-2"},"nodes":[%s]}}}}}""".formatted(
                        linkedNodes(1101, 1105, "MERGED"))));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "subIssues":{"pageInfo":{"hasNextPage":true,"endCursor":"sub-1"},"nodes":[%s]},
                  "blockedBy":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blocking":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "closedByPullRequestsReferences":{"pageInfo":{"hasNextPage":true,"endCursor":"pr-1"},"nodes":[%s]}
                }}}}""".formatted(
                        linkedNodes(101, 200, "CLOSED"), linkedNodes(1001, 1100, "MERGED")));

        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);

        List<Linked> subIssues = links.stream()
                .filter(link -> link.relation() == Linked.Relation.SUB_ISSUE)
                .toList();
        assertEquals(130, subIssues.size(), "the sub-issues past the first 100 are read");
        assertEquals(230, subIssues.getLast().number());
        assertEquals(
                105,
                links.stream()
                        .filter(link -> link.relation() == Linked.Relation.CLOSED_BY)
                        .count(),
                "the closing pull requests past the first 100 are read");
        assertTrue(lastBody.contains("includeClosedPrs: true"), lastBody);
    }

    private static String mentionEvent(String type, int number, String repo, String state) {
        return ("{\"source\":{\"__typename\":\"%s\",\"number\":%d,\"title\":\"t%d\",\"state\":\"%s\","
                        + "\"url\":\"u\",\"repository\":{\"nameWithOwner\":\"%s\"}}}")
                .formatted(type, number, number, state, repo);
    }

    @Test
    void pullLinksAddTheItemsThatMentionThePullRequestOnceEach() throws IOException {
        graphqlWhen.add(Map.entry(List.of("closingIssuesReferences"), """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[%s]}}}}}""".formatted(linkedNodes(7, 7, "OPEN"))));
        graphqlWhen.add(Map.entry(List.of("timelineItems", "CROSS_REFERENCED_EVENT"), """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[%s,%s,%s,%s,%s,{}]}}}}}""".formatted(
                        mentionEvent("Issue", 7, "octocat/gh-luna", "OPEN"),
                        mentionEvent("PullRequest", 50, "octocat/gh-luna", "MERGED"),
                        mentionEvent("Issue", 3, "octocat/other", "CLOSED"),
                        mentionEvent("PullRequest", 50, "octocat/gh-luna", "MERGED"),
                        mentionEvent("PullRequest", 42, "octocat/gh-luna", "OPEN"))));

        List<Linked> links = client(Optional.of(TOKEN)).pullLinks(REPO, 42);

        assertEquals(
                List.of("CLOSES #7", "MENTIONED_IN #50", "MENTIONED_IN octocat/other#3"),
                links.stream()
                        .map(link -> link.relation() + " " + link.reference(REPO))
                        .toList(),
                "the closed issue keeps its relation, a repeated mention and the pull request itself are left out");
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.get(1).kind());
        assertEquals(WorkItem.State.MERGED, links.get(1).state());
    }

    @Test
    void issueLinksReadTheMentionsInTheSameQuery() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "subIssues":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blockedBy":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blocking":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "closedByPullRequestsReferences":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "timelineItems":{"pageInfo":{"hasNextPage":false},"nodes":[%s]}
                }}}}""".formatted(mentionEvent("Issue", 12, "octocat/gh-luna", "OPEN")));

        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);

        assertEquals(1, links.size());
        assertEquals(Linked.Relation.MENTIONED_IN, links.getFirst().relation());
        assertEquals(12, links.getFirst().number());
        assertEquals(List.of("POST /graphql"), requests, "one query reads every kind");
        assertTrue(lastBody.contains("itemTypes: [CROSS_REFERENCED_EVENT]"), lastBody);
    }

    @Test
    void mentionedReadsEveryReferenceInOneQueryAndSkipsTheMissingOnes() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{
                  "m0":{"issueOrPullRequest":{"__typename":"PullRequest","number":12,"title":"Fix","state":"MERGED",
                    "url":"https://github.com/octocat/gh-luna/pull/12","repository":{"nameWithOwner":"octocat/gh-luna"}}},
                  "m1":{"issueOrPullRequest":null},
                  "m2":{"issueOrPullRequest":{"__typename":"Issue","number":659,"title":"Upstream","state":"OPEN",
                    "url":"https://github.com/tamboui/tamboui/issues/659","repository":{"nameWithOwner":"tamboui/tamboui"}}}},
                 "errors":[{"type":"NOT_FOUND","message":"Could not resolve to an issue or pull request"}]}""");

        List<Linked> links = client(Optional.of(TOKEN))
                .mentioned(List.of(
                        new ItemRef(REPO, 12),
                        new ItemRef(REPO, 9999),
                        new ItemRef(new RepoRef("tamboui", "tamboui"), 659),
                        new ItemRef(REPO, 12)));

        assertEquals(
                List.of("#12", "tamboui/tamboui#659"),
                links.stream().map(link -> link.reference(REPO)).toList());
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.getFirst().kind());
        assertEquals(Linked.Relation.MENTIONS, links.getLast().relation());
        assertEquals(List.of("POST /graphql"), requests);
        assertTrue(lastBody.contains("\"o2\":\"tamboui\""), lastBody);
        assertFalse(lastBody.contains("m3:"), "a reference named twice is asked once: " + lastBody);
    }

    @Test
    void branchPullsKeepTheLatestFromTheClonesOwnersAcrossTheForkAndItsParent() throws IOException {
        RepoRef parent = new RepoRef("acme", "gh-luna");
        graphqlWhen.add(Map.entry(List.of("\"owner\":\"acme\""), """
                {"data":{"repository":{
                  "p0":{"nodes":[
                    {"number":7,"title":"Done","state":"MERGED","mergedAt":"2026-12-01T10:00:00Z",
                     "closedAt":"2026-12-01T10:00:00Z","createdAt":"2026-11-30T10:00:00Z","baseRefName":"main",
                     "headRefOid":"aaa","headRepositoryOwner":{"login":"Octocat"}}]},
                  "p1":{"nodes":[
                    {"number":9,"title":"Someone else's","state":"OPEN","createdAt":"2026-12-02T10:00:00Z",
                     "baseRefName":"main","headRefOid":"bbb","headRepositoryOwner":{"login":"stranger"}}]}}}}"""));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{
                  "p0":{"nodes":[
                    {"number":3,"title":"First try","state":"CLOSED","closedAt":"2026-11-01T10:00:00Z",
                     "createdAt":"2026-10-30T10:00:00Z","baseRefName":"main","headRefOid":"ccc",
                     "headRepositoryOwner":{"login":"octocat"}}]},
                  "p1":{"nodes":[]}}}}""");

        List<BranchPull> pulls = client(Optional.of(TOKEN))
                .branchPulls(List.of(REPO, parent), List.of("done", "patch-1"), Set.of("octocat"));

        BranchPull done = pulls.stream()
                .filter(pull -> pull.branch().equals("done"))
                .findFirst()
                .orElseThrow();
        assertEquals(7, done.number(), "the merge in the parent is newer than the closed one in the fork");
        assertEquals(WorkItem.State.MERGED, done.state());
        assertEquals(parent, done.repo());
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), done.at());
        assertTrue(done.sameHead("aaa"));
        assertFalse(done.sameHead("ddd"));
        assertEquals(1, pulls.size(), "another person's patch-1 is not the clone's");
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(lastBody.contains("\"b1\":\"patch-1\""), lastBody);
    }

    @Test
    void branchPullsAskInChunks() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{}}}");
        List<String> branches = IntStream.range(0, PullClient.BRANCH_PULLS_CHUNK + 1)
                .mapToObj(index -> "b" + index)
                .toList();

        assertEquals(List.of(), client(Optional.of(TOKEN)).branchPulls(List.of(REPO), branches, Set.of()));

        assertEquals(2, requests.size());
        assertEquals(
                1, bodies.stream().filter(body -> !body.contains("p1:")).count(), "the last branch is asked alone");
    }

    @Test
    void branchPullsAskEveryRepositoryAndChunkSideBySide() throws Exception {
        CountDownLatch together = new CountDownLatch(4);
        AtomicBoolean alone = new AtomicBoolean();
        byte[] answer = "{\"data\":{\"repository\":{}}}".getBytes(StandardCharsets.UTF_8);
        HttpServer slow = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            slow.setExecutor(pool);
            slow.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                together.countDown();
                try {
                    // No query is answered before all four are asked
                    if (!together.await(5, TimeUnit.SECONDS)) {
                        alone.set(true);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(200, answer.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(answer);
                }
            });
            slow.start();
            List<String> branches = IntStream.range(0, PullClient.BRANCH_PULLS_CHUNK + 1)
                    .mapToObj(index -> "b" + index)
                    .toList();

            new PullClient(
                            () -> Optional.of(TOKEN),
                            "http://127.0.0.1:" + slow.getAddress().getPort())
                    .branchPulls(List.of(REPO, new RepoRef("acme", "gh-luna")), branches, Set.of());

            assertFalse(alone.get(), "a query waited for the one before it");
        } finally {
            slow.stop(0);
        }
    }

    @Test
    void aPullRequestReadAloneAsksNothingAboutBypassingTheProtection() throws IOException {
        replyWithAFullPull();
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add the thing","state":"open","mergeable":true,"mergeable_state":"blocked",
                 "node_id":"PR_1","user":{"login":"alice"},"head":{"ref":"feature","sha":"abc123"},
                 "base":{"ref":"main"},"html_url":"https://github.com/octocat/gh-luna/pull/42"}""");

        PullRequest pull = client(Optional.of(TOKEN)).pullAlone(REPO, 42);

        assertEquals("blocked", pull.mergeState());
        assertEquals(List.of("GET " + PULL), requests);
    }

    @Test
    void mentionedAsksNothingWithoutAReference() throws IOException {
        assertEquals(List.of(), client(Optional.of(TOKEN)).mentioned(List.of()));
        assertTrue(requests.isEmpty());
    }

    @Test
    void mentionedReportsAQueryGitHubRefusedWhole() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Bad credentials\"}]}");

        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).mentioned(List.of(new ItemRef(REPO, 1))));

        assertEquals("Bad credentials", failure.getMessage());
    }

    @Test
    void closingIssuesFollowTheirCursor() throws IOException {
        graphqlWhen.add(Map.entry(List.of("\"after\":\"c-1\""), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"c-2"},"nodes":[%s]}}}}}""".formatted(linkedNodes(101, 112, "OPEN"))));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":true,"endCursor":"c-1"},"nodes":[%s]}}}}}""".formatted(linkedNodes(1, 100, "OPEN")));

        assertEquals(112, client(Optional.of(TOKEN)).closingIssues(REPO, 42).size());
    }

    @Test
    void issueLinksListTheParentTheSubIssuesThenThePullRequests() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "parent":{"number":31,"title":"Better repositories","state":"OPEN","url":"u31",
                    "repository":{"nameWithOwner":"octocat/gh-luna"}},
                  "subIssues":{"nodes":[
                    {"number":104,"title":"File explorer","state":"CLOSED","url":"u104",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]},
                  "blockedBy":{"nodes":[
                    {"number":12,"title":"Read the config","state":"OPEN","url":"u12",
                     "repository":{"nameWithOwner":"octocat/other"}}
                  ]},
                  "blocking":{"nodes":[
                    {"number":15,"title":"Ship 1.0","state":"OPEN","url":"u15",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]},
                  "duplicateOf":{"number":9,"title":"Crash on start","state":"OPEN","url":"u9",
                    "repository":{"nameWithOwner":"octocat/gh-luna"}},
                  "closedByPullRequestsReferences":{"nodes":[
                    {"number":42,"title":"Fix it","state":"MERGED","url":"u42",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}},
                    {"number":40,"title":"First try","state":"CLOSED","url":"u40",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]}}}}}""");
        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);
        assertEquals(
                List.of(
                        Linked.Relation.PARENT,
                        Linked.Relation.SUB_ISSUE,
                        Linked.Relation.BLOCKED_BY,
                        Linked.Relation.BLOCKING,
                        Linked.Relation.DUPLICATE_OF,
                        Linked.Relation.CLOSED_BY,
                        Linked.Relation.CLOSED_BY),
                links.stream().map(Linked::relation).toList());
        assertEquals(
                List.of(31, 104, 12, 15, 9, 42, 40),
                links.stream().map(Linked::number).toList());
        assertEquals(
                List.of(
                        WorkItem.State.OPEN,
                        WorkItem.State.CLOSED,
                        WorkItem.State.OPEN,
                        WorkItem.State.OPEN,
                        WorkItem.State.OPEN,
                        WorkItem.State.MERGED,
                        WorkItem.State.CLOSED),
                links.stream().map(Linked::state).toList());
        assertEquals(WorkItem.Kind.ISSUE, links.get(1).kind());
        assertEquals(WorkItem.Kind.ISSUE, links.get(2).kind());
        assertEquals(new RepoRef("octocat", "other"), links.get(2).repo());
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.get(5).kind());
        assertEquals(WorkItem.Kind.ISSUE, links.get(4).kind());
        assertTrue(lastBody.contains("duplicateOf {"), lastBody);
        assertTrue(lastBody.contains("blockedBy(first: $limit)"), lastBody);
        assertTrue(lastBody.contains("blocking(first: $limit)"), lastBody);
        assertTrue(lastBody.contains("closedByPullRequestsReferences"), lastBody);
        assertTrue(lastBody.contains("includeClosedPrs: true"), lastBody);
        assertTrue(lastBody.contains("subIssues(first: $limit)"), lastBody);
    }

    @Test
    void anIssueWithoutAParentListsOnlyWhatItHas() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"parent":null,"subIssues":{"nodes":[]},"links":{"nodes":[]}}}}}""");
        assertEquals(List.of(), client(Optional.of(TOKEN)).issueLinks(REPO, 7));
    }

    @Test
    void closingIssuesReportsGitHubsRefusal() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a PullRequest\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).closingIssues(REPO, 42));
        assertEquals("Could not resolve to a PullRequest", failure.getMessage());
    }

    @Test
    void commitFilesListsTheFilesOfOneCommit() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef", 200, """
                {"sha":"0123456789abcdef","files":[{"filename":"a.txt","status":"added","additions":1,"deletions":0,
                  "patch":"@@ -0,0 +1 @@\\n+x"}]}
                """);
        assertEquals(
                List.of(new FileDiff("a.txt", "", "added", 1, 0, Optional.of("@@ -0,0 +1 @@\n+x"))),
                client(Optional.of(TOKEN)).commitFiles(REPO, "0123456789abcdef"));
    }

    @Test
    void commitReadsTheMessageThePeopleTheParentsAndTheSignatureWithTheFiles() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef", 200, """
                {"sha":"0123456789abcdef",
                 "commit":{"message":"Fix the parser\\n\\nIt failed on empty input.\\n\\nCo-authored-by: Bob <bob@example.com>",
                   "author":{"name":"Alice","email":"alice@example.com","date":"2026-12-01T10:00:00Z"},
                   "committer":{"name":"GitHub","email":"noreply@github.com","date":"2026-12-02T11:00:00Z"},
                   "verification":{"verified":true,"reason":"valid","signature":"-----BEGIN PGP"}},
                 "author":{"login":"alice"},"committer":{"login":"web-flow"},
                 "parents":[{"sha":"aaaaaaa1111"},{"sha":"bbbbbbb2222"}],
                 "files":[{"filename":"a.txt","status":"added","additions":1,"deletions":0,"patch":"@@ -0,0 +1 @@\\n+x"}]}
                """);
        PullClient.CommitRead read = client(Optional.of(TOKEN)).commit(REPO, "0123456789abcdef");
        CommitDetail detail = read.detail();
        assertEquals("Fix the parser", detail.headline());
        assertEquals("It failed on empty input.\n\nCo-authored-by: Bob <bob@example.com>", detail.body());
        assertEquals(
                new CommitDetail.Person("Alice", "alice@example.com", "alice", Instant.parse("2026-12-01T10:00:00Z")),
                detail.author());
        assertEquals("web-flow", detail.committer().login());
        assertTrue(detail.committedByAnother());
        assertEquals(List.of("aaaaaaa1111", "bbbbbbb2222"), detail.parents());
        assertEquals(Optional.of(Signature.VERIFIED), detail.signature());
        assertEquals(
                List.of("Bob <bob@example.com>"),
                detail.coAuthors().stream().map(CommitDetail.Person::words).toList());
        assertEquals(1, read.files().size());
    }

    @Test
    void commitChecksReadTheChecksAndThePullRequestsThatContainTheCommit() {
        reply("GET", "/repos/octocat/gh-luna/commits/abc/check-runs", 200, """
                {"total_count":1,"check_runs":[{"id":7,"name":"build","status":"completed","conclusion":"failure"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/status", 200, """
                {"total_count":1,"statuses":[{"context":"ci/lint","state":"success","description":"fine"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/pulls", 200, """
                [{"number":12,"title":"Fix the parser","state":"closed","merged_at":"2026-12-03T00:00:00Z"},
                 {"number":13,"title":"Try again","state":"open","merged_at":null}]""");
        CommitChecks read = client(Optional.of(TOKEN)).commitChecks(REPO, "abc");
        assertEquals(
                List.of("build", "ci/lint"),
                read.checks().items().stream().map(Check::name).toList());
        assertEquals(
                List.of(
                        new CommitChecks.Pull(12, "Fix the parser", WorkItem.State.MERGED),
                        new CommitChecks.Pull(13, "Try again", WorkItem.State.OPEN)),
                read.pulls());
        assertEquals(Optional.empty(), read.pullsFailure());
        assertTrue(requests.contains("GET /repos/octocat/gh-luna/commits/abc/pulls"), requests.toString());
    }

    @Test
    void commitChecksKeepTheChecksWhenThePullRequestsCannotBeRead() {
        reply("GET", "/repos/octocat/gh-luna/commits/abc/check-runs", 200, """
                {"total_count":1,"check_runs":[{"id":7,"name":"build","status":"completed","conclusion":"success"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/status", 200, "{\"total_count\":0,\"statuses\":[]}");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/pulls", 403, "{\"message\":\"Resource not accessible\"}");
        CommitChecks read = client(Optional.of(TOKEN)).commitChecks(REPO, "abc");
        assertEquals(1, read.checks().items().size());
        assertEquals(List.of(), read.pulls());
        assertTrue(
                read.pullsFailure().orElseThrow().contains("Resource not accessible"),
                read.pullsFailure().toString());
    }

    @Test
    void commitCommentsListTheCommentsOfOneCommitOldestFirst() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef/comments", 200, """
                [{"id":2,"user":{"login":"bob"},"created_at":"2026-01-02T00:00:00Z","body":"Why?",
                  "path":"src/App.java","position":3,"line":11},
                 {"id":1,"user":{"login":"alice"},"created_at":"2026-01-01T00:00:00Z","body":"Nice",
                  "path":null,"position":null,"line":null}]
                """);
        assertEquals(
                List.of(
                        new CommitComment(1, "alice", Instant.parse("2026-01-01T00:00:00Z"), "Nice", Optional.empty()),
                        new CommitComment(
                                2,
                                "bob",
                                Instant.parse("2026-01-02T00:00:00Z"),
                                "Why?",
                                Optional.of(new CommitComment.Place("src/App.java", 3, 11)))),
                client(Optional.of(TOKEN)).commitComments(REPO, "0123456789abcdef"));
    }

    @Test
    void commentOnCommitSendsThePositionOfTheLineOrNothingForTheWholeCommit() throws IOException {
        String path = "/repos/octocat/gh-luna/commits/0123456789abcdef/comments";
        reply("POST", path, 201, """
                {"id":7,"user":{"login":"octocat"},"created_at":"2026-01-03T00:00:00Z","body":"Here",
                 "path":"src/App.java","position":3,"line":11}
                """);
        CommitComment made = client(Optional.of(TOKEN))
                .commentOnCommit(
                        REPO, "0123456789abcdef", "Here", Optional.of(new CommitComment.Place("src/App.java", 3, 11)));
        assertEquals(List.of("POST " + path), requests);
        assertEquals("{\"body\":\"Here\",\"path\":\"src/App.java\",\"position\":3}", lastBody);
        assertEquals(7, made.id());

        client(Optional.of(TOKEN)).commentOnCommit(REPO, "0123456789abcdef", "All good", Optional.empty());
        assertEquals("{\"body\":\"All good\"}", lastBody);
        assertThrows(
                IllegalArgumentException.class,
                () -> client(Optional.of(TOKEN)).commentOnCommit(REPO, "0123456789abcdef", " ", Optional.empty()));
    }

    @Test
    void tagExistsAsksForThatRefOnlyAndAFreeNameIsA404() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/git/ref/tags/release/v1.0", 200, "{\"ref\":\"refs/tags/release/v1.0\"}");

        assertTrue(client(Optional.of(TOKEN)).tagExists(REPO, "release/v1.0"));
        assertFalse(client(Optional.of(TOKEN)).tagExists(REPO, "v2+rc"));
        assertEquals(
                List.of(
                        "GET /repos/octocat/gh-luna/git/ref/tags/release/v1.0",
                        "GET /repos/octocat/gh-luna/git/ref/tags/v2%2Brc"),
                requests);
    }

    @Test
    void aLightweightTagOnGitHubIsTheRefAlone() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/git/refs", 201, "{\"ref\":\"refs/tags/v1\"}");

        client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.empty());

        assertEquals(List.of("POST /repos/octocat/gh-luna/git/refs"), requests);
        assertEquals("{\"ref\":\"refs/tags/v1\",\"sha\":\"0123456789abcdef\"}", lastBody);
    }

    @Test
    void anAnnotatedTagOnGitHubIsATagObjectThenARefToIt() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/git/tags", 201, "{\"sha\":\"feedface\"}");
        reply("POST", "/repos/octocat/gh-luna/git/refs", 201, "{\"ref\":\"refs/tags/v1\"}");

        client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.of("Release 1"));

        assertEquals(List.of("POST /repos/octocat/gh-luna/git/tags", "POST /repos/octocat/gh-luna/git/refs"), requests);
        assertEquals("{\"ref\":\"refs/tags/v1\",\"sha\":\"feedface\"}", lastBody, "the ref points at the tag object");
    }

    @Test
    void aRefusedTagCarriesGitHubsReasonAndNoToken() {
        reply("POST", "/repos/octocat/gh-luna/git/refs", 422, """
                {"message":"Validation Failed","errors":[{"message":"Reference already exists"}]}""");

        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.empty()));

        assertTrue(failure.getMessage().contains("Reference already exists"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"), failure.getMessage());
    }

    @Test
    void headCommitReadsTheBranchsHead() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/main", 200, """
                {"sha":"0123456789abcdef","commit":{"message":"Ship it\\n\\nDetails",
                 "author":{"name":"Mona","date":"2026-01-03T00:00:00Z"}}}""");

        Commit head = client(Optional.of(TOKEN)).headCommit(REPO, "main");

        assertEquals("0123456789abcdef", head.sha());
        assertEquals("Ship it", head.headline());
    }

    @Test
    void deleteCommitCommentDeletesThatCommentOnly() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/comments/7", 204, "");
        client(Optional.of(TOKEN)).deleteCommitComment(REPO, 7);
        assertEquals(List.of("DELETE /repos/octocat/gh-luna/comments/7"), requests);
    }

    @Test
    void editAndDeleteReviewCommentGoToThatPullRequestComment() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/pulls/comments/9", 200, "{}");
        reply("DELETE", "/repos/octocat/gh-luna/pulls/comments/9", 204, "");
        client(Optional.of(TOKEN)).editReviewComment(REPO, 9, "Better");
        assertEquals("{\"body\":\"Better\"}", lastBody);
        client(Optional.of(TOKEN)).deleteReviewComment(REPO, 9);
        assertEquals(
                List.of(
                        "PATCH /repos/octocat/gh-luna/pulls/comments/9",
                        "DELETE /repos/octocat/gh-luna/pulls/comments/9"),
                requests);
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).editReviewComment(REPO, 9, " "));
    }

    @Test
    void reviewThreadsReadEachThreadWithItsCommentsAndState() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"pullRequest":{"reviewThreads":{
                  "pageInfo":{"hasNextPage":false,"endCursor":null},
                  "nodes":[
                    {"id":"T1","path":"src/App.java","isResolved":true,"isOutdated":false,"diffSide":"RIGHT",
                     "line":12,"startLine":10,"originalLine":12,
                     "comments":{"nodes":[
                       {"databaseId":5,"author":{"login":"bob"},"body":"Why?","createdAt":"2026-01-01T00:00:00Z",
                        "originalCommit":{"oid":"abc123"}},
                       {"databaseId":6,"author":null,"body":"Because","createdAt":"2026-01-02T00:00:00Z",
                        "originalCommit":{"oid":"abc123"}}]}},
                    {"id":"T2","path":"old.md","isResolved":false,"isOutdated":true,"diffSide":"LEFT",
                     "line":null,"startLine":null,"originalLine":4,"comments":{"nodes":[]}}]}}}}}
                """);
        List<ReviewThread> threads = client(Optional.of(TOKEN)).reviewThreads(REPO, 42);
        assertEquals(
                new ReviewThread(
                        "T1",
                        "src/App.java",
                        true,
                        false,
                        false,
                        12,
                        10,
                        12,
                        Optional.of("abc123"),
                        List.of(
                                new ReviewThread.Note(5, "bob", Instant.parse("2026-01-01T00:00:00Z"), "Why?"),
                                new ReviewThread.Note(6, "", Instant.parse("2026-01-02T00:00:00Z"), "Because"))),
                threads.get(0));
        ReviewThread outdated = threads.get(1);
        assertTrue(outdated.outdated());
        assertTrue(outdated.left());
        assertEquals(0, outdated.line());
        assertEquals(4, outdated.originalLine());
        assertTrue(outdated.commit().isEmpty());
        assertTrue(lastBody.contains("\"number\":42"), lastBody);
    }

    @Test
    void reviewCommentSendsTheLinesAndTheirSides() throws IOException {
        String path = "/repos/octocat/gh-luna/pulls/42/comments";
        reply("POST", path, 201, "{}");
        client(Optional.of(TOKEN))
                .reviewComment(REPO, 42, "abc123", new PullClient.DiffLines("src/App.java", false, 12, true, 10), "Hm");
        assertEquals(List.of("POST " + path), requests);
        assertEquals(
                "{\"body\":\"Hm\",\"commit_id\":\"abc123\",\"path\":\"src/App.java\",\"line\":12,"
                        + "\"side\":\"RIGHT\",\"start_line\":10,\"start_side\":\"LEFT\"}",
                lastBody);

        client(Optional.of(TOKEN))
                .reviewComment(REPO, 42, "abc123", new PullClient.DiffLines("a.txt", true, 3, true, 0), "One");
        assertEquals(
                "{\"body\":\"One\",\"commit_id\":\"abc123\",\"path\":\"a.txt\",\"line\":3,\"side\":\"LEFT\"}",
                lastBody);
    }

    @Test
    void replyToReviewCommentPostsInTheThreadOfItsFirstComment() throws IOException {
        String path = "/repos/octocat/gh-luna/pulls/42/comments/5/replies";
        reply("POST", path, 201, "{}");
        client(Optional.of(TOKEN)).replyToReviewComment(REPO, 42, 5, "Done");
        assertEquals(List.of("POST " + path), requests);
        assertEquals("{\"body\":\"Done\"}", lastBody);
        assertThrows(
                IllegalArgumentException.class,
                () -> client(Optional.of(TOKEN)).replyToReviewComment(REPO, 42, 5, " "));
    }

    @Test
    void resolveAndUnresolveAThreadNameIt() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).resolveReviewThread("T1", true);
        assertTrue(lastBody.contains("resolveReviewThread(input: {threadId: $id})"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"T1\""), lastBody);
        client(Optional.of(TOKEN)).resolveReviewThread("T1", false);
        assertTrue(lastBody.contains("unresolveReviewThread"), lastBody);
    }

    @Test
    void aRefusedResolutionGivesGitHubsReason() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Resource not accessible by integration\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).resolveReviewThread("T1", true));
        assertEquals("Resource not accessible by integration", failure.getMessage());
    }

    @Test
    void viewedFilesReadEachFilesStateAndThePullRequestsId() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"pullRequest":{"id":"PR_1","files":{
                  "pageInfo":{"hasNextPage":false,"endCursor":null},
                  "nodes":[
                    {"path":"a.txt","viewerViewedState":"VIEWED"},
                    {"path":"b.txt","viewerViewedState":"DISMISSED"},
                    {"path":"c.txt","viewerViewedState":"UNVIEWED"}]}}}}}
                """);
        ViewedFiles files = client(Optional.of(TOKEN)).viewedFiles(REPO, 42);
        assertEquals("PR_1", files.pullId());
        assertEquals(ViewedFiles.State.VIEWED, files.of("a.txt"));
        assertEquals(ViewedFiles.State.DISMISSED, files.of("b.txt"));
        assertEquals(ViewedFiles.State.UNVIEWED, files.of("c.txt"));
        assertEquals(ViewedFiles.State.UNVIEWED, files.of("missing.txt"));
        assertEquals(1, requests.size(), "one page");
    }

    @Test
    void markFileViewedNamesThePullRequestAndThePath() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{}}");
        client(Optional.of(TOKEN)).markFileViewed("PR_1", "src/App.java", true);
        assertTrue(lastBody.contains("markFileAsViewed(input: {pullRequestId: $id, path: $path})"), lastBody);
        assertTrue(lastBody.contains("\"path\":\"src/App.java\""), lastBody);
        client(Optional.of(TOKEN)).markFileViewed("PR_1", "src/App.java", false);
        assertTrue(lastBody.contains("unmarkFileAsViewed"), lastBody);
    }

    @Test
    void submitReviewSendsTheEventTheSummaryAndTheLineComments() throws IOException {
        String path = "/repos/octocat/gh-luna/pulls/42/reviews";
        reply("POST", path, 200, "{}");
        client(Optional.of(TOKEN))
                .submitReview(
                        REPO,
                        42,
                        "abc123",
                        ReviewEvent.REQUEST_CHANGES,
                        "Split it",
                        List.of(
                                new PullClient.DraftComment(
                                        new PullClient.DiffLines("src/App.java", false, 12, false, 10), "Here"),
                                new PullClient.DraftComment(
                                        new PullClient.DiffLines("a.txt", true, 3, true, 0), "There")));
        assertEquals(List.of("POST " + path), requests);
        assertEquals(
                "{\"commit_id\":\"abc123\",\"event\":\"REQUEST_CHANGES\",\"body\":\"Split it\",\"comments\":["
                        + "{\"path\":\"src/App.java\",\"body\":\"Here\",\"line\":12,\"side\":\"RIGHT\","
                        + "\"start_line\":10,\"start_side\":\"RIGHT\"},"
                        + "{\"path\":\"a.txt\",\"body\":\"There\",\"line\":3,\"side\":\"LEFT\"}]}",
                lastBody);

        client(Optional.of(TOKEN)).submitReview(REPO, 42, "abc123", ReviewEvent.APPROVE, "", List.of());
        assertEquals("{\"commit_id\":\"abc123\",\"event\":\"APPROVE\"}", lastBody, "no empty summary, no comments");
    }

    @Test
    void labelsListsTheRepositorysLabelNames() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/labels", 200, """
                [{"name":"bug","color":"d73a4a"},{"name":"needs review","color":"ededed"}]
                """);
        PullClient.RepoLabels labels = client(Optional.of(TOKEN)).labels(REPO);
        assertEquals(List.of("bug", "needs review"), labels.names());
        assertEquals(Map.of("bug", 0xD73A4A, "needs review", 0xEDEDED), labels.colors());
    }

    @Test
    void createLabelSendsOnlyTheNameAndGivesBackGitHubsColour() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/labels", 201, """
                {"name":"needs triage","color":"c5def5"}
                """);
        PullClient.RepoLabels created = client(Optional.of(TOKEN)).createLabel(REPO, "needs triage");
        assertEquals("{\"name\":\"needs triage\"}", lastBody);
        assertEquals(List.of("needs triage"), created.names());
        assertEquals(Map.of("needs triage", 0xC5DEF5), created.colors());
    }

    @Test
    void createLabelWithoutPushAccessSaysSo() {
        reply("POST", "/repos/octocat/gh-luna/labels", 403, "{\"message\":\"Forbidden\"}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).createLabel(REPO, "x"));
        assertEquals("Changing the labels of octocat/gh-luna needs push access", refused.getMessage());
    }

    @Test
    void deleteLabelEncodesTheNameInThePath() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/labels/good%20first%20issue%2Fui", 204, "");
        client(Optional.of(TOKEN)).deleteLabel(REPO, "good first issue/ui");
        assertEquals(List.of("DELETE /repos/octocat/gh-luna/labels/good%20first%20issue%2Fui"), requests);
    }

    @Test
    void labelUsesAddsIssuesAndPullRequestsByState() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"label":{"openIssues":{"totalCount":2},"closedIssues":{"totalCount":5},
                 "openPulls":{"totalCount":1},"closedPulls":{"totalCount":4}}}}}
                """);
        PullClient.LabelUses uses = client(Optional.of(TOKEN)).labelUses(REPO, "bug");
        assertEquals(new PullClient.LabelUses(3, 9), uses);
        assertTrue(lastBody.contains("\"label\":\"bug\""));
    }

    @Test
    void labelsReadsEveryPage() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/labels?per_page=100", 200, "[{\"name\":\"a\",\"color\":\"000000\"}]");
        reply(
                "GET",
                "/repos/octocat/gh-luna/labels?per_page=100&page=2",
                200,
                "[{\"name\":\"b\",\"color\":\"ffffff\"}]");
        links.put(
                "GET /repos/octocat/gh-luna/labels",
                "<http://127.0.0.1/repos/octocat/gh-luna/labels?per_page=100&page=2>; rel=\"next\", "
                        + "<http://127.0.0.1/repos/octocat/gh-luna/labels?per_page=100&page=2>; rel=\"last\"");
        assertEquals(List.of("a", "b"), client(Optional.of(TOKEN)).labels(REPO).names());
    }

    @Test
    void renameSendsOnlyTheNewTitle() throws IOException {
        reply("PATCH", PULL, 200, "{}");
        client(Optional.of(TOKEN)).rename(REPO, 42, "A \"quoted\" title");
        assertEquals(List.of("PATCH " + PULL), requests);
        assertEquals("{\"title\":\"A \\\"quoted\\\" title\"}", lastBody);
    }

    @Test
    void changeBaseSendsOnlyTheNewBase() throws IOException {
        reply("PATCH", PULL, 200, "{}");
        client(Optional.of(TOKEN)).changeBase(REPO, 42, "release/1.x");
        assertEquals(List.of("PATCH " + PULL), requests);
        assertEquals("{\"base\":\"release/1.x\"}", lastBody);
    }

    @Test
    void aRefusedBaseSaysWhyBeyondValidationFailed() {
        reply(
                "PATCH",
                PULL,
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"resource\":\"PullRequest\",\"field\":\"base\","
                        + "\"code\":\"invalid\",\"message\":\"Proposed base branch 'gone' was not found\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).changeBase(REPO, 42, "gone"));
        assertEquals("Validation Failed: Proposed base branch 'gone' was not found", failure.getMessage());
    }

    @Test
    void aBaseChangeWithoutTheRightToEditSaysSo() {
        reply("PATCH", PULL, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).changeBase(REPO, 42, "main"));
        assertEquals("Resource not accessible by personal access token", failure.getMessage());
    }

    @Test
    void aBlankBaseIsNeverSent() {
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).changeBase(REPO, 42, " "));
        assertEquals(List.of(), requests);
    }

    @Test
    void relabelAddsAndRemovesOnlyTheChangedLabels() throws IOException {
        String labels = "/repos/octocat/gh-luna/issues/42/labels";
        reply("POST", labels, 200, "[]");
        reply("DELETE", labels + "/needs%20review", 200, "[]");
        reply("DELETE", labels + "/area%2Fui", 200, "[]");
        client(Optional.of(TOKEN)).relabel(REPO, 42, List.of("bug"), List.of("needs review", "area/ui"));
        assertEquals(
                List.of("POST " + labels, "DELETE " + labels + "/needs%20review", "DELETE " + labels + "/area%2Fui"),
                requests);
    }

    @Test
    void relabelSendsTheAddedLabelsInOneRequest() throws IOException {
        String labels = "/repos/octocat/gh-luna/issues/42/labels";
        reply("POST", labels, 200, "[]");
        client(Optional.of(TOKEN)).relabel(REPO, 42, List.of("bug", "ui"), List.of());
        assertEquals(List.of("POST " + labels), requests);
        assertEquals("{\"labels\":[\"bug\",\"ui\"]}", lastBody);
    }

    @Test
    void removingALabelSomeoneElseAlreadyRemovedIsNotAFailure() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/issues/42/labels/bug", 404, "{\"message\":\"Label does not exist\"}");
        client(Optional.of(TOKEN)).relabel(REPO, 42, List.of(), List.of("bug"));
    }

    @Test
    void anyOtherRefusalToRemoveALabelIsReported() {
        reply("DELETE", "/repos/octocat/gh-luna/issues/42/labels/bug", 403, "{\"message\":\"Must have admin rights\"}");
        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).relabel(REPO, 42, List.of(), List.of("bug")));
        assertEquals("Must have admin rights", failure.getMessage());
    }

    @Test
    void issueReadsTheIssueWithItsDescriptionAndWhyItClosed() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"Crash on start","state":"closed","state_reason":"not_planned",
                 "user":{"login":"bob"},"body":"It crashes\\nevery time","created_at":"2026-12-01T10:00:00Z",
                 "html_url":"https://github.com/octocat/gh-luna/issues/7",
                 "assignees":[{"login":"me"}],"labels":[{"name":"bug"}]}
                """);
        Issue issue = client(Optional.of(TOKEN)).issue(REPO, 7);
        assertEquals("Crash on start", issue.title());
        assertEquals("bob", issue.author());
        assertEquals(WorkItem.State.CLOSED, issue.state());
        assertEquals("not_planned", issue.stateReason());
        assertEquals("It crashes\nevery time", issue.body());
        assertEquals(List.of("me"), issue.assignees());
        assertEquals(List.of("bug"), issue.labels());
        assertEquals("https://github.com/octocat/gh-luna/issues/7", issue.url());
    }

    @Test
    void issueReadsWhetherTheConversationIsLockedAndWhy() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"Crash","state":"open","locked":true,"active_lock_reason":"too heated"}""");
        assertEquals(
                new Lock(true, Optional.of(LockReason.TOO_HEATED)),
                client(Optional.of(TOKEN)).issue(REPO, 7).lock());
    }

    @Test
    void aPullRequestSaysWhetherItsConversationIsLocked() throws IOException {
        reply("GET", PULL, 200, """
                {"number":42,"title":"Add","state":"open","head":{"ref":"f","sha":"a"},"base":{"ref":"main"},
                 "locked":true,"active_lock_reason":null}""");
        assertEquals(
                new Lock(true, Optional.empty()),
                client(Optional.of(TOKEN)).pull(REPO, 42).lock());
    }

    @Test
    void lockReadsTheIssueThenPutsTheReason() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"number\":7,\"locked\":false}");
        reply("PUT", "/repos/octocat/gh-luna/issues/7/lock", 204, "");
        client(Optional.of(TOKEN)).lock(REPO, 7, Optional.of(LockReason.OFF_TOPIC));
        assertEquals(
                List.of("GET /repos/octocat/gh-luna/issues/7", "PUT /repos/octocat/gh-luna/issues/7/lock"), requests);
        assertEquals("{\"lock_reason\":\"off-topic\"}", lastBody);
    }

    @Test
    void lockWithoutAReasonSendsNoReason() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"number\":7,\"locked\":false}");
        reply("PUT", "/repos/octocat/gh-luna/issues/7/lock", 204, "");
        client(Optional.of(TOKEN)).lock(REPO, 7, Optional.empty());
        assertEquals("{}", lastBody);
    }

    @Test
    void anAlreadyLockedConversationIsReportedWithoutAChange() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"number\":7,\"locked\":true}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).lock(REPO, 7, Optional.empty()));
        assertEquals("#7 is already locked", refused.getMessage());
        assertEquals(List.of("GET /repos/octocat/gh-luna/issues/7"), requests);
    }

    @Test
    void unlockDeletesTheLock() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"number\":7,\"locked\":true}");
        reply("DELETE", "/repos/octocat/gh-luna/issues/7/lock", 204, "");
        client(Optional.of(TOKEN)).unlock(REPO, 7);
        assertEquals(
                List.of("GET /repos/octocat/gh-luna/issues/7", "DELETE /repos/octocat/gh-luna/issues/7/lock"),
                requests);
    }

    @Test
    void aRefusedLockSaysWhatGitHubSaid() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"number\":7,\"locked\":false}");
        reply("PUT", "/repos/octocat/gh-luna/issues/7/lock", 403, "{\"message\":\"Must have push access\"}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).lock(REPO, 7, Optional.empty()));
        assertTrue(refused.getMessage().contains("Must have push access"), refused.getMessage());
    }

    @Test
    void issueCommentsAreNewestFirst() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7/comments", 200, """
                [{"user":{"login":"old"},"created_at":"2026-12-01T10:00:00Z","body":"first"},
                 {"user":{"login":"new"},"created_at":"2026-12-02T10:00:00Z","body":"second"}]
                """);
        List<Comment> comments = client(Optional.of(TOKEN)).issueComments(REPO, 7);
        assertEquals(
                List.of("new", "old"), comments.stream().map(Comment::author).toList());
        assertFalse(comments.getFirst().inline());
    }

    @Test
    void renameIssueSendsOnlyTheNewTitleToTheIssue() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).renameIssue(REPO, 7, "Crash at start");
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"title\":\"Crash at start\"}", lastBody);
    }

    @Test
    void closeIssueClosesItAsCompleted() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).closeIssue(REPO, 7, CloseReason.COMPLETED);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"closed\",\"state_reason\":\"completed\"}", lastBody);
    }

    @Test
    void closeIssueClosesItAsNotPlanned() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).closeIssue(REPO, 7, CloseReason.NOT_PLANNED);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"closed\",\"state_reason\":\"not_planned\"}", lastBody);
    }

    @Test
    void pinnedReadsWhetherTheIssueIsPinned() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        assertTrue(client(Optional.of(TOKEN)).pinned(REPO, 7));
        assertTrue(lastBody.contains("isPinned"), lastBody);
    }

    @Test
    void pinReadsTheIssueThenPinsItByItsId() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":false}}}}");
        client(Optional.of(TOKEN)).pin(REPO, 7, true);
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(lastBody.contains("pinIssue(input: {issueId: $id})"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"I_7\""), lastBody);
    }

    @Test
    void unpinSendsUnpinIssue() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        client(Optional.of(TOKEN)).pin(REPO, 7, false);
        assertTrue(lastBody.contains("unpinIssue(input: {issueId: $id})"), lastBody);
    }

    @Test
    void anIssueAlreadyPinnedIsReportedWithoutAChange() {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).pin(REPO, 7, true));
        assertEquals("#7 is already pinned", refused.getMessage());
        assertEquals(List.of("POST /graphql"), requests);
    }

    @Test
    void aRefusedPinSaysWhatGitHubSaid() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"You can't pin more than 3 issues\"}]}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).pin(REPO, 7, true));
        assertEquals("You can't pin more than 3 issues", refused.getMessage());
    }

    private static String thread(String state, boolean can) {
        return "{\"data\":{\"repository\":{\"issueOrPullRequest\":{\"id\":\"I_7\",\"viewerSubscription\":\"" + state
                + "\",\"viewerCanSubscribe\":" + can + "}}}}";
    }

    @Test
    void subscriptionReadsTheUsersStateOnAnIssueOrAPullRequest() throws IOException {
        reply("POST", "/graphql", 200, thread("SUBSCRIBED", true));
        assertEquals(
                Optional.of(Subscription.SUBSCRIBED), client(Optional.of(TOKEN)).subscription(REPO, 7));
        assertTrue(lastBody.contains("issueOrPullRequest(number: $number)"), lastBody);
    }

    @Test
    void aThreadTheUserCannotSubscribeToHasNoSubscription() throws IOException {
        reply("POST", "/graphql", 200, thread("UNSUBSCRIBED", false));
        assertEquals(Optional.empty(), client(Optional.of(TOKEN)).subscription(REPO, 7));
    }

    @Test
    void subscribeReadsTheThreadThenUpdatesItsSubscriptionByItsId() throws IOException {
        reply("POST", "/graphql", 200, thread("UNSUBSCRIBED", true));
        client(Optional.of(TOKEN)).subscribe(REPO, 7, Subscription.SUBSCRIBED);
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(lastBody.contains("updateSubscription(input: {subscribableId: $id, state: $state})"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"I_7\""), lastBody);
        assertTrue(lastBody.contains("\"state\":\"SUBSCRIBED\""), lastBody);
    }

    @Test
    void aThreadAlreadyInThatStateIsReportedWithoutAChange() {
        reply("POST", "/graphql", 200, thread("SUBSCRIBED", true));
        IOException refused = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).subscribe(REPO, 7, Subscription.SUBSCRIBED));
        assertEquals("You are already subscribed to #7", refused.getMessage());
        assertEquals(List.of("POST /graphql"), requests);
    }

    @Test
    void reopenIssueSendsOnlyTheOpenState() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).reopenIssue(REPO, 7);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"open\"}", lastBody);
    }

    @Test
    void describeSendsOnlyTheNewDescription() throws IOException {
        reply("PATCH", PULL, 200, "{}");
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        PullClient client = client(Optional.of(TOKEN));
        client.describe(REPO, 42, "## Why\nBecause");
        assertEquals("{\"body\":\"## Why\\nBecause\"}", lastBody);
        client.describeIssue(REPO, 7, "");
        assertEquals("{\"body\":\"\"}", lastBody);
        assertEquals(List.of("PATCH " + PULL, "PATCH /repos/octocat/gh-luna/issues/7"), requests);
    }

    @Test
    void commentAddsOneCommentToTheConversation() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/issues/42/comments", 201, "{}");
        client(Optional.of(TOKEN)).comment(REPO, 42, "> quoted\n\n@dave yes");
        assertEquals(List.of("POST /repos/octocat/gh-luna/issues/42/comments"), requests);
        assertEquals("{\"body\":\"> quoted\\n\\n@dave yes\"}", lastBody);
    }

    @Test
    void aBlankCommentIsNeverSent() {
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).comment(REPO, 42, " \n"));
        assertEquals(List.of(), requests);
    }

    @Test
    void commentsCarryTheirIdsAndWhetherGitHubHidesThem() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7/comments", 200, """
                [{"id":11,"node_id":"IC_a","user":{"login":"dave"},"created_at":"2026-12-04T09:00:00Z","body":"Spam"},
                 {"id":12,"node_id":"IC_b","user":{"login":"erin"},"created_at":"2026-12-05T09:00:00Z","body":"Hi"}]""");
        reply("POST", "/graphql", 200, """
                {"data":{"nodes":[
                  {"id":"IC_a","isMinimized":true,"minimizedReason":"off-topic","viewerCanMinimize":true,
                   "viewerCanDelete":true},
                  {"id":"IC_b","isMinimized":false,"minimizedReason":null,"viewerCanMinimize":false,
                   "viewerCanDelete":false}]}}""");

        List<Comment> comments = client(Optional.of(TOKEN)).issueComments(REPO, 7);

        Comment erin = comments.get(0);
        Comment dave = comments.get(1);
        assertEquals(11, dave.id());
        assertEquals("IC_a", dave.nodeId());
        assertTrue(dave.moderation().hidden());
        assertEquals(Optional.of(HideReason.OFF_TOPIC), dave.moderation().reason());
        assertEquals("hidden as off-topic", dave.moderation().hiddenWords());
        assertFalse(erin.moderation().hidden());
        assertFalse(erin.moderation().canHide());
        assertFalse(erin.moderation().canDelete());
        assertTrue(lastBody.contains("\"ids\":[\"IC_b\",\"IC_a\"]"), lastBody);
    }

    @Test
    void aReviewCarriesTheTextItsReviewerWroteAndWhetherGitHubHidesIt() throws IOException {
        reply("GET", PULL + "/reviews", 200, """
                [{"id":1,"node_id":"PRR_a","user":{"login":"copilot-pull-request-reviewer[bot]"},"state":"COMMENTED",
                  "submitted_at":"2026-12-01T10:00:00Z","body":"<!-- ccr-overview-v2 -->\\n\\n### Approval recommended"},
                 {"id":2,"node_id":"PRR_b","user":{"login":"bob"},"state":"APPROVED",
                  "submitted_at":"2026-12-02T10:00:00Z","body":""},
                 {"id":3,"node_id":"PRR_c","user":{"login":"octocat"},"state":"PENDING","body":"My draft"},
                 {"id":4,"node_id":"PRR_d","user":{"login":"carol"},"state":"CHANGES_REQUESTED",
                  "submitted_at":"2026-12-03T10:00:00Z","body":"Please rename"}]""");
        reply("POST", "/graphql", 200, """
                {"data":{"nodes":[
                  {"id":"PRR_a","isMinimized":false,"viewerCanMinimize":false,"viewerCanDelete":false,
                   "reactionGroups":[{"content":"THUMBS_UP","viewerHasReacted":true,"reactors":{"totalCount":2}}]},
                  {"id":"PRR_d","isMinimized":true,"minimizedReason":"resolved","viewerCanMinimize":true,
                   "viewerCanDelete":false}]}}""");

        List<Review> reviews = client(Optional.of(TOKEN)).reviews(REPO, 42);

        assertEquals(4, reviews.size());
        Comment copilot = reviews.get(0).text().orElseThrow();
        assertEquals("copilot-pull-request-reviewer[bot]", copilot.author());
        assertEquals("<!-- ccr-overview-v2 -->\n\n### Approval recommended", copilot.body());
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), copilot.createdAt());
        assertFalse(copilot.inline());
        assertEquals(2, copilot.reactions().count(Reaction.THUMBS_UP));
        // No REST id: a review is not deleted as a comment is, so neither hide nor delete is offered
        assertEquals(0, copilot.id());
        assertFalse(copilot.identified());
        assertEquals(Optional.empty(), reviews.get(1).text(), "an approval without words adds no row");
        assertEquals(Optional.empty(), reviews.get(2).text(), "a pending review is the user's draft");
        assertTrue(reviews.get(3).text().orElseThrow().moderation().hidden());
        assertTrue(lastBody.contains("\"ids\":[\"PRR_a\",\"PRR_d\"]"), lastBody);
    }

    @Test
    void reviewsWithoutTextAskNothingMore() throws IOException {
        reply("GET", PULL + "/reviews", 200, """
                [{"id":2,"node_id":"PRR_b","user":{"login":"bob"},"state":"APPROVED",
                  "submitted_at":"2026-12-02T10:00:00Z","body":""}]""");

        client(Optional.of(TOKEN)).reviews(REPO, 42);

        assertEquals(List.of("GET " + PULL + "/reviews"), requests);
    }

    @Test
    void everyCommentIsReadAndAHundredAreModeratedPerQuery() throws IOException {
        StringBuilder page = new StringBuilder("[");
        for (int i = 0; i < 150; i++) {
            page.append(i == 0 ? "" : ",")
                    .append("{\"id\":")
                    .append(i)
                    .append(",\"node_id\":\"IC_")
                    .append(i)
                    .append("\",\"user\":{\"login\":\"u")
                    .append(i)
                    .append("\"},\"created_at\":\"2026-12-04T09:00:00Z\",\"body\":\"Hi\"}");
        }
        reply(
                "GET",
                "/repos/octocat/gh-luna/issues/7/comments",
                200,
                page.append("]").toString());
        reply("POST", "/graphql", 200, "{\"data\":{\"nodes\":[]}}");

        List<Comment> comments = client(Optional.of(TOKEN)).issueComments(REPO, 7);

        assertEquals(150, comments.size());
        assertEquals(1, requests.stream().filter(r -> r.startsWith("GET ")).count(), "a single page needs one read");
        assertEquals(2, requests.stream().filter("POST /graphql"::equals).count());
    }

    @Test
    void commentsStillShowWhenGitHubCannotSayWhichAreHidden() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7/comments", 200, """
                [{"id":11,"node_id":"IC_a","user":{"login":"dave"},"created_at":"2026-12-04T09:00:00Z","body":"Hi"}]""");
        reply("POST", "/graphql", 502, "{\"message\":\"Bad gateway\"}");

        List<Comment> comments = client(Optional.of(TOKEN)).issueComments(REPO, 7);

        assertEquals(1, comments.size());
        assertEquals(Comment.Moderation.UNKNOWN, comments.getFirst().moderation());
    }

    @Test
    void hideCommentMinimizesItWithTheReason() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"minimizeComment\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).hideComment("IC_a", HideReason.OUTDATED);
        assertTrue(lastBody.contains("minimizeComment"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"IC_a\""), lastBody);
        assertTrue(lastBody.contains("\"reason\":\"OUTDATED\""), lastBody);
    }

    @Test
    void unhideCommentUnminimizesIt() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"unminimizeComment\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).unhideComment("IC_a");
        assertTrue(lastBody.contains("unminimizeComment"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"IC_a\""), lastBody);
    }

    @Test
    void editCommentPatchesTheConversationOrTheDiffComment() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/comments/11", 200, "{}");
        reply("PATCH", "/repos/octocat/gh-luna/pulls/comments/12", 200, "{}");
        PullClient client = client(Optional.of(TOKEN));
        client.editComment(REPO, 11, false, "Better");
        assertEquals("{\"body\":\"Better\"}", lastBody);
        client.editComment(REPO, 12, true, "Best");
        assertEquals("{\"body\":\"Best\"}", lastBody);
        assertEquals(
                List.of(
                        "PATCH /repos/octocat/gh-luna/issues/comments/11",
                        "PATCH /repos/octocat/gh-luna/pulls/comments/12"),
                requests);
        assertThrows(IllegalArgumentException.class, () -> client.editComment(REPO, 11, false, " "));
        assertThrows(IllegalArgumentException.class, () -> client.editComment(REPO, 0, false, "Better"));
    }

    @Test
    void deleteCommentDeletesFromTheConversationOrTheDiff() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/issues/comments/11", 204, "");
        reply("DELETE", "/repos/octocat/gh-luna/pulls/comments/12", 204, "");
        PullClient client = client(Optional.of(TOKEN));
        client.deleteComment(REPO, 11, false);
        client.deleteComment(REPO, 12, true);
        assertEquals(
                List.of(
                        "DELETE /repos/octocat/gh-luna/issues/comments/11",
                        "DELETE /repos/octocat/gh-luna/pulls/comments/12"),
                requests);
    }

    @Test
    void commentsCarryTheirReactionsWithTheUsersOwn() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7/comments", 200, """
                [{"id":11,"node_id":"IC_a","user":{"login":"dave"},"created_at":"2026-12-01T10:00:00Z","body":"a",
                  "reactions":{"total_count":3,"+1":2,"-1":0,"laugh":0,"hooray":0,"confused":0,"heart":0,
                               "rocket":1,"eyes":0}},
                 {"id":12,"node_id":"IC_b","user":{"login":"erin"},"created_at":"2026-12-02T10:00:00Z","body":"b",
                  "reactions":{"total_count":1,"eyes":1}}]
                """);
        reply("POST", "/graphql", 200, """
                {"data":{"nodes":[
                  {"id":"IC_a","isMinimized":false,"viewerCanMinimize":false,"viewerCanDelete":false,
                   "reactionGroups":[{"content":"THUMBS_UP","viewerHasReacted":true,"reactors":{"totalCount":2}},
                                     {"content":"ROCKET","viewerHasReacted":false,"reactors":{"totalCount":1}}]}]}}""");
        List<Comment> comments = client(Optional.of(TOKEN)).issueComments(REPO, 7);
        // GitHub said which are the user's on the first; the second keeps the counts REST gave
        assertEquals(
                new ReactionTally(Map.of(Reaction.EYES, 1), Set.of()),
                comments.get(0).reactions());
        assertEquals(
                new ReactionTally(Map.of(Reaction.THUMBS_UP, 2, Reaction.ROCKET, 1), Set.of(Reaction.THUMBS_UP)),
                comments.get(1).reactions());
        assertTrue(lastBody.contains("reactionGroups"), lastBody);
    }

    @Test
    void anIssueCarriesTheReactionsOnItsDescription() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"t","state":"open","user":{"login":"bob"},"body":"b",
                 "reactions":{"total_count":2,"hooray":2}}
                """);
        assertEquals(
                new ReactionTally(Map.of(Reaction.HOORAY, 2), Set.of()),
                client(Optional.of(TOKEN)).issue(REPO, 7).reactions());
    }

    @Test
    void aNumberIsAskedWhetherItIsAnIssueOrAPullRequest() throws IOException {
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"repository\":{\"issueOrPullRequest\":{\"__typename\":\"PullRequest\"}}}}");
        assertEquals(WorkItem.Kind.PULL_REQUEST, client(Optional.of(TOKEN)).kind(REPO, 12));
        assertTrue(lastBody.contains("issueOrPullRequest"), lastBody);
        assertTrue(lastBody.contains("\"number\":12"), lastBody);
        assertFalse(lastBody.contains("mutation"), lastBody);

        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"repository\":{\"issueOrPullRequest\":{\"__typename\":\"Issue\"}}}}");
        assertEquals(WorkItem.Kind.ISSUE, client(Optional.of(TOKEN)).kind(REPO, 12));

        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issueOrPullRequest\":null}}}");
        IOException missing =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).kind(REPO, 12));
        assertEquals("GitHub has no issue or pull request #12 in octocat/gh-luna", missing.getMessage());
    }

    @Test
    void reactionsOfTheDescriptionAreReadByNumberWithTheUsersOwn() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"issueOrPullRequest":{"id":"PR_x","viewerCanReact":true,"reactionGroups":[
                 {"content":"THUMBS_UP","viewerHasReacted":true,"reactors":{"totalCount":3}},
                 {"content":"HEART","viewerHasReacted":false,"reactors":{"totalCount":0}},
                 {"content":"EYES","viewerHasReacted":false,"reactors":{"totalCount":1}}]}}}}""");
        Reactions reactions = client(Optional.of(TOKEN)).reactions(REPO, 42, Optional.empty());
        assertEquals(
                new Reactions(
                        "PR_x", Map.of(Reaction.THUMBS_UP, 3, Reaction.EYES, 1), Set.of(Reaction.THUMBS_UP), true),
                reactions);
        assertTrue(lastBody.contains("issueOrPullRequest"), lastBody);
        assertTrue(lastBody.contains("\"number\":42"), lastBody);
    }

    @Test
    void reactionsOfACommentAreReadByItsId() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"node":{"id":"IC_a","viewerCanReact":false,"reactionGroups":[]}}}""");
        Reactions reactions = client(Optional.of(TOKEN)).reactions(REPO, 42, Optional.of("IC_a"));
        assertEquals(new Reactions("IC_a", Map.of(), Set.of(), false), reactions);
        assertTrue(lastBody.contains("\"id\":\"IC_a\""), lastBody);
    }

    @Test
    void reactionsOfSomethingGitHubDoesNotFindAreAnError() {
        reply("POST", "/graphql", 200, "{\"data\":{\"node\":null}}");
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).reactions(REPO, 42, Optional.of("IC_gone")));
    }

    @Test
    void reactAddsThenRemovesOnlyTheUsersOwn() throws IOException {
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());
        server.removeContext("/");
        server.createContext("/", exchange -> {
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = "{\"data\":{}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        client(Optional.of(TOKEN)).react("IC_a", List.of(Reaction.ROCKET), List.of(Reaction.HEART));
        assertEquals(2, bodies.size());
        assertTrue(bodies.get(0).contains("addReaction"), bodies.get(0));
        assertTrue(bodies.get(0).contains("\"content\":\"ROCKET\""), bodies.get(0));
        assertTrue(bodies.get(1).contains("removeReaction"), bodies.get(1));
        assertTrue(bodies.get(1).contains("\"content\":\"HEART\""), bodies.get(1));
    }

    @Test
    void aReactionWithoutAnIdIsNeverSent() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client(Optional.of(TOKEN)).react(" ", List.of(Reaction.EYES), List.of()));
        assertEquals(List.of(), requests);
    }

    @Test
    void aCommentWithoutAnIdIsNeverSent() {
        PullClient client = client(Optional.of(TOKEN));
        assertThrows(IllegalArgumentException.class, () -> client.deleteComment(REPO, 0, false));
        assertThrows(IllegalArgumentException.class, () -> client.hideComment(" ", HideReason.SPAM));
        assertEquals(List.of(), requests);
    }

    private static final String TEMPLATES = "/repos/octocat/gh-luna/contents/.github/ISSUE_TEMPLATE";

    /** A file of the template folder, as the contents API gives it: Base64 with line breaks. */
    private void templateFile(String folder, String name, String text) {
        String encoded = Base64.getMimeEncoder()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8))
                .replace("\r\n", "\\n");
        reply("GET", folder + "/" + name, 200, "{\"encoding\":\"base64\",\"content\":\"" + encoded + "\"}");
    }

    @Test
    void issueTemplatesAreReadFromTheTemplateFolder() throws IOException {
        reply(
                "GET",
                TEMPLATES,
                200,
                "[{\"name\":\"2-feature.md\",\"type\":\"file\"},{\"name\":\"1-bug.yml\",\"type\":\"file\"},"
                        + "{\"name\":\"config.yml\",\"type\":\"file\"},{\"name\":\"notes\",\"type\":\"dir\"}]");
        templateFile(
                TEMPLATES, "1-bug.yml", "name: Bug\nbody:\n  - type: textarea\n    attributes:\n      label: What\n");
        templateFile(TEMPLATES, "2-feature.md", "---\nname: Feature\nlabels: enhancement\n---\nTell us\n");
        templateFile(TEMPLATES, "config.yml", "blank_issues_enabled: false\n");
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals(
                List.of("Bug", "Feature"),
                templates.choices().stream().map(IssueTemplate::name).toList());
        assertEquals("### What\n\n\n", templates.templates().getFirst().body());
        assertEquals(List.of("enhancement"), templates.templates().get(1).labels());
        assertFalse(templates.blankIssues());
        assertEquals("octocat/gh-luna", templates.source());
    }

    @Test
    void withoutTemplatesTheOwnersDotGithubRepositoryIsUsed() throws IOException {
        String shared = "/repos/octocat/.github/contents/.github/ISSUE_TEMPLATE";
        reply("GET", shared, 200, "[{\"name\":\"bug.md\",\"type\":\"file\"}]");
        templateFile(shared, "bug.md", "---\nname: Shared bug\n---\nWhat broke?\n");
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals("octocat/.github", templates.source());
        assertEquals(
                List.of("Shared bug", "Blank issue"),
                templates.choices().stream().map(IssueTemplate::name).toList());
    }

    @Test
    void aRepositoryWithoutAnyTemplateOffersABlankIssue() throws IOException {
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals(List.of(IssueTemplate.blank()), templates.choices());
        assertEquals(
                List.of("GET " + TEMPLATES, "GET /repos/octocat/.github/contents/.github/ISSUE_TEMPLATE"), requests);
    }

    @Test
    void createIssueSendsTheTitleTheTextAndWhatTheTemplateSets() throws IOException {
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues",
                201,
                "{\"id\":7700,\"number\":77,\"html_url\":\"https://github.com/octocat/gh-luna/issues/77\"}");
        IssueDraft.Created created = client(Optional.of(TOKEN))
                .createIssue(
                        REPO,
                        new IssueDraft("Crash", "### What\n\nIt fails", List.of("bug"), List.of(), Optional.of("Bug")));
        assertEquals(
                new IssueDraft.Created(7700, 77, "https://github.com/octocat/gh-luna/issues/77", Optional.empty()),
                created);
        assertEquals(
                "{\"title\":\"Crash\",\"body\":\"### What\\n\\nIt fails\",\"labels\":[\"bug\"],\"type\":\"Bug\"}",
                lastBody);
    }

    @Test
    void aRefusedTypeCreatesTheIssueWithoutIt() throws IOException {
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());
        server.removeContext("/");
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            boolean typed = body.contains("\"type\"");
            byte[] bytes = (typed
                            ? "{\"message\":\"Validation Failed\"}"
                            : "{\"number\":78,\"html_url\":\"https://github.com/octocat/gh-luna/issues/78\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(typed ? 422 : 201, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        IssueDraft.Created created = client(Optional.of(TOKEN))
                .createIssue(REPO, new IssueDraft("Crash", "", List.of(), List.of(), Optional.of("Gone")));
        assertEquals(78, created.number());
        assertEquals(Optional.of("Gone"), created.typeDropped());
        assertEquals(List.of("{\"title\":\"Crash\",\"type\":\"Gone\"}", "{\"title\":\"Crash\"}"), bodies);
    }

    @Test
    void addSubIssueSendsTheIdOfTheNewIssueToItsParent() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/issues/12/sub_issues", 201, "{\"number\":12}");
        client(Optional.of(TOKEN)).addSubIssue(REPO, 12, 7700);
        assertEquals(List.of("POST /repos/octocat/gh-luna/issues/12/sub_issues"), requests);
        assertEquals("{\"sub_issue_id\":7700}", lastBody);
    }

    @Test
    void aRefusedSubIssueSaysWhyBeyondValidationFailed() {
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues/12/sub_issues",
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"message\":\"Parent cannot have more than 100 sub-issues\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).addSubIssue(REPO, 12, 7700));
        assertEquals("Validation Failed: Parent cannot have more than 100 sub-issues", failure.getMessage());
    }

    /** Issue #7 on screen, with id 700, and #12 in another repository, with id 1200. */
    private void replyWithTwoIssues() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"number\":12}");
    }

    private static final RepoRef OTHER = new RepoRef("octocat", "other");

    @Test
    void addingASubIssueSendsItsIdToTheIssueOnScreen() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/gh-luna/issues/7/sub_issues", 201, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, true);
        assertEquals("POST /repos/octocat/gh-luna/issues/7/sub_issues", requests.getLast());
        assertEquals("{\"sub_issue_id\":1200}", lastBody);
    }

    @Test
    void settingAParentReplacesTheOneTheIssueHas() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/other/issues/12/sub_issues", 201, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.PARENT, OTHER, 12, true);
        assertEquals("POST /repos/octocat/other/issues/12/sub_issues", requests.getLast());
        assertEquals("{\"sub_issue_id\":700,\"replace_parent\":true}", lastBody);
    }

    @Test
    void removingASubIssueOrAParentDeletesTheLinkOnTheParent() throws IOException {
        replyWithTwoIssues();
        reply("DELETE", "/repos/octocat/gh-luna/issues/7/sub_issue", 200, "{}");
        reply("DELETE", "/repos/octocat/other/issues/12/sub_issue", 200, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/gh-luna/issues/7/sub_issue", requests.getLast());
        assertEquals("{\"sub_issue_id\":1200}", lastBody);
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.PARENT, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/other/issues/12/sub_issue", requests.getLast());
        assertEquals("{\"sub_issue_id\":700}", lastBody);
    }

    @Test
    void dependenciesAreWrittenOnTheBlockedIssue() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by", 201, "{}");
        reply("POST", "/repos/octocat/other/issues/12/dependencies/blocked_by", 201, "{}");
        reply("DELETE", "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by/1200", 200, "{}");
        reply("DELETE", "/repos/octocat/other/issues/12/dependencies/blocked_by/700", 200, "{}");
        PullClient client = client(Optional.of(TOKEN));

        client.relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, true);
        assertEquals("POST /repos/octocat/gh-luna/issues/7/dependencies/blocked_by", requests.getLast());
        assertEquals("{\"issue_id\":1200}", lastBody);
        client.relate(REPO, 7, Linked.Relation.BLOCKING, OTHER, 12, true);
        assertEquals("POST /repos/octocat/other/issues/12/dependencies/blocked_by", requests.getLast());
        assertEquals("{\"issue_id\":700}", lastBody);
        client.relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/gh-luna/issues/7/dependencies/blocked_by/1200", requests.getLast());
        client.relate(REPO, 7, Linked.Relation.BLOCKING, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/other/issues/12/dependencies/blocked_by/700", requests.getLast());
    }

    @Test
    void aDuplicateClosesTheIssueNamingTheOriginalByItsNodeId() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"node_id\":\"I_7\",\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("POST", "/graphql", 200, "{\"data\":{\"closeIssue\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.DUPLICATE_OF, OTHER, 12, true);
        assertEquals("POST /graphql", requests.getLast());
        assertTrue(lastBody.contains("closeIssue"), lastBody);
        assertTrue(lastBody.contains("stateReason: DUPLICATE"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"I_7\""), lastBody);
        assertTrue(lastBody.contains("\"original\":\"I_12\""), lastBody);
    }

    @Test
    void aPullRequestCannotBeTheOriginalOfADuplicate() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"node_id\":\"I_7\",\"number\":7}");
        reply(
                "GET",
                "/repos/octocat/other/issues/12",
                200,
                "{\"id\":1200,\"node_id\":\"PR_12\",\"number\":12,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.DUPLICATE_OF, OTHER, 12, true));
        assertEquals("octocat/other#12 is a pull request, not an issue", failure.getMessage());
        assertFalse(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void anIssueCannotDuplicateItselfAndNothingIsRead() {
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).closeAsDuplicate(REPO, 7, REPO, 7));
        assertTrue(requests.isEmpty(), requests.toString());
    }

    @Test
    void aPullRequestCannotBeRelatedAndNothingIsWritten() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"number\":12,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, true));
        assertEquals("octocat/other#12 is a pull request, not an issue", failure.getMessage());
        assertTrue(requests.stream().noneMatch(request -> request.startsWith("POST")), requests.toString());
    }

    @Test
    void anIssueIsLinkedToAPullRequestByTheirNodeIds() throws IOException {
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, "{\"data\":{\"addCloseIssueReferences\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, OTHER, 12, true);
        assertEquals("POST /graphql", requests.getLast());
        assertTrue(lastBody.contains("addCloseIssueReferences"), lastBody);
        assertTrue(lastBody.contains("\"issue\":\"I_12\""), lastBody);
        assertTrue(lastBody.contains("\"pulls\":[\"PR_42\"]"), lastBody);
    }

    @Test
    void anIssueLinkedByHandIsUnlinked() throws IOException {
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[
                  {"number":12,"title":"Crash","state":"OPEN","url":"u","repository":{"nameWithOwner":"octocat/other"}}
                ]}}},"removeCloseIssueReferences":{"clientMutationId":null}}}""");
        client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, OTHER, 12, false);
        assertEquals(2, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertTrue(lastBody.contains("removeCloseIssueReferences"), lastBody);
        assertTrue(lastBody.contains("\"pulls\":[\"PR_42\"]"), lastBody);
    }

    @Test
    void anIssueClosedByAKeywordIsNotUnlinkedAndSaysToEditTheDescription() {
        reply("GET", "/repos/octocat/gh-luna/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[]}}}}}""");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, REPO, 12, false));
        assertEquals(
                "#12 is linked by a keyword in the description of #42: edit the description to unlink it",
                failure.getMessage());
        assertTrue(lastBody.contains("userLinkedOnly: true"), lastBody);
        assertFalse(lastBody.contains("removeCloseIssueReferences"), lastBody);
    }

    @Test
    void aPullRequestIsNotLinkedAsAnIssueItCloses() {
        reply("GET", "/repos/octocat/gh-luna/issues/43", 200, "{\"id\":4300,\"number\":43,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, REPO, 43, true));
        assertEquals("octocat/gh-luna#43 is a pull request, not an issue", failure.getMessage());
        assertFalse(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void aRefusedDependencySaysWhy() {
        replyWithTwoIssues();
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by",
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"message\":\"would create a cycle\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, true));
        assertEquals("Validation Failed: would create a cycle", failure.getMessage());
    }

    @Test
    void createPullSendsTheHeadTheBaseAndTheText() throws IOException {
        reply(
                "POST",
                "/repos/octocat/gh-luna/pulls",
                201,
                "{\"number\":12,\"html_url\":\"https://github.com/octocat/gh-luna/pull/12\"}");
        PullDraft.Created created = client(Optional.of(TOKEN))
                .createPull(REPO, new PullDraft("Add a key", "## Problem", "fork-owner:feat/key", "main"));
        assertEquals(new PullDraft.Created(12, "https://github.com/octocat/gh-luna/pull/12"), created);
        assertEquals(
                "{\"title\":\"Add a key\",\"head\":\"fork-owner:feat/key\",\"base\":\"main\",\"body\":\"## Problem\"}",
                lastBody);
    }

    @Test
    void aRefusedPullSaysWhyBeyondValidationFailed() {
        reply(
                "POST",
                "/repos/octocat/gh-luna/pulls",
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"resource\":\"PullRequest\","
                        + "\"message\":\"A pull request already exists for octocat:feat/key.\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).createPull(REPO, new PullDraft("Add", "", "feat/key", "main")));
        assertEquals("Validation Failed: A pull request already exists for octocat:feat/key.", failure.getMessage());
    }

    @Test
    void aRefusedIssueShowsGitHubsReason() {
        reply("POST", "/repos/octocat/gh-luna/issues", 410, "{\"message\":\"Issues are disabled for this repo\"}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN))
                        .createIssue(REPO, new IssueDraft("Crash", "", List.of(), List.of(), Optional.empty())));
        assertEquals("Issues are disabled for this repo", failure.getMessage());
    }

    @Test
    void checkRollupsAskEveryCommitOfAPageInOneQueryAndCountSkippedChecksAsPassed() throws IOException {
        // #338's head: GitHub's rollup is a success with one of three check runs skipped
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{
                  "c0":{"statusCheckRollup":{"state":"SUCCESS","contexts":{"totalCount":3,
                    "checkRunCountsByState":[{"state":"SUCCESS","count":2},{"state":"SKIPPED","count":1}],
                    "statusContextCountsByState":[]}}},
                  "c1":{"statusCheckRollup":{"state":"FAILURE","contexts":{"totalCount":4,
                    "checkRunCountsByState":[{"state":"SUCCESS","count":2},{"state":"FAILURE","count":1}],
                    "statusContextCountsByState":[{"state":"SUCCESS","count":1}]}}},
                  "c2":{"statusCheckRollup":{"state":"EXPECTED","contexts":{"totalCount":2,
                    "checkRunCountsByState":[{"state":"IN_PROGRESS","count":1}],
                    "statusContextCountsByState":[{"state":"SUCCESS","count":1}]}}},
                  "c3":{"statusCheckRollup":null},
                  "c4":null}}}""");

        Map<String, CheckRollup> rollups =
                client(Optional.of(TOKEN)).checkRollups(REPO, List.of("aaa", "bbb", "ccc", "ddd", "eee"));

        assertEquals(1, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertTrue(lastBody.contains("c4: object(oid: $c4)"), lastBody);
        assertTrue(lastBody.contains("\"c0\":\"aaa\""), "each hash is a variable, never spliced into the query");
        assertEquals(new CheckRollup(CheckRollup.State.SUCCESS, 3, 3), rollups.get("aaa"));
        assertEquals(new CheckRollup(CheckRollup.State.FAILURE, 3, 4), rollups.get("bbb"));
        assertEquals(
                new CheckRollup(CheckRollup.State.PENDING, 1, 2),
                rollups.get("ccc"),
                "a required check not reported yet keeps the commit pending");
        assertEquals(CheckRollup.NONE, rollups.get("ddd"), "a commit with no check");
        assertEquals(CheckRollup.NONE, rollups.get("eee"), "a commit GitHub does not know");
    }

    @Test
    void checkRollupsOfMoreThanAQueryHoldsAreAskedInSeveralQueries() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{}}}");
        List<String> shas = IntStream.range(0, PullClient.ROLLUP_CHUNK + 1)
                .mapToObj(index -> "sha" + index)
                .toList();

        Map<String, CheckRollup> rollups = client(Optional.of(TOKEN)).checkRollups(REPO, shas);

        assertEquals(2, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertEquals(shas.size(), rollups.size());
    }

    @Test
    void aRefusedCheckRollupQueryIsAFailure() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Resource not accessible by integration\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).checkRollups(REPO, List.of("aaa")));

        assertEquals("Resource not accessible by integration", failure.getMessage());
    }

    @Test
    void manyBranchesAreSortedByTheirLatestCommitAcrossPagesAndKeepTheDefaultOne() throws IOException {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        HttpServer paged = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        paged.createContext("/", exchange -> {
            String query = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            asked.add(query);
            String nodes;
            String answer;
            if (query.contains("qualifiedName")) {
                answer = "{\"data\":{\"repository\":{\"b0\":{\"compare\":{\"aheadBy\":1,\"behindBy\":3}}}}}";
            } else {
                boolean second = query.contains("\"after\":\"c1\"");
                nodes = second
                        ? "{\"name\":\"zz-newest\",\"target\":{\"committedDate\":\"2026-12-01T00:00:00Z\"}}"
                        : IntStream.range(0, 100)
                                .mapToObj(index -> "{\"name\":\"" + (index == 99 ? "main" : "a" + index)
                                        + "\",\"target\":{\"committedDate\":\"" + (2020 - index / 50)
                                        + "-01-01T00:00:00Z\"},\"compare\":{\"aheadBy\":0,\"behindBy\":0}}")
                                .collect(Collectors.joining(","));
                answer = "{\"data\":{\"repository\":{\"refs\":{\"pageInfo\":{\"hasNextPage\":" + !second
                        + ",\"endCursor\":\"c1\"},\"nodes\":[" + nodes + "]}}}}";
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        paged.start();
        try {
            PullClient.BranchPage page = new PullClient(
                            () -> Optional.of(TOKEN),
                            "http://127.0.0.1:" + paged.getAddress().getPort())
                    .branches(REPO, "main");

            assertEquals(
                    new Branch("zz-newest", Optional.of(new Branch.Gap(3, 1))),
                    page.branches().getFirst());
            assertEquals(100, page.branches().size());
            assertEquals("main", page.branches().getLast().name(), "the default branch is never left out");
            assertEquals(PullClient.BranchPage.Cut.OLDER, page.cut());
            assertEquals(3, asked.size());
            assertFalse(asked.get(2).contains("$b1"), "only the branches without counts are compared");
        } finally {
            paged.stop(0);
        }
    }

    @Test
    void aBranchNameManyForksUseIsAskedAgainForTheClonesOwner() throws IOException {
        String stranger = "{\"number\":%d,\"title\":\"Theirs\",\"state\":\"OPEN\",\"baseRefName\":\"main\","
                + "\"headRefOid\":\"bbb\",\"headRepositoryOwner\":{\"login\":\"stranger\"}}";
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"repository\":{\"p0\":{\"nodes\":["
                        + IntStream.range(0, 5).mapToObj(stranger::formatted).collect(Collectors.joining(","))
                        + "]}}}}");
        reply("GET", "/repos/octocat/gh-luna/pulls", 200, """
                [{"number":3,"title":"Mine","state":"closed","merged_at":"2026-11-01T10:00:00Z","user":{"login":"octocat"},
                  "head":{"ref":"patch-1","sha":"ccc","user":{"login":"Octocat"}},"base":{"ref":"main"}}]""");

        List<BranchPull> pulls =
                client(Optional.of(TOKEN)).branchPulls(List.of(REPO), List.of("patch-1"), Set.of("octocat"));

        assertEquals(1, pulls.size());
        assertEquals(3, pulls.getFirst().number());
        assertEquals(WorkItem.State.MERGED, pulls.getFirst().state());
        assertEquals("Octocat", pulls.getFirst().headOwner());
    }
}
