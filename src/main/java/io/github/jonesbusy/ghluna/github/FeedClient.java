package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Supplier;

/** The activity of the people and repositories the signed-in user follows. Read-only. */
@Singleton
public class FeedClient {

    /** GitHub answers 422 past this page: a feed holds 300 events at most. */
    static final int PAGES = 3;

    static final int PER_PAGE = 100;

    /** Pull requests named by one GraphQL query. */
    static final int TITLE_CHUNK = 100;

    private static final String WEB = "https://github.com/";
    private static final String BRANCHES = "refs/heads/";

    private final GitHubHttp http;

    private record Signed(Token token, String login) {}

    private volatile Signed signed;

    @Inject
    public FeedClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    FeedClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * Blocking. The events the signed-in user receives, newest first. GitHub's own order is only roughly that, and an
     * event that arrives between two pages is listed on both.
     */
    public List<FeedEvent> received() throws IOException {
        String path = "/users/" + GitHubHttp.segment(login()) + "/received_events";
        Map<String, FeedEvent> events = new LinkedHashMap<>();
        http.every(path, PER_PAGE, PAGES)
                .forEach(node -> event(node).ifPresent(event -> events.putIfAbsent(event.id(), event)));
        return events.values().stream()
                .sorted(Comparator.comparing(FeedEvent::at).reversed())
                .toList();
    }

    /**
     * Blocking. The titles of the items whose events name none, by {@link FeedEvent#itemKey}. An item GitHub no longer
     * shows, or not to this token, is left out.
     */
    public Map<String, String> titles(List<FeedEvent> events) throws IOException {
        Map<RepoRef, TreeSet<Integer>> wanted = new LinkedHashMap<>();
        for (FeedEvent event : events) {
            if (event.title().isEmpty() && event.subject() instanceof Subject.Item item) {
                wanted.computeIfAbsent(event.repo(), repo -> new TreeSet<>()).add(item.number());
            }
        }
        record Wanted(RepoRef repo, int number) {}
        List<Wanted> items = new ArrayList<>();
        wanted.forEach((repo, numbers) -> numbers.forEach(number -> items.add(new Wanted(repo, number))));
        Map<String, String> titles = new HashMap<>();
        for (int from = 0; from < items.size(); from += TITLE_CHUNK) {
            Map<RepoRef, List<Integer>> chunk = new LinkedHashMap<>();
            items.subList(from, Math.min(items.size(), from + TITLE_CHUNK))
                    .forEach(item -> chunk.computeIfAbsent(item.repo(), repo -> new ArrayList<>())
                            .add(item.number()));
            readTitles(chunk, titles);
        }
        return titles;
    }

    private void readTitles(Map<RepoRef, List<Integer>> chunk, Map<String, String> titles) throws IOException {
        List<RepoRef> repos = List.copyOf(chunk.keySet());
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        List<String> parameters = new ArrayList<>();
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < repos.size(); index++) {
            RepoRef repo = repos.get(index);
            variables.put("o" + index, repo.owner());
            variables.put("n" + index, repo.name());
            parameters.add("$o" + index + ": String!, $n" + index + ": String!");
            fields.append(" r%1$d: repository(owner: $o%1$d, name: $n%1$d) {".formatted(index));
            chunk.get(repo)
                    .forEach(number ->
                            fields.append(" p%1$d: pullRequest(number: %1$d) { number title }".formatted(number)));
            fields.append(" }");
        }
        ObjectNode request = GitHubHttp.JSON.createObjectNode();
        request.put("query", "query(" + String.join(", ", parameters) + ") {" + fields + " }");
        request.set("variables", variables);
        // GitHub answers what it can beside the errors: one deleted repository must not hide every title
        JsonNode data = http.send("POST", "/graphql", Optional.of(request)).path("data");
        for (int index = 0; index < repos.size(); index++) {
            String name = repos.get(index).fullName();
            data.path("r" + index).forEach(pull -> {
                String title = text(pull, "title");
                if (!title.isEmpty()) {
                    titles.put(name + "#" + pull.path("number").asInt(), title);
                }
            });
        }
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

    /** One event, or empty when it names no repository. */
    static Optional<FeedEvent> event(JsonNode node) {
        Optional<RepoRef> named = RepoRef.parse(text(node.path("repo"), "name"));
        String id = text(node, "id");
        if (named.isEmpty() || id.isEmpty()) {
            return Optional.empty();
        }
        RepoRef repo = named.get();
        JsonNode payload = node.path("payload");
        What what = what(text(node, "type"), repo, payload);
        return Optional.of(new FeedEvent(
                id,
                text(node.path("actor"), "login"),
                repo,
                what.verb(),
                what.subject(),
                what.title(),
                instant(node, "created_at"),
                what.url()));
    }

    private record What(String verb, Subject subject, String title, String url) {}

