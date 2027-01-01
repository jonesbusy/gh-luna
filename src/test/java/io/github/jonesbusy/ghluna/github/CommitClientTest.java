package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Runs the real client of the commits of a repository: a branch's history, a search, a comparison, one commit with its files, checks and comments against a local fake API: no network, no real token. */
class CommitClientTest extends FakeGitHub {

    private CommitClient client(Optional<Token> token) {
        return new CommitClient(() -> token, endpoint());
    }

    @Test
    void compareReadsTheStandingTheCommitsNewestFirstAndTheFiles() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/v1.0...feat%2Fx", 200, """
                {"status":"diverged","ahead_by":2,"behind_by":5,"total_commits":2,
                 "base_commit":{"sha":"base1"},
                 "commits":[
                   {"sha":"old1","commit":{"message":"Older","author":{"name":"A","date":"2026-12-01T10:00:00Z"}}},
                   {"sha":"new2","commit":{"message":"Newer","author":{"name":"B","date":"2026-12-02T10:00:00Z"}}}],
                 "files":[{"filename":"src/App.java","status":"modified","additions":1,"deletions":1}]}
                """);

        Comparison comparison = client(Optional.of(TOKEN)).compare(REPO, "v1.0", "feat/x");

        assertEquals(Comparison.Status.DIVERGED, comparison.status());
        assertEquals(2, comparison.ahead());
        assertEquals(5, comparison.behind());
        assertEquals(2, comparison.total());
        assertEquals("base1", comparison.baseSha());
        // GitHub lists a comparison oldest first: the popup lists it newest first, as the history does
        assertEquals(
                List.of("new2", "old1"),
                comparison.commits().stream().map(Commit::sha).toList());
        assertEquals(Optional.of("new2"), comparison.headSha());
        assertEquals(
                List.of("src/App.java"),
                comparison.files().stream().map(FileDiff::path).toList());
        assertFalse(comparison.filesCut());
        assertNull(lastQuery, "asked without a page, GitHub lists the newest commits");
    }

    @Test
    void compareCommitsReadsOnePageOfTheComparisonOldestFirst() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/compare/base1...new2", 200, """
                {"commits":[
                   {"sha":"a","commit":{"message":"A","author":{"name":"A","date":"2026-12-01T10:00:00Z"}}},
                   {"sha":"b","commit":{"message":"B","author":{"name":"B","date":"2026-12-02T10:00:00Z"}}}]}
                """);

        List<Commit> page = client(Optional.of(TOKEN)).compareCommits(REPO, "base1", "new2", 3);

        assertEquals("per_page=100&page=3", lastQuery);
        assertEquals(List.of("a", "b"), page.stream().map(Commit::sha).toList());
    }

    @Test
    void compareReportsGitHubsReason() {
        reply("GET", "/repos/octocat/gh-luna/compare/main...nope", 404, "{\"message\":\"Not Found\"}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).compare(REPO, "main", "nope"));

        assertTrue(failure.getMessage().contains("Tag or branch missing"));
        assertTrue(failure.getMessage().contains("Not Found"), failure.getMessage());
    }

    @Test
    void branchCommitsReadsOnePageOfTheBranchNewestFirstAndSaysWhetherMoreFollow() throws IOException {
        String path = "/repos/octocat/gh-luna/commits";
        reply("GET", path, 200, """
                [{"sha":"0123456789abcdef","author":{"login":"alice"},
                  "parents":[{"sha":"aaa"},{"sha":"bbb"}],
                  "commit":{"message":"Newest\\n\\nbody","author":{"name":"Alice A","date":"2026-12-01T10:00:00Z"}}}]
                """);
        links.put(
                "GET " + path,
                "<https://api.github.com/x?page=3>; rel=\"next\", <https://api.github.com/x?page=9>; rel=\"last\"");

        CommitClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "feat/a b", 2);

        assertEquals("sha=feat%2Fa+b&per_page=100&page=2", lastQuery);
        assertEquals(
                List.of(new Commit("0123456789abcdef", "Newest", "alice", Instant.parse("2026-12-01T10:00:00Z"))
                        .withParents(List.of("aaa", "bbb"))
                        .withBody("body")),
                page.commits());
        assertTrue(page.more());
    }

    @Test
    void searchCommitsAsksForTheWordsInARowInTheRepository() throws IOException {
        String path = "/search/commits";
        reply("GET", path, 200, """
                {"total_count":1,"items":[{"sha":"a1","commit":{"message":"Fix\\n\\nwhy",
                  "author":{"name":"A","date":"2026-01-01T00:00:00Z"}}}]}""");
        links.put("GET " + path, "<https://api.github.com/x?page=2>; rel=\"next\"");

        CommitClient.CommitPage page = client(Optional.of(TOKEN)).searchCommits(REPO, "fix \"author:x", 1);

        assertEquals(
                "q=%22fix++author%3Ax%22+repo%3Aoctocat%2Fgh-luna&sort=committer-date&order=desc&per_page=100&page=1",
                lastQuery);
        assertEquals("why", page.commits().getFirst().body());
        assertTrue(page.more());
        assertFalse(client(Optional.of(TOKEN))
                .searchCommits(REPO, "fix", CommitClient.SEARCH_PAGES)
                .more());
        assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).searchCommits(REPO, "\"", 1));
    }

    @Test
    void commitsByShaLeavesOutTheOnesGitHubDoesNotKnow() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"c0":{"oid":"a1","message":"One\\n\\nmore","authoredDate":"2026-01-01T00:00:00Z",
                  "author":{"name":"A","user":{"login":"alice"}},"parents":{"nodes":[{"oid":"p1"}]},
                  "comments":{"totalCount":2}},"c1":null}}}""");

        assertEquals(
                List.of(new Commit("a1", "One", "alice", Instant.parse("2026-01-01T00:00:00Z"))
                        .withComments(2)
                        .withParents(List.of("p1"))
                        .withBody("more")),
                client(Optional.of(TOKEN)).commitsBySha(REPO, List.of("a1", "b2")));
    }

    @Test
    void branchCommitsHasNoMoreOnTheLastPage() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits", 200, "[]");

        CommitClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1);

        assertEquals(List.of(), page.commits());
        assertFalse(page.more());
    }

    @Test
    void branchCommitsCountTheCommentsOfEachCommit() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits", 200, """
                [{"sha":"a1","commit":{"message":"One","comment_count":3,"author":{"name":"A","date":"2026-01-01T00:00:00Z"}}},
                 {"sha":"b2","commit":{"message":"Two","author":{"name":"B","date":"2026-01-01T00:00:00Z"}}}]
                """);

        CommitClient.CommitPage page = client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1);

        assertEquals(
                List.of(3, 0), page.commits().stream().map(Commit::comments).toList());
    }

    @Test
    void editCommitCommentSendsOnlyTheNewText() throws IOException {
        reply("PATCH", "/repos/octocat/gh-luna/comments/7", 200, "{}");
        client(Optional.of(TOKEN)).editCommitComment(REPO, 7, "Better");
        assertEquals(List.of("PATCH /repos/octocat/gh-luna/comments/7"), requests);
        assertEquals("{\"body\":\"Better\"}", lastBody);
        assertThrows(
                IllegalArgumentException.class, () -> client(Optional.of(TOKEN)).editCommitComment(REPO, 7, ""));
    }

    @Test
    void branchCommitsReportsGitHubsReason() {
        reply("GET", "/repos/octocat/gh-luna/commits", 409, "{\"message\":\"Git Repository is empty.\"}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).branchCommits(REPO, "main", 1));

        assertTrue(failure.getMessage().contains("Git Repository is empty."), failure.getMessage());
        assertFalse(failure.getMessage().contains("sha="), failure.getMessage());
    }

    @Test
    void numericPrefixReadsOneCommitWithoutSearchingHistory() throws IOException {
        String path = "/repos/octocat/gh-luna/commits/4329584";
        String sha = "4329584c1eb9d26844361a36020da1c71c41c47f";
        reply("GET", path, 200, "{\"sha\":\"" + sha + "\"}");
        var commits = client(Optional.of(TOKEN));
        assertEquals(sha, commits.commit(REPO, "4329584").detail().sha());
        assertEquals(List.of("GET " + path), requests);
        for (int status : List.of(404, 422)) {
            reply("GET", path, status, "{}");
            assertThrows(IOException.class, () -> commits.commit(REPO, "4329584"));
        }
    }

    @Test
    void commitFilesListsTheFilesOfOneCommit() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef", 200, """
                {"sha":"0123456789abcdef","files":[{"filename":"a.txt","status":"added","additions":1,"deletions":0,
                  "patch":"@@ -0,0 +1 @@\\n+x"}]}
                """);
        assertEquals(
                List.of(new FileDiff("a.txt", "", "added", 1, 0, Optional.of("@@ -0,0 +1 @@\n+x"))),
                client(Optional.of(TOKEN)).commitFiles(REPO, "0123456789abcdef"));
    }

    @Test
    void commitReadsTheMessageThePeopleTheParentsAndTheSignatureWithTheFiles() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef", 200, """
                {"sha":"0123456789abcdef",
                 "commit":{"message":"Fix the parser\\n\\nIt failed on empty input.\\n\\nCo-authored-by: Bob <bob@example.com>",
                   "author":{"name":"Alice","email":"alice@example.com","date":"2026-12-01T10:00:00Z"},
                   "committer":{"name":"GitHub","email":"noreply@github.com","date":"2026-12-02T11:00:00Z"},
                   "verification":{"verified":true,"reason":"valid","signature":"-----BEGIN PGP"}},
                 "author":{"login":"alice"},"committer":{"login":"web-flow"},
                 "parents":[{"sha":"aaaaaaa1111"},{"sha":"bbbbbbb2222"}],
                 "files":[{"filename":"a.txt","status":"added","additions":1,"deletions":0,"patch":"@@ -0,0 +1 @@\\n+x"}]}
                """);
        CommitClient.CommitRead read = client(Optional.of(TOKEN)).commit(REPO, "0123456789abcdef");
        CommitDetail detail = read.detail();
        assertEquals("Fix the parser", detail.headline());
        assertEquals("It failed on empty input.\n\nCo-authored-by: Bob <bob@example.com>", detail.body());
        assertEquals(
                new CommitDetail.Person("Alice", "alice@example.com", "alice", Instant.parse("2026-12-01T10:00:00Z")),
                detail.author());
        assertEquals("web-flow", detail.committer().login());
        assertTrue(detail.committedByAnother());
        assertEquals(List.of("aaaaaaa1111", "bbbbbbb2222"), detail.parents());
        assertEquals(Optional.of(Signature.VERIFIED), detail.signature());
        assertEquals(
                List.of("Bob <bob@example.com>"),
                detail.coAuthors().stream().map(CommitDetail.Person::words).toList());
        assertEquals(1, read.files().size());
    }

    @Test
    void commitChecksReadTheChecksAndThePullRequestsThatContainTheCommit() {
        reply("GET", "/repos/octocat/gh-luna/commits/abc/check-runs", 200, """
                {"total_count":1,"check_runs":[{"id":7,"name":"build","status":"completed","conclusion":"failure"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/status", 200, """
                {"total_count":1,"statuses":[{"context":"ci/lint","state":"success","description":"fine"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/pulls", 200, """
                [{"number":12,"title":"Fix the parser","state":"closed","merged_at":"2026-12-03T00:00:00Z"},
                 {"number":13,"title":"Try again","state":"open","merged_at":null}]""");
        CommitChecks read = client(Optional.of(TOKEN)).commitChecks(REPO, "abc");
        assertEquals(
                List.of("build", "ci/lint"),
                read.checks().items().stream().map(Check::name).toList());
        assertEquals(
                List.of(
                        new CommitChecks.Pull(12, "Fix the parser", WorkItem.State.MERGED),
                        new CommitChecks.Pull(13, "Try again", WorkItem.State.OPEN)),
                read.pulls());
        assertEquals(Optional.empty(), read.pullsFailure());
        assertTrue(requests.contains("GET /repos/octocat/gh-luna/commits/abc/pulls"), requests.toString());
    }

    @Test
    void commitChecksKeepTheChecksWhenThePullRequestsCannotBeRead() {
        reply("GET", "/repos/octocat/gh-luna/commits/abc/check-runs", 200, """
                {"total_count":1,"check_runs":[{"id":7,"name":"build","status":"completed","conclusion":"success"}]}""");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/status", 200, "{\"total_count\":0,\"statuses\":[]}");
        reply("GET", "/repos/octocat/gh-luna/commits/abc/pulls", 403, "{\"message\":\"Resource not accessible\"}");
        CommitChecks read = client(Optional.of(TOKEN)).commitChecks(REPO, "abc");
        assertEquals(1, read.checks().items().size());
        assertEquals(List.of(), read.pulls());
        assertTrue(
                read.pullsFailure().orElseThrow().contains("Resource not accessible"),
                read.pullsFailure().toString());
    }

    @Test
    void commitCommentsListTheCommentsOfOneCommitOldestFirst() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/0123456789abcdef/comments", 200, """
                [{"id":2,"user":{"login":"bob"},"created_at":"2026-01-02T00:00:00Z","body":"Why?",
                  "path":"src/App.java","position":3,"line":11},
                 {"id":1,"user":{"login":"alice"},"created_at":"2026-01-01T00:00:00Z","body":"Nice",
                  "path":null,"position":null,"line":null}]
                """);
        assertEquals(
                List.of(
                        new CommitComment(1, "alice", Instant.parse("2026-01-01T00:00:00Z"), "Nice", Optional.empty()),
                        new CommitComment(
                                2,
                                "bob",
                                Instant.parse("2026-01-02T00:00:00Z"),
                                "Why?",
                                Optional.of(new CommitComment.Place("src/App.java", 3, 11)))),
                client(Optional.of(TOKEN)).commitComments(REPO, "0123456789abcdef"));
    }

    @Test
    void commentOnCommitSendsThePositionOfTheLineOrNothingForTheWholeCommit() throws IOException {
        String path = "/repos/octocat/gh-luna/commits/0123456789abcdef/comments";
        reply("POST", path, 201, """
                {"id":7,"user":{"login":"octocat"},"created_at":"2026-01-03T00:00:00Z","body":"Here",
                 "path":"src/App.java","position":3,"line":11}
                """);
        CommitComment made = client(Optional.of(TOKEN))
                .commentOnCommit(
                        REPO, "0123456789abcdef", "Here", Optional.of(new CommitComment.Place("src/App.java", 3, 11)));
        assertEquals(List.of("POST " + path), requests);
        assertEquals("{\"body\":\"Here\",\"path\":\"src/App.java\",\"position\":3}", lastBody);
        assertEquals(7, made.id());

        client(Optional.of(TOKEN)).commentOnCommit(REPO, "0123456789abcdef", "All good", Optional.empty());
        assertEquals("{\"body\":\"All good\"}", lastBody);
        assertThrows(
                IllegalArgumentException.class,
                () -> client(Optional.of(TOKEN)).commentOnCommit(REPO, "0123456789abcdef", " ", Optional.empty()));
    }

    @Test
    void deleteCommitCommentDeletesThatCommentOnly() throws IOException {
        reply("DELETE", "/repos/octocat/gh-luna/comments/7", 204, "");
        client(Optional.of(TOKEN)).deleteCommitComment(REPO, 7);
        assertEquals(List.of("DELETE /repos/octocat/gh-luna/comments/7"), requests);
    }

    @Test
    void checkRollupsAskEveryCommitOfAPageInOneQueryAndCountSkippedChecksAsPassed() throws IOException {
        // #338's head: GitHub's rollup is a success with one of three check runs skipped
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{
                  "c0":{"statusCheckRollup":{"state":"SUCCESS","contexts":{"totalCount":3,
                    "checkRunCountsByState":[{"state":"SUCCESS","count":2},{"state":"SKIPPED","count":1}],
                    "statusContextCountsByState":[]}}},
                  "c1":{"statusCheckRollup":{"state":"FAILURE","contexts":{"totalCount":4,
                    "checkRunCountsByState":[{"state":"SUCCESS","count":2},{"state":"FAILURE","count":1}],
                    "statusContextCountsByState":[{"state":"SUCCESS","count":1}]}}},
                  "c2":{"statusCheckRollup":{"state":"EXPECTED","contexts":{"totalCount":2,
                    "checkRunCountsByState":[{"state":"IN_PROGRESS","count":1}],
                    "statusContextCountsByState":[{"state":"SUCCESS","count":1}]}}},
                  "c3":{"statusCheckRollup":null},
                  "c4":null}}}""");

        Map<String, CheckRollup> rollups =
                client(Optional.of(TOKEN)).checkRollups(REPO, List.of("aaa", "bbb", "ccc", "ddd", "eee"));

        assertEquals(1, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertTrue(lastBody.contains("c4: object(oid: $c4)"), lastBody);
        assertTrue(lastBody.contains("\"c0\":\"aaa\""), "each hash is a variable, never spliced into the query");
        assertEquals(new CheckRollup(CheckRollup.State.SUCCESS, 3, 3), rollups.get("aaa"));
        assertEquals(new CheckRollup(CheckRollup.State.FAILURE, 3, 4), rollups.get("bbb"));
        assertEquals(
                new CheckRollup(CheckRollup.State.PENDING, 1, 2),
                rollups.get("ccc"),
                "a required check not reported yet keeps the commit pending");
        assertEquals(CheckRollup.NONE, rollups.get("ddd"), "a commit with no check");
        assertEquals(CheckRollup.NONE, rollups.get("eee"), "a commit GitHub does not know");
    }

    @Test
    void checkRollupsOfMoreThanAQueryHoldsAreAskedInSeveralQueries() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{}}}");
        List<String> shas = IntStream.range(0, CommitClient.ROLLUP_CHUNK + 1)
                .mapToObj(index -> "sha" + index)
                .toList();

        Map<String, CheckRollup> rollups = client(Optional.of(TOKEN)).checkRollups(REPO, shas);

        assertEquals(2, requests.stream().filter("POST /graphql"::equals).count(), requests.toString());
        assertEquals(shas.size(), rollups.size());
    }

    @Test
    void aRefusedCheckRollupQueryIsAFailure() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Resource not accessible by integration\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).checkRollups(REPO, List.of("aaa")));

        assertEquals("Resource not accessible by integration", failure.getMessage());
    }
}
