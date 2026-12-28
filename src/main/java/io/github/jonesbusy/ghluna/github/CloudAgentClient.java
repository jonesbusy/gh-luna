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
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Copilot's work on GitHub: the tasks of its coding agent (a public preview API) and its reviews. GitHub
 * lists no review among the tasks: each one is a run of a workflow GitHub adds to the repository by itself. The API has
 * no call to archive, stop or delete a task: {@link #stop} cancels the workflow run behind it.
 */
@Singleton
public class CloudAgentClient {

    /** The preview has a separate, small request allowance. */
    static final int TASK_PAGES = 2;

    /** Tasks per page, most recently changed first. */
    static final int TASKS_LIMIT = 50;

    /** Reviews kept of one repository, the newest: GitHub lists everyone's. */
    static final int REVIEWS_LIMIT = 10;

    /** Copilot's coding agent has workflow runs too, listed with the reviews. */
    private static final int RUNS_READ = 50;

    private static final String REVIEW_WORKFLOW = "copilot-pull-request-reviewer";

    private static final String AGENT_WORKFLOW = "/copilot-swe-agent/copilot";

    /** The version of GitHub's API that has the agent tasks. */
    private static final Map<String, String> PREVIEW = Map.of("X-GitHub-Api-Version", "2026-03-10");

    private static final String TASKS_PAGE = "https://github.com/copilot/agents";

    private final GitHubHttp http;

    /** The names behind the ids of repositories: a task gives the id only. */
    private Map<Long, RepoRef> names = new ConcurrentHashMap<>();

    private String account = "";

    private synchronized Map<Long, RepoRef> names(Token token) {
        String key = ListCache.hash(token.value());
        if (!account.equals(key)) {
            names = new ConcurrentHashMap<>();
            account = key;
        }
        return names;
    }

    @Inject
    public CloudAgentClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    CloudAgentClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /** Blocking. The user's tasks, the current repository's tasks and the latest reviews in the repositories. */
    public CloudRuns runs(List<RepoRef> repos) throws IOException {
        return runs(repos, _ -> {});
    }

    /** Each task page makes a cumulative snapshot available before the rest of the read finishes. */
    public CloudRuns runs(List<RepoRef> repos, Consumer<CloudRuns> progress) throws IOException {
        Token token = http.token();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Map<RepoRef, Future<List<CloudRun>>> asked = new LinkedHashMap<>();
            repos.forEach(repo -> asked.put(repo, pool.submit(() -> reviews(repo))));

            Discovery discovery = new Discovery(token, progress, pool);
            discovery.read("/agents/tasks", "tasks");
            if (!repos.isEmpty() && !discovery.limited) {
                String repo = repos.getFirst().fullName();
                discovery.read("/agents/repos/" + repo + "/tasks", "tasks of " + repo);
            }
            for (var each : asked.entrySet()) {
                try {
                    discovery.reviews.put(each.getKey(), GitHubHttp.join(each.getValue()));
                } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                    throw signedOut;
                } catch (IOException | RuntimeException failure) {
                    discovery.failures.add("reviews of " + each.getKey().fullName() + ": " + failure.getMessage());
                }
            }
            return discovery.snapshot();
        }
    }

    private final class Discovery {
        private final Token token;
        private final Consumer<CloudRuns> progress;
        private final ExecutorService pool;
        private final Map<Long, RepoRef> repositories;
        private final Map<String, CloudRun> tasks = new LinkedHashMap<>();
        private final Map<RepoRef, List<CloudRun>> reviews = new HashMap<>();
        private final List<String> failures = new ArrayList<>();
        private boolean answered;
        private boolean limited;

        Discovery(Token token, Consumer<CloudRuns> progress, ExecutorService pool) {
            this.token = token;
            this.progress = progress;
            this.pool = pool;
            this.repositories = names(token);
        }

        CloudRuns snapshot() throws IOException {
            if (!token.equals(http.token())) {
                throw new ViewerClient.RejectedTokenException("GitHub account changed. Refresh to read its tasks.");
            }
            return new CloudRuns(
                    answered ? Optional.of(List.copyOf(tasks.values())) : Optional.empty(), reviews, failures);
        }

        void read(String path, String label) throws IOException {
            String query = "?is_archived=false&per_page=" + TASKS_LIMIT;
            for (int page = 0; page < TASK_PAGES; page++) {
                try {
                    GitHubHttp.Response response =
                            http.exchange(token, "GET", path + query, Optional.empty(), PREVIEW, GitHubHttp.TIMEOUT);
                    limited =
                            response.status() == 429 || response.limitResetAt().isPresent();
                    if (!response.ok()) {
                        throw GitHubHttp.failure(response, path);
                    }
                    JsonNode items = response.json().path("tasks");
                    if (!items.isArray()) {
                        throw new IOException("GitHub returned no task list");
                    }
                    List<JsonNode> fresh = new ArrayList<>();
                    for (JsonNode node : items) {
                        String id = text(node, "id");
                        if (id.isEmpty() || node.hasNonNull("archived_at")) {
                            continue;
                        }
                        CloudRun previous = tasks.get(id);
                        if (previous == null
                                || time(node, "updated_at")
                                        .orElse(instant(node, "created_at"))
                                        .isAfter(previous.updated())) {
                            fresh.add(node);
                        }
                    }
                    for (CloudRun run : tasks(pool, fresh, repositories)) {
                        tasks.merge(
                                run.id(),
                                run,
                                (before, after) -> after.updated().isAfter(before.updated()) ? after : before);
                    }
                    answered = true;
                    query = next(response.link().orElse(""));
                } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                    throw signedOut;
                } catch (IOException | RuntimeException failure) {
                    failures.add(label + ": " + failure.getMessage());
                    return;
                }
                progress.accept(snapshot());
                if (limited || query.isEmpty()) {
                    return;
                }
            }
        }
    }

    private static final Pattern PAGE = Pattern.compile("[?&](cursor=[A-Za-z0-9._~%+=/-]+|page=[0-9]+)(?=&|>)");

    /** Only take the opaque cursor from GitHub's Link header, keeping the original endpoint and filters. */
    private static String next(String link) {
        for (String part : link.split(",")) {
            Matcher page = PAGE.matcher(part);
            if (GitHubHttp.hasNext(part) && page.find()) {
                return "?" + page.group(1) + "&per_page=" + TASKS_LIMIT + "&is_archived=false";
            }
        }
        return "";
    }

    /** Blocking. The sessions of one task, oldest first. */
    public List<CloudSession> sessions(String taskId) throws IOException {
        List<CloudSession> sessions = new ArrayList<>();
        preview("/agents/tasks/" + taskId)
                .path("sessions")
                .forEach(node -> sessions.add(new CloudSession(
                        text(node, "id"),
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

    private List<CloudRun> tasks(ExecutorService pool, List<JsonNode> tasks, Map<Long, RepoRef> names)
            throws IOException {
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
            } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                throw signedOut;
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
                } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                    throw signedOut;
                } catch (IOException | RuntimeException unreadable) {
                    // The task shows without its pull request
                }
            }
            runs.add(task(task, pull, names));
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
                        codingAgent(pull.path("user"), pull.path("assignees"), "type")));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> branch(JsonNode task) {
        return artifact(task, "branch").map(data -> text(data, "head_ref")).filter(name -> !name.isEmpty());
    }

    private static CloudRun task(JsonNode task, Optional<CloudRun.Pull> pull, Map<Long, RepoRef> names) {
        Optional<RepoRef> repo = Optional.ofNullable(
                        names.get(task.path("repository").path("id").asLong()))
                .or(() -> pull.map(found -> found.ref().repo()));
        String id = text(task, "id");
        String page = text(task, "html_url");
        if (!page.startsWith("https://github.com/")) {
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
    private Map<String, CloudRun.Pull> pulls(List<JsonNode> tasks) throws IOException {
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
                                ... on PullRequest { id number title state author { __typename login } repository { nameWithOwner }
                                  assignedActors(first: 20) { nodes { __typename ... on Bot { login } } } }
                              }
                            }""", variables, "GitHub named no pull request")
                    .path("nodes")
                    .forEach(node -> RepoRef.parse(node.path("repository")
                                    .path("nameWithOwner")
                                    .asText(""))
                            .ifPresent(repo -> pulls.put(text(node, "id"), pull(repo, node))));
        } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
            throw signedOut;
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
                codingAgent(node.path("author"), node.path("assignedActors").path("nodes"), "__typename"));
    }

    /** Whether the pull request of {@code author} and {@code assignees} is the coding agent's. {@code type} names a bot. */
    static boolean codingAgent(JsonNode author, JsonNode assignees, String type) {
        List<String> bots = new ArrayList<>();
        assignees.forEach(assignee -> bots.add(bot(assignee, type)));
        return CopilotTarget.worksOn(bot(author, type), bots);
    }

    private static String bot(JsonNode actor, String type) {
        return "Bot".equals(text(actor, type)) ? text(actor, "login") : "";
    }

    /**
     * Blocking. Stops the coding agent on {@code branch}, once the user confirmed it. The agent tasks have no call for
     * it: GitHub's own button ends the workflow run of the session, which is cancelled here. The commits pushed, the pull
     * request and the assignment stay. Nothing is cancelled unless exactly one such run is active.
     */
    public void stop(RepoRef repo, String branch) throws IOException {
        List<Long> active = new ArrayList<>();
        http.send(
                        "GET",
                        "/repos/" + repo.fullName() + "/actions/runs?event=dynamic&branch="
                                + URLEncoder.encode(branch, StandardCharsets.UTF_8) + "&per_page=" + RUNS_READ,
                        Optional.empty())
                .path("workflow_runs")
                .forEach(run -> {
                    if (text(run, "path").endsWith(AGENT_WORKFLOW)
                            && text(run, "head_branch").equals(branch)
                            && !"completed".equals(text(run, "status"))) {
                        active.add(run.path("id").asLong());
                    }
                });
        if (active.isEmpty()) {
            throw new IOException("GitHub lists no active run of Copilot on " + branch);
        }
        if (active.size() > 1) {
            throw new IOException("Copilot has several active runs on " + branch + ": stop one on GitHub");
        }
        http.send(
                "POST",
                "/repos/" + repo.fullName() + "/actions/runs/" + active.getFirst() + "/cancel",
                Optional.empty());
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
        Map<Integer, CloudRun.Pull> pulls = reviewed(repo, runs);
        return runs.stream().map(run -> review(repo, run, pulls)).toList();
    }

    /** Reused branches and timing alone cannot identify the pull request reviewed. */
    private static int reviewedNumber(JsonNode run) {
        JsonNode links = run.path("pull_requests");
        return links.isArray() && links.size() == 1
                ? links.path(0).path("number").asInt()
                : 0;
    }

    private Map<Integer, CloudRun.Pull> reviewed(RepoRef repo, List<JsonNode> runs) throws IOException {
        List<Integer> numbers = runs.stream()
                .map(CloudAgentClient::reviewedNumber)
                .filter(number -> number > 0)
                .distinct()
                .toList();
        if (numbers.isEmpty()) {
            return Map.of();
        }
        StringBuilder query =
                new StringBuilder("query($owner: String!, $name: String!) { repository(owner:$owner, name:$name) {");
        numbers.forEach(number -> query.append(" p")
                .append(number)
                .append(": pullRequest(number: ")
                .append(number)
                .append(") { number title state }"));
        Map<Integer, CloudRun.Pull> pulls = new HashMap<>();
        try {
            JsonNode found = http.partialGraphql(
                            query.append(" } }").toString(), GitHubHttp.variables(repo), "GitHub named no pull request")
                    .path("repository");
            for (int number : numbers) {
                JsonNode node = found.path("p" + number);
                if (node.path("number").asInt() == number) {
                    pulls.put(number, pull(repo, node));
                }
            }
        } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
            throw signedOut;
        } catch (IOException | RuntimeException unreadable) {
            // A review stays available on GitHub even when its pull request is unreadable.
        }
        return pulls;
    }

    private static CloudRun review(RepoRef repo, JsonNode run, Map<Integer, CloudRun.Pull> pulls) {
        Instant created = instant(run, "created_at");
        String branch = text(run, "head_branch");
        Optional<CloudRun.Pull> pull = Optional.ofNullable(pulls.get(reviewedNumber(run)));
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
