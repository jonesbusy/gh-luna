package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Runs the real client of the issues of a repository: one issue, its templates, and what it is linked to, with the links of a pull request against a local fake API: no network, no real token. */
class IssueClientTest extends FakeGitHub {

    @Test
    void transferListsOnlyWritableDestinationsAcrossPages() throws IOException {
        String page = """
                {"data":{"repository":{"isPrivate":true,"issue":{"id":"I7","state":"OPEN"},
                  "owner":{"repositories":{"nodes":[%s],"pageInfo":{"hasNextPage":%s,"endCursor":"next"}}}}}}
                """;
        String repo = """
                {"id":"R2","nameWithOwner":"octocat/tools","viewerPermission":"WRITE","hasIssuesEnabled":true,"isPrivate":true}
                """;
        reply(
                "POST",
                "/graphql",
                200,
                page.formatted(
                        String.join(
                                ",",
                                repo.replace("tools", "gh-luna"),
                                repo.replace("octocat", "other"),
                                repo.replace("WRITE", "TRIAGE"),
                                repo.replace("WRITE", "READ"),
                                repo.replace("isPrivate", "isArchived"),
                                repo.replace("hasIssuesEnabled", "disabled"),
                                repo.replace("isPrivate\":true", "isPrivate\":false")),
                        true));
        graphqlWhen.add(Map.entry(List.of("\"after\":\"next\""), page.formatted(repo, false)));
        assertEquals(
                List.of(new IssueClient.TransferTarget("I7", new RepoRef("octocat", "tools"), "R2")),
                client(Optional.of(TOKEN)).transferTargets(REPO, 7));
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertFalse(bodies.getFirst().contains("mutation"));
    }

    @Test
    void transferSendsBothNodeIdsAndReportsTheNewNumberOrRefusal() throws IOException {
        IssueClient client = client(Optional.of(TOKEN));
        var target = new IssueClient.TransferTarget("I7", new RepoRef("octocat", "tools"), "R2");
        reply("POST", "/graphql", 200, """
                {"data":{"transferIssue":{"issue":{"number":123}}}}
                """);
        assertEquals(123, client.transfer(target));
        assertTrue(lastBody.contains("transferIssue(input: {issueId: $issue, repositoryId: $repository})"));
        assertTrue(lastBody.contains("\"issue\":\"I7\""));
        assertTrue(lastBody.contains("\"repository\":\"R2\""));
        reply("POST", "/graphql", 200, """
                {"errors":[{"message":"Cannot transfer"}]}
                """);
        assertEquals(
                "Cannot transfer",
                assertThrows(IOException.class, () -> client.transfer(target)).getMessage());
        assertEquals(2, requests.size());
    }

