package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.github.PullDetail.Checks;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * One pull request with its reviews, comments and changed files, or one issue with its comments, and the writes their
 * screens or the dashboard can make: approve, merge, close, rename, add or remove labels, and assign or unassign the
 * signed-in user. Each runs only after the user confirms it on the screen. Each list shows the first page GitHub
 * returns.
 */
@Singleton
public class PullClient {

    /** Reviews and comments per request: the first page GitHub returns for each list. */
    public static final int LIMIT = 30;

    /** Check runs and commit statuses per request: one page, so a busy commit shows its first hundred. */
    public static final int CHECKS_LIMIT = 100;

    /** Changed files and repository labels per request: one page, the most GitHub returns at once. */
    public static final int PAGE_LIMIT = 100;

    /** Thrown before any request when there is no token. */
    public static final class SignInRequired extends IOException {
        public SignInRequired() {
            super("No GitHub token");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    /** GitHub's message when the label to remove is not on the item. */
    private static final String LABEL_GONE = "Label does not exist";

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;
    private final HttpClient http;

    /** The login of the token's user, read once per token: a bulk assignment would otherwise ask for it every time. */
    private volatile Signed signed;

    private record Signed(Token token, String login) {}

    @Inject
    public PullClient(TokenSource tokens) {
        this(tokens::find, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    PullClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.tokens = tokens;
        this.endpoint = endpoint;
        this.http =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    /**
     * Blocking: call it off the UI thread. Everything the pull request screen shows, in one result. The six requests run
     * side by side, except the checks, which wait for the head commit. Any failure of the pull request, reviews or
     * comments fails the whole read; a failure of the checks is reported in the result, so the rest still shows.
     */
    public PullDetail load(RepoRef repo, int number) throws IOException {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<Review>> reviews = pool.submit(() -> reviews(repo, number));
            Future<List<Comment>> comments = pool.submit(() -> comments(repo, number));
            PullRequest request = pull(repo, number);
            Future<Checks> checks = pool.submit(() -> checks(repo, request.headSha()));
            return new PullDetail(request, join(reviews), join(comments), join(checks));
        }
    }

    /** Blocking. The reviews of a pull request, oldest first, as GitHub lists them. */
    public List<Review> reviews(RepoRef repo, int number) throws IOException {
        JsonNode reviews =
                send("GET", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews?per_page=" + LIMIT, null);
        List<Review> list = new ArrayList<>();
        reviews.forEach(node -> list.add(review(node)));
        return list;
    }

    /** Blocking. The conversation and the inline comments, newest first. The two lists are read side by side. */
    public List<Comment> comments(RepoRef repo, int number) throws IOException {
        String base = "/repos/" + repo.fullName();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> conversation =
                    pool.submit(() -> send("GET", base + "/issues/" + number + "/comments?per_page=" + LIMIT, null));
            Future<JsonNode> inline =
                    pool.submit(() -> send("GET", base + "/pulls/" + number + "/comments?per_page=" + LIMIT, null));
            List<Comment> comments = new ArrayList<>();
            join(conversation).forEach(node -> comments.add(comment(node, false)));
            join(inline).forEach(node -> comments.add(comment(node, true)));
            comments.sort(Comparator.comparing(Comment::createdAt).reversed());
            return comments;
        }
    }

    /** The answer of a call run on another thread, with its own exception, so callers see what a direct call throws. */
    private static <T> T join(Future<T> future) throws IOException {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof IOException io) {
                throw io;
            }
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(cause);
        }
    }

    /** Blocking. One issue, with its description. */
    public Issue issue(RepoRef repo, int number) throws IOException {
        JsonNode node = send("GET", "/repos/" + repo.fullName() + "/issues/" + number, null);
        String author = node.path("user").path("login").asText("");
        return new Issue(
                repo,
                node.path("number").asInt(),
                text(node, "title"),
                author.isEmpty() ? "ghost" : author,
                "closed".equals(node.path("state").asText()) ? WorkItem.State.CLOSED : WorkItem.State.OPEN,
                text(node, "state_reason"),
                instant(node, "created_at"),
                text(node, "html_url"),
                logins(node.path("assignees")),
                names(node.path("labels")),
                text(node, "body"));
    }

