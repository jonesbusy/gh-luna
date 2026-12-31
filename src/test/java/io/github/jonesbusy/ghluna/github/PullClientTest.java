package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Runs the real pull request client against a local fake API: no network, no real token. */
class PullClientTest extends FakeGitHub {

    private static final String PULL = "/repos/octocat/gh-luna/pulls/42";
    private static final String CHECK_RUNS = "/repos/octocat/gh-luna/commits/abc123/check-runs";
    private static final String STATUSES = "/repos/octocat/gh-luna/commits/abc123/status";

    /** Every part the pull request screen reads, as the app reads them: the checks follow the head. */
    private static PullDetail load(PullClient client, RepoRef repo, int number) throws IOException {
        PullRequest pull = client.pull(repo, number);
        return new PullDetail(
                pull, client.reviews(repo, number), client.comments(repo, number), client.checks(repo, pull.headSha()));
    }

    private PullClient client(Optional<Token> token) {
        return new PullClient(() -> token, endpoint());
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
    void loginCompletionSearchesUsersAndVerifiesTypedNames() throws IOException {
        PullClient client = client(Optional.of(TOKEN));
        reply("GET", "/search/users", 200, "{\"items\":[{\"login\":\"Dana\"}]}");
        assertEquals(List.of("Dana"), client.searchUsers("dan"));
        assertEquals("q=dan%20in%3Alogin%20type%3Auser&per_page=20", lastQuery);
        reply("GET", "/users/dana", 200, "{\"login\":\"Dana\",\"type\":\"User\"}");
        assertEquals(Optional.of("Dana"), client.userLogin("dana"));
        reply("GET", "/users/typo", 404, "{}");
        assertTrue(client.userLogin("typo").isEmpty());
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
    void aThreadReadAloneLeavesOutWhatGitHubHidesAndCountsTheRest() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"node":{"id":"T1","path":"src/App.java","isResolved":false,"isOutdated":true,
                  "diffSide":"RIGHT","startDiffSide":"LEFT","line":null,"startLine":null,
                  "originalLine":12,"originalStartLine":10,
                  "pullRequest":{"title":"Add the thing","headRefOid":"def456"},
                  "first":{"totalCount":104,"nodes":[
                    {"databaseId":5,"isMinimized":false,"author":{"login":"bob"},"body":"Why?",
                     "createdAt":"2026-01-01T00:00:00Z","diffHunk":"@@ -1 +1 @@\\n-a\\n+b",
                     "originalCommit":{"oid":"abc123"}}]},
                  "comments":{"nodes":[
                    {"databaseId":7,"isMinimized":true,"author":{"login":"spam"},"body":"SECRET",
                     "createdAt":"2026-01-02T00:00:00Z"},
                    {"databaseId":8,"isMinimized":false,"author":null,"body":"Because",
                     "createdAt":"2026-01-03T00:00:00Z"}]}}}}
                """);

        ThreadDetail detail = client(Optional.of(TOKEN)).threadDetail("T1");

        assertEquals(
                new ThreadDetail(
                        new ReviewThread(
                                "T1",
                                "src/App.java",
                                false,
                                true,
                                false,
                                0,
                                0,
                                12,
                                Optional.of("abc123"),
                                List.of(
                                        new ReviewThread.Note(5, "bob", Instant.parse("2026-01-01T00:00:00Z"), "Why?"),
                                        new ReviewThread.Note(
                                                8, "", Instant.parse("2026-01-03T00:00:00Z"), "Because"))),
                        "Add the thing",
                        "def456",
                        "@@ -1 +1 @@\n-a\n+b",
                        10,
                        true,
                        1,
                        101),
                detail);
        assertEquals(List.of("POST /graphql"), requests);
        assertTrue(lastBody.contains("query(") && !lastBody.contains("mutation"), lastBody);
    }

    @Test
    void aThreadThatIsGoneIsRefused() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"node\":null}}");
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).threadDetail("T1"));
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
    void describeSendsOnlyTheNewDescription() throws IOException {
        reply("PATCH", PULL, 200, "{}");
        client(Optional.of(TOKEN)).describe(REPO, 42, "## Why\nBecause");
        assertEquals("{\"body\":\"## Why\\nBecause\"}", lastBody);
        assertEquals(List.of("PATCH " + PULL), requests);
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
        assertEquals("GitHub has no issue, pull request or discussion #12 in octocat/gh-luna", missing.getMessage());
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
    void subscriptionByNodeDoesNotLookUpAnIssue() throws IOException {
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"updateSubscription\":{\"subscribable\":{\"viewerSubscription\":\"SUBSCRIBED\"}}}}");
        client(Optional.of(TOKEN)).subscribe("D_1", Subscription.SUBSCRIBED);
        assertEquals(List.of("POST /graphql"), requests);
        assertTrue(lastBody.contains("\"id\":\"D_1\""));
    }

    @Test
    void partialResultsResolveEitherKind() throws IOException {
        reply("POST", "/graphql", 200, """
 {"errors":[{"message":"missing issue"}],"data":{"repository":{"discussion":{"number":12}}}}
 """);
        assertEquals(WorkItem.Kind.DISCUSSION, client(Optional.of(TOKEN)).kind(REPO, 12));
        reply("POST", "/graphql", 200, """
 {"errors":[{"message":"missing discussion"}],"data":{"repository":{"issueOrPullRequest":{"__typename":"PullRequest"}}}}
 """);
        assertEquals(WorkItem.Kind.PULL_REQUEST, client(Optional.of(TOKEN)).kind(REPO, 12));
    }

    @Test
    void remotePullStartsWithHeadMessageAndDefaultTemplate() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"ref":{"target":{"message":"New feature"}},
                "pullRequestTemplates":[{"filename":"custom.md","body":"Other"},
                {"filename":"PULL_REQUEST_TEMPLATE.md","body":"## Problem"}]}}}
                """);
        assertEquals(
                new PullClient.PullForm("New feature", Optional.of("## Problem")),
                client(Optional.of(TOKEN)).pullForm(REPO, "feat/new"));
        assertTrue(lastBody.contains("refs/heads/feat/new"));
    }
}
