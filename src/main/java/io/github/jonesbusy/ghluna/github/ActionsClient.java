package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * GitHub Actions of one repository: its workflows, their recent runs, the jobs and steps of a run, and the log of a
 * job. Its writes run a workflow that has a {@code workflow_dispatch} trigger, approve a run GitHub holds for a
 * maintainer, and re-run a job, each once the user confirmed it.
 */
@Singleton
public class ActionsClient {

    /** Runs per request: the first page GitHub returns, newest first. */
    public static final int RUNS_LIMIT = 30;

    /** Workflows and jobs per request: the most GitHub returns at once. */
    public static final int PAGE_LIMIT = 100;

    /**
     * Pages of a pull request's files read to look for a change under {@code .github/}: past them, the answer is
     * unknown rather than no.
     */
    static final int FILE_PAGES = 10;

    /** Lines of a job's log kept in memory: a longer log keeps its end, where a failure usually is. */
    public static final int LOG_LINES = 50_000;

    private final GitHubHttp http;

    @Inject
    public ActionsClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    ActionsClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /** Blocking. The workflows of the repository, sorted by name. */
    public List<Workflow> workflows(RepoRef repo) throws IOException {
        JsonNode answer = http.send(
                "GET", "/repos/" + repo.fullName() + "/actions/workflows?per_page=" + PAGE_LIMIT, Optional.empty());
        List<Workflow> workflows = new ArrayList<>();
        answer.path("workflows")
                .forEach(node -> workflows.add(new Workflow(
                        node.path("id").asLong(),
                        text(node, "name"),
                        text(node, "path"),
                        text(node, "state"),
                        text(node, "html_url"))));
        workflows.sort(
                Comparator.comparing((Workflow workflow) -> workflow.name().toLowerCase(Locale.ROOT))
                        .thenComparing(Workflow::path));
        return workflows;
    }

    /** Blocking. The latest runs of every workflow, or of the one {@code workflowId} names, newest first. */
    public List<WorkflowRun> runs(RepoRef repo, Optional<Long> workflowId) throws IOException {
        String base = "/repos/" + repo.fullName() + "/actions/"
                + workflowId.map(id -> "workflows/" + id + "/runs").orElse("runs");
        JsonNode answer = http.send("GET", base + "?per_page=" + RUNS_LIMIT, Optional.empty());
        List<WorkflowRun> runs = new ArrayList<>();
        answer.path("workflow_runs").forEach(node -> runs.add(run(node)));
        return runs;
    }

    static WorkflowRun run(JsonNode node) {
        String status = text(node, "status");
        String conclusion = text(node, "conclusion");
        Instant started = instant(node, "run_started_at");
        return new WorkflowRun(
                node.path("id").asLong(),
                node.path("workflow_id").asLong(),
                text(node, "name"),
                text(node, "display_title"),
                node.path("run_number").asInt(),
                Math.max(1, node.path("run_attempt").asInt(1)),
                text(node, "head_branch"),
                text(node, "event"),
                node.path("actor").path("login").asText(""),
                Check.Outcome.of(status, conclusion),
                Check.stateWord(status, conclusion),
                Instant.EPOCH.equals(started) ? instant(node, "created_at") : started,
                instant(node, "updated_at"),
                text(node, "html_url"),
                node.path("head_repository").path("full_name").asText(""));
    }

