package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The stacks of pull requests of a repository, read-only: all of them, one by its number, and the stack of a pull
 * request.
 * Creating, extending, reordering and dissolving a stack stay with {@code gh stack} and GitHub.
 */
@Singleton
public class StackClient {

    /** Stacks per page, the most GitHub gives. */
    static final int PER_PAGE = 100;

    /**
     * Pages read at most, one after the other: a repository holds far fewer stacks than pull requests, so the list is
     * read whole before it shows, and one with more says so.
     */
    static final int MAX_PAGES = 10;

    /** Pull requests whose title and author one GraphQL query asks, each an alias. */
    static final int TITLES_PER_QUERY = 100;

    private static final Pattern NEXT = Pattern.compile("<([^>]+)>\\s*;\\s*rel=\"next\"");

    /**
     * A stack of the repository's list: GitHub's list gives each pull request's number, state and head only, so the
     * top one's title and author are read apart, and are empty when that read failed.
     *
     * @param createdAt when the stack was made
     */
    public record Entry(Stack stack, Instant createdAt, String topTitle, String topAuthor) {

        public Entry {
            topTitle = topTitle == null ? "" : topTitle;
            topAuthor = topAuthor == null ? "" : topAuthor;
        }
    }

    /**
     * The stacks of a repository, in GitHub's order.
     *
     * @param more whether GitHub holds more than the {@link #MAX_PAGES} pages read
     */
    public record Listed(List<Entry> stacks, boolean more) {

        public Listed {
            stacks = List.copyOf(stacks);
        }
    }

    private final GitHubHttp http;
    private final String endpoint;

