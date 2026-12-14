package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * One pull request with its reviews and comments, and the two writes a pull request screen can make: approve and merge.
 * Both writes run only after the user confirms them on the screen. Each list shows the first page GitHub returns.
 */
@Singleton
public class PullClient {

    /** Reviews and comments per request: the first page GitHub returns for each list. */
    public static final int LIMIT = 30;

    /** Thrown before any request when there is no token. */
    public static final class SignInRequired extends IOException {
        public SignInRequired() {
            super("No GitHub token");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;
    private final HttpClient http;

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

    /** Blocking: call it off the UI thread. Four requests; any failure fails the whole read. */
    public PullDetail load(RepoRef repo, int number) throws IOException {
        String base = "/repos/" + repo.fullName();
        JsonNode pull = send("GET", base + "/pulls/" + number, null);
        JsonNode reviews = send("GET", base + "/pulls/" + number + "/reviews?per_page=" + LIMIT, null);
        JsonNode conversation = send("GET", base + "/issues/" + number + "/comments?per_page=" + LIMIT, null);
        JsonNode inline = send("GET", base + "/pulls/" + number + "/comments?per_page=" + LIMIT, null);

        List<Comment> comments = new ArrayList<>();
        conversation.forEach(node -> comments.add(comment(node, false)));
        inline.forEach(node -> comments.add(comment(node, true)));
        comments.sort(Comparator.comparing(Comment::createdAt).reversed());

        List<Review> list = new ArrayList<>();
        reviews.forEach(node -> list.add(review(node)));
        return new PullDetail(pullRequest(repo, pull), list, comments);
    }

    /** Blocking. Approves the pull request as the token's user; GitHub refuses an approval of one's own. */
    public void approve(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("event", "APPROVE");
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", body.toString());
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
                node.path("html_url").asText(""));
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
