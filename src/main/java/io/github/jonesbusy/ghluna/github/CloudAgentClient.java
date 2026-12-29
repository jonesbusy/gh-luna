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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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
 * Copilot's work on GitHub that the user started: the tasks of its coding agent (a public preview API) and the reviews
 * asked of it. GitHub lists no review among the tasks, and the workflow run of a review names neither who asked for it
 * nor always its pull request: the reviews are read from the requests on the pull requests. The API has no call to
 * stop a task: {@link #stop} cancels the workflow run behind it. {@link #delete} uses a call GitHub does not document.
 */
@Singleton
public class CloudAgentClient {

    /** The preview has a separate, small request allowance. */
    static final int TASK_PAGES = 2;

    /** Tasks per page, most recently changed first. */
    static final int TASKS_LIMIT = 50;

    /** Reviews kept, the ones asked for last. */
    static final int REVIEWS_LIMIT = 20;

    /** GitHub can leave a request pending for months without ever answering it: past this, it is not under way. */
    static final Duration REVIEW_DEADLINE = Duration.ofDays(1);

    private static final int RUNS_READ = 50;

    /** Copilot says that it failed in a review like any other. */
    private static final String REVIEW_ERROR = "Copilot encountered an error and was unable to review";

    /** GitHub's search and its {@code reviews(author:)} find nothing without the suffix. */
    private static final String REVIEWER = "copilot-pull-request-reviewer[bot]";

    private static final String REVIEW_FIELDS = """
            fragment Asked on PullRequest {
              number title state isDraft reviewDecision url headRefName repository { nameWithOwner }
              timelineItems(itemTypes: [REVIEW_REQUESTED_EVENT], last: 50) { nodes { ... on ReviewRequestedEvent {
                createdAt actor { login } requestedReviewer { ... on Bot { login } } } } }
              reviewRequests(first: 50) { nodes { requestedReviewer { ... on Bot { login } } } }
              reviews(last: 20, author: "%s") { nodes { url submittedAt bodyText } }
            }""".formatted(REVIEWER);

    private static final String MY_REVIEWS = """
            query($reviewed: String!, $asked: String!) {
              viewer { login }
              reviewed: search(query: $reviewed, type: ISSUE, first: 20) { nodes { ...Asked } }
              asked: search(query: $asked, type: ISSUE, first: 20) { nodes { ...Asked } }
            }
            """ + REVIEW_FIELDS;

    /** GitHub's search lags behind a request just made: the pull requests changed last are read without it too. */
    private static final String REPOSITORY_REVIEWS = """
            query($reviewed: String!, $asked: String!, $owner: String!, $name: String!) {
              viewer { login }
              reviewed: search(query: $reviewed, type: ISSUE, first: 10) { nodes { ...Asked } }
              asked: search(query: $asked, type: ISSUE, first: 10) { nodes { ...Asked } }
              repository(owner: $owner, name: $name) {
                pullRequests(first: 10, orderBy: {field: UPDATED_AT, direction: DESC}) { nodes { ...Asked } }
              }
            }
            """ + REVIEW_FIELDS;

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

    /**
     * Blocking. The user's tasks, and the reviews the user asked for: on the pull requests they take part in anywhere,
     * and on any pull request of {@code repos}.
     */
    public CloudRuns runs(List<RepoRef> repos) throws IOException {
        return runs(repos, _ -> {});
    }

    /**
     * Each page of tasks, then the reviews at once, makes a cumulative snapshot available before the rest of the read
     * finishes, one at a time.
     */
    public CloudRuns runs(List<RepoRef> repos, Consumer<CloudRuns> progress) throws IOException {
        Token token = http.token();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Discovery discovery = new Discovery(token, progress, pool, repos.size() + 1);
            Map<String, Future<?>> asked = new LinkedHashMap<>();
            asked.put("your reviews", pool.submit(() -> discovery.readReviews(Optional.empty())));
            repos.forEach(repo -> asked.put(
                    "reviews of " + repo.fullName(), pool.submit(() -> discovery.readReviews(Optional.of(repo)))));

            discovery.readTasks();
            for (var each : asked.entrySet()) {
                try {
                    GitHubHttp.join(each.getValue());
                } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                    throw signedOut;
                } catch (IOException | RuntimeException failure) {
                    discovery.reviewsFailed(each.getKey() + ": " + failure.getMessage());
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
        private final Map<String, CloudRun> reviews = new LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private boolean answered;
        private boolean reviewsWhole = true;
        private int reviewReads;

        Discovery(Token token, Consumer<CloudRuns> progress, ExecutorService pool, int reviewReads) {
            this.token = token;
            this.progress = progress;
            this.pool = pool;
            this.repositories = names(token);
            this.reviewReads = reviewReads;
        }

        synchronized CloudRuns snapshot() throws IOException {
            if (!token.equals(http.token())) {
                throw new ViewerClient.RejectedTokenException("GitHub account changed. Refresh to read its tasks.");
            }
            return new CloudRuns(
                    answered ? Optional.of(List.copyOf(tasks.values())) : Optional.empty(),
                    newestReviews(),
                    reviewsWhole,
                    failures);
        }

        Void readReviews(Optional<RepoRef> repo) throws IOException {
            List<CloudRun> found;
            try {
                found = reviews(repo);
            } catch (IOException | RuntimeException failure) {
                reviewed(List.of());
                throw failure;
            }
            reviewed(found);
            return null;
        }

        /** The same pull request can come from several reads. */
        private synchronized void reviewed(List<CloudRun> found) throws IOException {
            found.forEach(run -> reviews.putIfAbsent(run.id(), run));
            reviewReads--;
            if (reviewReads == 0) {
                progress.accept(snapshot());
            }
        }

        /** None until every read answered: an old review would show, then go once newer ones fill the limit. */
        private List<CloudRun> newestReviews() {
            if (reviewReads > 0) {
                return List.of();
            }
            return reviews.values().stream()
                    .sorted(Comparator.comparing(CloudRun::created).reversed())
                    .limit(REVIEWS_LIMIT)
                    .toList();
        }

        synchronized void reviewsFailed(String why) {
            reviewsWhole = false;
            failures.add(why);
        }

        private synchronized void listed(List<CloudRun> page) throws IOException {
            for (CloudRun run : page) {
                tasks.merge(
                        run.id(), run, (before, after) -> after.updated().isAfter(before.updated()) ? after : before);
            }
            answered = true;
            progress.accept(snapshot());
        }

        private synchronized void tasksFailed(String why) {
            failures.add("tasks: " + why);
        }

        /** GitHub lists the tasks of the user alone here, those in the repositories of an organization included. */
        void readTasks() throws IOException {
            String path = "/agents/tasks";
            String query = "?is_archived=false&per_page=" + TASKS_LIMIT;
            for (int page = 0; page < TASK_PAGES; page++) {
                List<CloudRun> found;
                boolean limited;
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
                    found = tasks(pool, fresh, repositories);
                    query = next(response.link().orElse(""));
                } catch (SignInRequired | ViewerClient.RejectedTokenException signedOut) {
                    throw signedOut;
                } catch (IOException | RuntimeException failure) {
                    tasksFailed(failure.getMessage());
                    return;
                }
                listed(found);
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

    /**
     * Blocking. Deletes a task for good. The endpoint answers but is missing from GitHub's documentation,
     * so it can go without notice: a caller must do without it.
     */
    public void delete(String taskId) throws IOException {
        preview("DELETE", "/agents/tasks/" + taskId);
    }

    private JsonNode preview(String path) throws IOException {
        return preview("GET", path);
    }

    private JsonNode preview(String method, String path) throws IOException {
        GitHubHttp.Response response =
                http.exchange(http.token(), method, path, Optional.empty(), PREVIEW, GitHubHttp.TIMEOUT);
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
                        pull.path("draft").asBoolean(false),
                        ReviewDecision.UNKNOWN,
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
                                ... on PullRequest { id number title state isDraft reviewDecision author { __typename login } repository { nameWithOwner }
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
                node.path("isDraft").asBoolean(false),
                ReviewDecision.of(text(node, "reviewDecision")),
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

    /** The reviews the user asked for in {@code repo}, or on the pull requests they take part in anywhere. */
    private List<CloudRun> reviews(Optional<RepoRef> repo) throws IOException {
        String scope = repo.map(name -> "repo:" + name.fullName()).orElse("involves:@me") + " is:pr sort:updated-desc ";
        ObjectNode variables = repo.map(GitHubHttp::variables).orElseGet(GitHubHttp.JSON::createObjectNode);
        variables.put("reviewed", scope + "reviewed-by:" + REVIEWER);
        variables.put("asked", scope + "review-requested:" + REVIEWER);
        String refused = "GitHub listed no review";
        JsonNode reply = http.graphqlReply(repo.isPresent() ? REPOSITORY_REVIEWS : MY_REVIEWS, variables);
        JsonNode data = reply.path("data");
        String login = text(data.path("viewer"), "login");
        List<JsonNode> lists = new ArrayList<>(
                List.of(data.path("reviewed").path("nodes"), data.path("asked").path("nodes")));
        if (repo.isPresent()) {
            lists.add(data.path("repository").path("pullRequests").path("nodes"));
        }
        // One pull request that cannot be read, as in an organization behind SSO, hides no other
        if (login.isEmpty() || !lists.stream().allMatch(JsonNode::isArray)) {
            GitHubHttp.refuseErrors(reply, refused);
            throw new IOException(refused);
        }
        Instant now = Instant.now();
        Map<String, CloudRun> found = new LinkedHashMap<>();
        lists.forEach(list ->
                list.forEach(node -> review(node, login, now).ifPresent(run -> found.putIfAbsent(run.id(), run))));
        return List.copyOf(found.values());
    }

    /** The last review {@code login} asked of Copilot on a pull request; nothing for one that others or GitHub asked. */
    private static Optional<CloudRun> review(JsonNode node, String login, Instant now) {
        Optional<RepoRef> repo = RepoRef.parse(text(node.path("repository"), "nameWithOwner"));
        Optional<Instant> asked = Optional.empty();
        for (JsonNode event : node.path("timelineItems").path("nodes")) {
            if (Review.copilot(text(event.path("requestedReviewer"), "login"))
                    && text(event.path("actor"), "login").equalsIgnoreCase(login)) {
                asked = time(event, "createdAt");
            }
        }
        if (repo.isEmpty() || asked.isEmpty()) {
            return Optional.empty();
        }
        Instant created = asked.get();
        CloudRun.State state = CloudRun.State.CANCELLED;
        Instant updated = created;
        String url = text(node, "url");
        for (JsonNode request : node.path("reviewRequests").path("nodes")) {
            if (Review.copilot(text(request.path("requestedReviewer"), "login"))) {
                boolean late = created.plus(REVIEW_DEADLINE).isBefore(now);
                state = late ? CloudRun.State.TIMED_OUT : CloudRun.State.IN_PROGRESS;
                updated = late ? created.plus(REVIEW_DEADLINE) : created;
            }
        }
        for (JsonNode answer : node.path("reviews").path("nodes")) {
            Instant submitted = instant(answer, "submittedAt");
            if (submitted.isAfter(created)) {
                state = text(answer, "bodyText").startsWith(REVIEW_ERROR)
                        ? CloudRun.State.FAILED
                        : CloudRun.State.COMPLETED;
                updated = submitted;
                url = text(answer, "url");
                break;
            }
        }
        CloudRun.Pull pull = pull(repo.get(), node);
        return Optional.of(new CloudRun(
                CloudRun.Kind.REVIEW,
                repo.get().fullName() + "#" + pull.ref().number(),
                repo,
                pull.title(),
                state,
                created,
                updated,
                Optional.of(text(node, "headRefName")).filter(name -> !name.isEmpty()),
                Optional.of(pull),
                url));
    }

    private static Optional<Instant> time(JsonNode node, String field) {
        return Optional.of(instant(node, field)).filter(at -> !at.equals(Instant.EPOCH));
    }
}
