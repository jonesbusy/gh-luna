package io.github.jonesbusy.ghluna.github;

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
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Read-only lists of pull requests and issues: one repository at a time, or the signed-in user's own work. A
 * repository's list is read page by page, up to {@link #MAX_PAGES}; a dashboard search is one request. The GitHub client
 * library refetches every pull request to read its draft flag, so the JSON is read directly.
 *
 * <p>Every page is saved by {@link ListCache}. A saved list is reported first, then GitHub's answer replaces it. The
 * pull request and issue lists send each page's saved ETag, so an unchanged list costs no rate limit. The search has no
 * ETag, so each dashboard load asks again, and the saved copy only shows while GitHub cannot answer.
 */
@Singleton
public class WorkClient {

    /** Items per dashboard search: the first page of GitHub's order, not a full export. */
    public static final int LIMIT = 30;

    /** Items per page of a repository's list, the most GitHub gives. */
    static final int PER_PAGE = 100;

    /** Pages read of a repository's list: past this, the list says GitHub has more. */
    static final int MAX_PAGES = 10;

    /**
     * How long a dashboard search is reused without asking GitHub. Search has no ETag and a quota of 30 requests a
     * minute, so a quick reopen would spend it again. The user's refresh key always asks.
     */
    public static final Duration SEARCH_WINDOW = Duration.ofMinutes(5);

    /**
     * The dashboard's lists, as GitHub search terms. GitHub stops listing a pull request as a review request once it is
     * reviewed, so {@code REVIEWED} keeps it in sight while it waits for its author or its checks.
     */
    public enum Query {
        MINE("is:open is:pr author:@me"),
        REVIEW("is:open is:pr review-requested:@me"),
        ASSIGNED("is:open assignee:@me"),
        REVIEWED("is:open is:pr reviewed-by:@me -author:@me -review-requested:@me");

        private final String terms;

        Query(String terms) {
            this.terms = terms;
        }

        public String terms() {
            return terms;
        }
    }

    /**
     * One report of a list. {@code savedAt} is set when the items come from a saved copy. {@code failure} is set when
     * GitHub could not answer, and then the items are that saved copy. A saved copy with no failure is shown while
     * GitHub is asked, or alone when a recent search is reused. {@code more} says GitHub has items the list leaves out.
     */
    public record Listed(List<WorkItem> items, Optional<Instant> savedAt, Optional<String> failure, boolean more) {

        public Listed {
            items = List.copyOf(items);
        }
    }

    private final GitHubHttp http;
    private final ListCache cache;

