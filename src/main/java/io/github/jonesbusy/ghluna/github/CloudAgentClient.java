package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * Copilot's work on GitHub, read only: the tasks of its coding agent (a public preview API) and its reviews. GitHub
 * lists no review among the tasks: each one is a run of a workflow GitHub adds to the repository by itself. The API has
 * no call to archive, stop or delete a task.
 */
@Singleton
public class CloudAgentClient {

    /** Tasks read: the ones changed last. */
    static final int TASKS_LIMIT = 50;

    /** Reviews kept of one repository, the newest: GitHub lists everyone's. */
    static final int REVIEWS_LIMIT = 10;

    /** Copilot's coding agent has workflow runs too, listed with the reviews. */
    private static final int RUNS_READ = 50;

    private static final String REVIEW_WORKFLOW = "copilot-pull-request-reviewer";

    /** The version of GitHub's API that has the agent tasks. */
    private static final Map<String, String> PREVIEW = Map.of("X-GitHub-Api-Version", "2026-03-10");

    private static final String TASKS_PAGE = "https://github.com/copilot/agents";

    private final GitHubHttp http;

    /** The names behind the ids of repositories: a task gives the id only. */
    private final Map<Long, RepoRef> names = new ConcurrentHashMap<>();

    @Inject
    public CloudAgentClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    CloudAgentClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /** Blocking. The user's tasks that are not archived, and the latest reviews in {@code repos}, read side by side. */
    public CloudRuns runs(List<RepoRef> repos) throws IOException {
        http.token();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<CloudRun>> tasks = pool.submit(() -> tasks(pool));
            Map<RepoRef, Future<List<CloudRun>>> asked = new LinkedHashMap<>();
            repos.forEach(repo -> asked.put(repo, pool.submit(() -> reviews(repo))));

            List<String> failures = new ArrayList<>();
            Optional<List<CloudRun>> foundTasks = Optional.empty();
            try {
                foundTasks = Optional.of(GitHubHttp.join(tasks));
            } catch (IOException | RuntimeException failure) {
                failures.add("tasks: " + failure.getMessage());
            }
            Map<RepoRef, List<CloudRun>> reviews = new HashMap<>();
            asked.forEach((repo, answer) -> {
                try {
                    reviews.put(repo, GitHubHttp.join(answer));
                } catch (IOException | RuntimeException failure) {
                    failures.add("reviews of " + repo.fullName() + ": " + failure.getMessage());
                }
            });
            return new CloudRuns(foundTasks, reviews, failures);
        }
    }

    /** Blocking. The sessions of one task, oldest first. */
    public List<CloudSession> sessions(String taskId) throws IOException {
        List<CloudSession> sessions = new ArrayList<>();
        preview("/agents/tasks/" + taskId)
                .path("sessions")
                .forEach(node -> sessions.add(new CloudSession(
                        text(node, "name"),
                        CloudRun.State.of(text(node, "state")),
                        instant(node, "created_at"),
                        time(node, "completed_at"),
                        text(node, "model"),
                        text(node.path("error"), "message"))));
        sessions.sort((one, other) -> one.created().compareTo(other.created()));
        return sessions;
    }

    private JsonNode preview(String path) throws IOException {
        GitHubHttp.Response response =
                http.exchange(http.token(), "GET", path, Optional.empty(), PREVIEW, GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        return response.json();
    }

    private List<CloudRun> tasks(ExecutorService pool) throws IOException {
        List<JsonNode> tasks = new ArrayList<>();
        // Without is_archived, GitHub lists the archived ones too, whatever its documentation says
        preview("/agents/tasks?is_archived=false&per_page=" + TASKS_LIMIT)
                .path("tasks")
                .forEach(task -> {
                    if (!task.hasNonNull("archived_at")) {
                        tasks.add(task);
                    }
                });
        Map<String, CloudRun.Pull> pulls = pulls(tasks);
        Map<Long, Future<RepoRef>> asked = new HashMap<>();
        for (JsonNode task : tasks) {
            long id = task.path("repository").path("id").asLong();
            if (id != 0 && !names.containsKey(id)) {
                asked.computeIfAbsent(id, _ -> pool.submit(() -> repository(id)));
            }
        }
        for (Map.Entry<Long, Future<RepoRef>> each : asked.entrySet()) {
            try {
                names.put(each.getKey(), GitHubHttp.join(each.getValue()));
            } catch (IOException | RuntimeException unreadable) {
                // The task shows without its repository
            }
        }
        Map<String, Future<Optional<CloudRun.Pull>>> unnamed = new HashMap<>();
        for (JsonNode task : tasks) {
            RepoRef repo = names.get(task.path("repository").path("id").asLong());
            if (repo != null && pullId(task).isEmpty() && artifact(task, "pull").isPresent()) {
                unnamed.put(text(task, "id"), pool.submit(() -> pullOfBranch(repo, task)));
            }
        }
        List<CloudRun> runs = new ArrayList<>();
        for (JsonNode task : tasks) {
            Optional<CloudRun.Pull> pull = pullId(task).map(pulls::get);
            Future<Optional<CloudRun.Pull>> answer = unnamed.get(text(task, "id"));
            if (answer != null) {
                try {
                    pull = GitHubHttp.join(answer);
                } catch (IOException | RuntimeException unreadable) {
                    // The task shows without its pull request
                }
            }
            runs.add(task(task, pull));
        }
        return runs;
    }

    private RepoRef repository(long id) throws IOException {
        String name = text(http.send("GET", "/repositories/" + id, Optional.empty()), "full_name");
        return RepoRef.parse(name).orElseThrow(() -> new IOException("GitHub gave no name for the repository"));
    }

    /** GitHub leaves out the GraphQL id of some pull requests: theirs is the one of the task's branch with the same id. */
    private Optional<CloudRun.Pull> pullOfBranch(RepoRef repo, JsonNode task) throws IOException {
        long id = artifact(task, "pull").orElseThrow().path("id").asLong();
        Optional<String> branch = branch(task);
        if (id == 0 || branch.isEmpty()) {
            return Optional.empty();
        }
        JsonNode found = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/pulls?state=all&head="
                        + URLEncoder.encode(repo.owner() + ":" + branch.get(), StandardCharsets.UTF_8),
                Optional.empty());
        for (JsonNode pull : found) {
            if (pull.path("id").asLong() == id) {
                String state = pull.hasNonNull("merged_at") ? "merged" : text(pull, "state");
                return Optional.of(new CloudRun.Pull(
                        new ItemRef(repo, pull.path("number").asInt()),
                        text(pull, "title"),
                        state,
                        codingAgent(pull.path("user"), "type")));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> branch(JsonNode task) {
        return artifact(task, "branch").map(data -> text(data, "head_ref")).filter(name -> !name.isEmpty());
    }

    private CloudRun task(JsonNode task, Optional<CloudRun.Pull> pull) {
        Optional<RepoRef> repo = Optional.ofNullable(
                        names.get(task.path("repository").path("id").asLong()))
                .or(() -> pull.map(found -> found.ref().repo()));
        String id = text(task, "id");
        String page = text(task, "html_url");
        if (page.isEmpty()) {
            page = repo.map(name -> "https://github.com/" + name.fullName() + "/tasks/" + id)
                    .orElse(TASKS_PAGE);
        }
        Instant created = instant(task, "created_at");
        return new CloudRun(
                CloudRun.Kind.TASK,
                id,
                repo,
                text(task, "name"),
                CloudRun.State.of(text(task, "state")),
                created,
                time(task, "updated_at").orElse(created),
                branch(task),
                pull,
                page);
    }

    private static Optional<JsonNode> artifact(JsonNode task, String type) {
        Optional<JsonNode> found = Optional.empty();
        for (JsonNode artifact : task.path("artifacts")) {
            if (text(artifact, "type").equals(type)) {
                if (found.isPresent()) {
                    return Optional.empty();
                }
                found = Optional.of(artifact.path("data"));
            }
        }
        return found;
    }

    private static Optional<String> pullId(JsonNode task) {
        return artifact(task, "pull").map(data -> text(data, "global_id")).filter(id -> !id.isEmpty());
    }

    /** The pull requests of the tasks, by GraphQL id. A task without its pull request still shows, so nothing is refused. */
    private Map<String, CloudRun.Pull> pulls(List<JsonNode> tasks) {
        List<String> ids =
                tasks.stream().flatMap(task -> pullId(task).stream()).distinct().toList();
        Map<String, CloudRun.Pull> pulls = new HashMap<>();
        if (ids.isEmpty()) {
            return pulls;
        }
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        ArrayNode list = variables.putArray("ids");
        ids.forEach(list::add);
        try {
            http.partialGraphql("""
                            query($ids: [ID!]!) {
                              nodes(ids: $ids) {
                                ... on PullRequest { id number title state author { __typename login } repository { nameWithOwner } }
                              }
                            }""", variables, "GitHub named no pull request")
                    .path("nodes")
                    .forEach(node -> RepoRef.parse(node.path("repository")
                                    .path("nameWithOwner")
                                    .asText(""))
                            .ifPresent(repo -> pulls.put(text(node, "id"), pull(repo, node))));
        } catch (IOException | RuntimeException unreadable) {
            return pulls;
        }
        return pulls;
    }

    private static CloudRun.Pull pull(RepoRef repo, JsonNode node) {
        return new CloudRun.Pull(
                new ItemRef(repo, node.path("number").asInt()),
                text(node, "title"),
                text(node, "state").toLowerCase(Locale.ROOT),
                codingAgent(node.path("author"), "__typename"));
    }

    private static boolean codingAgent(JsonNode author, String type) {
        return "Bot".equals(text(author, type)) && CopilotTarget.codingAgent(text(author, "login"));
    }

    private List<CloudRun> reviews(RepoRef repo) throws IOException {
        List<JsonNode> runs = new ArrayList<>();
        http.send(
                        "GET",
                        "/repos/" + repo.fullName() + "/actions/runs?event=dynamic&actor=Copilot&per_page=" + RUNS_READ,
                        Optional.empty())
                .path("workflow_runs")
                .forEach(run -> {
                    if (text(run, "path").endsWith("/" + REVIEW_WORKFLOW) && runs.size() < REVIEWS_LIMIT) {
                        runs.add(run);
                    }
                });
        Map<String, List<JsonNode>> pulls = reviewed(repo, runs);
        return runs.stream().map(run -> review(repo, run, pulls)).toList();
    }

    /**
     * The pull requests of each branch a review ran on, the newest first. A review of a run on the default branch is
     * missing: GitHub does not say which pull request it is about, and the pull request of that commit is another one.
     */
    private Map<String, List<JsonNode>> reviewed(RepoRef repo, List<JsonNode> runs) {
        List<String> branches = runs.stream()
                .map(run -> text(run, "head_branch"))
                .filter(name -> !name.isEmpty())
                .distinct()
                .toList();
        Map<String, List<JsonNode>> pulls = new HashMap<>();
        if (branches.isEmpty()) {
            return pulls;
        }
        ObjectNode variables = GitHubHttp.variables(repo);
        StringBuilder declared = new StringBuilder("query($owner: String!, $name: String!");
        StringBuilder asked = new StringBuilder();
        for (int at = 0; at < branches.size(); at++) {
            variables.put("b" + at, branches.get(at));
            declared.append(", $b").append(at).append(": String!");
            asked.append(" b")
                    .append(at)
                    .append(": pullRequests(headRefName: $b")
                    .append(at)
                    .append(", first: 10, orderBy: {field: CREATED_AT, direction: DESC})")
                    .append(" { nodes { number title state createdAt isCrossRepository } }");
        }
        String query =
                declared + ") { repository(owner: $owner, name: $name) { defaultBranchRef { name }" + asked + " } }";
        try {
            JsonNode found = http.partialGraphql(query, variables, "GitHub named no pull request")
                    .path("repository");
            String main = found.path("defaultBranchRef").path("name").asText("");
            for (int at = 0; at < branches.size(); at++) {
                if (main.isEmpty() || branches.get(at).equals(main)) {
                    continue;
                }
                List<JsonNode> own = new ArrayList<>();
                found.path("b" + at).path("nodes").forEach(node -> {
                    if (!node.path("isCrossRepository").asBoolean()) {
                        own.add(node);
                    }
                });
                pulls.put(branches.get(at), own);
            }
        } catch (IOException | RuntimeException unreadable) {
            return pulls;
        }
        return pulls;
    }

    private static CloudRun review(RepoRef repo, JsonNode run, Map<String, List<JsonNode>> pulls) {
        Instant created = instant(run, "created_at");
        String branch = text(run, "head_branch");
        // A branch used again has several pull requests: the one open then was not created after the review
        Optional<CloudRun.Pull> pull = pulls.getOrDefault(branch, List.of()).stream()
                .filter(node -> !instant(node, "createdAt").isAfter(created))
                .findFirst()
                .map(node -> pull(repo, node));
        return new CloudRun(
                CloudRun.Kind.REVIEW,
                String.valueOf(run.path("id").asLong()),
                Optional.of(repo),
                pull.map(CloudRun.Pull::title).orElse("Code review"),
                CloudRun.State.ofRun(text(run, "status"), text(run, "conclusion")),
                created,
                time(run, "updated_at").orElse(created),
                pull.isPresent() ? Optional.of(branch) : Optional.empty(),
                pull,
                text(run, "html_url"));
    }

    private static Optional<Instant> time(JsonNode node, String field) {
        return Optional.of(instant(node, field)).filter(at -> !at.equals(Instant.EPOCH));
    }
}
