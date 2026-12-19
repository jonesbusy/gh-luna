package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.CloneFiles;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The files of a branch on GitHub, for a repository that is not cloned: its tree, one file's text, its README and the
 * blame of a file. Read-only: it makes no change.
 */
@Singleton
public class ContentClient {

    private final GitHubHttp http;

    @Inject
    public ContentClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    ContentClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /**
     * The files of a branch at one commit.
     *
     * @param commit the sha the files were read at, so that a file opened later is the one listed
     * @param paths the path of each file, folders between names with {@code /}
     * @param truncated whether GitHub left files out: it stops past 100,000 entries or 7 MB
     */
    public record Tree(String commit, List<String> paths, boolean truncated) {

        public Tree {
            paths = List.copyOf(paths);
        }
    }

    /** The README GitHub shows on the repository's page: its path and its Markdown. */
    public record Readme(String path, String text) {}

    /**
     * Blocking. The files of {@code ref}, a branch or a tag, or of the default branch when empty. The ref is first read
     * as a commit, since GitHub's tree call takes a sha, and a name with a {@code /} in it is safest as a query.
     */
    public Tree tree(RepoRef repo, Optional<String> ref) throws IOException {
        String path = "/repos/" + repo.fullName() + "/commits?per_page=1"
                + ref.map(name -> "&sha=" + URLEncoder.encode(name, StandardCharsets.UTF_8))
                        .orElse("");
        GitHubHttp.Response response = get(path);
        if (response.status() == 409) {
            throw new IOException("The repository is empty: it has no files yet");
        }
        if (ref.isPresent() && (response.status() == 404 || response.status() == 422)) {
            throw new IOException("No branch or tag named " + ref.get());
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode head = response.json().path(0);
        String commit = text(head, "sha");
        String tree = text(head.path("commit").path("tree"), "sha");
        if (commit.isEmpty() || tree.isEmpty()) {
            throw new IOException("GitHub gave no commit for " + ref.orElse("the default branch"));
        }
        JsonNode answer =
                http.send("GET", "/repos/" + repo.fullName() + "/git/trees/" + tree + "?recursive=1", Optional.empty());
        List<String> paths = new ArrayList<>();
        answer.path("tree").forEach(entry -> {
            if ("blob".equals(text(entry, "type")) && !text(entry, "path").isEmpty()) {
                paths.add(text(entry, "path"));
            }
        });
        return new Tree(commit, paths, answer.path("truncated").asBoolean(false));
    }

    /**
     * Blocking. The text of {@code path} at {@code commit}. Refused, as a clone's file is, when it is larger than
     * {@link CloneFiles#MAX_BYTES} or not UTF-8 text, and when it is a link or a submodule.
     */
    public String file(RepoRef repo, String path, String commit) throws IOException {
        String url = "/repos/" + repo.fullName() + "/contents/" + segments(path) + "?ref=" + commit;
        GitHubHttp.Response response = get(url);
        if (response.status() == 404) {
            throw new IOException(path + " is not on GitHub at this commit");
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, url);
        }
        JsonNode node = response.json();
        if (node.isArray()) {
            throw new IOException(path + " is a folder");
        }
        return switch (text(node, "type")) {
            case "file" -> decoded(node);
            case "symlink" -> throw new IOException("A link to " + text(node, "target") + ": nothing to show");
            case "submodule" -> throw new IOException("A submodule: nothing to show");
            default -> throw new IOException(path + " is not a file");
        };
    }

    /** Blocking. The README of the repository at {@code commit}, or empty when it has none. */
    public Optional<Readme> readme(RepoRef repo, String commit) throws IOException {
        String url = "/repos/" + repo.fullName() + "/readme?ref=" + commit;
        GitHubHttp.Response response = get(url);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, url);
        }
        JsonNode node = response.json();
        return Optional.of(new Readme(text(node, "path"), decoded(node)));
    }

    /**
     * Blocking. Who last changed each line of {@code path} at {@code commit}. Only GraphQL has a blame: REST has none.
     */
    public Blame blame(RepoRef repo, String path, String commit) throws IOException {
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        variables.put("owner", repo.owner());
        variables.put("name", repo.name());
        variables.put("oid", commit);
        variables.put("path", path);
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("query", """
                query($owner: String!, $name: String!, $oid: GitObjectID!, $path: String!) {
                  repository(owner: $owner, name: $name) {
                    object(oid: $oid) {
                      ... on Commit {
                        blame(path: $path) {
                          ranges {
                            startingLine
                            endingLine
                            commit { oid messageHeadline authoredDate author { name user { login } } }
                          }
                        }
                      }
                    }
                  }
                }
                """);
        body.set("variables", variables);
        JsonNode reply = http.send("POST", "/graphql", Optional.of(body));
        JsonNode errors = reply.path("errors");
        if (errors.isArray() && !errors.isEmpty()) {
            String message = errors.get(0).path("message").asText("");
            throw new IOException(message.isEmpty() ? "GitHub gave no blame for " + path : message);
        }
        JsonNode blame = reply.path("data").path("repository").path("object").path("blame");
        if (!blame.path("ranges").isArray()) {
            throw new IOException("GitHub gave no blame for " + path);
        }
        List<Blame.Range> ranges = new ArrayList<>();
        blame.path("ranges").forEach(range -> {
            JsonNode node = range.path("commit");
            JsonNode author = node.path("author");
            String login = text(author.path("user"), "login");
            ranges.add(new Blame.Range(
                    range.path("startingLine").asInt(),
                    range.path("endingLine").asInt(),
                    new Commit(
                            text(node, "oid"),
                            text(node, "messageHeadline"),
                            login.isEmpty() ? text(author, "name") : login,
                            Json.instant(node, "authoredDate"))));
        });
        return new Blame(ranges);
    }

    private GitHubHttp.Response get(String path) throws IOException {
        return http.exchange(http.token(), "GET", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
    }

    /** GitHub sends a file's content in base64 up to 1 MB, and none past it: the same bound as a clone's file. */
    private static String decoded(JsonNode node) throws IOException {
        long size = node.path("size").asLong(0);
        if (size > CloneFiles.MAX_BYTES || (size > 0 && !"base64".equals(text(node, "encoding")))) {
            throw new IOException(CloneFiles.tooLarge(size));
        }
        try {
            return CloneFiles.text(Base64.getMimeDecoder().decode(text(node, "content")));
        } catch (IllegalArgumentException invalid) {
            throw new IOException("GitHub sent content that is not base64", invalid);
        }
    }

    private static String segments(String path) {
        return String.join(
                "/",
                List.of(path.split("/")).stream()
                        .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8)
                                .replace("+", "%20"))
                        .toList());
    }
}
