package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Copilot's work on GitHub, in the shapes GitHub answered with in December 2026. */
class CloudAgentClientTest extends FakeGitHub {

    private static final String TASKS = "/agents/tasks";
    private static final String RUNS = "/repos/octocat/gh-luna/actions/runs";

    private CloudAgentClient client() {
        return new CloudAgentClient(() -> Optional.of(TOKEN), endpoint());
    }

    private static String task(String id, long repo, String state, String archived, String artifacts) {
        return """
                {"archived_at":%s,"artifacts":[%s],"created_at":"2026-11-18T03:55:09.025659462Z","creator":{"id":1},
                 "creator_type":"user","id":"%s","name":"Fix the build","owner":{"id":1},
                 "repository":{"id":%d,"owner":{"id":1}},"session_count":1,"state":"%s",
                 "updated_at":"2026-11-18T03:57:41.573055498Z"}""".formatted(archived, artifacts, id, repo, state);
    }

    private static String run(long id, String path, String branch, String status, String conclusion) {
        return """
                {"id":%d,"name":"Running Copilot Code Review","path":"%s","head_branch":"%s","status":"%s",
                 "conclusion":%s,"pull_requests":[],"created_at":"2026-12-15T11:49:16Z",
                 "updated_at":"2026-12-15T11:53:28Z","html_url":"https://github.com/octocat/gh-luna/actions/runs/%d"}""".formatted(id, path, branch, status, conclusion, id);
    }

    private static final String REVIEWER = "copilot-pull-request-reviewer";
    private static final String ERROR = "Copilot encountered an error and was unable to review this pull request.";

    /** No review anywhere, unless a test says otherwise after it. */
    @BeforeEach
    void noReview() {
        reply("POST", "/graphql", 200, reviews(""));
    }

    private static String reviews(String... pulls) {
        return """
                {"data":{"viewer":{"login":"octocat"},"reviewed":{"nodes":[%s]},"asked":{"nodes":[]},
                 "repository":{"pullRequests":{"nodes":[]}}}}""".formatted(String.join(",", pulls));
    }

    /** What the search on the pull requests of the user finds, then the one on a repository. */
    private void mine(String... pulls) {
        graphqlWhen.add(Map.entry(List.of("involves:@me"), reviews(pulls)));
    }

    private void in(RepoRef repo, String... pulls) {
        graphqlWhen.add(Map.entry(List.of("repo:" + repo.fullName() + " "), reviews(pulls)));
    }

    private static String pull(int number, String requests, String pending, String answers) {
        return """
                {"number":%d,"title":"Edit %d","state":"OPEN","url":"https://github.com/octocat/gh-luna/pull/%d",
                 "headRefName":"feat/x","repository":{"nameWithOwner":"octocat/gh-luna"},
                 "timelineItems":{"nodes":[%s]},"reviewRequests":{"nodes":[%s]},"reviews":{"nodes":[%s]}}""".formatted(number, number, number, requests, pending, answers);
    }

    private static String asked(String actor, String reviewer, Instant at) {
        return """
                {"createdAt":"%s","actor":{"login":"%s"},"requestedReviewer":{"login":"%s"}}""".formatted(at, actor, reviewer);
    }

    private static String answer(Instant at, String text) {
        return """
                {"url":"https://github.com/review/%d","submittedAt":"%s","bodyText":"%s"}""".formatted(at.getEpochSecond(), at, text);
    }

    private static final String PENDING = "{\"requestedReviewer\":{\"login\":\"" + REVIEWER + "\"}}";
    private static final Instant ASKED = Instant.parse("2026-12-15T11:49:07Z");
    private static final Instant ANSWERED = Instant.parse("2026-12-15T11:53:36Z");

