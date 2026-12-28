package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    void aReviewIsAWorkflowRunAndOnTheDefaultBranchItsPullRequestIsUnknown() throws IOException {
        reply("GET", TASKS, 200, "{\"tasks\":[]}");
        reply(
                "GET",
                RUNS,
                200,
                "{\"workflow_runs\":["
                        + String.join(
                                ",",
                                run(4, REVIEWER, "main", "in_progress", "null"),
                                run(3, REVIEWER, "feat/x", "completed", "\"success\""),
                                run(2, "dynamic/copilot-swe-agent/copilot", "copilot/y", "completed", "\"success\""),
                                run(1, REVIEWER, "feat/x", "completed", "\"failure\""))
                        + "]}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"defaultBranchRef":{"name":"main"},
                 "b0":{"nodes":[{"number":99,"title":"Wrong","state":"MERGED","createdAt":"2026-12-01T00:00:00Z",
                   "isCrossRepository":false}]},
                 "b1":{"nodes":[
                   {"number":30,"title":"Later","state":"OPEN","createdAt":"2026-12-20T00:00:00Z",
                    "isCrossRepository":false},
                   {"number":29,"title":"A fork's","state":"OPEN","createdAt":"2026-12-10T00:00:00Z",
                    "isCrossRepository":true},
                   {"number":27,"title":"Edit more","state":"MERGED","createdAt":"2026-12-14T00:00:00Z",
                    "isCrossRepository":false}]}}}}""");

        List<CloudRun> reviews = client().runs(List.of(REPO)).reviews().get(REPO);

        assertEquals(List.of("4", "3", "1"), reviews.stream().map(CloudRun::id).toList());
        assertEquals(CloudRun.State.IN_PROGRESS, reviews.get(0).state());
        assertEquals(Optional.empty(), reviews.get(0).pull(), "never the pull request of the default branch's commit");
        assertEquals(27, reviews.get(1).pull().orElseThrow().ref().number());
        assertEquals("Edit more", reviews.get(1).title());
        assertEquals(CloudRun.State.FAILED, reviews.get(2).state());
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
        assertEquals(
                Optional.of(Instant.parse("2026-11-18T03:57:40Z")),
                sessions.getFirst().completed());
        assertEquals("No runner", sessions.getLast().error());
        assertEquals(Optional.empty(), sessions.getLast().completed());
    }
}