    /**
     * Blocking. The runs on {@code headSha} that GitHub holds until a maintainer approves them, with what the
     * confirmation names; empty when none waits.
     */
    public Optional<RunApproval> approval(RepoRef repo, int pull, String headSha) throws IOException {
        if (headSha == null || headSha.isBlank()) {
            return Optional.empty();
        }
        JsonNode answer = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/actions/runs?head_sha=" + encode(headSha)
                        + "&status=action_required&per_page=" + PAGE_LIMIT,
                Optional.empty());
        List<WorkflowRun> runs = new ArrayList<>();
        answer.path("workflow_runs").forEach(node -> runs.add(run(node)));
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new RunApproval(runs, Optional.of(pull), workflowFiles(repo, pull)));
    }

    /**
     * Blocking. What the confirmation names before {@code run} is approved: the open pull request of its branch, found
     * by the repository and branch it comes from, since GitHub lists no pull request on a run from a fork, and the
     * files that pull request changes under {@code .github/}.
     */
    public RunApproval approval(RepoRef repo, WorkflowRun run) throws IOException {
        String owner = run.headRepo().contains("/")
                ? run.headRepo().substring(0, run.headRepo().indexOf('/'))
                : repo.owner();
        JsonNode pulls = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/pulls?state=open&per_page=1&head=" + encode(owner + ":" + run.branch()),
                Optional.empty());
        Optional<Integer> pull = pulls.isArray() && !pulls.isEmpty()
                ? Optional.of(pulls.get(0).path("number").asInt())
                : Optional.empty();
        return new RunApproval(
                List.of(run), pull, pull.isPresent() ? workflowFiles(repo, pull.get()) : Optional.empty());
    }

    /**
     * The files of the pull request under {@code .github/}, page after page up to {@link #FILE_PAGES}. Empty when they
     * cannot all be read: the confirmation then says it could not check, rather than that nothing changed there.
     */
    Optional<List<String>> workflowFiles(RepoRef repo, int pull) {
        List<String> found = new ArrayList<>();
        String path = "/repos/" + repo.fullName() + "/pulls/" + pull + "/files?per_page=" + PAGE_LIMIT;
        try {
            for (int page = 1; page <= FILE_PAGES; page++) {
                JsonNode files = http.send("GET", path + "&page=" + page, Optional.empty());
                files.forEach(file -> {
                    String name = text(file, "filename");
                    String before = text(file, "previous_filename");
                    if (name.startsWith(RunApproval.WORKFLOW_FOLDER)
                            || before.startsWith(RunApproval.WORKFLOW_FOLDER)) {
                        found.add(name);
                    }
                });
                if (files.size() < PAGE_LIMIT) {
                    return Optional.of(found);
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
        // More files than were read: one further down could still be a workflow
        return found.isEmpty() ? Optional.empty() : Optional.of(found);
    }

    /**
     * Blocking. Approves a run GitHub holds for a maintainer, after the user confirmed it: its jobs then start, with
     * the code of the pull request.
     */
    public void approve(RepoRef repo, long runId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/approve", Optional.empty());
    }

    /**
     * Blocking. Runs a finished job again, after the user confirmed it: GitHub starts a new attempt of its run with that
     * job, and the jobs it needs.
     */
    public void rerunJob(RepoRef repo, long jobId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/actions/jobs/" + jobId + "/rerun", Optional.empty());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** Blocking. The jobs of the latest attempt of a run, with their steps, in the order GitHub started them. */
    public List<RunJob> jobs(RepoRef repo, long runId) throws IOException {
        List<RunJob> jobs = new ArrayList<>();
        String path =
                "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/jobs?filter=latest&per_page=" + PAGE_LIMIT;
        // A matrix can have hundreds of jobs: three pages cover all but the largest
        for (int page = 1; page <= 3; page++) {
            JsonNode answer = http.send("GET", path + "&page=" + page, Optional.empty());
            JsonNode entries = answer.path("jobs");
            entries.forEach(node -> jobs.add(job(node)));
            if (entries.size() < PAGE_LIMIT
                    || jobs.size() >= answer.path("total_count").asInt(jobs.size())) {
                break;
            }
        }
        return jobs;
    }

    static RunJob job(JsonNode node) {
        String status = text(node, "status");
        String conclusion = text(node, "conclusion");
        List<RunJob.Step> steps = new ArrayList<>();
        node.path("steps").forEach(step -> {
            String stepStatus = text(step, "status");
            String stepConclusion = text(step, "conclusion");
            steps.add(new RunJob.Step(
                    step.path("number").asInt(),
                    text(step, "name"),
                    Check.Outcome.of(stepStatus, stepConclusion),
                    Check.stateWord(stepStatus, stepConclusion),
                    "completed".equals(stepStatus)
                            ? Check.between(instant(step, "started_at"), instant(step, "completed_at"))
                            : Optional.empty()));
        });
        return new RunJob(
                node.path("id").asLong(),
                text(node, "name"),
                Check.Outcome.of(status, conclusion),
                Check.stateWord(status, conclusion),
                instant(node, "started_at"),
                instant(node, "completed_at"),
                text(node, "html_url"),
                steps);
    }

    /**
     * Blocking. The log of one job, its last {@link #LOG_LINES} lines. GitHub keeps logs for a limited time and serves
     * them once the job has finished.
     */
    public JobLog log(RepoRef repo, long jobId) throws IOException {
        return http.download("/repos/" + repo.fullName() + "/actions/jobs/" + jobId + "/logs", LOG_LINES)
                .map(tail -> new JobLog(tail.lines(), tail.dropped()))
                .orElseThrow(() -> new IOException(
                        "GitHub has no log for this job: it may still be running, or its log has expired"));
    }

    /**
     * Blocking. What the workflow asks for when run by hand, read from its file on the default branch; empty when it has
     * no {@code workflow_dispatch} trigger.
     */
    public Optional<WorkflowDispatch> dispatchForm(RepoRef repo, long workflowId) throws IOException {
        String base = "/repos/" + repo.fullName();
        JsonNode node = http.send("GET", base + "/actions/workflows/" + workflowId, Optional.empty());
        Workflow workflow = new Workflow(
                node.path("id").asLong(workflowId),
                text(node, "name"),
                text(node, "path"),
                text(node, "state"),
                text(node, "html_url"));
        if (workflow.path().isBlank()) {
            return Optional.empty();
        }
        String path = Arrays.stream(workflow.path().split("/"))
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
        JsonNode file = http.send("GET", base + "/contents/" + path, Optional.empty());
        String content =
                new String(Base64.getMimeDecoder().decode(file.path("content").asText("")), StandardCharsets.UTF_8);
        return WorkflowDispatch.parse(workflow, content);
    }

    /**
     * Blocking. Runs the workflow on {@code ref} with {@code inputs}, after the user confirmed it: GitHub starts the run
     * a few seconds later.
     */
    public void dispatch(RepoRef repo, long workflowId, String ref, Map<String, String> inputs) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("ref", ref);
        ObjectNode values = body.putObject("inputs");
        inputs.forEach(values::put);
        http.send(
                "POST",
                "/repos/" + repo.fullName() + "/actions/workflows/" + workflowId + "/dispatches",
                Optional.of(body));
    }
}
