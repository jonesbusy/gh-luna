package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Runs the real client of the branches and the tags of a repository, and the pull requests of branches against a local fake API: no network, no real token. */
class BranchClientTest extends FakeGitHub {

    private BranchClient client(Optional<Token> token) {
        return new BranchClient(() -> token, endpoint());
    }

    @Test
    void aPageOfTagsNamesTheNextOne() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":true,"endCursor":"c9"},"nodes":[
                  {"name":"v1","target":{"__typename":"Commit","oid":"c1"}}]}}}}""");

        BranchClient.TagPage page = client(Optional.of(TOKEN)).tags(REPO, Optional.of("c8"));

        assertEquals(Optional.of("c9"), page.next());
        assertTrue(lastBody.contains("\"after\":\"c8\""), lastBody);
    }

    @Test
    void branchesCountHowFarEachBranchIsAheadOfAndBehindTheDefaultBranch() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":false},"nodes":[
                  {"name":"main","target":{"committedDate":"2026-01-01T00:00:00Z"},
                   "branchProtectionRule":{"pattern":"main","requiresApprovingReviews":true,"requiredApprovingReviewCount":2,
                   "requiresCodeOwnerReviews":true,"requiresStatusChecks":true,"requiresStrictStatusChecks":true,"isAdminEnforced":true},
                   "compare":{"aheadBy":0,"behindBy":0}},
                  {"name":"feat/x","target":{"committedDate":"2026-02-01T00:00:00Z"},
                   "compare":{"aheadBy":4,"behindBy":2}},
                  {"name":"orphan","compare":null}]}}}}""");

        BranchClient.BranchPage page = client(Optional.of(TOKEN)).branches(REPO, "main");

        // The branch is the base of GitHub's comparison: aheadBy counts what the default branch has over it
        assertEquals(
                List.of(
                        new Branch("feat/x", Optional.of(new Branch.Gap(2, 4))),
                        new Branch(
                                "main",
                                Optional.of(new Branch.Gap(0, 0)),
                                Optional.of(new Branch.Protection("main", 2, true, true, true, true, false, false))),
                        new Branch("orphan", Optional.empty())),
                page.branches(),
                "the latest commit first, though GitHub lists branches by name");
        assertEquals(BranchClient.BranchPage.Cut.NOTHING, page.cut());
        assertEquals(1, requests.size(), "one page of branches takes one request");
        assertTrue(lastBody.contains("refs/heads/"), lastBody);
        assertTrue(lastBody.contains("\"base\":\"main\""), lastBody);
        assertTrue(lastBody.contains("\"limit\":100"), lastBody);
    }

    @Test
    void branchesReportGitHubsReason() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).branches(REPO, "main"));

        assertEquals("Could not resolve to a Repository", failure.getMessage());
    }

    @Test
    void tagsNameTheCommitEachPointsToThroughItsAnnotation() throws IOException {
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{"refs":{"pageInfo":{"hasNextPage":true,"endCursor":"c1"},"nodes":[
                  {"name":"v2.0.0","target":{"__typename":"Tag","oid":"tag1",
                    "tagger":{"date":"2026-12-01T10:00:00Z"},"target":{"oid":"c2"}}},
                  {"name":"v1.0.0","target":{"__typename":"Commit","oid":"c1",
                    "committedDate":"2026-01-01T10:00:00Z"}},
                  {"name":"tree","target":{"__typename":"Tag","oid":"tag2","tagger":null,"target":{}}},
                  {"name":"","target":{"__typename":"Commit","oid":"c3"}}]}}}}""");

        Tag.Page page = client(Optional.of(TOKEN)).tags(REPO);

        assertEquals(
                List.of(
                        Tag.onGitHub("v2.0.0", "c2", Optional.of(Instant.parse("2026-12-01T10:00:00Z")), true),
                        Tag.onGitHub("v1.0.0", "c1", Optional.of(Instant.parse("2026-01-01T10:00:00Z")), false)),
                page.tags());
        assertTrue(page.more());
        assertTrue(lastBody.contains("refs/tags/"), lastBody);
        assertTrue(lastBody.contains("TAG_COMMIT_DATE"), lastBody);
    }

    @Test
    void tagsReportGitHubsReason() {
        reply("POST", "/graphql", 200, "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}");

        IOException failure =
                assertThrows(IOException.class, () -> client(Optional.of(TOKEN)).tags(REPO));

        assertEquals("Could not resolve to a Repository", failure.getMessage());
    }

    @Test
    void branchPullsKeepTheLatestFromTheClonesOwnersAcrossTheForkAndItsParent() throws IOException {
        RepoRef parent = new RepoRef("acme", "gh-luna");
        graphqlWhen.add(Map.entry(List.of("\"owner\":\"acme\""), """
                {"data":{"repository":{
                  "p0":{"nodes":[
                    {"number":7,"title":"Done","state":"MERGED","mergedAt":"2026-12-01T10:00:00Z",
                     "closedAt":"2026-12-01T10:00:00Z","createdAt":"2026-11-30T10:00:00Z","baseRefName":"main",
                     "headRefOid":"aaa","headRepositoryOwner":{"login":"Octocat"}}]},
                  "p1":{"nodes":[
                    {"number":9,"title":"Someone else's","state":"OPEN","createdAt":"2026-12-02T10:00:00Z",
                     "baseRefName":"main","headRefOid":"bbb","headRepositoryOwner":{"login":"stranger"}}]}}}}"""));
        reply("POST", "/graphql", 200, """
                {"data":{"repository":{
                  "p0":{"nodes":[
                    {"number":3,"title":"First try","state":"CLOSED","closedAt":"2026-11-01T10:00:00Z",
                     "createdAt":"2026-10-30T10:00:00Z","baseRefName":"main","headRefOid":"ccc",
                     "headRepositoryOwner":{"login":"octocat"}}]},
                  "p1":{"nodes":[]}}}}""");

        List<BranchPull> pulls = client(Optional.of(TOKEN))
                .branchPulls(List.of(REPO, parent), List.of("done", "patch-1"), Set.of("octocat"));

        BranchPull done = pulls.stream()
                .filter(pull -> pull.branch().equals("done"))
                .findFirst()
                .orElseThrow();
        assertEquals(7, done.number(), "the merge in the parent is newer than the closed one in the fork");
        assertEquals(WorkItem.State.MERGED, done.state());
        assertEquals(parent, done.repo());
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), done.at());
        assertTrue(done.sameHead("aaa"));
        assertFalse(done.sameHead("ddd"));
        assertEquals(1, pulls.size(), "another person's patch-1 is not the clone's");
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(lastBody.contains("\"b1\":\"patch-1\""), lastBody);
    }

    @Test
    void branchPullsAskInChunks() throws IOException {
        reply("POST", "/graphql", 200, "{\"data\":{\"repository\":{}}}");
        List<String> branches = IntStream.range(0, BranchClient.BRANCH_PULLS_CHUNK + 1)
                .mapToObj(index -> "b" + index)
                .toList();

        assertEquals(List.of(), client(Optional.of(TOKEN)).branchPulls(List.of(REPO), branches, Set.of()));

        assertEquals(2, requests.size());
        assertEquals(
                1, bodies.stream().filter(body -> !body.contains("p1:")).count(), "the last branch is asked alone");
    }

    @Test
    void branchPullsAskEveryRepositoryAndChunkSideBySide() throws Exception {
        CountDownLatch together = new CountDownLatch(4);
        AtomicBoolean alone = new AtomicBoolean();
        byte[] answer = "{\"data\":{\"repository\":{}}}".getBytes(StandardCharsets.UTF_8);
        HttpServer slow = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            slow.setExecutor(pool);
            slow.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                together.countDown();
                try {
                    // No query is answered before all four are asked
                    if (!together.await(5, TimeUnit.SECONDS)) {
                        alone.set(true);
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
                exchange.sendResponseHeaders(200, answer.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(answer);
                }
            });
            slow.start();
            List<String> branches = IntStream.range(0, BranchClient.BRANCH_PULLS_CHUNK + 1)
                    .mapToObj(index -> "b" + index)
                    .toList();

            new BranchClient(
                            () -> Optional.of(TOKEN),
                            "http://127.0.0.1:" + slow.getAddress().getPort())
                    .branchPulls(List.of(REPO, new RepoRef("acme", "gh-luna")), branches, Set.of());

            assertFalse(alone.get(), "a query waited for the one before it");
        } finally {
            slow.stop(0);
        }
    }

    @Test
    void tagExistsAsksForThatRefOnlyAndAFreeNameIsA404() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/git/ref/tags/release/v1.0", 200, "{\"ref\":\"refs/tags/release/v1.0\"}");

        assertTrue(client(Optional.of(TOKEN)).tagExists(REPO, "release/v1.0"));
        assertFalse(client(Optional.of(TOKEN)).tagExists(REPO, "v2+rc"));
        assertEquals(
                List.of(
                        "GET /repos/octocat/gh-luna/git/ref/tags/release/v1.0",
                        "GET /repos/octocat/gh-luna/git/ref/tags/v2%2Brc"),
                requests);
    }

    @Test
    void aLightweightTagOnGitHubIsTheRefAlone() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/git/refs", 201, "{\"ref\":\"refs/tags/v1\"}");

        client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.empty());

        assertEquals(List.of("POST /repos/octocat/gh-luna/git/refs"), requests);
        assertEquals("{\"ref\":\"refs/tags/v1\",\"sha\":\"0123456789abcdef\"}", lastBody);
    }

    @Test
    void anAnnotatedTagOnGitHubIsATagObjectThenARefToIt() throws IOException {
        reply("POST", "/repos/octocat/gh-luna/git/tags", 201, "{\"sha\":\"feedface\"}");
        reply("POST", "/repos/octocat/gh-luna/git/refs", 201, "{\"ref\":\"refs/tags/v1\"}");

        client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.of("Release 1"));

        assertEquals(List.of("POST /repos/octocat/gh-luna/git/tags", "POST /repos/octocat/gh-luna/git/refs"), requests);
        assertEquals("{\"ref\":\"refs/tags/v1\",\"sha\":\"feedface\"}", lastBody, "the ref points at the tag object");
    }

    @Test
    void aRefusedTagCarriesGitHubsReasonAndNoToken() {
        reply("POST", "/repos/octocat/gh-luna/git/refs", 422, """
                {"message":"Validation Failed","errors":[{"message":"Reference already exists"}]}""");

        IOException failure = assertThrows(
                IOException.class,
                () -> client(Optional.of(TOKEN)).createTag(REPO, "v1", "0123456789abcdef", Optional.empty()));

        assertTrue(failure.getMessage().contains("Reference already exists"), failure.getMessage());
        assertFalse(failure.getMessage().contains("fake-test-token"), failure.getMessage());
    }

    @Test
    void headCommitReadsTheBranchsHead() throws IOException {
        reply("GET", "/repos/octocat/gh-luna/commits/main", 200, """
                {"sha":"0123456789abcdef","commit":{"message":"Ship it\\n\\nDetails",
                 "author":{"name":"Mona","date":"2026-01-03T00:00:00Z"}}}""");

        Commit head = client(Optional.of(TOKEN)).headCommit(REPO, "main");

        assertEquals("0123456789abcdef", head.sha());
        assertEquals("Ship it", head.headline());
    }

    @Test
    void manyBranchesAreSortedByTheirLatestCommitAcrossPagesAndKeepTheDefaultOne() throws IOException {
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        HttpServer paged = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        paged.createContext("/", exchange -> {
            String query = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            asked.add(query);
            String nodes;
            String answer;
            if (query.contains("qualifiedName")) {
                answer = "{\"data\":{\"repository\":{\"b0\":{\"compare\":{\"aheadBy\":1,\"behindBy\":3}}}}}";
            } else {
                boolean second = query.contains("\"after\":\"c1\"");
                nodes = second
                        ? "{\"name\":\"zz-newest\",\"target\":{\"committedDate\":\"2026-12-01T00:00:00Z\"}}"
                        : IntStream.range(0, 100)
                                .mapToObj(index -> "{\"name\":\"" + (index == 99 ? "main" : "a" + index)
                                        + "\",\"target\":{\"committedDate\":\"" + (2020 - index / 50)
                                        + "-01-01T00:00:00Z\"},\"compare\":{\"aheadBy\":0,\"behindBy\":0}}")
                                .collect(Collectors.joining(","));
                answer = "{\"data\":{\"repository\":{\"refs\":{\"pageInfo\":{\"hasNextPage\":" + !second
                        + ",\"endCursor\":\"c1\"},\"nodes\":[" + nodes + "]}}}}";
            }
            byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        paged.start();
        try {
            BranchClient.BranchPage page = new BranchClient(
                            () -> Optional.of(TOKEN),
                            "http://127.0.0.1:" + paged.getAddress().getPort())
                    .branches(REPO, "main");

            assertEquals(
                    new Branch("zz-newest", Optional.of(new Branch.Gap(3, 1))),
                    page.branches().getFirst());
            assertEquals(100, page.branches().size());
            assertEquals("main", page.branches().getLast().name(), "the default branch is never left out");
            assertEquals(BranchClient.BranchPage.Cut.OLDER, page.cut());
            assertEquals(3, asked.size());
            assertTrue(asked.get(2).contains("b0: ref(qualifiedName"));
            assertTrue(asked.get(2).contains("branchProtectionRule"));
            assertFalse(asked.get(2).contains("$b1"), "only the branches without counts are compared");
        } finally {
            paged.stop(0);
        }
    }

    @Test
    void aBranchNameManyForksUseIsAskedAgainForTheClonesOwner() throws IOException {
        String stranger = "{\"number\":%d,\"title\":\"Theirs\",\"state\":\"OPEN\",\"baseRefName\":\"main\","
                + "\"headRefOid\":\"bbb\",\"headRepositoryOwner\":{\"login\":\"stranger\"}}";
        reply(
                "POST",
                "/graphql",
                200,
                "{\"data\":{\"repository\":{\"p0\":{\"nodes\":["
                        + IntStream.range(0, 5).mapToObj(stranger::formatted).collect(Collectors.joining(","))
                        + "]}}}}");
        reply("GET", "/repos/octocat/gh-luna/pulls", 200, """
                [{"number":3,"title":"Mine","state":"closed","merged_at":"2026-11-01T10:00:00Z","user":{"login":"octocat"},
                  "head":{"ref":"patch-1","sha":"ccc","user":{"login":"Octocat"}},"base":{"ref":"main"}}]""");

        List<BranchPull> pulls =
                client(Optional.of(TOKEN)).branchPulls(List.of(REPO), List.of("patch-1"), Set.of("octocat"));

        assertEquals(1, pulls.size());
        assertEquals(3, pulls.getFirst().number());
        assertEquals(WorkItem.State.MERGED, pulls.getFirst().state());
        assertEquals("Octocat", pulls.getFirst().headOwner());
    }
}