    @Inject
    public StackClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.endpoint = GitHubViewerClient.DEFAULT_ENDPOINT;
    }

    StackClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.endpoint = endpoint;
    }

    /**
     * Blocking. Every stack of the repository, open or merged, one page after the other from the {@code Link} header
     * up to {@link #MAX_PAGES}, then the title and the author of each top pull request in one GraphQL query per {@link
     * #TITLES_PER_QUERY}. A link elsewhere than the API is never followed.
     */
    public Listed stacks(RepoRef repo) throws IOException {
        String path = "/repos/" + repo.fullName() + "/stacks?per_page=" + PER_PAGE;
        List<JsonNode> found = new ArrayList<>();
        Optional<String> next = Optional.of(path);
        int pages = 0;
        while (next.isPresent() && pages < MAX_PAGES) {
            GitHubHttp.Response answer = http.get(next.get());
            if (!answer.ok()) {
                throw refused(answer, path, "stacks of " + repo.fullName());
            }
            answer.json().forEach(found::add);
            pages++;
            next = answer.link().flatMap(this::nextPage);
        }
        List<Stack> stacks = found.stream().map(StackClient::stack).toList();
        Map<Integer, String[]> tops = titles(
                repo,
                stacks.stream()
                        .flatMap(stack -> stack.top().stream())
                        .map(Stack.Pull::number)
                        .toList());
        List<Entry> entries = new ArrayList<>();
        for (int index = 0; index < stacks.size(); index++) {
            Stack stack = stacks.get(index);
            String[] top = stack.top().map(pull -> tops.get(pull.number())).orElse(null);
            entries.add(new Entry(
                    stack,
                    Json.instant(found.get(index), "created_at"),
                    top == null ? "" : top[0],
                    top == null ? "" : top[1]));
        }
        return new Listed(entries, next.isPresent());
    }

    /**
     * The title and the author's login of each pull request, by number, read with aliases ({@code p42:
     * pullRequest(number: 42)}). A failed query leaves its pull requests out: the list still shows.
     */
    private Map<Integer, String[]> titles(RepoRef repo, List<Integer> numbers) {
        Map<Integer, String[]> titles = new HashMap<>();
        for (int from = 0; from < numbers.size(); from += TITLES_PER_QUERY) {
            List<Integer> chunk = numbers.subList(from, Math.min(numbers.size(), from + TITLES_PER_QUERY));
            StringBuilder fields = new StringBuilder();
            chunk.forEach(number -> fields.append(" p")
                    .append(number)
                    .append(": pullRequest(number: ")
                    .append(number)
                    .append(") { title author { login } }"));
            ObjectNode request = GitHubHttp.JSON.createObjectNode();
            request.put(
                    "query",
                    "query($owner: String!, $name: String!) { repository(owner: $owner, name: $name) {" + fields
                            + " } }");
            request.putObject("variables").put("owner", repo.owner()).put("name", repo.name());
            try {
                JsonNode repository = http.send("POST", "/graphql", Optional.of(request))
                        .path("data")
                        .path("repository");
                for (int number : chunk) {
                    JsonNode pull = repository.path("p" + number);
                    if (pull.isObject()) {
                        String login = Json.text(pull.path("author"), "login");
                        titles.put(number, new String[] {Json.text(pull, "title"), login.isEmpty() ? "ghost" : login});
                    }
                }
            } catch (IOException | RuntimeException failure) {
                // The stacks show without these titles rather than not at all
            }
        }
        return titles;
    }

    /** The path of the {@code rel="next"} page, relative to the endpoint; a link elsewhere is not followed. */
    Optional<String> nextPage(String link) {
        Matcher next = NEXT.matcher(link);
        if (!next.find()) {
            return Optional.empty();
        }
        String url = next.group(1);
        return url.startsWith(endpoint + "/") ? Optional.of(url.substring(endpoint.length())) : Optional.empty();
    }

    /** Blocking. The stack numbered {@code number}, its pull requests from the bottom to the top. */
    public Stack stack(RepoRef repo, int number) throws IOException {
        if (number < 1) {
            throw new IOException("Not a stack number: " + number);
        }
        String path = "/repos/" + repo.fullName() + "/stacks/" + number;
        GitHubHttp.Response answer = http.get(path);
        if (!answer.ok()) {
            throw refused(answer, path, "stack #" + number);
        }
        return stack(answer.json());
    }

    /**
     * Blocking. The stack {@code pull} is in, read whole, or empty when it is in none: GitHub's list of stacks filtered
     * to that pull request names the stack, then the stack itself gives every title.
     */
    public Optional<Stack> stackOf(RepoRef repo, int pull) throws IOException {
        String path = "/repos/" + repo.fullName() + "/stacks?pull_request=" + pull;
        GitHubHttp.Response answer = http.get(path);
        if (!answer.ok()) {
            throw refused(answer, path, "stack of #" + pull);
        }
        JsonNode found = answer.json();
        if (!found.isArray() || found.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(stack(repo, found.get(0).path("number").asInt()));
    }

    /**
     * A stack as GitHub gives it, whole or minimal: a pull request without a title or a base is one GitHub's list of
     * stacks trimmed. GitHub lists the pull requests from the bottom to the top.
     */
    static Stack stack(JsonNode node) {
        List<Stack.Pull> pulls = new ArrayList<>();
        node.path("pull_requests")
                .forEach(pull -> pulls.add(new Stack.Pull(
                        pull.path("number").asInt(),
                        Json.text(pull, "title"),
                        pull.path("user").isObject() ? PullClient.author(pull) : "",
                        Json.text(pull.path("head"), "ref"),
                        Json.text(pull.path("head"), "sha"),
                        Json.text(pull.path("base"), "ref"),
                        Json.text(pull.path("base"), "sha"),
                        state(pull),
                        pull.path("draft").asBoolean(false))));
        return new Stack(
                node.path("number").asInt(),
                Json.text(node.path("base"), "ref"),
                node.path("open").asBoolean(true),
                pulls);
    }

    /**
     * The place GitHub gives in a pull request's {@code stack} field, REST's {@code {number, position, size, base}};
     * empty when the field is null or missing: the pull request is in no stack.
     */
    static Optional<StackPlace> place(JsonNode pull) {
        JsonNode stack = pull.path("stack");
        if (!stack.isObject()) {
            return Optional.empty();
        }
        return place(
                stack.path("number").asInt(),
                stack.path("position").asInt(),
                stack.path("size").asInt(),
                Json.text(stack.path("base"), "ref"));
    }

    /**
     * The place GraphQL gives: {@code stack { number size baseRefName }} and {@code stackEntry { position }} of a pull
     * request, empty when either is null.
     */
    static Optional<StackPlace> placeOfGraph(JsonNode pull) {
        JsonNode stack = pull.path("stack");
        JsonNode entry = pull.path("stackEntry");
        if (!stack.isObject() || !entry.isObject()) {
            return Optional.empty();
        }
        return place(
                stack.path("number").asInt(),
                entry.path("position").asInt(),
                stack.path("size").asInt(),
                Json.text(stack, "baseRefName"));
    }

    /** The fields of a pull request that {@link #placeOfGraph} reads. */
    static final String GRAPH_FIELDS = "stack { number size baseRefName } stackEntry { position }";

    private static Optional<StackPlace> place(int number, int position, int size, String base) {
        // A place GitHub words oddly is no place: the pull request still shows
        return number >= 1 && position >= 1 && position <= size
                ? Optional.of(new StackPlace(number, position, size, base))
                : Optional.empty();
    }

    private static WorkItem.State state(JsonNode pull) {
        if (pull.hasNonNull("merged_at")) {
            return WorkItem.State.MERGED;
        }
        return "closed".equals(Json.text(pull, "state")) ? WorkItem.State.CLOSED : WorkItem.State.OPEN;
    }

    /**
     * Why GitHub refused to show a stack, in words that say what to fix. GitHub's own reason is kept; the token never
     * is.
     */
    static IOException refused(GitHubHttp.Response answer, String path, String what) {
        String message = answer.message().strip();
        String reason = message.isEmpty() ? "" : " (" + message + ")";
        if (answer.status() == 403) {
            return new IOException("GitHub refused the " + what + reason
                    + ": a fine-grained token needs the \"Pull requests\" read permission, a classic token the repo"
                    + " scope for a private repository");
        }
        if (answer.status() == 404) {
            return new IOException("GitHub shows no " + what + " here" + reason
                    + ": the stack may be gone, or the token lacks the \"Pull requests\" read permission");
        }
        return GitHubHttp.listFailure(answer, path);
    }
}
