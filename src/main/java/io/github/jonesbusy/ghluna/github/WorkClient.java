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
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Read-only lists of pull requests and issues: one repository at a time, or the signed-in user's own work. Each list is
 * one REST request. The GitHub client library refetches every pull request to read its draft flag, so the JSON is read
 * directly.
 *
 * <p>Every list is saved by {@link ListCache}. A saved list is reported first, then GitHub's answer replaces it. The
 * pull request and issue lists send the saved ETag, so an unchanged list costs no rate limit. The search has no ETag,
 * so each dashboard load asks again, and the saved copy only shows while GitHub cannot answer.
 */
@Singleton
public class WorkClient {

    /** Items per list. The lists are the first page of GitHub's order, not a full export. */
    public static final int LIMIT = 30;

    /**
     * How long a dashboard search is reused without asking GitHub. Search has no ETag and a quota of 30 requests a
     * minute, so a quick reopen would spend it again. The user's refresh key always asks.
     */
    public static final Duration SEARCH_WINDOW = Duration.ofMinutes(5);

    /** The dashboard's three lists, as GitHub search terms. */
    public enum Query {
        MINE("is:open is:pr author:@me"),
        REVIEW("is:open is:pr review-requested:@me"),
        ASSIGNED("is:open assignee:@me");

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

    /**
     * One report of a list. {@code savedAt} is set when the items come from a saved copy. {@code failure} is set when
     * GitHub could not answer, and then the items are that saved copy. A saved copy with no failure is shown while
     * GitHub is asked, or alone when a recent search is reused.
     */
    public record Listed(List<WorkItem> items, Optional<Instant> savedAt, Optional<String> failure) {

        public Listed {
            items = List.copyOf(items);
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final Supplier<Optional<Token>> tokens;
    private final String endpoint;
    private final HttpClient http;
    private final ListCache cache;

    @Inject
    public WorkClient(TokenSource tokens, ListCache cache) {
        this(tokens::find, GitHubViewerClient.DEFAULT_ENDPOINT, cache);
    }

    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache) {
        this.tokens = tokens;
        this.endpoint = endpoint;
        this.cache = cache;
        this.http =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
    }

    /** Blocking: call it off the UI thread. Newest first. Reports a saved copy first, when there is one. */
    public void pullRequests(RepoRef repo, Consumer<Listed> reporter) throws IOException {
        pullRequests(repo, false, reporter);
    }

    /**
     * Blocking. With {@code closed}, closed and merged pull requests are listed too, the most recently updated first.
     * Each listing is saved on its own, since its address differs.
     */
    public void pullRequests(RepoRef repo, boolean closed, Consumer<Listed> reporter) throws IOException {
        list(
                "/repos/" + repo.fullName() + "/pulls?state=" + (closed ? "all" : "open")
                        + "&sort=updated&direction=desc&per_page=" + LIMIT,
                Optional.of(repo),
                Listing.PULLS,
                Duration.ZERO,
                true,
                reporter);
    }

    /** Blocking. Pull requests are left out: GitHub's issue listing includes them. */
    public void issues(RepoRef repo, Consumer<Listed> reporter) throws IOException {
        list(
                "/repos/" + repo.fullName() + "/issues?state=open&sort=updated&direction=desc&per_page=" + LIMIT,
                Optional.of(repo),
                Listing.ISSUES,
                Duration.ZERO,
                true,
                reporter);
    }

    /**
     * Blocking. Searches every repository the token can see. A search read within {@link #SEARCH_WINDOW} is reused
     * unless {@code refresh} is set. A refresh does not report the saved copy first: the screen keeps what it shows until
     * GitHub answers, so a pull request changed since the save does not reappear.
     */
    public void search(Query query, boolean refresh, Consumer<Listed> reporter) throws IOException {
        list(
                "/search/issues?q="
                        + URLEncoder.encode(query.terms(), StandardCharsets.UTF_8)
                        + "&sort=updated&order=desc&per_page="
                        + LIMIT,
                Optional.empty(),
                Listing.SEARCH,
                refresh ? Duration.ZERO : SEARCH_WINDOW,
                !refresh,
                reporter);
    }

    /**
     * {@code reuseFor} is how long a saved answer is returned without asking GitHub: zero means always ask. {@code
     * showSaved} says whether the saved copy is reported before GitHub's answer.
     */
    private void list(
            String path,
            Optional<RepoRef> repo,
            Listing listing,
            Duration reuseFor,
            boolean showSaved,
            Consumer<Listed> reporter)
            throws IOException {
        Token token = tokens.get().orElseThrow(SignInRequired::new);
        Optional<ListCache.Entry> saved = cache.read(token, path);
        if (showSaved) {
            saved.ifPresent(entry -> reporter.accept(new Listed(
                    itemsOf(entry.body(), repo, listing), Optional.of(entry.confirmedAt()), Optional.empty())));
        }
        if (saved.isPresent() && isRecent(saved.get().confirmedAt(), reuseFor)) {
            return;
        }
        JsonNode body;
        try {
            body = fetch(token, path, saved);
        } catch (IOException failure) {
            if (saved.isEmpty()) {
                throw failure;
            }
            reporter.accept(new Listed(
                    itemsOf(saved.get().body(), repo, listing),
                    Optional.of(saved.get().confirmedAt()),
                    Optional.of(messageOf(failure))));
            return;
        }
        reporter.accept(new Listed(itemsOf(body, repo, listing), Optional.empty(), Optional.empty()));
    }

    /**
     * Asks GitHub, sending the saved ETag. A 304 answer reuses the saved body and records the confirmation. Every 200
     * answer replaces the saved copy.
     */
    private JsonNode fetch(Token token, String path, Optional<ListCache.Entry> saved) throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(endpoint + path))
                .timeout(Duration.ofSeconds(30))
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token.value())
                .header("X-GitHub-Api-Version", "2022-11-28")
                .GET();
        saved.flatMap(ListCache.Entry::etag).ifPresent(etag -> request.header("If-None-Match", etag));
        HttpResponse<String> response;
        try {
            response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", e);
        }
        Instant now = Instant.now();
        if (response.statusCode() == 304 && saved.isPresent()) {
            ListCache.Entry entry = saved.get();
            cache.write(token, path, new ListCache.Entry(entry.etag(), now, entry.body()));
            return entry.body();
        }
        return switch (response.statusCode()) {
            case 200 -> {
                JsonNode body = JSON.readTree(response.body());
                cache.write(token, path, new ListCache.Entry(response.headers().firstValue("ETag"), now, body));
                yield body;
            }
            case 401 ->
                throw new ViewerClient.RejectedTokenException("GitHub rejected the token from " + token.source());
            default ->
                throw new IOException("GitHub answered HTTP " + response.statusCode() + " for " + path.split("\\?")[0]);
        };
    }

    private static boolean isRecent(Instant confirmedAt, Duration reuseFor) {
        return reuseFor.isPositive()
                && Duration.between(confirmedAt, Instant.now()).compareTo(reuseFor) < 0;
    }

    private static String messageOf(IOException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    /** Which endpoint a list came from: only search results say what each item is. */
    private enum Listing {
        PULLS,
        ISSUES,
        SEARCH
    }

    /** The items of one answer. A search answer keeps them under {@code items}. */
    private static List<WorkItem> itemsOf(JsonNode body, Optional<RepoRef> repo, Listing listing) {
        return items(listing == Listing.SEARCH ? body.path("items") : body, repo, listing);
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
