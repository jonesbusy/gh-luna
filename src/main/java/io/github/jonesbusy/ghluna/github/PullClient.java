package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.author;
import static io.github.jonesbusy.ghluna.github.Json.colors;
import static io.github.jonesbusy.ghluna.github.Json.fileDiffs;
import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.logins;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.Json.text;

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
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * One pull request with its reviews, comments, commits, checks and changed files, and the writes its screen or a list can
 * make. What an issue shares with it is here too: comments, reactions, labels, assignees, the lock and the
 * subscription. Each write runs only after the user confirms it on the screen. Reviews and comments are all of them.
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

    /** Entries per request of a list, such as the changed files, the labels or the branches: one page, the most GitHub returns at once. */
    public static final int PAGE_LIMIT = 100;

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    /** GitHub's message when the label to remove is not on the item. */
    private static final String LABEL_GONE = "Label does not exist";

    private final GitHubHttp http;
    private final CheckReader checks;

    /** The login of the token's user, read once per token: a bulk assignment would otherwise ask for it every time. */
    private volatile Signed signed;

    private record Signed(Token token, String login) {}

    @Inject
    public PullClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.checks = new CheckReader(http);
    }

    PullClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.checks = new CheckReader(http);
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
        http.send("PUT", lockPath(repo, number), Optional.of(body));
    }

    /** Blocking. Unlocks the conversation of an issue or a pull request. It is read first, as {@link #lock} does. */
    public void unlock(RepoRef repo, int number) throws IOException {
        if (!lockState(repo, number).locked()) {
            throw new IOException("#" + number + " is not locked");
        }
        http.send("DELETE", lockPath(repo, number), Optional.empty());
    }

    private Lock lockState(RepoRef repo, int number) throws IOException {
        return lock(http.send("GET", "/repos/" + repo.fullName() + "/issues/" + number, Optional.empty()));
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
        subscribe(id, state);
    }

    public void subscribe(String id, Subscription state) throws IOException {
        requireNodeId(id);
        http.graphql("""
                mutation($id: ID!, $state: SubscriptionState!) {
                  updateSubscription(input: {subscribableId: $id, state: $state}) { subscribable { viewerSubscription } }
                }""", Map.of("id", id, "state", state.apiValue()));
    }

    private JsonNode subscriptionState(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        return http.graphql("""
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
        JsonNode repository = http.partialGraphql("""
                        query($owner: String!, $name: String!, $number: Int!) {
                          repository(owner: $owner, name: $name) {
                            issueOrPullRequest(number: $number) { __typename }
                            discussion(number: $number) { number }
                          }
                        }
                        """, variables, "GitHub could not resolve the reference")
                .path("repository");
        if (repository.path("discussion").path("number").asInt() == number) return WorkItem.Kind.DISCUSSION;
        JsonNode item = repository.path("issueOrPullRequest");
        return switch (text(item, "__typename")) {
            case "PullRequest" -> WorkItem.Kind.PULL_REQUEST;
            case "Issue" -> WorkItem.Kind.ISSUE;
            default ->
                throw new IOException(
                        "GitHub has no issue, pull request or discussion #" + number + " in " + repo.fullName());
        };
    }

    /** Blocking. The pull request alone, in one request: what most bulk changes check before they change anything. */
    public PullRequest pullAlone(RepoRef repo, int number) throws IOException {
        return pullRequest(repo, http.send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, Optional.empty()));
    }

    /**
     * Blocking. The pull request, and whether the user may merge it past branch protection. One request, and more
     * only when branch protection blocks an open pull request and the pull request does not say the user administers
     * the repository: the rulesets of the base branch, then GraphQL's {@code viewerCanMergeAsAdmin}, tell whether they
     * may bypass it.
     */
    public PullRequest pull(RepoRef repo, int number) throws IOException {
        JsonNode node = http.send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, Optional.empty());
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
            http.send(
                            "GET",
                            "/repos/" + repo.fullName() + "/rules/branches/" + GitHubHttp.branchPath(branch)
                                    + "?per_page=100",
                            Optional.empty())
                    .forEach(rule -> ids.add(rule.path("ruleset_id").asText("")));
            ids.remove("");
            if (ids.isEmpty()) {
                return false;
            }
            try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
                List<Future<JsonNode>> rulesets = ids.stream()
                        .map(id -> pool.submit(() -> http.send(
                                "GET",
                                "/repos/" + repo.fullName() + "/rulesets/" + GitHubHttp.segment(id),
                                Optional.empty())))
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

    /** Whether the user may merge past the requirements. Only a hint: when GitHub cannot tell, the merge is not offered. */
    private boolean canBypass(String id) {
        if (id.isEmpty()) {
            return false;
        }
        try {
            return http.graphql("""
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

    /** Blocking. The checks of one commit alone: {@link CheckReader#checks(RepoRef, String)}. */
    public Checks checks(RepoRef repo, String headSha) {
        return checks.checks(repo, headSha);
    }

    /** Blocking. The checks of a pull request's head: {@link CheckReader#checks(RepoRef, String, Optional)}. */
    public Checks checks(RepoRef repo, String headSha, Optional<String> baseBranch) {
        return checks.checks(repo, headSha, baseBranch);
    }

    /**
     * Blocking. Asks GitHub to run a check run again, once the user confirmed it: GitHub tells the app that created it,
     * which starts it again on the same commit. Use {@link ActionsClient#rerunJob} for a GitHub Actions job.
     */
    public void rerequestCheck(RepoRef repo, long checkRunId) throws IOException {
        http.send("POST", "/repos/" + repo.fullName() + "/check-runs/" + checkRunId + "/rerequest", Optional.empty());
    }

    /** Blocking. Approves the pull request as the token's user; GitHub refuses an approval of one's own. */
    public void approve(RepoRef repo, int number) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("event", "APPROVE");
        http.send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", Optional.of(body));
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
        http.send("PUT", path + "/reviews/" + latest.path("id").asLong() + "/dismissals", Optional.of(dismissal));
        if (!approval) {
            return false;
        }
        ObjectNode request = JSON.createObjectNode();
        request.putArray("reviewers").add(login);
        try {
            http.send("POST", path + "/requested_reviewers", Optional.of(request));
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
        JsonNode reply = http.send("POST", assigneesPath(repo, number), Optional.of(assigneesBody(login)));
        if (!contains(reply.path("assignees"), login)) {
            throw new IOException("GitHub did not assign #" + number + " to " + login);
        }
    }

    /** Blocking. Removes the token's user from the assignees of a pull request or an issue; the others stay. */
    public void unassign(RepoRef repo, int number) throws IOException {
        String login = login();
        JsonNode reply = http.send("DELETE", assigneesPath(repo, number), Optional.of(assigneesBody(login)));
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

    /** One page of login suggestions, excluding organisations. */
    public List<String> searchUsers(String query) throws IOException {
        return logins(
                http.every("/search/users?q=" + GitHubHttp.segment(query + " in:login type:user"), "items", 20, 1));
    }

    /** Resolve an unlisted login before offering any write, rejecting redirects and organisations. */
    public Optional<String> userLogin(String name) throws IOException {
        String path = "/users/" + GitHubHttp.segment(name);
        GitHubHttp.Response answer = http.get(path);
        if (answer.status() == 404) return Optional.empty();
        if (!answer.ok()) throw GitHubHttp.failure(answer, path);
        JsonNode user = answer.json();
        String login = text(user, "login");
        return name.equalsIgnoreCase(login) && !"Organization".equals(text(user, "type"))
                ? Optional.of(login)
                : Optional.empty();
    }

    /**
     * Blocking. Adds {@code added} to the assignees of a pull request or an issue and removes {@code removed}. Logins
     * not named stay, so an assignee someone else added meanwhile is kept. GitHub ignores a login it cannot assign
     * without an error, so the answer is checked for each one.
     */
    public void reassign(RepoRef repo, int number, List<String> added, List<String> removed) throws IOException {
        if (!added.isEmpty()) {
            JsonNode reply = http.send("POST", assigneesPath(repo, number), Optional.of(assigneesBody(added)));
            List<String> refused = added.stream()
                    .filter(login -> !contains(reply.path("assignees"), login))
                    .toList();
            if (!refused.isEmpty()) {
                throw new IOException("GitHub did not assign #" + number + " to " + String.join(", ", refused));
            }
        }
        if (!removed.isEmpty()) {
            JsonNode reply = http.send("DELETE", assigneesPath(repo, number), Optional.of(assigneesBody(removed)));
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
            JsonNode reply = http.send("POST", path, Optional.of(reviewersBody(added)));
            List<String> asked = reviewRequests(repo, reply);
            List<String> refused = added.stream()
                    .filter(name -> asked.stream().noneMatch(name::equalsIgnoreCase))
                    .toList();
            if (!refused.isEmpty()) {
                throw new IOException("GitHub did not ask " + String.join(", ", refused) + " to review #" + number);
            }
        }
        if (!removed.isEmpty()) {
            JsonNode reply = http.send("DELETE", path, Optional.of(reviewersBody(removed)));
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
        String login = text(http.send("GET", "/user", Optional.empty()), "login");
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
        JsonNode files = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/pulls/" + number + "/files?per_page=" + PAGE_LIMIT,
                Optional.empty());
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
        JsonNode sides = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/compare/" + GitHubHttp.ref(base) + "..." + GitHubHttp.ref(headSha),
                Optional.empty());
        String mergeBase = sides.path("merge_base_commit").path("sha").asText("");
        String tip = sides.path("base_commit").path("sha").asText("");
        if (mergeBase.isEmpty() || tip.isEmpty()) {
            throw new IOException("GitHub gave no merge base for " + base + " and " + headSha);
        }
        JsonNode since = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/compare/" + mergeBase + "..." + tip + "?per_page=1",
                Optional.empty());
        List<FileDiff> files = fileDiffs(since.path("files"));
        return new BaseChanges(mergeBase, tip, files, files.size() < COMPARE_FILE_LIMIT);
    }

    /** Blocking. The text of {@code path} at commit {@code sha}, empty when the file is not there. */
    public Optional<String> fileAt(RepoRef repo, String path, String sha) throws IOException {
        String segments = GitHubHttp.segments(path);
        String url = "/repos/" + repo.fullName() + "/contents/" + segments + "?ref=" + GitHubHttp.ref(sha);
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
        commits.forEach(node -> list.add(CommitClient.commit(node)));
        return list.reversed().subList(0, Math.min(PAGE_LIMIT, list.size()));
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
            JsonNode connection = http.graphql(REVIEW_THREADS, variables)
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

    private static final String THREAD_NOTE = " nodes { databaseId isMinimized author { login } body createdAt";

    /** The first comment is asked on its own: a long thread gives only its last hundred. */
    private static final String REVIEW_THREAD = "query($id: ID!) { node(id: $id) { ... on PullRequestReviewThread {"
            + " id path isResolved isOutdated diffSide startDiffSide line startLine originalLine originalStartLine"
            + " pullRequest { title headRefOid }"
            + " first: comments(first: 1) { totalCount" + THREAD_NOTE + " diffHunk originalCommit { oid } } }"
            + " comments(last: 100) {" + THREAD_NOTE + " } } } } }";

    /**
     * Blocking. One review thread as it is now, with the code it started on and the head of its pull request. The
     * comments GitHub hides are counted, never given.
     */
    public ThreadDetail threadDetail(String threadId) throws IOException {
        JsonNode node =
                http.graphql(REVIEW_THREAD, Map.of("id", threadId)).path("data").path("node");
        if (text(node, "id").isEmpty()) {
            throw new IOException("GitHub no longer has this review thread");
        }
        JsonNode first = node.path("first").path("nodes").path(0);
        Map<Long, JsonNode> read = new LinkedHashMap<>();
        if (first.isObject()) {
            read.put(first.path("databaseId").asLong(0), first);
        }
        node.path("comments")
                .path("nodes")
                .forEach(comment -> read.putIfAbsent(comment.path("databaseId").asLong(0), comment));
        List<ReviewThread.Note> shown = read.values().stream()
                .filter(comment -> !comment.path("isMinimized").asBoolean(false))
                .map(PullClient::note)
                .toList();
        return new ThreadDetail(
                reviewThread(node, first, shown),
                text(node.path("pullRequest"), "title"),
                text(node.path("pullRequest"), "headRefOid"),
                text(first, "diffHunk"),
                node.path("originalStartLine").asInt(0),
                "LEFT".equals(text(node, "startDiffSide")),
                read.size() - shown.size(),
                Math.max(0, node.path("first").path("totalCount").asInt(0) - read.size()));
    }

    private static ReviewThread.Note note(JsonNode comment) {
        return new ReviewThread.Note(
                comment.path("databaseId").asLong(0),
                text(comment.path("author"), "login"),
                instant(comment, "createdAt"),
                text(comment, "body"));
    }

    private static ReviewThread reviewThread(JsonNode node) {
        List<ReviewThread.Note> notes = new ArrayList<>();
        node.path("comments").path("nodes").forEach(comment -> notes.add(note(comment)));
        return reviewThread(node, node.path("comments").path("nodes").path(0), notes);
    }

    private static ReviewThread reviewThread(JsonNode node, JsonNode first, List<ReviewThread.Note> notes) {
        String commit = first.path("originalCommit").path("oid").asText("");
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
        http.send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/comments", Optional.of(body));
    }

    /** Blocking. Changes the text of one review comment: GitHub lets only its author do so. */
    public void editReviewComment(RepoRef repo, long id, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        http.send("PATCH", "/repos/" + repo.fullName() + "/pulls/comments/" + id, Optional.of(body));
    }

    /**
     * Blocking. Deletes one review comment: GitHub lets its author, and the repository's admins, do so. A thread whose
     * last comment goes is gone.
     */
    public void deleteReviewComment(RepoRef repo, long id) throws IOException {
        http.send("DELETE", "/repos/" + repo.fullName() + "/pulls/comments/" + id, Optional.empty());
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
        http.send(
                "POST",
                "/repos/" + repo.fullName() + "/pulls/" + number + "/comments/" + commentId + "/replies",
                Optional.of(body));
    }

    /** Blocking. Resolves a review thread, or unresolves it: REST has no call for either. */
    public void resolveReviewThread(String threadId, boolean resolve) throws IOException {
        String mutation = resolve ? "resolveReviewThread" : "unresolveReviewThread";
        http.graphql(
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
            JsonNode pull = http.graphql(VIEWED_FILES, variables)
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
        http.graphql(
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
        http.send("POST", "/repos/" + repo.fullName() + "/pulls/" + number + "/reviews", Optional.of(body));
    }

    /** Blocking. Replaces the description of the pull request; nothing else about it changes. */
    public void describe(RepoRef repo, int number, String description) throws IOException {
        http.patch("/repos/" + repo.fullName() + "/pulls/" + number, "body", description);
    }

    /** The head commit message and the repository's default pull request template. */
    public record PullForm(String message, Optional<String> template) {}

    public PullForm pullForm(RepoRef repo, String head) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("head", "refs/heads/" + head);
        JsonNode repository = http.graphql("""
                query($owner: String!, $name: String!, $head: String!) {
                  repository(owner: $owner, name: $name) {
                    ref(qualifiedName: $head) { target { ... on Commit { message } } }
                    pullRequestTemplates { filename body }
                  }
                }""", variables, "Could not read the pull request form")
                .path("data")
                .path("repository");
        JsonNode commit = repository.path("ref").path("target");
        if (!commit.hasNonNull("message")) {
            throw new IOException("GitHub could not find the head branch " + head);
        }
        for (JsonNode template : repository.path("pullRequestTemplates")) {
            String body = text(template, "body");
            String filename = text(template, "filename");
            if ((filename.isBlank() || "pull_request_template.md".equalsIgnoreCase(filename)) && !body.isBlank()) {
                return new PullForm(text(commit, "message"), Optional.of(body));
            }
        }
        return new PullForm(text(commit, "message"), Optional.empty());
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
        JsonNode node = http.posted(path, body);
        return new PullDraft.Created(node.path("number").asInt(), text(node, "html_url"));
    }

    /** Blocking. Checks the target again before posting the confirmed comment to Copilot's own pull request. */
    public void copilotFollowUp(RepoRef repo, int number, String body) throws IOException {
        if (body == null
                || !(body.startsWith("@copilot ") || body.startsWith("@copilot\n"))
                || body.substring("@copilot".length()).isBlank()) {
            throw new IllegalArgumentException("Mention @copilot and describe the changes to make");
        }
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        JsonNode repository = http.graphql("""
                query($owner: String!, $name: String!, $number: Int!) {
                  repository(owner: $owner, name: $name) {
                    nameWithOwner viewerPermission
                    pullRequest(number: $number) {
                      number state author { __typename login }
                      assignedActors(first: 20) { nodes { __typename ... on Bot { login } } }
                    }
                  }
                }""", variables, "Could not verify Copilot's pull request")
                .path("data")
                .path("repository");
        JsonNode pull = repository.path("pullRequest");
        if (!repo.fullName().equalsIgnoreCase(text(repository, "nameWithOwner"))
                || pull.path("number").asInt() != number
                || !"OPEN".equals(text(pull, "state"))
                || !CloudAgentClient.codingAgent(
                        pull.path("author"), pull.path("assignedActors").path("nodes"), "__typename")) {
            throw new IOException(
                    "Could not verify an open Copilot cloud pull request at " + repo.fullName() + "#" + number);
        }
        if (!List.of("WRITE", "MAINTAIN", "ADMIN").contains(text(repository, "viewerPermission"))) {
            throw new IOException("Asking Copilot cloud for changes requires write access to the repository");
        }
        comment(repo, number, body);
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
        http.send("POST", "/repos/" + repo.fullName() + "/issues/" + number + "/comments", Optional.of(body));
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
            nodes = http.graphql("""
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
        http.graphql("""
                mutation($id: ID!, $reason: ReportedContentClassifiers!) {
                  minimizeComment(input: {subjectId: $id, classifier: $reason}) {
                    clientMutationId
                  }
                }""", Map.of("id", requireNodeId(nodeId), "reason", reason.graphql()));
    }

    /** Blocking. Shows a hidden comment again. */
    public void unhideComment(String nodeId) throws IOException {
        http.graphql("""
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
        http.send(
                "PATCH",
                "/repos/" + repo.fullName() + (inline ? "/pulls" : "/issues") + "/comments/" + id,
                Optional.of(body));
    }

    /**
     * Blocking. Deletes one comment for good: from the conversation, or from the diff when {@code inline}. GitHub
     * refuses it unless the comment is the user's or the user can write to the repository.
     */
    public void deleteComment(RepoRef repo, long id, boolean inline) throws IOException {
        if (id <= 0) {
            throw new IllegalArgumentException("The comment has no id");
        }
        http.send(
                "DELETE",
                "/repos/" + repo.fullName() + (inline ? "/pulls" : "/issues") + "/comments/" + id,
                Optional.empty());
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
            subject = http.graphql(
                            "query($id: ID!) { node(id: $id) { " + fields + " } }",
                            Map.of("id", requireNodeId(commentNodeId.get())))
                    .path("data")
                    .path("node");
        } else {
            ObjectNode variables = GitHubHttp.variables(repo);
            variables.put("number", number);
            subject = http.graphql(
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
            http.graphql("""
                    mutation($id: ID!, $content: ReactionContent!) {
                      addReaction(input: {subjectId: $id, content: $content}) { clientMutationId }
                    }""", Map.of("id", subjectId, "content", reaction.graphql()));
        }
        for (Reaction reaction : removed) {
            http.graphql("""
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
        http.patch("/repos/" + repo.fullName() + "/pulls/" + number, "title", requireTitle(title));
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
        http.write("PATCH", "/repos/" + repo.fullName() + "/pulls/" + number, Optional.of(body));
    }

    static String requireTitle(String title) {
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
            http.send("POST", path, Optional.of(body));
        }
        for (String label : removed) {
            try {
                http.send("DELETE", path + "/" + GitHubHttp.segment(label), Optional.empty());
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
        http.patch("/repos/" + repo.fullName() + "/pulls/" + number, "state", "closed");
    }

    /**
     * Blocking. Reopens a closed pull request. GitHub refuses it when the pull request is merged, or when its head
     * branch or its fork is gone.
     */
    public void reopen(RepoRef repo, int number) throws IOException {
        http.patch("/repos/" + repo.fullName() + "/pulls/" + number, "state", "open");
    }

    /**
     * Blocking. What the repository allows when a pull request merges. GitHub leaves the settings out for a user who
     * cannot push: every method is then offered, and GitHub refuses the ones the repository does not allow.
     */
    public MergeSettings mergeSettings(RepoRef repo) throws IOException {
        JsonNode node = http.send("GET", "/repos/" + repo.fullName(), Optional.empty());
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
        JsonNode reply =
                http.send("PUT", "/repos/" + repo.fullName() + "/pulls/" + number + "/merge", Optional.of(body));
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
        String id = http.pullId(repo, number);
        http.graphql("""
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
        String id = http.pullId(repo, number);
        http.graphql("""
                mutation($id: ID!, $method: PullRequestBranchUpdateMethod!, $head: GitObjectID!) {
                  updatePullRequestBranch(input: {pullRequestId: $id, updateMethod: $method, expectedHeadOid: $head}) {
                    clientMutationId
                  }
                }""", Map.of("id", id, "method", method.graphql(), "head", headSha));
    }

    /** Blocking. Turns auto-merge off: the pull request stays open and waits for someone to merge it. */
    public void disableAutoMerge(RepoRef repo, int number) throws IOException {
        String id = http.pullId(repo, number);
        http.graphql("""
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
        String id = http.pullId(repo, number);
        http.graphql("""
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
        String id = http.pullId(repo, number);
        JsonNode created = http.graphql("""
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
        String id = http.pullId(repo, number);
        http.graphql("""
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
        JsonNode pull =
                http.graphql("""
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
        PullRequest pull =
                pullRequest(repo, http.send("GET", "/repos/" + repo.fullName() + "/pulls/" + number, Optional.empty()));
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
        http.graphql("""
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

    static PullRequest pullRequest(RepoRef repo, JsonNode node) {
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
}
