package io.github.jonesbusy.ghluna.github;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Repository facts, forks, and fork sync: the write here needs a token that can write the fork's contents. */
@Singleton
public class RepoInfoClient {

    /** GitHub merges before it answers a fork sync. */
    private static final Duration SYNC_TIMEOUT = Duration.ofSeconds(60);

    private final Supplier<Optional<Token>> tokens;
    private final GitHubHttp http;

    /** The history GitHub counted for a commit, by repository and hash: it never changes. */
    private final Map<String, RepoStats.History> histories = new ConcurrentHashMap<>();

    private final Map<String, RepoStats.HashAlgorithm> hashes = new ConcurrentHashMap<>();

    @Inject
    public RepoInfoClient(TokenSource tokens) {
        this(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    RepoInfoClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this(tokens, () -> {}, endpoint);
    }

    /** {@code rejected} runs when GitHub refuses the token, so the next call looks for a fresh one. */
    RepoInfoClient(Supplier<Optional<Token>> tokens, Runnable rejected, String endpoint) {
        this.tokens = tokens;
        this.http = new GitHubHttp(tokens, rejected, endpoint);
    }

    /**
     * Blocking: call it off the UI thread. A repository GitHub cannot find is {@link RepoInfo.Gone}; a renamed one is
     * followed to its new name.
     */
    public RepoInfo details(RepoRef repo) {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return new RepoInfo.Unavailable("Sign in to see whether this is a fork");
        }
        Token value = token.get();
        String path = "/repos/" + repo.fullName();
        try {
            GitHubHttp.Response response =
                    http.exchange(value, "GET", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
            if (response.status() == 404) {
                return new RepoInfo.Gone(repo);
            }
            if (!response.ok()) {
                return unavailable(GitHubHttp.failure(response, path), value);
            }
            JsonNode found = response.json();
            Lineage lineage = Lineage.of(found);
            if (lineage.fork()
                    && found.path("parent").isObject()
                    && lineage.parent().isEmpty()) {
                throw new IOException("GitHub returned an unexpected parent name");
            }
            return new RepoInfo.Details(
                            repo,
                            lineage.fork(),
                            lineage.parent(),
                            Json.text(found, "default_branch"),
                            lineage.source(),
                            found.path("archived").asBoolean(false),
                            found.path("topics").isArray()
                                    ? Optional.of(topics(found.path("topics")))
                                    : Optional.empty())
                    .withAbout(about(found, "description"), about(found, "homepage"))
                    .withDiscussions(found.path("has_discussions").asBoolean(false));
        } catch (IOException | RuntimeException e) {
            return unavailable(e, value);
        }
    }

    /** A text field of the repository, empty when GitHub gives none: a null is never the text {@code null}. */
    private static Optional<String> about(JsonNode repository, String field) {
        String text = Json.text(repository, field);
        return text.isEmpty() ? Optional.empty() : Optional.of(text);
    }

    /**
     * Whether a repository is a fork, and of what: the repository it was forked from, and the root of the network.
     * Both are empty for a repository that is not a fork, and for a fork whose answer names neither.
     */
    private record Lineage(boolean fork, Optional<RepoRef> parent, Optional<RepoRef> source) {

        static Lineage of(JsonNode repository) {
            boolean fork = repository.path("fork").asBoolean(false);
            if (!fork) {
                return new Lineage(false, Optional.empty(), Optional.empty());
            }
            return new Lineage(true, named(repository.path("parent")), named(repository.path("source")));
        }

        private static Optional<RepoRef> named(JsonNode repository) {
            return RepoRef.parse(Json.text(repository, "full_name"));
        }

        /** Whether this is a fork of {@code repo}, directly or further down its network. */
        boolean forkOf(RepoRef repo) {
            // RepoRef compares names as GitHub does, ignoring case
            return fork
                    && (parent.filter(repo::equals).isPresent()
                            || source.filter(repo::equals).isPresent());
        }
    }

    /**
     * At most this many forks are read, in one page of GitHub's list: a popular repository has thousands, and the popup
     * does not page.
     */
    static final int FORK_LIMIT = 50;

    /** At most this many forks are read before forking, to find one the destination already has under another name. */
    static final int EXISTING_FORK_LIMIT = 300;

    /**
     * Forks of {@code repo}, read-only: the user's fork under {@code login} first, then the forks GitHub lists, at most
     * {@link #FORK_LIMIT} in all. Blocking: call it off the UI thread.
     */
    public RepoForks forks(RepoRef repo, Optional<String> login) {
        Optional<Token> token = tokens.get();
        if (token.isEmpty()) {
            return RepoForks.failed("Sign in to look for forks");
        }
        Token value = token.get();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            // Asked beside the list, which it comes before
            Future<Optional<RepoRef>> own = pool.submit(() ->
                    login.isEmpty() ? Optional.empty() : ownFork(value, repo, new RepoRef(login.get(), repo.name())));
            // The list alone: a missing repository answers 404 here as well
            String path = "/repos/" + repo.fullName() + "/forks?per_page=" + FORK_LIMIT;
            GitHubHttp.Response response =
                    http.exchange(value, "GET", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
            if (!response.ok()) {
                throw GitHubHttp.listFailure(response, path);
            }
            Set<RepoRef> found = new LinkedHashSet<>();
            GitHubHttp.join(own).ifPresent(found::add);
            for (JsonNode fork : response.json()) {
                if (found.size() >= FORK_LIMIT) {
                    break;
                }
                RepoRef.parse(Json.text(fork, "full_name")).ifPresent(found::add);
            }
            return RepoForks.of(List.copyOf(found));
        } catch (IOException | RuntimeException e) {
            return RepoForks.failed(reason(e, value));
        }
    }

    /**
     * Blocking. The forks of {@code repo} that the signed-in user owns or works on, whatever their names, the user's own
     * first. GitHub picks them, so a popular repository costs one call too.
     */
    public List<RepoRef> ownForks(RepoRef repo) throws IOException {
        JsonNode data = http.graphql(
                        """
                query($owner: String!, $name: String!) {
                  viewer { login }
                  repository(owner: $owner, name: $name) {
                    forks(first: 100, affiliations: [OWNER, ORGANIZATION_MEMBER, COLLABORATOR]) {
                      nodes { nameWithOwner }
                    }
                  }
                }""", GitHubHttp.variables(repo), "GitHub did not give the forks of " + repo.fullName())
                .path("data");
        String login = Json.text(data.path("viewer"), "login");
        return data.path("repository")
                .path("forks")
                .path("nodes")
                .valueStream()
                .flatMap(fork -> RepoRef.parse(Json.text(fork, "nameWithOwner")).stream())
                .sorted(Comparator.comparing(fork -> !fork.owner().equalsIgnoreCase(login)))
                .toList();
    }

    /** The repository with the same name under the user, when it is a fork of {@code repo}. */
    private Optional<RepoRef> ownFork(Token token, RepoRef repo, RepoRef candidate) throws IOException {
        if (candidate.equals(repo)) {
            return Optional.empty();
        }
        String path = "/repos/" + candidate.fullName();
        GitHubHttp.Response response =
                http.exchange(token, "GET", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.listFailure(response, path);
        }
        JsonNode found = response.json();
        return Lineage.of(found).forkOf(repo) ? RepoRef.parse(Json.text(found, "full_name")) : Optional.empty();
    }

    /** Returns GitHub's message on success. Throws with a readable reason otherwise. */
    public String syncFork(RepoRef fork, String branch) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("branch", branch);
        GitHubHttp.Response response = http.exchange(
                http.token(),
                "POST",
                "/repos/" + fork.fullName() + "/merge-upstream",
                Optional.of(body),
                Map.of(),
                SYNC_TIMEOUT);
        String message = response.message();
        return switch (response.status()) {
            case 200 -> message.isEmpty() ? "Fork synced." : message;
            case 403 -> throw new IOException("GitHub refused the sync: the token cannot write to " + fork.fullName());
            case 404 -> throw new IOException("GitHub cannot find " + fork.fullName() + " or the branch " + branch);
            case 409 -> throw new IOException("Sync conflicts with the upstream: resolve it on GitHub or locally");
            default -> throw new IOException(message.isEmpty() ? "GitHub answered HTTP " + response.status() : message);
        };
    }

