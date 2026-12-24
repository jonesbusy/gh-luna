package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The stacks of pull requests of a repository, read-only: one stack by its number, and the stack of a pull request.
 * Creating, extending, reordering and dissolving a stack stay with {@code gh stack} and GitHub.
 */
@Singleton
public class StackClient {

    private final GitHubHttp http;

    @Inject
    public StackClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    StackClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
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
