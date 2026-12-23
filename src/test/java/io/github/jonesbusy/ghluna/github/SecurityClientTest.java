package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runs the real security client against a local fake API: no network, no real token. */
class SecurityClientTest {

    private static final Token TOKEN = new Token("fake-test-token", "test");
    private static final RepoRef REPO = new RepoRef("octocat", "gh-luna");
    private static final String ALERTS = "GET /repos/octocat/gh-luna/dependabot/alerts?state=open&per_page=100";

    private record Reply(int status, String body, Map<String, String> headers) {}

    private HttpServer server;
    private final Map<String, Reply> replies = new HashMap<>();
    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<String> bodies = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            String key = exchange.getRequestMethod() + " " + exchange.getRequestURI();
            requests.add(key);
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            Reply reply = replies.getOrDefault(key, new Reply(404, "{\"message\":\"Not Found\"}", Map.of()));
            reply.headers()
                    .forEach((name, value) -> exchange.getResponseHeaders().add(name, value));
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

    private String endpoint() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private SecurityClient client() {
        return new SecurityClient(() -> Optional.of(TOKEN), endpoint());
    }

    private void reply(String request, int status, String body) {
        replies.put(request, new Reply(status, body, Map.of()));
    }

    private static String alert(int number, String severity, String name) {
        return """
                {"number": %d, "state": "open", "html_url": "https://github.com/octocat/gh-luna/security/dependabot/%d",
                 "created_at": "2026-11-01T10:00:00Z",
                 "dependency": {"package": {"ecosystem": "npm", "name": "%s"},
                                "manifest_path": "web/package-lock.json", "scope": "runtime"},
                 "security_advisory": {"ghsa_id": "GHSA-p6mc-m468-83gw", "cve_id": "CVE-2020-8203",
                   "summary": "Prototype Pollution in %s", "description": "### Impact\\nBad.",
                   "severity": "high",
                   "cvss": {"score": 7.4, "vector_string": "CVSS:3.1/AV:N"},
                   "cvss_severities": {"cvss_v3": {"score": 7.4, "vector_string": "CVSS:3.1/AV:N"},
                                       "cvss_v4": {"score": 0.0, "vector_string": null}}},
                 "security_vulnerability": {"severity": "%s", "vulnerable_version_range": "< 4.17.21",
                   "first_patched_version": {"identifier": "4.17.21"}}}
                """.formatted(number, number, name, name, severity);
    }

    @Test
    void readsAnAlertWithItsAdvisoryVersionsAndCvss() throws IOException {
        reply(ALERTS, 200, "[" + alert(5, "critical", "lodash") + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.DEPENDABOT);
        assertFalse(listed.more());
        DependabotAlert alert =
                assertInstanceOf(DependabotAlert.class, listed.alerts().getFirst());
        assertEquals(5, alert.number());
        assertEquals(AlertSeverity.CRITICAL, alert.severity());
        assertEquals("lodash", alert.packageName());
        assertEquals("npm", alert.ecosystem());
        assertEquals("web/package-lock.json", alert.manifest());
        assertEquals("runtime", alert.scope());
        assertEquals("Prototype Pollution in lodash", alert.summary());
        assertEquals("GHSA-p6mc-m468-83gw", alert.ghsaId());
        assertEquals(Optional.of("CVE-2020-8203"), alert.cveId());
        assertEquals("< 4.17.21", alert.vulnerableRange());
        assertEquals(Optional.of("4.17.21"), alert.patchedVersion());
        assertEquals(Optional.of(new DependabotAlert.Cvss(7.4, "CVSS:3.1/AV:N")), alert.cvss());
        assertEquals(Instant.parse("2026-11-01T10:00:00Z"), alert.createdAt());
        assertEquals("https://github.com/octocat/gh-luna/security/dependabot/5", alert.url());
    }

