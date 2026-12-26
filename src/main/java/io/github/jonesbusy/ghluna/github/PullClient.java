package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.github.PullDetail.Checks;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URLEncoder;
import java.net.http.HttpConnectTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * One pull request with its reviews, comments, commits and changed files, or one issue with its comments, and the writes their
 * screens or the dashboard can make: approve, merge, close, rename, add or remove labels, assign or unassign the
 * signed-in user, comment, hide, unhide or delete a comment, add or remove the user's reactions, re-run a check, and create an issue from one of the
 * repository's issue templates. Each runs only after the user confirms it on the screen. Reviews and
 * comments are all of them.
 */
@Singleton
public class PullClient {

    /** Reviews per page: the most GitHub returns at once. */
    public static final int LIMIT = 100;

    /**
     * Pages of reviews read at most: the newest ten thousand, so in practice all of them. Each reply in a review thread
     * is a review, so a busy pull request has hundreds, and a reviewer's decision can be far from the newest.
     */
    public static final int REVIEW_PAGES = 100;

    /** Comments per page: every page is read, the most GitHub returns at once. */
    public static final int COMMENTS_LIMIT = 100;

    /** Pages of comments read at most per list: ten thousand comments, so in practice all of them. */
    public static final int COMMENTS_PAGES = 100;

    /** Node ids per GraphQL {@code nodes} query: the most GitHub accepts. */
    private static final int NODES_LIMIT = 100;

    /** Check runs and commit statuses per request: the most GitHub returns at once. */
    public static final int CHECKS_LIMIT = 100;

    /** Pages of check runs and of commit statuses read at most: a commit with more lists its first thousand of each. */
    public static final int CHECKS_PAGES = 10;

    /** Changed files and repository labels per request: one page, the most GitHub returns at once. */
    public static final int PAGE_LIMIT = 100;

    /** Linked pull requests and issues read per request, of each kind: the most GraphQL returns at once. */
    public static final int LINKED_LIMIT = 100;

    /** Requests read at most for one kind of linked item: ten thousand, so in practice all of them. */
    static final int LINKED_PAGES = 100;

    /** The fields read of each linked item. */
    private static final String LINKED_FIELDS = "number title state url repository { nameWithOwner }";

    /** The fields read of an issue or a pull request that is either, with the kind it is. */
    private static final String EITHER_FIELDS =
            "__typename ... on Issue { " + LINKED_FIELDS + " } ... on PullRequest { " + LINKED_FIELDS + " }";

    /** The fields read of each event of the timeline where another item mentions this one. */
    private static final String MENTION_FIELDS = "... on CrossReferencedEvent { source { " + EITHER_FIELDS + " } }";

    /** The timeline's events that are mentions: GitHub's "mentioned this" entries. */
    private static final String MENTION_ARGUMENTS = ", itemTypes: [CROSS_REFERENCED_EVENT]";

    /** References a conversation names that one read asks GitHub about at most: the first ones, in reading order. */
    public static final int MENTIONS_LIMIT = 50;

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    private static final String PULLS = "pulls";
    private static final String ISSUES = "issues";

    /** GitHub's message when the label to remove is not on the item. */
    private static final String LABEL_GONE = "Label does not exist";

    private final GitHubHttp http;

    /** The login of the token's user, read once per token: a bulk assignment would otherwise ask for it every time. */
    private volatile Signed signed;

    private record Signed(Token token, String login) {}

    @Inject
    public PullClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    PullClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * Blocking. Every review of a pull request, oldest first, as GitHub lists them, each with the text its reviewer
     * wrote. Those texts are asked whether they are hidden and how they were reacted to, as comments are.
     */
    public List<Review> reviews(RepoRef repo, int number) throws IOException {
        JsonNode reviews =
                http.newest("/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", LIMIT, REVIEW_PAGES);
        List<Review> list = new ArrayList<>();
        List<Comment> texts = new ArrayList<>();
        reviews.forEach(node -> {
            Review review = review(node);
            Optional<Comment> text = reviewText(node);
            text.ifPresent(texts::add);
            list.add(text.map(review::withText).orElse(review));
        });
        if (texts.isEmpty()) {
            return list;
        }
        Map<String, Comment> moderated = new LinkedHashMap<>();
        moderated(texts).forEach(text -> moderated.put(text.nodeId(), text));
        return list.stream()
                .map(review -> review.text()
                        .map(text -> review.withText(moderated.getOrDefault(text.nodeId(), text)))
                        .orElse(review))
                .toList();
    }

