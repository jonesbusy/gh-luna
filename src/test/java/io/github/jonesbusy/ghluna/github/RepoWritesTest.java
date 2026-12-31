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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Forking a repository and deleting a fork, against a local fake API: no network, no real token. */
class RepoWritesTest {

    private static final Token TOKEN = new Token("fake-test-token", "GH_TOKEN");
    private static final RepoRef UPSTREAM = new RepoRef("jenkinsci", "plugin");
    private static final RepoRef FORK = new RepoRef("octocat", "plugin");

    private HttpServer server;
    private final Map<String, String> replies = new HashMap<>();
    private final Map<String, Integer> statuses = new HashMap<>();
    private final List<String> asked = new ArrayList<>();
    private final List<String> bodies = new ArrayList<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key =
                    exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            asked.add(key);
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            String body = replies.getOrDefault(key, "{\"message\":\"Not Found\"}");
            int status = statuses.getOrDefault(key, replies.containsKey(key) ? 200 : 404);
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
            if (status != 204) {
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            } else {
                exchange.close();
            }
        });
        server.start();
        replies.put("GET /repos/jenkinsci/plugin/forks", "[]");
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private RepoInfoClient client() {
        return new RepoInfoClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static String repo(String owner, String name, boolean fork) {
        return """
                {"full_name":"%1$s/%2$s","name":"%2$s","fork":%3$s,"owner":{"login":"%1$s"}}""".formatted(owner, name, fork);
    }

    private static String watching(String state, boolean can) {
        return """
                {"data":{"repository":{"id":"R_1","viewerSubscription":"%s","viewerCanSubscribe":%s}}}""".formatted(state, can);
    }

    @Test
    void watchingReadsHowTheUserWatchesTheRepository() throws IOException {
        replies.put("POST /graphql", watching("IGNORED", true));
        assertEquals(Optional.of(Subscription.IGNORED), client().watching(UPSTREAM));
        assertTrue(bodies.getFirst().contains("viewerSubscription"), bodies.getFirst());
        assertTrue(bodies.getFirst().contains("\"owner\":\"jenkinsci\""), bodies.getFirst());
    }

    @Test
    void aNullWatchStateIsReadAsNoState() throws IOException {
        replies.put(
                "POST /graphql",
                "{\"data\":{\"repository\":{\"id\":\"R_1\",\"viewerSubscription\":null,\"viewerCanSubscribe\":true}}}");
        assertEquals(Optional.empty(), client().watching(UPSTREAM));
    }

    @Test
    void watchReadsTheRepositoryThenUpdatesItsSubscriptionByItsId() throws IOException {
        replies.put("POST /graphql", watching("UNSUBSCRIBED", true));
        client().watch(UPSTREAM, Subscription.SUBSCRIBED);
        assertEquals(List.of("POST /graphql", "POST /graphql"), asked);
        String mutation = bodies.getLast();
        assertTrue(mutation.contains("updateSubscription(input: {subscribableId: $id, state: $state})"), mutation);
        assertTrue(mutation.contains("\"id\":\"R_1\""), mutation);
        assertTrue(mutation.contains("\"state\":\"SUBSCRIBED\""), mutation);
    }

    @Test
    void aWatchTheUserAlreadyHasIsReportedWithoutAChange() {
        replies.put("POST /graphql", watching("IGNORED", true));
        IOException refused = assertThrows(IOException.class, () -> client().watch(UPSTREAM, Subscription.IGNORED));
        assertEquals("You already have jenkinsci/plugin on Ignore", refused.getMessage());
        assertEquals(List.of("POST /graphql"), asked);
    }

    @Test
    void aRepositoryGitHubDoesNotLetTheUserWatchIsRefusedBeforeAnyChange() {
        replies.put("POST /graphql", watching("UNSUBSCRIBED", false));
        IOException refused = assertThrows(IOException.class, () -> client().watch(UPSTREAM, Subscription.SUBSCRIBED));
        assertEquals("GitHub does not let you watch jenkinsci/plugin", refused.getMessage());
        assertEquals(List.of("POST /graphql"), asked);
    }

    @Test
    void aRefusedWatchSaysWhatGitHubSaid() {
        replies.put("POST /graphql", "{\"errors\":[{\"message\":\"Could not resolve to a Repository\"}]}");
        IOException refused = assertThrows(IOException.class, () -> client().watching(UPSTREAM));
        assertEquals("Could not resolve to a Repository", refused.getMessage());
    }

    @Test
    void forksIntoThePersonalAccountWithoutNamingIt() throws IOException {
        replies.put("POST /repos/jenkinsci/plugin/forks", repo("octocat", "plugin", true));
        statuses.put("POST /repos/jenkinsci/plugin/forks", 202);

        assertEquals(FORK, client().createFork(UPSTREAM, "octocat", false));

        assertEquals("{}", bodies.get(asked.indexOf("POST /repos/jenkinsci/plugin/forks")));
    }

    @Test
    void forksIntoAnOrganisationByName() throws IOException {
        replies.put("POST /repos/jenkinsci/plugin/forks", repo("my-org", "plugin", true));
        statuses.put("POST /repos/jenkinsci/plugin/forks", 202);

        assertEquals(new RepoRef("my-org", "plugin"), client().createFork(UPSTREAM, "my-org", true));

        assertEquals("{\"organization\":\"my-org\"}", bodies.get(asked.indexOf("POST /repos/jenkinsci/plugin/forks")));
    }

    @Test
    void aRepositoryOfTheSameNameStopsTheForkBeforeAnythingIsWritten() {
        replies.put("GET /repos/octocat/plugin", repo("octocat", "plugin", true));

        IOException refused = assertThrows(IOException.class, () -> client().createFork(UPSTREAM, "octocat", false));

        assertTrue(refused.getMessage().contains("octocat/plugin already exists"), refused.getMessage());
        assertFalse(asked.contains("POST /repos/jenkinsci/plugin/forks"));
    }

    @Test
    void aForkUnderAnotherNameStopsTheForkToo() {
        replies.put("GET /repos/jenkinsci/plugin/forks", "[" + repo("octocat", "plugin-old", true) + "]");

        IOException refused = assertThrows(IOException.class, () -> client().createFork(UPSTREAM, "octocat", false));

        assertTrue(refused.getMessage().contains("octocat/plugin-old"), refused.getMessage());
        assertFalse(asked.contains("POST /repos/jenkinsci/plugin/forks"));
    }

    @Test
    void aForkIntoItsOwnOwnerIsRefused() {
        assertThrows(IOException.class, () -> client().createFork(UPSTREAM, "jenkinsci", true));
        assertTrue(asked.isEmpty());
    }

    @Test
    void deletesTheUsersOwnFork() throws IOException {
        replies.put("GET /repos/octocat/plugin", repo("octocat", "plugin", true));
        statuses.put("DELETE /repos/octocat/plugin", 204);
        replies.put("DELETE /repos/octocat/plugin", "");

        client().deleteFork(FORK, "octocat");

        assertTrue(asked.contains("DELETE /repos/octocat/plugin"));
    }

    @Test
    void neverDeletesARepositoryThatIsNotAFork() {
        replies.put("GET /repos/octocat/plugin", repo("octocat", "plugin", false));

        IOException refused = assertThrows(IOException.class, () -> client().deleteFork(FORK, "octocat"));

        assertTrue(refused.getMessage().contains("not a fork"), refused.getMessage());
        assertFalse(asked.contains("DELETE /repos/octocat/plugin"));
    }

    @Test
    void neverDeletesSomeoneElsesFork() {
        replies.put("GET /repos/octocat/plugin", repo("octocat", "plugin", true));

        IOException refused = assertThrows(IOException.class, () -> client().deleteFork(FORK, "someone"));

        assertTrue(refused.getMessage().contains("not yours"), refused.getMessage());
        assertFalse(asked.contains("DELETE /repos/octocat/plugin"));
    }

    @Test
    void aMissingScopeSaysHowToGetIt() {
        replies.put("GET /repos/octocat/plugin", repo("octocat", "plugin", true));
        replies.put("DELETE /repos/octocat/plugin", "{\"message\":\"Must have admin rights to Repository.\"}");
        statuses.put("DELETE /repos/octocat/plugin", 403);

        IOException refused = assertThrows(IOException.class, () -> client().deleteFork(FORK, "octocat"));

        assertTrue(refused.getMessage().contains("delete_repo"), refused.getMessage());
        assertFalse(refused.getMessage().contains("fake-test-token"));
    }

    @Test
    void topicsAreReadFromTheirOwnEndpoint() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\",\"jenkins\"]}");
        assertEquals(List.of("java", "jenkins"), client().topics(UPSTREAM));
    }

    @Test
    void addingATopicReadsThemAgainThenSendsTheWholeList() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\"]}");
        replies.put("PUT /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\",\"tui\"]}");

        assertEquals(List.of("java", "tui"), client().changeTopic(UPSTREAM, "tui", true));

        assertEquals(List.of("GET /repos/jenkinsci/plugin/topics", "PUT /repos/jenkinsci/plugin/topics"), asked);
        assertEquals("{\"names\":[\"java\",\"tui\"]}", bodies.getLast());
    }

    @Test
    void removingATopicKeepsTheOthersAsGitHubHasThemNow() throws IOException {
        // Someone added "ci" since the popup read the topics: it stays
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\",\"ci\",\"tui\"]}");
        replies.put("PUT /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\",\"ci\"]}");

        assertEquals(List.of("java", "ci"), client().changeTopic(UPSTREAM, "tui", false));

        assertEquals("{\"names\":[\"java\",\"ci\"]}", bodies.getLast());
    }

    @Test
    void aTopicAlreadyThereOrAlreadyGoneIsReportedWithoutAChange() {
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[\"java\"]}");

        IOException present = assertThrows(IOException.class, () -> client().changeTopic(UPSTREAM, "java", true));
        IOException gone = assertThrows(IOException.class, () -> client().changeTopic(UPSTREAM, "tui", false));

        assertEquals("jenkinsci/plugin already has the topic java", present.getMessage());
        assertEquals("jenkinsci/plugin no longer has the topic tui", gone.getMessage());
        assertFalse(asked.contains("PUT /repos/jenkinsci/plugin/topics"));
    }

    @Test
    void aTopicPastGitHubsLimitIsRefusedBeforeAnyChange() {
        String twenty = IntStream.range(0, RepoInfoClient.TOPIC_LIMIT)
                .mapToObj(index -> "\"t" + index + "\"")
                .collect(Collectors.joining(","));
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[" + twenty + "]}");

        IOException refused = assertThrows(IOException.class, () -> client().changeTopic(UPSTREAM, "tui", true));

        assertTrue(refused.getMessage().contains("the most GitHub allows"), refused.getMessage());
        assertFalse(asked.contains("PUT /repos/jenkinsci/plugin/topics"));
    }

    @Test
    void aRefusedTopicChangeSaysItNeedsAdminRights() {
        replies.put("GET /repos/jenkinsci/plugin/topics", "{\"names\":[]}");
        replies.put("PUT /repos/jenkinsci/plugin/topics", "{\"message\":\"Resource not accessible\"}");
        statuses.put("PUT /repos/jenkinsci/plugin/topics", 403);

        IOException refused = assertThrows(IOException.class, () -> client().changeTopic(UPSTREAM, "tui", true));

        assertEquals(
                "GitHub refused to change the topics of jenkinsci/plugin: it needs admin rights on the repository",
                refused.getMessage());
    }

    private static final String SETTINGS = """
            {"description":"A plugin","archived":false,"permissions":{"admin":true},
             "allow_merge_commit":true,"allow_squash_merge":true,"allow_rebase_merge":false,"allow_auto_merge":true,
             "allow_update_branch":false,"delete_branch_on_merge":false,
             "merge_commit_title":"MERGE_MESSAGE","merge_commit_message":"PR_TITLE",
             "squash_merge_commit_title":"PR_TITLE","squash_merge_commit_message":"PR_BODY"}""";

    @Test
    void theSettingsAreReadFromTheRepository() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin", SETTINGS);
        assertEquals(
                new RepoSettings(
                        "A plugin",
                        Optional.of(new RepoSettings.Merge(
                                Set.of(
                                        RepoSettings.Flag.MERGE_COMMITS,
                                        RepoSettings.Flag.SQUASH,
                                        RepoSettings.Flag.AUTO_MERGE),
                                Map.of(
                                        MergeMethod.MERGE,
                                        CommitText.MERGE_DEFAULT,
                                        MergeMethod.SQUASH,
                                        CommitText.SQUASH_DESCRIPTION))),
                        true,
                        false),
                client().settings(UPSTREAM));
    }

    @Test
    void theMergeSettingsAreUnknownToAUserWhoCannotPush() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin", "{\"description\":null,\"permissions\":{\"admin\":false}}");
        assertEquals(new RepoSettings("", Optional.empty(), false, false), client().settings(UPSTREAM));
    }

    @Test
    void onlyTheSettingsThatChangedAreSent() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin", SETTINGS);
        replies.put("PATCH /repos/jenkinsci/plugin", SETTINGS);
        RepoSettings before = client().settings(UPSTREAM);
        RepoSettings after = before.withDescription("Better")
                .toggled(RepoSettings.Flag.MERGE_COMMITS)
                .toggled(RepoSettings.Flag.DELETE_BRANCH)
                .withNextMessage(MergeMethod.SQUASH);

        assertEquals(before, client().changeSettings(UPSTREAM, after.since(before)), "GitHub's answer is what counts");

        assertEquals(
                "{\"description\":\"Better\",\"allow_merge_commit\":false,\"delete_branch_on_merge\":true,"
                        + "\"squash_merge_commit_title\":\"COMMIT_OR_PR_TITLE\","
                        + "\"squash_merge_commit_message\":\"COMMIT_MESSAGES\"}",
                bodies.getLast());
    }

    @Test
    void theMessageOfAMethodNoLongerAllowedIsNotSent() throws IOException {
        replies.put("GET /repos/jenkinsci/plugin", SETTINGS);
        RepoSettings before = client().settings(UPSTREAM);
        RepoSettings.Changes changes = before.withNextMessage(MergeMethod.SQUASH)
                .toggled(RepoSettings.Flag.SQUASH)
                .since(before);
        assertEquals(List.of(), changes.messages());
        assertEquals(Map.of(RepoSettings.Flag.SQUASH, false), changes.flags());
        assertTrue(before.toggled(RepoSettings.Flag.SQUASH)
                .toggled(RepoSettings.Flag.SQUASH)
                .since(before)
                .isEmpty());
    }

    @Test
    void refusedSettingsSayTheyNeedAdminRights() {
        replies.put("PATCH /repos/jenkinsci/plugin", "{\"message\":\"Must have admin rights to Repository.\"}");
        statuses.put("PATCH /repos/jenkinsci/plugin", 403);
        RepoSettings.Changes changes = new RepoSettings.Changes(Optional.of(""), Map.of(), List.of());

        IOException refused = assertThrows(IOException.class, () -> client().changeSettings(UPSTREAM, changes));

        assertEquals(
                "GitHub refused to change the settings of jenkinsci/plugin: it needs admin rights on the repository",
                refused.getMessage());
        assertEquals("{\"description\":\"\"}", bodies.getLast());
    }
}
