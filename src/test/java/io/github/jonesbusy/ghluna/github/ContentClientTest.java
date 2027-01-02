package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.github.ContentClient.Extent;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real contents client against a local fake API: no network, no real token. */
class ContentClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String TREE_SHA = "fedcba9876543210fedcba9876543210fedcba98";
    private static final String HEAD = "GET /repos/octocat/gh-luna/commits?per_page=1";
    private static final String TREES = "GET /repos/octocat/gh-luna/git/trees/";
    private static final String ROOT = TREES + TREE_SHA;
    private static final String TREE = ROOT + "?recursive=1";
    private static final String README = "GET /repos/octocat/gh-luna/readme?ref=" + SHA;

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawPath()
                            + (exchange.getRequestURI().getRawQuery() == null
                                    ? ""
                                    : "?" + exchange.getRequestURI().getRawQuery());
            requests.add(key);
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private ContentClient client() {
        return new ContentClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String head() {
        return "[{\"sha\":\"" + SHA + "\",\"commit\":{\"tree\":{\"sha\":\"" + TREE_SHA + "\"}}}]";
    }

    private static String file(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return "{\"type\":\"file\",\"path\":\"README.md\",\"size\":" + bytes.length
                + ",\"encoding\":\"base64\",\"content\":\""
                + Base64.getMimeEncoder().encodeToString(bytes).replace("\r\n", "\\n") + "\"}";
    }

    @Test
    void blobResolvesSlashBranchThenPinsTheFile() throws IOException {
        String first = HEAD + "&sha=feature";
        String branch = first + "%2Fone";
        String contents = "GET /repos/octocat/gh-luna/contents/docs/a.md?ref=" + SHA;
        replies.put(first, new Reply(422, "{}"));
        replies.put(branch, new Reply(200, head()));
        replies.put(contents, new Reply(200, file("hello")));
        assertEquals(new ContentClient.Blob("docs/a.md", SHA, "hello"), client().blob(REPO, "feature/one/docs/a.md"));
        assertEquals(List.of(first, branch, contents), requests);
        replies.put(contents, new Reply(200, file("hello\0world")));
        assertThrows(IOException.class, () -> client().blob(REPO, "feature/one/docs/a.md"));
    }

    private static String codeFound(String fragment, String matches) throws IOException {
        return """
                {"total_count":120,"incomplete_results":false,"items":[
                  {"path":"src/App.java","url":"https://api.github.com/repositories/1/contents/src/App.java?ref=%s",
                   "html_url":"https://github.com/octocat/gh-luna/blob/%s/src/App.java",
                   "repository":{"full_name":"octocat/gh-luna"},
                   "text_matches":[{"property":"content","fragment":%s,"matches":%s}]},
                  {"path":"no-commit","url":"https://api.github.com/x","repository":{"full_name":"octocat/gh-luna"}}]}
                """.formatted(SHA, SHA, GitHubHttp.JSON.writeValueAsString(fragment), matches);
    }

    @Test
    void codeSearchGivesTheMatchingLinesAndTheCommitSearched() throws IOException {
        String path = "GET /search/code?q=App+repo%3Aoctocat%2Fgh-luna&per_page=50&page=";
        // Two matches on a line make one hit, and the offsets count the bytes of what comes before
        String fragment = "// é 🌙\r\nApp app = new App();\r\n\r\nApp.run();";
        String found = codeFound(
                fragment, "[{\"indices\":[12,15]},{\"indices\":[26,29]},{\"indices\":[36,39]},{\"indices\":[40,900]}]");
        replies.put(path + 1, new Reply(200, found));
        replies.put(path + 3, new Reply(200, found));

        CodeMatches matches = client().searchCode("App repo:octocat/gh-luna", 1);

        assertEquals(120, matches.total());
        assertTrue(matches.more());
        assertEquals(1, matches.files().size(), "a file without its commit cannot be opened");
        CodeMatches.File file = matches.files().getFirst();
        assertEquals(SHA, file.commit());
        assertEquals(REPO, file.repo());
        assertEquals(
                List.of("App app = new App();", "App.run();"),
                file.hits().stream().map(CodeMatches.Hit::line).toList());
        assertEquals(
                List.of(new CodeMatches.Range(0, 3), new CodeMatches.Range(14, 17)),
                file.hits().getFirst().ranges());
        assertEquals(
                5,
                file.hits()
                        .getLast()
                        .lineIn("one\ntwo\n// é 🌙\nApp app = new App();\n\nApp.run();\n")
                        .orElseThrow());
        assertTrue(file.hits().getLast().lineIn("something else").isEmpty());
        assertFalse(client().searchCode("App repo:octocat/gh-luna", 3).more());
    }

    @Test
    void aRefusedCodeSearchSaysWhy() {
        replies.put(
                "GET /search/code?q=%22&per_page=50&page=1",
                new Reply(422, "{\"message\":\"Validation Failed\",\"errors\":[{\"message\":\"cannot parse\"}]}"));
        IOException failure = assertThrows(IOException.class, () -> client().searchCode("\"", 1));
        assertEquals("GitHub cannot search for this: cannot parse", failure.getMessage());
    }

    /** What a read gave, in order. */
    private static final class Given implements ContentClient.Answers {
        private final List<ContentClient.Tree> trees = Collections.synchronizedList(new ArrayList<>());
        private final List<String> failures = Collections.synchronizedList(new ArrayList<>());
        private final List<Optional<ContentClient.Readme>> readmes = Collections.synchronizedList(new ArrayList<>());
        private final List<String> order = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void tree(ContentClient.Tree tree) {
            order.add("tree");
            trees.add(tree);
        }

        @Override
        public void treeFailure(Exception failure) {
            order.add("tree failure");
            failures.add(failure.getMessage());
        }

        @Override
        public void readme(Optional<ContentClient.Readme> readme) {
            order.add("readme");
            readmes.add(readme);
        }

        @Override
        public void readmeFailure(Exception failure) {
            order.add("readme failure");
            failures.add(failure.getMessage());
        }

        private List<Extent> extents() {
            return trees.stream().map(ContentClient.Tree::extent).toList();
        }
    }

    private Given read(Optional<String> ref, Optional<String> known, boolean blank) {
        Given given = new Given();
        client().read(REPO, ref, known, blank, given);
        return given;
    }

    private Given first() {
        return read(Optional.empty(), Optional.empty(), true);
    }

    private static String entry(String path, String type) {
        return "{\"path\":\"" + path + "\",\"type\":\"" + type + "\",\"sha\":\"sha-" + path + "\"}";
    }

    private static Reply tree(boolean truncated, String... entries) {
        return new Reply(200, "{\"truncated\":" + truncated + ",\"tree\":[" + String.join(",", entries) + "]}");
    }

    private void folder(String path, boolean recursive, Reply reply) {
        replies.put(TREES + "sha-" + path + (recursive ? "?recursive=1" : ""), reply);
    }

    @Test
    void theRootComesFirstThenEveryFileOfTheLastCommit() {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, entry("src", "tree"), entry("README.md", "blob"), entry("lib", "commit")));
        replies.put(
                TREE,
                tree(
                        false,
                        entry("src", "tree"),
                        entry("src/App.java", "blob"),
                        entry("README.md", "blob"),
                        entry("lib", "commit")));
        replies.put(README, new Reply(200, file("# gh-luna\n")));

        Given given = first();

        assertEquals(
                List.of(
                        new ContentClient.Tree(SHA, List.of("README.md"), List.of("src"), Extent.READING),
                        new ContentClient.Tree(SHA, List.of("src/App.java", "README.md"), List.of(), Extent.WHOLE)),
                given.trees);
        assertEquals(List.of(Optional.of(new ContentClient.Readme("README.md", "# gh-luna\n"))), given.readmes);
        assertEquals("tree", given.order.getFirst(), "the root names the commit the README opens at");
        assertEquals(4, requests.size());
    }

    @Test
    void aBranchWithASlashIsAskedAsAQuery() {
        replies.put(HEAD + "&sha=feat%2Fpicker", new Reply(200, head()));
        replies.put(TREE, tree(false, entry("a", "blob")));

        Given given = read(Optional.of("feat/picker"), Optional.empty(), false);

        assertEquals(List.of("a"), given.trees.getFirst().paths());
    }

    @Test
    void aTreeCutShortIsCompletedFromItsFoldersAndTheirsWhenTheyAreCutToo() {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, entry("big", "tree"), entry("small", "tree"), entry("pom.xml", "blob")));
        replies.put(TREE, tree(true, entry("big/a", "blob")));
        folder("small", true, tree(false, entry("s", "blob")));
        folder("big", true, tree(true, entry("a", "blob")));
        folder("big", false, tree(false, entry("a", "blob"), entry("deep", "tree")));
        folder("deep", true, tree(false, entry("d", "blob")));

        Given given = first();

        assertEquals(List.of(Extent.READING, Extent.READING, Extent.WHOLE), given.extents());
        assertEquals(List.of("big", "small"), given.trees.get(1).folders(), "the folders not read yet stay listed");
        assertEquals(
                Set.of("pom.xml", "small/s", "big/a", "big/deep/d"),
                Set.copyOf(given.trees.getLast().paths()));
        assertEquals(4, given.trees.getLast().paths().size(), "no file is listed twice");
    }

    @Test
    void aTreeWithTooManyFoldersStaysCutShortRatherThanSpendTheRateLimit() {
        String[] folders = IntStream.range(0, 5000)
                .mapToObj(index -> entry("f" + index, "tree"))
                .toArray(String[]::new);
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, folders));
        replies.put(TREE, tree(true, entry("f0/a", "blob")));

        Given given = first();

        assertEquals(Extent.CUT, given.trees.getLast().extent());
        assertEquals(List.of("f0/a"), given.trees.getLast().paths());
        assertTrue(requests.size() <= 5, "no folder is read: " + requests.size());
    }

    @Test
    void aFolderThatCannotBeReadLeavesWhatWasReadAsUnfinished() {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, entry("src", "tree"), entry("pom.xml", "blob")));
        replies.put(TREE, tree(true, entry("pom.xml", "blob")));
        folder("src", true, new Reply(403, "{\"message\":\"API rate limit exceeded\"}"));

        Given given = first();

        assertEquals(Extent.UNFINISHED, given.trees.getLast().extent());
        assertEquals(List.of("pom.xml"), given.trees.getLast().paths());
        assertEquals(List.of("src"), given.trees.getLast().folders());
    }

    @Test
    void theReadmeAndTheRootStayWhenTheWholeTreeCannotBeRead() {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, entry("pom.xml", "blob")));
        replies.put(TREE, new Reply(502, ""));
        replies.put(README, new Reply(200, file("# gh-luna\n")));

        Given given = first();

        assertEquals(List.of(Extent.READING, Extent.UNFINISHED), given.extents());
        assertEquals(List.of(), given.failures);
        assertTrue(given.readmes.getFirst().isPresent());
    }

    @Test
    void aReloadGivesOnlyTheLastTreeSoTheOneOnScreenNeverShrinks() {
        replies.put(HEAD, new Reply(200, head()));
        replies.put(ROOT, tree(false, entry("src", "tree")));
        replies.put(TREE, tree(true, entry("src/a", "blob")));
        folder("src", true, tree(false, entry("a", "blob"), entry("b", "blob")));

        Given given = read(Optional.empty(), Optional.of("another commit"), false);

        assertEquals(List.of(Extent.WHOLE), given.extents());
        assertEquals(List.of("tree", "readme"), given.order);
    }

    @Test
    void aBranchThatHasNotMovedIsNotListedAgain() {
        replies.put(HEAD, new Reply(200, head()));

        Given given = read(Optional.empty(), Optional.of(SHA), false);

        assertEquals(List.of("readme"), given.order);
        assertEquals(List.of(HEAD, README), requests);
    }

    @Test
    void anEmptyRepositoryAndAnUnknownBranchAreSaidInWords() {
        replies.put(HEAD, new Reply(409, "{\"message\":\"Git Repository is empty.\"}"));

        assertEquals(List.of("The repository is empty: it has no files yet"), first().failures);
        assertEquals(
                List.of("No branch or tag named gone"), read(Optional.of("gone"), Optional.empty(), true).failures);
    }

    @Test
    void aFileIsReadAtTheCommitWithItsPathEncoded() throws IOException {
        replies.put(
                "GET /repos/octocat/gh-luna/contents/docs/read%20me.md?ref=" + SHA,
                new Reply(200, file("# Title\r\nText\r\n")));

        assertEquals("# Title\nText\n", client().file(REPO, "docs/read me.md", SHA));
    }

    @Test
    void aFileTooLargeABinaryFileALinkAndAFolderAreRefused() {
        String path = "GET /repos/octocat/gh-luna/contents/big.bin?ref=" + SHA;
        replies.put(
                path, new Reply(200, "{\"type\":\"file\",\"size\":5242880,\"encoding\":\"none\",\"content\":\"\"}"));
        assertEquals(
                "Too large to show here (5120 KB)",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, file("a\u0000b")));
        assertEquals(
                "A binary file: nothing to show",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, "{\"type\":\"symlink\",\"target\":\"../other\"}"));
        assertEquals(
                "A link to ../other: nothing to show",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());

        replies.put(path, new Reply(200, "[]"));
        assertEquals(
                "big.bin is a folder",
                assertThrows(IOException.class, () -> client().file(REPO, "big.bin", SHA))
                        .getMessage());
    }

    @Test
    void theBlameOfAFileAtTheCommitNamesEachRangeWithItsAuthorsLogin() throws IOException {
        replies.put("POST /graphql", new Reply(200, """
                        {"data":{"repository":{"object":{"blame":{"ranges":[
                         {"startingLine":1,"endingLine":3,"commit":{"oid":"%s","messageHeadline":"first",
                          "authoredDate":"2026-12-01T10:00:00Z","author":{"name":"Alice A.","user":{"login":"alice"}}}},
                         {"startingLine":4,"endingLine":4,"commit":{"oid":"%s","messageHeadline":"second",
                          "authoredDate":"2026-12-10T10:00:00Z","author":{"name":"Bob B.","user":null}}}]}}}}}
                        """.formatted(SHA, TREE_SHA)));

        Blame blame = client().blame(REPO, "README.md", SHA);

        assertEquals(2, blame.ranges().size());
        assertEquals("alice", blame.at(2).orElseThrow().commit().author());
        assertEquals("Bob B.", blame.at(4).orElseThrow().commit().author());
        assertEquals(TREE_SHA, blame.at(4).orElseThrow().commit().sha());
    }

    @Test
    void aBlameGitHubRefusesIsAnError() {
        replies.put("POST /graphql", new Reply(200, "{\"errors\":[{\"message\":\"Could not resolve file\"}]}"));

        IOException failure = assertThrows(IOException.class, () -> client().blame(REPO, "gone.md", SHA));

        assertEquals("Could not resolve file", failure.getMessage());
    }

    @Test
    void theTokenNeverAppearsInAFailure() {
        replies.put(HEAD, new Reply(500, "{\"message\":\"boom\"}"));

        List<String> failures = first().failures;

        assertEquals(1, failures.size());
        assertFalse(failures.getFirst().contains(TOKEN.value()));
    }
}