    /** Blocking. Every conversation and inline comment, newest first. The two lists are read side by side. */
    public List<Comment> comments(RepoRef repo, int number) throws IOException {
        String base = "/repos/" + repo.fullName();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> conversation = pool.submit(
                    () -> http.every(base + "/issues/" + number + "/comments", COMMENTS_LIMIT, COMMENTS_PAGES));
            Future<JsonNode> inline = pool.submit(
                    () -> http.every(base + "/pulls/" + number + "/comments", COMMENTS_LIMIT, COMMENTS_PAGES));
            List<Comment> comments = new ArrayList<>();
            GitHubHttp.join(conversation).forEach(node -> comments.add(comment(node, false)));
            GitHubHttp.join(inline).forEach(node -> comments.add(comment(node, true)));
            comments.sort(Comparator.comparing(Comment::createdAt).reversed());
            return moderated(comments);
        }
    }

    /** Blocking. One issue, with its description. */
    public Issue issue(RepoRef repo, int number) throws IOException {
        JsonNode node = send("GET", "/repos/" + repo.fullName() + "/issues/" + number, null);
        return new Issue(
                repo,
                node.path("number").asInt(),
                text(node, "title"),
                author(node),
                "closed".equals(node.path("state").asText()) ? WorkItem.State.CLOSED : WorkItem.State.OPEN,
                text(node, "state_reason"),
                instant(node, "created_at"),
                text(node, "html_url"),
                logins(node.path("assignees")),
                names(node.path("labels")),
                text(node, "body"),
                colors(node.path("labels")),
                tally(node.path("reactions")),
                Optional.empty(),
                lock(node));
    }

    /** Whether the conversation of a pull request or an issue is locked, and why, as REST reports it. */
    static Lock lock(JsonNode node) {
        return new Lock(node.path("locked").asBoolean(false), LockReason.of(text(node, "active_lock_reason")));
    }

    /**
     * Blocking. Locks the conversation of an issue or a pull request, with a reason or without one: only collaborators
     * may comment then. It is read first, so one already locked is reported rather than given a new reason.
     */
    public void lock(RepoRef repo, int number, Optional<LockReason> reason) throws IOException {
        if (lockState(repo, number).locked()) {
            throw new IOException("#" + number + " is already locked");
        }
        ObjectNode body = JSON.createObjectNode();
        reason.ifPresent(value -> body.put("lock_reason", value.apiValue()));
        send("PUT", lockPath(repo, number), body);
    }

    /** Blocking. Unlocks the conversation of an issue or a pull request. It is read first, as {@link #lock} does. */
    public void unlock(RepoRef repo, int number) throws IOException {
        if (!lockState(repo, number).locked()) {
            throw new IOException("#" + number + " is not locked");
        }
        send("DELETE", lockPath(repo, number), null);
    }

    private Lock lockState(RepoRef repo, int number) throws IOException {
        return lock(send("GET", "/repos/" + repo.fullName() + "/issues/" + number, null));
    }

    private static String lockPath(RepoRef repo, int number) {
        return "/repos/" + repo.fullName() + "/issues/" + number + "/lock";
    }

    /** Blocking. Every comment of an issue, newest first. */
    public List<Comment> issueComments(RepoRef repo, int number) throws IOException {
        JsonNode nodes = http.every(
                "/repos/" + repo.fullName() + "/issues/" + number + "/comments", COMMENTS_LIMIT, COMMENTS_PAGES);
        List<Comment> comments = new ArrayList<>();
        nodes.forEach(node -> comments.add(comment(node, false)));
        comments.sort(Comparator.comparing(Comment::createdAt).reversed());
        return moderated(comments);
    }

    /**
     * Blocking. The events between the comments of a pull request or an issue, newest first, from its whole timeline:
     * read as the comments are, pages side by side, up to {@link #COMMENTS_PAGES}.
     */
    public List<TimelineEvent> timeline(RepoRef repo, int number) throws IOException {
        JsonNode nodes = http.every(
                "/repos/" + repo.fullName() + "/issues/" + number + "/timeline", COMMENTS_LIMIT, COMMENTS_PAGES);
        return Timeline.events(nodes, repo.fullName());
    }

    /**
     * Blocking. Closes the issue as completed or as not planned. GitHub accepts it on a closed issue too, and only the
     * reason changes then.
     */
    public void closeIssue(RepoRef repo, int number, CloseReason reason) throws IOException {
        patch(repo, ISSUES, number, "state", "closed", "state_reason", reason.apiValue());
    }

    /** Blocking. Reopens a closed issue; GitHub records the reason as reopened. */
    public void reopenIssue(RepoRef repo, int number) throws IOException {
        patch(repo, ISSUES, number, "state", "open");
    }

    /** Blocking. Whether the issue is pinned to its repository: only GraphQL says. */
    public boolean pinned(RepoRef repo, int number) throws IOException {
        return pinState(repo, number).path("isPinned").asBoolean(false);
    }

    /**
     * Blocking. Pins the issue to its repository with GraphQL's {@code pinIssue}, or unpins it with {@code unpinIssue}.
     * It is read first, so one already in that state is reported; GitHub's own reason is shown when it refuses, as it
     * does once the repository has as many pinned issues as it allows.
     */
    public void pin(RepoRef repo, int number, boolean pin) throws IOException {
        JsonNode issue = pinState(repo, number);
        String id = text(issue, "id");
        if (id.isEmpty()) {
            throw new IOException("GitHub did not find issue #" + number);
        }
        if (issue.path("isPinned").asBoolean(false) == pin) {
            throw new IOException("#" + number + " is already " + (pin ? "pinned" : "unpinned"));
        }
        String mutation = pin ? "pinIssue" : "unpinIssue";
        graphql(
                "mutation($id: ID!) { " + mutation + "(input: {issueId: $id}) { issue { isPinned } } }",
                Map.of("id", id));
    }

    private JsonNode pinState(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        return graphql("""
                        query($owner: String!, $name: String!, $number: Int!) {
                          repository(owner: $owner, name: $name) { issue(number: $number) { id isPinned } }
                        }""", variables).path("data").path("repository").path("issue");
    }

    /**
     * Blocking. Whether the user is subscribed to the issue or pull request: only GraphQL says. Empty when GitHub does
     * not let the user subscribe to it.
     */
    public Optional<Subscription> subscription(RepoRef repo, int number) throws IOException {
        JsonNode item = subscriptionState(repo, number);
        if (!item.path("viewerCanSubscribe").asBoolean(false)) {
            return Optional.empty();
        }
        return Subscription.of(text(item, "viewerSubscription"));
    }

    /**
     * Blocking. Subscribes the user to the issue or pull request with GraphQL's {@code updateSubscription}, or
     * unsubscribes them: they are then notified only when they take part or are mentioned. It is read first, so one
     * already in that state is reported.
     */
    public void subscribe(RepoRef repo, int number, Subscription state) throws IOException {
        JsonNode item = subscriptionState(repo, number);
        String id = text(item, "id");
        if (id.isEmpty()) {
            throw new IOException("GitHub did not find #" + number);
        }
        if (!item.path("viewerCanSubscribe").asBoolean(false)) {
            throw new IOException("GitHub does not let you subscribe to #" + number);
        }
        if (Subscription.of(text(item, "viewerSubscription"))
                .filter(state::equals)
                .isPresent()) {
            throw new IOException("You are already "
                    + (state == Subscription.SUBSCRIBED ? "subscribed" : "unsubscribed") + " to #" + number);
        }
        graphql("""
                mutation($id: ID!, $state: SubscriptionState!) {
                  updateSubscription(input: {subscribableId: $id, state: $state}) { subscribable { viewerSubscription } }
                }""", Map.of("id", id, "state", state.apiValue()));
    }

    private JsonNode subscriptionState(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        return graphql("""
                        query($owner: String!, $name: String!, $number: Int!) {
                          repository(owner: $owner, name: $name) {
                            issueOrPullRequest(number: $number) {
                              ... on Issue { id viewerSubscription viewerCanSubscribe }
                              ... on PullRequest { id viewerSubscription viewerCanSubscribe }
                            }
                          }
                        }""", variables).path("data").path("repository").path("issueOrPullRequest");
    }

    /**
     * Blocking. Whether #{@code number} is an issue or a pull request, as a short reference such as {@code #12} does not
     * say. Read-only: one GraphQL query.
     */
    public WorkItem.Kind kind(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        JsonNode item = graphql("""
                        query($owner: String!, $name: String!, $number: Int!) {
                          repository(owner: $owner, name: $name) { issueOrPullRequest(number: $number) { __typename } }
                        }""", variables).path("data").path("repository").path("issueOrPullRequest");
        return switch (text(item, "__typename")) {
            case "PullRequest" -> WorkItem.Kind.PULL_REQUEST;
            case "Issue" -> WorkItem.Kind.ISSUE;
            default ->
                throw new IOException("GitHub has no issue or pull request #" + number + " in " + repo.fullName());
        };
    }

    /** Blocking. Gives the issue a new title; nothing else about it changes. */
    public void renameIssue(RepoRef repo, int number, String title) throws IOException {
        patch(repo, ISSUES, number, "title", requireTitle(title));
    }

    /** Blocking. The pull request alone, in one request: what most bulk changes check before they change anything. */
    public PullRequest pullAlone(RepoRef repo, int number) throws IOException {
        return pullRequest(repo, send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, null));
    }

    /**
     * Blocking. The pull request, and whether the user may merge it past branch protection. One request, and more
     * only when branch protection blocks an open pull request and the pull request does not say the user administers
     * the repository: the rulesets of the base branch, then GraphQL's {@code viewerCanMergeAsAdmin}, tell whether they
     * may bypass it.
     */
    public PullRequest pull(RepoRef repo, int number) throws IOException {
        JsonNode node = send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, null);
        PullRequest pull = pullRequest(repo, node);
        if (pull.adminAccess() || pull.state() != WorkItem.State.OPEN || !"blocked".equals(pull.mergeState())) {
            return pull;
        }
        return bypassesRulesets(repo, pull.base()) || canBypass(text(node, "node_id"))
                ? pull.withAdminAccess(true)
                : pull;
    }

    /**
     * Whether every ruleset of the base branch lets the user bypass it when merging a pull request. GitHub's {@code
     * viewerCanMergeAsAdmin} is false for a bypass actor limited to pull requests, though the merge goes through: the
     * ruleset's own {@code current_user_can_bypass} is the answer. False when the branch has no ruleset or one cannot
     * be read.
     */
    private boolean bypassesRulesets(RepoRef repo, String branch) {
        if (branch.isEmpty()) {
            return false;
        }
        try {
            Set<String> ids = new LinkedHashSet<>();
            send("GET", "/repos/" + repo.fullName() + "/rules/branches/" + branchPath(branch) + "?per_page=100", null)
                    .forEach(rule -> ids.add(rule.path("ruleset_id").asText("")));
            ids.remove("");
            if (ids.isEmpty()) {
                return false;
            }
            try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
                List<Future<JsonNode>> rulesets = ids.stream()
                        .map(id -> pool.submit(() ->
                                send("GET", "/repos/" + repo.fullName() + "/rulesets/" + GitHubHttp.segment(id), null)))
                        .toList();
                return GitHubHttp.joinAll(pool, rulesets).stream()
                        .allMatch(ruleset -> BYPASSES.contains(
                                ruleset.path("current_user_can_bypass").asText("never")));
            }
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    /** The values of {@code current_user_can_bypass} that let a pull request merge past the ruleset. */
    private static final Set<String> BYPASSES = Set.of("always", "pull_requests_only", "exempt");

    /** A branch name in a path: each part encoded, the slashes kept, as GitHub reads them. */
    private static String branchPath(String branch) {
        return GitHubHttp.segment(branch).replace("%2F", "/");
    }

    /** Whether the user may merge past the requirements. Only a hint: when GitHub cannot tell, the merge is not offered. */
    private boolean canBypass(String id) {
        if (id.isEmpty()) {
            return false;
        }
        try {
            return graphql("""
                            query($id: ID!) {
                              node(id: $id) {
                                ... on PullRequest { viewerCanMergeAsAdmin }
                              }
                            }""", Map.of("id", id))
                    .path("data")
                    .path("node")
                    .path("viewerCanMergeAsAdmin")
                    .asBoolean(false);
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    /**
     * Blocking. Every check run and commit status of the head commit, sorted by outcome, page after page up to {@link
     * #CHECKS_PAGES}. The two are read side by side and each on its own: a token without one of the permissions still
     * gets the other, and the failure is reported in {@link PullDetail.Checks#failure()} rather than thrown.
     */
    public Checks checks(RepoRef repo, String headSha) {
        return checks(repo, headSha, Optional.empty());
    }

    /**
     * Blocking. The checks of a pull request's head commit: those of {@link #checks(RepoRef, String)}, and, as pending
     * {@link Check#expected expected} checks, the ones the base branch requires that have not reported yet. GitHub's
     * own page shows those as "Expected"; neither the check runs nor the statuses list them.
     */
    public Checks checks(RepoRef repo, String headSha, Optional<String> baseBranch) {
        if (headSha == null || headSha.isBlank()) {
            return new Checks(List.of(), Optional.of("The head commit is not known yet"));
        }
        String base = "/repos/" + repo.fullName() + "/commits/" + headSha;
        List<Check> items = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<JsonNode>> runs = pool.submit(() -> pages(base + "/check-runs", "check_runs"));
            Future<List<JsonNode>> statuses = pool.submit(() -> pages(base + "/status", "statuses"));
            Future<Set<String>> required = pool.submit(() -> baseBranch
                    .filter(branch -> !branch.isBlank())
                    .map(branch -> requiredChecks(repo, branch))
                    .orElse(Set.of()));
            try {
                GitHubHttp.join(runs).forEach(node -> items.add(checkRun(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
            try {
                GitHubHttp.join(statuses).forEach(node -> items.add(commitStatus(node)));
            } catch (IOException failure) {
                failures.add(reasonOf(failure));
            }
            items.addAll(expected(required, items));
        }
        items.sort(Comparator.comparing(Check::outcome));
        return new Checks(items, failures.isEmpty() ? Optional.empty() : Optional.of(String.join("; ", failures)));
    }

    /** The required checks that no check run or status reported, as pending checks; none when they are unread. */
    private static List<Check> expected(Future<Set<String>> required, List<Check> reported) {
        Set<String> names;
        try {
            names = GitHubHttp.join(required);
        } catch (IOException | RuntimeException unreadable) {
            return List.of();
        }
        Set<String> seen = reported.stream().map(Check::name).collect(Collectors.toSet());
        return names.stream()
                .filter(name -> !seen.contains(name))
                .sorted()
                .map(Check::expected)
                .toList();
    }

    /**
     * Blocking, never throws. The status checks a branch requires, from its classic protection and from the rulesets
     * that apply to it, read side by side. Both answer a user who can only read; one that fails adds nothing.
     */
    Set<String> requiredChecks(RepoRef repo, String branch) {
        String path = "/repos/" + repo.fullName();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<JsonNode> protection = pool.submit(() -> send("GET", path + "/branches/" + branchPath(branch), null)
                    .path("protection")
                    .path("required_status_checks"));
            Future<JsonNode> rules = pool.submit(
                    () -> send("GET", path + "/rules/branches/" + branchPath(branch) + "?per_page=100", null));
            Set<String> names = new TreeSet<>();
            try {
                JsonNode checks = GitHubHttp.join(protection);
                checks.path("contexts").forEach(context -> names.add(context.asText("")));
                checks.path("checks").forEach(check -> names.add(text(check, "context")));
            } catch (IOException | RuntimeException unreadable) {
                // Unread protection adds no expected check: the reported ones still show
            }
            try {
                for (JsonNode rule : GitHubHttp.join(rules)) {
                    if ("required_status_checks".equals(text(rule, "type"))) {
                        rule.path("parameters")
                                .path("required_status_checks")
                                .forEach(check -> names.add(text(check, "context")));
                    }
                }
            } catch (IOException | RuntimeException unreadable) {
                // As above: the rulesets are only a source of expected checks
            }
            names.removeIf(String::isBlank);
            return names;
        }
    }

    /**
     * The entries of {@code field}: the first page says how many there are in {@code total_count}, and the pages after it
     * are read side by side, up to {@link #CHECKS_PAGES}.
     */
    private List<JsonNode> pages(String path, String field) throws IOException {
        String pages = path + "?per_page=" + CHECKS_LIMIT + "&page=";
        JsonNode first = send("GET", pages + 1, null);
        List<JsonNode> all = new ArrayList<>();
        first.path(field).forEach(all::add);
        int total = first.path("total_count").asInt(all.size());
        if (all.size() < CHECKS_LIMIT || all.size() >= total) {
            return all;
        }
        int last = Math.min((total + CHECKS_LIMIT - 1) / CHECKS_LIMIT, CHECKS_PAGES);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<JsonNode>> rest = new ArrayList<>();
            for (int page = 2; page <= last; page++) {
                String next = pages + page;
                rest.add(pool.submit(() -> send("GET", next, null)));
            }
            for (JsonNode page : GitHubHttp.joinAll(pool, rest)) {
                page.path(field).forEach(all::add);
            }
        }
        return all;
    }

    private static String reasonOf(IOException failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? "GitHub could not list the checks" : message;
    }

    /**
     * A check run is still pending until it completes; its conclusion then says whether it passed. GitHub Actions gives
     * its check runs the id of the job they report, so that job's log can be read.
     */
    static Check checkRun(JsonNode node) {
        String status = text(node, "status");
        String conclusion = text(node, "conclusion");
        Optional<Long> id =
                node.path("id").canConvertToLong() ? Optional.of(node.path("id").asLong()) : Optional.empty();
        Optional<Long> job =
                "github-actions".equals(node.path("app").path("slug").asText("")) ? id : Optional.empty();
        String url = text(node, "html_url").isEmpty() ? text(node, "details_url") : text(node, "html_url");
        return new Check(
                text(node, "name"),
                Check.Outcome.of(status, conclusion),
                Check.stateWord(status, conclusion),
                url,
                job,
                id,
                "completed".equals(status)
                        ? Check.between(instant(node, "started_at"), instant(node, "completed_at"))
                        : Optional.empty());
    }

    static Check commitStatus(JsonNode node) {
        String state = text(node, "state");
        Check.Outcome outcome = switch (state) {
            case "success" -> Check.Outcome.PASSING;
            case "failure", "error" -> Check.Outcome.FAILING;
            case "pending" -> Check.Outcome.PENDING;
            default -> Check.Outcome.NEUTRAL;
        };
        String description = text(node, "description");
        return new Check(
                text(node, "context"),
                outcome,
                description.isBlank() ? state : state + ": " + description,
                text(node, "target_url"),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    /**
     * Blocking. Asks GitHub to run a check run again, once the user confirmed it: GitHub tells the app that created it,
     * which starts it again on the same commit. Use {@link ActionsClient#rerunJob} for a GitHub Actions job.
     */
    public void rerequestCheck(RepoRef repo, long checkRunId) throws IOException {
        send("POST", "/repos/" + repo.fullName() + "/check-runs/" + checkRunId + "/rerequest", null);
    }

    /** Blocking. Approves the pull request as the token's user; GitHub refuses an approval of one's own. */
    public void approve(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("event", "APPROVE");
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", body);
    }

    /** The reason GitHub shows on a withdrawn approval: a dismissal must give one. */
    static final String WITHDRAW_APPROVAL_MESSAGE = "Approval withdrawn: this needs another review.";

    /** The reason GitHub shows on a withdrawn change request. */
    static final String WITHDRAW_CHANGES_MESSAGE = "Change request withdrawn.";

    /**
     * Blocking. Withdraws the token's user's review decision: dismisses their latest review when it approves or asks
     * for changes. A withdrawn approval also asks for their review again, so the pull request is back among their review
     * requests, and answers {@code true}; a withdrawn change request no longer blocks the merge and asks for nothing, as
     * on a stale draft the user will not review again. Only the latest decision counts, so a review after it that only
     * comments leaves it standing.
     */
    public boolean withdrawReview(RepoRef repo, int number) throws IOException {
        String login = login();
        String path = "/repos/" + repo.fullName() + "/pulls/" + number;
        JsonNode latest = null;
        for (JsonNode node : http.newest(path + "/reviews", LIMIT, REVIEW_PAGES)) {
            if (login.equalsIgnoreCase(author(node))
                    && !"COMMENTED".equals(node.path("state").asText())
                    && !"PENDING".equals(node.path("state").asText())) {
                latest = node;
            }
        }
        String state = latest == null ? "" : latest.path("state").asText();
        boolean approval = "APPROVED".equals(state);
        if (!approval && !"CHANGES_REQUESTED".equals(state)) {
            throw new IOException("You have no approval or change request on #" + number + " to withdraw");
        }
        ObjectNode dismissal = JSON.createObjectNode();
        dismissal.put("message", approval ? WITHDRAW_APPROVAL_MESSAGE : WITHDRAW_CHANGES_MESSAGE);
        dismissal.put("event", "DISMISS");
        send("PUT", path + "/reviews/" + latest.path("id").asLong() + "/dismissals", dismissal);
        if (!approval) {
            return false;
        }
        ObjectNode request = JSON.createObjectNode();
        request.putArray("reviewers").add(login);
        try {
            send("POST", path + "/requested_reviewers", request);
        } catch (IOException failure) {
            throw new IOException(
                    "Approval on #" + number + " withdrawn, but GitHub did not ask for your review again: "
                            + failure.getMessage(),
                    failure);
        }
        return true;
    }

    /** The API version that has the Copilot review endpoint: the other calls keep the version they were written for. */
    static final String COPILOT_API_VERSION = "2026-03-10";

    /**
     * Blocking. Asks Copilot for a new review of the pull request, at {@code effort}. Each request uses Copilot credits
     * of the token's user. GitHub answers 409 while an earlier request is still pending, and creates none.
     */
    public void requestCopilotReview(RepoRef repo, int number, CopilotEffort effort) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        effort.api().ifPresent(level -> body.put("review_effort", level));
        String path = "/repos/" + repo.fullName() + "/pulls/" + number + "/copilot-code-review";
        GitHubHttp.Response response = http.exchange(
                http.token(),
                "POST",
                path,
                Optional.of(body),
                Map.of("X-GitHub-Api-Version", COPILOT_API_VERSION),
                GitHubHttp.TIMEOUT);
        if (response.status() == 409) {
            throw new IOException("Copilot has not finished the review requested on #" + number);
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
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

    /** Pages of assignable users read at most: a picker longer than a thousand logins would not be read anyway. */
    public static final int ASSIGNEE_PAGES = 10;

    /**
     * Blocking. The logins GitHub lets be assigned to the repository's issues and pull requests, the first {@link
     * #ASSIGNEE_PAGES} pages of {@link #PAGE_LIMIT}.
     */
    public List<String> assignable(RepoRef repo) throws IOException {
        return logins(http.every("/repos/" + repo.fullName() + "/assignees", PAGE_LIMIT, ASSIGNEE_PAGES));
    }

    /**
     * Blocking. Adds {@code added} to the assignees of a pull request or an issue and removes {@code removed}. Logins
     * not named stay, so an assignee someone else added meanwhile is kept. GitHub ignores a login it cannot assign
     * without an error, so the answer is checked for each one.
     */
    public void reassign(RepoRef repo, int number, List<String> added, List<String> removed) throws IOException {
        if (!added.isEmpty()) {
            JsonNode reply = send("POST", assigneesPath(repo, number), assigneesBody(added));
            List<String> refused = added.stream()
                    .filter(login -> !contains(reply.path("assignees"), login))
                    .toList();
            if (!refused.isEmpty()) {
                throw new IOException("GitHub did not assign #" + number + " to " + String.join(", ", refused));
            }
        }
        if (!removed.isEmpty()) {
            JsonNode reply = send("DELETE", assigneesPath(repo, number), assigneesBody(removed));
            List<String> kept = removed.stream()
                    .filter(login -> contains(reply.path("assignees"), login))
                    .toList();
            if (!kept.isEmpty()) {
                throw new IOException("GitHub did not remove " + String.join(", ", kept) + " from #" + number);
            }
        }
    }

    /**
     * Blocking. The teams with access to the repository, as {@code org/slug}, the first {@link #ASSIGNEE_PAGES} pages:
     * the teams a review can be asked of. A repository of a user has none, and GitHub lists them only to those who may
     * see them: either way the answer is empty, not a failure.
     */
    public List<String> reviewerTeams(RepoRef repo) throws IOException {
        String path = "/repos/" + repo.fullName() + "/teams";
        // The first page tells whether GitHub lists them to this user at all, before the others are asked
        String first = GitHubHttp.firstPage(path, PAGE_LIMIT);
        GitHubHttp.Response answer = http.get(first);
        if (answer.status() == 403 || answer.status() == 404) {
            return List.of();
        }
        if (!answer.ok()) {
            throw GitHubHttp.failure(answer, path);
        }
        JsonNode teams = http.every(first, answer, "", ASSIGNEE_PAGES);
        List<String> names = new ArrayList<>();
        teams.forEach(team -> {
            String slug = text(team, "slug");
            if (!slug.isEmpty()) {
                names.add(Reviewers.team(repo.owner(), slug));
            }
        });
        return names;
    }

    /**
     * Blocking. Asks {@code added} to review a pull request and withdraws the request of {@code removed}: logins, and
     * teams as {@code org/slug}. Requests not named stay. GitHub may leave out a reviewer it cannot ask without an error,
     * so the answer is checked for each one.
     */
    public void requestReviews(RepoRef repo, int number, List<String> added, List<String> removed) throws IOException {
        String path = "/repos/" + repo.fullName() + "/pulls/" + number + "/requested_reviewers";
        if (!added.isEmpty()) {
            JsonNode reply = send("POST", path, reviewersBody(added));
            List<String> asked = reviewRequests(repo, reply);
            List<String> refused = added.stream()
                    .filter(name -> asked.stream().noneMatch(name::equalsIgnoreCase))
                    .toList();
            if (!refused.isEmpty()) {
                throw new IOException("GitHub did not ask " + String.join(", ", refused) + " to review #" + number);
            }
        }
        if (!removed.isEmpty()) {
            JsonNode reply = send("DELETE", path, reviewersBody(removed));
            List<String> asked = reviewRequests(repo, reply);
            List<String> kept = removed.stream()
                    .filter(name -> asked.stream().anyMatch(name::equalsIgnoreCase))
                    .toList();
            if (!kept.isEmpty()) {
                throw new IOException("GitHub still asks " + String.join(", ", kept) + " to review #" + number);
            }
        }
    }

    private static ObjectNode reviewersBody(List<String> names) {
        ObjectNode body = JSON.createObjectNode();
        Reviewers.users(names).forEach(body.putArray("reviewers")::add);
        Reviewers.teamSlugs(names).forEach(body.putArray("team_reviewers")::add);
        return body;
    }

    /** The token's user, asked once per token. */
    private String login() throws IOException {
        Token token = http.token();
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

    private static ObjectNode assigneesBody(String login) {
        return assigneesBody(List.of(login));
    }

    private static ObjectNode assigneesBody(List<String> logins) {
        ObjectNode body = JSON.createObjectNode();
        logins.forEach(body.putArray("assignees")::add);
        return body;
    }

    /**
     * Blocking. The files the pull request changes, with their patches, in GitHub's order: the first {@link
     * #PAGE_LIMIT}.
     */
    public List<FileDiff> files(RepoRef repo, int number) throws IOException {
        JsonNode files =
                send("GET", "/repos/" + repo.fullName() + "/pulls/" + number + "/files?per_page=" + PAGE_LIMIT, null);
        return fileDiffs(files);
    }

    /**
     * Blocking. Every file the pull request changes, as {@link #files} gives the first ones: all the pages GitHub lists,
     * side by side.
     */
    public List<FileDiff> everyFile(RepoRef repo, int number) throws IOException {
        return fileDiffs(http.every(
                "/repos/" + repo.fullName() + "/pulls/" + number + "/files", PAGE_LIMIT, ActionsClient.FILE_PAGES));
    }

    /** GitHub gives at most this many files of a commit in one answer. */
    public static final int COMMIT_FILE_LIMIT = 300;

    /** GitHub lists at most this many files in a comparison of two commits. */
    static final int COMPARE_FILE_LIMIT = Comparison.FILE_LIMIT;

    /**
     * What a base branch changed since a pull request left it.
     *
     * @param mergeBase the last commit the base branch and the pull request share
     * @param tip the latest commit of the base branch
     * @param files the files the base branch changed since {@code mergeBase}
     * @param complete false when GitHub listed only its first {@link #COMPARE_FILE_LIMIT} files
     */
    public record BaseChanges(String mergeBase, String tip, List<FileDiff> files, boolean complete) {

        public BaseChanges {
            files = List.copyOf(files);
        }
    }

    /** Blocking. Two comparisons: the base branch with the head commit, then the merge base with the base branch. */
    public BaseChanges baseChanges(RepoRef repo, String base, String headSha) throws IOException {
        JsonNode sides =
                send("GET", "/repos/" + repo.fullName() + "/compare/" + ref(base) + "..." + ref(headSha), null);
        String mergeBase = sides.path("merge_base_commit").path("sha").asText("");
        String tip = sides.path("base_commit").path("sha").asText("");
        if (mergeBase.isEmpty() || tip.isEmpty()) {
            throw new IOException("GitHub gave no merge base for " + base + " and " + headSha);
        }
        JsonNode since =
                send("GET", "/repos/" + repo.fullName() + "/compare/" + mergeBase + "..." + tip + "?per_page=1", null);
        List<FileDiff> files = fileDiffs(since.path("files"));
        return new BaseChanges(mergeBase, tip, files, files.size() < COMPARE_FILE_LIMIT);
    }

    /** Blocking. The text of {@code path} at commit {@code sha}, empty when the file is not there. */
    public Optional<String> fileAt(RepoRef repo, String path, String sha) throws IOException {
        String segments = GitHubHttp.segments(path);
        String url = "/repos/" + repo.fullName() + "/contents/" + segments + "?ref=" + ref(sha);
        GitHubHttp.Response response = http.exchange(
                http.token(),
                "GET",
                url,
                Optional.empty(),
                Map.of("Accept", "application/vnd.github.raw+json"),
                GitHubHttp.TIMEOUT);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, url);
        }
        return Optional.of(response.body());
    }

    private static String ref(String name) {
        return URLEncoder.encode(name, StandardCharsets.UTF_8);
    }

    /** GitHub lists at most 250 commits of a pull request: three pages of {@link #PAGE_LIMIT}. */
    private static final int PULL_COMMIT_PAGES = 3;

    /**
     * Blocking. The newest {@link #PAGE_LIMIT} commits of the pull request, newest first. GitHub lists them oldest first,
     * so every page is read and the order turned.
     */
    public List<Commit> commits(RepoRef repo, int number) throws IOException {
        JsonNode commits = http.every(
                "/repos/" + repo.fullName() + "/pulls/" + number + "/commits", PAGE_LIMIT, PULL_COMMIT_PAGES);
        List<Commit> list = new ArrayList<>();
        commits.forEach(node -> list.add(commit(node)));
        return list.reversed().subList(0, Math.min(PAGE_LIMIT, list.size()));
    }

    /**
     * One page of a branch's commits, newest first.
     *
     * @param more whether GitHub has a next page
     */
    public record CommitPage(List<Commit> commits, boolean more) {

        public CommitPage {
            commits = List.copyOf(commits);
        }
    }

    /** Blocking. The commits of a branch, newest first: page {@code page} (from 1) of {@link #PAGE_LIMIT}. */
    public CommitPage branchCommits(RepoRef repo, String branch, int page) throws IOException {
        String path = "/repos/" + repo.fullName() + "/commits?sha=" + URLEncoder.encode(branch, StandardCharsets.UTF_8)
                + "&per_page=" + PAGE_LIMIT + "&page=" + Math.max(1, page);
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        List<Commit> list = new ArrayList<>();
        response.json().forEach(node -> list.add(commit(node)));
        return new CommitPage(list, response.link().filter(GitHubHttp::hasNext).isPresent());
    }

    /** The pages of {@link #PAGE_LIMIT} commits GitHub's search gives at most: 1000 results. */
    public static final int SEARCH_PAGES = 10;

    /**
     * Blocking. Page {@code page} (from 1) of the commits whose message holds the words of {@code text} in a row, the
     * newest first. GitHub searches the default branch alone, whole words only, and never a fork. Each page is a request
     * against the search rate limit.
     */
    public CommitPage searchCommits(RepoRef repo, String text, int page) throws IOException {
        // Quoted, so that nothing typed is read as a qualifier of GitHub's search
        String phrase = text.replace('"', ' ').strip();
        if (phrase.isEmpty()) {
            throw new IOException("GitHub cannot search for quotes alone");
        }
        String path = "/search/commits?q="
                + URLEncoder.encode("\"" + phrase + "\" repo:" + repo.fullName(), StandardCharsets.UTF_8)
                + "&sort=committer-date&order=desc&per_page=" + PAGE_LIMIT + "&page=" + Math.max(1, page);
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.searchFailure(response, path);
        }
        List<Commit> found = new ArrayList<>();
        response.json().path("items").forEach(node -> found.add(commit(node)));
        return new CommitPage(
                found,
                page < SEARCH_PAGES
                        && response.link().filter(GitHubHttp::hasNext).isPresent());
    }

    /** Blocking. The commits {@code shas} name, in one GraphQL query; one GitHub does not know is left out. */
    public List<Commit> commitsBySha(RepoRef repo, List<String> shas) throws IOException {
        if (shas.isEmpty()) {
            return List.of();
        }
        ObjectNode variables = GitHubHttp.variables(repo);
        StringBuilder parameters = new StringBuilder("$owner: String!, $name: String!");
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < shas.size(); index++) {
            variables.put("c" + index, shas.get(index));
            parameters.append(", $c%d: GitObjectID!".formatted(index));
            fields.append((" c%1$d: object(oid: $c%1$d) { ... on Commit { oid message authoredDate"
                            + " author { name user { login } } parents(first: 10) { nodes { oid } }"
                            + " comments { totalCount } } }")
                    .formatted(index));
        }
        JsonNode repository = graphql(
                        "query(" + parameters + ") { repository(owner: $owner, name: $name) {" + fields + " } }",
                        variables)
                .path("data")
                .path("repository");
        List<Commit> commits = new ArrayList<>();
        for (int index = 0; index < shas.size(); index++) {
            JsonNode node = repository.path("c" + index);
            if (text(node, "oid").isEmpty()) {
                continue;
            }
            String login = text(node.path("author").path("user"), "login");
            List<String> parents = new ArrayList<>();
            node.path("parents").path("nodes").forEach(parent -> parents.add(text(parent, "oid")));
            commits.add(new Commit(
                    text(node, "oid"),
                    headline(text(node, "message")),
                    login.isEmpty() ? text(node.path("author"), "name") : login,
                    instant(node, "authoredDate"),
                    Optional.empty(),
                    node.path("comments").path("totalCount").asInt(0),
                    parents,
                    body(text(node, "message"))));
        }
        return commits;
    }

    /**
     * Blocking. {@code base...head}, as a pull request from the head into the base would show it: the newest
     * {@link Comparison#COMMIT_LIMIT} commits the head has that the base does not, newest first, and the files they
     * change. Asked without a page, GitHub lists the newest commits of the comparison and every file it lists.
     */
    public Comparison compare(RepoRef repo, String base, String head) throws IOException {
        JsonNode node = send("GET", "/repos/" + repo.fullName() + "/compare/" + ref(base) + "..." + ref(head), null);
        List<Commit> commits = new ArrayList<>();
        node.path("commits").forEach(commit -> commits.add(commit(commit)));
        Collections.reverse(commits);
        return new Comparison(
                Comparison.Status.of(text(node, "status")),
                node.path("ahead_by").asInt(0),
                node.path("behind_by").asInt(0),
                node.path("total_commits").asInt(commits.size()),
                text(node.path("base_commit"), "sha"),
                commits,
                fileDiffs(node.path("files")));
    }

    /**
     * Blocking. Page {@code page} (from 1) of {@link #PAGE_LIMIT} commits of {@code baseSha...headSha}, oldest first as
     * GitHub pages a comparison: the commits older than the ones {@link #compare} read.
     */
    public List<Commit> compareCommits(RepoRef repo, String baseSha, String headSha, int page) throws IOException {
        JsonNode node = send(
                "GET",
                "/repos/" + repo.fullName() + "/compare/" + ref(baseSha) + "..." + ref(headSha) + "?per_page="
                        + PAGE_LIMIT + "&page=" + Math.max(1, page),
                null);
        List<Commit> commits = new ArrayList<>();
        node.path("commits").forEach(commit -> commits.add(commit(commit)));
        return commits;
    }

    /** Commits whose checks {@link #checkRollups} asks in one GraphQL query. */
    static final int ROLLUP_CHUNK = 100;

    /** What {@link #rollup} reads of a commit's checks, or of a pull request's: its head commit's. */
    static final String ROLLUP_FIELDS = "statusCheckRollup { state contexts { totalCount"
            + " checkRunCountsByState { state count } statusContextCountsByState { state count } } }";

    /**
     * Blocking. Where the checks of each commit stand, by its hash: one aliased GraphQL query per
     * {@link #ROLLUP_CHUNK} commits, side by side. REST would need two requests per commit. A commit with no check, or
     * one GitHub does not know, is {@link CheckRollup#NONE}. Read-only.
     */
    public Map<String, CheckRollup> checkRollups(RepoRef repo, List<String> shas) throws IOException {
        List<String> asked = shas.stream().distinct().toList();
        Map<String, CheckRollup> rollups = new LinkedHashMap<>();
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Map<String, CheckRollup>>> reads = new ArrayList<>();
            for (int from = 0; from < asked.size(); from += ROLLUP_CHUNK) {
                List<String> chunk = asked.subList(from, Math.min(asked.size(), from + ROLLUP_CHUNK));
                reads.add(pool.submit(() -> GitHubHttp.limited(slots, () -> checkRollupsOf(repo, chunk))));
            }
            GitHubHttp.joinAll(pool, reads).forEach(rollups::putAll);
        }
        return rollups;
    }

    private Map<String, CheckRollup> checkRollupsOf(RepoRef repo, List<String> shas) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        StringBuilder parameters = new StringBuilder("$owner: String!, $name: String!");
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < shas.size(); index++) {
            variables.put("c" + index, shas.get(index));
            parameters.append(", $c").append(index).append(": GitObjectID!");
            fields.append(" c")
                    .append(index)
                    .append(": object(oid: $c")
                    .append(index)
                    .append(") { ... on Commit { ")
                    .append(ROLLUP_FIELDS)
                    .append(" } }");
        }
        JsonNode repository = graphql(
                        "query(" + parameters + ") { repository(owner: $owner, name: $name) {" + fields + " } }",
                        variables)
                .path("data")
                .path("repository");
        Map<String, CheckRollup> rollups = new LinkedHashMap<>();
        for (int index = 0; index < shas.size(); index++) {
            rollups.put(shas.get(index), rollup(repository.path("c" + index).path("statusCheckRollup")));
        }
        return rollups;
    }

    /** Check run states that finished without failing: the same as {@link Check.Outcome#passed()}. */
    private static final Set<String> PASSED_RUNS = Set.of("SUCCESS", "NEUTRAL", "SKIPPED", "STALE");

    /** The checks a {@code statusCheckRollup} holds: {@link CheckRollup#NONE} when GitHub gave none. */
    static CheckRollup rollup(JsonNode node) {
        if (!node.isObject()) {
            return CheckRollup.NONE;
        }
        JsonNode contexts = node.path("contexts");
        int passed = 0;
        for (JsonNode count : contexts.path("checkRunCountsByState")) {
            if (PASSED_RUNS.contains(text(count, "state"))) {
                passed += count.path("count").asInt(0);
            }
        }
        for (JsonNode count : contexts.path("statusContextCountsByState")) {
            if ("SUCCESS".equals(text(count, "state"))) {
                passed += count.path("count").asInt(0);
            }
        }
        int total = Math.max(0, contexts.path("totalCount").asInt(0));
        if (total == 0) {
            return CheckRollup.NONE;
        }
        return new CheckRollup(CheckRollup.State.of(text(node, "state")), Math.min(passed, total), total);
    }

    /** Pages of branches read at most, in turn: GitHub names each with the one before it. */
    public static final int BRANCH_PAGES = 10;

    /**
     * The branches of a repository, the most recently committed first.
     *
     * @param cut whether GitHub has branches that are not among them
     */
    public record BranchPage(List<Branch> branches, Cut cut) {

        /** What a list of branches leaves out. */
        public enum Cut {
            NOTHING,
            /** The older ones. */
            OLDER,
            /** Any past the {@link #BRANCH_PAGES} pages read: a newer one may be among them. */
            UNREAD
        }

        public BranchPage {
            branches = List.copyOf(branches);
        }

        public BranchPage(List<Branch> branches, boolean older) {
            this(branches, older ? Cut.OLDER : Cut.NOTHING);
        }
    }

    /** A branch as GitHub lists it, by name, with the date of its latest commit. */
    private record DatedBranch(Branch branch, Instant at) {}

    /**
     * Blocking. The {@link #PAGE_LIMIT} most recently committed branches of a repository on GitHub, the default branch
     * always among them, each with how far it is ahead of and behind {@code defaultBranch}. GitHub orders branches by
     * name only (its order by commit date is for tags), so their dates are read first, {@link #BRANCH_PAGES} pages at
     * most, and sorted here. A repository with one page of branches takes one request.
     */
    public BranchPage branches(RepoRef repo, String defaultBranch) throws IOException {
        List<DatedBranch> read = new ArrayList<>();
        JsonNode refs = branchRefs(repo, defaultBranch, Optional.empty());
        refs.path("nodes").forEach(node -> datedBranch(node).ifPresent(read::add));
        boolean single = !hasNextPage(refs);
        for (int page = 2; page <= BRANCH_PAGES && hasNextPage(refs); page++) {
            refs = branchRefs(repo, defaultBranch, Optional.of(text(refs.path("pageInfo"), "endCursor")));
            refs.path("nodes").forEach(node -> datedBranch(node).ifPresent(read::add));
        }
        read.sort(Comparator.comparing(DatedBranch::at).reversed());
        List<Branch> latest = read.stream().map(DatedBranch::branch).toList();
        if (single) {
            return new BranchPage(latest, false);
        }
        List<Branch> kept = new ArrayList<>(latest.subList(0, Math.min(PAGE_LIMIT, latest.size())));
        if (!defaultBranch.isBlank()
                && kept.stream().noneMatch(branch -> branch.name().equals(defaultBranch))) {
            if (kept.size() == PAGE_LIMIT) {
                kept.removeLast();
            }
            kept.add(new Branch(defaultBranch, Optional.empty()));
        }
        return new BranchPage(
                withGaps(repo, defaultBranch, kept),
                hasNextPage(refs)
                        ? BranchPage.Cut.UNREAD
                        : latest.size() > kept.size() ? BranchPage.Cut.OLDER : BranchPage.Cut.NOTHING);
    }

    private static boolean hasNextPage(JsonNode connection) {
        return connection.path("pageInfo").path("hasNextPage").asBoolean(false);
    }

    /** One page of branches with their dates; the first also compares each with the default branch, often all it takes. */
    private JsonNode branchRefs(RepoRef repo, String defaultBranch, Optional<String> after) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("limit", PAGE_LIMIT);
        variables.put("after", after.orElse(null));
        if (after.isEmpty()) {
            variables.put("base", defaultBranch);
        }
        String compare = after.isEmpty() ? " " + COMPARE_FIELD : "";
        return graphql(
                        "query($owner: String!, $name: String!, $limit: Int!, $after: String"
                                + (after.isEmpty() ? ", $base: String!" : "") + """
                                ) {
                                  repository(owner: $owner, name: $name) {
                                    refs(refPrefix: "refs/heads/", first: $limit, after: $after) {
                                      pageInfo { hasNextPage endCursor }
                                      nodes { name target { ... on Commit { committedDate } }%s }
                                    }
                                  }
                                }""".formatted(compare),
                        variables)
                .path("data")
                .path("repository")
                .path("refs");
    }

    private static final String COMPARE_FIELD = "compare(headRef: $base) { aheadBy behindBy }";

    private static Optional<DatedBranch> datedBranch(JsonNode node) {
        String name = text(node, "name");
        return name.isBlank()
                ? Optional.empty()
                : Optional.of(
                        new DatedBranch(new Branch(name, gap(node)), instant(node.path("target"), "committedDate")));
    }

    /** The branch is the base of the comparison: the default branch's lead is what the branch lacks. */
    private static Optional<Branch.Gap> gap(JsonNode ref) {
        JsonNode compare = ref.path("compare");
        return compare.path("aheadBy").isInt() && compare.path("behindBy").isInt()
                ? Optional.of(new Branch.Gap(
                        compare.path("behindBy").asInt(),
                        compare.path("aheadBy").asInt()))
                : Optional.empty();
    }

    /** The {@code branches} with how far each is from the default branch, asked in one query for those without it. */
    private List<Branch> withGaps(RepoRef repo, String defaultBranch, List<Branch> branches) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("base", defaultBranch);
        StringBuilder parameters = new StringBuilder("$owner: String!, $name: String!, $base: String!");
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < branches.size(); index++) {
            if (branches.get(index).gap().isEmpty()) {
                variables.put("b" + index, "refs/heads/" + branches.get(index).name());
                parameters.append(", $b%d: String!".formatted(index));
                fields.append(" b%1$d: ref(qualifiedName: $b%1$d) { %2$s }".formatted(index, COMPARE_FIELD));
            }
        }
        if (fields.isEmpty()) {
            return branches;
        }
        // A branch deleted meanwhile, or one GitHub cannot compare, is listed without the counts
        JsonNode found = partial(
                        "query(" + parameters + ") { repository(owner: $owner, name: $name) {" + fields + " } }",
                        variables)
                .path("repository");
        List<Branch> compared = new ArrayList<>();
        for (int index = 0; index < branches.size(); index++) {
            Branch branch = branches.get(index);
            JsonNode ref = found.path("b" + index);
            compared.add(branch.gap().isPresent() ? branch : new Branch(branch.name(), gap(ref)));
        }
        return compared;
    }

    /**
     * Blocking. The first {@link #PAGE_LIMIT} tags of a repository on GitHub, the newest first, each with the commit it
     * points to. REST's {@code /tags} has no order by date.
     */
    public Tag.Page tags(RepoRef repo) throws IOException {
        TagPage page = tags(repo, Optional.empty());
        return new Tag.Page(page.tags(), page.next().isPresent());
    }

    /**
     * One page of a repository's tags, the newest first.
     *
     * @param next the cursor of the page after it, empty on the last one
     */
    public record TagPage(List<Tag> tags, Optional<String> next) {

        public TagPage {
            tags = List.copyOf(tags);
        }
    }

    /** Blocking. The {@link #PAGE_LIMIT} tags after the cursor {@code after}, or the first ones. */
    public TagPage tags(RepoRef repo, Optional<String> after) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("limit", PAGE_LIMIT);
        variables.put("after", after.orElse(null));
        JsonNode refs = graphql("""
                        query($owner: String!, $name: String!, $limit: Int!, $after: String) {
                          repository(owner: $owner, name: $name) {
                            refs(refPrefix: "refs/tags/", first: $limit, after: $after,
                                 orderBy: {field: TAG_COMMIT_DATE, direction: DESC}) {
                              pageInfo { hasNextPage endCursor }
                              nodes {
                                name
                                target {
                                  __typename
                                  oid
                                  ... on Commit { committedDate }
                                  ... on Tag { tagger { date } target { oid } }
                                }
                              }
                            }
                          }
                        }""", variables).path("data").path("repository").path("refs");
        List<Tag> tags = new ArrayList<>();
        refs.path("nodes").forEach(node -> {
            String name = text(node, "name");
            JsonNode target = node.path("target");
            boolean annotated = text(target, "__typename").equals("Tag");
            String commit = annotated ? text(target.path("target"), "oid") : text(target, "oid");
            if (name.isBlank() || commit.isBlank()) {
                return;
            }
            JsonNode dated = annotated ? target.path("tagger") : target;
            String field = annotated ? "date" : "committedDate";
            Optional<Instant> date = dated.hasNonNull(field)
                    ? Optional.of(instant(dated, field)).filter(time -> !time.equals(Instant.EPOCH))
                    : Optional.empty();
            tags.add(Tag.onGitHub(name, commit, date, annotated));
        });
        JsonNode info = refs.path("pageInfo");
        return new TagPage(
                tags,
                Optional.of(text(info, "endCursor"))
                        .filter(cursor -> info.path("hasNextPage").asBoolean(false)));
    }

    /** Blocking. Whether GitHub has a tag named exactly {@code name}: its ref answers 404 when the name is free. */
    public boolean tagExists(RepoRef repo, String name) throws IOException {
        String path = "/repos/" + repo.fullName() + "/git/ref/tags/" + refPath(name);
        GitHubHttp.Response response = http.get(path);
        if (response.status() == 404) {
            return false;
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        return true;
    }

    /** Blocking. The commit at the head of {@code branch}. */
    public Commit headCommit(RepoRef repo, String branch) throws IOException {
        return commit(send("GET", "/repos/" + repo.fullName() + "/commits/" + ref(branch), null));
    }

    /**
     * Blocking. Creates the tag {@code name} on GitHub, on {@code sha}: an annotated tag when {@code message} is given
     * (a tag object, signed by the token's user, then the ref to it), otherwise a lightweight one (the ref alone).
     * GitHub refuses a name it has, a token that cannot write the contents, or a rule that protects the tag.
     */
    public void createTag(RepoRef repo, String name, String sha, Optional<String> message) throws IOException {
        String base = "/repos/" + repo.fullName() + "/git";
        String target = sha;
        if (message.isPresent()) {
            ObjectNode tag = JSON.createObjectNode();
            tag.put("tag", name);
            tag.put("message", message.get());
            tag.put("object", sha);
            tag.put("type", "commit");
            target = text(posted(base + "/tags", tag), "sha");
        }
        ObjectNode ref = JSON.createObjectNode();
        ref.put("ref", "refs/tags/" + name);
        ref.put("sha", target);
        posted(base + "/refs", ref);
    }

    /** A POST whose answer is read; a refusal carries GitHub's first reason. */
    private JsonNode posted(String path, ObjectNode body) throws IOException {
        GitHubHttp.Response response =
                http.exchange(http.token(), "POST", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            String detail = validationDetail(response);
            IOException failure = GitHubHttp.failure(response, path);
            throw detail.isEmpty() ? failure : new IOException(failure.getMessage() + ": " + detail);
        }
        return response.json();
    }

    /** A ref name in a path: each part encoded, the slashes between them kept. */
    private static String refPath(String name) {
        return Arrays.stream(name.split("/", -1)).map(GitHubHttp::segment).collect(Collectors.joining("/"));
    }

    private static Commit commit(JsonNode node) {
        JsonNode commit = node.path("commit");
        String message = text(commit, "message");
        String login = text(node.path("author"), "login");
        return new Commit(
                text(node, "sha"),
                headline(message),
                login.isEmpty() ? text(commit.path("author"), "name") : login,
                instant(commit.path("author"), "date"),
                Signature.of(commit.path("verification")),
                commit.path("comment_count").asInt(0),
                parents(node),
                body(message));
    }

    /** The first line of a commit message. */
    private static String headline(String message) {
        String text = message.strip();
        int end = text.indexOf('\n');
        return (end < 0 ? text : text.substring(0, end)).strip();
    }

    /** What a commit message says after its first line. */
    private static String body(String message) {
        String text = message.strip();
        int end = text.indexOf('\n');
        return end < 0 ? "" : text.substring(end).strip();
    }

    /** The full hashes of a commit's parents, the first parent first. */
    private static List<String> parents(JsonNode node) {
        List<String> parents = new ArrayList<>();
        node.path("parents").forEach(parent -> parents.add(text(parent, "sha")));
        return parents.stream().filter(parent -> !parent.isEmpty()).toList();
    }

    /**
     * Blocking. Every issue the pull request closes when it merges, from a closing keyword or a link made by hand. Only
     * GraphQL lists them.
     */
    public List<Linked> closingIssues(RepoRef repo, int number) throws IOException {
        List<Linked> links = new ArrayList<>();
        connection(repo, number, "pullRequest", "closingIssuesReferences", "", null, LINKED_FIELDS)
                .forEach(node -> linkOf(node, WorkItem.Kind.ISSUE, Linked.Relation.CLOSES)
                        .ifPresent(links::add));
        return links;
    }

    /**
     * Blocking. What J lists from the pull request: the issues it closes, then the pull requests and issues that mention
     * it, as GitHub's timeline shows them.
     */
    public List<Linked> pullLinks(RepoRef repo, int number) throws IOException {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<Linked>> closing = pool.submit(() -> closingIssues(repo, number));
            Future<List<JsonNode>> timeline = pool.submit(() ->
                    connection(repo, number, "pullRequest", "timelineItems", MENTION_ARGUMENTS, null, MENTION_FIELDS));
            return Linked.merged(GitHubHttp.join(closing), mentionsOf(repo, number, GitHubHttp.join(timeline)));
        }
    }

    /**
     * The items that mention #{@code number} from the events of its timeline, each once and in the order GitHub gave,
     * without the item itself.
     */
    private static List<Linked> mentionsOf(RepoRef repo, int number, List<JsonNode> events) {
        List<Linked> links = new ArrayList<>();
        for (JsonNode event : events) {
            either(event.path("source"), Linked.Relation.MENTIONED_IN)
                    .filter(item -> !(item.repo().equals(repo) && item.number() == number))
                    .ifPresent(links::add);
        }
        return Linked.merged(List.of(), links);
    }

    /**
     * Blocking. The pull requests and issues behind short references, such as {@code #12} or {@code owner/name#12},
     * each as one a conversation mentions: the first {@link #MENTIONS_LIMIT}, in one GraphQL query. A reference to
     * nothing GitHub shows the user, or to a discussion, is left out. Read-only.
     */
    public List<Linked> mentioned(List<ItemRef> references) throws IOException {
        List<ItemRef> asked =
                references.stream().distinct().limit(MENTIONS_LIMIT).toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        ObjectNode variables = JSON.createObjectNode();
        StringBuilder parameters = new StringBuilder();
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < asked.size(); index++) {
            ItemRef reference = asked.get(index);
            variables.put("o" + index, reference.repo().owner());
            variables.put("n" + index, reference.repo().name());
            variables.put("k" + index, reference.number());
            parameters
                    .append(index == 0 ? "" : ", ")
                    .append("$o")
                    .append(index)
                    .append(": String!, $n")
                    .append(index)
                    .append(": String!, $k")
                    .append(index)
                    .append(": Int!");
            fields.append(" m")
                    .append(index)
                    .append(": repository(owner: $o")
                    .append(index)
                    .append(", name: $n")
                    .append(index)
                    .append(") { issueOrPullRequest(number: $k")
                    .append(index)
                    .append(") { ")
                    .append(EITHER_FIELDS)
                    .append(" } }");
        }
        JsonNode data = partial("query(" + parameters + ") {" + fields + " }", variables);
        List<Linked> links = new ArrayList<>();
        for (int index = 0; index < asked.size(); index++) {
            either(data.path("m" + index).path("issueOrPullRequest"), Linked.Relation.MENTIONS)
                    .ifPresent(links::add);
        }
        return links;
    }

    /** Branches asked in one GraphQL query of {@link #branchPulls}: each is one aliased field. */
    static final int BRANCH_PULLS_CHUNK = 40;

    /** The most branches {@link #branchPulls} asks about, so a clone with thousands of remote branches stays cheap. */
    public static final int BRANCH_PULLS_LIMIT = 400;

    /**
     * Blocking. The latest pull request from each branch, by its head branch's name, in any of {@code repos}: the
     * repository and, for a fork, its parent. Only one whose head lives under one of {@code owners} counts, so another
     * person's {@code patch-1} is not taken for the clone's; with no owner, any counts. A branch with none is left out.
     * One GraphQL query per {@link #BRANCH_PULLS_CHUNK} branches and repository, side by side. Read-only.
     */
    public List<BranchPull> branchPulls(List<RepoRef> repos, List<String> branches, Set<String> owners)
            throws IOException {
        List<String> asked =
                branches.stream().distinct().limit(BRANCH_PULLS_LIMIT).toList();
        Set<String> allowed =
                owners.stream().map(owner -> owner.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        Map<String, BranchPull> latest = new LinkedHashMap<>();
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<List<BranchPull>>> reads = new ArrayList<>();
            for (RepoRef repo : repos.stream().distinct().toList()) {
                for (int from = 0; from < asked.size(); from += BRANCH_PULLS_CHUNK) {
                    List<String> chunk = asked.subList(from, Math.min(asked.size(), from + BRANCH_PULLS_CHUNK));
                    reads.add(pool.submit(() -> GitHubHttp.limited(slots, () -> branchPullsOf(repo, chunk, allowed))));
                }
            }
            // Merged in the order they were asked, whichever answered first
            for (List<BranchPull> read : GitHubHttp.joinAll(pool, reads)) {
                for (BranchPull pull : read) {
                    latest.merge(pull.branch(), pull, (one, other) -> newer(one, other));
                }
            }
        }
        return List.copyOf(latest.values());
    }

    /** An open pull request comes before a closed one, then the more recent. */
    private static BranchPull newer(BranchPull one, BranchPull other) {
        if ((one.state() == WorkItem.State.OPEN) != (other.state() == WorkItem.State.OPEN)) {
            return one.state() == WorkItem.State.OPEN ? one : other;
        }
        return other.at().isAfter(one.at()) ? other : one;
    }

    private List<BranchPull> branchPullsOf(RepoRef repo, List<String> branches, Set<String> owners) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        StringBuilder parameters = new StringBuilder("$owner: String!, $name: String!");
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < branches.size(); index++) {
            variables.put("b" + index, branches.get(index));
            parameters.append(", $b").append(index).append(": String!");
            fields.append(" p")
                    .append(index)
                    .append(": pullRequests(headRefName: $b")
                    .append(index)
                    .append(", first: " + BRANCH_PULLS_READ
                            + ", orderBy: {field: CREATED_AT, direction: DESC}) { nodes {"
                            + " number title state mergedAt closedAt createdAt baseRefName headRefOid"
                            + " headRepositoryOwner { login } } }");
        }
        JsonNode repository = graphql(
                        "query(" + parameters + ") { repository(owner: $owner, name: $name) {" + fields + " } }",
                        variables)
                .path("data")
                .path("repository");
        List<BranchPull> found = new ArrayList<>();
        for (int index = 0; index < branches.size(); index++) {
            String branch = branches.get(index);
            JsonNode nodes = repository.path("p" + index).path("nodes");
            Optional<BranchPull> best = nodes.valueStream()
                    .map(node -> branchPull(repo, branch, node))
                    .filter(pull -> owned(pull, owners))
                    .reduce(PullClient::newer);
            if (best.isEmpty() && nodes.size() == BRANCH_PULLS_READ) {
                // A name many forks use, such as patch-1: the clone's own may be older than the ones read
                best = ownBranchPull(repo, branch, owners);
            }
            best.ifPresent(found::add);
        }
        return found;
    }

    /** The latest pull requests of one branch name that are read, whoever they come from. */
    private static final int BRANCH_PULLS_READ = 5;

    private static boolean owned(BranchPull pull, Set<String> owners) {
        return owners.isEmpty() || owners.contains(pull.headOwner().toLowerCase(Locale.ROOT));
    }

    private static BranchPull branchPull(RepoRef repo, String branch, JsonNode node) {
        WorkItem.State state = switch (text(node, "state")) {
            case "MERGED" -> WorkItem.State.MERGED;
            case "CLOSED" -> WorkItem.State.CLOSED;
            default -> WorkItem.State.OPEN;
        };
        Instant at = switch (state) {
            case MERGED -> instant(node, "mergedAt");
            case CLOSED -> instant(node, "closedAt");
            case OPEN -> instant(node, "createdAt");
        };
        return new BranchPull(
                branch,
                repo,
                node.path("number").asInt(),
                text(node, "title"),
                state,
                text(node, "baseRefName"),
                text(node, "headRefOid"),
                text(node.path("headRepositoryOwner"), "login"),
                at);
    }

    /** The latest pull request whose head is {@code branch} of one of {@code owners}: REST filters on the owner. */
    private Optional<BranchPull> ownBranchPull(RepoRef repo, String branch, Set<String> owners) throws IOException {
        List<BranchPull> found = new ArrayList<>();
        for (String owner : owners) {
            JsonNode listed = send(
                    "GET",
                    "/repos/" + repo.fullName() + "/pulls?state=all&per_page=" + BRANCH_PULLS_READ + "&head="
                            + GitHubHttp.segment(owner + ":" + branch),
                    null);
            for (JsonNode node : listed) {
                PullRequest pull = pullRequest(repo, node);
                found.add(new BranchPull(
                        branch,
                        repo,
                        pull.number(),
                        pull.title(),
                        pull.state(),
                        pull.base(),
                        pull.headSha(),
                        text(node.path("head").path("user"), "login"),
                        instant(
                                node,
                                switch (pull.state()) {
                                    case MERGED -> "merged_at";
                                    case CLOSED -> "closed_at";
                                    case OPEN -> "created_at";
                                })));
            }
        }
        return found.stream().reduce(PullClient::newer);
    }

    /** An issue or a pull request read with {@link #EITHER_FIELDS}, or empty when it is neither. */
    private static Optional<Linked> either(JsonNode node, Linked.Relation relation) {
        return switch (text(node, "__typename")) {
            case "Issue" -> linkOf(node, WorkItem.Kind.ISSUE, relation);
            case "PullRequest" -> linkOf(node, WorkItem.Kind.PULL_REQUEST, relation);
            default -> Optional.empty();
        };
    }

    /**
     * Blocking. What GitHub links to the issue: its parent, its sub-issues, the issues it is blocked by and the ones it
     * blocks, the issue it was closed as a duplicate of, the pull requests that close it, open, merged or closed, then
     * the pull requests and issues that mention it, as GitHub's timeline shows them.
     * All of them: one query reads the first {@link #LINKED_LIMIT} of each kind, and a kind with more reads the rest
     * after it.
     */
    public List<Linked> issueLinks(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        variables.put("limit", LINKED_LIMIT);
        String page = "(first: $limit) { pageInfo { hasNextPage endCursor } nodes { " + LINKED_FIELDS + " } }";
        JsonNode item = graphql(
                        "query($owner: String!, $name: String!, $number: Int!, $limit: Int!) {"
                                + " repository(owner: $owner, name: $name) { item: issue(number: $number) {"
                                + " parent { " + LINKED_FIELDS + " }"
                                + " subIssues" + page
                                + " blockedBy" + page
                                + " blocking" + page
                                + " duplicateOf { " + LINKED_FIELDS + " }"
                                + " closedByPullRequestsReferences"
                                + page.replace("(first: $limit)", "(first: $limit, includeClosedPrs: true)")
                                + " timelineItems"
                                + page.replace("(first: $limit)", "(first: $limit" + MENTION_ARGUMENTS + ")")
                                        .replace(LINKED_FIELDS, MENTION_FIELDS)
                                + " } } }",
                        variables)
                .path("data")
                .path("repository")
                .path("item");
        List<Linked> links = new ArrayList<>();
        linkOf(item.path("parent"), WorkItem.Kind.ISSUE, Linked.Relation.PARENT).ifPresent(links::add);
        for (var kind : List.of(
                Map.entry("subIssues", Linked.Relation.SUB_ISSUE),
                Map.entry("blockedBy", Linked.Relation.BLOCKED_BY),
                Map.entry("blocking", Linked.Relation.BLOCKING))) {
            connection(repo, number, "issue", kind.getKey(), "", item.path(kind.getKey()), LINKED_FIELDS)
                    .forEach(node ->
                            linkOf(node, WorkItem.Kind.ISSUE, kind.getValue()).ifPresent(links::add));
        }
        linkOf(item.path("duplicateOf"), WorkItem.Kind.ISSUE, Linked.Relation.DUPLICATE_OF)
                .ifPresent(links::add);
        connection(
                        repo,
                        number,
                        "issue",
                        "closedByPullRequestsReferences",
                        ", includeClosedPrs: true",
                        item.path("closedByPullRequestsReferences"),
                        LINKED_FIELDS)
                .forEach(node -> linkOf(node, WorkItem.Kind.PULL_REQUEST, Linked.Relation.CLOSED_BY)
                        .ifPresent(links::add));
        return Linked.merged(
                links,
                mentionsOf(
                        repo,
                        number,
                        connection(
                                repo,
                                number,
                                "issue",
                                "timelineItems",
                                MENTION_ARGUMENTS,
                                item.path("timelineItems"),
                                MENTION_FIELDS)));
    }

    /**
     * Blocking. Every node of one connection of a pull request or an issue ({@code item} names which), page after page
     * from {@code read}, its first page when one query read it already: GraphQL gives a cursor to the next page only
     * once the one before is in. Up to {@link #LINKED_PAGES} pages, each node with {@code fields}.
     */
    private List<JsonNode> connection(
            RepoRef repo, int number, String item, String field, String arguments, JsonNode read, String fields)
            throws IOException {
        List<JsonNode> nodes = new ArrayList<>();
        JsonNode page = read;
        String cursor = null;
        for (int count = 0; count < LINKED_PAGES; count++) {
            if (page == null) {
                ObjectNode variables = GitHubHttp.variables(repo);
                variables.put("number", number);
                variables.put("limit", LINKED_LIMIT);
                if (cursor == null) {
                    variables.putNull("after");
                } else {
                    variables.put("after", cursor);
                }
                page = graphql(
                                "query($owner: String!, $name: String!, $number: Int!, $limit: Int!, $after: String) {"
                                        + " repository(owner: $owner, name: $name) { item: " + item
                                        + "(number: $number) { links: " + field
                                        + "(first: $limit, after: $after" + arguments
                                        + ") { pageInfo { hasNextPage endCursor } nodes { " + fields
                                        + " } } } } }",
                                variables)
                        .path("data")
                        .path("repository")
                        .path("item")
                        .path("links");
            }
            page.path("nodes").forEach(nodes::add);
            JsonNode info = page.path("pageInfo");
            String next = info.path("endCursor").asText("");
            if (!info.path("hasNextPage").asBoolean(false) || next.isEmpty()) {
                break;
            }
            cursor = next;
            page = null;
        }
        return nodes;
    }

    /** One linked item, or empty when the node is missing or broken. */
    private static Optional<Linked> linkOf(JsonNode node, WorkItem.Kind kind, Linked.Relation relation) {
        Optional<RepoRef> owner = RepoRef.parse(text(node.path("repository"), "nameWithOwner"));
        int number = node.path("number").asInt(0);
        if (owner.isEmpty() || number <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Linked(
                kind,
                owner.get(),
                number,
                text(node, "title"),
                switch (text(node, "state")) {
                    case "MERGED" -> WorkItem.State.MERGED;
                    case "CLOSED" -> WorkItem.State.CLOSED;
                    default -> WorkItem.State.OPEN;
                },
                text(node, "url"),
                relation));
    }

    /** Blocking. The files one commit changes, with their patches, in GitHub's order. */
    public List<FileDiff> commitFiles(RepoRef repo, String sha) throws IOException {
        return commit(repo, sha).files();
    }

    /** One commit as GitHub's commit page shows it: what it says about the commit, and the files it changes. */
    public record CommitRead(CommitDetail detail, List<FileDiff> files) {

        public CommitRead {
            files = List.copyOf(files);
        }
    }

    /**
     * Blocking. One commit, in the single read GitHub answers with everything: its message, its author and committer,
     * its parents, its signature and its files with their patches, in GitHub's order: the first {@link
     * #COMMIT_FILE_LIMIT}.
     */
    public CommitRead commit(RepoRef repo, String sha) throws IOException {
        JsonNode node = send(
                "GET",
                "/repos/" + repo.fullName() + "/commits/" + URLEncoder.encode(sha, StandardCharsets.UTF_8),
                null);
        return new CommitRead(commitDetail(node), fileDiffs(node.path("files")));
    }

    static CommitDetail commitDetail(JsonNode node) {
        JsonNode commit = node.path("commit");
        return new CommitDetail(
                text(node, "sha"),
                text(commit, "message"),
                person(commit.path("author"), node.path("author")),
                person(commit.path("committer"), node.path("committer")),
                parents(node),
                Signature.of(commit.path("verification")));
    }

    private static CommitDetail.Person person(JsonNode git, JsonNode account) {
        return new CommitDetail.Person(
                text(git, "name"), text(git, "email"), text(account, "login"), instant(git, "date"));
    }

    /**
     * Blocking. The checks of one commit and the pull requests that contain it, read side by side. Neither throws: a
     * token that cannot read one still gets the other, and the failure is in the answer.
     */
    public CommitChecks commitChecks(RepoRef repo, String sha) {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Checks> checks = pool.submit(() -> checks(repo, sha));
            Future<List<CommitChecks.Pull>> pulls = pool.submit(() -> commitPulls(repo, sha));
            Checks read;
            try {
                read = GitHubHttp.join(checks);
            } catch (IOException failure) {
                read = new Checks(List.of(), Optional.of(reasonOf(failure)));
            }
            try {
                return new CommitChecks(read, GitHubHttp.join(pulls), Optional.empty());
            } catch (IOException failure) {
                String message = failure.getMessage();
                return new CommitChecks(
                        read,
                        List.of(),
                        Optional.of(
                                message == null || message.isBlank()
                                        ? "GitHub could not list the pull requests"
                                        : message));
            }
        }
    }

    /** The first hundred pull requests GitHub associates with a commit: plenty for one commit. */
    private List<CommitChecks.Pull> commitPulls(RepoRef repo, String sha) throws IOException {
        JsonNode answer = send(
                "GET",
                "/repos/" + repo.fullName() + "/commits/" + URLEncoder.encode(sha, StandardCharsets.UTF_8)
                        + "/pulls?per_page=100",
                null);
        List<CommitChecks.Pull> pulls = new ArrayList<>();
        answer.forEach(node -> pulls.add(new CommitChecks.Pull(
                node.path("number").asInt(0),
                text(node, "title"),
                !text(node, "merged_at").isEmpty()
                        ? WorkItem.State.MERGED
                        : "closed".equals(text(node, "state")) ? WorkItem.State.CLOSED : WorkItem.State.OPEN)));
        return pulls.stream().filter(pull -> pull.number() > 0).toList();
    }

    private static List<FileDiff> fileDiffs(JsonNode files) {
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

    /** Pages of review threads read at most: ten thousand threads, so in practice all of them. */
    static final int THREAD_PAGES = 100;

    private static final String REVIEW_THREADS =
            "query($owner: String!, $name: String!, $number: Int!, $after: String) {"
                    + " repository(owner: $owner, name: $name) { pullRequest(number: $number) {"
                    + " reviewThreads(first: 100, after: $after) { pageInfo { hasNextPage endCursor } nodes {"
                    + " id path isResolved isOutdated diffSide line startLine originalLine"
                    + " comments(first: 100) { nodes { databaseId author { login } body createdAt"
                    + " originalCommit { oid } } } } } } } }";

    /**
     * Blocking. Every review thread of a pull request, with its comments: only GraphQL says whether a thread is resolved
     * or outdated. A thread's first hundred comments are read.
     */
    public List<ReviewThread> reviewThreads(RepoRef repo, int number) throws IOException {
        List<ReviewThread> threads = new ArrayList<>();
        String cursor = null;
        for (int page = 0; page < THREAD_PAGES; page++) {
            ObjectNode variables = GitHubHttp.variables(repo);
            variables.put("number", number);
            if (cursor == null) {
                variables.putNull("after");
            } else {
                variables.put("after", cursor);
            }
            JsonNode connection = graphql(REVIEW_THREADS, variables)
                    .path("data")
                    .path("repository")
                    .path("pullRequest")
                    .path("reviewThreads");
            connection.path("nodes").forEach(node -> threads.add(reviewThread(node)));
            JsonNode info = connection.path("pageInfo");
            String next = info.path("endCursor").asText("");
            if (!info.path("hasNextPage").asBoolean(false) || next.isEmpty()) {
                break;
            }
            cursor = next;
        }
        return threads;
    }

    private static ReviewThread reviewThread(JsonNode node) {
        List<ReviewThread.Note> notes = new ArrayList<>();
        node.path("comments")
                .path("nodes")
                .forEach(comment -> notes.add(new ReviewThread.Note(
                        comment.path("databaseId").asLong(0),
                        text(comment.path("author"), "login"),
                        instant(comment, "createdAt"),
                        text(comment, "body"))));
        String commit = node.path("comments")
                .path("nodes")
                .path(0)
                .path("originalCommit")
                .path("oid")
                .asText("");
        return new ReviewThread(
                text(node, "id"),
                text(node, "path"),
                node.path("isResolved").asBoolean(false),
                node.path("isOutdated").asBoolean(false),
                "LEFT".equals(text(node, "diffSide")),
                node.path("line").asInt(0),
                node.path("startLine").asInt(0),
                node.path("originalLine").asInt(0),
                commit.isEmpty() ? Optional.empty() : Optional.of(commit),
                notes);
    }

    /**
     * Where a new review comment goes: the last line of the range on its side, and its first line when the range has
     * more than one.
     *
     * @param left whether {@code line} is on the old side of the diff
     * @param startLine 0 for a comment on one line
     */
    public record DiffLines(String path, boolean left, int line, boolean startLeft, int startLine) {}

    /**
     * Blocking. Posts a review comment at once, outside any pending review: on the lines of {@code at} in the diff of
     * the pull request at {@code commitId}, its head or one of its commits. GitHub refuses lines that are not in that
     * diff. Nothing else changes.
     */
    public void reviewComment(RepoRef repo, int number, String commitId, DiffLines at, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        body.put("commit_id", commitId);
        body.put("path", at.path());
        body.put("line", at.line());
        body.put("side", at.left() ? "LEFT" : "RIGHT");
        if (at.startLine() > 0) {
            body.put("start_line", at.startLine());
            body.put("start_side", at.startLeft() ? "LEFT" : "RIGHT");
        }
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/comments", body);
    }

    /** Blocking. Every comment on a commit, on the whole commit or on a line of its diff, oldest first. */
    public List<CommitComment> commitComments(RepoRef repo, String sha) throws IOException {
        JsonNode nodes = http.every(commitCommentsPath(repo, sha), COMMENTS_LIMIT, COMMENTS_PAGES);
        List<CommitComment> comments = new ArrayList<>();
        nodes.forEach(node -> comments.add(commitComment(node)));
        comments.sort(Comparator.comparing(CommitComment::createdAt));
        return comments;
    }

    /**
     * Blocking. Adds a comment to a commit: on the whole commit when {@code place} is empty, otherwise on the line at
     * that {@code position} of the file's patch, the only way GitHub places a new commit comment. Nothing else changes.
     *
     * @return the comment as GitHub made it
     */
    public CommitComment commentOnCommit(RepoRef repo, String sha, String text, Optional<CommitComment.Place> place)
            throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        place.ifPresent(line -> {
            body.put("path", line.path());
            body.put("position", line.position());
        });
        return commitComment(send("POST", commitCommentsPath(repo, sha), body));
    }

    /** Blocking. Replaces the text of one comment on a commit: GitHub lets only its author do so. */
    public void editCommitComment(RepoRef repo, long id, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        send("PATCH", "/repos/" + repo.fullName() + "/comments/" + id, body);
    }

    /** Blocking. Deletes one comment on a commit: GitHub lets its author, and the repository's admins, do so. */
    public void deleteCommitComment(RepoRef repo, long id) throws IOException {
        send("DELETE", "/repos/" + repo.fullName() + "/comments/" + id, null);
    }

    /** Blocking. Changes the text of one review comment: GitHub lets only its author do so. */
    public void editReviewComment(RepoRef repo, long id, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        send("PATCH", "/repos/" + repo.fullName() + "/pulls/comments/" + id, body);
    }

    /**
     * Blocking. Deletes one review comment: GitHub lets its author, and the repository's admins, do so. A thread whose
     * last comment goes is gone.
     */
    public void deleteReviewComment(RepoRef repo, long id) throws IOException {
        send("DELETE", "/repos/" + repo.fullName() + "/pulls/comments/" + id, null);
    }

    /**
     * Blocking. Replies in a review thread at once, outside any pending review: {@code commentId} is the thread's first
     * comment, as GitHub wants it.
     */
    public void replyToReviewComment(RepoRef repo, int number, long commentId, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A reply cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/comments/" + commentId + "/replies", body);
    }

    /** Blocking. Resolves a review thread, or unresolves it: REST has no call for either. */
    public void resolveReviewThread(String threadId, boolean resolve) throws IOException {
        String mutation = resolve ? "resolveReviewThread" : "unresolveReviewThread";
        graphql(
                "mutation($id: ID!) { " + mutation + "(input: {threadId: $id}) { thread { isResolved } } }",
                Map.of("id", threadId));
    }

    /** Pages of a pull request's files read for their viewed state: GitHub lists 3000 files at most. */
    static final int VIEWED_PAGES = 30;

    private static final String VIEWED_FILES = "query($owner: String!, $name: String!, $number: Int!, $after: String) {"
            + " repository(owner: $owner, name: $name) { pullRequest(number: $number) { id"
            + " files(first: 100, after: $after) { pageInfo { hasNextPage endCursor }"
            + " nodes { path viewerViewedState } } } } }";

    /** Blocking. Which files of a pull request the signed-in user marked as viewed: only GraphQL says. */
    public ViewedFiles viewedFiles(RepoRef repo, int number) throws IOException {
        Map<String, ViewedFiles.State> files = new LinkedHashMap<>();
        String pullId = "";
        String cursor = null;
        for (int page = 0; page < VIEWED_PAGES; page++) {
            ObjectNode variables = GitHubHttp.variables(repo);
            variables.put("number", number);
            if (cursor == null) {
                variables.putNull("after");
            } else {
                variables.put("after", cursor);
            }
            JsonNode pull = graphql(VIEWED_FILES, variables)
                    .path("data")
                    .path("repository")
                    .path("pullRequest");
            pullId = text(pull, "id");
            JsonNode connection = pull.path("files");
            connection
                    .path("nodes")
                    .forEach(node ->
                            files.put(text(node, "path"), ViewedFiles.State.of(text(node, "viewerViewedState"))));
            JsonNode info = connection.path("pageInfo");
            String next = info.path("endCursor").asText("");
            if (!info.path("hasNextPage").asBoolean(false) || next.isEmpty()) {
                break;
            }
            cursor = next;
        }
        if (pullId.isEmpty()) {
            throw new IOException("GitHub did not give the pull request #" + number);
        }
        return new ViewedFiles(pullId, files);
    }

    /** Blocking. Marks a file of a pull request as viewed by the signed-in user, or unmarks it: only they see it. */
    public void markFileViewed(String pullId, String path, boolean viewed) throws IOException {
        String mutation = viewed ? "markFileAsViewed" : "unmarkFileAsViewed";
        graphql(
                "mutation($id: ID!, $path: String!) { " + mutation
                        + "(input: {pullRequestId: $id, path: $path}) { clientMutationId } }",
                Map.of("id", pullId, "path", path));
    }

    /** A line comment sent with a review: where it goes, and its text. */
    public record DraftComment(DiffLines at, String body) {}

    /**
     * Blocking. Submits a review of the pull request at {@code commitId}, with its summary and its line comments, in
     * one call: GitHub makes the review and its threads together, or none of them.
     */
    public void submitReview(
            RepoRef repo, int number, String commitId, ReviewEvent event, String text, List<DraftComment> comments)
            throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("commit_id", commitId);
        body.put("event", event.name());
        if (text != null && !text.isBlank()) {
            body.put("body", text);
        }
        if (!comments.isEmpty()) {
            var list = body.putArray("comments");
            for (DraftComment comment : comments) {
                ObjectNode node = list.addObject();
                DiffLines at = comment.at();
                node.put("path", at.path());
                node.put("body", comment.body());
                node.put("line", at.line());
                node.put("side", at.left() ? "LEFT" : "RIGHT");
                if (at.startLine() > 0) {
                    node.put("start_line", at.startLine());
                    node.put("start_side", at.startLeft() ? "LEFT" : "RIGHT");
                }
            }
        }
        send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", body);
    }

    private static String commitCommentsPath(RepoRef repo, String sha) {
        return "/repos/" + repo.fullName() + "/commits/" + URLEncoder.encode(sha, StandardCharsets.UTF_8) + "/comments";
    }

    private static CommitComment commitComment(JsonNode node) {
        String path = text(node, "path");
        Optional<CommitComment.Place> place = path.isEmpty()
                ? Optional.empty()
                : Optional.of(new CommitComment.Place(
                        path, node.path("position").asInt(0), node.path("line").asInt(0)));
        return new CommitComment(
                node.path("id").asLong(0), author(node), instant(node, "created_at"), text(node, "body"), place);
    }

    /** The repository's labels in GitHub's order, and GitHub's colour of each, as {@code 0xRRGGBB}. */
    public record RepoLabels(List<String> names, Map<String, Integer> colors) {

        public RepoLabels {
            names = List.copyOf(names);
            colors = Map.copyOf(colors);
        }
    }

    /** Pages of labels read at most: {@value} pages of {@link #PAGE_LIMIT} is far more than any repository has. */
    static final int LABEL_PAGES = 20;

    /** Blocking. Every label of the repository, up to {@link #LABEL_PAGES} pages, in GitHub's order, with colours. */
    public RepoLabels labels(RepoRef repo) throws IOException {
        JsonNode labels = http.every("/repos/" + repo.fullName() + "/labels", PAGE_LIMIT, LABEL_PAGES);
        return new RepoLabels(names(labels), colors(labels));
    }

    /** The longest label name GitHub accepts. */
    public static final int LABEL_NAME_LIMIT = 50;

    /**
     * Blocking. Creates the label {@code name} in the repository, in the colour GitHub picks, and gives it back as GitHub
     * stored it. Needs push access; nothing else changes.
     */
    public RepoLabels createLabel(RepoRef repo, String name) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("name", name);
        String path = "/repos/" + repo.fullName() + "/labels";
        GitHubHttp.Response response =
                http.exchange(http.token(), "POST", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            ArrayNode created = JSON.createArrayNode();
            created.add(response.json());
            return new RepoLabels(names(created), colors(created));
        }
        if (response.status() == 422) {
            throw new IOException(
                    repo.fullName() + " already has a label named " + name + ", or GitHub refused the name");
        }
        throw labelFailure(response, path, repo);
    }

    /**
     * Blocking. Deletes the label {@code name} from the repository: GitHub takes it off every issue and pull request
     * that carries it. Needs push access.
     */
    public void deleteLabel(RepoRef repo, String name) throws IOException {
        String path = "/repos/" + repo.fullName() + "/labels/" + GitHubHttp.segment(name);
        GitHubHttp.Response response =
                http.exchange(http.token(), "DELETE", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            return;
        }
        if (response.status() == 404) {
            throw new IOException(repo.fullName() + " has no label named " + name + " any more");
        }
        throw labelFailure(response, path, repo);
    }

    private static IOException labelFailure(GitHubHttp.Response response, String path, RepoRef repo) {
        return response.status() == 403
                ? new IOException("Changing the labels of " + repo.fullName() + " needs push access")
                : GitHubHttp.failure(response, path);
    }

    /** How many issues and pull requests carry a label: open ones, then closed or merged ones. */
    public record LabelUses(int open, int closed) {

        public int total() {
            return open + closed;
        }
    }

    /** Blocking. How many issues and pull requests carry the label {@code name}, in one GraphQL read. */
    public LabelUses labelUses(RepoRef repo, String name) throws IOException {
        JsonNode label = graphql("""
                        query($owner: String!, $name: String!, $label: String!) {
                          repository(owner: $owner, name: $name) {
                            label(name: $label) {
                              openIssues: issues(states: OPEN) { totalCount }
                              closedIssues: issues(states: CLOSED) { totalCount }
                              openPulls: pullRequests(states: OPEN) { totalCount }
                              closedPulls: pullRequests(states: [CLOSED, MERGED]) { totalCount }
                            }
                          }
                        }""", Map.of("owner", repo.owner(), "name", repo.name(), "label", name))
                .path("data")
                .path("repository")
                .path("label");
        if (!label.isObject()) {
            throw new IOException(repo.fullName() + " has no label named " + name);
        }
        return new LabelUses(
                count(label, "openIssues") + count(label, "openPulls"),
                count(label, "closedIssues") + count(label, "closedPulls"));
    }

    private static int count(JsonNode node, String field) {
        return node.path(field).path("totalCount").asInt(0);
    }

    /** Blocking. Replaces the description of the pull request; nothing else about it changes. */
    public void describe(RepoRef repo, int number, String description) throws IOException {
        patch(repo, PULLS, number, "body", description);
    }

    /** Blocking. Replaces the description of the issue; nothing else about it changes. */
    public void describeIssue(RepoRef repo, int number, String description) throws IOException {
        patch(repo, ISSUES, number, "body", description);
    }

    /** Where GitHub keeps the issue templates of a repository. */
    static final String TEMPLATE_FOLDER = ".github/ISSUE_TEMPLATE";

    /** Template files read at most: a template chooser longer than this would not fit the popup anyway. */
    static final int TEMPLATE_LIMIT = 20;

    /**
     * Blocking. The issue templates a new issue of {@code repo} can start from. As on GitHub, a repository without any
     * takes those of its owner's {@code .github} repository. A template that cannot be read or parsed is left out.
     */
    public IssueTemplates issueTemplates(RepoRef repo) throws IOException {
        Optional<IssueTemplates> own = templatesOf(repo);
        if (own.isPresent()) {
            return own.get();
        }
        if (!repo.name().equalsIgnoreCase(".github")) {
            Optional<IssueTemplates> shared;
            try {
                shared = templatesOf(new RepoRef(repo.owner(), ".github"));
            } catch (ViewerClient.RejectedTokenException rejected) {
                throw rejected;
            } catch (IOException unreadable) {
                // The owner's shared templates are a fallback: when they cannot be read, a blank issue still can
                shared = Optional.empty();
            }
            if (shared.isPresent()) {
                return shared.get();
            }
        }
        return IssueTemplates.none(repo.fullName());
    }

    /** The templates in the repository's template folder, or empty when it has no such folder. */
    private Optional<IssueTemplates> templatesOf(RepoRef repo) throws IOException {
        String path = "/repos/" + repo.fullName() + "/contents/" + TEMPLATE_FOLDER;
        GitHubHttp.Response response = http.get(path);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode entries = response.json();
        if (!entries.isArray()) {
            return Optional.empty();
        }
        List<String> files = new ArrayList<>();
        Optional<String> config = Optional.empty();
        for (JsonNode entry : entries) {
            String name = text(entry, "name");
            if (!"file".equals(text(entry, "type"))) {
                continue;
            }
            if (IssueTemplates.isConfig(name)) {
                config = Optional.of(name);
            } else if (IssueTemplates.templateFile(name) && files.size() < TEMPLATE_LIMIT) {
                files.add(name);
            }
        }
        if (files.isEmpty() && config.isEmpty()) {
            return Optional.empty();
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<String>>> reads = files.stream()
                    .map(name -> pool.submit(() -> templateText(repo, name)))
                    .toList();
            Optional<String> configName = config;
            Future<Optional<String>> configRead = pool.submit(
                    () -> configName.isPresent() ? templateText(repo, configName.get()) : Optional.<String>empty());
            List<IssueTemplate> templates = new ArrayList<>();
            for (int index = 0; index < files.size(); index++) {
                String name = files.get(index);
                GitHubHttp.join(reads.get(index))
                        .flatMap(text -> IssueTemplates.parse(name, text))
                        .ifPresent(templates::add);
            }
            return Optional.of(IssueTemplates.of(templates, GitHubHttp.join(configRead), repo.fullName()));
        }
    }

    /** The text of one file of the template folder, or empty when GitHub does not give it. */
    private Optional<String> templateText(RepoRef repo, String name) throws IOException {
        String path = "/repos/" + repo.fullName() + "/contents/" + TEMPLATE_FOLDER + "/" + GitHubHttp.segment(name);
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            return Optional.empty();
        }
        JsonNode node = response.json();
        if (!"base64".equals(text(node, "encoding"))) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(text(node, "content"));
            return Optional.of(new String(bytes, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    /**
     * Blocking. Creates an issue in {@code repo}. A type GitHub refuses, such as one the organisation no longer has,
     * would block the issue: it is then created again without the type, which the answer names.
     */
    public IssueDraft.Created createIssue(RepoRef repo, IssueDraft draft) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues";
        GitHubHttp.Response response = http.exchange(
                http.token(), "POST", path, Optional.of(issueBody(draft, true)), Map.of(), GitHubHttp.TIMEOUT);
        Optional<String> dropped = Optional.empty();
        if (response.status() == 422 && draft.type().isPresent()) {
            response = http.exchange(
                    http.token(), "POST", path, Optional.of(issueBody(draft, false)), Map.of(), GitHubHttp.TIMEOUT);
            dropped = draft.type();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode node = response.json();
        return new IssueDraft.Created(
                node.path("id").asLong(), node.path("number").asInt(), text(node, "html_url"), dropped);
    }

    /** Blocking. Makes the issue with GitHub's id {@code subIssueId} a sub-issue of issue {@code parent}. */
    public void addSubIssue(RepoRef repo, int parent, long subIssueId) throws IOException {
        addSubIssue(repo, parent, subIssueId, false);
    }

    /** With {@code replaceParent}, the sub-issue leaves the parent it has: GitHub refuses it otherwise. */
    private void addSubIssue(RepoRef repo, int parent, long subIssueId, boolean replaceParent) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("sub_issue_id", subIssueId);
        if (replaceParent) {
            body.put("replace_parent", true);
        }
        write("POST", "/repos/" + repo.fullName() + "/issues/" + parent + "/sub_issues", Optional.of(body));
    }

    /**
     * Blocking. Adds or removes how the issue {@code other} relates to issue {@code number}: a parent, a sub-issue, an
     * issue it is blocked by or one it blocks, or the issue it duplicates, which closes it. GitHub's calls take issue
     * ids, read first; a pull request is refused. Setting a parent on an issue that has one replaces it. With {@link
     * Linked.Relation#CLOSES}, {@code number} is a pull request and the issue is one it closes ({@link #closingLink}).
     */
    public void relate(RepoRef repo, int number, Linked.Relation relation, RepoRef otherRepo, int other, boolean add)
            throws IOException {
        if (relation == Linked.Relation.CLOSES) {
            closingLink(repo, number, otherRepo, other, add);
            return;
        }
        if (relation == Linked.Relation.DUPLICATE_OF) {
            if (!add) {
                throw new IllegalArgumentException("Reopen the issue to take back a duplicate");
            }
            closeAsDuplicate(repo, number, otherRepo, other);
            return;
        }
        long self = issueId(repo, number);
        long otherId = issueId(otherRepo, other);
        switch (relation) {
            case SUB_ISSUE -> subIssue(repo, number, otherId, add, false);
            case PARENT -> subIssue(otherRepo, other, self, add, true);
            case BLOCKED_BY -> blockedBy(repo, number, otherId, add);
            case BLOCKING -> blockedBy(otherRepo, other, self, add);
            case CLOSES -> throw new IllegalStateException("A closing link is made from the pull request");
            case CLOSED_BY -> throw new IllegalArgumentException("Link the pull request from the pull request");
            case MENTIONED_IN, MENTIONS -> throw new IllegalArgumentException("A mention is made in a comment");
            case DUPLICATE_OF -> throw new IllegalStateException("A duplicate closes the issue");
        }
    }

    /**
     * Blocking. Links issue {@code issue} to pull request {@code number} by hand, as GitHub's Development sidebar does:
     * merging the pull request then closes it. Without {@code add}, removes such a link. GitHub's mutation leaves a link
     * made by a closing keyword in the description, and says nothing, so that one is refused here first.
     */
    public void closingLink(RepoRef repo, int number, RepoRef issueRepo, int issue, boolean add) throws IOException {
        String issueId = issueNode(issueRepo, issue).path("node_id").asText("");
        if (issueId.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + issue);
        }
        String pullId = nodeId(repo, number);
        String reference = (issueRepo.equals(repo) ? "" : issueRepo.fullName()) + "#" + issue;
        if (!add) {
            boolean byHand = connection(
                            repo,
                            number,
                            "pullRequest",
                            "closingIssuesReferences",
                            ", userLinkedOnly: true",
                            null,
                            LINKED_FIELDS)
                    .stream()
                    .anyMatch(node -> node.path("number").asInt(0) == issue
                            && issueRepo.fullName().equalsIgnoreCase(text(node.path("repository"), "nameWithOwner")));
            if (!byHand) {
                throw new IOException(reference + " is linked by a keyword in the description of #" + number
                        + ": edit the description to unlink it");
            }
        }
        String mutation = add ? "addCloseIssueReferences" : "removeCloseIssueReferences";
        ObjectNode variables = JSON.createObjectNode();
        variables.put("issue", issueId);
        variables.putArray("pulls").add(pullId);
        graphql(
                "mutation($issue: ID!, $pulls: [ID!]!) { " + mutation
                        + "(input: {issueId: $issue, pullRequestIds: $pulls}) { clientMutationId } }",
                variables);
    }

    /**
     * Blocking. Closes the issue as a duplicate of issue {@code original}, which GitHub then names on the issue. REST's
     * {@code state_reason} cannot name the original, so this is GraphQL's {@code closeIssue} with {@code
     * duplicateIssueId}; both node ids are read first, and a pull request is refused.
     */
    public void closeAsDuplicate(RepoRef repo, int number, RepoRef originalRepo, int original) throws IOException {
        if (repo.equals(originalRepo) && number == original) {
            throw new IllegalArgumentException("#" + number + " cannot be a duplicate of itself");
        }
        String id = issueNode(repo, number).path("node_id").asText("");
        String originalId = issueNode(originalRepo, original).path("node_id").asText("");
        if (id.isEmpty() || originalId.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + (id.isEmpty() ? number : original));
        }
        graphql("""
                mutation($id: ID!, $original: ID!) {
                  closeIssue(input: {issueId: $id, stateReason: DUPLICATE, duplicateIssueId: $original}) {
                    clientMutationId
                  }
                }""", Map.of("id", id, "original", originalId));
    }

    private void subIssue(RepoRef repo, int parent, long childId, boolean add, boolean replaceParent)
            throws IOException {
        if (add) {
            addSubIssue(repo, parent, childId, replaceParent);
            return;
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("sub_issue_id", childId);
        write("DELETE", "/repos/" + repo.fullName() + "/issues/" + parent + "/sub_issue", Optional.of(body));
    }

    private void blockedBy(RepoRef repo, int blocked, long blockerId, boolean add) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues/" + blocked + "/dependencies/blocked_by";
        if (add) {
            ObjectNode body = JSON.createObjectNode();
            body.put("issue_id", blockerId);
            write("POST", path, Optional.of(body));
        } else {
            write("DELETE", path + "/" + blockerId, Optional.empty());
        }
    }

    /** GitHub's id of issue {@code number}, which its relationship calls take; a pull request is refused. */
    private long issueId(RepoRef repo, int number) throws IOException {
        return issueNode(repo, number).path("id").asLong();
    }

    /** Issue {@code number} as REST gives it, with both its ids; a pull request is refused. */
    private JsonNode issueNode(RepoRef repo, int number) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues/" + number;
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode node = response.json();
        if (node.hasNonNull("pull_request")) {
            throw new IOException(repo.fullName() + "#" + number + " is a pull request, not an issue");
        }
        return node;
    }

    /** A write whose answer says nothing but whether it worked; a refusal carries GitHub's first reason. */
    private void write(String method, String path, Optional<JsonNode> body) throws IOException {
        GitHubHttp.Response response = http.exchange(http.token(), method, path, body, Map.of(), GitHubHttp.TIMEOUT);
        if (!response.ok()) {
            String detail = validationDetail(response);
            IOException failure = GitHubHttp.failure(response, path);
            throw detail.isEmpty() ? failure : new IOException(failure.getMessage() + ": " + detail);
        }
    }

    /**
     * Blocking. Opens a pull request in {@code repo}, which may be the parent of the fork that has the head branch.
     * GitHub's own reason comes with a refusal, such as a pull request that already exists for the branch.
     */
    public PullDraft.Created createPull(RepoRef repo, PullDraft draft) throws IOException {
        String path = "/repos/" + repo.fullName() + "/pulls";
        ObjectNode body = JSON.createObjectNode();
        body.put("title", draft.title());
        body.put("head", draft.head());
        body.put("base", draft.base());
        if (!draft.body().isBlank()) {
            body.put("body", draft.body());
        }
        JsonNode node = posted(path, body);
        return new PullDraft.Created(node.path("number").asInt(), text(node, "html_url"));
    }

    /** The first reason GitHub gives under "Validation Failed", which says nothing by itself. */
    private static String validationDetail(GitHubHttp.Response response) {
        try {
            for (JsonNode error : response.json().path("errors")) {
                String message = error.path("message").asText("");
                if (!message.isBlank()) {
                    return message;
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return "";
        }
        return "";
    }

    private static ObjectNode issueBody(IssueDraft draft, boolean withType) {
        ObjectNode body = JSON.createObjectNode();
        body.put("title", draft.title());
        if (!draft.body().isBlank()) {
            body.put("body", draft.body());
        }
        if (!draft.labels().isEmpty()) {
            draft.labels().forEach(body.putArray("labels")::add);
        }
        if (!draft.assignees().isEmpty()) {
            draft.assignees().forEach(body.putArray("assignees")::add);
        }
        if (withType) {
            draft.type().ifPresent(type -> body.put("type", type));
        }
        return body;
    }

    /**
     * Blocking. Adds a comment to the conversation of a pull request or an issue: GitHub keeps both conversations under
     * the issue. Nothing else changes, and no comment is ever edited.
     */
    public void comment(RepoRef repo, int number, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        send("POST", "/repos/" + repo.fullName() + "/issues/" + number + "/comments", body);
    }

    /**
     * The comments with whether each is hidden, what the user may do with it, and which reactions are the user's, which
     * only GraphQL tells, in one request per hundred comments. When GitHub cannot answer, the comments still show, as not hidden, with the
     * counts REST gave.
     */
    private List<Comment> moderated(List<Comment> comments) {
        List<String> ids = comments.stream()
                .map(Comment::nodeId)
                .filter(id -> !id.isBlank())
                .toList();
        if (ids.isEmpty()) {
            return comments;
        }
        Map<String, Comment.Moderation> found = new ConcurrentHashMap<>();
        Map<String, ReactionTally> reacted = new ConcurrentHashMap<>();
        // GitHub takes a hundred ids per query: a long conversation asks in batches, side by side, a few at a time
        Semaphore slots = new Semaphore(GitHubHttp.MAX_CONCURRENT);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int from = 0; from < ids.size(); from += NODES_LIMIT) {
                List<String> batch = ids.subList(from, Math.min(from + NODES_LIMIT, ids.size()));
                pool.submit(() -> GitHubHttp.limited(slots, () -> {
                    moderation(batch, found, reacted);
                    return null;
                }));
            }
        }
        return comments.stream()
                .map(comment -> found.containsKey(comment.nodeId())
                        ? comment.withModeration(found.get(comment.nodeId()))
                        : comment)
                .map(comment -> reacted.containsKey(comment.nodeId())
                        ? comment.withReactions(reacted.get(comment.nodeId()))
                        : comment)
                .toList();
    }

    /** One batch of {@link #moderated}: a batch GitHub cannot answer leaves its comments as REST gave them. */
    private void moderation(
            List<String> ids, Map<String, Comment.Moderation> found, Map<String, ReactionTally> reacted) {
        ObjectNode variables = JSON.createObjectNode();
        ids.forEach(variables.putArray("ids")::add);
        JsonNode nodes;
        try {
            nodes = graphql("""
                            query($ids: [ID!]!) {
                              nodes(ids: $ids) {
                                id
                                ... on Minimizable { isMinimized minimizedReason viewerCanMinimize }
                                ... on Deletable { viewerCanDelete }
                                ... on Reactable {
                                  reactionGroups { content viewerHasReacted reactors { totalCount } }
                                }
                              }
                            }""", variables).path("data").path("nodes");
        } catch (IOException | RuntimeException unanswered) {
            return;
        }
        nodes.forEach(node -> {
            String id = text(node, "id");
            if (!id.isEmpty()) {
                found.put(
                        id,
                        new Comment.Moderation(
                                node.path("isMinimized").asBoolean(false),
                                HideReason.of(text(node, "minimizedReason")),
                                node.path("viewerCanMinimize").asBoolean(false),
                                node.path("viewerCanDelete").asBoolean(false)));
                if (node.has("reactionGroups")) {
                    reacted.put(id, groups(node.path("reactionGroups")));
                }
            }
        });
    }

    /** Blocking. Hides a comment for {@code reason}: GitHub folds it for everyone, and it can be shown again. */
    public void hideComment(String nodeId, HideReason reason) throws IOException {
        graphql("""
                mutation($id: ID!, $reason: ReportedContentClassifiers!) {
                  minimizeComment(input: {subjectId: $id, classifier: $reason}) {
                    clientMutationId
                  }
                }""", Map.of("id", requireNodeId(nodeId), "reason", reason.graphql()));
    }

    /** Blocking. Shows a hidden comment again. */
    public void unhideComment(String nodeId) throws IOException {
        graphql("""
                mutation($id: ID!) {
                  unminimizeComment(input: {subjectId: $id}) {
                    clientMutationId
                  }
                }""", Map.of("id", requireNodeId(nodeId)));
    }

    /**
     * Blocking. Replaces the text of one comment: in the conversation, or on the diff when {@code inline}. GitHub lets
     * only its author do so.
     */
    public void editComment(RepoRef repo, long id, boolean inline, String text) throws IOException {
        if (id <= 0) {
            throw new IllegalArgumentException("The comment has no id");
        }
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        send("PATCH", "/repos/" + repo.fullName() + (inline ? "/pulls" : "/issues") + "/comments/" + id, body);
    }

    /**
     * Blocking. Deletes one comment for good: from the conversation, or from the diff when {@code inline}. GitHub
     * refuses it unless the comment is the user's or the user can write to the repository.
     */
    public void deleteComment(RepoRef repo, long id, boolean inline) throws IOException {
        if (id <= 0) {
            throw new IllegalArgumentException("The comment has no id");
        }
        send("DELETE", "/repos/" + repo.fullName() + (inline ? "/pulls" : "/issues") + "/comments/" + id, null);
    }

    /**
     * Blocking. The reactions on the description of pull request or issue #{@code number}, or on the comment {@code
     * commentNodeId} when given, with the user's own. Only GraphQL says which reactions are the user's.
     */
    public Reactions reactions(RepoRef repo, int number, Optional<String> commentNodeId) throws IOException {
        String fields =
                "... on Reactable { id viewerCanReact reactionGroups { content viewerHasReacted reactors { totalCount } } }";
        JsonNode subject;
        if (commentNodeId.isPresent()) {
            subject = graphql(
                            "query($id: ID!) { node(id: $id) { " + fields + " } }",
                            Map.of("id", requireNodeId(commentNodeId.get())))
                    .path("data")
                    .path("node");
        } else {
            ObjectNode variables = GitHubHttp.variables(repo);
            variables.put("number", number);
            subject = graphql(
                            "query($owner: String!, $name: String!, $number: Int!) { repository(owner: $owner, name:"
                                    + " $name) { issueOrPullRequest(number: $number) { " + fields + " } } }",
                            variables)
                    .path("data")
                    .path("repository")
                    .path("issueOrPullRequest");
        }
        String id = text(subject, "id");
        if (id.isEmpty()) {
            throw new IOException("GitHub did not find what to react to: refresh with r");
        }
        ReactionTally tally = groups(subject.path("reactionGroups"));
        return new Reactions(
                id, tally.counts(), tally.mine(), subject.path("viewerCanReact").asBoolean(true));
    }

    /**
     * Blocking. Adds the user's {@code added} reactions to {@code subjectId} and removes their {@code removed} ones.
     * Other people's reactions are never touched.
     */
    public void react(String subjectId, List<Reaction> added, List<Reaction> removed) throws IOException {
        requireNodeId(subjectId);
        for (Reaction reaction : added) {
            graphql("""
                    mutation($id: ID!, $content: ReactionContent!) {
                      addReaction(input: {subjectId: $id, content: $content}) { clientMutationId }
                    }""", Map.of("id", subjectId, "content", reaction.graphql()));
        }
        for (Reaction reaction : removed) {
            graphql("""
                    mutation($id: ID!, $content: ReactionContent!) {
                      removeReaction(input: {subjectId: $id, content: $content}) { clientMutationId }
                    }""", Map.of("id", subjectId, "content", reaction.graphql()));
        }
    }

    private static String requireNodeId(String nodeId) {
        if (nodeId == null || nodeId.isBlank()) {
            throw new IllegalArgumentException("The comment has no id");
        }
        return nodeId;
    }

    /** Blocking. Gives the pull request a new title; nothing else about it changes. */
    public void rename(RepoRef repo, int number, String title) throws IOException {
        patch(repo, PULLS, number, "title", requireTitle(title));
    }

    /**
     * Blocking. Moves the pull request onto another base branch of its repository; nothing else about it changes.
     * GitHub's own reason comes with a refusal, such as a branch it does not have or a closed pull request.
     */
    public void changeBase(RepoRef repo, int number, String base) throws IOException {
        if (base == null || base.isBlank()) {
            throw new IllegalArgumentException("A base branch cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("base", base);
        write("PATCH", "/repos/" + repo.fullName() + "/" + PULLS + "/" + number, Optional.of(body));
    }

    private static String requireTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("A title cannot be blank");
        }
        return title;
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
            send("POST", path, body);
        }
        for (String label : removed) {
            try {
                send("DELETE", path + "/" + GitHubHttp.segment(label), null);
            } catch (IOException failure) {
                // Already gone: someone removed it meanwhile, which is what was asked
                if (failure.getMessage() == null || !failure.getMessage().startsWith(LABEL_GONE)) {
                    throw failure;
                }
            }
        }
    }

    /** Blocking. Closes the pull request without merging it. GitHub refuses it when it is already closed or merged. */
    public void close(RepoRef repo, int number) throws IOException {
        patch(repo, PULLS, number, "state", "closed");
    }

    /**
     * Blocking. Reopens a closed pull request. GitHub refuses it when the pull request is merged, or when its head
     * branch or its fork is gone.
     */
    public void reopen(RepoRef repo, int number) throws IOException {
        patch(repo, PULLS, number, "state", "open");
    }

    /**
     * Blocking. What the repository allows when a pull request merges. GitHub leaves the settings out for a user who
     * cannot push: every method is then offered, and GitHub refuses the ones the repository does not allow.
     */
    public MergeSettings mergeSettings(RepoRef repo) throws IOException {
        JsonNode node = send("GET", "/repos/" + repo.fullName(), null);
        if (!node.has("allow_merge_commit")) {
            return MergeSettings.UNKNOWN;
        }
        Set<MergeMethod> allowed = EnumSet.noneOf(MergeMethod.class);
        if (node.path("allow_merge_commit").asBoolean(false)) {
            allowed.add(MergeMethod.MERGE);
        }
        if (node.path("allow_squash_merge").asBoolean(false)) {
            allowed.add(MergeMethod.SQUASH);
        }
        if (node.path("allow_rebase_merge").asBoolean(false)) {
            allowed.add(MergeMethod.REBASE);
        }
        return new MergeSettings(allowed, node.path("allow_auto_merge").asBoolean(false));
    }

    /**
     * Blocking. Merges with {@code method}, only if the head is still {@code headSha}: a newer commit makes GitHub
     * refuse, so the user never merges code they did not see. Returns GitHub's message.
     *
     * <p>Admin merge is this same call: GitHub lets an admin, or a bypass actor of the rulesets, past branch protection,
     * and refuses otherwise.
     */
    public String merge(RepoRef repo, int number, String headSha, MergeMethod method) throws IOException {
        requireHead(number, headSha);
        ObjectNode body = JSON.createObjectNode();
        body.put("sha", headSha);
        body.put("merge_method", method.api());
        JsonNode reply = send("PUT", "/repos/" + repo.fullName() + "/pulls/" + number + "/merge", body);
        String message = reply.path("message").asText("");
        return message.isEmpty() ? "Merged #" + number : message;
    }

    /**
     * Blocking. Merges {@code number} with GitHub's asynchronous merge API, the only one that merges a stacked pull
     * request: GitHub takes every open pull request below it along, and merges directly or adds them to the base's merge
     * queue ({@code merge_action: default}). Only {@code headSha}, the head the user saw, is merged. A pending answer
     * carries the {@code uuid} {@link #asyncMergeResult} asks again with; so does a 409, a request already running.
     */
    public AsyncMerge mergeAsync(RepoRef repo, int number, String headSha, MergeMethod method) throws IOException {
        requireHead(number, headSha);
        ObjectNode body = JSON.createObjectNode();
        body.put("merge_method", method.api());
        body.put("merge_action", "default");
        body.put("sha", headSha);
        String path = "/repos/" + repo.fullName() + "/pulls/" + number + "/merge-async";
        GitHubHttp.Response answer;
        try {
            answer = http.exchange(http.token(), "PUT", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        } catch (SignInRequired
                | ViewerClient.RejectedTokenException
                | ConnectException
                | HttpConnectTimeoutException unsent) {
            throw unsent;
        } catch (IOException lost) {
            // Sent, and its answer never came: GitHub may be merging all the same
            return unknown("GitHub did not answer");
        }
        if (answer.status() >= 500) {
            return unknown(GitHubHttp.failure(answer, path).getMessage());
        }
        return switch (answer.status()) {
            case 200, 202, 409 -> asyncMerge(answer.json(), AsyncMerge.Status.PENDING);
            case 400 -> asyncMerge(answer.json(), AsyncMerge.Status.FAILED);
            case 404 ->
                new AsyncMerge(
                        AsyncMerge.Status.UNAVAILABLE,
                        Optional.empty(),
                        "GitHub's asynchronous merge is not available for " + repo.fullName(),
                        Optional.empty());
            case 403 ->
                throw new IOException("GitHub refused to merge #" + number
                        + (answer.message().isEmpty() ? "" : " (" + answer.message() + ")")
                        + ": a fine-grained token needs the \"Contents\" and \"Pull requests\" permissions set to Read"
                        + " and write, a classic token the repo scope");
            default -> throw GitHubHttp.failure(answer, path);
        };
    }

    /** A merge GitHub was asked for without saying what it did with it. */
    private static AsyncMerge unknown(String reason) {
        return new AsyncMerge(AsyncMerge.Status.EXPIRED, Optional.empty(), reason, Optional.empty());
    }

    /**
     * Blocking. Where the asynchronous merge {@code uuid} of {@code number} stands. GitHub keeps a result 24 hours: past
     * them it answers 404, read as {@link AsyncMerge.Status#EXPIRED}.
     */
    public AsyncMerge asyncMergeResult(RepoRef repo, int number, String uuid) throws IOException {
        if (!UUID_SHAPE.matcher(uuid).matches()) {
            throw new IOException("Not the id of a merge: " + uuid);
        }
        String path = "/repos/" + repo.fullName() + "/pulls/" + number + "/merge-async/" + uuid;
        GitHubHttp.Response answer = http.get(path);
        if (answer.status() == 404) {
            return new AsyncMerge(
                    AsyncMerge.Status.EXPIRED,
                    Optional.of(uuid),
                    "GitHub no longer has the result of this merge: look at the pull requests",
                    Optional.empty());
        }
        if (!answer.ok()) {
            throw GitHubHttp.failure(answer, path);
        }
        return asyncMerge(answer.json(), AsyncMerge.Status.PENDING);
    }

    /** Letters, digits and dashes only: a merge's id goes in a path. */
    private static final Pattern UUID_SHAPE = Pattern.compile("[0-9A-Za-z-]{1,64}");

    /**
     * GitHub's {@code {status, details}}: {@code details} holds the {@code uuid} while pending, the {@code sha} of a
     * merge, and a {@code message}. A body without a status takes {@code otherwise}, with GitHub's top-level message.
     */
    static AsyncMerge asyncMerge(JsonNode node, AsyncMerge.Status otherwise) {
        JsonNode details = node.path("details");
        AsyncMerge.Status status = switch (text(node, "status")) {
            case "pending" -> AsyncMerge.Status.PENDING;
            case "merged" -> AsyncMerge.Status.MERGED;
            case "enqueued" -> AsyncMerge.Status.ENQUEUED;
            case "failed" -> AsyncMerge.Status.FAILED;
            default -> otherwise;
        };
        String message = text(details, "message");
        if (message.isEmpty()) {
            message = text(node, "message");
        }
        Optional<String> uuid = Optional.of(text(details, "uuid")).filter(value -> !value.isEmpty());
        if (status == AsyncMerge.Status.PENDING && uuid.isEmpty()) {
            // Nothing to ask again with: GitHub's answer is all there is
            status = AsyncMerge.Status.FAILED;
            message = message.isEmpty() ? "GitHub gave no id to follow the merge with" : message;
        }
        return new AsyncMerge(
                status, uuid, message, Optional.of(text(details, "sha")).filter(value -> !value.isEmpty()));
    }

    /**
     * Blocking. Turns on auto-merge with {@code method}: GitHub merges once the required reviews and checks pass. The
     * REST API has no call for it, so this is GraphQL's {@code enablePullRequestAutoMerge}, which also refuses when the
     * head is no longer {@code headSha}.
     */
    public void enableAutoMerge(RepoRef repo, int number, String headSha, MergeMethod method) throws IOException {
        requireHead(number, headSha);
        String id = nodeId(repo, number);
        graphql("""
                mutation($id: ID!, $method: PullRequestMergeMethod!, $head: GitObjectID!) {
                  enablePullRequestAutoMerge(input: {pullRequestId: $id, mergeMethod: $method, expectedHeadOid: $head}) {
                    clientMutationId
                  }
                }""", Map.of("id", id, "method", method.graphql(), "head", headSha));
    }

    /**
     * Blocking. Brings the base branch into the pull request's branch with {@code method}, as GitHub's "Update branch"
     * does. REST can only merge, so this is GraphQL's {@code updatePullRequestBranch}, which also refuses when the head
     * is no longer {@code headSha}.
     */
    public void updateBranch(RepoRef repo, int number, String headSha, UpdateMethod method) throws IOException {
        requireHead(number, headSha);
        String id = nodeId(repo, number);
        graphql("""
                mutation($id: ID!, $method: PullRequestBranchUpdateMethod!, $head: GitObjectID!) {
                  updatePullRequestBranch(input: {pullRequestId: $id, updateMethod: $method, expectedHeadOid: $head}) {
                    clientMutationId
                  }
                }""", Map.of("id", id, "method", method.graphql(), "head", headSha));
    }

    /** Blocking. Turns auto-merge off: the pull request stays open and waits for someone to merge it. */
    public void disableAutoMerge(RepoRef repo, int number) throws IOException {
        String id = nodeId(repo, number);
        graphql("""
                mutation($id: ID!) {
                  disablePullRequestAutoMerge(input: {pullRequestId: $id}) {
                    clientMutationId
                  }
                }""", Map.of("id", id));
    }

    /**
     * Blocking. Marks a draft ready for review: GitHub asks its reviewers and lets it merge. REST has no call for it, so
     * this is GraphQL's {@code markPullRequestReadyForReview}.
     */
    public void markReady(RepoRef repo, int number) throws IOException {
        String id = nodeId(repo, number);
        graphql("""
                mutation($id: ID!) {
                  markPullRequestReadyForReview(input: {pullRequestId: $id}) {
                    clientMutationId
                  }
                }""", Map.of("id", id));
    }

    /**
     * Blocking. Opens a pull request that reverts the merged one, as GitHub's "Revert" button does: GitHub makes the
     * branch and its revert commit, and gives the new pull request its default title and description. REST has no call
     * for it, so this is GraphQL's {@code revertPullRequest}. Returns the new pull request.
     */
    public Reverted revert(RepoRef repo, int number) throws IOException {
        String id = nodeId(repo, number);
        JsonNode created = graphql("""
                        mutation($id: ID!) {
                          revertPullRequest(input: {pullRequestId: $id}) {
                            revertPullRequest { number title url }
                          }
                        }""", Map.of("id", id))
                .path("data")
                .path("revertPullRequest")
                .path("revertPullRequest");
        JsonNode opened = created.path("number");
        if (!opened.canConvertToInt() || opened.asInt() <= 0) {
            throw new IOException("GitHub did not say which pull request reverts #" + number);
        }
        return new Reverted(
                opened.asInt(),
                created.path("title").asText(""),
                created.path("url").asText(""));
    }

    /** The pull request that reverts a merged one, as GitHub opened it. */
    public record Reverted(int number, String title, String url) {}

    /** Blocking. Turns the pull request back into a draft, which cannot merge: GraphQL's {@code convertPullRequestToDraft}. */
    public void convertToDraft(RepoRef repo, int number) throws IOException {
        String id = nodeId(repo, number);
        graphql("""
                mutation($id: ID!) {
                  convertPullRequestToDraft(input: {pullRequestId: $id}) {
                    clientMutationId
                  }
                }""", Map.of("id", id));
    }

    /**
     * Blocking. The head branch of the pull request as GitHub has it now, from one GraphQL query: whether the user may
     * delete it ({@code viewerCanDeleteHeadRef}), whether it is the default branch, whether a protection rule or a
     * ruleset forbids deleting it, and the open pull requests from or into it.
     */
    public HeadBranch headBranch(RepoRef repo, int number, String branch) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        variables.put("branch", branch);
        JsonNode pull = graphql("""
                        query($owner: String!, $name: String!, $number: Int!, $branch: String!) {
                          repository(owner: $owner, name: $name) {
                            pullRequest(number: $number) {
                              viewerCanDeleteHeadRef
                              headRef {
                                id
                                name
                                target { oid }
                                branchProtectionRule { id }
                                rules(first: 100) { nodes { type } }
                                associatedPullRequests(states: OPEN) { totalCount }
                                repository {
                                  nameWithOwner
                                  defaultBranchRef { name }
                                  pullRequests(baseRefName: $branch, states: OPEN) { totalCount }
                                }
                              }
                            }
                          }
                        }""", variables).path("data").path("repository").path("pullRequest");
        if (pull.isMissingNode() || pull.isNull()) {
            throw new IOException("GitHub has no pull request #" + number + " in " + repo.fullName());
        }
        JsonNode ref = pull.path("headRef");
        if (ref.isMissingNode() || ref.isNull()) {
            return HeadBranch.GONE;
        }
        JsonNode owner = ref.path("repository");
        RepoRef headRepo = RepoRef.parse(text(owner, "nameWithOwner"))
                .orElseThrow(() -> new IOException("GitHub gave no repository for the branch of #" + number));
        String name = text(ref, "name");
        boolean noDeletion = false;
        for (JsonNode rule : ref.path("rules").path("nodes")) {
            noDeletion |= "DELETION".equals(text(rule, "type"));
        }
        return new HeadBranch.Present(
                text(ref, "id"),
                name,
                headRepo,
                ref.path("target").path("oid").asText(""),
                pull.path("viewerCanDeleteHeadRef").asBoolean(false),
                name.equals(owner.path("defaultBranchRef").path("name").asText("")),
                noDeletion || ref.path("branchProtectionRule").isObject(),
                ref.path("associatedPullRequests").path("totalCount").asInt(0)
                        + owner.path("pullRequests").path("totalCount").asInt(0));
    }

    /**
     * Blocking. Deletes the head branch of a merged pull request, as GitHub's "Delete branch" does, with GraphQL's
     * {@code deleteRef}. The branch is read again first: it must still point at {@code headSha}, the head the user saw,
     * so a commit pushed since is never lost, and every check the screen made must still hold.
     *
     * @return the branch deleted, with its repository
     */
    public HeadBranch.Present deleteHeadBranch(RepoRef repo, int number, String headSha) throws IOException {
        requireHead(number, headSha);
        PullRequest pull = pullRequest(repo, send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, null));
        if (pull.state() != WorkItem.State.MERGED) {
            throw new IOException("#" + number + " is not merged");
        }
        String branch = pull.head();
        HeadBranch now = headBranch(repo, number, branch);
        if (!(now instanceof HeadBranch.Present present)) {
            throw new IOException("The branch " + branch + " of #" + number + " is already deleted");
        }
        if (present.defaultBranch() || present.protectedBranch() || present.openPulls() > 0 || !present.deletable()) {
            throw new IOException("GitHub no longer lets you delete " + present.name() + ": press r");
        }
        if (!headSha.equals(present.sha())) {
            throw new IOException(present.name() + " has new commits since #" + number + " was read: press r");
        }
        graphql("""
                mutation($id: ID!) {
                  deleteRef(input: {refId: $id}) {
                    clientMutationId
                  }
                }""", Map.of("id", present.id()));
        return present;
    }

    private static void requireHead(int number, String headSha) {
        // Without the sha, GitHub would merge whatever the head is now
        if (headSha == null || headSha.isBlank()) {
            throw new IllegalArgumentException("The head commit of #" + number + " is not known yet");
        }
    }

    /** The GraphQL id of the pull request, which the auto-merge and draft mutations take instead of its number. */
    private String nodeId(RepoRef repo, int number) throws IOException {
        String id = text(send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, null), "node_id");
        if (id.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + number);
        }
        return id;
    }

    private JsonNode graphql(String query, Map<String, String> variables) throws IOException {
        ObjectNode values = JSON.createObjectNode();
        variables.forEach(values::put);
        return graphql(query, values);
    }

    private JsonNode graphql(String query, ObjectNode variables) throws IOException {
        return http.graphql(query, variables, "GitHub refused the change");
    }

    private JsonNode partial(String query, ObjectNode variables) throws IOException {
        return http.partialGraphql(query, variables, "GitHub sent no answer");
    }

    private JsonNode send(String method, String path, ObjectNode body) throws IOException {
        return http.send(method, path, Optional.ofNullable(body));
    }

    /** One PATCH of a pull request or an issue: only the fields named change, given as field, value, field, value. */
    private void patch(RepoRef repo, String kind, int number, String... fieldsAndValues) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        for (int index = 0; index < fieldsAndValues.length; index += 2) {
            String field = fieldsAndValues[index];
            body.put(field, Objects.requireNonNull(fieldsAndValues[index + 1], field));
        }
        send("PATCH", "/repos/" + repo.fullName() + "/" + kind + "/" + number, body);
    }

    private static PullRequest pullRequest(RepoRef repo, JsonNode node) {
        WorkItem.State state = node.hasNonNull("merged_at")
                ? WorkItem.State.MERGED
                : "closed".equals(node.path("state").asText()) ? WorkItem.State.CLOSED : WorkItem.State.OPEN;
        JsonNode mergeable = node.path("mergeable");
        PullRequest pull = new PullRequest(
                repo,
                node.path("number").asInt(),
                node.path("title").asText(""),
                author(node),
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
                text(node, "body"),
                colors(node.path("labels")),
                MergeMethod.ofApi(node.path("auto_merge").path("merge_method").asText("")),
                MergeSettings.UNKNOWN);
        return pull.withLock(lock(node))
                .withAssociation(Association.of(text(node, "author_association")))
                .withReviewRequests(reviewRequests(repo, node))
                .withHeadRepo(RepoRef.parse(text(node.path("head").path("repo"), "full_name")))
                .withStack(StackClient.place(node));
    }

    /**
     * The users, then the teams, a pull request asks to review it, as REST lists them on the pull request or on its
     * {@code requested_reviewers}. A team belongs to the repository's owner.
     */
    static List<String> reviewRequests(RepoRef repo, JsonNode node) {
        List<String> names = new ArrayList<>(logins(
                node.path("requested_reviewers").isMissingNode()
                        ? node.path("users")
                        : node.path("requested_reviewers")));
        JsonNode teams =
                node.path("requested_teams").isMissingNode() ? node.path("teams") : node.path("requested_teams");
        teams.forEach(team -> {
            String slug = text(team, "slug");
            if (!slug.isEmpty()) {
                names.add(Reviewers.team(repo.owner(), slug));
            }
        });
        return names;
    }

    /** GitHub's colour of each label, by name: six hex digits without a hash. A label without one is left out. */
    static Map<String, Integer> colors(JsonNode labels) {
        Map<String, Integer> colors = new LinkedHashMap<>();
        labels.forEach(label -> {
            String name = text(label, "name");
            String hex = text(label, "color");
            if (!name.isEmpty() && hex.matches("[0-9A-Fa-f]{6}")) {
                colors.put(name, Integer.parseInt(hex, 16));
            }
        });
        return colors;
    }
    /** The login of each user in a list of users, such as the assignees of an issue. */
    static List<String> logins(JsonNode users) {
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
        return new Review(author(node), node.path("state").asText(""), instant(node, "submitted_at"));
    }

    /**
     * What a reviewer wrote with their review, as a conversation comment. A pending review is the user's draft, not yet
     * seen by anyone. The REST id is left out: a review is not deleted as a comment is, so it is never offered.
     */
    private static Optional<Comment> reviewText(JsonNode node) {
        String body = text(node, "body");
        String nodeId = text(node, "node_id");
        if (body.isBlank()
                || nodeId.isBlank()
                || "PENDING".equals(node.path("state").asText(""))) {
            return Optional.empty();
        }
        return Optional.of(new Comment(
                author(node),
                instant(node, "submitted_at"),
                body,
                false,
                0,
                nodeId,
                Comment.Moderation.UNKNOWN,
                ReactionTally.NONE));
    }

    private static Comment comment(JsonNode node, boolean inline) {
        return new Comment(
                author(node),
                instant(node, "created_at"),
                text(node, "body"),
                inline,
                node.path("id").asLong(0),
                text(node, "node_id"),
                Comment.Moderation.UNKNOWN,
                tally(node.path("reactions")));
    }

    /** The counts of a REST answer's {@code reactions} summary. It does not say which are the user's. */
    static ReactionTally tally(JsonNode summary) {
        Map<Reaction, Integer> counts = new LinkedHashMap<>();
        for (Reaction reaction : Reaction.values()) {
            counts.put(reaction, summary.path(reaction.rest()).asInt(0));
        }
        return new ReactionTally(counts, Set.of());
    }

    /** The counts of GraphQL's {@code reactionGroups}, with the user's own. */
    private static ReactionTally groups(JsonNode groups) {
        Map<Reaction, Integer> counts = new LinkedHashMap<>();
        Set<Reaction> mine = EnumSet.noneOf(Reaction.class);
        groups.forEach(group -> Reaction.of(text(group, "content")).ifPresent(reaction -> {
            counts.put(reaction, group.path("reactors").path("totalCount").asInt(0));
            if (group.path("viewerHasReacted").asBoolean(false)) {
                mine.add(reaction);
            }
        }));
        return new ReactionTally(counts, mine);
    }

    /** A deleted account reads as GitHub shows it: ghost. */
    static String author(JsonNode node) {
        String login = node.path("user").path("login").asText("");
        return login.isEmpty() ? "ghost" : login;
    }
}
