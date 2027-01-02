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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
 * #MORE_PAGES} more each time the user nears its end, up to {@link #LAST_PAGE}. A dashboard search is one request. Each
 * entry is read from the list's own JSON, draft flag included: no pull request is read again on its own.
 *
 * <p>Every page is saved by {@link ListCache}. A saved list is reported first, then GitHub's answer replaces it. The
 * pull request and issue lists send each page's saved ETag, so an unchanged list costs no rate limit. The search has no
 * ETag, so each dashboard load asks again, and the saved copy only shows while GitHub cannot answer.
 *
 * <p>Neither REST list says where a pull request's review and its checks stand, so both are asked of GraphQL for the
 * open pull requests once their list is in, in the same query, {@link #REVIEWS_PER_QUERY} to a query. The last answers
 * are kept for the client's life and put on every report, so a refresh never drops them while GitHub is asked again.
 * They are saved beside their list too, so the next launch shows them with the saved rows. Below, the decisions are
 * both: the review decision and the checks.
 */
@Singleton
public class WorkClient {

    /** Items per dashboard search: the first page of GitHub's order, not a full export. */
    public static final int LIMIT = 30;

    /** Items per page of a search of one repository's list, the most GitHub gives. */
    public static final int FOUND = 100;

    /** The last page of a search GitHub gives: it finds no more than 1000 items. */
    public static final int LAST_FOUND_PAGE = 10;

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

    /**
     * How long a dashboard search is reused without asking GitHub. Search has no ETag and a quota of 30 requests a
     * minute, so a quick reopen would spend it again. The user's refresh key always asks.
     */
    public static final Duration SEARCH_WINDOW = Duration.ofMinutes(5);

    /** Pull requests whose review decision and checks one GraphQL query asks, each an alias of one query. */
    static final int REVIEWS_PER_QUERY = 100;

    /** The last review decision and checks read of each pull request, on the lists until GitHub gives newer ones. */
    private final Map<Key, Decided> reviews = new ConcurrentHashMap<>();

    /**
     * A review decision, the checks of the head commit, and when both were asked: of two overlapping reads, the one
     * asked last is kept. {@code checks} is empty only in a decision an earlier version saved without them.
     */
    private record Decided(
            ReviewDecision decision, Optional<CheckRollup> checks, Optional<StackPlace> stack, Instant askedAt) {

        /**
         * The item with the decision, the checks and, when the list did not give one, the place in a stack: a search
         * result has no stack field, while a repository's list has GitHub's latest.
         */
        WorkItem applied(WorkItem item) {
            WorkItem reviewed = item.withReview(decision);
            WorkItem checked = checks.map(reviewed::withChecks).orElse(reviewed);
            return stack.isPresent() && checked.stack().isEmpty() ? checked.withStack(stack) : checked;
        }

        JsonNode saved() {
            ObjectNode node = GitHubHttp.JSON.createObjectNode().put("review", decision.name());
            checks.ifPresent(rollup -> node.putObject("checks")
                    .put("state", rollup.state().name())
                    .put("passed", rollup.passed())
                    .put("total", rollup.total()));
            stack.ifPresent(place -> node.putObject("stack")
                    .put("number", place.stack())
                    .put("position", place.position())
                    .put("size", place.size())
                    .put("base", place.base()));
            return node;
        }

        /** What {@link #saved} wrote, or the review decision's bare name of an earlier version. */
        static Decided of(JsonNode saved, Instant askedAt) {
            JsonNode checks = saved.path("checks");
            return new Decided(
                    ReviewDecision.valueOf((saved.isObject() ? saved.path("review") : saved).asText()),
                    checks.isObject()
                            ? Optional.of(new CheckRollup(
                                    CheckRollup.State.valueOf(
                                            checks.path("state").asText()),
                                    checks.path("passed").asInt(),
                                    checks.path("total").asInt()))
                            : Optional.empty(),
                    savedPlace(saved.path("stack")),
                    askedAt);
        }

        private static Optional<StackPlace> savedPlace(JsonNode stack) {
            if (!stack.isObject()) {
                return Optional.empty();
            }
            return Optional.of(new StackPlace(
                    stack.path("number").asInt(),
                    stack.path("position").asInt(),
                    stack.path("size").asInt(),
                    stack.path("base").asText("")));
        }
    }

    /** Where the review decisions of a list are saved: this, then the address of the list. */
    private static final String SAVED_REVIEWS = "/graphql#reviewDecisions";

    /** The decisions of the dashboard's four searches, read and saved together. */
    private static final String DASHBOARD_REVIEWS = SAVED_REVIEWS + "/dashboard";

    /** A pull request, as {@link #reviews} knows it. */
    private record Key(RepoRef repo, int number) {

        static Key of(WorkItem item) {
            return new Key(item.repo(), item.number());
        }
    }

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
    private final PagedList paged;

    @Inject
    public WorkClient(TokenSource tokens, ListCache cache) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.cache = cache;
        this.perPage = PER_PAGE;
        this.paged = new PagedList(http, cache, PER_PAGE, LAST_PAGE);
    }

    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache) {
        this(tokens, endpoint, cache, PER_PAGE);
    }

    /** With small pages, so a test reads many of them. */
    WorkClient(Supplier<Optional<Token>> tokens, String endpoint, ListCache cache, int perPage) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.cache = cache;
        this.perPage = perPage;
        this.paged = new PagedList(http, cache, perPage, LAST_PAGE);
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
        Token token = http.token();
        Listed listed = listed(paged.more(token, listPath(repo, listing, closed), after, MORE_PAGES), repo, listing);
        if (pullRequests) {
            readReviews(token, listed.items());
        }
        return withReviews(listed);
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
        Instant started = Instant.now();
        if (showSaved) {
            recallReviews(token, SAVED_REVIEWS + path);
        }
        Facts saved = showSaved
                ? cache.read(token, factsKey)
                        .map(entry -> Facts.of(entry.body(), repo, listing, closed))
                        .orElse(Facts.NONE)
                : Facts.NONE;
        AtomicReference<Listed> last = new AtomicReference<>();
        // The facts the last report carried: GitHub's own once they are in
        AtomicReference<Facts> shown = new AtomicReference<>(saved);
        AtomicReference<Listed> reported = new AtomicReference<>();
        // The pull requests whose review decision this read asked, once each as the pages arrive
        Set<Integer> asked = ConcurrentHashMap.newKeySet();
        List<Future<?>> decisions = new ArrayList<>();
        Optional<Facts> fresh;
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // Asked alongside the list, which it only reorders and counts
            Future<Facts> facts = pool.submit(() -> fetchFacts(token, repo, listing, closed, factsKey, factsQuery));
            Runnable show = () -> {
                // The count GitHub just gave, once it is in: a saved one may be days old
                Facts known = facts.isDone() ? joined(facts).orElse(saved) : saved;
                shown.set(known);
                Listed report = withReviews(known.applied(last.get()));
                if (!report.equals(reported.getAndSet(report))) {
                    reporter.accept(report);
                }
            };
            try {
                pages(path, repo, listing, pages, showSaved, listed -> {
                    last.set(listed);
                    if (listing == Listing.PULLS) {
                        List<WorkItem> unasked = listed.items().stream()
                                .filter(item -> asked.add(item.number()))
                                .toList();
                        chunks(unasked)
                                .forEach(chunk -> decisions.add(pool.submit(() -> readReviewChunk(token, chunk))));
                    }
                    if (showSaved) {
                        show.run();
                    }
                });
                if (showSaved) {
                    // The first rows are the ones on screen: their decisions do not wait for those of the last pages
                    for (Future<?> decided : decisions) {
                        decided.get();
                        show.run();
                    }
                }
            } catch (ExecutionException | InterruptedException failure) {
                // The decisions are an addition: the list is shown without the ones not read
                if (failure instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
            } catch (IOException | RuntimeException failure) {
                pool.shutdownNow();
                throw failure;
            }
            fresh = joined(facts);
        }
        if (last.get() == null) {
            return;
        }
        if (listing == Listing.PULLS) {
            saveReviews(token, SAVED_REVIEWS + path, last.get().items(), started);
        }
        if (!showSaved) {
            reporter.accept(withReviews(fresh.orElse(Facts.NONE).applied(last.get())));
            return;
        }
        // Without an answer the list is already shown; the facts are an addition, so the saved ones stay
        Listed report = withReviews(fresh.orElse(shown.get()).applied(last.get()));
        if (!report.equals(reported.get())) {
            reporter.accept(report);
        }
    }

    /** The open pull requests among {@code items}, {@link #REVIEWS_PER_QUERY} at a time. */
    private static List<List<WorkItem>> chunks(List<WorkItem> items) {
        List<WorkItem> open = items.stream().filter(WorkClient::isOpenPull).toList();
        List<List<WorkItem>> chunks = new ArrayList<>();
        for (int from = 0; from < open.size(); from += REVIEWS_PER_QUERY) {
            chunks.add(open.subList(from, Math.min(open.size(), from + REVIEWS_PER_QUERY)));
        }
        return chunks;
    }

    private static boolean isOpenPull(WorkItem item) {
        return item.kind() == WorkItem.Kind.PULL_REQUEST && item.state() == WorkItem.State.OPEN;
    }

    /** Blocking. The review decisions and checks of the open pull requests among {@code items}, read side by side. */
    private void readReviews(Token token, List<WorkItem> items) {
        List<List<WorkItem>> chunks = chunks(items);
        if (chunks.size() == 1) {
            readReviewChunk(token, chunks.getFirst());
            return;
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            chunks.forEach(chunk -> pool.submit(() -> readReviewChunk(token, chunk)));
        }
    }

    /**
     * Blocking. One GraphQL query for the review decisions and the checks of {@code pulls}, at most {@link
     * #REVIEWS_PER_QUERY}: one alias per repository, one per pull request inside it. Owners and names
     * travel as variables. A failure leaves the decisions as they were: the list shows without them rather than not at
     * all.
     */
    private void readReviewChunk(Token token, List<WorkItem> pulls) {
        Map<RepoRef, List<Integer>> byRepo = new LinkedHashMap<>();
        pulls.forEach(pull ->
                byRepo.computeIfAbsent(pull.repo(), repo -> new ArrayList<>()).add(pull.number()));
        List<RepoRef> repos = List.copyOf(byRepo.keySet());
        StringBuilder parameters = new StringBuilder();
        StringBuilder fields = new StringBuilder();
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        for (int index = 0; index < repos.size(); index++) {
            RepoRef repo = repos.get(index);
            parameters
                    .append(index == 0 ? "" : ", ")
                    .append("$o")
                    .append(index)
                    .append(": String!, $n")
                    .append(index)
                    .append(": String!");
            variables.put("o" + index, repo.owner());
            variables.put("n" + index, repo.name());
            fields.append(" r")
                    .append(index)
                    .append(": repository(owner: $o")
                    .append(index)
                    .append(", name: $n")
                    .append(index)
                    .append(") {");
            for (int number : byRepo.get(repo)) {
                fields.append(" p")
                        .append(number)
                        .append(": pullRequest(number: ")
                        .append(number)
                        .append(") { reviewDecision ")
                        .append(StackClient.GRAPH_FIELDS)
                        .append(' ')
                        .append(CommitClient.ROLLUP_FIELDS)
                        .append(" }");
            }
            fields.append(" }");
        }
        ObjectNode request = GitHubHttp.JSON.createObjectNode();
        request.put("query", "query(" + parameters + ") {" + fields + " }");
        request.set("variables", variables);
        Instant askedAt = Instant.now();
        try {
            GitHubHttp.Response response =
                    http.exchange(token, "POST", "/graphql", Optional.of(request), Map.of(), GitHubHttp.TIMEOUT);
            if (!response.ok()) {
                return;
            }
            // A pull request GitHub could not find comes back null, with an error, beside the others
            JsonNode data = response.json().path("data");
            for (int index = 0; index < repos.size(); index++) {
                JsonNode repository = data.path("r" + index);
                for (int number : byRepo.get(repos.get(index))) {
                    JsonNode pull = repository.path("p" + number);
                    if (pull.isObject()) {
                        JsonNode decision = pull.path("reviewDecision");
                        remember(
                                new Key(repos.get(index), number),
                                new Decided(
                                        ReviewDecision.of(decision.isTextual() ? decision.asText() : null),
                                        Optional.of(CommitClient.rollup(pull.path("statusCheckRollup"))),
                                        StackClient.placeOfGraph(pull),
                                        askedAt));
                    }
                }
            }
        } catch (IOException | RuntimeException failure) {
            // The decisions stay as they were; the list itself was read
        }
    }

    private void remember(Key key, Decided decided) {
        reviews.merge(key, decided, (known, read) -> read.askedAt().isBefore(known.askedAt()) ? known : read);
    }

    /** The decisions saved under {@code key} by an earlier launch, for the rows shown before GitHub answers. */
    private void recallReviews(Token token, String key) {
        cache.read(token, key)
                .ifPresent(entry -> entry.body()
                        .properties()
                        .forEach(saved -> RepoRef.parse(saved.getKey())
                                .ifPresent(repo -> saved.getValue().properties().forEach(pull -> {
                                    try {
                                        remember(
                                                new Key(repo, Integer.parseInt(pull.getKey())),
                                                Decided.of(pull.getValue(), entry.confirmedAt()));
                                    } catch (IllegalArgumentException broken) {
                                        // Left out: GitHub is asked for it again
                                    }
                                }))));
    }

    /**
     * Saves the decisions of the open pull requests among {@code items}, in place of those saved under {@code key}, so
     * the file never outgrows its list. Nothing is saved when GitHub gave none since {@code started}.
     */
    private void saveReviews(Token token, String key, List<WorkItem> items, Instant started) {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        boolean read = false;
        for (WorkItem item : items) {
            Decided decided = isOpenPull(item) ? reviews.get(Key.of(item)) : null;
            if (decided != null) {
                body.withObjectProperty(item.repo().fullName()).set(String.valueOf(item.number()), decided.saved());
                read |= !decided.askedAt().isBefore(started);
            }
        }
        if (read) {
            cache.write(token, key, new ListCache.Entry(Optional.empty(), started, body));
        }
    }

    /** The list with the last review decision and checks read of each of its pull requests. */
    private Listed withReviews(Listed listed) {
        return reviews.isEmpty() ? listed : listed.withItems(withReviews(listed.items()));
    }

    private List<WorkItem> withReviews(List<WorkItem> items) {
        return items.stream()
                .map(item -> {
                    Decided decided = item.kind() == WorkItem.Kind.PULL_REQUEST ? reviews.get(Key.of(item)) : null;
                    return decided == null ? item : decided.applied(item);
                })
                .toList();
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
        ObjectNode variables = GitHubHttp.variables(repo);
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
        GitHubHttp.refuseErrors(body, "GitHub refused the query");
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
            Map<Integer, WorkItem> rows = new LinkedHashMap<>();
            listed.items().forEach(item -> rows.put(item.number(), item));
            List<WorkItem> items = new ArrayList<>();
            for (WorkItem pin : pinned) {
                // The list says more about an issue than the pins do, such as what blocks it
                WorkItem row = rows.remove(pin.number());
                items.add(row == null ? pin : row.withPinned());
            }
            items.addAll(rows.values());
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
                      number title state createdAt updatedAt url
                      author { __typename login }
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
            // REST names a bot so, and a keyword such as author:renovate[bot] with it
            String login = issue.path("author").path("login").asText("")
                    + (issue.path("author").path("__typename").asText("").equals("Bot") ? "[bot]" : "");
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
                    Json.colors(labelNodes),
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
                    Json.logins(issue.path("assignees").path("nodes")),
                    createdAt(issue, "createdAt")));
        }
        return items;
    }

    /** Takes the answers of {@link #dashboard}, from several threads at once until {@code decided}. */
    public interface DashboardReporter {

        /** The rows of a search: its saved copy, then GitHub's answer. */
        void listed(Query query, Listed listed);

        /** A search failed, with no saved copy to show. */
        void failed(Query query, Exception failure);

        /**
         * Last, and once at most: the open pull requests of every search, each with its review decision and its checks
         * when known.
         */
        void decided(List<WorkItem> pulls);
    }

    /**
     * Blocking. The dashboard's searches, side by side, as {@link #search} reads each. The rows do not wait for the
     * review decisions and the checks: once every search has answered, those of all their pull requests are asked
     * together, each pull request once. A reused search asks them too, since it does not hold them. With an
     * {@code owner}, only the repositories of that user or organisation are searched, and saved apart.
     */
    public void dashboard(Optional<String> owner, boolean refresh, DashboardReporter reporter) {
        Token token;
        try {
            token = http.token();
        } catch (IOException | RuntimeException failure) {
            for (Query query : Query.values()) {
                reporter.failed(query, failure);
            }
            return;
        }
        String savedReviews = DASHBOARD_REVIEWS
                + owner.map(login -> "/" + login.toLowerCase(Locale.ROOT)).orElse("");
        recallReviews(token, savedReviews);
        Map<Query, List<WorkItem>> rows = new ConcurrentHashMap<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (Query query : Query.values()) {
                pool.submit(() -> {
                    try {
                        search(query, owner, refresh, listed -> {
                            rows.put(query, listed.items());
                            reporter.listed(query, listed);
                        });
                    } catch (GitHubHttp.Unprocessable refused) {
                        reporter.failed(
                                query,
                                owner.map(login -> new IOException("GitHub has no account named " + login
                                                + ", or this token cannot search its repositories"))
                                        .orElse(refused));
                    } catch (IOException | RuntimeException failure) {
                        reporter.failed(query, failure);
                    }
                });
            }
        }
        Map<Key, WorkItem> pulls = new LinkedHashMap<>();
        rows.values().stream()
                .flatMap(List::stream)
                .filter(WorkClient::isOpenPull)
                .forEach(item -> pulls.putIfAbsent(Key.of(item), item));
        if (pulls.isEmpty()) {
            return;
        }
        List<WorkItem> items = List.copyOf(pulls.values());
        Instant started = Instant.now();
        readReviews(token, items);
        saveReviews(token, savedReviews, items, started);
        reporter.decided(withReviews(items));
    }

    /**
     * Blocking. Searches every repository the token can see. A search read within {@link #SEARCH_WINDOW} is reused
     * unless {@code refresh} is set. A refresh does not report the saved copy first: the screen keeps what it shows until
     * GitHub answers, so a pull request changed since the save does not reappear. The rows carry the review decisions
     * already known; {@link #dashboard} asks for the others.
     */
    void search(Query query, boolean refresh, Consumer<Listed> reporter) throws IOException {
        search(query, Optional.empty(), refresh, reporter);
    }

    /** {@code user:} finds the repositories of an organisation as well as those of a user. */
    private void search(Query query, Optional<String> owner, boolean refresh, Consumer<Listed> reporter)
            throws IOException {
        String terms = query.terms()
                + owner.map(login -> " user:" + login.toLowerCase(Locale.ROOT)).orElse("");
        list(
                "/search/issues?q="
                        + URLEncoder.encode(terms, StandardCharsets.UTF_8)
                        + "&sort=updated&order=desc&per_page="
                        + LIMIT,
                Optional.empty(),
                Listing.SEARCH,
                refresh ? Duration.ZERO : SEARCH_WINDOW,
                !refresh,
                reporter);
    }

    /**
     * Blocking. The repository's {@link #FOUND} most recently updated issues and pull requests, open or closed, from
     * GitHub's search, for the references offered while a comment is written. One request, not saved, and without the
     * reviews the lists read.
     *
     * @throws SearchLimited when the search rate limit is spent
     */
    public List<WorkItem> references(RepoRef repo) throws IOException {
        String path = "/search/issues?q=" + URLEncoder.encode("repo:" + repo.fullName(), StandardCharsets.UTF_8)
                + "&sort=updated&order=desc&per_page=" + FOUND;
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.searchFailure(response, path);
        }
        return itemsOf(response.json(), Optional.of(repo), Listing.SEARCH);
    }

    /** Items a search for a reference reads: one page, enough to choose from while the word is typed. */
    public static final int REFERENCES = 30;

    /**
     * Blocking. The issues and pull requests of the repository that a reference being typed may name: the one numbered
     * {@code query} when it is all digits, none when GitHub has no such number; else those whose title holds its words,
     * the most recently updated first, from GitHub's search. One request either way, not saved.
     *
     * @throws SearchLimited when the search rate limit is spent
     */
    public List<WorkItem> references(RepoRef repo, String query) throws IOException {
        if (!query.isEmpty() && query.length() <= 9 && query.chars().allMatch(Character::isDigit)) {
            String path = "/repos/" + repo.fullName() + "/issues/" + Integer.parseInt(query);
            GitHubHttp.Response response = http.get(path);
            // A number GitHub never gave, or an issue deleted since: nothing to offer
            if (response.status() == 404 || response.status() == 410) {
                return List.of();
            }
            if (!response.ok()) {
                throw GitHubHttp.failure(response, path);
            }
            return items(GitHubHttp.JSON.createArrayNode().add(response.json()), Optional.of(repo), Listing.SEARCH);
        }
        String terms = "repo:" + repo.fullName() + " "
                + query.replaceAll("[\\s_-]+", " ").strip() + " in:title";
        String path = "/search/issues?q=" + URLEncoder.encode(terms, StandardCharsets.UTF_8)
                + "&sort=updated&order=desc&per_page=" + REFERENCES;
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.searchFailure(response, path);
        }
        return itemsOf(response.json(), Optional.of(repo), Listing.SEARCH);
    }

    private static final String AUTHOR_QUERY = """
            query($pulls: String!, $issues: String!) {
              pulls: search(query: $pulls, type: ISSUE, first: 1) { issueCount }
              issues: search(query: $issues, type: ISSUE, first: 1) { issueCount }
            }""";

    /**
     * Blocking. What {@code login} has open in {@code repo}, as GitHub counts it. One GraphQL query, which does not
     * count against the search rate limit.
     */
    public AuthorCount openBy(RepoRef repo, String login) throws IOException {
        // The listings call the coding agent Copilot, a name GitHub's search finds nothing for
        String author = CopilotTarget.isAgent(login) ? "app/" + CopilotTarget.LOGIN : login;
        String terms = "repo:" + repo.fullName() + " is:open author:" + author;
        JsonNode data = http.graphql(AUTHOR_QUERY, Map.of("pulls", terms + " is:pr", "issues", terms + " is:issue"))
                .path("data");
        JsonNode pulls = data.path("pulls").path("issueCount");
        JsonNode issues = data.path("issues").path("issueCount");
        if (!pulls.canConvertToInt() || !issues.canConvertToInt()) {
            throw new IOException("GitHub gave no count for " + login);
        }
        return new AuthorCount(pulls.asInt(), issues.asInt());
    }

    /** Blocking. The first page of what GitHub's search finds for {@code terms}: {@code find(terms, 1, 1)}. */
    public Listed find(String terms) throws IOException {
        return find(terms, 1, 1);
    }

    /**
     * Blocking. Pages {@code from} to {@code from + count - 1} of what GitHub's search finds for {@code terms}, {@link
     * #FOUND} items a page, the most recently updated first, with how many it found in all. The terms are sent as they
     * are, so they name the repository and the kind of item. The pages are read one after the other, each a request
     * against the search rate limit, and none past {@link #LAST_FOUND_PAGE}. Not saved: each search is asked of GitHub.
     *
     * @throws SearchLimited when the search rate limit is spent
     */
    public Listed find(String terms, int from, int count) throws IOException {
        List<WorkItem> items = new ArrayList<>();
        Set<ItemRef> seen = new HashSet<>();
        int total = 0;
        int last = Math.min(LAST_FOUND_PAGE, from + Math.max(1, count) - 1);
        int page = from;
        for (; page <= last; page++) {
            String path = "/search/issues?q=" + URLEncoder.encode(terms, StandardCharsets.UTF_8)
                    + "&sort=updated&order=desc&per_page=" + FOUND + (page > 1 ? "&page=" + page : "");
            GitHubHttp.Response response = http.get(path);
            if (!response.ok()) {
                throw GitHubHttp.searchFailure(response, path);
            }
            JsonNode body = response.json();
            total = body.path("total_count").asInt(0);
            List<WorkItem> found = itemsOf(body, Optional.empty(), Listing.SEARCH);
            // An item updated while the pages were read can show on two of them
            found.stream().filter(item -> seen.add(ItemRef.of(item))).forEach(items::add);
            if (found.size() < FOUND) {
                break;
            }
        }
        int read = Math.min(page, last);
        readReviews(http.token(), items);
        return withReviews(new Listed(
                items,
                Optional.empty(),
                Optional.empty(),
                read < LAST_FOUND_PAGE && read * FOUND < total,
                read,
                false,
                OptionalInt.of(total)));
    }

    /**
     * Blocking. The first {@code pages} pages of a repository's list, read by {@link PagedList#read}: the first page at
     * once, then batches side by side, each reported as it arrives. An item that moved between pages while they were
     * read is listed once.
     */
    private void pages(
            String path, RepoRef repo, Listing listing, int pages, boolean showSaved, Consumer<Listed> reporter)
            throws IOException {
        paged.read(http.token(), path, pages, showSaved, read -> reporter.accept(listed(read, repo, listing)));
    }

    /** One report of the pages as a list of items. */
    private static Listed listed(PagedList.Read read, RepoRef repo, Listing listing) {
        return new Listed(
                pagedItems(read.bodies(), repo, listing),
                read.savedAt(),
                read.failure(),
                read.more(),
                read.pages(),
                read.reading(),
                OptionalInt.empty());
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
            saved.ifPresent(entry -> reporter.accept(withReviews(new Listed(
                    itemsOf(entry.body(), repo, listing),
                    Optional.of(entry.confirmedAt()),
                    Optional.empty(),
                    more(entry.body())))));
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
            reporter.accept(withReviews(new Listed(
                    itemsOf(saved.get().body(), repo, listing),
                    Optional.of(saved.get().confirmedAt()),
                    Optional.of(messageOf(failure)),
                    more(saved.get().body()))));
            return;
        }
        reporter.accept(
                withReviews(new Listed(itemsOf(body, repo, listing), Optional.empty(), Optional.empty(), more(body))));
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
        return paged.fetch(token, path, saved);
    }

    private static boolean isRecent(Instant confirmedAt, Duration reuseFor) {
        return reuseFor.isPositive()
                && Duration.between(confirmedAt, Instant.now()).compareTo(reuseFor) < 0;
    }

    private static String messageOf(IOException failure) {
        return PagedList.messageOf(failure);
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
        WorkItem item = new WorkItem(
                pullRequest ? WorkItem.Kind.PULL_REQUEST : WorkItem.Kind.ISSUE,
                repo,
                node.path("number").asInt(),
                node.path("title").asText(""),
                Json.author(node),
                state,
                pullRequest && node.path("draft").asBoolean(false),
                node.hasNonNull("head")
                        ? Optional.of(node.path("head").path("ref").asText())
                        : Optional.empty(),
                labels,
                Json.instant(node, "updated_at"),
                node.path("html_url").asText(""),
                Json.colors(node.path("labels")),
                false,
                pullRequest ? Family.NONE : family(node),
                Json.logins(node.path("assignees")),
                createdAt(node, "created_at"));
        // A search result has no stack field: its place comes with the review decisions
        return pullRequest ? item.withStack(StackClient.place(node)).withFork(fromFork(node, repo)) : item;
    }

    /** Whether the head branch is in another repository. GitHub has a null one once a fork is deleted. */
    private static boolean fromFork(JsonNode node, RepoRef repo) {
        JsonNode head = node.path("head");
        if (!head.has("repo")) {
            return false;
        }
        // The base as GitHub names it now: the repository may have been renamed since it was opened
        String base = node.path("base").path("repo").path("full_name").asText(repo.fullName());
        return !base.equalsIgnoreCase(head.path("repo").path("full_name").asText(""));
    }

    /** When an item was opened; {@code null} when GitHub did not say, so the item counts its last update instead. */
    private static Instant createdAt(JsonNode node, String field) {
        return node.hasNonNull(field) ? Json.instant(node, field) : null;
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
