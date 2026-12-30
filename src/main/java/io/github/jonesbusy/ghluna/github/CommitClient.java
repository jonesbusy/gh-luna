package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.author;
import static io.github.jonesbusy.ghluna.github.Json.fileDiffs;
import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;
import static io.github.jonesbusy.ghluna.github.PullClient.COMMENTS_LIMIT;
import static io.github.jonesbusy.ghluna.github.PullClient.COMMENTS_PAGES;
import static io.github.jonesbusy.ghluna.github.PullClient.PAGE_LIMIT;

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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

/**
 * The commits of a repository: a branch's history, a search, a comparison, one commit with its files, checks and comments.
 * The writes are the comments of a commit, each once the user confirmed it.
 */
@Singleton
public class CommitClient {

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    private final GitHubHttp http;
    private final CheckReader checks;

    @Inject
    public CommitClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
        this.checks = new CheckReader(http);
    }

    CommitClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
        this.checks = new CheckReader(http);
    }

    /** GitHub gives at most this many files of a commit in one answer. */
    public static final int COMMIT_FILE_LIMIT = 300;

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
        JsonNode repository = http.graphql(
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
        String path = "/repos/" + repo.fullName() + "/compare/" + GitHubHttp.ref(base) + "..." + GitHubHttp.ref(head);
        GitHubHttp.Response response = http.get(path);
        if (response.status() == 404) {
            throw new IOException("Tag or branch missing or inaccessible: "
                    + GitHubHttp.failure(response, path).getMessage());
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode node = response.json();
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
        JsonNode node = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/compare/" + GitHubHttp.ref(baseSha) + "..." + GitHubHttp.ref(headSha)
                        + "?per_page=" + PAGE_LIMIT + "&page=" + Math.max(1, page),
                Optional.empty());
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
        JsonNode repository = http.graphql(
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

    static Commit commit(JsonNode node) {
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
        JsonNode node = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/commits/" + URLEncoder.encode(sha, StandardCharsets.UTF_8),
                Optional.empty());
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
            Future<Checks> checks = pool.submit(() -> this.checks.checks(repo, sha));
            Future<List<CommitChecks.Pull>> pulls = pool.submit(() -> commitPulls(repo, sha));
            Checks read;
            try {
                read = GitHubHttp.join(checks);
            } catch (IOException failure) {
                read = new Checks(List.of(), Optional.of(CheckReader.reasonOf(failure)));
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
        JsonNode answer = http.send(
                "GET",
                "/repos/" + repo.fullName() + "/commits/" + URLEncoder.encode(sha, StandardCharsets.UTF_8)
                        + "/pulls?per_page=100",
                Optional.empty());
        List<CommitChecks.Pull> pulls = new ArrayList<>();
        answer.forEach(node -> pulls.add(new CommitChecks.Pull(
                node.path("number").asInt(0),
                text(node, "title"),
                !text(node, "merged_at").isEmpty()
                        ? WorkItem.State.MERGED
                        : "closed".equals(text(node, "state")) ? WorkItem.State.CLOSED : WorkItem.State.OPEN)));
        return pulls.stream().filter(pull -> pull.number() > 0).toList();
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
        return commitComment(http.send("POST", commitCommentsPath(repo, sha), Optional.of(body)));
    }

    /** Blocking. Replaces the text of one comment on a commit: GitHub lets only its author do so. */
    public void editCommitComment(RepoRef repo, long id, String text) throws IOException {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("A comment cannot be blank");
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("body", text);
        http.send("PATCH", "/repos/" + repo.fullName() + "/comments/" + id, Optional.of(body));
    }

    /** Blocking. Deletes one comment on a commit: GitHub lets its author, and the repository's admins, do so. */
    public void deleteCommitComment(RepoRef repo, long id) throws IOException {
        http.send("DELETE", "/repos/" + repo.fullName() + "/comments/" + id, Optional.empty());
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
}
