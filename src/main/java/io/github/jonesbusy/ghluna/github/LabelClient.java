package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.colors;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.PullClient.PAGE_LIMIT;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The labels of a repository, and how many issues and pull requests carry one.
 * The writes create or delete a label, each once the user confirmed it.
 */
@Singleton
public class LabelClient {

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    private final GitHubHttp http;

    @Inject
    public LabelClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    LabelClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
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
        JsonNode label = http.graphql("""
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
}
