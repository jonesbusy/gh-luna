package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Copilot's work on GitHub, in the shapes GitHub answered with in December 2026. */
class CloudAgentClientTest extends FakeGitHub {

    private static final String TASKS = "/agents/tasks";
    private static final String REPO_TASKS = "/agents/repos/octocat/gh-luna/tasks";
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

    private static final String REVIEWER = "dynamic/agents/copilot-pull-request-reviewer";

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
        reply("POST", "/graphql", 200, """
                {"data":{"nodes":[{"id":"PR_1","author":{"__typename":"Bot","login":"copilot-swe-agent"},"number":22,"title":"Fix it","state":"MERGED",
                 "repository":{"nameWithOwner":"octocat/gh-luna"}},null]},"errors":[{"message":"one is gone"}]}""");

        CloudRuns found = client().runs(List.of());

        List<CloudRun> tasks = found.tasks().orElseThrow();
        assertEquals(List.of("a", "b", "d"), tasks.stream().map(CloudRun::id).toList());
        CloudRun first = tasks.getFirst();
        assertEquals(Optional.of(REPO), first.repo());
        assertEquals(Optional.of("copilot/fix"), first.branch());
        assertEquals(Optional.of(new CloudRun.Pull(new ItemRef(REPO, 22), "Fix it", "merged", true)), first.pull());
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

        assertEquals(Optional.of(new CloudRun.Pull(new ItemRef(REPO, 30), "Fix it", "merged", true)), found.pull());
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
        reply("POST", "/graphql", 200, graphql);
        assertEquals(List.of(true, true), byTheAgent());