    @Test
    void anAlertWithNoPatchNoCveAndNoCvssKeepsThemEmpty() {
        DependabotAlert alert = SecurityClient.dependabotAlert(GitHubHttp.JSON.createObjectNode());
        assertEquals(AlertSeverity.UNKNOWN, alert.severity());
        assertEquals(Optional.empty(), alert.patchedVersion());
        assertEquals(Optional.empty(), alert.cveId());
        assertEquals(Optional.empty(), alert.cvss());
        assertEquals(Instant.EPOCH, alert.createdAt());
    }

    @Test
    void followsTheNextPageByItsCursor() throws IOException {
        String next = "/repositories/1/dependabot/alerts?state=open&per_page=100&after=Y3Vyc29y";
        replies.put(
                ALERTS,
                new Reply(
                        200,
                        "[" + alert(5, "high", "lodash") + "]",
                        Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"")));
        reply("GET " + next, 200, "[" + alert(4, "low", "minimist") + "]");
        SecurityClient.Listed listed = client().dependabotAlerts(REPO);
        assertEquals(
                List.of(5, 4),
                listed.alerts().stream().map(SecurityAlert::number).toList());
        assertFalse(listed.more());
    }

    @Test
    void aNextPageElsewhereIsNotFollowedSoTheTokenStaysWithGitHub() {
        assertEquals(
                Optional.empty(),
                client().nextPage("<https://example.com/repositories/1/dependabot/alerts?after=x>; rel=\"next\""));
        assertEquals(
                Optional.of("/repositories/1/dependabot/alerts?after=x"),
                client().nextPage("<" + endpoint() + "/repositories/1/dependabot/alerts?after=x>; rel=\"next\""));
        assertEquals(Optional.empty(), client().nextPage("<" + endpoint() + "/x?before=y>; rel=\"prev\""));
    }

    @Test
    void stopsAfterTheLastPageItReadsAndSaysThereIsMore() throws IOException {
        String next = "/repositories/1/dependabot/alerts?after=again";
        Map<String, String> link = Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"");
        replies.put(ALERTS, new Reply(200, "[" + alert(1, "low", "a") + "]", link));
        replies.put("GET " + next, new Reply(200, "[" + alert(2, "low", "b") + "]", link));
        SecurityClient.Listed listed = client().dependabotAlerts(REPO);
        assertTrue(listed.more());
        assertEquals(SecurityClient.MAX_PAGES, requests.size());
    }

    @Test
    void alertsTurnedOffSayHowToTurnThemOn() {
        reply(ALERTS, 403, "{\"message\":\"Dependabot alerts are disabled for this repository.\"}");
        IOException refused = assertThrows(IOException.class, () -> client().dependabotAlerts(REPO));
        assertEquals(
                "Dependabot alerts are disabled for this repository. Turn them on in the repository's security"
                        + " settings on GitHub.",
                refused.getMessage());
    }

    @Test
    void aClassicTokenWithoutTheScopeIsToldWhichOneItNeeds() {
        replies.put(
                ALERTS,
                new Reply(
                        403,
                        "{\"message\":\"Resource not accessible by personal access token\"}",
                        Map.of("X-OAuth-Scopes", "read:org, public_repo")));
        IOException refused = assertThrows(IOException.class, () -> client().dependabotAlerts(REPO));
        assertEquals(
                "The token cannot read Dependabot alerts: it needs the security_events scope (with gh: gh auth"
                        + " refresh -s security_events)",
                refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void anotherRefusalNamesTheScopeThePermissionAndTheAccess() {
        reply(ALERTS, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        IOException refused = assertThrows(IOException.class, () -> client().dependabotAlerts(REPO));
        assertTrue(refused.getMessage().contains("Resource not accessible by personal access token"));
        assertTrue(refused.getMessage().contains("security_events scope"));
        assertTrue(refused.getMessage().contains("\"Dependabot alerts\" read permission"));
    }

    @Test
    void notFoundSaysWhatIsNeededToSeeThem() {
        IOException refused = assertThrows(IOException.class, () -> client().dependabotAlerts(REPO));
        assertTrue(refused.getMessage().startsWith("GitHub shows no Dependabot alerts here (HTTP 404)"));
    }

    private DependabotAlert lodash() throws IOException {
        reply(ALERTS, 200, "[" + alert(5, "high", "lodash") + "]");
        return (DependabotAlert) client().dependabotAlerts(REPO).alerts().getFirst();
    }

    @Test
    void theFixingPullRequestIsTheOneGitHubLinksToTheAlert() throws IOException {
        DependabotAlert alert = lodash();
        reply("POST /graphql", 200, """
                {"data": {"repository": {"vulnerabilityAlert": {"dependabotUpdate": {
                  "pullRequest": {"number": 77, "title": "Bump lodash from 4.17.15 to 4.17.21", "state": "OPEN",
                                  "url": "https://github.com/octocat/gh-luna/pull/77"},
                  "error": null}}}}}
                """);
        FixingPull fix = client().fixingPull(REPO, alert);
        assertEquals(
                Optional.of(new FixingPull.Pull(
                        77,
                        "Bump lodash from 4.17.15 to 4.17.21",
                        "open",
                        "https://github.com/octocat/gh-luna/pull/77")),
                fix.pull());
        assertFalse(fix.searched());
        assertTrue(bodies.getLast().contains("\"number\":5"), bodies.getLast());
        assertTrue(requests.stream().noneMatch(request -> request.contains("/search/")));
    }

    @Test
    void withoutALinkItSearchesDependabotsPullRequestsForThePackage() throws IOException {
        DependabotAlert alert = lodash();
        reply("POST /graphql", 200, "{\"errors\": [{\"message\": \"Field 'vulnerabilityAlert' doesn't exist\"}]}");
        String search = "GET /search/issues?q=repo%3Aoctocat%2Fgh-luna+is%3Apr+author%3Aapp%2Fdependabot+in%3Atitle+"
                + "%22lodash%22&sort=created&order=desc&per_page=" + SecurityClient.SEARCHED_PULLS;
        reply(search, 200, """
                {"items": [
                  {"number": 70, "title": "Bump lodash-es from 1 to 2", "state": "closed",
                   "html_url": "u70", "pull_request": {"merged_at": "2026-10-01T00:00:00Z"}},
                  {"number": 75, "title": "Bump lodash from 4.17.15 to 4.17.20", "state": "closed",
                   "html_url": "u75", "pull_request": {"merged_at": null}},
                  {"number": 76, "title": "Bump lodash from 4.17.15 to 4.17.21", "state": "open",
                   "html_url": "u76", "pull_request": {}}
                ]}
                """);
        FixingPull fix = client().fixingPull(REPO, alert);
        assertTrue(fix.searched());
        assertEquals(76, fix.pull().orElseThrow().number());
        assertEquals("open", fix.pull().orElseThrow().state());
    }

    @Test
    void noPullRequestKeepsWhyDependabotOpenedNone() throws IOException {
        DependabotAlert alert = lodash();
        reply("POST /graphql", 200, """
                {"data": {"repository": {"vulnerabilityAlert": {"dependabotUpdate": {
                  "pullRequest": null, "error": {"title": "Dependabot cannot update lodash to a non-vulnerable version"}}}}}}
                """);
        String search = "GET /search/issues?q=repo%3Aoctocat%2Fgh-luna+is%3Apr+author%3Aapp%2Fdependabot+in%3Atitle+"
                + "%22lodash%22&sort=created&order=desc&per_page=" + SecurityClient.SEARCHED_PULLS;
        reply(search, 200, "{\"items\": []}");
        FixingPull fix = client().fixingPull(REPO, alert);
        assertEquals(Optional.empty(), fix.pull());
        assertEquals(Optional.of("Dependabot cannot update lodash to a non-vulnerable version"), fix.error());
    }

    @Test
    void severityReadsGitHubsWords() {
        assertEquals(AlertSeverity.MEDIUM, AlertSeverity.of("moderate"));
        assertEquals(AlertSeverity.MEDIUM, AlertSeverity.of("Medium"));
        assertEquals(AlertSeverity.CRITICAL, AlertSeverity.of("CRITICAL"));
        assertEquals(AlertSeverity.UNKNOWN, AlertSeverity.of(null));
    }
}
