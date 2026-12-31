package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.text;
import static io.github.jonesbusy.ghluna.github.PullClient.PAGE_LIMIT;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The branches and the tags of a repository, and the pull requests of branches.
 * The one write creates a tag, once the user confirmed it.
 */
@Singleton
public class BranchClient {

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    private final GitHubHttp http;

    @Inject
    public BranchClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    BranchClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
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
        String compare = after.isEmpty() ? " " + BRANCH_FIELDS : "";
        return http.graphql(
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

    private static final String BRANCH_FIELDS = """
            compare(headRef: $base) { aheadBy behindBy }
            branchProtectionRule {
              pattern requiresApprovingReviews requiredApprovingReviewCount requiresCodeOwnerReviews
              requiresStatusChecks requiresStrictStatusChecks isAdminEnforced allowsForcePushes allowsDeletions
            }
            """;

    private static Branch branch(String name, JsonNode node) {
        JsonNode rule = node.path("branchProtectionRule");
        if (!rule.isObject()) {
            return new Branch(name, gap(node));
        }
        boolean reviews = rule.path("requiresApprovingReviews").asBoolean(false);
        boolean checks = rule.path("requiresStatusChecks").asBoolean(false);
        return new Branch(
                name,
                gap(node),
                Optional.of(new Branch.Protection(
                        text(rule, "pattern"),
                        reviews ? rule.path("requiredApprovingReviewCount").asInt(0) : 0,
                        reviews && rule.path("requiresCodeOwnerReviews").asBoolean(false),
                        checks,
                        checks && rule.path("requiresStrictStatusChecks").asBoolean(false),
                        rule.path("isAdminEnforced").asBoolean(false),
                        rule.path("allowsForcePushes").asBoolean(false),
                        rule.path("allowsDeletions").asBoolean(false))));
    }

    private static Optional<DatedBranch> datedBranch(JsonNode node) {
        String name = text(node, "name");
        return name.isBlank()
                ? Optional.empty()
                : Optional.of(new DatedBranch(branch(name, node), instant(node.path("target"), "committedDate")));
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
                fields.append(" b%1$d: ref(qualifiedName: $b%1$d) { %2$s }".formatted(index, BRANCH_FIELDS));
            }
        }
        if (fields.isEmpty()) {
            return branches;
        }
        // A branch deleted meanwhile, or one GitHub cannot compare, is listed without the counts
        JsonNode found = http.partialGraphql(
                        "query(" + parameters + ") { repository(owner: $owner, name: $name) {" + fields + " } }",
                        variables,
                        "GitHub sent no answer")
                .path("repository");
        List<Branch> compared = new ArrayList<>();
        for (int index = 0; index < branches.size(); index++) {
            Branch branch = branches.get(index);
            JsonNode ref = found.path("b" + index);
            compared.add(ref.isObject() ? branch(branch.name(), ref) : branch);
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
        JsonNode refs =
                http.graphql("""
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
        return CommitClient.commit(
                http.send("GET", "/repos/" + repo.fullName() + "/commits/" + GitHubHttp.ref(branch), Optional.empty()));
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
            target = text(http.posted(base + "/tags", tag), "sha");
        }
        ObjectNode ref = JSON.createObjectNode();
        ref.put("ref", "refs/tags/" + name);
        ref.put("sha", target);
        http.posted(base + "/refs", ref);
    }

    /** A ref name in a path: each part encoded, the slashes between them kept. */
    private static String refPath(String name) {
        return Arrays.stream(name.split("/", -1)).map(GitHubHttp::segment).collect(Collectors.joining("/"));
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
        JsonNode repository = http.graphql(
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
                    .reduce(BranchClient::newer);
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
            JsonNode listed = http.send(
                    "GET",
                    "/repos/" + repo.fullName() + "/pulls?state=all&per_page=" + BRANCH_PULLS_READ + "&head="
                            + GitHubHttp.segment(owner + ":" + branch),
                    Optional.empty());
            for (JsonNode node : listed) {
                PullRequest pull = PullClient.pullRequest(repo, node);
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
        return found.stream().reduce(BranchClient::newer);
    }
}
