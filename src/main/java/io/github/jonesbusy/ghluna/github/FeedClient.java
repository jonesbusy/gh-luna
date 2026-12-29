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
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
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

/** The activity of the people and repositories the signed-in user follows, of the user, a repository or an organisation. Read-only. */
@Singleton
public class FeedClient {

    /** GitHub answers 422 past this page: a feed holds 300 events at most. */
    static final int PAGES = 3;

    static final int PER_PAGE = 100;

    /** Pull requests named by one GraphQL query. */
    static final int TITLE_CHUNK = 100;

    /** How long to wait between two reads when GitHub names no {@code X-Poll-Interval}: what it asks today. */
    static final Duration POLL_INTERVAL = Duration.ofSeconds(60);

    private static final String WEB = "https://github.com/";
    private static final String BRANCHES = "refs/heads/";

    private final GitHubHttp http;

    private record Signed(Token token, String login) {}

    private volatile Signed signed;

    /**
     * The last feed GitHub listed.
     *
     * @param asked the first page of the source asked for
     * @param read the first page GitHub answered: the public events of an organisation that refuses its member's view
     * @param etag the {@code ETag} of {@code read}
     * @param since when {@code read} was chosen
     */
    private record Saved(String asked, String read, String etag, List<FeedEvent> events, Instant since) {}

    /** How long the public events of an organisation are read before its member's view is asked for again. */
    static final Duration PUBLIC_FOR = Duration.ofMinutes(10);

    private final InstantSource clock;

    private volatile Saved saved;

    /**
     * What one read of the feed found.
     *
     * @param events the events, newest first
     * @param changed false when GitHub answered that nothing changed since the last read: {@code events} are its own
     * @param interval how long GitHub asks to wait before the next read
     */
    public record Polled(List<FeedEvent> events, boolean changed, Duration interval) {

        public Polled {
            events = List.copyOf(events);
        }
    }

    @Inject
    public FeedClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.clock = InstantSource.system();
    }

    FeedClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this(tokens, endpoint, InstantSource.system());
    }

    FeedClient(Supplier<Optional<Token>> tokens, String endpoint, InstantSource clock) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.clock = clock;
    }

    /**
     * Blocking. The events the signed-in user receives, newest first. GitHub's own order is only roughly that, and an
     * event that arrives between two pages is listed on both.
     */
    public List<FeedEvent> received() throws IOException {
        return poll().events();
    }

    /**
     * Blocking. The events of {@code source}, newest first, as {@link #received()} lists them. An organisation is read
     * as its member sees it, private events included; when GitHub refuses that view, its public events are listed.
     */
    public List<FeedEvent> events(FeedSource source) throws IOException {
        return poll(source).events();
    }

    /** Blocking. {@link #poll(FeedSource)} on the events the signed-in user receives. */
    public Polled poll() throws IOException {
        return poll(new FeedSource.Received());
    }

    /**
     * Blocking. As {@link #events(FeedSource)}, sending the {@code ETag} of the last read of the same source with
     * {@code If-None-Match}: GitHub answers 304 when no event arrived since, which costs no rate limit, and the events of
     * the last read are kept. Only the first page is asked then, since a new event always lands on it.
     */
    public Polled poll(FeedSource source) throws IOException {
        String asked = GitHubHttp.firstPage(path(source), PER_PAGE);
        Saved known = saved;
        // The token may have been given access since GitHub refused the member's view
        boolean conditional = known != null
                && known.asked().equals(asked)
                && (known.read().equals(asked)
                        || clock.instant().isBefore(known.since().plus(PUBLIC_FOR)));
        String first = conditional ? known.read() : asked;
        GitHubHttp.Response answer = http.exchange(
                http.token(),
                "GET",
                first,
                Optional.empty(),
                conditional ? Map.of("If-None-Match", known.etag()) : Map.of(),
                GitHubHttp.TIMEOUT);
        if (conditional && answer.status() == 304) {
            return new Polled(known.events(), false, answer.pollInterval().orElse(POLL_INTERVAL));
        }
        if (source instanceof FeedSource.Organisation organisation
                && first.equals(asked)
                && (answer.status() == 403 || answer.status() == 404)) {
            // GitHub refuses the member's view to this token: its public events instead
            first = GitHubHttp.firstPage("/orgs/" + GitHubHttp.segment(organisation.login()) + "/events", PER_PAGE);
            answer = http.get(first);
        }
        if (!answer.ok()) {
            throw GitHubHttp.failure(answer, first);
        }
        Duration interval = answer.pollInterval().orElse(POLL_INTERVAL);
        String read = first;
        List<FeedEvent> sorted = newestFirst(http.every(read, answer, "", PAGES));
        Instant since = conditional ? known.since() : clock.instant();
        saved = answer.etag()
                .map(etag -> new Saved(asked, read, etag, sorted, since))
                .orElse(null);
        return new Polled(sorted, true, interval);
    }

    /** The first page of the events of {@code source}, before the page parameters. A repository's needs no login. */
    private String path(FeedSource source) throws IOException {
        if (source instanceof FeedSource.PublicProfile p) {
            String name = GitHubHttp.segment(p.login());
            return p.organisation() ? "/orgs/" + name + "/events" : "/users/" + name + "/events/public";
        }
        if (source instanceof FeedSource.Repository repository) {
            return "/repos/" + GitHubHttp.segment(repository.repo().owner()) + "/"
                    + GitHubHttp.segment(repository.repo().name()) + "/events";
        }
        String login = "/users/" + GitHubHttp.segment(login());
        return switch (source) {
            case FeedSource.Mine _ -> login + "/events";
            case FeedSource.Organisation organisation ->
                login + "/events/orgs/" + GitHubHttp.segment(organisation.login());
            default -> login + "/received_events";
        };
    }

    /** One event per id, newest first: an event that arrives between two pages is listed on both. */
    private static List<FeedEvent> newestFirst(JsonNode nodes) {
        Map<String, FeedEvent> events = new LinkedHashMap<>();
        nodes.forEach(node -> event(node).ifPresent(event -> events.putIfAbsent(event.id(), event)));
        return events.values().stream()
                .sorted(Comparator.comparing(FeedEvent::at).reversed())
                .toList();
    }

    /**
     * Blocking. The titles of the items whose events name none, by {@link FeedEvent#itemKey}. An item GitHub no longer
     * shows, or not to this token, is left out. A failure keeps the titles read before it, and the next {@link #poll}
     * then reads the events again, since one that finds nothing new never asks for their titles.
     */
    public Map<String, String> titles(List<FeedEvent> events) {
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
            try {
                readTitles(chunk, titles);
            } catch (IOException | RuntimeException failure) {
                // The rows without a title name the branch of a pull request instead: no reason to call the feed unread
                saved = null;
                break;
            }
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
        String type = text(node, "type");
        What what = what(type, repo, payload);
        return Optional.of(new FeedEvent(
                id,
                text(node.path("actor"), "login"),
                repo,
                what.verb(),
                what.subject(),
                what.title(),
                instant(node, "created_at"),
                what.url(),
                FeedEvent.Kind.of(type)));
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
                int number = discussion.path("number").asInt();
                if (number <= 0 && url.startsWith(home + "/discussions/")) {
                    String tail = url.substring((home + "/discussions/").length());
                    if (tail.matches("[1-9][0-9]{0,8}")) number = Integer.parseInt(tail);
                }
                if (url.isEmpty() && number > 0) url = home + "/discussions/" + number;
                yield new What(
                        action.equals("created") ? "opened" : done(action),
                        number > 0 ? new Subject.Discussion(number) : new Subject.Page(),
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
        return Commit.shortSha(sha);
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