    @Test
    void theLinkedBranchesAreReadWithTheOtherLinks() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"linkedBranches":{"pageInfo":{"hasNextPage":false},"nodes":[
                  {"ref":{"name":"7-crash","repository":{"nameWithOwner":"octocat/gh-luna"}}},
                  {"ref":{"name":"fix/#7","repository":{"nameWithOwner":"alice/gh-luna"}}},
                  {"ref":null}
                ]}}}}}""");
        List<LinkedBranch> branches =
                client(Optional.of(TOKEN)).development(REPO, 7).branches();
        assertEquals(
                List.of(new LinkedBranch(REPO, "7-crash"), new LinkedBranch(new RepoRef("alice", "gh-luna"), "fix/#7")),
                branches,
                "a deleted branch is left out");
        assertEquals("alice:fix/#7", branches.get(1).reference(REPO));
        assertEquals(
                "https://github.com/alice/gh-luna/tree/fix/%237",
                branches.get(1).url());
        assertEquals(1, requests.size());
    }

    private static String source(String permission, String fork, boolean forkable) {
        return """
                {"data":{"viewer":{"login":"alice"},"repository":{"viewerPermission":"%s","isArchived":false,
                  "forkingAllowed":%s,"defaultBranchRef":{"name":"main"},"issue":{"id":"I7"},
                  "forks":{"nodes":[%s]}}}}""".formatted(permission, forkable, fork);
    }

    @Test
    void aBranchGoesToTheRepositoryTheUserCanPushToOrToTheirFork() throws IOException {
        IssueClient client = client(Optional.of(TOKEN));
        reply("POST", "/graphql", 200, source("WRITE", "", true));
        assertEquals(Optional.of(REPO), client.branchSource(REPO, 7).target());

        String fork = "{\"nameWithOwner\":\"alice/luna-fork\",\"isArchived\":%s}";
        reply("POST", "/graphql", 200, source("READ", fork.formatted(false), true));
        assertEquals(
                Optional.of(new RepoRef("alice", "luna-fork")),
                client.branchSource(REPO, 7).target());

        reply("POST", "/graphql", 200, source("TRIAGE", "", true));
        BranchSource none = client.branchSource(REPO, 7);
        assertTrue(none.needsFork());
        assertEquals(Optional.empty(), none.refusal());

        reply("POST", "/graphql", 200, source("READ", "", false));
        assertTrue(client.branchSource(REPO, 7).refusal().isPresent());
        reply("POST", "/graphql", 200, source("READ", fork.formatted(true), true));
        assertTrue(client.branchSource(REPO, 7).refusal().isPresent(), "an archived fork takes no branch");
        assertTrue(bodies.stream().noneMatch(body -> body.contains("mutation")));
    }

    private static final RepoRef FORK = new RepoRef("alice", "gh-luna");
    private static final BranchSource SOURCE =
            new BranchSource(REPO, "I7", "main", false, Optional.of(FORK), true, "alice");

    /** The heads read before the creation, then {@code answer} to the creation itself. */
    private void creation(String existing, String answer) {
        graphqlWhen.add(Map.entry(List.of("qualifiedName: $base"), """
                {"data":{"source":{"ref":{"target":{"oid":"abc123"}}},"target":{"id":"R2","ref":%s}}}""".formatted(existing)));
        reply("POST", "/graphql", 200, answer);
    }

    @Test
    void theBranchIsCreatedAtTheHeadOfTheBaseAndLinked() throws IOException {
        creation("null", "{\"data\":{\"createLinkedBranch\":{\"linkedBranch\":{\"ref\":{\"name\":\"7-crash\"}}}}}");
        assertTrue(client(Optional.of(TOKEN))
                .createBranch(SOURCE, REPO, "main", "7-crash")
                .linked());
        assertTrue(lastBody.contains("createLinkedBranch"), lastBody);
        for (String sent :
                List.of("\"issue\":\"I7\"", "\"oid\":\"abc123\"", "\"name\":\"7-crash\"", "\"repository\":\"R2\"")) {
            assertTrue(lastBody.contains(sent), lastBody);
        }
        assertEquals(2, requests.size());
    }

    @Test
    void aBranchThatExistsIsNeverCreatedAgain() {
        creation("{\"name\":\"7-crash\"}", "{}");
        IOException refused = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).createBranch(SOURCE, FORK, "main", "7-crash"));
        assertEquals("alice/gh-luna already has a branch 7-crash", refused.getMessage());
        assertEquals(1, requests.size());
    }

    @Test
    void aRefusedLinkCreatesThePlainBranchInAForkOnly() throws IOException {
        creation("null", "{\"errors\":[{\"message\":\"Not linkable\"}]}");
        reply("POST", "/repos/alice/gh-luna/git/refs", 201, "{}");
        IssueClient client = client(Optional.of(TOKEN));

        IOException refused =
                assertThrows(IOException.class, () -> client.createBranch(SOURCE, REPO, "main", "7-crash"));
        assertEquals("Not linkable", refused.getMessage());
        assertEquals(2, requests.size());

        assertEquals(
                new IssueClient.CreatedBranch(false, "Not linkable"),
                client.createBranch(SOURCE, FORK, "main", "7-crash"));
        assertEquals("POST /repos/alice/gh-luna/git/refs", requests.getLast());
        assertTrue(lastBody.contains("refs/heads/7-crash") && lastBody.contains("abc123"), lastBody);
    }

    @Test
    void aFailedRequestIsNotFollowedByAnotherCreation() {
        creation("null", "{}");
        reply("POST", "/graphql", 502, "{}");
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).createBranch(SOURCE, FORK, "main", "7-crash"));
        assertTrue(requests.stream().noneMatch(request -> request.contains("/git/refs")), requests.toString());
    }

    @Test
    void aNewForkIsAwaitedUntilItHasItsBranches() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"defaultBranchRef\":{\"name\":\"main\"}}}}");
        client(Optional.of(TOKEN)).awaitFork(FORK, Duration.ZERO);
        assertEquals(1, requests.size());
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"defaultBranchRef\":null}}}");
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).awaitFork(FORK, Duration.ZERO));
        assertEquals(1 + IssueClient.FORK_CHECKS, requests.size());
    }

    private IssueClient client(Optional<Token> token) {
        return new IssueClient(() -> token, endpoint());
    }

    @Test
    void closingIssuesListsTheIssuesAPullRequestCloses() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"nodes":[
                  {"number":7,"title":"Crash on start","state":"OPEN",
                   "url":"https://github.com/octocat/gh-luna/issues/7","repository":{"nameWithOwner":"octocat/gh-luna"}},
                  {"number":3,"title":"Upstream bug","state":"CLOSED",
                   "url":"https://github.com/octocat/other/issues/3","repository":{"nameWithOwner":"octocat/other"}}
                ]}}}}}""");
        List<Linked> links = client(Optional.of(TOKEN)).closingIssues(REPO, 42);
        assertEquals(
                List.of(
                        new Linked(
                                WorkItem.Kind.ISSUE,
                                REPO,
                                7,
                                "Crash on start",
                                WorkItem.State.OPEN,
                                "https://github.com/octocat/gh-luna/issues/7"),
                        new Linked(
                                WorkItem.Kind.ISSUE,
                                new RepoRef("octocat", "other"),
                                3,
                                "Upstream bug",
                                WorkItem.State.CLOSED,
                                "https://github.com/octocat/other/issues/3")),
                links);
        assertTrue(lastBody.contains("closingIssuesReferences"), lastBody);
        assertTrue(lastBody.contains("\"number\":42"), lastBody);
        assertTrue(lastBody.contains("\"owner\":\"octocat\""), lastBody);
        assertEquals("octocat/other#3", links.get(1).reference(REPO));
        assertEquals("#7", links.get(0).reference(REPO));
    }

    private static String linkedNodes(int from, int to, String state) {
        StringBuilder nodes = new StringBuilder();
        for (int number = from; number <= to; number++) {
            nodes.append(number == from ? "" : ",")
                    .append("{\"number\":%d,\"title\":\"t\",\"state\":\"%s\",\"url\":\"u\",".formatted(number, state))
                    .append("\"repository\":{\"nameWithOwner\":\"octocat/gh-luna\"}}");
        }
        return nodes.toString();
    }

    @Test
    void issueLinksFollowTheCursorsOfEveryKindPastTheFirstPage() throws IOException {
        // The first query: 100 sub-issues and 100 closing pull requests, each with more to read
        graphqlWhen.add(Map.entry(List.of("\"after\":\"sub-1\""), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"sub-2"},"nodes":[%s]}}}}}""".formatted(linkedNodes(201, 230, "OPEN"))));
        graphqlWhen.add(Map.entry(List.of("closedByPullRequestsReferences(first: $limit, after: $after"), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"pr-2"},"nodes":[%s]}}}}}""".formatted(
                        linkedNodes(1101, 1105, "MERGED"))));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "subIssues":{"pageInfo":{"hasNextPage":true,"endCursor":"sub-1"},"nodes":[%s]},
                  "blockedBy":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blocking":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "closedByPullRequestsReferences":{"pageInfo":{"hasNextPage":true,"endCursor":"pr-1"},"nodes":[%s]}
                }}}}""".formatted(
                        linkedNodes(101, 200, "CLOSED"), linkedNodes(1001, 1100, "MERGED")));

        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);

        List<Linked> subIssues = links.stream()
                .filter(link -> link.relation() == Linked.Relation.SUB_ISSUE)
                .toList();
        assertEquals(130, subIssues.size(), "the sub-issues past the first 100 are read");
        assertEquals(230, subIssues.getLast().number());
        assertEquals(
                105,
                links.stream()
                        .filter(link -> link.relation() == Linked.Relation.CLOSED_BY)
                        .count(),
                "the closing pull requests past the first 100 are read");
        assertTrue(lastBody.contains("includeClosedPrs: true"), lastBody);
    }

    private static String mentionEvent(String type, int number, String repo, String state) {
        return ("{\"source\":{\"__typename\":\"%s\",\"number\":%d,\"title\":\"t%d\",\"state\":\"%s\","
                        + "\"url\":\"u\",\"repository\":{\"nameWithOwner\":\"%s\"}}}")
                .formatted(type, number, number, state, repo);
    }

    @Test
    void pullLinksAddTheItemsThatMentionThePullRequestOnceEach() throws IOException {
        graphqlWhen.add(Map.entry(List.of("closingIssuesReferences"), """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[%s]}}}}}""".formatted(linkedNodes(7, 7, "OPEN"))));
        graphqlWhen.add(Map.entry(List.of("timelineItems", "CROSS_REFERENCED_EVENT"), """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[%s,%s,%s,%s,%s,{}]}}}}}""".formatted(
                        mentionEvent("Issue", 7, "octocat/gh-luna", "OPEN"),
                        mentionEvent("PullRequest", 50, "octocat/gh-luna", "MERGED"),
                        mentionEvent("Issue", 3, "octocat/other", "CLOSED"),
                        mentionEvent("PullRequest", 50, "octocat/gh-luna", "MERGED"),
                        mentionEvent("PullRequest", 42, "octocat/gh-luna", "OPEN"))));

        List<Linked> links = client(Optional.of(TOKEN)).pullLinks(REPO, 42);

        assertEquals(
                List.of("CLOSES #7", "MENTIONED_IN #50", "MENTIONED_IN octocat/other#3"),
                links.stream()
                        .map(link -> link.relation() + " " + link.reference(REPO))
                        .toList(),
                "the closed issue keeps its relation, a repeated mention and the pull request itself are left out");
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.get(1).kind());
        assertEquals(WorkItem.State.MERGED, links.get(1).state());
    }

    @Test
    void issueLinksReadTheMentionsInTheSameQuery() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "subIssues":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blockedBy":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "blocking":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "closedByPullRequestsReferences":{"pageInfo":{"hasNextPage":false},"nodes":[]},
                  "timelineItems":{"pageInfo":{"hasNextPage":false},"nodes":[%s]}
                }}}}""".formatted(mentionEvent("Issue", 12, "octocat/gh-luna", "OPEN")));

        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);

        assertEquals(1, links.size());
        assertEquals(Linked.Relation.MENTIONED_IN, links.getFirst().relation());
        assertEquals(12, links.getFirst().number());
        assertEquals(List.of("POST /graphql"), requests, "one query reads every kind");
        assertTrue(lastBody.contains("itemTypes: [CROSS_REFERENCED_EVENT]"), lastBody);
    }

    @Test
    void mentionedReadsEveryReferenceInOneQueryAndSkipsTheMissingOnes() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{
                  "m0":{"issueOrPullRequest":{"__typename":"PullRequest","number":12,"title":"Fix","state":"MERGED",
                    "url":"https://github.com/octocat/gh-luna/pull/12","repository":{"nameWithOwner":"octocat/gh-luna"}}},
                  "m1":{"issueOrPullRequest":null},
                  "m2":{"issueOrPullRequest":{"__typename":"Issue","number":659,"title":"Upstream","state":"OPEN",
                    "url":"https://github.com/tamboui/tamboui/issues/659","repository":{"nameWithOwner":"tamboui/tamboui"}}}},
                 "errors":[{"type":"NOT_FOUND","message":"Could not resolve to an issue or pull request"}]}""");

        List<Linked> links = client(Optional.of(TOKEN))
                .mentioned(List.of(
                        new ItemRef(REPO, 12),
                        new ItemRef(REPO, 9999),
                        new ItemRef(new RepoRef("tamboui", "tamboui"), 659),
                        new ItemRef(REPO, 12)));

        assertEquals(
                List.of("#12", "tamboui/tamboui#659"),
                links.stream().map(link -> link.reference(REPO)).toList());
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.getFirst().kind());
        assertEquals(Linked.Relation.MENTIONS, links.getLast().relation());
        assertEquals(List.of("POST /graphql"), requests);
        assertTrue(lastBody.contains("\"o2\":\"tamboui\""), lastBody);
        assertFalse(lastBody.contains("m3:"), "a reference named twice is asked once: " + lastBody);
    }

    @Test
    void mentionedAsksNothingWithoutAReference() throws IOException {
        assertEquals(List.of(), client(Optional.of(TOKEN)).mentioned(List.of()));
        assertTrue(requests.isEmpty());
    }

    @Test
    void mentionedReportsAQueryGitHubRefusedWhole() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Bad credentials\"}]}");

        IOException failure = assertThrows(
                IOException.class, () -> client(Optional.of(TOKEN)).mentioned(List.of(new ItemRef(REPO, 1))));

        assertEquals("Bad credentials", failure.getMessage());
    }

    @Test
    void closingIssuesFollowTheirCursor() throws IOException {
        graphqlWhen.add(Map.entry(List.of("\"after\":\"c-1\""), """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":false,"endCursor":"c-2"},"nodes":[%s]}}}}}""".formatted(linkedNodes(101, 112, "OPEN"))));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{
                  "pageInfo":{"hasNextPage":true,"endCursor":"c-1"},"nodes":[%s]}}}}}""".formatted(linkedNodes(1, 100, "OPEN")));

        assertEquals(112, client(Optional.of(TOKEN)).closingIssues(REPO, 42).size());
    }

    @Test
    void issueLinksListTheParentTheSubIssuesThenThePullRequests() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{
                  "parent":{"number":31,"title":"Better repositories","state":"OPEN","url":"u31",
                    "repository":{"nameWithOwner":"octocat/gh-luna"}},
                  "subIssues":{"nodes":[
                    {"number":104,"title":"File explorer","state":"CLOSED","url":"u104",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]},
                  "blockedBy":{"nodes":[
                    {"number":12,"title":"Read the config","state":"OPEN","url":"u12",
                     "repository":{"nameWithOwner":"octocat/other"}}
                  ]},
                  "blocking":{"nodes":[
                    {"number":15,"title":"Ship 1.0","state":"OPEN","url":"u15",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]},
                  "duplicateOf":{"number":9,"title":"Crash on start","state":"OPEN","url":"u9",
                    "repository":{"nameWithOwner":"octocat/gh-luna"}},
                  "closedByPullRequestsReferences":{"nodes":[
                    {"number":42,"title":"Fix it","state":"MERGED","url":"u42",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}},
                    {"number":40,"title":"First try","state":"CLOSED","url":"u40",
                     "repository":{"nameWithOwner":"octocat/gh-luna"}}
                  ]}}}}}""");
        List<Linked> links = client(Optional.of(TOKEN)).issueLinks(REPO, 7);
        assertEquals(
                List.of(
                        Linked.Relation.PARENT,
                        Linked.Relation.SUB_ISSUE,
                        Linked.Relation.BLOCKED_BY,
                        Linked.Relation.BLOCKING,
                        Linked.Relation.DUPLICATE_OF,
                        Linked.Relation.CLOSED_BY,
                        Linked.Relation.CLOSED_BY),
                links.stream().map(Linked::relation).toList());
        assertEquals(
                List.of(31, 104, 12, 15, 9, 42, 40),
                links.stream().map(Linked::number).toList());
        assertEquals(
                List.of(
                        WorkItem.State.OPEN,
                        WorkItem.State.CLOSED,
                        WorkItem.State.OPEN,
                        WorkItem.State.OPEN,
                        WorkItem.State.OPEN,
                        WorkItem.State.MERGED,
                        WorkItem.State.CLOSED),
                links.stream().map(Linked::state).toList());
        assertEquals(WorkItem.Kind.ISSUE, links.get(1).kind());
        assertEquals(WorkItem.Kind.ISSUE, links.get(2).kind());
        assertEquals(new RepoRef("octocat", "other"), links.get(2).repo());
        assertEquals(WorkItem.Kind.PULL_REQUEST, links.get(5).kind());
        assertEquals(WorkItem.Kind.ISSUE, links.get(4).kind());
        assertTrue(lastBody.contains("duplicateOf {"), lastBody);
        assertTrue(lastBody.contains("blockedBy(first: $limit)"), lastBody);
        assertTrue(lastBody.contains("blocking(first: $limit)"), lastBody);
        assertTrue(lastBody.contains("closedByPullRequestsReferences"), lastBody);
        assertTrue(lastBody.contains("includeClosedPrs: true"), lastBody);
        assertTrue(lastBody.contains("subIssues(first: $limit)"), lastBody);
    }

    @Test
    void anIssueWithoutAParentListsOnlyWhatItHas() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"parent":null,"subIssues":{"nodes":[]},"links":{"nodes":[]}}}}}""");
        assertEquals(List.of(), client(Optional.of(TOKEN)).issueLinks(REPO, 7));
    }

    @Test
    void closingIssuesReportsGitHubsRefusal() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a PullRequest\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).closingIssues(REPO, 42));
        assertEquals("Could not resolve to a PullRequest", failure.getMessage());
    }

    @Test
    void issueReadsTheIssueWithItsDescriptionAndWhyItClosed() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"Crash on start","state":"closed","state_reason":"not_planned",
                 "user":{"login":"bob"},"body":"It crashes\\nevery time","created_at":"2026-12-01T10:00:00Z",
                 "html_url":"https://github.com/octocat/gh-luna/issues/7",
                 "assignees":[{"login":"me"}],"labels":[{"name":"bug"}]}
                """);
        Issue issue = client(Optional.of(TOKEN)).issue(REPO, 7);
        assertEquals("Crash on start", issue.title());
        assertEquals("bob", issue.author());
        assertEquals(WorkItem.State.CLOSED, issue.state());
        assertEquals("not_planned", issue.stateReason());
        assertEquals("It crashes\nevery time", issue.body());
        assertEquals(List.of("me"), issue.assignees());
        assertEquals(List.of("bug"), issue.labels());
        assertEquals("https://github.com/octocat/gh-luna/issues/7", issue.url());
    }

    @Test
    void issueReadsWhetherTheConversationIsLockedAndWhy() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"Crash","state":"open","locked":true,"active_lock_reason":"too heated"}""");
        assertEquals(
                new Lock(true, Optional.of(LockReason.TOO_HEATED)),
                client(Optional.of(TOKEN)).issue(REPO, 7).lock());
    }

    @Test
    void renameIssueSendsOnlyTheNewTitleToTheIssue() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).renameIssue(REPO, 7, "Crash at start");
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"title\":\"Crash at start\"}", lastBody);
    }

    @Test
    void closeIssueClosesItAsCompleted() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).closeIssue(REPO, 7, CloseReason.COMPLETED);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"closed\",\"state_reason\":\"completed\"}", lastBody);
    }

    @Test
    void closeIssueClosesItAsNotPlanned() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).closeIssue(REPO, 7, CloseReason.NOT_PLANNED);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"closed\",\"state_reason\":\"not_planned\"}", lastBody);
    }

    @Test
    void pinnedReadsWhetherTheIssueIsPinned() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        assertTrue(client(Optional.of(TOKEN)).pinned(REPO, 7));
        assertTrue(lastBody.contains("isPinned"), lastBody);
    }

    @Test
    void pinReadsTheIssueThenPinsItByItsId() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":false}}}}");
        client(Optional.of(TOKEN)).pin(REPO, 7, true);
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(lastBody.contains("pinIssue(input: {issueId: $id})"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"I_7\""), lastBody);
    }

    @Test
    void unpinSendsUnpinIssue() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        client(Optional.of(TOKEN)).pin(REPO, 7, false);
        assertTrue(lastBody.contains("unpinIssue(input: {issueId: $id})"), lastBody);
    }

    @Test
    void anIssueAlreadyPinnedIsReportedWithoutAChange() {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{\"issue\":{\"id\":\"I_7\",\"isPinned\":true}}}}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).pin(REPO, 7, true));
        assertEquals("#7 is already pinned", refused.getMessage());
        assertEquals(List.of("POST /graphql"), requests);
    }

    @Test
    void aRefusedPinSaysWhatGitHubSaid() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"You can't pin more than 3 issues\"}]}");
        IOException refused =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).pin(REPO, 7, true));
        assertEquals("You can't pin more than 3 issues", refused.getMessage());
    }

    @Test
    void reopenIssueSendsOnlyTheOpenState() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).reopenIssue(REPO, 7);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
        assertEquals("{\"state\":\"open\"}", lastBody);
    }

    @Test
    void anIssueCarriesTheReactionsOnItsDescription() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, """
                {"number":7,"title":"t","state":"open","user":{"login":"bob"},"body":"b",
                 "reactions":{"total_count":2,"hooray":2}}
                """);
        assertEquals(
                new ReactionTally(Map.of(Reaction.HOORAY, 2), Set.of()),
                client(Optional.of(TOKEN)).issue(REPO, 7).reactions());
    }

    private static final String TEMPLATES = "/repos/octocat/gh-luna/contents/.github/ISSUE_TEMPLATE";

    /** A file of the template folder, as the contents API gives it: Base64 with line breaks. */
    private void templateFile(String folder, String name, String text) {
        String encoded = Base64.getMimeEncoder()
                .encodeToString(text.getBytes(StandardCharsets.UTF_8))
                .replace("\r\n", "\\n");
        reply("GET", folder + "/" + name, 200, "{\"encoding\":\"base64\",\"content\":\"" + encoded + "\"}");
    }

    @Test
    void issueTemplatesAreReadFromTheTemplateFolder() throws IOException {
        reply(
                "GET",
                TEMPLATES,
                200,
                "[{\"name\":\"2-feature.md\",\"type\":\"file\"},{\"name\":\"1-bug.yml\",\"type\":\"file\"},"
                        + "{\"name\":\"config.yml\",\"type\":\"file\"},{\"name\":\"notes\",\"type\":\"dir\"}]");
        templateFile(
                TEMPLATES, "1-bug.yml", "name: Bug\nbody:\n  - type: textarea\n    attributes:\n      label: What\n");
        templateFile(TEMPLATES, "2-feature.md", "---\nname: Feature\nlabels: enhancement\n---\nTell us\n");
        templateFile(TEMPLATES, "config.yml", "blank_issues_enabled: false\n");
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals(
                List.of("Bug", "Feature"),
                templates.choices().stream().map(IssueTemplate::name).toList());
        assertEquals("### What\n\n\n", templates.templates().getFirst().body());
        assertEquals(List.of("enhancement"), templates.templates().get(1).labels());
        assertFalse(templates.blankIssues());
        assertEquals("octocat/gh-luna", templates.source());
    }

    @Test
    void withoutTemplatesTheOwnersDotGithubRepositoryIsUsed() throws IOException {
        String shared = "/repos/octocat/.github/contents/.github/ISSUE_TEMPLATE";
        reply("GET", shared, 200, "[{\"name\":\"bug.md\",\"type\":\"file\"}]");
        templateFile(shared, "bug.md", "---\nname: Shared bug\n---\nWhat broke?\n");
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals("octocat/.github", templates.source());
        assertEquals(
                List.of("Shared bug", "Blank issue"),
                templates.choices().stream().map(IssueTemplate::name).toList());
    }

    @Test
    void aRepositoryWithoutAnyTemplateOffersABlankIssue() throws IOException {
        IssueTemplates templates = client(Optional.of(TOKEN)).issueTemplates(REPO);
        assertEquals(List.of(IssueTemplate.blank()), templates.choices());
        assertEquals(
                List.of("GET " + TEMPLATES, "GET /repos/octocat/.github/contents/.github/ISSUE_TEMPLATE"), requests);
    }

    @Test
    void createIssueSendsTheTitleTheTextAndWhatTheTemplateSets() throws IOException {
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues",
                201,
                "{\"id\":7700,\"number\":77,\"html_url\":\"https://github.com/octocat/gh-luna/issues/77\"}");
        IssueDraft.Created created = client(Optional.of(TOKEN))
                .createIssue(
                        REPO,
                        new IssueDraft("Crash", "### What\n\nIt fails", List.of("bug"), List.of(), Optional.of("Bug")));
        assertEquals(
                new IssueDraft.Created(7700, 77, "https://github.com/octocat/gh-luna/issues/77", Optional.empty()),
                created);
        assertEquals(
                "{\"title\":\"Crash\",\"body\":\"### What\\n\\nIt fails\",\"labels\":[\"bug\"],\"type\":\"Bug\"}",
                lastBody);
    }

    @Test
    void aRefusedTypeCreatesTheIssueWithoutIt() throws IOException {
        List<String> bodies = Collections.synchronizedList(new ArrayList<>());
        server.removeContext("/");
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            bodies.add(body);
            boolean typed = body.contains("\"type\"");
            byte[] bytes = (typed
                            ? "{\"message\":\"Validation Failed\"}"
                            : "{\"number\":78,\"html_url\":\"https://github.com/octocat/gh-luna/issues/78\"}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(typed ? 422 : 201, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        IssueDraft.Created created = client(Optional.of(TOKEN))
                .createIssue(REPO, new IssueDraft("Crash", "", List.of(), List.of(), Optional.of("Gone")));
        assertEquals(78, created.number());
        assertEquals(Optional.of("Gone"), created.typeDropped());
        assertEquals(List.of("{\"title\":\"Crash\",\"type\":\"Gone\"}", "{\"title\":\"Crash\"}"), bodies);
    }

    @Test
    void addSubIssueSendsTheIdOfTheNewIssueToItsParent() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/issues/12/sub_issues", 201, "{\"number\":12}");
        client(Optional.of(TOKEN)).addSubIssue(REPO, 12, 7700);
        assertEquals(List.of("POST /repos/octocat/gh-luna/issues/12/sub_issues"), requests);
        assertEquals("{\"sub_issue_id\":7700}", lastBody);
    }

    @Test
    void aRefusedSubIssueSaysWhyBeyondValidationFailed() {
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues/12/sub_issues",
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"message\":\"Parent cannot have more than 100 sub-issues\"}]}");
        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).addSubIssue(REPO, 12, 7700));
        assertEquals("Validation Failed: Parent cannot have more than 100 sub-issues", failure.getMessage());
    }

    /** Issue #7 on screen, with id 700, and #12 in another repository, with id 1200. */
    private void replyWithTwoIssues() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"number\":12}");
    }

    private static final RepoRef OTHER = new RepoRef("octocat", "other");

    @Test
    void addingASubIssueSendsItsIdToTheIssueOnScreen() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/gh-luna/issues/7/sub_issues", 201, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, true);
        assertEquals("POST /repos/octocat/gh-luna/issues/7/sub_issues", requests.getLast());
        assertEquals("{\"sub_issue_id\":1200}", lastBody);
    }

    @Test
    void settingAParentReplacesTheOneTheIssueHas() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/other/issues/12/sub_issues", 201, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.PARENT, OTHER, 12, true);
        assertEquals("POST /repos/octocat/other/issues/12/sub_issues", requests.getLast());
        assertEquals("{\"sub_issue_id\":700,\"replace_parent\":true}", lastBody);
    }

    @Test
    void removingASubIssueOrAParentDeletesTheLinkOnTheParent() throws IOException {
        replyWithTwoIssues();
        reply("DELETE", "/repos/octocat/gh-luna/issues/7/sub_issue", 200, "{}");
        reply("DELETE", "/repos/octocat/other/issues/12/sub_issue", 200, "{}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/gh-luna/issues/7/sub_issue", requests.getLast());
        assertEquals("{\"sub_issue_id\":1200}", lastBody);
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.PARENT, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/other/issues/12/sub_issue", requests.getLast());
        assertEquals("{\"sub_issue_id\":700}", lastBody);
    }

    @Test
    void dependenciesAreWrittenOnTheBlockedIssue() throws IOException {
        replyWithTwoIssues();
        reply("POST", "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by", 201, "{}");
        reply("POST", "/repos/octocat/other/issues/12/dependencies/blocked_by", 201, "{}");
        reply("DELETE", "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by/1200", 200, "{}");
        reply("DELETE", "/repos/octocat/other/issues/12/dependencies/blocked_by/700", 200, "{}");
        IssueClient client = client(Optional.of(TOKEN));

        client.relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, true);
        assertEquals("POST /repos/octocat/gh-luna/issues/7/dependencies/blocked_by", requests.getLast());
        assertEquals("{\"issue_id\":1200}", lastBody);
        client.relate(REPO, 7, Linked.Relation.BLOCKING, OTHER, 12, true);
        assertEquals("POST /repos/octocat/other/issues/12/dependencies/blocked_by", requests.getLast());
        assertEquals("{\"issue_id\":700}", lastBody);
        client.relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/gh-luna/issues/7/dependencies/blocked_by/1200", requests.getLast());
        client.relate(REPO, 7, Linked.Relation.BLOCKING, OTHER, 12, false);
        assertEquals("DELETE /repos/octocat/other/issues/12/dependencies/blocked_by/700", requests.getLast());
    }

    @Test
    void aDuplicateClosesTheIssueNamingTheOriginalByItsNodeId() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"node_id\":\"I_7\",\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("POST", "/graphql", 200, "{\"data\":{\"closeIssue\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.DUPLICATE_OF, OTHER, 12, true);
        assertEquals("POST /graphql", requests.getLast());
        assertTrue(lastBody.contains("closeIssue"), lastBody);
        assertTrue(lastBody.contains("stateReason: DUPLICATE"), lastBody);
        assertTrue(lastBody.contains("\"id\":\"I_7\""), lastBody);
        assertTrue(lastBody.contains("\"original\":\"I_12\""), lastBody);
    }

    @Test
    void aPullRequestCannotBeTheOriginalOfADuplicate() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"node_id\":\"I_7\",\"number\":7}");
        reply(
                "GET",
                "/repos/octocat/other/issues/12",
                200,
                "{\"id\":1200,\"node_id\":\"PR_12\",\"number\":12,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.DUPLICATE_OF, OTHER, 12, true));
        assertEquals("octocat/other#12 is a pull request, not an issue", failure.getMessage());
        assertFalse(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void anIssueCannotDuplicateItselfAndNothingIsRead() {
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).closeAsDuplicate(REPO, 7, REPO, 7));
        assertTrue(requests.isEmpty(), requests.toString());
    }

    @Test
    void aPullRequestCannotBeRelatedAndNothingIsWritten() {
        reply("GET", "/repos/octocat/gh-luna/issues/7", 200, "{\"id\":700,\"number\":7}");
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"number\":12,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.SUB_ISSUE, OTHER, 12, true));
        assertEquals("octocat/other#12 is a pull request, not an issue", failure.getMessage());
        assertTrue(requests.stream().noneMatch(request -> request.startsWith("POST")), requests.toString());
    }

    @Test
    void anIssueIsLinkedToAPullRequestByTheirNodeIds() throws IOException {
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, "{\"data\":{\"addCloseIssueReferences\":{\"clientMutationId\":null}}}");
        client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, OTHER, 12, true);
        assertEquals("POST /graphql", requests.getLast());
        assertTrue(lastBody.contains("addCloseIssueReferences"), lastBody);
        assertTrue(lastBody.contains("\"issue\":\"I_12\""), lastBody);
        assertTrue(lastBody.contains("\"pulls\":[\"PR_42\"]"), lastBody);
    }

    @Test
    void anIssueLinkedByHandIsUnlinked() throws IOException {
        reply("GET", "/repos/octocat/other/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[
                  {"number":12,"title":"Crash","state":"OPEN","url":"u","repository":{"nameWithOwner":"octocat/other"}}
                ]}}},"removeCloseIssueReferences":{"clientMutationId":null}}}""");
        client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, OTHER, 12, false);
        assertEquals(2, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertTrue(lastBody.contains("removeCloseIssueReferences"), lastBody);
        assertTrue(lastBody.contains("\"pulls\":[\"PR_42\"]"), lastBody);
    }

    @Test
    void anIssueClosedByAKeywordIsNotUnlinkedAndSaysToEditTheDescription() {
        reply("GET", "/repos/octocat/gh-luna/issues/12", 200, "{\"id\":1200,\"node_id\":\"I_12\",\"number\":12}");
        reply("GET", "/repos/octocat/gh-luna/pulls/42", 200, "{\"node_id\":\"PR_42\",\"number\":42}");
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"item":{"links":{"pageInfo":{"hasNextPage":false},"nodes":[]}}}}}""");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, REPO, 12, false));
        assertEquals(
                "#12 is linked by a keyword in the description of #42: edit the description to unlink it",
                failure.getMessage());
        assertTrue(lastBody.contains("userLinkedOnly: true"), lastBody);
        assertFalse(lastBody.contains("removeCloseIssueReferences"), lastBody);
    }

    @Test
    void aPullRequestIsNotLinkedAsAnIssueItCloses() {
        reply("GET", "/repos/octocat/gh-luna/issues/43", 200, "{\"id\":4300,\"number\":43,\"pull_request\":{}}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 42, Linked.Relation.CLOSES, REPO, 43, true));
        assertEquals("octocat/gh-luna#43 is a pull request, not an issue", failure.getMessage());
        assertFalse(requests.contains("POST /graphql"), requests.toString());
    }

    @Test
    void aRefusedDependencySaysWhy() {
        replyWithTwoIssues();
        reply(
                "POST",
                "/repos/octocat/gh-luna/issues/7/dependencies/blocked_by",
                422,
                "{\"message\":\"Validation Failed\",\"errors\":[{\"message\":\"would create a cycle\"}]}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).relate(REPO, 7, Linked.Relation.BLOCKED_BY, OTHER, 12, true));
        assertEquals("Validation Failed: would create a cycle", failure.getMessage());
    }

    @Test
    void aRefusedIssueShowsGitHubsReason() {
        reply("POST", "/repos/octocat/gh-luna/issues", 410, "{\"message\":\"Issues are disabled for this repo\"}");
        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN))
                        .createIssue(REPO, new IssueDraft("Crash", "", List.of(), List.of(), Optional.empty())));
        assertEquals("Issues are disabled for this repo", failure.getMessage());
    }

    @Test
    void describeIssueSendsOnlyTheNewDescription() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/issues/7", 200, "{}");
        client(Optional.of(TOKEN)).describeIssue(REPO, 7, "");
        assertEquals("{\"body\":\"\"}", lastBody);
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/issues/7"), requests);
    }
}