    @Inject
    public WorkClient(TokenSource tokens, ListCache cache) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.cache = cache;
    }

    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.cache = cache;
    }

    /**
     * Blocking: call it off the UI thread. Reports a saved copy first, when there is one and {@code showSaved} asks for
     * it: after a change, the copy saved before it would show the old state. With {@code closed}, closed and merged pull
     * requests are listed too, the most recently updated first.
     * Each listing is saved on its own, since its address differs.
     */
    public void pullRequests(RepoRef repo, boolean closed, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        pages(
                "/repos/" + repo.fullName() + "/pulls?state=" + (closed ? "all" : "open")
                        + "&sort=updated&direction=desc&per_page=" + PER_PAGE,
                repo,
                Listing.PULLS,
                showSaved,
                reporter);
    }

    /**
     * Blocking. Pull requests are left out: GitHub's issue listing includes them. The open pinned issues come first, as
     * on GitHub, even when they are not among the most recently updated. The REST listing does not say which issues
     * are pinned, so one GraphQL request asks alongside the list. When it fails, the saved pinned issues are used,
     * except without {@code showSaved}: after a change, a saved one may have been closed since. With {@code closed},
     * closed issues are listed too, the most recently updated first. {@code showSaved} is as for the pull requests.
     */
    public void issues(RepoRef repo, boolean closed, boolean showSaved, Consumer<Listed> reporter) throws IOException {
        Token token = http.token();
        String pinnedKey = "/graphql#pinnedIssues/" + repo.fullName();
        List<WorkItem> saved = showSaved
                ? cache.read(token, pinnedKey)
                        .map(entry -> pinnedOf(entry.body(), repo))
                        .orElse(List.of())
                : List.of();
        AtomicReference<Listed> last = new AtomicReference<>();
        Optional<List<WorkItem>> fresh;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // Asked alongside the list, which it only reorders
            Future<List<WorkItem>> pinned = pool.submit(() -> fetchPinned(token, repo, pinnedKey));
            try {
                pages(
                        "/repos/" + repo.fullName() + "/issues?state=" + (closed ? "all" : "open")
                                + "&sort=updated&direction=desc&per_page=" + PER_PAGE,
                        repo,
                        Listing.ISSUES,
                        showSaved,
                        listed -> {
                            last.set(listed);
                            // After a change the list waits for the pinned issues: shown without them, the pinned
                            // rows would drop down the list, then jump back to the top
                            if (showSaved) {
                                reporter.accept(pinnedFirst(listed, saved));
                            }
                        });
            } catch (IOException | RuntimeException failure) {
                pinned.cancel(true);
                throw failure;
            }
            fresh = joined(pinned);
        }
        if (last.get() == null) {
            return;
        }
        if (!showSaved) {
            reporter.accept(pinnedFirst(last.get(), fresh.orElse(List.of())));
        } else if (fresh.isPresent() && !fresh.get().equals(saved)) {
            // Without an answer the list is already shown; the pinned issues are an addition, so the saved ones stay
            reporter.accept(pinnedFirst(last.get(), fresh.get()));
        }
    }

    /** The pinned issues GitHub gave, or nothing when it could not answer. */
    private static Optional<List<WorkItem>> joined(Future<List<WorkItem>> pinned) {
        try {
            return Optional.of(pinned.get());
        } catch (ExecutionException failure) {
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** The open pinned issues of a repository, in GitHub's order. Saved under {@code key} for the next open. */
    private List<WorkItem> fetchPinned(Token token, RepoRef repo, String key) throws IOException {
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        ObjectNode request = GitHubHttp.JSON.createObjectNode();
        request.put("query", PINNED_QUERY);
        request.set("variables", variables);
        Instant asked = Instant.now();
        GitHubHttp.Response response =
                http.exchange(token, "POST", "/graphql", Optional.of(request), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            throw GitHubHttp.listFailure(response, "/graphql");
        }
        JsonNode body = response.json();
        if (body.path("errors").isArray() && !body.path("errors").isEmpty()) {
            throw new IOException(body.path("errors").get(0).path("message").asText("GitHub refused the query"));
        }
        cache.write(token, key, new ListCache.Entry(Optional.empty(), asked, body));
        return pinnedOf(body, repo);
    }

    private static final String PINNED_QUERY = """
            query($owner: String!, $name: String!) {
              repository(owner: $owner, name: $name) {
                pinnedIssues(first: 3) {
                  nodes {
                    issue {
                      number title state updatedAt url
                      author { login }
                      parent { number repository { nameWithOwner } }
                      subIssuesSummary { total completed }
                      assignees(first: 20) { nodes { login } }
                      labels(first: 20) { nodes { name color } }
                    }
                  }
                }
              }
            }""";

    /** The open issues of a pinned-issues answer. A broken one is left out. */
    private static List<WorkItem> pinnedOf(JsonNode body, RepoRef repo) {
        List<WorkItem> items = new ArrayList<>();
        for (JsonNode pin :
                body.path("data").path("repository").path("pinnedIssues").path("nodes")) {
            JsonNode issue = pin.path("issue");
            if (!"OPEN".equals(issue.path("state").asText())
                    || !issue.path("number").canConvertToInt()) {
                continue;
            }
            JsonNode labelNodes = issue.path("labels").path("nodes");
            List<String> labels = Json.names(labelNodes);
            String login = issue.path("author").path("login").asText("");
            items.add(new WorkItem(
                    WorkItem.Kind.ISSUE,
                    repo,
                    issue.path("number").asInt(),
                    issue.path("title").asText(""),
                    login.isEmpty() ? "ghost" : login,
                    WorkItem.State.OPEN,
                    false,
                    Optional.empty(),
                    labels,
                    Json.instant(issue, "updatedAt"),
                    issue.path("url").asText(""),
                    PullClient.colors(labelNodes),
                    true,
                    new Family(
                            parentOf(
                                    issue.path("parent")
                                            .path("repository")
                                            .path("nameWithOwner")
                                            .asText(""),
                                    issue.path("parent").path("number").asInt(0)),
                            issue.path("subIssuesSummary").path("total").asInt(0),
                            issue.path("subIssuesSummary").path("completed").asInt(0)),
                    PullClient.logins(issue.path("assignees").path("nodes"))));
        }
        return items;
    }

    /** The pinned issues first, then the rest of the list without them. */
    private static Listed pinnedFirst(Listed listed, List<WorkItem> pinned) {
        if (pinned.isEmpty()) {
            return listed;
        }
        List<Integer> numbers = pinned.stream().map(WorkItem::number).toList();
        List<WorkItem> items = new ArrayList<>(pinned);
        listed.items().stream().filter(item -> !numbers.contains(item.number())).forEach(items::add);
        return new Listed(items, listed.savedAt(), listed.failure(), listed.more());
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
     * Blocking. Every page of a repository's list, from {@code path} on, until a page is not full or {@link #MAX_PAGES}
     * are read. Each page is saved and asked with its own ETag. The list is reported once all its pages are in: a saved
     * copy first when {@code showSaved} asks for it, then GitHub's answer. An item that moved between pages while they
     * were read is listed once. When a page fails, the saved copy is shown with the reason, or the failure is thrown when
     * there is none.
     */
    private void pages(String path, RepoRef repo, Listing listing, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        Token token = http.token();
        List<ListCache.Entry> saved = new ArrayList<>();
        for (int page = 1; page <= MAX_PAGES; page++) {
            Optional<ListCache.Entry> entry = cache.read(token, pagePath(path, page));
            if (entry.isEmpty()) {
                break;
            }
            saved.add(entry.get());
            if (entry.get().body().size() < PER_PAGE) {
                break;
            }
        }
        if (showSaved && !saved.isEmpty()) {
            reporter.accept(savedListed(saved, repo, listing, Optional.empty()));
        }
        List<JsonNode> bodies = new ArrayList<>();
        try {
            for (int page = 1; page <= MAX_PAGES; page++) {
                Optional<ListCache.Entry> entry =
                        page <= saved.size() ? Optional.of(saved.get(page - 1)) : Optional.empty();
                JsonNode body = fetch(token, pagePath(path, page), entry);
                bodies.add(body);
                if (body.size() < PER_PAGE) {
                    break;
                }
            }
        } catch (IOException failure) {
            if (saved.isEmpty()) {
                throw failure;
            }
            reporter.accept(savedListed(saved, repo, listing, Optional.of(messageOf(failure))));
            return;
        }
        reporter.accept(
                new Listed(pagedItems(bodies, repo, listing), Optional.empty(), Optional.empty(), full(bodies)));
    }

    /** The address of one page: the first is {@code path} itself, so its saved copy keeps its name. */
    private static String pagePath(String path, int page) {
        return page == 1 ? path : path + "&page=" + page;
    }

    /** A saved list, as old as its oldest page. */
    private static Listed savedListed(
            List<ListCache.Entry> saved, RepoRef repo, Listing listing, Optional<String> failure) {
        List<JsonNode> bodies = saved.stream().map(ListCache.Entry::body).toList();
        Instant oldest = saved.stream()
                .map(ListCache.Entry::confirmedAt)
                .min(Instant::compareTo)
                .orElseThrow();
        return new Listed(pagedItems(bodies, repo, listing), Optional.of(oldest), failure, full(bodies));
    }

    /** True when every page allowed was read and the last was full: GitHub has more. */
    private static boolean full(List<JsonNode> bodies) {
        return bodies.size() == MAX_PAGES && bodies.getLast().size() >= PER_PAGE;
    }

    /** The items of every page, each once: an item updated while the pages were read can show on two of them. */
    private static List<WorkItem> pagedItems(List<JsonNode> bodies, RepoRef repo, Listing listing) {
        List<WorkItem> items = new ArrayList<>();
        Set<Integer> seen = new HashSet<>();
        for (JsonNode body : bodies) {
            for (WorkItem item : items(body, Optional.of(repo), listing)) {
                if (seen.add(item.number())) {
                    items.add(item);
                }
            }
        }
        return items;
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
        Token token = http.token();
        Optional<ListCache.Entry> saved = cache.read(token, path);
        if (showSaved) {
            saved.ifPresent(entry -> reporter.accept(new Listed(
                    itemsOf(entry.body(), repo, listing),
                    Optional.of(entry.confirmedAt()),
                    Optional.empty(),
                    more(entry.body()))));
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
                    Optional.of(messageOf(failure)),
                    more(saved.get().body())));
            return;
        }
        reporter.accept(new Listed(itemsOf(body, repo, listing), Optional.empty(), Optional.empty(), more(body)));
    }

    /** True when a search found more than its page holds. */
    private static boolean more(JsonNode search) {
        return search.path("total_count").asInt(0) > search.path("items").size();
    }

    /**
     * Asks GitHub, sending the saved ETag. A 304 answer reuses the saved body and records the confirmation. Every 200
     * answer replaces the saved copy, unless a read started later saved its answer first.
     */
    private JsonNode fetch(Token token, String path, Optional<ListCache.Entry> saved) throws IOException {
        Map<String, String> headers = saved.flatMap(ListCache.Entry::etag)
                .map(etag -> Map.of("If-None-Match", etag))
                .orElse(Map.of());
        // Stamped before asking, so the cache can tell which of two overlapping reads is the newer
        Instant now = Instant.now();
        GitHubHttp.Response response = http.exchange(token, "GET", path, Optional.empty(), headers, GitHubHttp.TIMEOUT);
        if (response.status() == 304 && saved.isPresent()) {
            ListCache.Entry entry = saved.get();
            cache.write(token, path, new ListCache.Entry(entry.etag(), now, entry.body()));
            return entry.body();
        }
        if (response.status() != 200) {
            // GitHub's message says why, such as a search rate limit
            throw GitHubHttp.listFailure(response, path);
        }
        JsonNode body = response.json();
        cache.write(token, path, new ListCache.Entry(response.etag(), now, body));
        return body;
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
                try {
                    items.add(item(node, owner.get(), pullRequest));
                } catch (RuntimeException broken) {
                    // Left out, as the comment above says: one odd item must not hide the list
                }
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
        List<String> labels = Json.names(node.path("labels"));
        return new WorkItem(
                pullRequest ? WorkItem.Kind.PULL_REQUEST : WorkItem.Kind.ISSUE,
                repo,
                node.path("number").asInt(),
                node.path("title").asText(""),
                PullClient.author(node),
                state,
                pullRequest && node.path("draft").asBoolean(false),
                node.hasNonNull("head")
                        ? Optional.of(node.path("head").path("ref").asText())
                        : Optional.empty(),
                labels,
                Json.instant(node, "updated_at"),
                node.path("html_url").asText(""),
                PullClient.colors(node.path("labels")),
                false,
                pullRequest ? Family.NONE : family(node),
                PullClient.logins(node.path("assignees")));
    }

    /**
     * The parent from {@code parent_issue_url}, the counts of {@code sub_issues_summary}, and the open blockers and the
     * issues blocked from {@code issue_dependencies_summary}, as the REST API has them.
     */
    private static Family family(JsonNode node) {
        Optional<Family.Parent> parent = Optional.empty();
        String address = node.path("parent_issue_url").asText("");
        int repos = address.indexOf("/repos/");
        int issues = address.lastIndexOf("/issues/");
        if (repos >= 0 && issues > repos) {
            try {
                parent = parentOf(
                        address.substring(repos + "/repos/".length(), issues),
                        Integer.parseInt(address.substring(issues + "/issues/".length())));
            } catch (NumberFormatException broken) {
                // A parent GitHub names oddly is left out; the item still shows
            }
        }
        JsonNode summary = node.path("sub_issues_summary");
        JsonNode dependencies = node.path("issue_dependencies_summary");
        return new Family(
                parent,
                summary.path("total").asInt(0),
                summary.path("completed").asInt(0),
                dependencies.path("blocked_by").asInt(0),
                dependencies.path("total_blocking").asInt(0));
    }

    private static Optional<Family.Parent> parentOf(String fullName, int number) {
        return number > 0 ? RepoRef.parse(fullName).map(repo -> new Family.Parent(repo, number)) : Optional.empty();
    }

    /** Owner and name from the repository address of a search result. */
    private static Optional<RepoRef> repositoryOf(JsonNode node) {
        String address = node.path("repository_url").asText("");
        int at = address.indexOf("/repos/");
        return at < 0 ? Optional.empty() : RepoRef.parse(address.substring(at + "/repos/".length()));
    }

    /** The field's text, or null when it is missing or null: a merge time is either there or not. */
    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }
}
