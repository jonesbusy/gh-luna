package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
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
    void readsTheEpssAndWhetherTheDependencyIsDirect() throws IOException {
        DependabotAlert alert = SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree("""
                {"number": 5, "dependency": {"relationship": "transitive"},
                 "security_advisory": {"epss": [{"percentage": 0.0042, "percentile": "0.7312e0"}]}}
                """));
        assertEquals(Optional.of(new DependabotAlert.Epss(0.0042, 0.7312)), alert.epss());
        assertEquals("transitive", alert.relationship());
    }

    @Test
    void anAlertWithoutEpssOrRelationshipKeepsThemEmptyNeverZero() throws IOException {
        for (String advisory : List.of("{}", "{\"epss\": []}", "{\"epss\": [{\"percentage\": null}]}")) {
            DependabotAlert alert = SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree(
                    "{\"number\": 5, \"dependency\": {}, \"security_advisory\": " + advisory + "}"));
            assertEquals(Optional.empty(), alert.epss());
            assertEquals("", alert.relationship());
        }
    }

    @Test
    void withTheClosedOnesEveryKindIsAskedWithoutAStateInOneList() throws IOException {
        reply("GET /repos/octocat/gh-luna/dependabot/alerts?per_page=100", 200, "[]");
        reply("GET /repos/octocat/gh-luna/code-scanning/alerts?per_page=100", 200, "[]");
        reply("GET /repos/octocat/gh-luna/secret-scanning/alerts?per_page=100&hide_secret=true", 200, "[]");
        reply("GET /repos/octocat/gh-luna/secret-scanning/alerts?per_page=100&hide_secret=true" + GENERIC, 200, "[]");
        reply(ADVISORIES, 200, "[]");
        for (SecurityKind kind : SecurityKind.values()) {
            client().alerts(REPO, kind, true);
        }
        assertEquals(
                Set.of(
                        "GET /repos/octocat/gh-luna/dependabot/alerts?per_page=100",
                        "GET /repos/octocat/gh-luna/code-scanning/alerts?per_page=100",
                        "GET /repos/octocat/gh-luna/secret-scanning/alerts?per_page=100&hide_secret=true",
                        "GET /repos/octocat/gh-luna/secret-scanning/alerts?per_page=100&hide_secret=true" + GENERIC,
                        ADVISORIES),
                Set.copyOf(requests));
    }

    @Test
    void aDismissedDependabotAlertSaysWhoDismissedItWhenWhyAndWithWhichComment() throws IOException {
        DependabotAlert alert = SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree("""
                {"number": 7, "state": "dismissed", "dismissed_by": {"login": "octocat"},
                 "dismissed_at": "2026-12-10T10:00:00Z", "dismissed_reason": "tolerable_risk",
                 "dismissed_comment": "Only used by the build."}
                """));
        AlertClosure closure = alert.closure().orElseThrow();
        assertEquals(
                new AlertClosure(
                        "dismissed",
                        "octocat",
                        Instant.parse("2026-12-10T10:00:00Z"),
                        "tolerable_risk",
                        "Only used by the build."),
                closure);
        assertEquals("Risk is tolerable to this project", closure.reasonLabel(SecurityKind.DEPENDABOT));
        DependabotAlert fixed = SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree(
                "{\"number\": 8, \"state\": \"fixed\", \"fixed_at\": \"2026-12-11T10:00:00Z\"}"));
        assertEquals(
                Optional.of(new AlertClosure("fixed", "", Instant.parse("2026-12-11T10:00:00Z"), "", "")),
                fixed.closure());
        DependabotAlert auto = SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree(
                "{\"number\": 9, \"state\": \"auto_dismissed\", \"auto_dismissed_at\": \"2026-12-11T10:00:00Z\"}"));
        assertEquals("auto-dismissed", auto.closure().orElseThrow().stateLabel());
        assertEquals(
                Optional.empty(),
                SecurityClient.dependabotAlert(GitHubHttp.JSON.readTree("{\"state\": \"open\"}"))
                        .closure());
    }

    @Test
    void aDismissedCodeScanningAlertSaysHowItWasClosed() throws IOException {
        CodeScanningAlert alert = SecurityClient.codeScanningAlert(GitHubHttp.JSON.readTree("""
                {"number": 9, "state": "dismissed", "dismissed_by": {"login": "hubot"},
                 "dismissed_at": "2026-12-10T10:00:00Z", "dismissed_reason": "won't fix",
                 "dismissed_comment": "Legacy code."}
                """));
        assertEquals("Won't fix", alert.closure().orElseThrow().reasonLabel(SecurityKind.CODE_SCANNING));
        assertEquals("hubot", alert.closure().orElseThrow().by());
        assertEquals(
                "Legacy code.",
                alert.withDescription("help").closure().orElseThrow().comment());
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
    void readsTheFirstPageAloneThenTheNextOneByItsCursor() throws IOException {
        String next = "/repositories/1/dependabot/alerts?state=open&per_page=100&after=Y3Vyc29y";
        replies.put(
                ALERTS,
                new Reply(
                        200,
                        "[" + alert(5, "high", "lodash") + "]",
                        Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"")));
        reply("GET " + next, 200, "[" + alert(4, "low", "minimist") + "]");
        SecurityClient.Listed first = client().dependabotAlerts(REPO);
        assertEquals(
                List.of("5"), first.alerts().stream().map(SecurityAlert::id).toList());
        assertEquals(List.of(next), first.next());
        assertEquals(List.of(ALERTS), requests);

        SecurityClient.Listed second = client().more(SecurityKind.DEPENDABOT, first.next());
        assertEquals(
                List.of("4"), second.alerts().stream().map(SecurityAlert::id).toList());
        assertFalse(second.more());
        assertEquals(List.of(ALERTS, "GET " + next), requests);
    }

    @Test
    void everyKindReadsItsNextPageTheSameWay() throws IOException {
        String scanning = "/repos/octocat/gh-luna/code-scanning/alerts?state=open&per_page=100&page=2";
        reply("GET " + scanning, 200, "[{\"number\": 9, \"state\": \"open\", \"rule\": {\"id\": \"js/zipslip\"}}]");
        assertEquals(
                "js/zipslip",
                assertInstanceOf(
                                CodeScanningAlert.class,
                                client().more(SecurityKind.CODE_SCANNING, scanning)
                                        .alerts()
                                        .getFirst())
                        .ruleId());

        String advisories = "/repos/octocat/gh-luna/security-advisories?per_page=100&after=abc";
        reply("GET " + advisories, 200, "[{\"ghsa_id\": \"GHSA-aaaa-bbbb-cccc\", \"state\": \"draft\"}]");
        assertEquals(
                "GHSA-aaaa-bbbb-cccc",
                client().more(SecurityKind.ADVISORIES, advisories)
                        .alerts()
                        .getFirst()
                        .id());
    }

    @Test
    void aSecretsNextPageIsAskedWithTheSecretHidden() throws IOException {
        String kept = "/repos/octocat/gh-luna/secret-scanning/alerts?state=open&per_page=100&page=2";
        reply("GET " + kept + "&hide_secret=true", 200, "[{\"number\": 3, \"state\": \"open\"}]");
        assertEquals(
                "3",
                client().more(SecurityKind.SECRET_SCANNING, kept)
                        .alerts()
                        .getFirst()
                        .id());
        assertEquals(List.of("GET " + kept + "&hide_secret=true"), requests);
    }

    @Test
    void aNextPageThatIsNotAPathOnTheApiIsNotRead() {
        assertThrows(
                IOException.class, () -> client().more(SecurityKind.DEPENDABOT, "https://example.com/alerts?after=x"));
        assertThrows(IOException.class, () -> client().more(SecurityKind.DEPENDABOT, "//example.com/alerts"));
        assertTrue(requests.isEmpty());
    }

    @Test
    void aRefusedNextPageSaysWhatToFix() {
        String next = "/repositories/1/dependabot/alerts?after=gone";
        reply("GET " + next, 403, "{\"message\":\"Dependabot alerts are disabled for this repository.\"}");
        IOException refused = assertThrows(IOException.class, () -> client().more(SecurityKind.DEPENDABOT, next));
        assertTrue(refused.getMessage().contains("Turn them on"));
    }

    @Test
    void theFixesAreLookedUpByAliasesAHundredAQueryAndAnAlertNotAnsweredStaysUnknown() throws IOException {
        List<Integer> numbers = new ArrayList<>();
        for (int number = 1; number <= 150; number++) {
            numbers.add(number);
        }
        reply("POST /graphql", 200, """
                {"data": {"repository": {
                  "a1": {"dependabotUpdate": {"pullRequest": {"number": 77}}},
                  "a2": {"dependabotUpdate": {"pullRequest": null}},
                  "a3": {"dependabotUpdate": null},
                  "a101": {"dependabotUpdate": {"pullRequest": {"number": 78}}}}},
                 "errors": [{"message": "Could not resolve to a RepositoryVulnerabilityAlert"}]}
                """);
        Map<Integer, Boolean> fixes = client().fixes(REPO, numbers);
        assertEquals(Map.of(1, true, 2, false, 3, false, 101, true), fixes);
        assertEquals(List.of("POST /graphql", "POST /graphql"), requests);
        assertTrue(bodies.get(0).contains("a100: vulnerabilityAlert(number: 100)"));
        assertFalse(bodies.get(0).contains("a101:"));
        assertTrue(bodies.get(1).contains("a150: vulnerabilityAlert(number: 150)"));
    }

    @Test
    void aRefusedLookupOfTheFixesSaysWhy() {
        reply("POST /graphql", 200, "{\"data\": null, \"errors\": [{\"message\": \"Resource not accessible\"}]}");
        IOException refused = assertThrows(IOException.class, () -> client().fixes(REPO, List.of(1)));
        assertEquals("Resource not accessible", refused.getMessage());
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
                assertInstanceOf(CodeScanningAlert.class, client().alert(REPO, SecurityKind.CODE_SCANNING, "7"));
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
    void codeScanningReadsItsNextPageWhenAsked() throws IOException {
        String next = "/repositories/1/code-scanning/alerts?state=open&per_page=100&page=2";
        replies.put(
                CODE_SCANNING,
                new Reply(
                        200,
                        "[" + scanning(5, "high", "error") + "]",
                        Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"")));
        reply("GET " + next, 200, "[" + scanning(4, "low", "note") + "]");
        SecurityClient.Listed first = client().codeScanningAlerts(REPO);
        assertEquals(
                List.of("5"), first.alerts().stream().map(SecurityAlert::id).toList());
        assertEquals(
                List.of("4"),
                client().more(SecurityKind.CODE_SCANNING, first.next()).alerts().stream()
                        .map(SecurityAlert::id)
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
                assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.CODE_SCANNING, "9"));
        assertTrue(refused.getMessage().startsWith("GitHub shows no code scanning alerts here (HTTP 404)"));
    }

    private static final String SECRET_SCANNING =
            "GET /repos/octocat/gh-luna/secret-scanning/alerts?state=open&per_page=100&hide_secret=true";
    /** The generic types, which GitHub lists only when they are named. */
    private static final String GENERIC = "&secret_type=ec_private_key,generic_private_key,"
            + "http_basic_authentication_header,http_bearer_authentication_header,mongodb_connection_string,"
            + "mysql_connection_url,openssh_private_key,pgp_private_key,postgres_connection_string,rsa_private_key,"
            + "password";

    private static final String SECRET_GENERIC = SECRET_SCANNING + GENERIC;
    private static final String SECRET_ALERT = "GET /repos/octocat/gh-luna/secret-scanning/alerts/3?hide_secret=true";
    private static final String SECRET_LOCATIONS =
            "GET /repos/octocat/gh-luna/secret-scanning/alerts/3/locations?per_page=100";

    @Test
    void readsASecretScanningAlertWithoutItsSecret() throws IOException {
        reply(SECRET_SCANNING, 200, "[" + SecretScanningFixtures.alert(3, "active", true) + "]");
        reply(SECRET_GENERIC, 200, "[]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.SECRET_SCANNING);
        assertEquals(Set.of(SECRET_SCANNING, SECRET_GENERIC), Set.copyOf(requests));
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
    void theGenericSecretsAreASecondReadThatNamesTheirTypes() throws IOException {
        reply(SECRET_SCANNING, 200, "[" + SecretScanningFixtures.alert(3, "active", true) + "]");
        reply(SECRET_GENERIC, 200, "[" + SecretScanningFixtures.generic(6) + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.SECRET_SCANNING);
        assertEquals(Set.of(SECRET_SCANNING, SECRET_GENERIC), Set.copyOf(requests));
        assertEquals(
                List.of("3", "6"),
                listed.alerts().stream().map(SecurityAlert::id).toList());
        assertFalse(listed.more());
        assertFalse(((SecretScanningAlert) listed.alerts().getFirst()).generic());
        SecretScanningAlert generic =
                assertInstanceOf(SecretScanningAlert.class, listed.alerts().get(1));
        assertTrue(generic.generic());
        assertEquals("http_basic_authentication_header", generic.secretType());
        assertEquals("Generic", generic.provider());
        assertEquals("unknown", generic.severityLabel());
        assertEquals(AlertSeverity.MEDIUM, generic.severity());
        assertFalse(generic.toString().contains(SecretScanningFixtures.SECRET_PART), "the record holds the secret");
    }

    @Test
    void withTheClosedOnesTheGenericSecretsAreReadInEveryStateToo() throws IOException {
        String all = "GET /repos/octocat/gh-luna/secret-scanning/alerts?per_page=100&hide_secret=true";
        reply(all, 200, "[]");
        reply(all + GENERIC, 200, "[" + SecretScanningFixtures.generic(6).replace("\"open\"", "\"resolved\"") + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.SECRET_SCANNING, true);
        assertEquals(Set.of(all, all + GENERIC), Set.copyOf(requests));
        assertEquals("resolved", listed.alerts().getFirst().state());
    }

    @Test
    void eachListOfSecretsReadsItsOwnNextPage() throws IOException {
        String defaults = "/repositories/1/secret-scanning/alerts?state=open&per_page=100&hide_secret=true&page=2";
        String generic =
                "/repositories/1/secret-scanning/alerts?state=open&per_page=100&hide_secret=true" + GENERIC + "&page=2";
        String lastGeneric = generic.replace("page=2", "page=3");
        replies.put(
                SECRET_SCANNING,
                new Reply(
                        200,
                        "[" + SecretScanningFixtures.alert(9, "active", false) + "]",
                        Map.of("Link", "<" + endpoint() + defaults + ">; rel=\"next\"")));
        replies.put(
                SECRET_GENERIC,
                new Reply(
                        200,
                        "[" + SecretScanningFixtures.generic(7) + "]",
                        Map.of("Link", "<" + endpoint() + generic + ">; rel=\"next\"")));
        reply("GET " + defaults, 200, "[" + SecretScanningFixtures.alert(8, "active", false) + "]");
        replies.put(
                "GET " + generic,
                new Reply(
                        200,
                        "[" + SecretScanningFixtures.generic(6) + "]",
                        Map.of("Link", "<" + endpoint() + lastGeneric + ">; rel=\"next\"")));
        reply("GET " + lastGeneric, 200, "[" + SecretScanningFixtures.generic(5) + "]");

        SecurityClient.Listed first = client().alerts(REPO, SecurityKind.SECRET_SCANNING);
        assertEquals(List.of(defaults, generic), first.next());
        SecurityClient.Listed second = client().more(SecurityKind.SECRET_SCANNING, first.next());
        assertEquals(
                List.of("8", "6"),
                second.alerts().stream().map(SecurityAlert::id).toList());
        assertEquals(List.of(lastGeneric), second.next());
        SecurityClient.Listed third = client().more(SecurityKind.SECRET_SCANNING, second.next());
        assertEquals(
                List.of("5"), third.alerts().stream().map(SecurityAlert::id).toList());
        assertFalse(third.more());
        assertEquals(
                Set.of(SECRET_SCANNING, SECRET_GENERIC, "GET " + defaults, "GET " + generic, "GET " + lastGeneric),
                Set.copyOf(requests));
        assertEquals(5, requests.size(), "each page is asked once");
    }

    @Test
    void aGenericSecretsNextPageIsAskedWithTheSecretHidden() throws IOException {
        String kept = "/repositories/1/secret-scanning/alerts?state=open&per_page=100" + GENERIC + "&page=2";
        reply("GET " + kept + "&hide_secret=true", 200, "[" + SecretScanningFixtures.generic(6) + "]");
        SecurityClient.Listed page = client().more(SecurityKind.SECRET_SCANNING, List.of(kept));
        assertEquals("6", page.alerts().getFirst().id());
        assertEquals(List.of("GET " + kept + "&hide_secret=true"), requests);
    }

    @Test
    void aRefusedGenericReadFailsTheListAndNeverCarriesTheSecret() {
        reply(SECRET_SCANNING, 200, "[]");
        reply(
                SECRET_GENERIC,
                500,
                "{\"message\":\"Server Error\",\"secret\":\"" + SecretScanningFixtures.SECRET + "\"}");
        IOException refused = assertThrows(IOException.class, () -> client().secretScanningAlerts(REPO));
        assertFalse(refused.getMessage().contains(SecretScanningFixtures.SECRET_PART), refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void aSecretScanningAlertReadAloneHasEveryPlaceAndNoSecret() throws IOException {
        reply(SECRET_ALERT, 200, SecretScanningFixtures.alert(3, "unknown", false));
        reply(SECRET_LOCATIONS, 200, SecretScanningFixtures.locations());
        SecretScanningAlert alert =
                assertInstanceOf(SecretScanningAlert.class, client().alert(REPO, SecurityKind.SECRET_SCANNING, "3"));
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
        reply(SECRET_GENERIC, 200, "[]");
        assertEquals(List.of(), client().secretScanningAlerts(REPO).alerts());
    }

    @Test
    void aFailureNeverCarriesTheSecret() throws IOException {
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
        SecurityAlert unplaced = client().alert(REPO, SecurityKind.SECRET_SCANNING, "3");
        assertFalse(unplaced.toString().contains(SecretScanningFixtures.SECRET_PART), "the record holds the secret");
        reply(SECRET_ALERT, 502, "{\"message\":\"Bad Gateway\",\"secret\":\"" + SecretScanningFixtures.SECRET + "\"}");
        IOException alone =
                assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.SECRET_SCANNING, "3"));
        assertFalse(alone.getMessage().contains(SecretScanningFixtures.SECRET_PART), alone.getMessage());
        assertFalse(alone.getMessage().contains(TOKEN.value()));
    }

    private static final String ADVISORIES = "GET /repos/octocat/gh-luna/security-advisories?per_page=100";

    private static String advisory(String ghsa, String state, String severity) {
        return """
                {"ghsa_id": "%s", "cve_id": "CVE-2026-1234", "state": "%s", "severity": "%s",
                 "html_url": "https://github.com/octocat/gh-luna/security/advisories/%s",
                 "summary": "Path traversal in the archive reader",
                 "description": "### Impact\\n\\nA crafted archive writes outside the folder.",
                 "identifiers": [{"value": "%s", "type": "GHSA"}, {"value": "CVE-2026-1234", "type": "CVE"}],
                 "author": {"login": "octocat"}, "publisher": {"login": "hubot"},
                 "created_at": "2026-11-01T10:00:00Z", "updated_at": "2026-12-10T10:00:00Z",
                 "published_at": "2026-12-01T10:00:00Z", "closed_at": null, "withdrawn_at": null,
                 "vulnerabilities": [
                   {"package": {"ecosystem": "maven", "name": "io.github.jonesbusy:gh-luna"},
                    "vulnerable_version_range": "< 1.2.3", "patched_versions": "1.2.3",
                    "vulnerable_functions": ["Archive.extract"]},
                   {"package": {"ecosystem": "npm", "name": "gh-luna-web"},
                    "vulnerable_version_range": "<= 0.4.0", "patched_versions": null, "vulnerable_functions": []}],
                 "cvss_severities": {"cvss_v3": {"vector_string": "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:N",
                                                  "score": 9.1},
                                     "cvss_v4": {"vector_string": null, "score": null}},
                 "cwes": [{"cwe_id": "CWE-22", "name": "Path Traversal"}],
                 "cwe_ids": ["CWE-22"],
                 "credits": [{"login": "finder", "type": "finder"}],
                 "credits_detailed": [{"user": {"login": "finder"}, "type": "finder", "state": "accepted"},
                                      {"user": {"login": "fixer"}, "type": "remediation_developer",
                                       "state": "pending"}]}
                """.formatted(ghsa, state, severity, ghsa, ghsa);
    }

    @Test
    void readsEveryAdvisoryWhateverItsStateWithItsPackagesCreditsAndCvss() throws IOException {
        reply(
                ADVISORIES,
                200,
                "[" + advisory("GHSA-abcd-efgh-ijkl", "published", "critical") + ","
                        + advisory("GHSA-mnop-qrst-uvwx", "triage", "moderate") + "]");
        SecurityClient.Listed listed = client().alerts(REPO, SecurityKind.ADVISORIES);
        assertEquals(List.of(ADVISORIES), requests);
        assertEquals(2, listed.alerts().size());
        SecurityAdvisory first =
                assertInstanceOf(SecurityAdvisory.class, listed.alerts().getFirst());
        assertEquals("GHSA-abcd-efgh-ijkl", first.id());
        assertEquals("GHSA-abcd-efgh-ijkl", first.reference());
        assertEquals(Optional.of("CVE-2026-1234"), first.cve());
        assertEquals("published", first.state());
        assertEquals(AlertSeverity.CRITICAL, first.severity());
        assertEquals("Path traversal in the archive reader", first.summary());
        assertTrue(first.description().startsWith("### Impact"));
        assertEquals(
                Optional.of(new DependabotAlert.Cvss(9.1, "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:N")),
                first.cvss());
        assertEquals(List.of(new SecurityAdvisory.Cwe("CWE-22", "Path Traversal")), first.cwes());
        assertEquals(
                List.of(
                        new SecurityAdvisory.Vulnerability(
                                "maven", "io.github.jonesbusy:gh-luna", "< 1.2.3", "1.2.3", List.of("Archive.extract")),
                        new SecurityAdvisory.Vulnerability("npm", "gh-luna-web", "<= 0.4.0", "", List.of())),
                first.vulnerabilities());
        assertEquals(
                List.of(
                        new SecurityAdvisory.Credit("finder", "finder", "accepted"),
                        new SecurityAdvisory.Credit("fixer", "remediation_developer", "pending")),
                first.credits());
        assertEquals(List.of("finder"), first.reporters());
        assertFalse(first.reportedPrivately());
        assertEquals("octocat", first.author());
        assertEquals("hubot", first.publisher());
        assertEquals(Instant.parse("2026-11-01T10:00:00Z"), first.createdAt());
        assertEquals(Instant.parse("2026-12-10T10:00:00Z"), first.updatedAt());
        assertEquals(Optional.of(Instant.parse("2026-12-01T10:00:00Z")), first.published());
        assertEquals(Optional.empty(), first.closed());
        assertEquals("https://github.com/octocat/gh-luna/security/advisories/GHSA-abcd-efgh-ijkl", first.url());
        assertEquals(AlertSeverity.MEDIUM, listed.alerts().get(1).severity());
        assertEquals("triage", listed.alerts().get(1).state());
    }

    @Test
    void anAdvisoryWithoutCveCvssOrCreditsKeepsThemEmpty() throws IOException {
        SecurityAdvisory advisory = SecurityClient.advisory(GitHubHttp.JSON.readTree(
                "{\"ghsa_id\": \"GHSA-aaaa-bbbb-cccc\", \"state\": \"draft\", \"severity\": null,"
                        + " \"cwe_ids\": [\"CWE-79\"], \"credits\": [{\"login\": \"old\", \"type\": \"reporter\"}]}"));
        assertEquals(Optional.empty(), advisory.cve());
        assertEquals(Optional.empty(), advisory.cvss());
        assertEquals(AlertSeverity.UNKNOWN, advisory.severity());
        assertEquals(List.of(new SecurityAdvisory.Cwe("CWE-79", "")), advisory.cwes());
        assertEquals(List.of(new SecurityAdvisory.Credit("old", "reporter")), advisory.credits());
        assertEquals(Optional.empty(), advisory.published());
        assertEquals("", advisory.publisher());
    }

    private static SecurityAdvisory parsed(String json) throws IOException {
        return SecurityClient.advisory(GitHubHttp.JSON.readTree(json));
    }

    @Test
    void theReportersAreTheCreditedReportersThenFindersFromTheDetailedCredits() throws IOException {
        SecurityAdvisory advisory = parsed("""
                {"ghsa_id": "GHSA-aaaa-bbbb-cccc", "author": {"login": "maintainer"},
                 "credits_detailed": [
                   {"user": {"login": "bob"}, "type": "finder", "state": "accepted"},
                   {"user": {"login": "alice"}, "type": "reporter", "state": "pending"},
                   {"user": {"login": "dave"}, "type": "reporter", "state": "declined"},
                   {"user": {"login": "carol"}, "type": "remediation_developer", "state": "accepted"}],
                 "credits": [{"login": "old", "type": "reporter"}]}
                """);
        assertEquals(List.of("alice", "dave"), advisory.reporters());
        assertEquals("alice +1", advisory.reporterLabel());
        assertEquals("declined", advisory.credits().get(2).state());
    }

    @Test
    void withoutDetailedCreditsTheCreditsAreRead() throws IOException {
        SecurityAdvisory advisory = parsed("""
                {"ghsa_id": "GHSA-aaaa-bbbb-cccc", "credits_detailed": [],
                 "credits": [{"login": "bob", "type": "finder"}, {"login": "carol", "type": "other"}]}
                """);
        assertEquals(List.of("bob"), advisory.reporters());
        assertEquals("bob", advisory.reporterLabel());
        assertEquals("", advisory.credits().getFirst().state());
    }

    @Test
    void aPrivateReportWithNoCreditIsReportedByItsAuthor() throws IOException {
        SecurityAdvisory advisory = parsed("""
                {"ghsa_id": "GHSA-aaaa-bbbb-cccc", "state": "triage", "author": {"login": "eve"},
                 "submission": {"accepted": false}, "credits": null, "credits_detailed": null}
                """);
        assertTrue(advisory.reportedPrivately());
        assertEquals(List.of("eve"), advisory.reporters());
        assertEquals("eve", advisory.reporterLabel());
    }

    @Test
    void anAdvisoryTheMaintainersOpenedWithNoCreditHasNoReporter() throws IOException {
        SecurityAdvisory advisory = parsed("""
                {"ghsa_id": "GHSA-aaaa-bbbb-cccc", "author": {"login": "maintainer"}, "submission": null}
                """);
        assertFalse(advisory.reportedPrivately());
        assertEquals(List.of(), advisory.reporters());
        assertEquals("–", advisory.reporterLabel());
    }

    @Test
    void advisoriesReadTheirNextPageWhenAsked() throws IOException {
        String next = "/repositories/1/security-advisories?per_page=100&after=Y3Vyc29y";
        replies.put(
                ADVISORIES,
                new Reply(
                        200,
                        "[" + advisory("GHSA-abcd-efgh-ijkl", "published", "high") + "]",
                        Map.of("Link", "<" + endpoint() + next + ">; rel=\"next\"")));
        reply("GET " + next, 200, "[" + advisory("GHSA-mnop-qrst-uvwx", "closed", "low") + "]");
        SecurityClient.Listed first = client().advisories(REPO);
        assertEquals(
                List.of("GHSA-abcd-efgh-ijkl"),
                first.alerts().stream().map(SecurityAlert::id).toList());
        assertEquals(
                List.of("GHSA-mnop-qrst-uvwx"),
                client().more(SecurityKind.ADVISORIES, first.next()).alerts().stream()
                        .map(SecurityAlert::id)
                        .toList());
    }

    @Test
    void anAdvisoryIsReadAloneByItsGhsaIdentifier() throws IOException {
        reply(
                "GET /repos/octocat/gh-luna/security-advisories/GHSA-abcd-efgh-ijkl",
                200,
                advisory("GHSA-abcd-efgh-ijkl", "draft", "high"));
        SecurityAlert read = client().alert(REPO, SecurityKind.ADVISORIES, "GHSA-abcd-efgh-ijkl");
        assertEquals("draft", assertInstanceOf(SecurityAdvisory.class, read).state());
    }

    @Test
    void anIdentifierThatIsNotOneNeverReachesAPath() {
        assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.ADVISORIES, "../../user"));
        assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.ADVISORIES, "7"));
        assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.DEPENDABOT, "GHSA-abcd-efgh-ijkl"));
        assertThrows(IOException.class, () -> client().alert(REPO, SecurityKind.CODE_SCANNING, "1?x=y"));
        assertEquals(List.of(), requests);
    }

    @Test
    void advisoriesRefusedSayWhoAndWhichScopeOrPermissionReadsThem() {
        replies.put(
                ADVISORIES,
                new Reply(
                        403,
                        "{\"message\":\"Resource not accessible by personal access token\"}",
                        Map.of("X-OAuth-Scopes", "read:org, security_events")));
        IOException classic = assertThrows(IOException.class, () -> client().advisories(REPO));
        assertEquals(
                "The token cannot read security advisories: it needs the repo scope (with gh: gh auth refresh -s repo)",
                classic.getMessage());
        reply(ADVISORIES, 403, "{\"message\":\"Must have admin rights to Repository.\"}");
        IOException fineGrained = assertThrows(IOException.class, () -> client().advisories(REPO));
        assertTrue(fineGrained.getMessage().contains("Must have admin rights to Repository."));
        assertTrue(fineGrained.getMessage().contains("a classic token needs the repo scope"));
        assertTrue(fineGrained.getMessage().contains("\"Repository security advisories\" read permission"));
        assertTrue(fineGrained.getMessage().contains("admin access (or the security manager role)"));
        assertFalse(fineGrained.getMessage().contains(TOKEN.value()));
        reply(ADVISORIES, 404, "{\"message\":\"Not Found\"}");
        IOException notFound = assertThrows(IOException.class, () -> client().advisories(REPO));
        assertTrue(notFound.getMessage().startsWith("GitHub shows no security advisories here (HTTP 404)"));
        assertTrue(notFound.getMessage().contains("security manager"));
        assertFalse(notFound.getMessage().contains(TOKEN.value()));
    }

    @Test
    void aClassicTokenWithTheRepoScopeReadsAdvisories() {
        replies.put(
                ADVISORIES, new Reply(403, "{\"message\":\"Forbidden\"}", Map.of("X-OAuth-Scopes", "repo, read:org")));
        IOException refused = assertThrows(IOException.class, () -> client().advisories(REPO));
        assertTrue(refused.getMessage().startsWith("GitHub refused the security advisories (Forbidden)"));
    }

    @Test
    void noAdvisoryIsAnEmptyList() throws IOException {
        reply(ADVISORIES, 200, "[]");
        assertEquals(List.of(), client().advisories(REPO).alerts());
    }

    // Dismissing an alert: the one write, after the user confirmed it

    private static JsonNode json(String body) throws IOException {
        return GitHubHttp.JSON.readTree(body);
    }

    @Test
    void dismissesADependabotAlertWithItsReasonAndComment() throws IOException {
        String path = "PATCH /repos/octocat/gh-luna/dependabot/alerts/5";
        reply(path, 200, alert(5, "high", "lodash").replace("\"state\": \"open\"", "\"state\": \"dismissed\""));
        DependabotAlert open = assertInstanceOf(
                DependabotAlert.class, SecurityClient.dependabotAlert(json(alert(5, "high", "lodash"))));
        NumberedAlert dismissed = client().dismiss(
                        REPO, open, DismissReason.DEPENDABOT_TOLERABLE_RISK, Optional.of("  only in the build  "));
        assertEquals(List.of(path), requests);
        assertEquals(
                json("{\"state\":\"dismissed\",\"dismissed_reason\":\"tolerable_risk\","
                        + "\"dismissed_comment\":\"only in the build\"}"),
                json(bodies.getFirst()));
        assertEquals(
                "dismissed", assertInstanceOf(DependabotAlert.class, dismissed).state());
        assertEquals(5, dismissed.number());
    }

    @Test
    void dismissesACodeScanningAlertWithGitHubsWordsAndNoCommentWhenNoneWasTyped() throws IOException {
        String path = "PATCH /repos/octocat/gh-luna/code-scanning/alerts/9";
        reply(path, 200, scanning(9, "critical", "error").replace("\"state\": \"open\"", "\"state\": \"dismissed\""));
        CodeScanningAlert open = SecurityClient.codeScanningAlert(json(scanning(9, "critical", "error")));
        NumberedAlert dismissed =
                client().dismiss(REPO, open, DismissReason.CODE_SCANNING_WONT_FIX, Optional.of("   "));
        assertEquals(List.of(path), requests);
        assertEquals(json("{\"state\":\"dismissed\",\"dismissed_reason\":\"won't fix\"}"), json(bodies.getFirst()));
        assertEquals(
                "dismissed",
                assertInstanceOf(CodeScanningAlert.class, dismissed).state());
    }

    @Test
    void resolvesASecretScanningAlertWithoutReadingTheSecretOrTheCommentBack() throws IOException {
        String path = "PATCH /repos/octocat/gh-luna/secret-scanning/alerts/3?hide_secret=true";
        reply(path, 200, SecretScanningFixtures.resolved(3));
        SecretScanningAlert open =
                SecurityClient.secretScanningAlert(json(SecretScanningFixtures.alert(3, "active", false)));
        NumberedAlert dismissed =
                client().dismiss(REPO, open, DismissReason.SECRET_SCANNING_REVOKED, Optional.of("rotated today"));
        assertEquals(List.of(path), requests);
        assertEquals(
                json("{\"state\":\"resolved\",\"resolution\":\"revoked\","
                        + "\"resolution_comment\":\"rotated today\"}"),
                json(bodies.getFirst()));
        SecretScanningAlert resolved = assertInstanceOf(SecretScanningAlert.class, dismissed);
        assertEquals("resolved", resolved.state());
        assertEquals("false_positive", resolved.resolution().orElseThrow().reason());
        assertFalse(resolved.toString().contains(SecretScanningFixtures.SECRET_PART));
    }

    // Reopening a dismissed or resolved alert: the other write, after the user confirmed it

    @Test
    void reopensEachKindWithAStateOpenOnItsOwnPath() throws IOException {
        String dependabot = "PATCH /repos/octocat/gh-luna/dependabot/alerts/5";
        String scanning = "PATCH /repos/octocat/gh-luna/code-scanning/alerts/9";
        String secret = "PATCH /repos/octocat/gh-luna/secret-scanning/alerts/3?hide_secret=true";
        reply(dependabot, 200, alert(5, "high", "lodash"));
        reply(scanning, 200, scanning(9, "critical", "error"));
        reply(secret, 200, SecretScanningFixtures.alert(3, "active", false));
        DependabotAlert dismissed = SecurityClient.dependabotAlert(
                json(alert(5, "high", "lodash").replace("\"state\": \"open\"", "\"state\": \"dismissed\"")));
        CodeScanningAlert dismissedScan = SecurityClient.codeScanningAlert(
                json(scanning(9, "critical", "error").replace("\"state\": \"open\"", "\"state\": \"dismissed\"")));
        SecretScanningAlert resolved = SecurityClient.secretScanningAlert(json(SecretScanningFixtures.resolved(3)));

        assertEquals("open", client().reopen(REPO, dismissed).state());
        assertEquals("open", client().reopen(REPO, dismissedScan).state());
        NumberedAlert reopened = client().reopen(REPO, resolved);
        assertEquals("open", reopened.state());
        assertFalse(reopened.toString().contains(SecretScanningFixtures.SECRET_PART));

        assertEquals(List.of(dependabot, scanning, secret), requests);
        for (String body : bodies) {
            assertEquals(json("{\"state\":\"open\"}"), json(body));
        }
    }

    @Test
    void aFixedOrOpenAlertIsNotReopenedAndNothingReachesGitHub() throws IOException {
        DependabotAlert fixed = SecurityClient.dependabotAlert(
                json(alert(5, "high", "lodash").replace("\"state\": \"open\"", "\"state\": \"fixed\"")));
        DependabotAlert auto = SecurityClient.dependabotAlert(
                json(alert(5, "high", "lodash").replace("\"state\": \"open\"", "\"state\": \"auto_dismissed\"")));
        DependabotAlert open = SecurityClient.dependabotAlert(json(alert(5, "high", "lodash")));
        for (DependabotAlert alert : List.of(fixed, auto, open)) {
            assertFalse(SecurityClient.reopenable(alert));
            assertThrows(IOException.class, () -> client().reopen(REPO, alert));
        }
        assertTrue(requests.isEmpty());
    }

    @Test
    void aRefusedReopeningNamesTheWriteScopeAndPermission() throws IOException {
        String path = "PATCH /repos/octocat/gh-luna/dependabot/alerts/5";
        reply(path, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        DependabotAlert dismissed = SecurityClient.dependabotAlert(
                json(alert(5, "high", "lodash").replace("\"state\": \"open\"", "\"state\": \"dismissed\"")));
        IOException refused = assertThrows(IOException.class, () -> client().reopen(REPO, dismissed));
        assertTrue(refused.getMessage().startsWith("GitHub refused to reopen the Dependabot alerts"));
        assertTrue(refused.getMessage().contains("security_events (or repo)"));
        assertTrue(refused.getMessage().contains("Read and write"));
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void severalAlertsAreDismissedAFewAtATimeEachReportedAndARefusalLeavesTheOthers() throws Exception {
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        List<String> asked = Collections.synchronizedList(new ArrayList<>());
        // A server of its own that answers side by side, as GitHub does
        HttpServer parallel = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        ExecutorService threads = Executors.newCachedThreadPool();
        parallel.setExecutor(threads);
        parallel.createContext("/", exchange -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                Thread.sleep(40);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            String path = exchange.getRequestURI().getPath();
            asked.add(exchange.getRequestMethod() + " " + path);
            int number = Integer.parseInt(path.substring(path.lastIndexOf('/') + 1));
            byte[] bytes = (number == 3
                            ? "{\"message\":\"Validation Failed\"}"
                            : alert(number, "high", "p" + number)
                                    .replace("\"state\": \"open\"", "\"state\": \"dismissed\""))
                    .getBytes(StandardCharsets.UTF_8);
            running.decrementAndGet();
            exchange.sendResponseHeaders(number == 3 ? 422 : 200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        parallel.start();
        try {
            List<NumberedAlert> alerts = new ArrayList<>();
            for (int number = 1; number <= 12; number++) {
                alerts.add(SecurityClient.dependabotAlert(json(alert(number, "high", "p" + number))));
            }
            Map<Integer, SecurityClient.Result> results = new ConcurrentHashMap<>();
            new SecurityClient(
                            () -> Optional.of(TOKEN),
                            "http://127.0.0.1:" + parallel.getAddress().getPort())
                    .dismissAll(
                            REPO,
                            alerts,
                            DismissReason.DEPENDABOT_NOT_USED,
                            Optional.empty(),
                            (alert, result) -> results.put(alert.number(), result));
            assertEquals(12, results.size());
            assertEquals(12, asked.size());
            assertTrue(most.get() <= SecurityClient.DISMISS_PARALLEL, "at most a few at once: " + most.get());
            assertTrue(most.get() > 1, "side by side");
            assertTrue(results.get(3).failure().orElseThrow().contains("Validation Failed"));
            assertEquals(
                    11,
                    results.values().stream()
                            .filter(result -> result.alert().isPresent())
                            .count());
        } finally {
            parallel.stop(0);
            threads.shutdownNow();
        }
    }

    @Test
    void aReasonOfAnotherKindOrATooLongCommentNeverReachesGitHub() throws IOException {
        DependabotAlert open = SecurityClient.dependabotAlert(json(alert(5, "high", "lodash")));
        assertThrows(
                IOException.class,
                () -> client().dismiss(REPO, open, DismissReason.CODE_SCANNING_FALSE_POSITIVE, Optional.empty()));
        assertThrows(
                IOException.class,
                () -> client().dismiss(
                                REPO,
                                open,
                                DismissReason.DEPENDABOT_NOT_USED,
                                Optional.of("x".repeat(DismissReason.MAX_COMMENT + 1))));
        assertTrue(requests.isEmpty());
    }

    @Test
    void eachKindHasGitHubsReasonsAndAnAdvisoryHasNone() {
        assertEquals(
                List.of("fix_started", "no_bandwidth", "tolerable_risk", "inaccurate", "not_used"),
                DismissReason.of(SecurityKind.DEPENDABOT).stream()
                        .map(DismissReason::value)
                        .toList());
        assertEquals(
                List.of("false positive", "won't fix", "used in tests"),
                DismissReason.of(SecurityKind.CODE_SCANNING).stream()
                        .map(DismissReason::value)
                        .toList());
        assertEquals(
                List.of("false_positive", "wont_fix", "revoked", "used_in_tests"),
                DismissReason.of(SecurityKind.SECRET_SCANNING).stream()
                        .map(DismissReason::value)
                        .toList());
        assertTrue(DismissReason.of(SecurityKind.ADVISORIES).isEmpty());
    }

    @Test
    void aRefusedDismissalNamesTheWriteScopeAndPermission() throws IOException {
        DependabotAlert open = SecurityClient.dependabotAlert(json(alert(5, "high", "lodash")));
        String path = "PATCH /repos/octocat/gh-luna/dependabot/alerts/5";
        replies.put(
                path,
                new Reply(
                        403,
                        "{\"message\":\"Resource not accessible by integration\"}",
                        Map.of("X-OAuth-Scopes", "read:org")));
        IOException classic = assertThrows(
                IOException.class,
                () -> client().dismiss(REPO, open, DismissReason.DEPENDABOT_NOT_USED, Optional.empty()));
        assertEquals(
                "The token cannot dismiss Dependabot alerts: it needs the security_events scope (with gh: gh auth"
                        + " refresh -s security_events)",
                classic.getMessage());
        reply(path, 403, "{\"message\":\"Resource not accessible by personal access token\"}");
        IOException fineGrained = assertThrows(
                IOException.class,
                () -> client().dismiss(REPO, open, DismissReason.DEPENDABOT_NOT_USED, Optional.empty()));
        assertEquals(
                "GitHub refused to dismiss the Dependabot alerts (Resource not accessible by personal access token):"
                        + " a classic token needs the security_events (or repo) scope, a fine-grained token the"
                        + " \"Dependabot alerts\" permission set to Read and write, and you need write access to the"
                        + " repository",
                fineGrained.getMessage());
        assertFalse(fineGrained.getMessage().contains(TOKEN.value()));
        reply(path, 422, "{\"message\":\"Alert is already dismissed\"}");
        IOException invalid = assertThrows(
                IOException.class,
                () -> client().dismiss(REPO, open, DismissReason.DEPENDABOT_NOT_USED, Optional.empty()));
        assertEquals("Alert is already dismissed", invalid.getMessage());
    }

    @Test
    void aRefusedSecretDismissalNeverCarriesTheSecret() throws IOException {
        SecretScanningAlert open =
                SecurityClient.secretScanningAlert(json(SecretScanningFixtures.alert(3, "active", false)));
        reply(
                "PATCH /repos/octocat/gh-luna/secret-scanning/alerts/3?hide_secret=true",
                500,
                "{\"message\":\"Server Error\",\"secret\":\"" + SecretScanningFixtures.SECRET + "\"}");
        IOException refused = assertThrows(
                IOException.class,
                () -> client().dismiss(REPO, open, DismissReason.SECRET_SCANNING_FALSE_POSITIVE, Optional.empty()));
        assertFalse(refused.getMessage().contains(SecretScanningFixtures.SECRET_PART), refused.getMessage());
        assertFalse(refused.getMessage().contains(TOKEN.value()));
    }

    @Test
    void aSecretAlertStaysWhenItsPlacesCannotBeRead() throws IOException {
        reply(SECRET_ALERT, 200, SecretScanningFixtures.alert(3, "unknown", false));
        reply(SECRET_LOCATIONS, 502, "{\"message\":\"Bad Gateway\"}");

        SecretScanningAlert alert =
                assertInstanceOf(SecretScanningAlert.class, client().alert(REPO, SecurityKind.SECRET_SCANNING, "3"));

        assertEquals(3, alert.number());
        assertTrue(alert.moreLocations(), "there may be more than the alert names");
    }

    @Test
    void aRepositoryGraphqlRefusesSaysWhy() {
        reply(
                "POST /graphql",
                200,
                "{\"data\": {\"repository\": null}, \"errors\": [{\"message\": \"Protected by SAML\"}]}");
        IOException refused = assertThrows(IOException.class, () -> client().fixes(REPO, List.of(1)));
        assertEquals("Protected by SAML", refused.getMessage());
    }
}
