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
import java.util.OptionalInt;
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
 * repository's list is read page by page: {@link #FIRST_PAGES} when it opens, reported as they arrive, then {@link
 * #MORE_PAGES} more each time the user nears its end, up to {@link #LAST_PAGE}. A dashboard search is one request. The
 * GitHub client library refetches every pull request to read its draft flag, so the JSON is read directly.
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

    /**
     * Pages read when a list opens. The first is shown at once, the others are added as they arrive, so a large list is
     * on screen as fast as a small one.
     */
    public static final int FIRST_PAGES = 10;

    /** Pages read each time the cursor nears the end of a list GitHub has more of. */
    public static final int MORE_PAGES = 5;

    /**
     * The last page GitHub lists by number: past it, a large list answers 422 and asks for cursors, which must be read
     * one after the other. A list goes no further, and GitHub's own search finds what is older.
     */
    public static final int LAST_PAGE = 99;

    /** Pages asked side by side: enough to read a large list quickly, few enough to stay clear of abuse limits. */
    static final int PARALLEL = 4;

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
     * GitHub could not answer, and then the items are that saved copy, or the pages read before the failure when
     * {@code savedAt} is empty. A saved copy with no failure is shown while GitHub is asked, or alone when a recent
     * search is reused. {@code more} says GitHub has items the list leaves out.
     *
     * @param pages the pages of GitHub's list the items come from: the next read starts after them
     * @param reading whether more reports of the same read follow: the list grows as its pages arrive
     * @param total how many items GitHub counts in the whole list, when it said
     */
    public record Listed(
            List<WorkItem> items,
            Optional<Instant> savedAt,
            Optional<String> failure,
            boolean more,
            int pages,
            boolean reading,
            OptionalInt total) {

        public Listed {
            items = List.copyOf(items);
        }

        public Listed(List<WorkItem> items, Optional<Instant> savedAt, Optional<String> failure, boolean more) {
            this(items, savedAt, failure, more, 1, false, OptionalInt.empty());
        }

        Listed withTotal(OptionalInt value) {
            return new Listed(items, savedAt, failure, more, pages, reading, value);
        }

        Listed withItems(List<WorkItem> value) {
            return new Listed(value, savedAt, failure, more, pages, reading, total);
        }
    }

    private final GitHubHttp http;
    private final ListCache cache;
    private final int perPage;

    @Inject
    public WorkClient(TokenSource tokens, ListCache cache) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.cache = cache;
        this.perPage = PER_PAGE;
    }

    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache) {
        this(tokens, endpoint, cache, PER_PAGE);
    }

    /** With small pages, so a test reads many of them. */
    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache, int perPage) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.cache = cache;
        this.perPage = perPage;
    }

    /**
     * Blocking: call it off the UI thread. Reports a saved copy first, when there is one and {@code showSaved} asks for
     * it: after a change, the copy saved before it would show the old state. With {@code closed}, closed and merged pull
     * requests are listed too, the most recently updated first. Each listing is saved on its own, since its address
     * differs. {@code pages} is how many pages to read: {@link #FIRST_PAGES} on a first open, as many as the list holds
     * on a refresh. GitHub's count of the whole list is asked alongside.
     */
    public void pullRequests(RepoRef repo, boolean closed, int pages, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        withFacts(
                listPath(repo, Listing.PULLS, closed),
                repo,
                Listing.PULLS,
                closed,
                pages,
                showSaved,
                "/graphql#pullCount/" + repo.fullName(),
                PULL_COUNT_QUERY,
                reporter);
    }

    public void pullRequests(RepoRef repo, boolean closed, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        pullRequests(repo, closed, FIRST_PAGES, showSaved, reporter);
    }

    /**
     * Blocking. Pull requests are left out: GitHub's issue listing includes them. The open pinned issues come first, as
     * on GitHub, even when they are not among the most recently updated. The REST listing does not say which issues
     * are pinned, nor how many issues there are without the pull requests, so one GraphQL request asks both alongside
     * the list. When it fails, the saved answer is used, except without {@code showSaved}: after a change, a saved
     * pinned issue may have been closed since. With {@code closed}, closed issues are listed too, the most recently
     * updated first. {@code pages} and {@code showSaved} are as for the pull requests.
     */
    public void issues(RepoRef repo, boolean closed, int pages, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        withFacts(
                listPath(repo, Listing.ISSUES, closed),
                repo,
                Listing.ISSUES,
                closed,
                pages,
                showSaved,
                "/graphql#pinnedIssues/" + repo.fullName(),
                PINNED_QUERY,
                reporter);
    }

    public void issues(RepoRef repo, boolean closed, boolean showSaved, Consumer<Listed> reporter) throws IOException {
        issues(repo, closed, FIRST_PAGES, showSaved, reporter);
    }

    /**
     * Blocking. The {@link #MORE_PAGES} pages of a list after the {@code after} first, read side by side, for a list the
     * user scrolled to the end of. Reports only the items of those pages, without the pull requests in an issue list.
     * Each page is saved, so the next open shows it at once. A list goes no further than {@link #LAST_PAGE}.
     */
    public Listed morePages(RepoRef repo, boolean pullRequests, boolean closed, int after) throws IOException {
        Listing listing = pullRequests ? Listing.PULLS : Listing.ISSUES;
        String path = listPath(repo, listing, closed);
        Token token = http.token();
        int from = after + 1;
        int to = Math.min(LAST_PAGE, after + MORE_PAGES);
        if (from > to) {
            return new Listed(List.of(), Optional.empty(), Optional.empty(), true, after, false, OptionalInt.empty());
        }
        List<JsonNode> read = batch(token, path, from, to, List.of());
        List<JsonNode> bodies = new ArrayList<>();
        for (JsonNode body : read) {
            bodies.add(body);
            if (body.size() < perPage) {
                break;
            }
        }
        return new Listed(
                pagedItems(bodies, repo, listing),
                Optional.empty(),
                Optional.empty(),
                full(bodies),
                after + bodies.size(),
                false,
                OptionalInt.empty());
    }

    private String listPath(RepoRef repo, Listing listing, boolean closed) {
        return "/repos/" + repo.fullName() + (listing == Listing.PULLS ? "/pulls" : "/issues") + "?state="
                + (closed ? "all" : "open") + "&sort=updated&direction=desc&per_page=" + perPage;
    }

    /**
     * A list with GitHub's facts about it: the pinned issues first, and the count of the whole list. The facts are asked
     * alongside the pages and saved under {@code factsKey}. Without {@code showSaved}, after a change, the list waits for
     * them: shown without them, the pinned rows would drop down the list, then jump back to the top.
     */
    private void withFacts(
            String path,
            RepoRef repo,
            Listing listing,
            boolean closed,
            int pages,
            boolean showSaved,
            String factsKey,
            String factsQuery,
            Consumer<Listed> reporter)
            throws IOException {
        Token token = http.token();
        Facts saved = showSaved
                ? cache.read(token, factsKey)
                        .map(entry -> Facts.of(entry.body(), repo, listing, closed))
                        .orElse(Facts.NONE)
                : Facts.NONE;
        AtomicReference<Listed> last = new AtomicReference<>();
        // The facts the last report carried: GitHub's own once they are in
        AtomicReference<Facts> shown = new AtomicReference<>(saved);
        Optional<Facts> fresh;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // Asked alongside the list, which it only reorders and counts
            Future<Facts> facts = pool.submit(() -> fetchFacts(token, repo, listing, closed, factsKey, factsQuery));
            try {
                pages(path, repo, listing, pages, showSaved, listed -> {
                    last.set(listed);
                    if (showSaved) {
                        // The count GitHub just gave, once it is in: a saved one may be days old
                        Facts known = facts.isDone() ? joined(facts).orElse(saved) : saved;
                        shown.set(known);
                        reporter.accept(known.applied(listed));
                    }
                });
            } catch (IOException | RuntimeException failure) {
                facts.cancel(true);
                throw failure;
            }
            fresh = joined(facts);
        }
        if (last.get() == null) {
            return;
        }
        if (!showSaved) {
            reporter.accept(fresh.orElse(Facts.NONE).applied(last.get()));
        } else if (fresh.isPresent() && !fresh.get().equals(shown.get())) {
            // Without an answer the list is already shown; the facts are an addition, so the saved ones stay
            reporter.accept(fresh.get().applied(last.get()));
        }
    }

    /** The facts GitHub gave, or nothing when it could not answer. */
    private static Optional<Facts> joined(Future<Facts> facts) {
        try {
            return Optional.of(facts.get());
        } catch (ExecutionException failure) {
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    /** GitHub's facts about a list, saved under {@code key} for the next open. */
    private Facts fetchFacts(Token token, RepoRef repo, Listing listing, boolean closed, String key, String query)
            throws IOException {
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        ObjectNode request = GitHubHttp.JSON.createObjectNode();
        request.put("query", query);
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
        return Facts.of(body, repo, listing, closed);
    }

    /**
     * What GraphQL says about a list that its REST listing does not: the open pinned issues, in GitHub's order, and the
     * count of the whole list, which for issues leaves out the pull requests the REST listing mixes in.
     */
    private record Facts(List<WorkItem> pinned, OptionalInt total) {

        static final Facts NONE = new Facts(List.of(), OptionalInt.empty());

        static Facts of(JsonNode body, RepoRef repo, Listing listing, boolean closed) {
            JsonNode count = body.path("data").path("repository").path(closed ? "every" : "open");
            return new Facts(
                    listing == Listing.ISSUES ? pinnedOf(body, repo) : List.of(),
                    count.path("totalCount").canConvertToInt()
                            ? OptionalInt.of(count.path("totalCount").asInt())
                            : OptionalInt.empty());
        }

        /** The pinned issues first, then the rest of the list without them, with the count when GitHub gave it. */
        Listed applied(Listed listed) {
            Listed counted = total.isPresent() ? listed.withTotal(total) : listed;
            if (pinned.isEmpty()) {
                return counted;
            }
            List<Integer> numbers = pinned.stream().map(WorkItem::number).toList();
            List<WorkItem> items = new ArrayList<>(pinned);
            listed.items().stream()
                    .filter(item -> !numbers.contains(item.number()))
                    .forEach(items::add);
            return counted.withItems(items);
        }
    }

    private static final String PINNED_QUERY = """
            query($owner: String!, $name: String!) {
              repository(owner: $owner, name: $name) {
                open: issues(states: OPEN) { totalCount }
                every: issues { totalCount }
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

    private static final String PULL_COUNT_QUERY = """
            query($owner: String!, $name: String!) {
              repository(owner: $owner, name: $name) {
                open: pullRequests(states: OPEN) { totalCount }
                every: pullRequests { totalCount }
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
     * Blocking. The first {@code pages} pages of a repository's list, until a page is not full. The first page is read
     * alone and reported at once; the next ones are read {@link #PARALLEL} at a time and each batch is reported as it
     * arrives, so the list grows on screen. Each page is saved and asked with its own ETag. With {@code showSaved}, the
     * saved copy is reported first, and until GitHub's pages replace it, its own later pages fill the end of the list:
     * the list on screen never shrinks while it is read. An item that moved between pages while they were read is
     * listed once. When a page fails, the saved copy is shown with the reason; with no saved copy, the pages already
     * read are, or the failure is thrown when there are none.
     */
    private void pages(
            String path, RepoRef repo, Listing listing, int pages, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        Token token = http.token();
        int wanted = Math.max(1, Math.min(pages, LAST_PAGE));
        List<ListCache.Entry> saved = new ArrayList<>();
        for (int page = 1; page <= wanted; page++) {
            Optional<ListCache.Entry> entry = cache.read(token, pagePath(path, page));
            if (entry.isEmpty()) {
                break;
            }
            saved.add(entry.get());
            if (entry.get().body().size() < perPage) {
                break;
            }
        }
        if (showSaved && !saved.isEmpty()) {
            reporter.accept(savedListed(saved, repo, listing, Optional.empty(), showSaved));
        }
        List<JsonNode> bodies = new ArrayList<>();
        try {
            AtomicReference<String> link = new AtomicReference<>();
            bodies.add(fetch(token, pagePath(path, 1), savedPage(saved, 1), link));
            int last = Math.min(wanted, lastPage(link.get()));
            while (bodies.size() < last && bodies.getLast().size() >= perPage) {
                if (showSaved) {
                    reporter.accept(growing(bodies, saved, repo, listing));
                }
                int from = bodies.size() + 1;
                for (JsonNode body : batch(token, path, from, Math.min(last, from + PARALLEL - 1), saved)) {
                    bodies.add(body);
                    if (body.size() < perPage) {
                        break;
                    }
                }
            }
        } catch (IOException failure) {
            if (!saved.isEmpty()) {
                reporter.accept(savedListed(saved, repo, listing, Optional.of(messageOf(failure)), false));
            } else if (!bodies.isEmpty()) {
                // What was read stays; the end of the list reads the rest again
                reporter.accept(new Listed(
                        pagedItems(bodies, repo, listing),
                        Optional.empty(),
                        Optional.of(messageOf(failure)),
                        true,
                        bodies.size(),
                        false,
                        OptionalInt.empty()));
            } else {
                throw failure;
            }
            return;
        }
        reporter.accept(new Listed(
                pagedItems(bodies, repo, listing),
                Optional.empty(),
                Optional.empty(),
                full(bodies),
                bodies.size(),
                false,
                OptionalInt.empty()));
    }

    /**
     * The pages read so far, then the saved pages after them: the list as it will be once read, so it does not shrink to
     * the first page and grow back.
     */
    private Listed growing(List<JsonNode> bodies, List<ListCache.Entry> saved, RepoRef repo, Listing listing) {
        List<JsonNode> shown = new ArrayList<>(bodies);
        saved.stream().skip(bodies.size()).map(ListCache.Entry::body).forEach(shown::add);
        return new Listed(
                pagedItems(shown, repo, listing),
                Optional.empty(),
                Optional.empty(),
                true,
                bodies.size(),
                true,
                OptionalInt.empty());
    }

    /**
     * Pages {@code from} to {@code to}, asked side by side, in their order, up to the first that is not full. When one
     * fails, the pages before it are returned; when the first fails, the failure is thrown.
     */
    private List<JsonNode> batch(Token token, String path, int from, int to, List<ListCache.Entry> saved)
            throws IOException {
        if (from == to) {
            return List.of(fetch(token, pagePath(path, from), savedPage(saved, from)));
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<JsonNode>> asked = new ArrayList<>();
            for (int page = from; page <= to; page++) {
                String next = pagePath(path, page);
                Optional<ListCache.Entry> entry = savedPage(saved, page);
                asked.add(pool.submit(() -> fetch(token, next, entry)));
            }
            List<JsonNode> bodies = new ArrayList<>();
            for (Future<JsonNode> page : asked) {
                JsonNode body;
                try {
                    body = answer(page);
                } catch (IOException | RuntimeException failure) {
                    if (bodies.isEmpty()) {
                        throw failure;
                    }
                    // The pages before it are kept; the next batch starts with the one that failed
                    asked.forEach(later -> later.cancel(true));
                    break;
                }
                bodies.add(body);
                if (body.size() < perPage) {
                    // The end of the list: the pages asked after it hold nothing, and a failure of one does not count
                    asked.forEach(later -> later.cancel(true));
                    break;
                }
            }
            return bodies;
        }
    }

    /** The saved copy of a page, or for a page past the saved ones, whatever the cache holds for it. */
    private static Optional<ListCache.Entry> savedPage(List<ListCache.Entry> saved, int page) {
        return page <= saved.size() ? Optional.of(saved.get(page - 1)) : Optional.empty();
    }

    /** A page read on another thread, with the exception a direct read throws. */
    private static JsonNode answer(Future<JsonNode> page) throws IOException {
        try {
            return page.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("The request to GitHub was interrupted", interrupted);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof IOException io) {
                throw io;
            }
            if (failure.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IOException(failure.getCause());
        }
    }

    /**
     * The last page of a list, as the {@code Link} header of its first page names it, so no page past the end is asked.
     * An unchanged first page (304, {@code null} here) has no header, and a large list names only its next page: both
     * are read until a page is not full. A first page with no link is the only one.
     */
    private static int lastPage(String link) {
        if (link == null || (!link.contains("rel=\"last\"") && GitHubHttp.hasNext(link))) {
            return LAST_PAGE;
        }
        return link.contains("rel=\"last\"") ? GitHubHttp.lastPage(link) : 1;
    }

    /** The address of one page: the first is {@code path} itself, so its saved copy keeps its name. */
    private static String pagePath(String path, int page) {
        return page == 1 ? path : path + "&page=" + page;
    }

    /** A saved list, as old as its oldest page. {@code reading} says GitHub is being asked for it again. */
    private Listed savedListed(
            List<ListCache.Entry> saved, RepoRef repo, Listing listing, Optional<String> failure, boolean reading) {
        List<JsonNode> bodies = saved.stream().map(ListCache.Entry::body).toList();
        Instant oldest = saved.stream()
                .map(ListCache.Entry::confirmedAt)
                .min(Instant::compareTo)
                .orElseThrow();
        return new Listed(
                pagedItems(bodies, repo, listing),
                Optional.of(oldest),
                failure,
                full(bodies),
                bodies.size(),
                reading,
                OptionalInt.empty());
    }

    /** True when the last page read was full: GitHub has more after it. */
    private boolean full(List<JsonNode> bodies) {
        return !bodies.isEmpty() && bodies.getLast().size() >= perPage;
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
        return fetch(token, path, saved, new AtomicReference<>());
    }

    /** As {@link #fetch(Token, String, Optional)}, and sets {@code link} to the {@code Link} header of a 200 answer. */
    private JsonNode fetch(Token token, String path, Optional<ListCache.Entry> saved, AtomicReference<String> link)
            throws IOException {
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
        link.set(response.link().orElse(""));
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