    /**
     * Blocking. Forks {@code repo} into {@code target}: the signed-in user, or one of their organisations. Refused before
     * anything is written when {@code target} already has a repository of that name or a fork of {@code repo} under
     * another name: GitHub would otherwise answer with the existing fork, or quietly pick another name.
     *
     * @param organisation whether {@code target} is an organisation rather than the signed-in user
     * @return the new fork
     */
    public RepoRef createFork(RepoRef repo, String target, boolean organisation) throws IOException {
        if (repo.owner().equalsIgnoreCase(target)) {
            throw new IOException(repo.fullName() + " already belongs to " + target);
        }
        Token token = http.token();
        RepoRef sameName = new RepoRef(target, repo.name());
        GitHubHttp.Response existing = http.exchange(
                token, "GET", "/repos/" + sameName.fullName(), Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (existing.ok()) {
            throw new IOException(sameName.fullName() + " already exists: nothing was forked");
        }
        // Only a clear "not found" lets the fork go ahead: any other answer leaves the question open
        if (existing.status() != 404) {
            throw GitHubHttp.failure(existing, "/repos/" + sameName.fullName());
        }
        Optional<RepoRef> fork = existingFork(repo, target);
        if (fork.isPresent()) {
            throw new IOException(target + " already has a fork of " + repo.fullName() + ": "
                    + fork.get().fullName());
        }
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        if (organisation) {
            body.put("organization", target);
        }
        GitHubHttp.Response response = http.exchange(
                token, "POST", "/repos/" + repo.fullName() + "/forks", Optional.of(body), Map.of(), SYNC_TIMEOUT);
        if (!response.ok()) {
            String message = response.message();
            throw new IOException(
                    switch (response.status()) {
                        case 403 ->
                            "GitHub refused the fork: " + (message.isEmpty() ? "the token cannot create it" : message);
                        case 404 -> "GitHub cannot find " + repo.fullName() + " or " + target;
                        default -> message.isEmpty() ? "GitHub answered HTTP " + response.status() : message;
                    });
        }
        return RepoRef.parse(response.json().path("full_name").asText(""))
                .orElseThrow(() -> new IOException("GitHub did not say where the fork is"));
    }

    /** A fork of {@code repo} owned by {@code owner}, among the first {@link #EXISTING_FORK_LIMIT} GitHub lists. */
    private Optional<RepoRef> existingFork(RepoRef repo, String owner) throws IOException {
        for (int page = 1; page <= EXISTING_FORK_LIMIT / 100; page++) {
            JsonNode forks = http.send(
                    "GET", "/repos/" + repo.fullName() + "/forks?per_page=100&page=" + page, Optional.empty());
            for (JsonNode fork : forks) {
                if (owner.equalsIgnoreCase(fork.path("owner").path("login").asText(""))) {
                    return RepoRef.parse(fork.path("full_name").asText(""));
                }
            }
            if (forks.size() < 100) {
                break;
            }
        }
        return Optional.empty();
    }

    /**
     * Blocking. Deletes {@code fork}, after GitHub confirms it is a fork owned by {@code login}: a repository that is not
     * a fork, or that someone else owns, is never deleted. GitHub needs the token's {@code delete_repo} scope.
     */
    public void deleteFork(RepoRef fork, String login) throws IOException {
        JsonNode found = http.send("GET", "/repos/" + fork.fullName(), Optional.empty());
        if (!found.path("fork").asBoolean(false)) {
            throw new IOException(fork.fullName() + " is not a fork: gh-luna deletes forks only");
        }
        if (!login.equalsIgnoreCase(found.path("owner").path("login").asText(""))) {
            throw new IOException(fork.fullName() + " is not yours: gh-luna deletes your own forks only");
        }
        GitHubHttp.Response response = http.exchange(
                http.token(), "DELETE", "/repos/" + fork.fullName(), Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            return;
        }
        if (response.status() == 403 || response.status() == 404) {
            throw new IOException("GitHub refused to delete " + fork.fullName()
                    + ": the token needs the delete_repo scope. Run gh auth refresh -s delete_repo");
        }
        throw GitHubHttp.failure(response, "/repos/" + fork.fullName());
    }

    /** The most branches of a fork whose pull requests are read: a fork with more is not checked to the end. */
    static final int BRANCH_LIMIT = 100;

    /** Open pull requests listed by name, into the fork and from each branch: the most GraphQL returns at once. */
    static final int PULLS_LIMIT = 100;

    /**
     * Blocking. The open pull requests that deleting {@code fork} would close: those from its branches, wherever they
     * go, and those into it, as {@code owner/name#number}. The first {@link #PULLS_LIMIT} of each are named, and the
     * total counts the others from GitHub's {@code totalCount}. Refused when the fork has more branches than {@link
     * #BRANCH_LIMIT}: an answer that read only some of them would say "none" too early.
     */
    public OpenPulls openPulls(RepoRef fork) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("query", """
                query($owner: String!, $name: String!, $limit: Int!, $pulls: Int!) {
                  repository(owner: $owner, name: $name) {
                    pullRequests(states: OPEN, first: $pulls) {
                      totalCount nodes { number repository { nameWithOwner } }
                    }
                    refs(refPrefix: "refs/heads/", first: $limit) {
                      totalCount
                      nodes {
                        associatedPullRequests(states: OPEN, first: $pulls) {
                          totalCount nodes { number repository { nameWithOwner } }
                        }
                      }
                    }
                  }
                }""");
        ObjectNode variables = body.putObject("variables");
        variables.put("owner", fork.owner());
        variables.put("name", fork.name());
        variables.put("limit", BRANCH_LIMIT);
        variables.put("pulls", PULLS_LIMIT);
        JsonNode reply = http.send("POST", "/graphql", Optional.of(body));
        GitHubHttp.refuseErrors(reply, "GitHub did not list the pull requests");
        JsonNode repository = reply.path("data").path("repository");
        if (repository.isMissingNode() || repository.isNull()) {
            throw new IOException("GitHub cannot find " + fork.fullName());
        }
        JsonNode refs = repository.path("refs");
        if (refs.path("totalCount").asInt(0) > BRANCH_LIMIT) {
            throw new IOException(fork.fullName() + " has more than " + BRANCH_LIMIT
                    + " branches: its pull requests were not all checked");
        }
        Set<String> pulls = new LinkedHashSet<>();
        int unnamed = unnamed(repository.path("pullRequests"), pulls);
        for (JsonNode ref : refs.path("nodes")) {
            unnamed += unnamed(ref.path("associatedPullRequests"), pulls);
        }
        return new OpenPulls(List.copyOf(pulls), pulls.size() + unnamed);
    }