    /** Blocking. The comments of an issue, newest first: the first page GitHub returns. */
    public List<Comment> issueComments(RepoRef repo, int number) throws IOException {
        JsonNode nodes =
                send("GET", "/repos/" + repo.fullName() + "/issues/" + number + "/comments?per_page=" + LIMIT, null);
        List<Comment> comments = new ArrayList<>();
        nodes.forEach(node -> comments.add(comment(node, false)));
        comments.sort(Comparator.comparing(Comment::createdAt).reversed());
        return comments;
    }

    /** Blocking. Closes the issue as completed. GitHub accepts it on a closed issue too, and nothing changes then. */
    public void closeIssue(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("state", "closed");
        body.put("state_reason", "completed");
        send("PATCH", "/repos/" + repo.fullName() + "/issues/" + number, body.toString());
    }

    /** Blocking. Gives the issue a new title; nothing else about it changes. */
    public void renameIssue(RepoRef repo, int number, String title) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("title", title);
        send("PATCH", "/repos/" + repo.fullName() + "/issues/" + number, body.toString());
    }

    /** Blocking. The pull request alone, in one request: what a bulk change reads before it changes anything. */
    public PullRequest pull(RepoRef repo, int number) throws IOException {
        return pullRequest(repo, send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, null));
    }

    /**
     * Blocking. Check runs and commit statuses of the head commit, sorted by outcome. The two are read side by side and
     * each on its own: a token without one of the permissions still gets the other, and the failure is reported in
     * {@link PullDetail.Checks#failure()} rather than thrown.
     */
    public Checks checks(RepoRef repo, String headSha) {
        String base = "/repos/" + repo.fullName() + "/commits/" + headSha;
        List<Check> items = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> runs = pool.submit(() -> send("GET", base + "/check-runs?per_page=" + CHECKS_LIMIT, null));
            Future<JsonNode> statuses = pool.submit(() -> send("GET", base + "/status?per_page=" + CHECKS_LIMIT, null));
            try {
                join(runs).path("check_runs").forEach(node -> items.add(checkRun(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
            try {
                join(statuses).path("statuses").forEach(node -> items.add(commitStatus(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
        }
        items.sort(Comparator.comparing(Check::outcome));
        return new Checks(items, failures.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", failures)));
    }

    private static String reasonOf(IOException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? "GitHub could not list the checks" : message;
    }

    /** A check run is still pending until it completes; its conclusion then says whether it passed. */
    private static Check checkRun(JsonNode node) {
        String name = text(node, "name");
        if (!"completed".equals(text(node, "status"))) {
            return new Check(name, Check.Outcome.PENDING);
        }
        Check.Outcome outcome = switch (text(node, "conclusion")) {
            case "success" -> Check.Outcome.PASSING;
            case "failure", "timed_out", "cancelled", "action_required", "startup_failure" -> Check.Outcome.FAILING;
            case "neutral", "skipped", "stale" -> Check.Outcome.NEUTRAL;
            default -> Check.Outcome.PENDING;
        };
        return new Check(name, outcome);
    }

    private static Check commitStatus(JsonNode node) {
        Check.Outcome outcome = switch (text(node, "state")) {
            case "success" -> Check.Outcome.PASSING;
            case "failure", "error" -> Check.Outcome.FAILING;
            case "pending" -> Check.Outcome.PENDING;
            default -> Check.Outcome.NEUTRAL;
        };
        return new Check(text(node, "context"), outcome);
    }

    /** Blocking. Approves the pull request as the token's user; GitHub refuses an approval of one's own. */
    public void approve(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("event", "APPROVE");
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", body.toString());
    }

    /**
     * Blocking. Adds the token's user to the assignees of a pull request or an issue; the others stay. GitHub ignores
     * an assignee it cannot accept without an error, so the answer is checked for the user.
     */
    public void assign(RepoRef repo, int number) throws IOException {
        String login = login();
        JsonNode reply = send("POST", assigneesPath(repo, number), assigneesBody(login));
        if (!contains(reply.path("assignees"), login)) {
            throw new IOException("GitHub did not assign #" + number + " to " + login);
        }
    }

    /** Blocking. Removes the token's user from the assignees of a pull request or an issue; the others stay. */
    public void unassign(RepoRef repo, int number) throws IOException {
        String login = login();
        JsonNode reply = send("DELETE", assigneesPath(repo, number), assigneesBody(login));
        if (contains(reply.path("assignees"), login)) {
            throw new IOException("GitHub did not remove " + login + " from #" + number);
        }
    }

    /** The token's user, asked once per token. */
    private String login() throws IOException {
        Token token = tokens.get().orElseThrow(SignInRequired::new);
        Signed known = signed;
        if (known != null && known.token().equals(token)) {
            return known.login();
        }
        String login = text(send("GET", "/user", null), "login");
        if (login.isEmpty()) {
            throw new IOException("GitHub did not say which user the token belongs to");
        }
        signed = new Signed(token, login);
        return login;
    }

    private static String assigneesPath(RepoRef repo, int number) {
        return "/repos/" + repo.fullName() + "/issues/" + number + "/assignees";
    }

    private static String assigneesBody(String login) {
        ObjectNode body = JSON.createObjectNode();
        body.putArray("assignees").add(login);
        return body.toString();
    }

    /**
     * Blocking. The files the pull request changes, with their patches, in GitHub's order: the first {@link
     * #PAGE_LIMIT}.
     */
    public List<FileDiff> files(RepoRef repo, int number) throws IOException {
        JsonNode files =
                send("GET", "/repos/" + repo.fullName() + "/pulls/" + number + "/files?per_page=" + PAGE_LIMIT, null);
        List<FileDiff> list = new ArrayList<>();
        files.forEach(node -> list.add(new FileDiff(
                text(node, "filename"),
                text(node, "previous_filename"),
                text(node, "status"),
                node.path("additions").asInt(0),
                node.path("deletions").asInt(0),
                node.path("patch").isTextual() ? Optional.of(node.get("patch").asText()) : Optional.empty())));
        return list;
    }

    /** Blocking. The names of the repository's labels, the first {@link #PAGE_LIMIT}, in GitHub's order. */
    public List<String> labels(RepoRef repo) throws IOException {
        return names(send("GET", "/repos/" + repo.fullName() + "/labels?per_page=" + PAGE_LIMIT, null));
    }

    /** Blocking. Replaces the description of the pull request; nothing else about it changes. */
    public void describe(RepoRef repo, int number, String description) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("body", description);
        send("PATCH", "/repos/" + repo.fullName() + "/pulls/" + number, body.toString());
    }

    /** Blocking. Replaces the description of the issue; nothing else about it changes. */
    public void describeIssue(RepoRef repo, int number, String description) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("body", description);
        send("PATCH", "/repos/" + repo.fullName() + "/issues/" + number, body.toString());
    }

    /** Blocking. Gives the pull request a new title; nothing else about it changes. */
    public void rename(RepoRef repo, int number, String title) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("title", title);
        send("PATCH", "/repos/" + repo.fullName() + "/pulls/" + number, body.toString());
    }

    /**
     * Blocking. Adds {@code added} to the labels of a pull request or an issue and removes {@code removed}. Labels not
     * named stay as they are, so a label someone else added meanwhile is kept.
     */
    public void relabel(RepoRef repo, int number, List<String> added, List<String> removed) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues/" + number + "/labels";
        if (!added.isEmpty()) {
            ObjectNode body = JSON.createObjectNode();
            added.forEach(body.putArray("labels")::add);
            send("POST", path, body.toString());
        }
        for (String label : removed) {
            try {
                send("DELETE", path + "/" + segment(label), null);
            } catch (IOException failure) {
                // Already gone: someone removed it meanwhile, which is what was asked
                if (!LABEL_GONE.equals(failure.getMessage())) {
                    throw failure;
                }
            }
        }
    }

    /** A label name as one path segment: a space, a slash or a colon would otherwise change the path. */
    private static String segment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /** Blocking. Closes the pull request without merging it. GitHub refuses it when it is already closed or merged. */
    public void close(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("state", "closed");
        send("PATCH", "/repos/" + repo.fullName() + "/pulls/" + number, body.toString());
    }

    /**
     * Blocking. Merges with a merge commit, only if the head is still {@code headSha}: a newer commit makes GitHub
     * refuse, so the user never merges code they did not see. Returns GitHub's message.
     *
     * <p>Admin merge is this same call: GitHub lets an admin past branch protection, and refuses otherwise.
     */
    public String merge(RepoRef repo, int number, String headSha) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("sha", headSha);
        body.put("merge_method", "merge");
        JsonNode reply = send("PUT", "/repos/" + repo.fullName() + "/pulls/" + number + "/merge", body.toString());
        String message = reply.path("message").asText("");
        return message.isEmpty() ? "Merged #" + number : message;
    }

    private JsonNode send(String method, String path, String body) throws IOException {
        Token token = tokens.get().orElseThrow(SignInRequired::new);
        HttpRequest.BodyPublisher publisher =
                body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body);
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token.value())
                .header("X-GitHub-Api-Version", "2022-11-28")
                .header("Content-Type", "application/json")
                .method(method, publisher)
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        }
        int status = response.statusCode();
        if (status == 401) {
            throw new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source());
        }
        if (status >= 200 && status < 300) {
            return response.body().isBlank() ? JSON.missingNode() : JSON.readTree(response.body());
        }
        String message = messageOf(response.body());
        if (!message.isEmpty()) {
            throw new IOException(message);
        }
        throw new IOException("GitHub answered HTTP " + status + " for " + path.split("\\?")[0]);
    }

    /** GitHub's {@code message} field, or empty when the body is not JSON or has none. */
    private static String messageOf(String body) {
        try {
            return JSON.readTree(body).path("message").asText("");
        } catch (JsonProcessingException e) {
            return "";
        }
    }

    private static PullRequest pullRequest(RepoRef repo, JsonNode node) {
        WorkItem.State state = node.hasNonNull("merged_at")
                ? WorkItem.State.MERGED
                : "closed".equals(node.path("state").asText()) ? WorkItem.State.CLOSED : WorkItem.State.OPEN;
        JsonNode mergeable = node.path("mergeable");
        String author = node.path("user").path("login").asText("");
        return new PullRequest(
                repo,
                node.path("number").asInt(),
                node.path("title").asText(""),
                author.isEmpty() ? "ghost" : author,
                state,
                node.path("draft").asBoolean(false),
                node.path("base").path("ref").asText(""),
                node.path("head").path("ref").asText(""),
                node.path("head").path("sha").asText(""),
                mergeable.isBoolean() ? Optional.of(mergeable.asBoolean()) : Optional.empty(),
                node.path("mergeable_state").asText("unknown"),
                node.path("base").path("repo").path("permissions").path("admin").asBoolean(false),
                node.path("html_url").asText(""),
                logins(node.path("assignees")),
                names(node.path("labels")),
                text(node, "body"));
    }

    /** The name of each label, in GitHub's order. */
    private static List<String> names(JsonNode labels) {
        List<String> names = new ArrayList<>();
        labels.forEach(label -> {
            String name = text(label, "name");
            if (!name.isEmpty()) {
                names.add(name);
            }
        });
        return names;
    }

    /** The login of each user in a list of users, such as the assignees of an issue. */
    private static List<String> logins(JsonNode users) {
        List<String> logins = new ArrayList<>();
        users.forEach(user -> {
            String login = text(user, "login");
            if (!login.isEmpty()) {
                logins.add(login);
            }
        });
        return logins;
    }

    private static boolean contains(JsonNode users, String login) {
        return logins(users).stream().anyMatch(login::equalsIgnoreCase);
    }

    private static Review review(JsonNode node) {
        String author = node.path("user").path("login").asText("ghost");
        return new Review(author, node.path("state").asText(""), instant(node, "submitted_at"));
    }

    private static Comment comment(JsonNode node, boolean inline) {
        String author = node.path("user").path("login").asText("");
        return new Comment(
                author.isEmpty() ? "ghost" : author, instant(node, "created_at"), text(node, "body"), inline);
    }

    /** A pending review has no submission time yet: it reads as the epoch, so it sorts first and shows as old. */
    private static Instant instant(JsonNode node, String field) {
        return node.hasNonNull(field) ? Instant.parse(node.get(field).asText()) : Instant.EPOCH;
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).isTextual() ? node.get(field).asText() : "";
    }
}
