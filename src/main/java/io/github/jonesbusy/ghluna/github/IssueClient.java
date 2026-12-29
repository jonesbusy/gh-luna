package io.github.jonesbusy.ghluna.github;

import static io.github.jonesbusy.ghluna.github.Json.author;
import static io.github.jonesbusy.ghluna.github.Json.colors;
import static io.github.jonesbusy.ghluna.github.Json.instant;
import static io.github.jonesbusy.ghluna.github.Json.logins;
import static io.github.jonesbusy.ghluna.github.Json.names;
import static io.github.jonesbusy.ghluna.github.Json.text;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * The issues of a repository: one issue, its templates, and what it is linked to, with the links of a pull request.
 * The writes create, assign, close, reopen, pin, transfer, rename, describe or relate an issue, or create a branch linked to it, each once the user confirmed it.
 */
@Singleton
public class IssueClient {

    private static final ObjectMapper JSON = GitHubHttp.JSON;

    private final GitHubHttp http;

    @Inject
    public IssueClient(TokenSource tokens) {
        this.http = new GitHubHttp(tokens::find, tokens::forget, GitHubViewerClient.DEFAULT_ENDPOINT);
    }

    IssueClient(Supplier<Optional<Token>> tokens, String endpoint) {
        this.http = new GitHubHttp(tokens, () -> {}, endpoint);
    }

    /** Linked pull requests and issues read per request, of each kind: the most GraphQL returns at once. */
    public static final int LINKED_LIMIT = 100;

    /** Requests read at most for one kind of linked item: ten thousand, so in practice all of them. */
    static final int LINKED_PAGES = 100;

    /** The fields read of each linked item. */
    private static final String LINKED_FIELDS = "number title state url repository { nameWithOwner }";

    /** The fields read of an issue or a pull request that is either, with the kind it is. */
    private static final String EITHER_FIELDS =
            "__typename ... on Issue { " + LINKED_FIELDS + " } ... on PullRequest { " + LINKED_FIELDS + " }";

    /** The fields read of each event of the timeline where another item mentions this one. */
    private static final String MENTION_FIELDS = "... on CrossReferencedEvent { source { " + EITHER_FIELDS + " } }";

    /** The fields read of each branch linked to an issue. */
    private static final String BRANCH_FIELDS = "ref { name repository { nameWithOwner } }";

    /** The timeline's events that are mentions: GitHub's "mentioned this" entries. */
    private static final String MENTION_ARGUMENTS = ", itemTypes: [CROSS_REFERENCED_EVENT]";

    /** References a conversation names that one read asks GitHub about at most: the first ones, in reading order. */
    public static final int MENTIONS_LIMIT = 50;

    /** Blocking. One issue, with its description. */
    public Issue issue(RepoRef repo, int number) throws IOException {
        JsonNode node = http.send("GET", "/repos/" + repo.fullName() + "/issues/" + number, Optional.empty());
        return new Issue(
                repo,
                node.path("number").asInt(),
                text(node, "title"),
                author(node),
                "closed".equals(node.path("state").asText()) ? WorkItem.State.CLOSED : WorkItem.State.OPEN,
                text(node, "state_reason"),
                instant(node, "created_at"),
                text(node, "html_url"),
                logins(node.path("assignees")),
                names(node.path("labels")),
                text(node, "body"),
                colors(node.path("labels")),
                PullClient.tally(node.path("reactions")),
                Optional.empty(),
                PullClient.lock(node));
    }

    /** Blocking. Checks Copilot cloud availability and identifies the open issue and default branch. */
    public CopilotTarget copilotTarget(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        JsonNode repository = http.graphql("""
                query($owner: String!, $name: String!, $number: Int!) {
                  repository(owner: $owner, name: $name) {
                    id nameWithOwner viewerPermission
                    defaultBranchRef { name }
                    issue(number: $number) { id }
                    suggestedActors(capabilities: [CAN_BE_ASSIGNED], first: 100) {
                      nodes { __typename login }
                    }
                  }
                }""", variables, "Could not check Copilot cloud availability")
                .path("data")
                .path("repository");
        String repositoryId = text(repository, "id");
        String issueId = text(repository.path("issue"), "id");
        String branch = text(repository.path("defaultBranchRef"), "name");
        if (repositoryId.isBlank() || !repo.fullName().equalsIgnoreCase(text(repository, "nameWithOwner"))) {
            throw new IOException("Could not verify repository " + repo.fullName());
        }
        if (issueId.isBlank() || branch.isBlank()) {
            throw new IOException("Could not verify issue #" + number + " and its default branch");
        }
        // REST includes bot assignees as well as the human users.
        JsonNode issue = issueNode(repo, number);
        if (!issueId.equals(text(issue, "node_id"))
                || issue.path("number").asInt() != number
                || !"open".equals(text(issue, "state"))
                || !issue.path("assignees").isArray()) {
            throw new IOException("Could not verify open issue #" + number + " and its assignees");
        }
        boolean assigned = assignedToCopilot(issue);
        if (!assigned) {
            requireCopilot(repository);
        }
        return new CopilotTarget(branch, assigned, repositoryId, issueId);
    }

