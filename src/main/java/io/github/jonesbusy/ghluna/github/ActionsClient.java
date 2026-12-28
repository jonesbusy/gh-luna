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
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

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
     * Pages of a pull request's files read to look for a change under {@code .github/}: GitHub lists the first 3000
     * files and no more, so past them the answer is partial.
     */
    static final int FILE_PAGES = 30;

    /** Pages of workflows, and of the jobs of a run, read at most: ten thousand, so in practice all of them. */
    static final int LIST_PAGES = 100;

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

    /** Blocking. Every workflow of the repository, the pages after the first read side by side, sorted by name. */
    public List<Workflow> workflows(RepoRef repo) throws IOException {
        JsonNode answer =
                http.every("/repos/" + repo.fullName() + "/actions/workflows", "workflows", PAGE_LIMIT, LIST_PAGES);
        List<Workflow> workflows = new ArrayList<>();
        answer.forEach(node -> workflows.add(new Workflow(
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
        answer.path("workflow_runs").forEach(node -> runs.add(run(repo, node)));
        return runs;
    }

    /** Blocking. One run as it is now, also when it is too old to be among the latest ones. */
    public WorkflowRun run(RepoRef repo, long runId) throws IOException {
        return run(repo, http.send("GET", "/repos/" + repo.fullName() + "/actions/runs/" + runId, Optional.empty()));
    }

    /**
     * Blocking. What a GitHub Actions badge says, as GitHub draws it: {@code passing} or {@code failing} for the latest
     * completed run of its workflow on its branch (the default branch unless the badge names one), or
     * {@code no status} when there is none. A badge by name finds its workflow among the repository's.
     */
    public String badge(WorkflowBadge badge) throws IOException {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            return GitHubHttp.join(read(List.of(badge), pool).getFirst());
        }
    }

    /**
     * Blocking. What each badge says, as {@link #badge(WorkflowBadge)} does, in the same order, or empty for one that
     * could not be read. The default branch and the workflows of a repository are read once for all its badges, and
     * the badges side by side, {@link GitHubHttp#MAX_CONCURRENT} requests at most at once.
     */
    public List<Optional<String>> badges(List<WorkflowBadge> badges) {
        List<Optional<String>> said = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Future<String> badge : read(badges, pool)) {
                try {
                    said.add(Optional.of(GitHubHttp.join(badge)));
                } catch (IOException | RuntimeException failure) {
                    said.add(Optional.empty());
                }
            }
        }
        return said;
    }

    /** The badges read on {@code pool}, each repository's default branch and workflows asked once. */
    private List<Future<String>> read(List<WorkflowBadge> badges, ExecutorService pool) {
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        Map<RepoRef, Future<List<Workflow>>> workflows = new HashMap<>();
        Map<RepoRef, Future<String>> branches = new HashMap<>();
        for (WorkflowBadge badge : badges) {
            if (badge.byName()) {
                workflows.computeIfAbsent(
                        badge.repo(), repo -> pool.submit(() -> GitHubHttp.limited(slots, () -> workflows(repo))));
            }
            if (badge.branch().isEmpty()) {
                branches.computeIfAbsent(
                        badge.repo(), repo -> pool.submit(() -> GitHubHttp.limited(slots, () -> defaultBranch(repo))));
            }
        }
        return badges.stream()
                .map(badge ->
                        pool.submit(() -> badge(badge, workflows.get(badge.repo()), branches.get(badge.repo()), slots)))
                .toList();
    }

    private String badge(
            WorkflowBadge badge, Future<List<Workflow>> workflows, Future<String> defaultBranch, Semaphore slots)
            throws Exception {
        String workflow = badge.workflow();
        if (badge.byName()) {
            Optional<Workflow> named = GitHubHttp.join(workflows).stream()
                    .filter(found -> found.name().equals(badge.workflow()))
                    .findFirst();
            if (named.isEmpty()) {
                return "no status";
            }
            workflow = String.valueOf(named.get().id());
        }
        String branch = badge.branch().isPresent() ? badge.branch().get() : GitHubHttp.join(defaultBranch);
        StringBuilder query = new StringBuilder("?per_page=1&status=completed");
        if (!branch.isEmpty()) {
            query.append("&branch=").append(URLEncoder.encode(branch, StandardCharsets.UTF_8));
        }
        badge.event()
                .ifPresent(event -> query.append("&event=").append(URLEncoder.encode(event, StandardCharsets.UTF_8)));
        String path = "/repos/" + badge.repo().fullName() + "/actions/workflows/"
                + URLEncoder.encode(workflow, StandardCharsets.UTF_8) + "/runs" + query;
        JsonNode runs = GitHubHttp.limited(slots, () -> http.send("GET", path, Optional.empty()))
                .path("workflow_runs");
        if (runs.isEmpty()) {
            return "no status";
        }
        return switch (text(runs.get(0), "conclusion")) {
            case "success" -> "passing";
            case "failure", "timed_out", "startup_failure" -> "failing";
            case "" -> "no status";
            default -> text(runs.get(0), "conclusion").replace('_', ' ');
        };
    }

    private String defaultBranch(RepoRef repo) throws IOException {
        return text(http.send("GET", "/repos/" + repo.fullName(), Optional.empty()), "default_branch");
    }

    static WorkflowRun run(RepoRef repo, JsonNode node) {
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
                node.path("head_repository").path("full_name").asText(""),
                text(node, "head_sha"),
                text(node, "path"),
                origin(repo, node));
    }

    /** Copilot cloud agent commits in the name of the user who asked, and names itself as co-author. */
    private static WorkflowRun.Origin origin(RepoRef repo, JsonNode node) {
        String head = node.path("head_repository").path("full_name").asText("");
        String base = node.path("repository").path("full_name").asText("");
        if (head.isEmpty() || !head.equalsIgnoreCase(base.isBlank() ? repo.fullName() : base)) {
            return WorkflowRun.Origin.FORK;
        }
        JsonNode commit = node.path("head_commit");
        boolean copilot = CopilotTarget.isAgent(node.path("actor").path("login").asText(""))
                || CopilotTarget.isAgent(commit.path("author").path("name").asText(""))
                || commit.path("message")
                        .asText("")
                        .toLowerCase(Locale.ROOT)
                        .contains("co-authored-by: " + CopilotTarget.REST_LOGIN);
        return copilot ? WorkflowRun.Origin.COPILOT : WorkflowRun.Origin.REPOSITORY;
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
        answer.path("workflow_runs").forEach(node -> runs.add(run(repo, node)));
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(approval(runs, Optional.of(pull), workflowFiles(repo, pull)));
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
        return approval(List.of(run), pull, pull.flatMap(number -> workflowFiles(repo, number)));
    }

    private static RunApproval approval(List<WorkflowRun> runs, Optional<Integer> pull, Optional<WorkflowFiles> files) {
        return new RunApproval(
                runs,
                pull,
                files.map(WorkflowFiles::names),
                files.map(WorkflowFiles::complete).orElse(true));
    }

    /**
     * The files of a pull request under {@code .github/}.
     *
     * @param complete whether every file of the pull request was looked at
     */
    record WorkflowFiles(List<String> names, boolean complete) {

        WorkflowFiles {
            names = List.copyOf(names);
        }
    }

    /**
     * The files of the pull request under {@code .github/}, every page GitHub lists (up to {@link #FILE_PAGES}), side
     * by side. Not {@link WorkflowFiles#complete()} when the pull request has more files than GitHub lists: one further
     * down could still be a workflow. Empty when they cannot be read: the confirmation then says it could not check,
     * rather than that nothing changed there.
     */
    Optional<WorkflowFiles> workflowFiles(RepoRef repo, int pull) {
        List<String> found = new ArrayList<>();
        JsonNode files;
        try {
            files = http.every("/repos/" + repo.fullName() + "/pulls/" + pull + "/files", PAGE_LIMIT, FILE_PAGES);
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
        files.forEach(file -> {
            String name = text(file, "filename");
            String before = text(file, "previous_filename");
            if (name.startsWith(RunApproval.WORKFLOW_FOLDER) || before.startsWith(RunApproval.WORKFLOW_FOLDER)) {
                found.add(name);
            }
        });
        boolean complete = files.size() < FILE_PAGES * PAGE_LIMIT;
        // A partial list that names no workflow says nothing: unknown, never "no change"
        return complete || !found.isEmpty() ? Optional.of(new WorkflowFiles(found, complete)) : Optional.empty();
    }

    /**
     * Blocking. Approves a run GitHub holds for a maintainer, after the user confirmed it: its jobs then start, with
     * the code of the pull request. GitHub's approve call takes runs from a fork only. A run held in the repository
     * itself, as Copilot cloud agent's are, is re-run instead: GitHub does not document that this starts it, so a
     * refusal also names the page that can.
     */
    public void approve(RepoRef repo, WorkflowRun held) throws IOException {
        if (held.fromFork()) {
            http.send(
                    "POST", "/repos/" + repo.fullName() + "/actions/runs/" + held.id() + "/approve", Optional.empty());
            return;
        }
        // Unlike an approval, a re-run is also accepted once the run has finished: it would then run twice
        if (!run(repo, held.id()).awaitsApproval()) {
            throw new IOException(held.workflow() + " #" + held.number() + " no longer waits for approval");
        }
        String path = "/repos/" + repo.fullName() + "/actions/runs/" + held.id() + "/rerun";
        GitHubHttp.Response response =
                http.exchange(http.token(), "POST", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            throw new IOException(GitHubHttp.failure(response, path).getMessage()
                    + ". GitHub may accept this approval only on the pull request's page");
        }
    }

    /**
     * Blocking. Runs a finished job again, after the user confirmed it: GitHub starts a new attempt of its run with that
     * job, and the jobs it needs.
     */
    public void rerunJob(RepoRef repo, long jobId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/actions/jobs/" + jobId + "/rerun", Optional.empty());
    }

    /**
     * Blocking. Runs the failed and cancelled jobs of a finished run again, after the user confirmed it: GitHub starts a
     * new attempt with them and the jobs that need them.
     */
    public void rerunFailedJobs(RepoRef repo, long runId) throws IOException {
        http.send(
                "POST",
                "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/rerun-failed-jobs",
                Optional.empty());
    }

    /** Blocking. Runs every job of a finished run again, after the user confirmed it, as a new attempt. */
    public void rerunRun(RepoRef repo, long runId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/rerun", Optional.empty());
    }

    /**
     * Blocking. Cancels a queued or running run, after the user confirmed it. GitHub answers 202 and stops its jobs a
     * few seconds later; it answers 409 for a run that already finished.
     */
    public void cancelRun(RepoRef repo, long runId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/cancel", Optional.empty());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /**
     * Blocking. Every job of the latest attempt of a run, with their steps, in the order GitHub started them. A matrix
     * can have hundreds: the pages after the first are read side by side.
     */
    public List<RunJob> jobs(RepoRef repo, long runId) throws IOException {
        List<RunJob> jobs = new ArrayList<>();
        http.every(
                        "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/jobs?filter=latest",
                        "jobs",
                        PAGE_LIMIT,
                        LIST_PAGES)
                .forEach(node -> jobs.add(job(node)));
        return jobs;
    }

    /** Blocking. Every artifact a run uploaded, whichever attempt did, by name. */
    public List<RunArtifact> artifacts(RepoRef repo, long runId) throws IOException {
        List<RunArtifact> artifacts = new ArrayList<>();
        http.every(
                        "/repos/" + repo.fullName() + "/actions/runs/" + runId + "/artifacts",
                        "artifacts",
                        PAGE_LIMIT,
                        LIST_PAGES)
                .forEach(node -> artifacts.add(new RunArtifact(
                        node.path("id").asLong(),
                        text(node, "name"),
                        node.path("size_in_bytes").asLong(),
                        node.path("expired").asBoolean(),
                        instant(node, "expires_at"))));
        artifacts.sort(
                Comparator.comparing((RunArtifact artifact) -> artifact.name().toLowerCase(Locale.ROOT))
                        .thenComparing(RunArtifact::id));
        return artifacts;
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
                    instant(step, "started_at"),
                    instant(step, "completed_at")));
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
     *
     * @param steps the steps of the finished job when they are known; when empty, they are read beside the log, which
     *     shows without them if they cannot be
     */
    public JobLog log(RepoRef repo, long jobId, List<RunJob.Step> steps) throws IOException {
        if (!steps.isEmpty()) {
            return download(repo, jobId, steps);
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<RunJob.Step>> read = pool.submit(() -> steps(repo, jobId));
            JobLog log = download(repo, jobId, List.of());
            try {
                return new JobLog(log.lines(), log.dropped(), GitHubHttp.join(read));
            } catch (IOException | RuntimeException unreadable) {
                return log;
            }
        }
    }

    /**
     * Blocking. One job of a run, with its steps and their state as GitHub says them now. A job that runs is read again
     * to follow it: its log is not served until it has finished.
     */
    public RunJob job(RepoRef repo, long jobId) throws IOException {
        return job(http.send("GET", "/repos/" + repo.fullName() + "/actions/jobs/" + jobId, Optional.empty()));
    }

    private List<RunJob.Step> steps(RepoRef repo, long jobId) throws IOException {
        return job(repo, jobId).steps();
    }

    private JobLog download(RepoRef repo, long jobId, List<RunJob.Step> steps) throws IOException {
        return http.download("/repos/" + repo.fullName() + "/actions/jobs/" + jobId + "/logs", LOG_LINES)
                .map(tail -> new JobLog(tail.lines(), tail.dropped(), steps))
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
        String path = GitHubHttp.segments(workflow.path());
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
