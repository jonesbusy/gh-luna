package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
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
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Read-only lists of pull requests and issues: one repository at a time, or the signed-in user's own work. Each list is
 * one REST request. The GitHub client library refetches every pull request to read its draft flag, so the JSON is read
 * directly.
 */
@Singleton
public class WorkClient {

    /** Items per list. The lists are the first page of GitHub's order, not a full export. */
    public static final int LIMIT = 30;

    /** The dashboard's three lists, as GitHub search terms. */
    public enum Query {
        MINE("is:open is:pr author:@me"),
        REVIEW("is:open is:pr review-requested:@me"),
        ASSIGNED("is:open is:issue assignee:@me");

        private final String terms;

        Query(String terms) {
            this.terms = terms;
        }

        public String terms() {
            return terms;
        }
    }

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
    public WorkClient(TokenSource tokens) {
        this(tokens::find, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    WorkClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.tokens = tokens;
        this.endpoint = endpoint;
        this.http =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    /** Blocking: call it off the UI thread. Newest first. */
    public List<WorkItem> pullRequests(RepoRef repo) throws IOException {
        JsonNode array =
                get("/repos/" + repo.fullName() + "/pulls?state=open&sort=updated&direction=desc&per_page=" + LIMIT);
        return items(array, Optional.of(repo), Listing.PULLS);
    }

    /** Blocking. Pull requests are left out: GitHub's issue listing includes them. */
    public List<WorkItem> issues(RepoRef repo) throws IOException {
        JsonNode array =
                get("/repos/" + repo.fullName() + "/issues?state=open&sort=updated&direction=desc&per_page=" + LIMIT);
        return items(array, Optional.of(repo), Listing.ISSUES);
    }

    /** Blocking. Searches every repository the token can see. */
    public List<WorkItem> search(Query query) throws IOException {
        JsonNode result = get("/search/issues?q="
                + URLEncoder.encode(query.terms(), StandardCharsets.UTF_8)
                + "&sort=updated&order=desc&per_page="
                + LIMIT);
        return items(result.path("items"), Optional.empty(), Listing.SEARCH);
    }

    private JsonNode get(String path) throws IOException {
        Token token = tokens.get().orElseThrow(SignInRequired::new);
        HttpRequest request = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token.value())
                .header("X-GitHub-Api-Version", "2022-11-28")
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        }
        return switch (response.statusCode()) {
            case 200 -> JSON.readTree(response.body());
            case 401 ->
                throw new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source());
            default ->
                throw new IOException("GitHub answered HTTP " + response.statusCode() + " for " + path.split("\\?")[0]);
        };
    }

    /** Which endpoint a list came from: only search results say what each item is. */
    private enum Listing {
        PULLS,
        ISSUES,
        SEARCH
    }

    /** A broken item is left out; the rest of the list still shows. */
    private static List<WorkItem> items(JsonNode array, Optional<RepoRef> repo, Listing listing) {
        List<WorkItem> items = new ArrayList<>();
        for (JsonNode node : array) {
            boolean pullRequest = listing == Listing.PULLS || node.hasNonNull("pull_request");
            if (listing == Listing.ISSUES && pullRequest) {
                continue;
            }
            Optional<RepoRef> owner = repo.or(() -> repositoryOf(node));
            if (owner.isPresent()) {
                items.add(item(node, owner.get(), pullRequest));
            }
        }
        return items;
    }

    private static WorkItem item(JsonNode node, RepoRef repo, boolean pullRequest) {
        String merged = text(node.path("pull_request"), "merged_at");
        if (merged == null) {
            merged = text(node, "merged_at");
        }
        WorkItem.State state = merged != null
                ? WorkItem.State.MERGED
                : "closed".equals(text(node, "state")) ? WorkItem.State.CLOSED : WorkItem.State.OPEN;
        List<String> labels = new ArrayList<>();
        for (JsonNode label : node.path("labels")) {
            labels.add(label.path("name").asText());
        }
        String author = node.path("user").path("login").asText("");
        return new WorkItem(
                pullRequest ? WorkItem.Kind.PULL_REQUEST : WorkItem.Kind.ISSUE,
                repo,
                node.path("number").asInt(),
                node.path("title").asText(""),
                author.isEmpty() ? "ghost" : author,
                state,
                pullRequest && node.path("draft").asBoolean(false),
                node.hasNonNull("head")
                        ? Optional.of(node.path("head").path("ref").asText())
                        : Optional.empty(),
                labels,
                Instant.parse(node.path("updated_at").asText("1970-01-01T00:00:00Z")),
                node.path("html_url").asText(""));
    }

    /** Owner and name from the repository address of a search result. */
    private static Optional<RepoRef> repositoryOf(JsonNode node) {
        String address = node.path("repository_url").asText("");
        int at = address.indexOf("/repos/");
        return at < 0 ? Optional.empty() : RepoRef.parse(address.substring(at + "/repos/".length()));
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