    private static void requireCopilot(JsonNode repository) throws IOException {
        if (!List.of("WRITE", "MAINTAIN", "ADMIN").contains(text(repository, "viewerPermission"))) {
            throw new IOException("Assigning Copilot cloud requires write access to the repository");
        }
        JsonNode actors = repository.path("suggestedActors").path("nodes");
        if (!actors.isArray()) {
            throw new IOException("Could not check Copilot cloud availability");
        }
        for (JsonNode actor : actors) {
            if ("Bot".equals(text(actor, "__typename")) && CopilotTarget.LOGIN.equalsIgnoreCase(text(actor, "login"))) {
                return;
            }
        }
        throw new IOException("Copilot cloud is unavailable for this repository or account");
    }

    private static boolean assignedToCopilot(JsonNode issue) {
        return logins(issue.path("assignees")).stream().anyMatch(CopilotTarget::isAgent);
    }

    /** Blocking. Adds only Copilot after confirmation, preserving even assignees added during the prompt. */
    public void assignCopilot(RepoRef repo, int number, CopilotTarget confirmed, String instructions)
            throws IOException {
        CopilotTarget current = copilotTarget(repo, number);
        if (current.assigned()) {
            throw new IOException("Copilot is already assigned to #" + number);
        }
        if (!confirmed.branch().equals(current.branch())) {
            throw new IOException("Default branch changed to " + current.branch() + ". Confirm the new target first.");
        }
        if (!confirmed.equals(current)) {
            throw new IOException("The issue or repository changed. Check the target again.");
        }
        ObjectNode body = JSON.createObjectNode();
        body.putArray("assignees").add(CopilotTarget.REST_LOGIN);
        ObjectNode assignment = body.putObject("agent_assignment");
        assignment.put("target_repo", repo.fullName());
        assignment.put("base_branch", confirmed.branch());
        if (!instructions.isBlank()) {
            assignment.put("custom_instructions", instructions);
        }
        String path = "/repos/" + repo.fullName() + "/issues/" + number + "/assignees";
        Token token = http.token();
        GitHubHttp.Response response;
        try {
            response = http.exchange(token, "POST", path, Optional.of(body), Map.of(), GitHubHttp.TIMEOUT);
        } catch (ViewerClient.RejectedTokenException rejected) {
            throw rejected;
        } catch (IOException uncertain) {
            verifyAssignment(repo, number, confirmed, uncertain);
            return;
        }
        if (!response.ok()) {
            IOException failure = GitHubHttp.failure(response, path);
            if (response.status() < 500) {
                throw failure;
            }
            verifyAssignment(repo, number, confirmed, failure);
            return;
        }
        JsonNode result;
        try {
            result = response.json();
        } catch (IOException uncertain) {
            verifyAssignment(repo, number, confirmed, uncertain);
            return;
        }
        if (!confirmed.issueId().equals(text(result, "node_id")) || !assignedToCopilot(result)) {
            verifyAssignment(
                    repo,
                    number,
                    confirmed,
                    new IOException("GitHub took the request but does not show Copilot on #" + number + " yet"));
        }
    }

    // A lost reply can follow a successful write. Check the issue once and never repeat the POST.
    private void verifyAssignment(RepoRef repo, int number, CopilotTarget confirmed, IOException failure)
            throws IOException {
        JsonNode issue = issueNode(repo, number);
        if (!confirmed.issueId().equals(text(issue, "node_id")) || !assignedToCopilot(issue)) {
            throw failure;
        }
    }

    /**
     * Blocking. Closes the issue as completed or as not planned. GitHub accepts it on a closed issue too, and only the
     * reason changes then.
     */
    public void closeIssue(RepoRef repo, int number, CloseReason reason) throws IOException {
        http.patch(
                "/repos/" + repo.fullName() + "/issues/" + number,
                "state",
                "closed",
                "state_reason",
                reason.apiValue());
    }

    /** Blocking. Reopens a closed issue; GitHub records the reason as reopened. */
    public void reopenIssue(RepoRef repo, int number) throws IOException {
        http.patch("/repos/" + repo.fullName() + "/issues/" + number, "state", "open");
    }

    /** Blocking. Whether the issue is pinned to its repository: only GraphQL says. */
    public boolean pinned(RepoRef repo, int number) throws IOException {
        return pinState(repo, number).path("isPinned").asBoolean(false);
    }

    /**
     * Blocking. Pins the issue to its repository with GraphQL's {@code pinIssue}, or unpins it with {@code unpinIssue}.
     * It is read first, so one already in that state is reported; GitHub's own reason is shown when it refuses, as it
     * does once the repository has as many pinned issues as it allows.
     */
    public void pin(RepoRef repo, int number, boolean pin) throws IOException {
        JsonNode issue = pinState(repo, number);
        String id = text(issue, "id");
        if (id.isEmpty()) {
            throw new IOException("GitHub did not find issue #" + number);
        }
        if (issue.path("isPinned").asBoolean(false) == pin) {
            throw new IOException("#" + number + " is already " + (pin ? "pinned" : "unpinned"));
        }
        String mutation = pin ? "pinIssue" : "unpinIssue";
        http.graphql(
                "mutation($id: ID!) { " + mutation + "(input: {issueId: $id}) { issue { isPinned } } }",
                Map.of("id", id));
    }

    private JsonNode pinState(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        return http.graphql("""
                        query($owner: String!, $name: String!, $number: Int!) {
                          repository(owner: $owner, name: $name) { issue(number: $number) { id isPinned } }
                        }""", variables).path("data").path("repository").path("issue");
    }

    /** Node IDs bind the confirmation to the issue and repository listed by GitHub. */
    public record TransferTarget(String issueId, RepoRef repo, String repositoryId) {}