    /** Adds the pull requests a connection names to {@code pulls}, and returns how many more it counts. */
    private static int unnamed(JsonNode connection, Set<String> pulls) {
        JsonNode nodes = connection.path("nodes");
        nodes.forEach(node -> pulls.add(pullName(node)));
        return Math.max(0, connection.path("totalCount").asInt(nodes.size()) - nodes.size());
    }

    private static String pullName(JsonNode node) {
        return node.path("repository").path("nameWithOwner").asText("") + "#"
                + node.path("number").asInt(0);
    }

    /**
     * Blocking. How the user watches {@code repo}, as GraphQL's {@code viewerSubscription} says. Empty when GitHub
     * answers null, which its schema allows: the state is then unknown, and never guessed.
     */
    public Optional<Subscription> watching(RepoRef repo) throws IOException {
        return Subscription.of(watchState(repo).path("viewerSubscription").asText(""));
    }

    /**
     * The facts the overview reads after the repository's: the licence GitHub recognises, by its name, how the user
     * watches it, and its stars.
     */
    public record LicenceAndWatch(
            Optional<String> licence, Optional<Subscription> watching, Optional<RepoInfo.Stars> stars) {

        public LicenceAndWatch {
            stars = stars == null ? Optional.empty() : stars;
        }

        public LicenceAndWatch(Optional<String> licence, Optional<Subscription> watching) {
            this(licence, watching, Optional.empty());
        }
    }