    private static What what(String type, RepoRef repo, JsonNode payload) {
        String home = WEB + repo.fullName();
        String action = text(payload, "action");
        return switch (type) {
            case "PullRequestEvent" -> pull(done(action), repo, payload, "");
            case "PullRequestReviewEvent" ->
                pull(
                        switch (text(payload.path("review"), "state").toLowerCase(Locale.ROOT)) {
                            case "approved" -> "approved";
                            case "changes_requested" -> "requested changes";
                            default -> "reviewed";
                        },
                        repo,
                        payload,
                        text(payload.path("review"), "html_url"));
            // Part of a review: GitHub sends one such event per comment, beside the review's own
            case "PullRequestReviewCommentEvent" ->
                pull("reviewed", repo, payload, text(payload.path("comment"), "html_url"));
            case "IssuesEvent" -> issue(done(action), repo, payload, "");
            case "IssueCommentEvent" -> issue("commented", repo, payload, text(payload.path("comment"), "html_url"));
            case "CommitCommentEvent" -> {
                JsonNode comment = payload.path("comment");
                String sha = text(comment, "commit_id");
                yield new What("commented", commits(sha, repo), "commit " + shortened(sha), text(comment, "html_url"));
            }
            case "PushEvent" -> push(repo, payload);
            case "CreateEvent" -> {
                String ref = text(payload, "ref");
                yield switch (text(payload, "ref_type")) {
                    case "branch" ->
                        new What("created", commits(ref, repo), "branch " + ref, home + "/tree/" + path(ref));
                    case "tag" ->
                        new What("created", commits(ref, repo), "tag " + ref, home + "/releases/tag/" + path(ref));
                    default -> new What("created", new Subject.Repository(repo), "the repository", home);
                };
            }
            case "DeleteEvent" -> {
                String what = (text(payload, "ref_type") + " " + text(payload, "ref")).strip();
                yield new What("deleted", new Subject.Deleted(what), what, home);
            }
            case "ForkEvent" -> {
                Optional<RepoRef> fork = RepoRef.parse(text(payload.path("forkee"), "full_name"));
                yield new What(
                        "forked",
                        new Subject.Repository(fork.orElse(repo)),
                        fork.map(made -> "to " + made.fullName()).orElse(""),
                        WEB + fork.orElse(repo).fullName());
            }
            case "WatchEvent" -> new What("starred", new Subject.Repository(repo), "", home);
            case "PublicEvent" -> new What("made public", new Subject.Repository(repo), "", home);
            case "MemberEvent" ->
                new What(done(action), new Subject.Repository(repo), text(payload.path("member"), "login"), home);
            case "ReleaseEvent" -> release(done(action), repo, payload.path("release"));
            case "GollumEvent" -> new What("edited", new Subject.Page(), "the wiki", home + "/wiki");
            case "DiscussionEvent" -> {
                JsonNode discussion = payload.path("discussion");
                String url = text(discussion, "html_url");
                yield new What(
                        action.equals("created") ? "opened" : done(action),
                        new Subject.Page(),
                        "discussion " + text(discussion, "title"),
                        url.isEmpty() ? home + "/discussions" : url);
            }
            // GitHub adds event types: a new one still says who and where
            default -> new What(words(type.replaceFirst("Event$", "")), new Subject.Repository(repo), "", home);
        };
    }

    private static What pull(String verb, RepoRef repo, JsonNode payload, String url) {
        JsonNode pull = payload.path("pull_request");
        int number = pull.path("number").asInt(payload.path("number").asInt());
        return new What(
                verb,
                new Subject.Item(true, number, text(pull.path("head"), "ref")),
                text(pull, "title"),
                url.isEmpty() ? WEB + repo.fullName() + "/pull/" + number : url);
    }

    /** An issue, or a pull request where GitHub speaks of its conversation: it carries a {@code pull_request} then. */
    private static What issue(String verb, RepoRef repo, JsonNode payload, String url) {
        JsonNode issue = payload.path("issue");
        boolean pull = issue.hasNonNull("pull_request");
        int number = issue.path("number").asInt();
        return new What(
                verb,
                new Subject.Item(pull, number, ""),
                text(issue, "title"),
                url.isEmpty() ? WEB + repo.fullName() + (pull ? "/pull/" : "/issues/") + number : url);
    }

    private static What push(RepoRef repo, JsonNode payload) {
        String ref = text(payload, "ref");
        String branch = ref.startsWith(BRANCHES) ? ref.substring(BRANCHES.length()) : ref;
        String head = text(payload, "head");
        String before = text(payload, "before");
        String home = WEB + repo.fullName();
        // A push that creates its branch comes from a commit of zeros, which GitHub cannot compare
        boolean comparable = !head.isEmpty() && !before.isEmpty() && !before.matches("0+");
        String commit = head.isEmpty() ? branch : head;
        return new What(
                "pushed",
                commits(commit, repo),
                "to " + branch,
                comparable ? home + "/compare/" + before + "..." + head : home + "/commits/" + path(commit));
    }

    private static What release(String verb, RepoRef repo, JsonNode release) {
        String tag = text(release, "tag_name");
        String name = text(release, "name");
        long id = release.path("id").asLong();
        String url = text(release, "html_url");
        return new What(
                verb.equals("published") ? "released" : verb,
                id > 0 ? new Subject.Release(id) : new Subject.Repository(repo),
                name.isEmpty() || name.equals(tag) ? tag : tag + " " + name,
                url.isEmpty() ? WEB + repo.fullName() + "/releases" : url);
    }

    private static Subject commits(String ref, RepoRef repo) {
        return ref.isEmpty() ? new Subject.Repository(repo) : new Subject.Commits(ref);
    }

    private static String path(String ref) {
        return GitHubHttp.segments(ref);
    }

    private static String shortened(String sha) {
        return sha.substring(0, Math.min(7, sha.length()));
    }

    /** GitHub's {@code action} as a verb. */
    private static String done(String action) {
        return switch (action) {
            case "" -> "changed";
            case "synchronize" -> "updated";
            case "review_requested" -> "asked a review of";
            case "ready_for_review" -> "marked ready";
            case "converted_to_draft" -> "drafted";
            default -> action.replace('_', ' ');
        };
    }

    /** {@code SecurityAdvisory} as "security advisory". */
    private static String words(String type) {
        return type.isEmpty()
                ? "changed"
                : type.replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(Locale.ROOT);
    }
}