        reply("GET", "/repos/octocat/gh-luna/pulls", 200, rest.replace("Copilot", "dependabot[bot]"));
        reply("POST", "/graphql", 200, graphql.replace("copilot-swe-agent", "dependabot"));
        assertEquals(List.of(false, false), byTheAgent());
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
                                run(3, REVIEWER, "copilot/fix", "in_progress", "null"),
                                run(4, agent, "copilot/fix", "in_progress", "null"))
                        + "]}");
        reply("POST", RUNS + "/4/cancel", 202, "{}");
        client().stop(REPO, "copilot/fix");
        assertEquals(List.of("GET " + RUNS, "POST " + RUNS + "/4/cancel"), requests);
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
        assertTrue(requests.stream().noneMatch(request -> request.contains("graphql")));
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

    @Test
    void onlyAReviewWithOneExplicitPullRequestLinksToIt() throws IOException {
        reply("GET", TASKS, 200, "{\"tasks\":[]}");
        reply("GET", REPO_TASKS, 200, "{\"tasks\":[]}");
        reply(
                "GET",
                RUNS,
                200,
                "{\"workflow_runs\":["
                        + String.join(
                                ",",
                                run(4, REVIEWER, "main", "in_progress", "null"),
                                run(3, REVIEWER, "feat/x", "completed", "\"success\"")
                                        .replace("[]", "[{\"number\":27}]"),
                                run(2, "dynamic/copilot-swe-agent/copilot", "copilot/y", "completed", "\"success\""),
                                run(1, REVIEWER, "feat/x", "completed", "\"failure\"")
                                        .replace("[]", "[{\"number\":27},{\"number\":28}]"))
                        + "]}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"p27":{"number":27,"title":"Edit more","state":"MERGED"}}}}""");

        List<CloudRun> reviews = client().runs(List.of(REPO)).reviews().get(REPO);

        assertEquals(List.of("4", "3", "1"), reviews.stream().map(CloudRun::id).toList());
        assertEquals(CloudRun.State.IN_PROGRESS, reviews.get(0).state());
        assertEquals(Optional.empty(), reviews.get(0).pull(), "never the pull request of the default branch's commit");
        assertEquals(27, reviews.get(1).pull().orElseThrow().ref().number());
        assertEquals("Edit more", reviews.get(1).title());
        assertEquals(CloudRun.State.FAILED, reviews.get(2).state());
        assertTrue(reviews.get(2).pull().isEmpty(), "the branch is the same but the link is ambiguous");
    }

    private static String tasks(String... tasks) {
        return "{\"tasks\":[" + String.join(",", tasks) + "]}";
    }

    @Test
    void cursorPagesAndTheCurrentRepositoryMergeByIdKeepingTheNewestAnswer() throws IOException {
        String first = task("a", 7, "queued", "null", "");
        String second = task("b", 7, "completed", "null", "");
        String latest = task("a", 7, "completed", "null", "").replace("03:57", "04:57");
        String third = task("c", 7, "waiting_for_user", "null", "");
        reply("GET", TASKS, 200, tasks(first));
        links.put(
                "GET " + TASKS,
                "<https://api.github.com/agents/tasks?page=1>; rel=\"first\", <https://api.github.com/agents/tasks?cursor=K+2%2F.3&per_page=50>; rel=\"next\"");
        reply("GET", TASKS + "?cursor=K+2%2F.3&per_page=50&is_archived=false", 200, tasks(latest, second));
        reply("GET", REPO_TASKS, 200, tasks(first, third));
        reply("GET", "/repositories/7", 200, "{\"full_name\":\"octocat/gh-luna\"}");
        reply("GET", RUNS, 200, "{\"workflow_runs\":[]}");
        List<CloudRuns> partial = new ArrayList<>();
        CloudRuns result = client().runs(List.of(REPO), partial::add);
        assertTrue(result.failures().isEmpty());
        assertEquals(
                List.of(1, 2, 3),
                partial.stream().map(page -> page.tasks().orElseThrow().size()).toList());
        assertEquals(
                CloudRun.State.QUEUED,
                partial.getFirst().tasks().orElseThrow().getFirst().state());
        assertEquals(
                List.of("a", "b", "c"),
                result.tasks().orElseThrow().stream().map(CloudRun::id).toList());
        assertEquals(
                CloudRun.State.COMPLETED,
                result.tasks().orElseThrow().getFirst().state());
        assertEquals(2, requests.stream().filter(("GET " + TASKS)::equals).count());
        assertEquals(1, requests.stream().filter("GET /repositories/7"::equals).count());
    }

    @Test
    void oneScopeCanBeUnavailableAndTheOtherStillShows() throws IOException {
        String item = tasks(task("a", 0, "queued", "null", ""));
        reply("GET", RUNS, 200, "{\"workflow_runs\":[]}");
        reply("GET", TASKS, 200, item);
        CloudRuns result = client().runs(List.of(REPO));
        assertEquals("a", result.tasks().orElseThrow().getFirst().id());
        assertEquals(List.of("tasks of octocat/gh-luna: Not Found"), result.failures());
        reply("GET", TASKS, 403, "{\"message\":\"Forbidden\"}");
        reply("GET", REPO_TASKS, 200, item);
        result = client().runs(List.of(REPO));
        assertEquals("a", result.tasks().orElseThrow().getFirst().id());
        assertEquals(List.of("tasks: Forbidden"), result.failures());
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
        reply("GET", RUNS, 200, "{\"workflow_runs\":[]}");
        CloudRuns result = client().runs(List.of(REPO));
        assertEquals("a", result.tasks().orElseThrow().getFirst().id());
        assertEquals(List.of("tasks: Rate limit exceeded"), result.failures());
        assertTrue(requests.stream().noneMatch(request -> request.contains(REPO_TASKS)));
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
        reply("GET", RUNS, 200, "{\"workflow_runs\":[]}");

        CloudRuns found = client().runs(List.of(REPO, gone));

        assertEquals(Optional.empty(), found.tasks());
        assertEquals(Map.of(REPO, List.of()), found.reviews());
        assertEquals(
                List.of(
                        "tasks: Resource not accessible by personal access token",
                        "tasks of octocat/gh-luna: Not Found",
                        "reviews of octocat/gone: Not Found"),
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