    /**
     * Blocking. The licence, the watch state and the stars of {@code repo} in one GraphQL call: the REST repository
     * carries the licence too, but not how the user watches it.
     */
    public LicenceAndWatch licenceAndWatch(RepoRef repo) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        JsonNode repository = http.graphql("""
                        query($owner: String!, $name: String!) {
                          repository(owner: $owner, name: $name) {
                            viewerSubscription licenseInfo { name } stargazerCount viewerHasStarred
                          }
                        }""", variables, "GitHub did not answer")
                .path("data")
                .path("repository");
        if (repository.isMissingNode() || repository.isNull()) {
            throw new IOException("GitHub cannot find " + repo.fullName());
        }
        // A null watch state is no reason to lose the stars and the licence read with it
        Optional<Subscription> watching =
                Subscription.of(repository.path("viewerSubscription").asText(""));
        String licence = repository.path("licenseInfo").path("name").asText("");
        Optional<RepoInfo.Stars> stars = repository.path("stargazerCount").isNumber()
                ? Optional.of(new RepoInfo.Stars(
                        repository.path("stargazerCount").asInt(0),
                        repository.path("viewerHasStarred").asBoolean(false)))
                : Optional.empty();
        return new LicenceAndWatch(licence.isBlank() ? Optional.empty() : Optional.of(licence), watching, stars);
    }

    /**
     * Blocking. The figures of {@code repo} on {@code branch}, or on its default branch: {@code partial} gets what one
     * GraphQL call says, then the first commit, before the contributors GitHub counts. A figure GitHub refuses, such as
     * the contributors of a very large repository, stays empty.
     */
    public RepoStats stats(RepoRef repo, Optional<String> branch, Consumer<RepoStats> partial) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("ref", branch.map(name -> "refs/heads/" + name).orElse("HEAD"));
        JsonNode repository = http.graphql("""
                query($owner: String!, $name: String!, $ref: String!) {
                  repository(owner: $owner, name: $name) {
                    isEmpty defaultBranchRef { name }
                    object(expression: $ref) { ... on Commit { oid authoredDate history { totalCount } } }
                    heads: refs(refPrefix: "refs/heads/") { totalCount }
                    tags: refs(refPrefix: "refs/tags/") { totalCount }
                  }
                }""", variables, "GitHub did not answer")
                .path("data")
                .path("repository");
        if (repository.isMissingNode() || repository.isNull()) {
            throw new IOException("GitHub cannot find " + repo.fullName());
        }
        JsonNode head = repository.path("object");
        Optional<Long> commits = number(head.path("history").path("totalCount"));
        RepoStats stats = new RepoStats(
                false,
                branch.or(() -> Optional.of(
                                repository.path("defaultBranchRef").path("name").asText(""))
                        .filter(name -> !name.isEmpty())),
                instant(head.path("authoredDate").asText("")),
                new RepoStats.History(commits, Optional.empty(), Optional.empty()),
                number(repository.path("heads").path("totalCount")).map(Long::intValue),
                Optional.empty(),
                number(repository.path("tags").path("totalCount")).map(Long::intValue),
                Optional.empty(),
                repository.path("isEmpty").asBoolean(false),
                false,
                Optional.empty(),
                Optional.ofNullable(hashes.get(repo.fullName())),
                Optional.empty());
        String sha = head.path("oid").asText("");
        RepoStats.History known = histories.get(repo.fullName() + "@" + sha);
        boolean counted = known != null || sha.isEmpty() || commits.isEmpty();
        if (known != null) {
            stats = stats.withHistory(known);
        }
        if (counted && stats.hash().isPresent()) {
            return stats;
        }
        partial.accept(stats);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            RepoStats read = stats;
            Future<Optional<RepoStats.HashAlgorithm>> hash =
                    pool.submit(() -> read.hash().isPresent() ? read.hash() : hashAlgorithm(repo));
            if (counted) {
                return stats.withHash(GitHubHttp.join(hash));
            }
            Future<Optional<Integer>> contributors = pool.submit(() -> contributors(repo));
            RepoStats.History history = stats.history().withFirst(firstCommit(repo, sha, commits.get()));
            stats = stats.withHistory(history).withHash(GitHubHttp.join(hash));
            partial.accept(stats);
            history = history.withContributors(GitHubHttp.join(contributors));
            if (history.complete()) {
                histories.put(repo.fullName() + "@" + sha, history);
            }
            return stats.withHistory(history);
        }
    }

    /** How the repository names its commits, which never changes; empty when GitHub does not say. */
    private Optional<RepoStats.HashAlgorithm> hashAlgorithm(RepoRef repo) {
        try {
            GitHubHttp.Response response = http.get("/repos/" + repo.fullName() + "/hash-algorithm");
            Optional<RepoStats.HashAlgorithm> hash = response.ok()
                    ? RepoStats.HashAlgorithm.of(
                            response.json().path("hash_algorithm").asText(""))
                    : Optional.empty();
            hash.ifPresent(found -> hashes.put(repo.fullName(), found));
            return hash;
        } catch (IOException refused) {
            return Optional.empty();
        }
    }

    /** When the oldest commit was authored: GitHub lists the newest first, so it is alone on the last page. */
    private Optional<Instant> firstCommit(RepoRef repo, String sha, long commits) {
        try {
            GitHubHttp.Response response =
                    http.get("/repos/" + repo.fullName() + "/commits?sha=" + sha + "&per_page=1&page=" + commits);
            return response.ok()
                    ? instant(response.json()
                            .path(0)
                            .path("commit")
                            .path("author")
                            .path("date")
                            .asText(""))
                    : Optional.empty();
        } catch (IOException refused) {
            return Optional.empty();
        }
    }

    /** One contributor per page, so the last page is how many there are; GitHub refuses it on a very large history. */
    private Optional<Integer> contributors(RepoRef repo) {
        try {
            GitHubHttp.Response response = http.get("/repos/" + repo.fullName() + "/contributors?per_page=1&anon=true");
            if (!response.ok() || response.json().isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(response.link().map(GitHubHttp::lastPage).orElse(1));
        } catch (IOException refused) {
            return Optional.empty();
        }
    }

    private static Optional<Long> number(JsonNode node) {
        return node.isNumber() ? Optional.of(node.asLong()) : Optional.empty();
    }

    private static Optional<Instant> instant(String text) {
        try {
            return Optional.of(Instant.parse(text));
        } catch (DateTimeParseException missing) {
            return Optional.empty();
        }
    }

    /**
     * Blocking. Stars {@code repo} for the signed-in user ({@code PUT /user/starred/{owner}/{repo}}), or with {@code
     * starred} false unstars it ({@code DELETE}). Both are idempotent on GitHub: starring a starred repository changes
     * nothing.
     */
    public void star(RepoRef repo, boolean starred) throws IOException {
        String path = "/user/starred/" + repo.fullName();
        GitHubHttp.Response response = http.exchange(
                http.token(), starred ? "PUT" : "DELETE", path, Optional.empty(), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            return;
        }
        if (response.status() == 403 || response.status() == 404) {
            throw new IOException("GitHub refused to " + (starred ? "star " : "unstar ") + repo.fullName()
                    + ": the token may lack the right to star repositories");
        }
        throw GitHubHttp.failure(response, path);
    }

    /**
     * Blocking. Watches {@code repo} (all activity), stops watching it (participating and @mentions only) or ignores it,
     * with GraphQL's {@code updateSubscription}. It is read first, so a state the user already has is reported.
     */
    public void watch(RepoRef repo, Subscription state) throws IOException {
        JsonNode repository = watchState(repo);
        String id = repository.path("id").asText("");
        if (!repository.path("viewerCanSubscribe").asBoolean(false)) {
            throw new IOException("GitHub does not let you watch " + repo.fullName());
        }
        if (state.apiValue().equals(repository.path("viewerSubscription").asText(""))) {
            throw new IOException("You already have " + repo.fullName() + " on " + state.watchLabel());
        }
        ObjectNode variables = GitHubHttp.JSON.createObjectNode();
        variables.put("id", id);
        variables.put("state", state.apiValue());
        http.graphql("""
                mutation($id: ID!, $state: SubscriptionState!) {
                  updateSubscription(input: {subscribableId: $id, state: $state}) { subscribable { viewerSubscription } }
                }""", variables, "GitHub refused the change");
    }

    private JsonNode watchState(RepoRef repo) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        JsonNode repository = http.graphql("""
                        query($owner: String!, $name: String!) {
                          repository(owner: $owner, name: $name) { id viewerSubscription viewerCanSubscribe }
                        }""", variables, "GitHub did not answer")
                .path("data")
                .path("repository");
        if (repository.isMissingNode() || repository.isNull()) {
            throw new IOException("GitHub cannot find " + repo.fullName());
        }
        return repository;
    }

    /**
     * Blocking. Archives {@code repo}, which makes it read-only on GitHub, or with {@code archived} false makes it
     * writable again. GitHub lets only an admin of the repository do either.
     */
    public void setArchived(RepoRef repo, boolean archived) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("archived", archived);
        patchRepository(repo, body, archived ? "archive" : "unarchive");
    }

    /**
     * Blocking. Makes {@code repo} private, or public with {@code privateRepo} false. GitHub lets only an admin of the
     * repository do it, and refuses it for a fork.
     */
    public void setVisibility(RepoRef repo, boolean privateRepo) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        body.put("visibility", privateRepo ? "private" : "public");
        patchRepository(repo, body, privateRepo ? "make private" : "make public");
    }

    /** Blocking. The settings of {@code repo} as they are now, read-only. */
    public RepoSettings settings(RepoRef repo) throws IOException {
        return settings(http.send("GET", "/repos/" + repo.fullName(), Optional.empty()));
    }

    /**
     * Blocking. Sends {@code changes} and nothing else, and returns the settings GitHub then has. GitHub refuses it
     * without the rights on the repository.
     */
    public RepoSettings changeSettings(RepoRef repo, RepoSettings.Changes changes) throws IOException {
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        changes.description().ifPresent(text -> body.put("description", text));
        for (RepoSettings.Flag flag : RepoSettings.Flag.values()) {
            if (changes.flags().containsKey(flag)) {
                body.put(flag.api(), changes.flags().get(flag));
            }
        }
        for (CommitText text : changes.messages()) {
            body.put(messageField(text.method(), "title"), text.title());
            body.put(messageField(text.method(), "message"), text.message());
        }
        return settings(patchRepository(repo, body, "change the settings of").json());
    }

    private static RepoSettings settings(JsonNode repository) {
        JsonNode role = repository.path("permissions");
        return new RepoSettings(
                Json.text(repository, "description"),
                mergeSettings(repository),
                role.path("admin").asBoolean(false) || role.path("maintain").asBoolean(false),
                repository.path("archived").asBoolean(false));
    }

    private static Optional<RepoSettings.Merge> mergeSettings(JsonNode repository) {
        if (!repository.has(RepoSettings.Flag.MERGE_COMMITS.api())) {
            return Optional.empty();
        }
        Set<RepoSettings.Flag> on = EnumSet.noneOf(RepoSettings.Flag.class);
        for (RepoSettings.Flag flag : RepoSettings.Flag.values()) {
            if (repository.path(flag.api()).asBoolean(false)) {
                on.add(flag);
            }
        }
        Map<MergeMethod, CommitText> messages = new EnumMap<>(MergeMethod.class);
        for (MergeMethod method : List.of(MergeMethod.MERGE, MergeMethod.SQUASH)) {
            CommitText.of(
                            method,
                            Json.text(repository, messageField(method, "title")),
                            Json.text(repository, messageField(method, "message")))
                    .ifPresent(text -> messages.put(method, text));
        }
        return Optional.of(new RepoSettings.Merge(on, messages));
    }

    /** {@code merge_commit_title}, or {@code squash_merge_commit_title} for a squash. */
    private static String messageField(MergeMethod method, String part) {
        return (method == MergeMethod.SQUASH ? "squash_merge_commit_" : "merge_commit_") + part;
    }

    /** GitHub's limit on the topics of one repository. */
    public static final int TOPIC_LIMIT = 20;

    /** Blocking. The topics of {@code repo}, in GitHub's order. */
    public List<String> topics(RepoRef repo) throws IOException {
        return topics(http.send("GET", "/repos/" + repo.fullName() + "/topics", Optional.empty())
                .path("names"));
    }

    /**
     * Blocking. Adds {@code topic} to {@code repo}, or removes it with {@code add} false, and returns the topics GitHub
     * then has. GitHub only replaces the whole list, so the topics are read again first: a topic someone else changed
     * meanwhile is kept, and a change already made is reported rather than sent.
     */
    public List<String> changeTopic(RepoRef repo, String topic, boolean add) throws IOException {
        List<String> current = topics(repo);
        List<String> next = new ArrayList<>(current);
        if (add) {
            if (current.contains(topic)) {
                throw new IOException(repo.fullName() + " already has the topic " + topic);
            }
            if (current.size() >= TOPIC_LIMIT) {
                throw new IOException(
                        repo.fullName() + " already has " + TOPIC_LIMIT + " topics, the most GitHub allows");
            }
            next.add(topic);
        } else if (!next.remove(topic)) {
            throw new IOException(repo.fullName() + " no longer has the topic " + topic);
        }
        ObjectNode body = GitHubHttp.JSON.createObjectNode();
        ArrayNode names = body.putArray("names");
        next.forEach(names::add);
        String path = "/repos/" + repo.fullName() + "/topics";
        GitHubHttp.Response response =
                http.exchange(http.token(), "PUT", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            JsonNode reply = response.json();
            return reply.has("names") ? topics(reply.path("names")) : List.copyOf(next);
        }
        if (response.status() == 403 || response.status() == 404) {
            throw new IOException("GitHub refused to change the topics of " + repo.fullName()
                    + ": it needs admin rights on the repository");
        }
        throw GitHubHttp.failure(response, path);
    }

    private static List<String> topics(JsonNode names) {
        return names.valueStream()
                .map(name -> name.asText(""))
                .filter(name -> !name.isEmpty())
                .toList();
    }

    /** Sends {@code body} to {@code repo} and returns GitHub's answer, or says why it refused. */
    private GitHubHttp.Response patchRepository(RepoRef repo, ObjectNode body, String what) throws IOException {
        String path = "/repos/" + repo.fullName();
        GitHubHttp.Response response =
                http.exchange(http.token(), "PATCH", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        if (response.ok()) {
            return response;
        }
        if (response.status() == 403 || response.status() == 404) {
            throw new IOException(
                    "GitHub refused to " + what + " " + repo.fullName() + ": it needs admin rights on the repository");
        }
        throw GitHubHttp.failure(response, path);
    }

    private static RepoInfo unavailable(Exception e, Token token) {
        return new RepoInfo.Unavailable(reason(e, token));
    }

    /** The first line of the error, never the token, and never a URL or a JSON body that slipped into it. */
    static String reason(Exception e, Token token) {
        String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        String line = message.replace(token.value(), "***").lines().findFirst().orElse(message);
        if (line.startsWith("http://") || line.startsWith("https://") || line.contains("{\"")) {
            return "GitHub did not answer as expected";
        }
        return line;
    }
}