    @Test
    void aTaskIsNamedByItsPullRequestAndItsRepositoryAndAnArchivedOneIsLeftOut() throws IOException {
        String artifacts = """
                {"provider":"github","type":"pull","data":{"global_id":"PR_1","id":9}},
                {"provider":"github","type":"branch","data":{"base_ref":"main","head_ref":"copilot/fix"}}""";
        reply(
                "GET",
                TASKS,
                200,
                "{\"tasks\":["
                        + String.join(
                                ",",
                                task("a", 7, "completed", "null", artifacts),
                                task("b", 0, "waiting_for_user", "null", ""),
                                task("c", 7, "cancelled", "\"2026-12-28T10:10:58.069887325Z\"", ""),
                                task("d", 8, "new_state", "null", ""))
                        + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        graphqlWhen.add(Map.entry(List.of("nodes(ids:"), """
                {"data":{"nodes":[{"id":"PR_1","author":{"__typename":"Bot","login":"copilot-swe-agent"},"number":22,"title":"Fix it","state":"MERGED",
                 "repository":{"nameWithOwner":"octocat/gh-luna"}},null]},"errors":[{"message":"one is gone"}]}"""));

        CloudRuns found = client().runs(List.of());

        List<CloudRun> tasks = found.tasks().orElseThrow();
        assertEquals(List.of("a", "b", "d"), tasks.stream().map(CloudRun::id).toList());
        CloudRun first = tasks.getFirst();
        assertEquals(Optional.of(REPO), first.repo());
        assertEquals(Optional.of("copilot/fix"), first.branch());
        assertEquals(
                Optional.of(
                        new CloudRun.Pull(new ItemRef(REPO, 22), "Fix it", "merged", false, ReviewDecision.NONE, true)),
                first.pull());
        assertEquals("https://github.com/octocat/gh-luna/tasks/a", first.url());
        assertEquals(CloudRun.State.WAITING_FOR_USER, tasks.get(1).state());
        assertEquals(Optional.empty(), tasks.get(1).repo(), "GitHub gives 0 for a task about no repository");
        assertEquals(CloudRun.State.UNKNOWN, tasks.get(2).state());
        assertEquals(Optional.empty(), tasks.get(2).repo(), "a repository that cannot be read hides no task");
        assertEquals(List.of(), found.failures());
        assertTrue(requests.stream().allMatch(asked -> asked.startsWith("GET ") || asked.equals("POST /graphql")));
    }

    @Test
    void aPullRequestWithoutItsGraphqlIdIsFoundOnTheBranchByItsOwnId() throws IOException {
        String artifacts = """
                {"provider":"github","type":"pull","data":{"global_id":"","id":9}},
                {"provider":"github","type":"branch","data":{"base_ref":"main","head_ref":"copilot/fix"}}""";
        reply("GET", TASKS, 200, "{\"tasks\":[" + task("a", 7, "completed", "null", artifacts) + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        reply("GET", "/repos/octocat/gh-luna/pulls", 200, """
                [{"id":10,"number":31,"title":"Another","state":"open","merged_at":null},
                 {"id":9,"user":{"type":"Bot","login":"Copilot"},"number":30,"title":"Fix it","state":"closed","merged_at":"2026-11-19T00:00:00Z"}]""");

        CloudRun found = client().runs(List.of()).tasks().orElseThrow().getFirst();

        assertEquals(
                Optional.of(new CloudRun.Pull(
                        new ItemRef(REPO, 30), "Fix it", "merged", false, ReviewDecision.UNKNOWN, true)),
                found.pull());
    }

    @Test
    void aPullRequestOpenedInTheNameOfTheUserIsTheAgentsWhenAssignedToIt() throws IOException {
        String artifacts = """
                {"provider":"github","type":"pull","data":{"global_id":"%s","id":9}},
                {"provider":"github","type":"branch","data":{"base_ref":"main","head_ref":"copilot/fix"}}""";
        reply(
                "GET",
                TASKS,
                200,
                "{\"tasks\":[" + task("a", 7, "in_progress", "null", artifacts.formatted("")) + ","
                        + task("b", 7, "in_progress", "null", artifacts.formatted("PR_1")) + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        String rest = """
                [{"id":9,"user":{"type":"User","login":"octocat"},"assignees":[{"type":"User","login":"octocat"},
                 {"type":"Bot","login":"Copilot"}],"number":30,"title":"Fix it","state":"open","merged_at":null}]""";
        String graphql = """
                {"data":{"nodes":[{"id":"PR_1","author":{"__typename":"User","login":"octocat"},"number":31,
                 "title":"Fix it","state":"OPEN","repository":{"nameWithOwner":"octocat/gh-luna"},
                 "assignedActors":{"nodes":[{"__typename":"User"},{"__typename":"Bot","login":"copilot-swe-agent"}]}}]}}""";
        reply("GET", "/repos/octocat/gh-luna/pulls", 200, rest);
        graphqlWhen.add(Map.entry(List.of("nodes(ids:"), graphql));
        assertEquals(List.of(true, true), byTheAgent());

        reply("GET", "/repos/octocat/gh-luna/pulls", 200, rest.replace("Copilot", "dependabot[bot]"));
        graphqlWhen.clear();
        graphqlWhen.add(Map.entry(List.of("nodes(ids:"), graphql.replace("copilot-swe-agent", "dependabot")));
        assertEquals(List.of(false, false), byTheAgent());
    }

    @Test
    void theDraftAndTheReviewDecisionOfAPullRequestAreRead() throws IOException {
        String artifacts = """
                {"provider":"github","type":"pull","data":{"global_id":"%s","id":9}},
                {"provider":"github","type":"branch","data":{"base_ref":"main","head_ref":"copilot/fix"}}""";
        reply(
                "GET",
                TASKS,
                200,
                "{\"tasks\":[" + task("a", 7, "completed", "null", artifacts.formatted("PR_1")) + ","
                        + task("b", 7, "completed", "null", artifacts.formatted("")) + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        reply("GET", "/repos/octocat/gh-luna/pulls", 200, """
                [{"id":9,"user":{"type":"Bot","login":"Copilot"},"number":30,"title":"Fix it","state":"open","draft":true}]""");
        graphqlWhen.add(Map.entry(List.of("nodes(ids:", "isDraft reviewDecision"), """
                {"data":{"nodes":[{"id":"PR_1","number":31,"title":"Fix it","state":"OPEN","isDraft":false,
                 "reviewDecision":"CHANGES_REQUESTED","repository":{"nameWithOwner":"octocat/gh-luna"}}]}}"""));

        List<CloudRun.Pull> pulls = client().runs(List.of()).tasks().orElseThrow().stream()
                .map(run -> run.pull().orElseThrow())
                .toList();

        assertFalse(pulls.getFirst().draft());
        assertEquals(ReviewDecision.CHANGES_REQUESTED, pulls.getFirst().review());
        assertTrue(pulls.getLast().draft());
        assertEquals(ReviewDecision.UNKNOWN, pulls.getLast().review(), "GitHub's REST API gives no decision");
    }

    private List<Boolean> byTheAgent() throws IOException {
        return client().runs(List.of()).tasks().orElseThrow().stream()
                .map(run -> run.pull().orElseThrow().codingAgent())
                .toList();
    }

    @Test
    void stoppingCancelsTheOneActiveRunOfTheAgentOnTheBranch() throws IOException {
        String agent = "dynamic/copilot-swe-agent/copilot";
        reply(
                "GET",
                RUNS,
                200,
                "{\"workflow_runs\":["
                        + String.join(
                                ",",
                                run(1, agent, "copilot/fix", "completed", "\"success\""),
                                run(2, agent, "copilot/other", "in_progress", "null"),
                                run(3, "dynamic/agents/" + REVIEWER, "copilot/fix", "in_progress", "null"),
                                run(4, agent, "copilot/fix", "in_progress", "null"))
                        + "]}");
        reply("POST", RUNS + "/4/cancel", 202, "{}");
        client().stop(REPO, "copilot/fix");
        assertEquals(List.of("GET " + RUNS, "POST " + RUNS + "/4/cancel"), requests);
    }

    @Test
    void deletingATaskAcceptsAnEmptyAnswerAndReportsARefusal() throws IOException {
        reply("DELETE", TASKS + "/one", 204, "");
        client().delete("one");
        assertEquals(List.of("DELETE " + TASKS + "/one"), requests);

        reply("DELETE", TASKS + "/two", 403, "{\"message\":\"Resource not accessible\"}");
        IOException refused = assertThrows(IOException.class, () -> client().delete("two"));
        assertEquals("Resource not accessible", refused.getMessage());
    }

    @Test
    void nothingIsCancelledWithoutExactlyOneActiveRun() {
        String agent = "dynamic/copilot-swe-agent/copilot";
        for (String listed : List.of(
                run(1, agent, "copilot/fix", "completed", "\"cancelled\""),
                run(1, agent, "copilot/fix", "queued", "null") + ","
                        + run(2, agent, "copilot/fix", "in_progress", "null"))) {
            reply("GET", RUNS, 200, "{\"workflow_runs\":[" + listed + "]}");
            assertThrows(IOException.class, () -> client().stop(REPO, "copilot/fix"));
        }
        assertTrue(requests.stream().noneMatch(asked -> asked.startsWith("POST")));
    }

    @Test
    void twoPullArtifactsGiveNoUnambiguousTarget() throws IOException {
        String artifacts = """
                {"provider":"github","type":"pull","data":{"global_id":"PR_1"}},
                {"provider":"github","type":"pull","data":{"global_id":"PR_2"}}""";
        reply("GET", TASKS, 200, "{\"tasks\":[" + task("a", 7, "completed", "null", artifacts) + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        assertTrue(
                client().runs(List.of()).tasks().orElseThrow().getFirst().pull().isEmpty());
        assertTrue(bodies.stream().noneMatch(body -> body.contains("nodes(ids:")));
    }

    @Test
    void repositoryNamesAreAskedOnce() throws IOException {
        reply("GET", TASKS, 200, "{\"tasks\":[" + task("a", 7, "idle", "null", "") + "]}");
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        CloudAgentClient client = client();

        client.runs(List.of());
        client.runs(List.of());

        assertEquals(1, requests.stream().filter("GET /repositories/7"::equals).count());
    }

    private List<CloudRun> reviewed(List<RepoRef> repos) throws IOException {
        reply("GET", TASKS, 200, "{\"tasks\":[]}");
        CloudRuns found = client().runs(repos);
        assertEquals(List.of(), found.failures());
        assertTrue(found.reviewsWhole());
        return found.reviews();
    }

    @Test
    void visitingARepositoryListsOnlyTheReviewsTheUserAskedForThere() throws IOException {
        String done = answer(ANSWERED, "Changes recommended");
        in(
                REPO,
                pull(1, asked("someone", REVIEWER, ASKED), "", done),
                pull(2, "", "", done),
                pull(3, asked("octocat", "someone", ASKED), "", done),
                pull(4, asked("octocat", REVIEWER, ASKED), "", done));

        List<CloudRun> reviews = reviewed(List.of(REPO));

        assertEquals(
                List.of("octocat/gh-luna#4"),
                reviews.stream().map(CloudRun::id).toList(),
                "neither a review asked by someone else, nor an automatic one, nor a request to a person");
        CloudRun review = reviews.getFirst();
        assertEquals(CloudRun.State.COMPLETED, review.state());
        assertEquals("Edit 4", review.title());
        assertEquals(4, review.pull().orElseThrow().ref().number());
        assertEquals(ASKED, review.created());
        assertEquals(ANSWERED, review.updated());
        assertEquals("https://github.com/review/" + ANSWERED.getEpochSecond(), review.url());
        assertTrue(requests.stream()
                .noneMatch(asked -> asked.contains("/actions/runs") || asked.contains("/agents/repos")));
    }

    @Test
    void aReviewIsFoundWithoutVisitingItsRepositoryAndListedOnce() throws IOException {
        String pull = pull(4, asked("octocat", REVIEWER, ASKED), "", answer(ANSWERED, "Fine"));
        mine(pull);
        assertEquals(1, reviewed(List.of()).size());
        in(REPO, pull);
        assertEquals(1, reviewed(List.of(REPO)).size());
    }

    @Test
    void aRequestTheSearchDoesNotKnowYetIsFoundOnThePullRequestsChangedLast() throws IOException {
        String fresh = pull(5, asked("octocat", REVIEWER, Instant.now()), PENDING, "");
        graphqlWhen.add(Map.entry(
                List.of("repo:octocat/gh-luna "),
                reviews("").replace("\"pullRequests\":{\"nodes\":[]", "\"pullRequests\":{\"nodes\":[" + fresh + "]")));
        CloudRun review = reviewed(List.of(REPO)).getFirst();
        assertEquals(CloudRun.State.IN_PROGRESS, review.state());
        assertEquals("https://github.com/octocat/gh-luna/pull/5", review.url());
    }

    @Test
    void theStateOfAReviewComesFromWhatFollowedTheLastRequestOfTheUser() throws IOException {
        Instant recent = Instant.now().minus(Duration.ofMinutes(5));
        String again = asked("octocat", REVIEWER, ASKED) + "," + asked("octocat", REVIEWER, recent);
        String old = answer(ANSWERED, "Fine");
        for (Map.Entry<String, CloudRun.State> each : Map.of(
                        pull(1, again, PENDING, old), CloudRun.State.IN_PROGRESS,
                        pull(1, asked("octocat", REVIEWER, ASKED), PENDING, ""), CloudRun.State.TIMED_OUT,
                        pull(1, again, "", old), CloudRun.State.CANCELLED,
                        pull(1, again, "", old + "," + answer(recent.plusSeconds(60), ERROR)), CloudRun.State.FAILED,
                        pull(
                                        1,
                                        asked("octocat", REVIEWER, ASKED) + "," + asked("someone", REVIEWER, recent),
                                        PENDING,
                                        old),
                                CloudRun.State.COMPLETED)
                .entrySet()) {
            graphqlWhen.clear();
            mine(each.getKey());
            assertEquals(each.getValue(), reviewed(List.of()).getFirst().state(), each.getKey());
        }
    }

    @Test
    void theReviewsAskedForLastAreKept() throws IOException {
        mine(IntStream.rangeClosed(1, CloudAgentClient.REVIEWS_LIMIT + 5)
                .mapToObj(at -> pull(at, asked("octocat", REVIEWER, ASKED.plusSeconds(at)), "", ""))
                .toArray(String[]::new));
        List<CloudRun> reviews = reviewed(List.of());
        assertEquals(CloudAgentClient.REVIEWS_LIMIT, reviews.size());
        assertEquals("octocat/gh-luna#25", reviews.getFirst().id());
    }

    @Test
    void aReviewPastTheLimitNeverShowsWhileTheOthersAreRead() throws IOException {
        mine(IntStream.range(1, CloudAgentClient.REVIEWS_LIMIT)
                .mapToObj(at -> pull(100 + at, asked("octocat", REVIEWER, ASKED.plusSeconds(at)), "", ""))
                .toArray(String[]::new));
        in(
                REPO,
                pull(1, asked("octocat", REVIEWER, ASKED.minusSeconds(2)), "", ""),
                pull(2, asked("octocat", REVIEWER, ASKED.minusSeconds(1)), "", ""));
        List<CloudRuns> partial = Collections.synchronizedList(new ArrayList<>());
        List<CloudRun> last = client().runs(List.of(REPO), partial::add).reviews();
        assertEquals(CloudAgentClient.REVIEWS_LIMIT, last.size());
        assertEquals("octocat/gh-luna#2", last.getLast().id());
        assertEquals(
                List.of(last),
                partial.stream()
                        .map(CloudRuns::reviews)
                        .filter(reviews -> !reviews.isEmpty())
                        .distinct()
                        .toList());
    }

    @Test
    void onePullRequestThatCannotBeReadHidesNoOther() throws IOException {
        String found = reviews("null", pull(4, asked("octocat", REVIEWER, ASKED), "", ""));
        graphqlWhen.add(Map.entry(
                List.of("involves:@me"),
                found.substring(0, found.length() - 1) + ",\"errors\":[{\"message\":\"SSO\"}]}"));
        assertEquals(1, reviewed(List.of()).size());
    }

    private static String tasks(String... tasks) {
        return "{\"tasks\":[" + String.join(",", tasks) + "]}";
    }

    @Test
    void cursorPagesMergeByIdKeepingTheNewestAnswerAndOnlyTheTasksOfTheUserAreAsked() throws IOException {
        String first = task("a", 7, "queued", "null", "");
        String second = task("b", 7, "completed", "null", "");
        String latest = task("a", 7, "completed", "null", "").replace("03:57", "04:57");
        reply("GET", TASKS, 200, tasks(first));
        links.put(
                "GET " + TASKS,
                "<https://api.github.com/agents/tasks?page=1>; rel=\"first\", <https://api.github.com/agents/tasks?cursor=K+2%2F.3&per_page=50>; rel=\"next\"");
        reply("GET", TASKS + "?cursor=K+2%2F.3&per_page=50&is_archived=false", 200, tasks(latest, second));
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        List<CloudRuns> partial = Collections.synchronizedList(new ArrayList<>());
        CloudRuns result = client().runs(List.of(REPO), partial::add);
        assertTrue(result.failures().isEmpty());
        assertEquals(3, partial.size(), "each page of tasks as it arrives, and the reviews at once");
        assertEquals(
                List.of(1, 2),
                partial.stream()
                        .flatMap(page -> page.tasks().stream())
                        .map(List::size)
                        .distinct()
                        .toList());
        assertEquals(
                List.of("a", "b"),
                result.tasks().orElseThrow().stream().map(CloudRun::id).toList());
        assertEquals(
                CloudRun.State.COMPLETED,
                result.tasks().orElseThrow().getFirst().state());
        assertEquals(2, requests.stream().filter(("GET " + TASKS)::equals).count());
        assertEquals(1, requests.stream().filter("GET /repositories/7"::equals).count());
        assertTrue(requests.stream().noneMatch(asked -> asked.contains("/agents/repos")));
    }

    @Test
    void aRateLimitOnTheNextPageKeepsProgressAndStopsTaskDiscovery() throws IOException {
        reply("GET", TASKS, 200, tasks(task("a", 0, "queued", "null", "")));
        links.put("GET " + TASKS, "<https://api.github.com/agents/tasks?cursor=next>; rel=\"next\"");
        reply(
                "GET",
                TASKS + "?cursor=next&per_page=50&is_archived=false",
                429,
                "{\"message\":\"Rate limit exceeded\"}");
        CloudRuns result = client().runs(List.of(REPO));
        assertEquals("a", result.tasks().orElseThrow().getFirst().id());
        assertEquals(List.of("tasks: Rate limit exceeded"), result.failures());
    }

    @Test
    void rejectedTokensInvalidateTheWholeRead() {
        reply("GET", TASKS, 401, "{}");
        assertThrows(ViewerClient.RejectedTokenException.class, () -> client().runs(List.of(REPO)));
    }

    @Test
    void onePartThatFailsLeavesTheOthers() throws IOException {
        RepoRef gone = new RepoRef("octocat", "gone");
        reply("GET", TASKS, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        mine(pull(4, asked("octocat", REVIEWER, ASKED), "", ""));
        graphqlWhen.add(Map.entry(List.of("repo:octocat/gone "), """
                {"data":{"viewer":{"login":"octocat"},"reviewed":{"nodes":[]},"asked":{"nodes":[]},"repository":null},
                 "errors":[{"message":"Could not resolve to a Repository"}]}"""));

        CloudRuns found = client().runs(List.of(REPO, gone));

        assertEquals(Optional.empty(), found.tasks());
        assertEquals(1, found.reviews().size());
        assertFalse(found.reviewsWhole());
        assertEquals(
                List.of(
                        "tasks: Resource not accessible by personal access token",
                        "reviews of octocat/gone: Could not resolve to a Repository"),
                found.failures());
    }

    @Test
    void withoutATokenNothingIsAsked() {
        CloudAgentClient client = new CloudAgentClient(Optional::empty, endpoint());

        assertThrows(SignInRequired.class, () -> client.runs(List.of(REPO)));
        assertEquals(List.of(), requests);
    }

    @Test
    void theSessionsOfATask() throws IOException {
        reply("GET", TASKS + "/a", 200, """
                {"id":"a","sessions":[
                 {"id":"2","name":"Again","state":"failed","created_at":"2026-11-18T05:00:00Z",
                  "error":{"message":"No runner"},"model":""},
                 {"id":"1","name":"First","state":"completed","created_at":"2026-11-18T03:55:14Z",
                  "completed_at":"2026-11-18T03:57:40Z","model":"gpt"}]}""");

        List<CloudSession> sessions = client().sessions("a");

        assertEquals(
                List.of("First", "Again"),
                sessions.stream().map(CloudSession::name).toList());
        assertEquals(List.of("1", "2"), sessions.stream().map(CloudSession::id).toList());
        assertEquals(
                Optional.of(Instant.parse("2026-11-18T03:57:40Z")),
                sessions.getFirst().completed());
        assertEquals("No runner", sessions.getLast().error());
        assertEquals(Optional.empty(), sessions.getLast().completed());
    }
}
