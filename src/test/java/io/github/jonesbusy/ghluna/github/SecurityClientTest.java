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

    private static final String CODE_SCANNING =
            "GET /repos/octocat/gh-luna/code-scanning/alerts?state=open&per_page=100";

    /** A code scanning alert as the list gives it: its rule without the help. */
    private static String scanning(int number, String securitySeverity, String ruleSeverity) {
        return """
                {"number": %d, "state": "open", "created_at": "2026-11-20T08:00:00Z",
                 "html_url": "https://github.com/octocat/gh-luna/security/code-scanning/%d",
                 "rule": {"id": "js/zipslip", "name": "js/zipslip", "severity": "%s",
                          "security_severity_level": %s,
                          "description": "Arbitrary file access during archive extraction",
                          "tags": ["security", "external/cwe/cwe-022"]},
                 "tool": {"name": "CodeQL", "guid": null, "version": "2.19.0"},
                 "most_recent_instance": {"ref": "refs/heads/main", "state": "open",
                   "commit_sha": "39406e42cb832f683daa691dd652a8dc36ee8930",
                   "message": {"text": "Unsanitized archive entry flows to a file system call."},
                   "location": {"path": "src/unzip.js", "start_line": 12, "end_line": 14,
                                "start_column": 7, "end_column": 18}}}
                """.formatted(
                number, number, ruleSeverity, securitySeverity == null ? "null" : "\"" + securitySeverity + "\"");
    }

    @Test
    void readsACodeScanningAlertWithItsRuleToolAndPlace() throws IOException {
        reply(CODE_SCANNING, 200, "[" + scanning(7, "high", "error") + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.CODE_SCANNING);
        CodeScanningAlert alert =
                assertInstanceOf(CodeScanningAlert.class, listed.alerts().getFirst());
        assertEquals(7, alert.number());
        assertEquals(SecurityKind.CODE_SCANNING, alert.kind());
        assertEquals(AlertSeverity.HIGH, alert.severity());
        assertEquals("high", alert.severityLabel());
        assertEquals("js/zipslip", alert.ruleId());
        assertEquals("Arbitrary file access during archive extraction", alert.summary());
        assertEquals("CodeQL 2.19.0", alert.tool());
        assertEquals(List.of("CWE-022"), alert.cwes());
        assertEquals(List.of("security"), alert.otherTags());
        assertEquals("src/unzip.js:12-14", alert.instance().place());
        assertEquals("main", alert.instance().shortRef());
        assertEquals(
                "39406e42cb832f683daa691dd652a8dc36ee8930", alert.instance().commitSha());
        assertEquals(
                "Unsanitized archive entry flows to a file system call.",
                alert.instance().message());
        assertEquals("", alert.description());
        assertEquals(Instant.parse("2026-11-20T08:00:00Z"), alert.createdAt());
        assertEquals("https://github.com/octocat/gh-luna/security/code-scanning/7", alert.url());
    }

    @Test
    void aRuleWithoutSecuritySeverityKeepsItsOwnWord() throws IOException {
        reply(CODE_SCANNING, 200, "[" + scanning(1, null, "warning") + "," + scanning(2, null, "note") + "]");
        List<SecurityAlert> alerts = client().codeScanningAlerts(REPO).alerts();
        assertEquals(AlertSeverity.MEDIUM, alerts.get(0).severity());
        assertEquals("warning", alerts.get(0).severityLabel());
        assertEquals(AlertSeverity.LOW, alerts.get(1).severity());
        assertEquals("note", alerts.get(1).severityLabel());
    }

    @Test
    void codeScanningSeverityPrefersTheSecurityOne() {
        assertEquals(AlertSeverity.CRITICAL, AlertSeverity.ofCodeScanning("critical", "warning"));
        assertEquals(AlertSeverity.HIGH, AlertSeverity.ofCodeScanning(null, "error"));
        assertEquals(AlertSeverity.MEDIUM, AlertSeverity.ofCodeScanning("", "Warning"));
        assertEquals(AlertSeverity.LOW, AlertSeverity.ofCodeScanning(null, "note"));
        assertEquals(AlertSeverity.UNKNOWN, AlertSeverity.ofCodeScanning(null, "none"));
    }

    @Test
    void anAlertReadAloneHasItsRulesHelp() throws IOException {
        String help = scanning(7, "high", "error")
                .replace(
                        "\"tags\":",
                        "\"full_description\": \"Extracting files from a malicious archive.\","
                                + " \"help\": \"# Arbitrary file access\\n\\nCheck the path.\", \"tags\":");
        reply("GET /repos/octocat/gh-luna/code-scanning/alerts/7", 200, help);
        CodeScanningAlert alert =
                assertInstanceOf(CodeScanningAlert.class, client().alert(REPO, SecurityKind.CODE_SCANNING, 7));
        assertEquals("# Arbitrary file access\n\nCheck the path.", alert.description());
    }

    @Test
    void withoutHelpTheFullDescriptionIsShown() {
        CodeScanningAlert alert = SecurityClient.codeScanningAlert(GitHubHttp.JSON
                .createObjectNode()
                .set("rule", GitHubHttp.JSON.createObjectNode().put("full_description", "Long words.")));
        assertEquals("Long words.", alert.description());
        assertEquals(AlertSeverity.UNKNOWN, alert.severity());
        assertTrue(alert.location().isEmpty());
        assertEquals(Instant.EPOCH, alert.createdAt());
    }

    @Test
    void codeScanningFollowsTheNextPage() throws IOException {
        String next = "/repositories/1/code-scanning/alerts?state=open&per_page=100&page=2";
        replies.put(
                CODE_SCANNING,
                new Reply(
                        200,
                        "[" + scanning(5, "high", "error") + "]",
                        Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"")));
        reply("GET " + next, 200, "[" + scanning(4, "low", "note") + "]");
        assertEquals(
                List.of(5, 4),
                client().codeScanningAlerts(REPO).alerts().stream()
                        .map(SecurityAlert::number)
                        .toList());
    }

    @Test
    void noAnalysisSaysToSetUpCodeScanning() {
        reply(CODE_SCANNING, 404, "{\"message\":\"no analysis found\"}");
        IOException refused = assertThrows(IOException.class, () -> client().codeScanningAlerts(REPO));
        assertEquals(
                "no analysis found: no tool has analysed the repository yet. Set up code scanning (CodeQL's default"
                        + " setup, say) in its security settings on GitHub.",
                refused.getMessage());
    }

    @Test
    void advancedSecurityTurnedOffSaysToTurnItOn() {
        reply(
                CODE_SCANNING,
                403,
                "{\"message\":\"Advanced Security must be enabled for this repository to use code scanning.\"}");
        IOException refused = assertThrows(IOException.class, () -> client().codeScanningAlerts(REPO));
        assertTrue(refused.getMessage().startsWith("Advanced Security must be enabled"));
        assertTrue(refused.getMessage().contains("Turn on GitHub Code Security"));
    }

    @Test
    void codeScanningRefusedNamesItsPermission() {
        replies.put(
                CODE_SCANNING,
                new Reply(
                        403,
                        "{\"message\":\"Resource not accessible by personal access token\"}",
                        Map.of("X-OAuth-Scopes", "read:org")));
        IOException classic = assertThrows(IOException.class, () -> client().codeScanningAlerts(REPO));
        assertEquals(
                "The token cannot read code scanning alerts: it needs the security_events scope (with gh: gh auth"
                        + " refresh -s security_events)",
                classic.getMessage());
        assertFalse(classic.getMessage().contains(TOKEN.value()));
        reply(CODE_SCANNING, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        IOException fineGrained = assertThrows(IOException.class, () -> client().codeScanningAlerts(REPO));
        assertTrue(fineGrained.getMessage().contains("\"Code scanning alerts\" read permission"));
        assertFalse(fineGrained.getMessage().contains(TOKEN.value()));
    }

    @Test
    void anAlertReadAloneThatIsRefusedSaysWhy() {
        IOException refused =
                assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.CODE_SCANNING, 9));
        assertTrue(refused.getMessage().startsWith("GitHub shows no code scanning alerts here (HTTP 404)"));
    }

    private static final String SECRET_SCANNING =
            "GET /repos/octocat/gh-luna/secret-scanning/alerts?state=open&per_page=100&hide_secret=true";
    private static final String SECRET_ALERT = "GET /repos/octocat/gh-luna/secret-scanning/alerts/3?hide_secret=true";
    private static final String SECRET_LOCATIONS =
            "GET /repos/octocat/gh-luna/secret-scanning/alerts/3/locations?per_page=100";

    @Test
    void readsASecretScanningAlertWithoutItsSecret() throws IOException {
        reply(SECRET_SCANNING, 200, "[" + SecretScanningFixtures.alert(3, "active", true) + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.SECRET_SCANNING);
        assertEquals(List.of(SECRET_SCANNING), requests);
        SecretScanningAlert alert =
                assertInstanceOf(SecretScanningAlert.class, listed.alerts().getFirst());
        assertEquals(3, alert.number());
        assertEquals(SecurityKind.SECRET_SCANNING, alert.kind());
        assertEquals("GitHub Personal Access Token", alert.typeName());
        assertEquals("github_personal_access_token", alert.secretType());
        assertEquals("GitHub", alert.provider());
        assertEquals("active", alert.severityLabel());
        assertEquals(AlertSeverity.CRITICAL, alert.severity());
        assertEquals("push protection bypassed · publicly leaked", alert.summary());
        assertEquals(
                Optional.of(new SecretScanningAlert.Bypass("hubot", Instant.parse("2026-11-28T08:59:00Z"))),
                alert.bypass());
        assertEquals(Optional.empty(), alert.resolution());
        SecretScanningAlert.Location first = alert.firstLocation().orElseThrow();
        assertEquals("commit", first.type());
        assertEquals("config/app.yml:3", first.place());
        assertTrue(first.inFile());
        assertTrue(alert.moreLocations());
        assertEquals(Instant.parse("2026-12-10T09:00:00Z"), alert.updatedAt());
        assertEquals("https://github.com/octocat/gh-luna/security/secret-scanning/3", alert.url());
        assertFalse(alert.toString().contains(SecretScanningFixtures.SECRET_PART), "the record holds the secret");
    }

    @Test
    void aSecretScanningAlertReadAloneHasEveryPlaceAndNoSecret() throws IOException {
        reply(SECRET_ALERT, 200, SecretScanningFixtures.alert(3, "unknown", false));
        reply(SECRET_LOCATIONS, 200, SecretScanningFixtures.locations());
        SecretScanningAlert alert =
                assertInstanceOf(SecretScanningAlert.class, client().alert(REPO, SecurityKind.SECRET_SCANNING, 3));
        assertEquals(List.of(SECRET_ALERT, SECRET_LOCATIONS), requests);
        assertEquals(AlertSeverity.HIGH, alert.severity());
        assertEquals("publicly leaked", alert.summary());
        assertEquals(
                List.of("config/app.yml:3", "issue comment", "pull request body"),
                alert.locations().stream()
                        .map(SecretScanningAlert.Location::place)
                        .toList());
        assertEquals(
                "https://github.com/octocat/gh-luna/issues/12#issuecomment-1081119451",
                alert.locations().get(1).webUrl());
        assertEquals(
                "https://github.com/octocat/gh-luna/pull/7",
                alert.locations().get(2).webUrl());
        assertFalse(alert.locations().get(1).inFile());
        assertFalse(alert.moreLocations());
        assertFalse(alert.toString().contains(SecretScanningFixtures.SECRET_PART), "the record holds the secret");
    }

    @Test
    void secretScanningSeverityFollowsTheValidity() {
        assertEquals(AlertSeverity.HIGH, AlertSeverity.ofSecretScanning("active", false));
        assertEquals(AlertSeverity.CRITICAL, AlertSeverity.ofSecretScanning("Active", true));
        assertEquals(AlertSeverity.MEDIUM, AlertSeverity.ofSecretScanning("unknown", false));
        assertEquals(AlertSeverity.MEDIUM, AlertSeverity.ofSecretScanning(null, false));
        assertEquals(AlertSeverity.LOW, AlertSeverity.ofSecretScanning("inactive", false));
    }

    @Test
    void aResolvedSecretSaysHowAndAPlaceIsToldByItsFields() {
        SecretScanningAlert alert = SecurityClient.secretScanningAlert(GitHubHttp.JSON
                .createObjectNode()
                .put("resolution", "false_positive")
                .put("resolved_at", "2026-12-01T00:00:00Z")
                .set("resolved_by", GitHubHttp.JSON.createObjectNode().put("login", "octocat")));
        assertEquals(
                Optional.of(new SecretScanningAlert.Resolution(
                        "false_positive", "octocat", Instant.parse("2026-12-01T00:00:00Z"))),
                alert.resolution());
        assertEquals("false positive", alert.resolution().orElseThrow().label());
        assertEquals("unknown", alert.severityLabel());
        assertEquals("", alert.summary());
        assertTrue(alert.firstLocation().isEmpty());
        assertEquals(
                "issue_title",
                SecurityClient.location(
                                "",
                                GitHubHttp.JSON
                                        .createObjectNode()
                                        .put(
                                                "issue_title_url",
                                                "https://api.github.com/repos/octocat/gh-luna/issues/4"))
                        .type());
        SecretScanningAlert.Location wiki = SecurityClient.location(
                "",
                GitHubHttp.JSON
                        .createObjectNode()
                        .put("path", "Home.md")
                        .put("commit_sha", "abc")
                        .put("page_url", "https://github.com/octocat/gh-luna/wiki/Home/abc"));
        assertEquals("wiki_commit", wiki.type());
        assertFalse(wiki.inFile());
        assertEquals("https://github.com/octocat/gh-luna/wiki/Home/abc", wiki.webUrl());
    }

    @Test
    void secretScanningDisabledSaysToTurnItOnOrWhatAccessItNeeds() {
        reply(
                SECRET_SCANNING,
                404,
                "{\"message\":\"Secret scanning is disabled for the repository, or the repository was not found.\"}");
        IOException refused = assertThrows(IOException.class, () -> client().secretScanningAlerts(REPO));
        assertEquals(
                "Secret scanning is disabled for the repository, or the repository was not found. Turn secret scanning"
                        + " on in the repository's security settings on GitHub. If it is on, they need admin access to"
                        + " the repository, and a token with the security_events scope or the \"Secret scanning"
                        + " alerts\" read permission.",
                refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void secretScanningRefusedNamesItsScopeAndPermission() {
        replies.put(
                SECRET_SCANNING,
                new Reply(
                        403,
                        "{\"message\":\"Resource not accessible by personal access token\"}",
                        Map.of("X-OAuth-Scopes", "read:org, gist")));
        IOException classic = assertThrows(IOException.class, () -> client().secretScanningAlerts(REPO));
        assertEquals(
                "The token cannot read secret scanning alerts: it needs the security_events scope (with gh: gh auth"
                        + " refresh -s security_events)",
                classic.getMessage());
        reply(SECRET_SCANNING, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        IOException fineGrained = assertThrows(IOException.class, () -> client().secretScanningAlerts(REPO));
        assertTrue(fineGrained.getMessage().contains("\"Secret scanning alerts\" read permission"));
        assertTrue(fineGrained.getMessage().contains("you need admin access to the repository"));
        assertFalse(fineGrained.getMessage().contains(TOKEN.value()));
    }

    @Test
    void noOpenSecretIsAnEmptyList() throws IOException {
        reply(SECRET_SCANNING, 200, "[]");
        assertEquals(List.of(), client().secretScanningAlerts(REPO).alerts());
    }

    @Test
    void aFailureNeverCarriesTheSecret() {
        // A body that holds the secret beside GitHub's message: only the message and the path reach the error
        reply(
                SECRET_SCANNING,
                500,
                "{\"message\":\"Server Error\",\"secret\":\"" + SecretScanningFixtures.SECRET + "\"}");
        IOException list = assertThrows(IOException.class, () -> client().secretScanningAlerts(REPO));
        assertFalse(list.getMessage().contains(SecretScanningFixtures.SECRET_PART), list.getMessage());
        reply(SECRET_ALERT, 200, SecretScanningFixtures.alert(3, "active", false));
        reply(
                SECRET_LOCATIONS,
                502,
                "{\"message\":\"Bad Gateway\",\"snippet\":\"" + SecretScanningFixtures.SECRET + "\"}");
        IOException places =
                assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.SECRET_SCANNING, 3));
        assertFalse(places.getMessage().contains(SecretScanningFixtures.SECRET_PART), places.getMessage());
        assertFalse(places.getMessage().contains(TOKEN.value()));
    }
}
