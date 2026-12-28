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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real Actions client, and the paged checks, against a local fake API: no network, no real token. */
class ActionsClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");

    private record Reply(int status, String body, Optional<String> location) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    /** The {@code Link} header of an answer, by request: the last page, as GitHub names it. */
    private final Map<String, String> links = new HashMap<>();

    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, Optional<String>> authorizations = Collections.synchronizedMap(new HashMap<>());
    private volatile String lastBody = "";

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            authorizations.put(
                    exchange.getRequestURI().getPath(),
                    Optional.ofNullable(exchange.getRequestHeaders().getFirst("Authorization")));
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}", Optional.empty()));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            reply.location().ifPresent(location -> exchange.getResponseHeaders().add("Location", location));
            Optional.ofNullable(links.get(key))
                    .ifPresent(link -> exchange.getResponseHeaders().add("Link", link));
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

    private String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private ActionsClient client() {
        return new ActionsClient(() -> Optional.of(TOKEN), endpoint());
    }

    private void reply(String request, int status, String body) {
        replies.put(request, new Reply(status, body, Optional.empty()));
    }

    /**
     * Answers {@code pages} pages of {@code path}, {@code body} giving each page's JSON; the first page names the last
     * one, as GitHub does.
     */
    private void pages(String path, int pages, IntFunction<String> body) {
        String query = path + (path.contains("?") ? "&" : "?") + "per_page=100";
        String first = "GET " + query;
        reply(first, 200, body.apply(1));
        links.put(
                first,
                "<" + endpoint() + query + "&page=2>; rel=\"next\", <" + endpoint() + query + "&page=" + pages
                        + ">; rel=\"last\"");
        for (int page = 2; page <= pages; page++) {
            reply(first + "&page=" + page, 200, body.apply(page));
        }
    }

    @Test
    void aBadgeSaysWhatTheLatestCompletedRunOnTheDefaultBranchDid() throws IOException {
        reply("GET /repos/octocat/gh-luna", 200, "{\"default_branch\":\"main\"}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/ci.yml/runs?per_page=1&status=completed&branch=main",
                200,
                "{\"workflow_runs\":[{\"status\":\"completed\",\"conclusion\":\"success\"}]}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/ci.yml/runs?per_page=1&status=completed&branch=dev&event=push",
                200,
                "{\"workflow_runs\":[{\"status\":\"completed\",\"conclusion\":\"failure\"}]}");

        assertEquals("passing", client().badge(badge("actions/workflows/ci.yml/badge.svg")));
        assertEquals("failing", client().badge(badge("actions/workflows/ci.yml/badge.svg?branch=dev&event=push")));
    }

    @Test
    void aBadgeByNameFindsItsWorkflowAndOneWithoutRunsHasNoStatus() throws IOException {
        reply("GET /repos/octocat/gh-luna", 200, "{\"default_branch\":\"main\"}");
        pages("/repos/octocat/gh-luna/actions/workflows", 1, page -> "{\"workflows\":[{\"id\":7,\"name\":\"Tests\"}]}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/7/runs?per_page=1&status=completed&branch=main",
                200,
                "{\"workflow_runs\":[]}");

        assertEquals("no status", client().badge(badge("workflows/Tests/badge.svg")));
        assertEquals("no status", client().badge(badge("workflows/Gone/badge.svg")));
    }

    @Test
    void theBadgesOfOneRepositoryReadItsDefaultBranchAndWorkflowsOnceAndKeepTheirOrder() {
        reply("GET /repos/octocat/gh-luna", 200, "{\"default_branch\":\"main\"}");
        pages(
                "/repos/octocat/gh-luna/actions/workflows",
                1,
                page -> "{\"workflows\":[{\"id\":7,\"name\":\"Tests\"},{\"id\":8,\"name\":\"Lint\"}]}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/7/runs?per_page=1&status=completed&branch=main",
                200,
                "{\"workflow_runs\":[{\"status\":\"completed\",\"conclusion\":\"success\"}]}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/8/runs?per_page=1&status=completed&branch=main",
                200,
                "{\"workflow_runs\":[{\"status\":\"completed\",\"conclusion\":\"failure\"}]}");
        reply(
                "GET /repos/octocat/gh-luna/actions/workflows/ci.yml/runs?per_page=1&status=completed&branch=main",
                200,
                "{\"workflow_runs\":[{\"status\":\"completed\",\"conclusion\":\"cancelled\"}]}");

        List<Optional<String>> said = client().badges(List.of(
                badge("workflows/Tests/badge.svg"),
                badge("actions/workflows/gone.yml/badge.svg"),
                badge("workflows/Lint/badge.svg"),
                badge("actions/workflows/ci.yml/badge.svg"),
                badge("workflows/Gone/badge.svg")));

        assertEquals(
                List.of(
                        Optional.of("passing"),
                        Optional.empty(),
                        Optional.of("failing"),
                        Optional.of("cancelled"),
                        Optional.of("no status")),
                said);
        assertEquals(
                1,
                requests.stream().filter("GET /repos/octocat/gh-luna"::equals).count());
        assertEquals(
                1,
                requests.stream()
                        .filter(request -> request.startsWith("GET /repos/octocat/gh-luna/actions/workflows?"))
                        .count());
    }

    private static WorkflowBadge badge(String rest) {
        return WorkflowBadge.parse("https://github.com/octocat/gh-luna/" + rest).orElseThrow();
    }

    @Test
    void everyWorkflowIsReadPastTheFirstPage() throws IOException {
        pages("/repos/octocat/gh-luna/actions/workflows", 4, page -> {
            StringBuilder json = new StringBuilder("{\"total_count\":361,\"workflows\":[");
            for (int index = 0; index < (page < 4 ? 100 : 61); index++) {
                int id = (page - 1) * 100 + index;
                json.append(index == 0 ? "" : ",")
                        .append("{\"id\":%d,\"name\":\"w%03d\",\"path\":\".github/workflows/w%03d.yml\"}"
                                .formatted(id, id, id));
            }
            return json.append("]}").toString();
        });

        List<Workflow> workflows = client().workflows(REPO);

        assertEquals(361, workflows.size(), "beam has 361 workflows: none is left out");
        assertEquals("w360", workflows.getLast().name());
    }

    @Test
    void everyJobOfALargeRunIsReadPastThreeHundred() throws IOException {
        pages("/repos/octocat/gh-luna/actions/runs/11/jobs?filter=latest", 4, page -> {
            StringBuilder json = new StringBuilder("{\"total_count\":350,\"jobs\":[");
            for (int index = 0; index < (page < 4 ? 100 : 50); index++) {
                int id = (page - 1) * 100 + index;
                String conclusion = id == 340 ? "failure" : "success";
                json.append(index == 0 ? "" : ",")
                        .append("{\"id\":%d,\"name\":\"job %d\",\"status\":\"completed\",\"conclusion\":\"%s\"}"
                                .formatted(id, id, conclusion));
            }
            return json.append("]}").toString();
        });

        List<RunJob> jobs = client().jobs(REPO, 11);

        assertEquals(350, jobs.size());
        assertEquals("job 340", jobs.get(340).name(), "the jobs keep GitHub's order");
        assertEquals(Check.Outcome.FAILING, jobs.get(340).outcome(), "a failure past the 300th is listed");
    }

    @Test
    void aPullRequestPastTheFilesGitHubListsNamesWhatItFoundAndSaysTheRestIsUnchecked() throws IOException {
        reply(HELD_RUNS, 200, "{\"total_count\":1,\"workflow_runs\":[" + HELD_RUN + "]}");
        pages("/repos/octocat/gh-luna/pulls/196/files", ActionsClient.FILE_PAGES, page -> {
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < 100; index++) {
                String name = page == 12 && index == 5 ? ".github/workflows/ci.yml" : "src/f" + page + "-" + index;
                json.append(index == 0 ? "" : ",").append("{\"filename\":\"" + name + "\"}");
            }
            return json.append("]").toString();
        });

        RunApproval approval = client().approval(REPO, 196, "abc123").orElseThrow();

        assertEquals(Optional.of(List.of(".github/workflows/ci.yml")), approval.workflowFiles());
        assertFalse(approval.allFilesRead(), "GitHub lists 3000 files at most: more may change .github/");
        assertTrue(requests.contains(FILES + "&page=30"), "every page GitHub lists is read");
    }

    @Test
    void aPullRequestPastTheFilesGitHubListsWithNoWorkflowFoundIsUnknown() throws IOException {
        reply(HELD_RUNS, 200, "{\"total_count\":1,\"workflow_runs\":[" + HELD_RUN + "]}");
        pages("/repos/octocat/gh-luna/pulls/196/files", ActionsClient.FILE_PAGES, page -> {
            StringBuilder json = new StringBuilder("[");
            for (int index = 0; index < 100; index++) {
                json.append(index == 0 ? "" : ",").append("{\"filename\":\"src/f" + page + "-" + index + "\"}");
            }
            return json.append("]").toString();
        });

        RunApproval approval = client().approval(REPO, 196, "abc123").orElseThrow();

        assertEquals(Optional.empty(), approval.workflowFiles(), "unknown, never \"no change\"");
    }

    @Test
    void runsAreReadNewestFirstWithTheirOutcome() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs?per_page=30", 200, """
                {"total_count":2,"workflow_runs":[
                 {"id":11,"workflow_id":7,"name":"CI","display_title":"Fix the thing","run_number":42,
                  "head_sha":"abc1234def","path":".github/workflows/ci.yml",
                  "run_attempt":2,"head_branch":"main","event":"push","status":"completed","conclusion":"failure",
                  "actor":{"login":"alice"},"run_started_at":"2026-12-16T10:00:00Z",
                  "updated_at":"2026-12-16T10:03:30Z","html_url":"https://github.com/octocat/gh-luna/actions/runs/11"},
                 {"id":12,"workflow_id":8,"name":"Docs","display_title":"Docs","run_number":3,
                  "head_branch":"feat/x","event":"pull_request","status":"in_progress","conclusion":null,
                  "actor":{"login":"bob"},"created_at":"2026-12-16T11:00:00Z","updated_at":"2026-12-16T11:01:00Z"}]}""");

        List<WorkflowRun> runs = client().runs(REPO, Optional.empty());

        assertEquals(2, runs.size());
        WorkflowRun first = runs.getFirst();
        assertEquals("CI", first.workflow());
        assertEquals("Fix the thing", first.title());
        assertEquals(Check.Outcome.FAILING, first.outcome());
        assertEquals("failure", first.state());
        assertEquals(2, first.attempt());
        assertEquals("abc1234", first.shortSha());
        assertEquals(".github/workflows/ci.yml", first.path());
        assertEquals(Optional.of(Duration.ofSeconds(210)), first.took());
        WorkflowRun second = runs.get(1);
        assertEquals(Check.Outcome.PENDING, second.outcome());
        assertEquals("in progress", second.state());
        assertEquals(Optional.empty(), second.took(), "a running run has no length yet");
        assertEquals(1, second.attempt());
    }

    @Test
    void theArtifactsOfARunComeByNameWithTheirSizeAndExpiry() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/11/artifacts?per_page=100", 200, """
                {"total_count":2,"artifacts":[
                 {"id":72,"name":"reports","size_in_bytes":76748,"expired":true,"expires_at":"2026-12-01T10:00:00Z"},
                 {"id":71,"name":"Coverage","size_in_bytes":10,"expired":false,"expires_at":null}]}""");

        List<RunArtifact> artifacts = client().artifacts(REPO, 11);

        assertEquals(
                List.of(
                        new RunArtifact(71, "Coverage", 10, false, Instant.EPOCH),
                        new RunArtifact(72, "reports", 76748, true, Instant.parse("2026-12-01T10:00:00Z"))),
                artifacts);
        assertFalse(artifacts.getFirst().expiredAt(Instant.now()), "GitHub did not say when");
    }

    @Test
    void oneRunIsReadByItself() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/11", 200, """
                {"id":11,"name":"CI","run_number":42,"status":"in_progress","conclusion":null}""");

        WorkflowRun run = client().run(REPO, 11);

        assertEquals(42, run.number());
        assertEquals("in progress", run.state());
        assertEquals("", run.shortSha(), "GitHub did not say");
    }

    @Test
    void theRunsOfOneWorkflowAreAskedOfThatWorkflow() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/workflows/7/runs?per_page=30", 200, "{\"workflow_runs\":[]}");

        assertTrue(client().runs(REPO, Optional.of(7L)).isEmpty());
        assertEquals(List.of("GET /repos/octocat/gh-luna/actions/workflows/7/runs?per_page=30"), requests);
    }

    @Test
    void workflowsAreSortedByName() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/workflows?per_page=100", 200, """
                {"workflows":[
                 {"id":2,"name":"release","path":".github/workflows/release.yml","state":"disabled_manually"},
                 {"id":1,"name":"CI","path":".github/workflows/ci.yml","state":"active"}]}""");

        List<Workflow> workflows = client().workflows(REPO);

        assertEquals(
                List.of("CI", "release"), workflows.stream().map(Workflow::name).toList());
        assertEquals("ci.yml", workflows.getFirst().file());
        assertTrue(workflows.getFirst().active());
        assertFalse(workflows.get(1).active());
    }

    @Test
    void aRunningJobIsReadAloneWithItsStepsAsTheyAreNow() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/jobs/99", 200, """
                {"id":99,"name":"build","status":"in_progress","conclusion":null,
                 "started_at":"2026-12-16T10:00:00Z","completed_at":null,
                 "steps":[
                  {"number":1,"name":"Set up job","status":"completed","conclusion":"success",
                   "started_at":"2026-12-16T10:00:00Z","completed_at":"2026-12-16T10:00:02Z"},
                  {"number":2,"name":"Test","status":"in_progress","conclusion":null}]}""");

        RunJob job = client().job(REPO, 99);

        assertEquals(Check.Outcome.PENDING, job.outcome());
        assertEquals(
                List.of(Check.Outcome.PASSING, Check.Outcome.PENDING),
                job.steps().stream().map(RunJob.Step::outcome).toList());
    }

    @Test
    void jobsComeWithTheirSteps() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/11/jobs?filter=latest&per_page=100", 200, """
                {"total_count":1,"jobs":[
                 {"id":99,"name":"build","status":"completed","conclusion":"failure",
                  "started_at":"2026-12-16T10:00:00Z","completed_at":"2026-12-16T10:01:05Z",
                  "html_url":"https://github.com/octocat/gh-luna/actions/runs/11/job/99",
                  "steps":[
                   {"number":1,"name":"Set up job","status":"completed","conclusion":"success",
                    "started_at":"2026-12-16T10:00:00Z","completed_at":"2026-12-16T10:00:02Z"},
                   {"number":2,"name":"Test","status":"completed","conclusion":"failure"},
                   {"number":3,"name":"Upload","status":"completed","conclusion":"skipped"}]}]}""");

        List<RunJob> jobs = client().jobs(REPO, 11);

        assertEquals(1, jobs.size());
        RunJob job = jobs.getFirst();
        assertEquals(Check.Outcome.FAILING, job.outcome());
        assertEquals(Optional.of(Duration.ofSeconds(65)), job.took());
        assertEquals(
                List.of(Check.Outcome.PASSING, Check.Outcome.FAILING, Check.Outcome.NEUTRAL),
                job.steps().stream().map(RunJob.Step::outcome).toList());
        assertEquals(Optional.of(Duration.ofSeconds(2)), job.steps().getFirst().took());
    }

    @Test
    void aLogFollowsGitHubsLinkWithoutTheToken() throws IOException {
        replies.put(
                "GET /repos/octocat/gh-luna/actions/jobs/99/logs",
                new Reply(302, "", Optional.of(endpoint() + "/blob/log.txt?sig=secret")));
        reply("GET /blob/log.txt?sig=secret", 200, "line 1\nline 2\nline 3\n");

        reply("GET /repos/octocat/gh-luna/actions/jobs/99", 200, """
                {"id": 99, "name": "test", "status": "completed", "conclusion": "success", "steps": [
                  {"number": 1, "name": "Set up job", "status": "completed", "conclusion": "success",
                   "started_at": "2026-12-12T12:55:00Z", "completed_at": "2026-12-12T12:55:02Z"}]}""");

        JobLog log = client().log(REPO, 99, List.of());

        assertEquals(List.of("line 1", "line 2", "line 3"), log.lines());
        assertEquals(0, log.dropped());
        assertEquals(
                List.of("Set up job"),
                log.steps().stream().map(RunJob.Step::name).toList());
        requests.clear();
        assertEquals(log, client().log(REPO, 99, log.steps()));
        assertFalse(
                requests.stream().anyMatch(request -> request.endsWith("/jobs/99")),
                "steps already known are not read again");
        assertEquals(
                Optional.of("Bearer fake-test-token"),
                authorizations.get("/repos/octocat/gh-luna/actions/jobs/99/logs"));
        assertEquals(Optional.empty(), authorizations.get("/blob/log.txt"), "the token goes to GitHub only");
    }

    @Test
    void aRenamedRepositoryIsFollowedOnTheApiOnly() throws IOException {
        replies.put(
                "GET /repos/octocat/gh-luna/actions/runs?per_page=30",
                new Reply(301, "", Optional.of(endpoint() + "/repositories/1/actions/runs?per_page=30")));
        reply("GET /repositories/1/actions/runs?per_page=30", 200, "{\"workflow_runs\":[]}");

        assertEquals(List.of(), client().runs(REPO, Optional.empty()));
        assertEquals(Optional.of("Bearer fake-test-token"), authorizations.get("/repositories/1/actions/runs"));

        replies.put(
                "GET /repos/octocat/gh-luna/actions/runs?per_page=30",
                new Reply(301, "", Optional.of("https://example.invalid/repositories/1/actions/runs")));
        assertThrows(IOException.class, () -> client().runs(REPO, Optional.empty()));
        assertTrue(
                requests.stream().noneMatch(request -> request.contains("example.invalid")),
                "the token never follows a link to another host");
    }

    @Test
    void aLinkToAnotherHostOverPlainHttpIsRefused() {
        replies.put(
                "GET /repos/octocat/gh-luna/actions/jobs/99/logs",
                new Reply(302, "", Optional.of("http://example.invalid/log.txt")));

        IOException failure = assertThrows(IOException.class, () -> client().log(REPO, 99, List.of()));

        assertTrue(failure.getMessage().contains("no secure link"), failure.getMessage());
    }

    @Test
    void aMissingLogSaysWhy() {
        IOException failure = assertThrows(IOException.class, () -> client().log(REPO, 99, List.of()));

        assertTrue(failure.getMessage().contains("no log for this job"), failure.getMessage());
    }

    @Test
    void aThirdPageOfChecksIsReadToo() {
        String base = "GET /repos/octocat/gh-luna/commits/abc123/check-runs?per_page=100&page=";
        for (int page = 1; page <= 3; page++) {
            int from = (page - 1) * 100;
            String runs = IntStream.range(from, page == 3 ? 250 : from + 100)
                    .mapToObj(index -> "{\"id\":" + index + ",\"name\":\"job " + index
                            + "\",\"status\":\"completed\",\"conclusion\":\"success\"}")
                    .collect(Collectors.joining(","));
            reply(base + page, 200, "{\"total_count\":250,\"check_runs\":[" + runs + "]}");
        }
        reply("GET /repos/octocat/gh-luna/commits/abc123/status?per_page=100&page=1", 200, "{\"statuses\":[]}");

        PullDetail.Checks checks = new PullClient(() -> Optional.of(TOKEN), endpoint()).checks(REPO, "abc123");

        assertEquals(
                IntStream.range(0, 250).mapToObj(index -> "job " + index).toList(),
                checks.items().stream().map(Check::name).toList(),
                "in GitHub's order, whichever page answers first");
    }

    @Test
    void checksAreReadPageAfterPageAndKeepTheirActionsJob() {
        String base = "GET /repos/octocat/gh-luna/commits/abc123/check-runs?per_page=100&page=";
        StringBuilder page1 = new StringBuilder("{\"total_count\":101,\"check_runs\":[");
        for (int index = 0; index < 100; index++) {
            page1.append(index == 0 ? "" : ",")
                    .append("{\"id\":")
                    .append(index)
                    .append(",\"name\":\"job ")
                    .append(index)
                    .append(
                            "\",\"status\":\"completed\",\"conclusion\":\"success\",\"app\":{\"slug\":\"github-actions\"}}");
        }
        page1.append("]}");
        reply(base + "1", 200, page1.toString());
        reply(base + "2", 200, """
                {"total_count":101,"check_runs":[
                 {"id":500,"name":"external","status":"completed","conclusion":"failure","app":{"slug":"circleci"},
                  "details_url":"https://ci.example/500"}]}""");
        reply("GET /repos/octocat/gh-luna/commits/abc123/status?per_page=100&page=1", 200, "{\"statuses\":[]}");

        PullDetail.Checks checks = new PullClient(() -> Optional.of(TOKEN), endpoint()).checks(REPO, "abc123");

        assertEquals(101, checks.items().size(), "the second page is read too");
        Check failing = checks.items().getFirst();
        assertEquals("external", failing.name());
        assertEquals(Optional.empty(), failing.jobId(), "only GitHub Actions has a job log to read");
        assertEquals(Optional.of(500L), failing.checkRunId(), "any check run can be asked to run again");
        assertTrue(failing.rerunnable());
        assertEquals("https://ci.example/500", failing.url());
        assertEquals(Optional.of(0L), checks.items().get(1).jobId());
    }

    private static final String HELD_RUN = """
            {"id":45979952124,"workflow_id":7,"name":"CI","display_title":"Add stats","run_number":12,
             "head_branch":"feature","event":"pull_request","status":"completed","conclusion":"action_required",
             "actor":{"login":"newcomer"},"head_repository":{"full_name":"newcomer/gh-luna"},
             "html_url":"https://github.com/octocat/gh-luna/actions/runs/45979952124"}""";

    private static final String HELD_RUNS =
            "GET /repos/octocat/gh-luna/actions/runs?head_sha=abc123&status=action_required&per_page=100";

    private static final String FILES = "GET /repos/octocat/gh-luna/pulls/196/files?per_page=100";

    @Test
    void aRunHeldForApprovalNamesItsForkAndTheWorkflowFilesThePullRequestChanges() throws IOException {
        reply(HELD_RUNS, 200, "{\"total_count\":1,\"workflow_runs\":[" + HELD_RUN + "]}");
        reply(FILES, 200, """
                [{"filename":"README.md"},{"filename":".github/workflows/ci.yml"},
                 {"filename":"ci/build.sh","previous_filename":".github/scripts/build.sh"}]""");

        RunApproval approval = client().approval(REPO, 196, "abc123").orElseThrow();

        WorkflowRun run = approval.runs().getFirst();
        assertEquals(45979952124L, run.id());
        assertTrue(run.awaitsApproval());
        assertEquals("newcomer/gh-luna", approval.source());
        assertEquals("newcomer", approval.author());
        assertEquals(Optional.of(196), approval.pull());
        assertEquals(
                Optional.of(List.of(".github/workflows/ci.yml", "ci/build.sh")),
                approval.workflowFiles(),
                "a file moved out of .github/ counts too");
        assertTrue(approval.changesWorkflows());
    }

    @Test
    void noRunHeldMeansNoApprovalAndNoFileIsRead() throws IOException {
        reply(HELD_RUNS, 200, "{\"total_count\":0,\"workflow_runs\":[]}");

        assertEquals(Optional.empty(), client().approval(REPO, 196, "abc123"));
        assertFalse(requests.stream().anyMatch(request -> request.contains("/files")));
    }

    @Test
    void unreadableFilesAreUnknownRatherThanUnchanged() throws IOException {
        reply(HELD_RUNS, 200, "{\"total_count\":1,\"workflow_runs\":[" + HELD_RUN + "]}");
        reply(FILES, 500, "{\"message\":\"Server Error\"}");

        RunApproval approval = client().approval(REPO, 196, "abc123").orElseThrow();

        assertEquals(Optional.empty(), approval.workflowFiles());
        assertFalse(approval.changesWorkflows());
    }

    @Test
    void aRunFromTheActionsTabFindsItsPullRequestByTheForksBranch() throws IOException {
        reply(
                "GET /repos/octocat/gh-luna/pulls?state=open&per_page=1&head=newcomer%3Afeature",
                200, "[{\"number\":196}]");
        reply(FILES, 200, "[{\"filename\":\"src/Main.java\"}]");
        WorkflowRun run = ActionsClient.run(REPO, GitHubHttp.JSON.readTree(HELD_RUN));

        RunApproval approval = client().approval(REPO, run);

        assertEquals(Optional.of(196), approval.pull());
        assertEquals(Optional.of(List.of()), approval.workflowFiles());
    }

    @Test
    void approvingARunPostsToItsApproveEndpoint() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/runs/45979952124/approve", 201, "");

        client().approve(REPO, ActionsClient.run(REPO, GitHubHttp.JSON.readTree(HELD_RUN)));

        assertTrue(
                requests.contains("POST /repos/octocat/gh-luna/actions/runs/45979952124/approve"), requests.toString());
        assertEquals(
                Optional.of("Bearer fake-test-token"),
                authorizations.get("/repos/octocat/gh-luna/actions/runs/45979952124/approve"));
    }

    private static final String COPILOT_RUN = """
            {"id":901,"workflow_id":7,"name":"CI","run_number":12,"head_branch":"copilot/copy-log",
             "event":"pull_request","status":"completed","conclusion":"action_required",
             "actor":{"login":"octocat"},"repository":{"full_name":"octocat/gh-luna"},
             "head_repository":{"full_name":"octocat/gh-luna"},
             "head_commit":{"author":{"name":"octocat"},"message":"feat: copy\\n\\nCo-authored-by: \
            copilot-swe-agent[bot] <198982749+Copilot@users.noreply.github.com>"}}""";

    private static final String RERUN = "POST /repos/octocat/gh-luna/actions/runs/901/rerun";

    private static WorkflowRun copilotRun() throws IOException {
        return ActionsClient.run(REPO, GitHubHttp.JSON.readTree(COPILOT_RUN));
    }

    @Test
    void theOriginOfARunTellsAForkFromCopilotAndFromTheRepository() throws IOException {
        assertEquals(WorkflowRun.Origin.COPILOT, copilotRun().origin());
        assertEquals(
                WorkflowRun.Origin.REPOSITORY,
                ActionsClient.run(REPO, GitHubHttp.JSON.readTree(COPILOT_RUN.replace("Co-authored-by", "Thanks")))
                        .origin());
        assertEquals(
                WorkflowRun.Origin.FORK,
                ActionsClient.run(REPO, GitHubHttp.JSON.readTree(HELD_RUN)).origin());
    }

    @Test
    void theRequestedRepositoryIdentifiesACopilotRunWhenTheRunOmitsItsRepository() throws IOException {
        String run = COPILOT_RUN.replace("\"repository\":{\"full_name\":\"octocat/gh-luna\"},", "");
        reply("GET /repos/octocat/gh-luna/actions/runs?per_page=30", 200, "{\"workflow_runs\":[" + run + "]}");
        reply("GET /repos/octocat/gh-luna/actions/runs/901", 200, run);
        reply(RERUN, 201, "{}");

        reply(HELD_RUNS, 200, "{\"workflow_runs\":[" + run + "]}");
        reply(FILES, 200, "[]");
        RunApproval approval = client().approval(REPO, 196, "abc123").orElseThrow();
        assertEquals("Copilot", approval.author());

        WorkflowRun held = client().runs(REPO, Optional.empty()).getFirst();
        assertEquals(approval.runs().getFirst(), held);
        assertEquals(WorkflowRun.Origin.COPILOT, held.origin());
        client().approve(REPO, held);
        assertTrue(requests.contains(RERUN), requests.toString());
    }

    @Test
    void aRunHeldInTheRepositoryIsReRunSinceGitHubApprovesForksOnly() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/901", 200, COPILOT_RUN);
        reply(RERUN, 201, "{}");

        client().approve(REPO, copilotRun());

        assertTrue(requests.contains(RERUN), requests.toString());
        assertFalse(requests.stream().anyMatch(request -> request.endsWith("/approve")), requests.toString());
    }

    @Test
    void aRunApprovedMeanwhileIsNotRunTwice() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/901", 200, COPILOT_RUN.replace("action_required", "success"));

        WorkflowRun held = copilotRun();
        IOException refused = assertThrows(IOException.class, () -> client().approve(REPO, held));

        assertEquals("CI #12 no longer waits for approval", refused.getMessage());
        assertFalse(requests.contains(RERUN), requests.toString());
    }

    @Test
    void aRefusedReRunNamesThePageThatApproves() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/runs/901", 200, COPILOT_RUN);
        reply(RERUN, 403, "{\"message\":\"Unable to re-run\"}");

        WorkflowRun held = copilotRun();
        IOException refused = assertThrows(IOException.class, () -> client().approve(REPO, held));

        assertEquals(
                "Unable to re-run. GitHub may accept this approval only on the pull request's page",
                refused.getMessage());
    }

    @Test
    void cancellingARunPostsToItsCancelEndpoint() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/runs/45979952124/cancel", 202, "{}");

        client().cancelRun(REPO, 45979952124L);

        assertTrue(
                requests.contains("POST /repos/octocat/gh-luna/actions/runs/45979952124/cancel"), requests.toString());
    }

    @Test
    void aRefusedCancelSaysWhy() {
        reply(
                "POST /repos/octocat/gh-luna/actions/runs/45979952124/cancel",
                409,
                "{\"message\":\"Cannot cancel a workflow run that is completed.\"}");

        IOException failure = assertThrows(IOException.class, () -> client().cancelRun(REPO, 45979952124L));

        assertEquals("Cannot cancel a workflow run that is completed.", failure.getMessage());
    }

    @Test
    void rerunningAJobPostsToItsRerunEndpoint() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/jobs/55/rerun", 201, "");

        client().rerunJob(REPO, 55L);

        assertTrue(requests.contains("POST /repos/octocat/gh-luna/actions/jobs/55/rerun"), requests.toString());
    }

    @Test
    void rerunningTheFailedJobsOfARunPostsToItsEndpoint() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/runs/103/rerun-failed-jobs", 201, "");

        client().rerunFailedJobs(REPO, 103L);

        assertEquals(List.of("POST /repos/octocat/gh-luna/actions/runs/103/rerun-failed-jobs"), requests);
    }

    @Test
    void rerunningAWholeRunPostsToItsEndpoint() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/runs/103/rerun", 201, "");

        client().rerunRun(REPO, 103L);

        assertEquals(List.of("POST /repos/octocat/gh-luna/actions/runs/103/rerun"), requests);
    }

    @Test
    void aRefusedRerunSaysWhyGitHubRefusedIt() {
        reply(
                "POST /repos/octocat/gh-luna/actions/runs/103/rerun",
                403,
                "{\"message\":\"Unable to re-run this workflow run because it was created over a month ago\"}");

        IOException failure = assertThrows(IOException.class, () -> client().rerunRun(REPO, 103L));

        assertTrue(failure.getMessage().contains("created over a month ago"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"), failure.getMessage());
    }

    @Test
    void theFormOfAWorkflowIsReadFromItsFile() throws IOException {
        reply("GET /repos/octocat/gh-luna/actions/workflows/7", 200, """
                {"id":7,"name":"Release","path":".github/workflows/release.yml","state":"active"}""");
        String yaml = "on:\n  workflow_dispatch:\n    inputs:\n      version:\n        required: true\n";
        String content = Base64.getMimeEncoder().encodeToString(yaml.getBytes(StandardCharsets.UTF_8));
        reply(
                "GET /repos/octocat/gh-luna/contents/.github/workflows/release.yml",
                200,
                "{\"encoding\":\"base64\",\"content\":\"" + content.replace("\r\n", "\\n") + "\"}");

        WorkflowDispatch form = client().dispatchForm(REPO, 7).orElseThrow();

        assertEquals("Release", form.workflow().name());
        assertEquals("version", form.inputs().getFirst().name());
    }

    @Test
    void aDispatchSendsTheBranchAndTheInputs() throws IOException {
        reply("POST /repos/octocat/gh-luna/actions/workflows/7/dispatches", 204, "");
        Map<String, String> inputs = new LinkedHashMap<>();
        inputs.put("version", "1.2.3");
        inputs.put("dry-run", "false");

        client().dispatch(REPO, 7, "main", inputs);

        assertEquals("{\"ref\":\"main\",\"inputs\":{\"version\":\"1.2.3\",\"dry-run\":\"false\"}}", lastBody);
    }

    @Test
    void aRefusedDispatchSaysWhy() {
        reply(
                "POST /repos/octocat/gh-luna/actions/workflows/7/dispatches",
                422,
                "{\"message\":\"Required input 'version' not provided\"}");

        IOException failure = assertThrows(IOException.class, () -> client().dispatch(REPO, 7, "main", Map.of()));

        assertEquals("Required input 'version' not provided", failure.getMessage());
    }
}
