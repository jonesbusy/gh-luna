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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real notifications client against a local fake API: no network, no real token. */
class NotificationsClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final String ALL = "GET /notifications?all=true&is_done=false&per_page=50";
    private static final String UNREAD = "GET /notifications?all=false&is_done=false&per_page=50";

    private record Reply(int status, String body) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}"));
            byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reply.status(), bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private NotificationsClient client() {
        return new NotificationsClient(
                () -> Optional.of(TOKEN),
                "http://127.0.0.1:" + server.getAddress().getPort());
    }

    private static final String THREADS = """
            [
             {"id":"101","unread":true,"reason":"review_requested","updated_at":"2026-12-12T10:00:00Z",
              "subject":{"title":"Add the inbox","type":"PullRequest",
                "url":"https://api.github.com/repos/octocat/gh-luna/pulls/42"},
              "repository":{"full_name":"octocat/gh-luna"}},
             {"id":"102","unread":false,"reason":"mention","updated_at":"2026-12-11T10:00:00Z",
              "subject":{"title":"Shell is slow","type":"Issue",
                "url":"https://api.github.com/repos/octocat/dotfiles/issues/7"},
              "repository":{"full_name":"octocat/dotfiles"}},
             {"id":"103","unread":true,"reason":"subscribed","updated_at":"2026-12-10T10:00:00Z",
              "subject":{"title":"v1.2.0","type":"Release",
                "url":"https://api.github.com/repos/octocat/gh-luna/releases/486062830"},
              "repository":{"full_name":"octocat/gh-luna"}},
             {"id":"104","unread":true,"reason":"ci_activity","updated_at":"2026-12-09T10:00:00Z",
              "subject":{"title":"CI failed on main","type":"CheckSuite","url":null},
              "repository":{"full_name":"octocat/gh-luna"}},
             {"id":"105","unread":true,"reason":"subscribed","updated_at":"2026-12-09T10:00:00Z",
              "subject":{"title":"Fix typo","type":"Commit",
                "url":"https://api.github.com/repos/octocat/gh-luna/commits/abc123"},
              "repository":{"full_name":"octocat/gh-luna"}},
             {"id":"106","unread":true,"reason":"mention","subject":{"title":"No repository"}}
            ]
            """;

    @Test
    void listsEveryThreadWithItsNumberAndPage() throws IOException {
        replies.put(ALL, new Reply(200, THREADS));

        List<Notification> threads = client().list(true);

        assertEquals(5, threads.size());
        Notification pull = threads.get(0);
        assertEquals("101", pull.id());
        assertEquals(new RepoRef("octocat", "gh-luna"), pull.repo());
        assertEquals(Notification.Subject.PULL_REQUEST, pull.subject());
        assertEquals(OptionalInt.of(42), pull.number());
        assertEquals("Add the inbox", pull.title());
        assertEquals("review", pull.reasonWord());
        assertTrue(pull.unread());
        assertTrue(pull.openable());
        assertEquals(Instant.parse("2026-12-12T10:00:00Z"), pull.updatedAt());
        assertEquals("https://github.com/octocat/gh-luna/pull/42", pull.url());

        Notification issue = threads.get(1);
        assertEquals(OptionalInt.of(7), issue.number());
        assertFalse(issue.unread());
        assertEquals("https://github.com/octocat/dotfiles/issues/7", issue.url());

        Notification release = threads.get(2);
        assertEquals(Notification.Subject.RELEASE, release.subject());
        assertTrue(release.number().isEmpty());
        assertEquals(OptionalLong.of(486062830), release.release());
        assertTrue(release.openable());
        assertEquals("https://github.com/octocat/gh-luna/releases", release.url());

        assertEquals(Notification.Subject.CHECK_SUITE, threads.get(3).subject());
        assertEquals(
                "https://github.com/octocat/gh-luna/actions", threads.get(3).url());
        assertEquals(
                "https://github.com/octocat/gh-luna/commit/abc123",
                threads.get(4).url());
    }

    private static Notification alertThread(String type, String url) throws IOException {
        return NotificationsClient.notification(
                        GitHubHttp.JSON.readTree("""
                        {"id": "9", "repository": {"full_name": "octocat/gh-luna"}, "unread": true,
                         "subject": {"type": "%s", "title": "An alert", "url": %s}, "reason": "security_alert"}
                        """.formatted(type, url == null ? "null" : "\"" + url + "\"")))
                .orElseThrow();
    }

    @Test
    void aSecurityThreadNamesItsKindAndTheAlertItsLinkNames() throws IOException {
        Notification dependabot = alertThread(
                "RepositoryVulnerabilityAlert", "https://api.github.com/repos/octocat/gh-luna/dependabot/alerts/12");
        assertEquals(Notification.Subject.ALERT, dependabot.subject());
        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.DEPENDABOT, Optional.of("12"))),
                dependabot.alert());
        assertEquals("https://github.com/octocat/gh-luna/security/dependabot/12", dependabot.url());
        assertTrue(dependabot.openable());

        // GitHub often gives a Dependabot thread no link: the kind alone
        Notification digest = alertThread("RepositoryDependabotAlertsThread", null);
        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.DEPENDABOT, Optional.empty())), digest.alert());
        assertEquals("https://github.com/octocat/gh-luna/security", digest.url());
        assertTrue(digest.openable());

        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.CODE_SCANNING, Optional.of("7"))),
                alertThread("CodeScanningAlert", "https://api.github.com/repos/octocat/gh-luna/code-scanning/alerts/7")
                        .alert());
        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.SECRET_SCANNING, Optional.of("3"))),
                alertThread(
                                "SecretScanningAlert",
                                "https://api.github.com/repos/octocat/gh-luna/secret-scanning/alerts/3")
                        .alert());
        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.ADVISORIES, Optional.of("GHSA-abcd-efgh-ijkl"))),
                alertThread(
                                "RepositoryAdvisory",
                                "https://api.github.com/repos/octocat/gh-luna/security-advisories/GHSA-abcd-efgh-ijkl")
                        .alert());
        // One of GitHub's global advisories is about no alert of the repository
        Notification global = alertThread("SecurityAdvisory", "https://api.github.com/advisories/GHSA-abcd-efgh-ijkl");
        assertEquals(Optional.empty(), global.alert());
        assertFalse(global.openable());
        // A link of another kind than the thread's names no alert of it
        assertEquals(
                Optional.of(new Notification.AlertLink(SecurityKind.CODE_SCANNING, Optional.empty())),
                alertThread("CodeScanningAlert", "https://api.github.com/repos/octocat/gh-luna/dependabot/alerts/7")
                        .alert());
    }

    @Test
    void unreadOnlyAsksWithoutTheReadOnes() throws IOException {
        replies.put(UNREAD, new Reply(200, "[]"));
        assertTrue(client().list(false).isEmpty());
        assertEquals(List.of(UNREAD), requests);
    }

    @Test
    void aTokenWithoutTheScopeIsToldWhatToUse() {
        replies.put(ALL, new Reply(403, "{\"message\":\"Resource not accessible by personal access token\"}"));

        NotificationsClient.InboxRefused refused =
                assertThrows(NotificationsClient.InboxRefused.class, () -> client().list(true));

        assertTrue(refused.getMessage().contains("Resource not accessible"), refused.getMessage());
        assertTrue(refused.getMessage().contains("classic token"), refused.getMessage());
        assertTrue(refused.getMessage().contains("gh auth refresh -s notifications"), refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void theThreeChangesCallTheirEndpoints() throws IOException {
        replies.put("PATCH /notifications/threads/101", new Reply(205, ""));
        replies.put("DELETE /notifications/threads/101", new Reply(204, ""));
        replies.put("DELETE /notifications/threads/101/subscription", new Reply(204, ""));

        client().markRead("101");
        client().markDone("101");
        client().unsubscribe("101");

        assertEquals(
                List.of(
                        "PATCH /notifications/threads/101",
                        "DELETE /notifications/threads/101",
                        "DELETE /notifications/threads/101/subscription"),
                requests);
    }

    @Test
    void aChangeGitHubRefusesSaysWhy() {
        replies.put("DELETE /notifications/threads/101", new Reply(403, "{\"message\":\"Forbidden\"}"));
        IOException failure = assertThrows(IOException.class, () -> client().markDone("101"));
        assertEquals("Forbidden", failure.getMessage());
    }

    @Test
    void aThreadIdThatIsNotANumberIsNeverSent() {
        assertThrows(IOException.class, () -> client().markDone("../user"));
        assertTrue(requests.isEmpty());
    }
}