    /** Blocking. Writable destinations belonging to the same user or organisation. */
    public List<TransferTarget> transferTargets(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        List<TransferTarget> targets = new ArrayList<>();
        while (true) {
            JsonNode source = http.graphql("""
                    query($owner: String!, $name: String!, $number: Int!, $after: String) {
                      repository(owner: $owner, name: $name) {
                        isPrivate
                        issue(number: $number) { id state }
                        owner {
                          repositories(first: 100, after: $after, orderBy: {field: NAME, direction: ASC}) {
                            nodes { id nameWithOwner viewerPermission hasIssuesEnabled isArchived isPrivate }
                            pageInfo { hasNextPage endCursor }
                          }
                        }
                      }
                    }""", variables, "Could not list transfer destinations")
                    .path("data")
                    .path("repository");
            JsonNode issue = source.path("issue");
            String issueId = text(issue, "id");
            if (issueId.isBlank() || !"OPEN".equals(text(issue, "state"))) {
                throw new IOException("Could not find open issue #" + number);
            }
            JsonNode repos = source.path("owner").path("repositories");
            for (JsonNode node : repos.path("nodes")) {
                String id = text(node, "id");
                if (id.isBlank()
                        || !node.path("hasIssuesEnabled").asBoolean()
                        || node.path("isArchived").asBoolean()
                        || (source.path("isPrivate").asBoolean(true)
                                && !node.path("isPrivate").asBoolean())
                        || !List.of("WRITE", "MAINTAIN", "ADMIN").contains(text(node, "viewerPermission"))) {
                    continue;
                }
                RepoRef.parse(text(node, "nameWithOwner"))
                        .filter(target -> target.owner().equalsIgnoreCase(repo.owner()) && !repo.equals(target))
                        .ifPresent(target -> targets.add(new TransferTarget(issueId, target, id)));
            }
            JsonNode page = repos.path("pageInfo");
            if (!page.path("hasNextPage").asBoolean()) {
                return List.copyOf(targets);
            }
            String cursor = text(page, "endCursor");
            if (cursor.isBlank() || cursor.equals(text(variables, "after"))) {
                throw new IOException("GitHub did not return the next repository cursor");
            }
            variables.put("after", cursor);
        }
    }

    /** Blocking. Transfers the confirmed issue and returns its new number. */
    public int transfer(TransferTarget target) throws IOException {
        JsonNode result = http.graphql("""
                mutation($issue: ID!, $repository: ID!) {
                  transferIssue(input: {issueId: $issue, repositoryId: $repository}) { issue { number } }
                }""", Map.of("issue", target.issueId(), "repository", target.repositoryId()));
        int number = result.path("data")
                .path("transferIssue")
                .path("issue")
                .path("number")
                .asInt();
        if (number <= 0) {
            throw new IOException("GitHub did not report the new issue number. Refresh before trying again.");
        }
        return number;
    }

    /** Blocking. Gives the issue a new title; nothing else about it changes. */
    public void renameIssue(RepoRef repo, int number, String title) throws IOException {
        http.patch("/repos/" + repo.fullName() + "/issues/" + number, "title", PullClient.requireTitle(title));
    }

    /**
     * Blocking. Every issue the pull request closes when it merges, from a closing keyword or a link made by hand. Only
     * GraphQL lists them.
     */
    public List<Linked> closingIssues(RepoRef repo, int number) throws IOException {
        List<Linked> links = new ArrayList<>();
        connection(repo, number, "pullRequest", "closingIssuesReferences", "", null, LINKED_FIELDS)
                .forEach(node -> linkOf(node, WorkItem.Kind.ISSUE, Linked.Relation.CLOSES)
                        .ifPresent(links::add));
        return links;
    }

    /**
     * Blocking. What J lists from the pull request: the issues it closes, then the pull requests and issues that mention
     * it, as GitHub's timeline shows them.
     */
    public List<Linked> pullLinks(RepoRef repo, int number) throws IOException {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<Linked>> closing = pool.submit(() -> closingIssues(repo, number));
            Future<List<JsonNode>> timeline = pool.submit(() ->
                    connection(repo, number, "pullRequest", "timelineItems", MENTION_ARGUMENTS, null, MENTION_FIELDS));
            return Linked.merged(GitHubHttp.join(closing), mentionsOf(repo, number, GitHubHttp.join(timeline)));
        }
    }

    /**
     * The items that mention #{@code number} from the events of its timeline, each once and in the order GitHub gave,
     * without the item itself.
     */
    private static List<Linked> mentionsOf(RepoRef repo, int number, List<JsonNode> events) {
        List<Linked> links = new ArrayList<>();
        for (JsonNode event : events) {
            either(event.path("source"), Linked.Relation.MENTIONED_IN)
                    .filter(item -> !(item.repo().equals(repo) && item.number() == number))
                    .ifPresent(links::add);
        }
        return Linked.merged(List.of(), links);
    }

    /**
     * Blocking. The pull requests and issues behind short references, such as {@code #12} or {@code owner/name#12},
     * each as one a conversation mentions: the first {@link #MENTIONS_LIMIT}, in one GraphQL query. A reference to
     * nothing GitHub shows the user, or to a discussion, is left out. Read-only.
     */
    public List<Linked> mentioned(List<ItemRef> references) throws IOException {
        List<ItemRef> asked =
                references.stream().distinct().limit(MENTIONS_LIMIT).toList();
        if (asked.isEmpty()) {
            return List.of();
        }
        ObjectNode variables = JSON.createObjectNode();
        StringBuilder parameters = new StringBuilder();
        StringBuilder fields = new StringBuilder();
        for (int index = 0; index < asked.size(); index++) {
            ItemRef reference = asked.get(index);
            variables.put("o" + index, reference.repo().owner());
            variables.put("n" + index, reference.repo().name());
            variables.put("k" + index, reference.number());
            parameters
                    .append(index == 0 ? "" : ", ")
                    .append("$o")
                    .append(index)
                    .append(": String!, $n")
                    .append(index)
                    .append(": String!, $k")
                    .append(index)
                    .append(": Int!");
            fields.append(" m")
                    .append(index)
                    .append(": repository(owner: $o")
                    .append(index)
                    .append(", name: $n")
                    .append(index)
                    .append(") { issueOrPullRequest(number: $k")
                    .append(index)
                    .append(") { ")
                    .append(EITHER_FIELDS)
                    .append(" } discussion(number: $k")
                    .append(index)
                    .append(") { number title url closed repository { nameWithOwner } } }");
        }
        JsonNode data =
                http.partialGraphql("query(" + parameters + ") {" + fields + " }", variables, "GitHub sent no answer");
        List<Linked> links = new ArrayList<>();
        for (int index = 0; index < asked.size(); index++) {
            var repository = data.path("m" + index);
            either(repository.path("issueOrPullRequest"), Linked.Relation.MENTIONS)
                    .or(() -> linkOf(repository.path("discussion"), WorkItem.Kind.DISCUSSION, Linked.Relation.MENTIONS))
                    .ifPresent(links::add);
        }
        return links;
    }

    /** An issue or a pull request read with {@link #EITHER_FIELDS}, or empty when it is neither. */
    private static Optional<Linked> either(JsonNode node, Linked.Relation relation) {
        return switch (text(node, "__typename")) {
            case "Issue" -> linkOf(node, WorkItem.Kind.ISSUE, relation);
            case "PullRequest" -> linkOf(node, WorkItem.Kind.PULL_REQUEST, relation);
            default -> Optional.empty();
        };
    }

    /**
     * Blocking. What GitHub links to the issue: its parent, its sub-issues, the issues it is blocked by and the ones it
     * blocks, the issue it was closed as a duplicate of, the pull requests that close it, open, merged or closed, then
     * the pull requests and issues that mention it, as GitHub's timeline shows them.
     * All of them: one query reads the first {@link #LINKED_LIMIT} of each kind, and a kind with more reads the rest
     * after it.
     */
    public List<Linked> issueLinks(RepoRef repo, int number) throws IOException {
        return development(repo, number).items();
    }

    /** What GitHub links to an issue: other items, and the branches of its <em>Development</em> section. */
    public record Development(List<Linked> items, List<LinkedBranch> branches) {

        public Development {
            items = List.copyOf(items);
            branches = List.copyOf(branches);
        }
    }

    /** Blocking. {@link #issueLinks} and the issue's linked branches, in the same query. */
    public Development development(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        variables.put("limit", LINKED_LIMIT);
        String page = "(first: $limit) { pageInfo { hasNextPage endCursor } nodes { " + LINKED_FIELDS + " } }";
        JsonNode item = http.graphql(
                        "query($owner: String!, $name: String!, $number: Int!, $limit: Int!) {"
                                + " repository(owner: $owner, name: $name) { item: issue(number: $number) {"
                                + " parent { " + LINKED_FIELDS + " }"
                                + " subIssues" + page
                                + " blockedBy" + page
                                + " blocking" + page
                                + " duplicateOf { " + LINKED_FIELDS + " }"
                                + " closedByPullRequestsReferences"
                                + page.replace("(first: $limit)", "(first: $limit, includeClosedPrs: true)")
                                + " timelineItems"
                                + page.replace("(first: $limit)", "(first: $limit" + MENTION_ARGUMENTS + ")")
                                        .replace(LINKED_FIELDS, MENTION_FIELDS)
                                + " linkedBranches" + page.replace(LINKED_FIELDS, BRANCH_FIELDS)
                                + " } } }",
                        variables)
                .path("data")
                .path("repository")
                .path("item");
        List<Linked> links = new ArrayList<>();
        linkOf(item.path("parent"), WorkItem.Kind.ISSUE, Linked.Relation.PARENT).ifPresent(links::add);
        for (var kind : List.of(
                Map.entry("subIssues", Linked.Relation.SUB_ISSUE),
                Map.entry("blockedBy", Linked.Relation.BLOCKED_BY),
                Map.entry("blocking", Linked.Relation.BLOCKING))) {
            connection(repo, number, "issue", kind.getKey(), "", item.path(kind.getKey()), LINKED_FIELDS)
                    .forEach(node ->
                            linkOf(node, WorkItem.Kind.ISSUE, kind.getValue()).ifPresent(links::add));
        }
        linkOf(item.path("duplicateOf"), WorkItem.Kind.ISSUE, Linked.Relation.DUPLICATE_OF)
                .ifPresent(links::add);
        connection(
                        repo,
                        number,
                        "issue",
                        "closedByPullRequestsReferences",
                        ", includeClosedPrs: true",
                        item.path("closedByPullRequestsReferences"),
                        LINKED_FIELDS)
                .forEach(node -> linkOf(node, WorkItem.Kind.PULL_REQUEST, Linked.Relation.CLOSED_BY)
                        .ifPresent(links::add));
        List<LinkedBranch> branches = new ArrayList<>();
        connection(repo, number, "issue", "linkedBranches", "", item.path("linkedBranches"), BRANCH_FIELDS)
                .forEach(node -> linkedBranch(node.path("ref")).ifPresent(branches::add));
        return new Development(
                Linked.merged(
                        links,
                        mentionsOf(
                                repo,
                                number,
                                connection(
                                        repo,
                                        number,
                                        "issue",
                                        "timelineItems",
                                        MENTION_ARGUMENTS,
                                        item.path("timelineItems"),
                                        MENTION_FIELDS))),
                branches);
    }

    /** The branch behind a link: none once it was deleted, or when the user may not see its repository. */
    private static Optional<LinkedBranch> linkedBranch(JsonNode ref) {
        String name = text(ref, "name");
        return name.isBlank()
                ? Optional.empty()
                : RepoRef.parse(text(ref.path("repository"), "nameWithOwner"))
                        .map(owner -> new LinkedBranch(owner, name));
    }

    /**
     * Blocking. Where a branch for the issue can go: its repository when the user can push to it, otherwise their fork.
     * Read-only.
     */
    public BranchSource branchSource(RepoRef repo, int number) throws IOException {
        ObjectNode variables = GitHubHttp.variables(repo);
        variables.put("number", number);
        JsonNode data = http.graphql("""
                query($owner: String!, $name: String!, $number: Int!) {
                  viewer { login }
                  repository(owner: $owner, name: $name) {
                    viewerPermission isArchived forkingAllowed
                    defaultBranchRef { name }
                    issue(number: $number) { id }
                    forks(first: 1, affiliations: [OWNER], ownerAffiliations: [OWNER]) {
                      nodes { nameWithOwner isArchived }
                    }
                  }
                }""", variables, "Could not check where the branch can go")
                .path("data");
        JsonNode source = data.path("repository");
        String issueId = text(source.path("issue"), "id");
        String branch = text(source.path("defaultBranchRef"), "name");
        if (issueId.isBlank()) {
            throw new IOException("Could not find issue #" + number);
        }
        if (branch.isBlank()) {
            throw new IOException(repo.fullName() + " has no branch to start from");
        }
        boolean archived = source.path("isArchived").asBoolean();
        boolean writable =
                !archived && List.of("WRITE", "MAINTAIN", "ADMIN").contains(text(source, "viewerPermission"));
        JsonNode fork = source.path("forks").path("nodes").path(0);
        boolean usable = !writable && !fork.path("isArchived").asBoolean();
        String login = text(data.path("viewer"), "login");
        return new BranchSource(
                repo,
                issueId,
                branch,
                writable,
                usable ? RepoRef.parse(text(fork, "nameWithOwner")) : Optional.empty(),
                // One fork per account: an archived one is in the way of another
                source.path("forkingAllowed").asBoolean()
                        && fork.isMissingNode()
                        && !login.isBlank()
                        && !repo.owner().equalsIgnoreCase(login),
                login);
    }

    /** Whether GitHub linked the branch it created; when not, {@code reason} holds its words. */
    public record CreatedBranch(boolean linked, String reason) {}

    /**
     * Blocking. Creates {@code name} in {@code target}, the issue's repository or a fork of it, at the head {@code base}
     * has in the issue's repository now, and links it to the issue with GraphQL's {@code createLinkedBranch}. When GitHub
     * refuses that for a fork, the branch is created there without the link, through {@code POST
     * /repos/{fork}/git/refs}. A request without an answer is never followed by the other one: the branch may exist.
     */
    public CreatedBranch createBranch(BranchSource source, RepoRef target, String base, String name)
            throws IOException {
        ObjectNode variables = GitHubHttp.variables(source.repo());
        variables.put("base", "refs/heads/" + base);
        variables.put("targetOwner", target.owner());
        variables.put("targetName", target.name());
        variables.put("branch", "refs/heads/" + name);
        JsonNode data =
                http.graphql("""
                query($owner: String!, $name: String!, $base: String!,
                      $targetOwner: String!, $targetName: String!, $branch: String!) {
                  source: repository(owner: $owner, name: $name) { ref(qualifiedName: $base) { target { oid } } }
                  target: repository(owner: $targetOwner, name: $targetName) {
                    id ref(qualifiedName: $branch) { name }
                  }
                }""", variables, "Could not read the branches").path("data");
        String oid = text(data.path("source").path("ref").path("target"), "oid");
        String targetId = text(data.path("target"), "id");
        if (oid.isBlank()) {
            throw new IOException(source.repo().fullName() + " has no branch " + base);
        }
        if (targetId.isBlank()) {
            throw new IOException("Could not find " + target.fullName());
        }
        if (!text(data.path("target").path("ref"), "name").isBlank()) {
            throw new IOException(target.fullName() + " already has a branch " + name);
        }
        ObjectNode input = JSON.createObjectNode();
        input.put("issue", source.issueId());
        input.put("oid", oid);
        input.put("name", name);
        input.put("repository", targetId);
        JsonNode reply = http.graphqlReply("""
                mutation($issue: ID!, $oid: GitObjectID!, $name: String!, $repository: ID!) {
                  createLinkedBranch(input: {issueId: $issue, oid: $oid, name: $name, repositoryId: $repository}) {
                    linkedBranch { ref { name } }
                  }
                }""", input);
        String refusal = "GitHub did not link the branch";
        try {
            GitHubHttp.refuseErrors(reply, refusal);
            // GitHub answers without an error, and without a branch, when it does not create one
            if (reply.path("data")
                    .path("createLinkedBranch")
                    .path("linkedBranch")
                    .isObject()) {
                return new CreatedBranch(true, "");
            }
            throw new IOException(refusal);
        } catch (IOException refused) {
            if (target.equals(source.repo())) {
                throw refused;
            }
            ObjectNode ref = JSON.createObjectNode();
            ref.put("ref", "refs/heads/" + name);
            ref.put("sha", oid);
            http.posted("/repos/" + target.fullName() + "/git/refs", ref);
            return new CreatedBranch(false, refused.getMessage());
        }
    }

    /** How often {@link #awaitFork} asks whether a new fork has its branches. */
    static final int FORK_CHECKS = 20;

    /** Blocking. Waits for GitHub to fill a new fork, asking every {@code pause}: it copies the branches afterwards. */
    public void awaitFork(RepoRef fork, Duration pause) throws IOException {
        for (int check = 0; check < FORK_CHECKS; check++) {
            JsonNode found = http.partialGraphql(
                    "query($owner: String!, $name: String!) { repository(owner: $owner, name: $name) {"
                            + " defaultBranchRef { name } } }",
                    GitHubHttp.variables(fork),
                    "GitHub sent no answer");
            if (!text(found.path("repository").path("defaultBranchRef"), "name").isBlank()) {
                return;
            }
            try {
                Thread.sleep(pause);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                throw new IOException("Stopped waiting for " + fork.fullName(), stopped);
            }
        }
        throw new IOException("GitHub is still filling " + fork.fullName() + ": press b again in a moment");
    }

    /**
     * Blocking. Every node of one connection of a pull request or an issue ({@code item} names which), page after page
     * from {@code read}, its first page when one query read it already: GraphQL gives a cursor to the next page only
     * once the one before is in. Up to {@link #LINKED_PAGES} pages, each node with {@code fields}.
     */
    private List<JsonNode> connection(
            RepoRef repo, int number, String item, String field, String arguments, JsonNode read, String fields)
            throws IOException {
        List<JsonNode> nodes = new ArrayList<>();
        JsonNode page = read;
        String cursor = null;
        for (int count = 0; count < LINKED_PAGES; count++) {
            if (page == null) {
                ObjectNode variables = GitHubHttp.variables(repo);
                variables.put("number", number);
                variables.put("limit", LINKED_LIMIT);
                if (cursor == null) {
                    variables.putNull("after");
                } else {
                    variables.put("after", cursor);
                }
                page = http.graphql(
                                "query($owner: String!, $name: String!, $number: Int!, $limit: Int!, $after: String) {"
                                        + " repository(owner: $owner, name: $name) { item: " + item
                                        + "(number: $number) { links: " + field
                                        + "(first: $limit, after: $after" + arguments
                                        + ") { pageInfo { hasNextPage endCursor } nodes { " + fields
                                        + " } } } } }",
                                variables)
                        .path("data")
                        .path("repository")
                        .path("item")
                        .path("links");
            }
            page.path("nodes").forEach(nodes::add);
            JsonNode info = page.path("pageInfo");
            String next = info.path("endCursor").asText("");
            if (!info.path("hasNextPage").asBoolean(false) || next.isEmpty()) {
                break;
            }
            cursor = next;
            page = null;
        }
        return nodes;
    }

    /** One linked item, or empty when the node is missing or broken. */
    private static Optional<Linked> linkOf(JsonNode node, WorkItem.Kind kind, Linked.Relation relation) {
        Optional<RepoRef> owner = RepoRef.parse(text(node.path("repository"), "nameWithOwner"));
        int number = node.path("number").asInt(0);
        if (owner.isEmpty() || number <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Linked(
                kind,
                owner.get(),
                number,
                text(node, "title"),
                node.path("closed").asBoolean()
                        ? WorkItem.State.CLOSED
                        : switch (text(node, "state")) {
                            case "MERGED" -> WorkItem.State.MERGED;
                            case "CLOSED" -> WorkItem.State.CLOSED;
                            default -> WorkItem.State.OPEN;
                        },
                text(node, "url"),
                relation));
    }

    /** Blocking. Replaces the description of the issue; nothing else about it changes. */
    public void describeIssue(RepoRef repo, int number, String description) throws IOException {
        http.patch("/repos/" + repo.fullName() + "/issues/" + number, "body", description);
    }

    /** Where GitHub keeps the issue templates of a repository. */
    static final String TEMPLATE_FOLDER = ".github/ISSUE_TEMPLATE";

    /** Template files read at most: a template chooser longer than this would not fit the popup anyway. */
    static final int TEMPLATE_LIMIT = 20;

    /**
     * Blocking. The issue templates a new issue of {@code repo} can start from. As on GitHub, a repository without any
     * takes those of its owner's {@code .github} repository. A template that cannot be read or parsed is left out.
     */
    public IssueTemplates issueTemplates(RepoRef repo) throws IOException {
        Optional<IssueTemplates> own = templatesOf(repo);
        if (own.isPresent()) {
            return own.get();
        }
        if (!repo.name().equalsIgnoreCase(".github")) {
            Optional<IssueTemplates> shared;
            try {
                shared = templatesOf(new RepoRef(repo.owner(), ".github"));
            } catch (ViewerClient.RejectedTokenException rejected) {
                throw rejected;
            } catch (IOException unreadable) {
                // The owner's shared templates are a fallback: when they cannot be read, a blank issue still can
                shared = Optional.empty();
            }
            if (shared.isPresent()) {
                return shared.get();
            }
        }
        return IssueTemplates.none(repo.fullName());
    }

    /** The templates in the repository's template folder, or empty when it has no such folder. */
    private Optional<IssueTemplates> templatesOf(RepoRef repo) throws IOException {
        String path = "/repos/" + repo.fullName() + "/contents/" + TEMPLATE_FOLDER;
        GitHubHttp.Response response = http.get(path);
        if (response.status() == 404) {
            return Optional.empty();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode entries = response.json();
        if (!entries.isArray()) {
            return Optional.empty();
        }
        List<String> files = new ArrayList<>();
        Optional<String> config = Optional.empty();
        for (JsonNode entry : entries) {
            String name = text(entry, "name");
            if (!"file".equals(text(entry, "type"))) {
                continue;
            }
            if (IssueTemplates.isConfig(name)) {
                config = Optional.of(name);
            } else if (IssueTemplates.templateFile(name) && files.size() < TEMPLATE_LIMIT) {
                files.add(name);
            }
        }
        if (files.isEmpty() && config.isEmpty()) {
            return Optional.empty();
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<String>>> reads = files.stream()
                    .map(name -> pool.submit(() -> templateText(repo, name)))
                    .toList();
            Optional<String> configName = config;
            Future<Optional<String>> configRead = pool.submit(
                    () -> configName.isPresent() ? templateText(repo, configName.get()) : Optional.<String>empty());
            List<IssueTemplate> templates = new ArrayList<>();
            for (int index = 0; index < files.size(); index++) {
                String name = files.get(index);
                GitHubHttp.join(reads.get(index))
                        .flatMap(text -> IssueTemplates.parse(name, text))
                        .ifPresent(templates::add);
            }
            return Optional.of(IssueTemplates.of(templates, GitHubHttp.join(configRead), repo.fullName()));
        }
    }

    /** The text of one file of the template folder, or empty when GitHub does not give it. */
    private Optional<String> templateText(RepoRef repo, String name) throws IOException {
        String path = "/repos/" + repo.fullName() + "/contents/" + TEMPLATE_FOLDER + "/" + GitHubHttp.segment(name);
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            return Optional.empty();
        }
        JsonNode node = response.json();
        if (!"base64".equals(text(node, "encoding"))) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(text(node, "content"));
            return Optional.of(new String(bytes, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException invalid) {
            return Optional.empty();
        }
    }

    /**
     * Blocking. Creates an issue in {@code repo}. A type GitHub refuses, such as one the organisation no longer has,
     * would block the issue: it is then created again without the type, which the answer names.
     */
    public IssueDraft.Created createIssue(RepoRef repo, IssueDraft draft) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues";
        GitHubHttp.Response response = http.exchange(
                http.token(), "POST", path, Optional.of(issueBody(draft, true)), Map.of(), GitHubHttp.TIMEOUT);
        Optional<String> dropped = Optional.empty();
        if (response.status() == 422 && draft.type().isPresent()) {
            response = http.exchange(
                    http.token(), "POST", path, Optional.of(issueBody(draft, false)), Map.of(), GitHubHttp.TIMEOUT);
            dropped = draft.type();
        }
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode node = response.json();
        return new IssueDraft.Created(
                node.path("id").asLong(), node.path("number").asInt(), text(node, "html_url"), dropped);
    }

    /** Blocking. Makes the issue with GitHub's id {@code subIssueId} a sub-issue of issue {@code parent}. */
    public void addSubIssue(RepoRef repo, int parent, long subIssueId) throws IOException {
        addSubIssue(repo, parent, subIssueId, false);
    }

    /** With {@code replaceParent}, the sub-issue leaves the parent it has: GitHub refuses it otherwise. */
    private void addSubIssue(RepoRef repo, int parent, long subIssueId, boolean replaceParent) throws IOException {
        ObjectNode body = JSON.createObjectNode();
        body.put("sub_issue_id", subIssueId);
        if (replaceParent) {
            body.put("replace_parent", true);
        }
        http.write("POST", "/repos/" + repo.fullName() + "/issues/" + parent + "/sub_issues", Optional.of(body));
    }

    /**
     * Blocking. Adds or removes how the issue {@code other} relates to issue {@code number}: a parent, a sub-issue, an
     * issue it is blocked by or one it blocks, or the issue it duplicates, which closes it. GitHub's calls take issue
     * ids, read first; a pull request is refused. Setting a parent on an issue that has one replaces it. With {@link
     * Linked.Relation#CLOSES}, {@code number} is a pull request and the issue is one it closes ({@link #closingLink}).
     */
    public void relate(RepoRef repo, int number, Linked.Relation relation, RepoRef otherRepo, int other, boolean add)
            throws IOException {
        if (relation == Linked.Relation.CLOSES) {
            closingLink(repo, number, otherRepo, other, add);
            return;
        }
        if (relation == Linked.Relation.DUPLICATE_OF) {
            if (!add) {
                throw new IllegalArgumentException("Reopen the issue to take back a duplicate");
            }
            closeAsDuplicate(repo, number, otherRepo, other);
            return;
        }
        long self = issueId(repo, number);
        long otherId = issueId(otherRepo, other);
        switch (relation) {
            case SUB_ISSUE -> subIssue(repo, number, otherId, add, false);
            case PARENT -> subIssue(otherRepo, other, self, add, true);
            case BLOCKED_BY -> blockedBy(repo, number, otherId, add);
            case BLOCKING -> blockedBy(otherRepo, other, self, add);
            case CLOSES -> throw new IllegalStateException("A closing link is made from the pull request");
            case CLOSED_BY -> throw new IllegalArgumentException("Link the pull request from the pull request");
            case MENTIONED_IN, MENTIONS -> throw new IllegalArgumentException("A mention is made in a comment");
            case DUPLICATE_OF -> throw new IllegalStateException("A duplicate closes the issue");
        }
    }

    /**
     * Blocking. Links issue {@code issue} to pull request {@code number} by hand, as GitHub's Development sidebar does:
     * merging the pull request then closes it. Without {@code add}, removes such a link. GitHub's mutation leaves a link
     * made by a closing keyword in the description, and says nothing, so that one is refused here first.
     */
    public void closingLink(RepoRef repo, int number, RepoRef issueRepo, int issue, boolean add) throws IOException {
        String issueId = issueNode(issueRepo, issue).path("node_id").asText("");
        if (issueId.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + issue);
        }
        String pullId = http.pullId(repo, number);
        String reference = (issueRepo.equals(repo) ? "" : issueRepo.fullName()) + "#" + issue;
        if (!add) {
            boolean byHand = connection(
                            repo,
                            number,
                            "pullRequest",
                            "closingIssuesReferences",
                            ", userLinkedOnly: true",
                            null,
                            LINKED_FIELDS)
                    .stream()
                    .anyMatch(node -> node.path("number").asInt(0) == issue
                            && issueRepo.fullName().equalsIgnoreCase(text(node.path("repository"), "nameWithOwner")));
            if (!byHand) {
                throw new IOException(reference + " is linked by a keyword in the description of #" + number
                        + ": edit the description to unlink it");
            }
        }
        String mutation = add ? "addCloseIssueReferences" : "removeCloseIssueReferences";
        ObjectNode variables = JSON.createObjectNode();
        variables.put("issue", issueId);
        variables.putArray("pulls").add(pullId);
        http.graphql(
                "mutation($issue: ID!, $pulls: [ID!]!) { " + mutation
                        + "(input: {issueId: $issue, pullRequestIds: $pulls}) { clientMutationId } }",
                variables);
    }

    /**
     * Blocking. Closes the issue as a duplicate of issue {@code original}, which GitHub then names on the issue. REST's
     * {@code state_reason} cannot name the original, so this is GraphQL's {@code closeIssue} with {@code
     * duplicateIssueId}; both node ids are read first, and a pull request is refused.
     */
    public void closeAsDuplicate(RepoRef repo, int number, RepoRef originalRepo, int original) throws IOException {
        if (repo.equals(originalRepo) && number == original) {
            throw new IllegalArgumentException("#" + number + " cannot be a duplicate of itself");
        }
        String id = issueNode(repo, number).path("node_id").asText("");
        String originalId = issueNode(originalRepo, original).path("node_id").asText("");
        if (id.isEmpty() || originalId.isEmpty()) {
            throw new IOException("GitHub gave no id for #" + (id.isEmpty() ? number : original));
        }
        http.graphql("""
                mutation($id: ID!, $original: ID!) {
                  closeIssue(input: {issueId: $id, stateReason: DUPLICATE, duplicateIssueId: $original}) {
                    clientMutationId
                  }
                }""", Map.of("id", id, "original", originalId));
    }

    private void subIssue(RepoRef repo, int parent, long childId, boolean add, boolean replaceParent)
            throws IOException {
        if (add) {
            addSubIssue(repo, parent, childId, replaceParent);
            return;
        }
        ObjectNode body = JSON.createObjectNode();
        body.put("sub_issue_id", childId);
        http.write("DELETE", "/repos/" + repo.fullName() + "/issues/" + parent + "/sub_issue", Optional.of(body));
    }

    private void blockedBy(RepoRef repo, int blocked, long blockerId, boolean add) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues/" + blocked + "/dependencies/blocked_by";
        if (add) {
            ObjectNode body = JSON.createObjectNode();
            body.put("issue_id", blockerId);
            http.write("POST", path, Optional.of(body));
        } else {
            http.write("DELETE", path + "/" + blockerId, Optional.empty());
        }
    }

    /** GitHub's id of issue {@code number}, which its relationship calls take; a pull request is refused. */
    private long issueId(RepoRef repo, int number) throws IOException {
        return issueNode(repo, number).path("id").asLong();
    }

    /** Issue {@code number} as REST gives it, with both its ids; a pull request is refused. */
    private JsonNode issueNode(RepoRef repo, int number) throws IOException {
        String path = "/repos/" + repo.fullName() + "/issues/" + number;
        GitHubHttp.Response response = http.get(path);
        if (!response.ok()) {
            throw GitHubHttp.failure(response, path);
        }
        JsonNode node = response.json();
        if (node.hasNonNull("pull_request")) {
            throw new IOException(repo.fullName() + "#" + number + " is a pull request, not an issue");
        }
        return node;
    }

    private static ObjectNode issueBody(IssueDraft draft, boolean withType) {
        ObjectNode body = JSON.createObjectNode();
        body.put("title", draft.title());
        if (!draft.body().isBlank()) {
            body.put("body", draft.body());
        }
        if (!draft.labels().isEmpty()) {
            draft.labels().forEach(body.putArray("labels")::add);
        }
        if (!draft.assignees().isEmpty()) {
            draft.assignees().forEach(body.putArray("assignees")::add);
        }
        if (withType) {
            draft.type().ifPresent(type -> body.put("type", type));
        }
        return body;
    }
}
