package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * $ opens the security alerts of a repository from any of its tabs: Dependabot's open alerts, worst first, Enter reads
 * one in full and looks for the pull request that fixes it, and Enter there opens that pull request here. Tab shows the
 * code scanning alerts, where Enter on an alert opens its file at its lines, and the secret scanning alerts, where it
 * opens the first place the secret was found.
 */
class SecurityTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    static DependabotAlert alert(
            int number, AlertSeverity severity, String packageName, String ecosystem, String manifest, int daysAgo) {
        return new DependabotAlert(
                number,
                "open",
                severity,
                packageName,
                ecosystem,
                manifest,
                "runtime",
                "Prototype pollution in " + packageName,
                "### Impact\n\nVersions of `" + packageName + "` before 4.17.21 are vulnerable to prototype pollution"
                        + " through the `zipObjectDeep` function.\n\n### Patches\n\nUpgrade to 4.17.21.",
                List.of("GHSA-p6mc-m468-83gw", "CVE-2020-8203"),
                "< 4.17.21",
                Optional.of("4.17.21"),
                Optional.of(new DependabotAlert.Cvss(7.4, "CVSS:3.1/AV:N/AC:H/PR:N/UI:N/S:U/C:N/I:H/A:H")),
                NOW.minusSeconds(daysAgo * 86_400L),
                "https://github.com/octocat/gh-luna/security/dependabot/" + number);
    }

    private static final List<SecurityAlert> ALERTS = List.of(
            alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2),
            alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40),
            alert(4, AlertSeverity.LOW, "jackson-databind", "maven", "pom.xml", 1),
            alert(6, AlertSeverity.HIGH, "requests", "pip", "requirements.txt", 400));

    /** The repository on its overview, nothing open. */
    private static AppModel repository() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        return model;
    }

    private static Effect.LoadSecurityAlerts open(AppModel model) {
        return assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
    }

    /** The popup open with {@link #ALERTS} read. */
    private static AppModel listed() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = open(model);
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static List<Integer> numbers(RepoPopup.Security popup) {
        return popup.alerts().orElseThrow().stream()
                .map(alert -> Integer.parseInt(alert.id()))
                .toList();
    }

    @Test
    void dollarAsksGitHubForTheDependabotAlertsOfTheRepository() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load = open(model);
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals(SecurityKind.DEPENDABOT, load.kind());
        assertTrue(popup(model).alerts().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("r", "refresh")));
        assertTrue(AppView.hintsFor(model.state()).stream()
                .noneMatch(hint -> hint.key().equals("enter")));
    }

    @Test
    void theAlertsAreSortedWorstFirstThenNewestFirst() {
        AppModel model = listed();
        assertEquals(List.of(5, 6, 3, 4), numbers(popup(model)));
        assertEquals(
                new KeyMap.Hint("enter", "read"),
                AppView.hintsFor(model.state()).getFirst());
    }

    @Test
    void anAnswerForAnEarlierReadIsDropped() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts first = open(model);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadSecurityAlerts second = open(model);
        model.security().onSecurityAlerts(first.requestId(), new SecurityClient.Listed(ALERTS));
        assertTrue(popup(model).alerts().isEmpty());
        model.security().onSecurityAlerts(second.requestId(), new SecurityClient.Listed(ALERTS.subList(0, 1)));
        assertEquals(List.of(3), numbers(popup(model)));
    }

    @Test
    void aRefreshKeepsTheAlertsAndTheCursorOnItsAlert() {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(List.of(5, 6, 3, 4), numbers(popup(model)));
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS.subList(1, 4)));
        assertEquals("6", popup(model).selected().orElseThrow().id());
    }

    @Test
    void oOpensTheAlertUnderTheCursorOnGitHub() {
        AppModel model = listed();
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/dependabot/5"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void enterReadsTheAlertAndLooksForItsFixThenOpensThePullRequestAndEscComesBack() {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        assertEquals(5, fix.alert().number());
        assertTrue(popup(model).page().orElseThrow().lookingForFix());
        assertEquals(
                new KeyMap.Hint("↑↓", "scroll"), AppView.hintsFor(model.state()).getFirst());

        model.security()
                .onFixingPull(
                        fix.requestId(),
                        new FixingPull(
                                Optional.of(new FixingPull.Pull(
                                        77,
                                        "Bump lodash from 4.17.15 to 4.17.21",
                                        "open",
                                        "https://github.com/x/pull/77")),
                                false,
                                Optional.empty()));
        assertEquals(
                new KeyMap.Hint("enter", "pull request"),
                AppView.hintsFor(model.state()).getFirst());

        model.update(Command.OPEN);
        assertEquals(77, model.state().open().work().pull().orElseThrow().number());
        assertTrue(model.state().repoPopup().isEmpty());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals("5", popup(model).page().orElseThrow().alert().id());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back")));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).page().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void enterWithoutAFixSaysWhy() {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.update(Command.OPEN);
        assertEquals(
                Optional.of("Still looking for the pull request that fixes it"),
                popup(model).page().orElseThrow().note().map(AppState.OpenRepo.Note::text));

        model.security().onFixingPull(fix.requestId(), FixingPull.NONE);
        model.update(Command.OPEN);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(
                Optional.of("Dependabot has no pull request for this alert"),
                popup(model).page().orElseThrow().note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void aFixFoundForAnAlertClosedMeanwhileIsDropped() {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.MOVE_DOWN);
        Effect.LoadFixingPull other = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.security().onFixingPull(fix.requestId(), FixingPull.NONE);
        assertTrue(popup(model).page().orElseThrow().lookingForFix());
        model.security().onFixingPullFailure(other.requestId(), "GitHub's search limit is spent");
        assertEquals(
                Optional.of("GitHub's search limit is spent"),
                popup(model).page().orElseThrow().fixFailure());
    }

    @Test
    void dollarDoesNothingOnAPullRequest() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertEquals(Effect.NONE, model.update(Command.SECURITY));
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void popup80x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-80x24.txt", listed(), 80, 24);
    }

    @Test
    void popup120x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-120x24.txt", listed(), 120, 24);
    }

    @Test
    void popup60x16() throws IOException {
        ScreensGoldenTest.assertGolden("security-60x16.txt", listed(), 60, 16);
    }

    @Test
    void noOpenAlerts80x24() throws IOException {
        AppModel model = repository();
        model.security().onSecurityAlerts(open(model).requestId(), new SecurityClient.Listed(List.of()));
        ScreensGoldenTest.assertGolden("security-none-80x24.txt", model, 80, 24);
    }

    @Test
    void refused80x24() throws IOException {
        AppModel model = repository();
        model.security()
                .onSecurityAlertsFailure(
                        open(model).requestId(),
                        "The token cannot read Dependabot alerts: it needs the security_events scope (with gh: gh auth"
                                + " refresh -s security_events)");
        ScreensGoldenTest.assertGolden("security-refused-80x24.txt", model, 80, 24);
    }

    @Test
    void alert80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.security()
                .onFixingPull(
                        fix.requestId(),
                        new FixingPull(
                                Optional.of(new FixingPull.Pull(
                                        77,
                                        "Bump lodash from 4.17.15 to 4.17.21",
                                        "open",
                                        "https://github.com/x/pull/77")),
                                false,
                                Optional.empty()));
        ScreensGoldenTest.assertGolden("security-alert-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-alert-60x16.txt", model, 60, 16);
    }

    @Test
    void alertWithoutAFix80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.security().onFixingPull(fix.requestId(), FixingPull.NONE);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-alert-no-fix-80x24.txt", model, 80, 24);
    }

    private static final String COMMIT = "39406e42cb832f683daa691dd652a8dc36ee8930";

    static CodeScanningAlert scanning(
            int number, String securitySeverity, String ruleSeverity, String rule, String path, int line, int daysAgo) {
        return new CodeScanningAlert(
                number,
                "open",
                AlertSeverity.ofCodeScanning(securitySeverity, ruleSeverity),
                rule,
                rule,
                ruleSeverity,
                securitySeverity,
                "Unsafe use of " + rule,
                "",
                List.of("security", "external/cwe/cwe-022"),
                "CodeQL",
                "2.19.0",
                new CodeScanningAlert.Instance(
                        "refs/heads/main",
                        COMMIT,
                        path,
                        line,
                        line + 2,
                        "Unsanitized archive entry flows to a file system call."),
                NOW.minusSeconds(daysAgo * 86_400L),
                "https://github.com/octocat/gh-luna/security/code-scanning/" + number);
    }

    private static final List<SecurityAlert> SCANNING = List.of(
            scanning(7, "", "warning", "js/unused-local-variable", "src/app.js", 30, 3),
            scanning(9, "critical", "error", "js/zipslip", "src/unzip.js", 12, 20),
            scanning(8, "medium", "warning", "js/regex/missing-anchor", "src/routes/index.js", 4, 1));

    /** The help the alert read alone adds to the one from the list. */
    private static CodeScanningAlert withHelp(CodeScanningAlert alert) {
        return new CodeScanningAlert(
                alert.number(),
                alert.state(),
                alert.severity(),
                alert.ruleId(),
                alert.ruleName(),
                alert.ruleSeverity(),
                alert.securitySeverity(),
                alert.summary(),
                "# Arbitrary file access during archive extraction\n\nExtracting files from a malicious archive"
                        + " without validating the paths can write outside the destination folder.\n\n"
                        + "## Recommendation\n\nCheck that each path stays under the destination.",
                alert.tags(),
                alert.toolName(),
                alert.toolVersion(),
                alert.instance(),
                alert.createdAt(),
                alert.url());
    }

    /** The popup on the code scanning tab with {@link #SCANNING} read. */
    private static AppModel scanned() {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(SCANNING));
        return model;
    }

    @Test
    void tabShowsTheNextKindAndComesRoundShiftTabTheOneBefore() {
        AppModel model = listed();
        Effect.LoadSecurityAlerts next =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertEquals(SecurityKind.CODE_SCANNING, next.kind());
        assertEquals(PullFixtures.GH_LUNA, next.repo());
        assertEquals(SecurityKind.CODE_SCANNING, popup(model).kind());
        assertTrue(popup(model).alerts().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "kind")));

        SecurityKind[] kinds = SecurityKind.values();
        for (int step = 0; step < kinds.length; step++) {
            model.update(Command.NEXT_TAB);
        }
        assertEquals(SecurityKind.CODE_SCANNING, popup(model).kind());
        Effect.LoadSecurityAlerts back =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertEquals(SecurityKind.DEPENDABOT, back.kind());
        Effect.LoadSecurityAlerts last =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertEquals(kinds[kinds.length - 1], last.kind());
    }

    @Test
    void theAlertsOfTheKindLeftAreDropped() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts dependabot = open(model);
        Effect.LoadSecurityAlerts scanning =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security().onSecurityAlerts(dependabot.requestId(), new SecurityClient.Listed(ALERTS));
        assertTrue(popup(model).alerts().isEmpty());
        model.security().onSecurityAlerts(scanning.requestId(), new SecurityClient.Listed(SCANNING));
        assertEquals(List.of(9, 8, 7), numbers(popup(model)));
    }

    @Test
    void refreshAndBrowserActOnTheKindShown() {
        AppModel model = scanned();
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(SecurityKind.CODE_SCANNING, again.kind());
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/code-scanning/9"),
                model.update(Command.OPEN_BROWSER));
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(List.of()));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/code-scanning"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void tabDoesNothingOnAnAlert() {
        AppModel model = scanned();
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertEquals(SecurityKind.CODE_SCANNING, popup(model).kind());
    }

    @Test
    void enterReadsTheCodeScanningAlertAloneForItsRulesHelp() {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertEquals(SecurityKind.CODE_SCANNING, read.kind());
        assertEquals("9", read.id());
        assertTrue(popup(model).page().orElseThrow().reading());
        assertEquals(
                new KeyMap.Hint("enter", "file"),
                AppView.hintsFor(model.state()).getFirst());

        CodeScanningAlert full = withHelp((CodeScanningAlert) SCANNING.get(1));
        model.security().onSecurityAlert(read.requestId() + 100, full);
        assertTrue(popup(model).page().orElseThrow().reading());
        model.security().onSecurityAlert(read.requestId(), full);
        assertEquals(full, popup(model).page().orElseThrow().alert());
        assertTrue(!popup(model).page().orElseThrow().reading());
    }

    @Test
    void aReadAloneThatFailsKeepsTheListsAlertAndSaysWhy() {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlertFailure(read.requestId(), "HTTP 502");
        RepoPopup.Security.AlertPage page = popup(model).page().orElseThrow();
        assertEquals("9", page.alert().id());
        assertEquals(
                Optional.of("Cannot read the whole alert: HTTP 502"),
                page.note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void enterOnTheAlertOpensItsFileAtItsCommitAndLineAndEscComesBack() {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), withHelp((CodeScanningAlert) SCANNING.get(1)));

        Effect.ReadRemoteFile file = assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));
        assertEquals(new Effect.ReadRemoteFile(file.requestId(), PullFixtures.GH_LUNA, "src/unzip.js", COMMIT), file);
        RepoPopup.File viewer =
                assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow());
        assertEquals(11, viewer.line().getAsInt());
        assertEquals(Optional.of(COMMIT), viewer.commit());
        model.onFile(file.requestId(), "line\n".repeat(40));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/blob/" + COMMIT + "/src/unzip.js#L12"),
                model.update(Command.OPEN_BROWSER));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("9", popup(model).page().orElseThrow().alert().id());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back")));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).page().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void theReadDroppedWhileTheFileShowedIsAskedAgainOnTheWayBack() {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), withHelp((CodeScanningAlert) SCANNING.get(1)));
        Effect.LoadSecurityAlert again =
                assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.CLOSE_OVERLAY));
        assertEquals("9", again.id());
        assertTrue(popup(model).waitsFor(again.requestId()));
    }

    @Test
    void withoutACommitTheFileOpensOnGitHubAtItsLines() {
        AppModel model = scanned();
        CodeScanningAlert alert = (CodeScanningAlert) SCANNING.get(1);
        CodeScanningAlert.Instance at = alert.instance();
        CodeScanningAlert noCommit = new CodeScanningAlert(
                alert.number(),
                alert.state(),
                alert.severity(),
                alert.ruleId(),
                alert.ruleName(),
                alert.ruleSeverity(),
                alert.securitySeverity(),
                alert.summary(),
                "",
                alert.tags(),
                alert.toolName(),
                alert.toolVersion(),
                new CodeScanningAlert.Instance(at.ref(), "", at.path(), 12, 14, at.message()),
                alert.createdAt(),
                alert.url());
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), noCommit);
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/blob/main/src/unzip.js#L12-L14"),
                model.update(Command.OPEN));
    }

    @Test
    void anAlertWithoutAFileSaysSo() {
        AppModel model = scanned();
        CodeScanningAlert alert = (CodeScanningAlert) SCANNING.get(1);
        CodeScanningAlert nowhere = new CodeScanningAlert(
                alert.number(),
                alert.state(),
                alert.severity(),
                alert.ruleId(),
                alert.ruleName(),
                alert.ruleSeverity(),
                alert.securitySeverity(),
                alert.summary(),
                "",
                alert.tags(),
                alert.toolName(),
                alert.toolVersion(),
                CodeScanningAlert.Instance.NONE,
                alert.createdAt(),
                alert.url());
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), nowhere);
        assertEquals(
                new KeyMap.Hint("↑↓", "scroll"), AppView.hintsFor(model.state()).getFirst());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(
                Optional.of("This alert points at no file"),
                popup(model).page().orElseThrow().note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void codeScanning80x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-code-scanning-80x24.txt", scanned(), 80, 24);
    }

    @Test
    void codeScanning120x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-code-scanning-120x24.txt", scanned(), 120, 24);
    }

    @Test
    void codeScanning60x16() throws IOException {
        ScreensGoldenTest.assertGolden("security-code-scanning-60x16.txt", scanned(), 60, 16);
    }

    @Test
    void noAnalysis80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security()
                .onSecurityAlertsFailure(
                        load.requestId(),
                        "no analysis found: no tool has analysed the repository yet. Set up code scanning (CodeQL's default"
                                + " setup, say) in its security settings on GitHub.");
        ScreensGoldenTest.assertGolden("security-code-scanning-refused-80x24.txt", model, 80, 24);
    }

    @Test
    void codeScanningAlert80x24() throws IOException {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        ScreensGoldenTest.assertGolden("security-code-scanning-alert-reading-80x24.txt", model, 80, 24);
        model.security().onSecurityAlert(read.requestId(), withHelp((CodeScanningAlert) SCANNING.get(1)));
        ScreensGoldenTest.assertGolden("security-code-scanning-alert-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-code-scanning-alert-60x16.txt", model, 60, 16);
    }

    /** An alert of a tool that writes its rule help in HTML, as SonarQube does, with a message over two lines. */
    private static CodeScanningAlert htmlHelp() throws IOException {
        String help;
        try (InputStream in =
                Objects.requireNonNull(SecurityTest.class.getResourceAsStream("/code-scanning/html-rule-help.html"))) {
            help = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        CodeScanningAlert alert = (CodeScanningAlert) SCANNING.get(1);
        return new CodeScanningAlert(
                alert.number(),
                alert.state(),
                alert.severity(),
                "java:S2068",
                "Hard-coded credentials are security-sensitive",
                alert.ruleSeverity(),
                alert.securitySeverity(),
                "Credentials should not be <b>hard-coded</b> in a <code>String</code> &amp; **never** in `char[]`",
                help,
                alert.tags(),
                "SonarQube",
                "10.7",
                new CodeScanningAlert.Instance(
                        "refs/heads/main",
                        COMMIT,
                        "src/main/java/Db.java",
                        12,
                        12,
                        "Revoke and change this [password](1), as it is compromised.\nIt is read by <code>connect</code> &amp; `login`."),
                alert.createdAt(),
                alert.url());
    }

    @Test
    void codeScanningAlertWithHtmlHelp80x60() throws IOException {
        AppModel model = scanned();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), htmlHelp());
        ScreensGoldenTest.assertGolden("security-code-scanning-alert-html-80x60.txt", model, 80, 60);
    }

    @Test
    void aMessageItsRowCannotShowGoesWholeAboveTheHelpAndAShortOneStaysInItsRow() throws IOException {
        CodeScanningAlert alert = htmlHelp();
        String text = SecurityModel.alertDescription(alert, AppView.readerTextWidth(80));

        assertTrue(text.startsWith(
                "## Message\n\nRevoke and change this password, as it is compromised.\nIt is read by <code>connect</code> &amp; `login`.\n\n"
                        + "<h2>Why is this an issue?</h2>"));
        CodeScanningAlert shortOne = (CodeScanningAlert) SCANNING.get(1);
        assertTrue(SecurityView.messageFits(shortOne, AppView.readerTextWidth(80)));
        assertEquals(shortOne.description(), SecurityModel.alertDescription(shortOne, AppView.readerTextWidth(80)));
        assertTrue(!SecurityView.messageFits(shortOne, AppView.readerTextWidth(60)));
    }

    private static final String SECRET_COMMIT = "f14d7debf9775f957cf4f1e8176da0786431f72b";

    private static final SecretScanningAlert.Location IN_FILE =
            new SecretScanningAlert.Location("commit", "config/app.yml", 3, 3, SECRET_COMMIT, "");

    private static final SecretScanningAlert.Location IN_COMMENT = new SecretScanningAlert.Location(
            "issue_comment", "", 0, 0, "", "https://github.com/octocat/gh-luna/issues/12#issuecomment-1081119451");

    static SecretScanningAlert secret(
            int number,
            String type,
            String name,
            String provider,
            String validity,
            boolean leaked,
            boolean bypassed,
            List<SecretScanningAlert.Location> locations,
            int daysAgo) {
        return new SecretScanningAlert(
                number,
                "open",
                AlertSeverity.ofSecretScanning(validity, leaked),
                type,
                name,
                provider,
                validity,
                leaked,
                false,
                bypassed
                        ? Optional.of(new SecretScanningAlert.Bypass("hubot", NOW.minusSeconds(daysAgo * 86_400L)))
                        : Optional.empty(),
                Optional.empty(),
                locations,
                false,
                NOW.minusSeconds(daysAgo * 86_400L),
                NOW.minusSeconds(86_400L),
                "https://github.com/octocat/gh-luna/security/secret-scanning/" + number);
    }

    private static final List<SecurityAlert> SECRETS = List.of(
            secret(2, "slack_api_token", "Slack API Token", "Slack", "inactive", false, false, List.of(IN_COMMENT), 60),
            secret(
                    3,
                    "github_personal_access_token",
                    "GitHub Personal Access Token",
                    "GitHub",
                    "active",
                    false,
                    true,
                    List.of(IN_FILE),
                    14),
            secret(
                    4,
                    "aws_access_key_id",
                    "Amazon AWS Access Key ID",
                    "Amazon AWS",
                    "unknown",
                    true,
                    false,
                    List.of(),
                    5));

    /** The popup on the secret scanning tab with {@link #SECRETS} read. */
    private static AppModel secrets() {
        AppModel model = listed();
        model.update(Command.NEXT_TAB);
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertEquals(SecurityKind.SECRET_SCANNING, load.kind());
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(SECRETS));
        return model;
    }

    /** {@link #SECRETS}'s GitHub token with every place it was found, as the alert read alone gives it. */
    private static SecretScanningAlert everyPlace() {
        return ((SecretScanningAlert) SECRETS.get(1)).withLocations(List.of(IN_FILE, IN_COMMENT), true);
    }

    @Test
    void theSecretsAreSortedByTheirValidity() {
        AppModel model = secrets();
        assertEquals(List.of(4, 3, 2), numbers(popup(model)));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/secret-scanning/4"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void noOpenSecretOpensTheSecretScanningPageOnGitHub() {
        AppModel model = listed();
        model.update(Command.NEXT_TAB);
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of()));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/secret-scanning"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void enterReadsTheSecretAloneThenOpensItsFileAtTheLineAndEscComesBack() {
        AppModel model = secrets();
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertEquals(
                new Effect.LoadSecurityAlert(read.requestId(), PullFixtures.GH_LUNA, SecurityKind.SECRET_SCANNING, "3"),
                read);
        assertTrue(popup(model).page().orElseThrow().reading());
        assertEquals(
                new KeyMap.Hint("enter", "file"),
                AppView.hintsFor(model.state()).getFirst());
        model.security().onSecurityAlert(read.requestId(), everyPlace());
        assertEquals(everyPlace(), popup(model).page().orElseThrow().alert());

        Effect.ReadRemoteFile file = assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));
        assertEquals(
                new Effect.ReadRemoteFile(file.requestId(), PullFixtures.GH_LUNA, "config/app.yml", SECRET_COMMIT),
                file);
        RepoPopup.File viewer =
                assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow());
        assertEquals(2, viewer.line().getAsInt());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("3", popup(model).page().orElseThrow().alert().id());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).page().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aSecretFoundInACommentOpensTheCommentOnGitHub() {
        AppModel model = secrets();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), SECRETS.get(0));
        assertEquals(
                new KeyMap.Hint("enter", "location"),
                AppView.hintsFor(model.state()).getFirst());
        assertEquals(new Effect.OpenUrl(IN_COMMENT.webUrl()), model.update(Command.OPEN));
    }

    @Test
    void aSecretWithoutAPlaceSaysSo() {
        AppModel model = secrets();
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), SECRETS.get(2));
        assertEquals(
                new KeyMap.Hint("↑↓", "scroll"), AppView.hintsFor(model.state()).getFirst());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(
                Optional.of("GitHub names no place for this secret"),
                popup(model).page().orElseThrow().note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void secretScanning80x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-secret-scanning-80x24.txt", secrets(), 80, 24);
    }

    @Test
    void secretScanning120x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-secret-scanning-120x24.txt", secrets(), 120, 24);
    }

    @Test
    void secretScanning60x16() throws IOException {
        ScreensGoldenTest.assertGolden("security-secret-scanning-60x16.txt", secrets(), 60, 16);
    }

    @Test
    void secretScanningDisabled80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.NEXT_TAB);
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security()
                .onSecurityAlertsFailure(
                        load.requestId(),
                        "Secret scanning is disabled for the repository, or the repository was not found. Turn secret scanning"
                                + " on in the repository's security settings on GitHub. If it is on, they need admin access to"
                                + " the repository, and a token with the security_events scope or the \"Secret scanning"
                                + " alerts\" read permission.");
        ScreensGoldenTest.assertGolden("security-secret-scanning-refused-80x24.txt", model, 80, 24);
    }

    @Test
    void secretScanningAlert80x24() throws IOException {
        AppModel model = secrets();
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        ScreensGoldenTest.assertGolden("security-secret-scanning-alert-reading-80x24.txt", model, 80, 24);
        model.security().onSecurityAlert(read.requestId(), everyPlace());
        ScreensGoldenTest.assertGolden("security-secret-scanning-alert-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-secret-scanning-alert-60x16.txt", model, 60, 16);
    }

    /** A generic secret, which GitHub lists apart, beside {@link #SECRETS}: its page says it is generic. */
    @Test
    void genericSecret80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.NEXT_TAB);
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        SecretScanningAlert generic = secret(
                6,
                "http_basic_authentication_header",
                "HTTP basic authentication header",
                "Generic",
                "unknown",
                false,
                false,
                List.of(IN_FILE),
                2);
        List<SecurityAlert> all = new ArrayList<>(SECRETS);
        all.add(generic);
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(all));
        assertEquals(List.of(4, 3, 6, 2), numbers(popup(model)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("security-secret-scanning-generic-80x24.txt", model, 80, 24);
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        assertEquals("6", read.id());
        model.security().onSecurityAlert(read.requestId(), generic);
        ScreensGoldenTest.assertGolden("security-secret-scanning-generic-alert-80x24.txt", model, 80, 24);
    }

    static SecurityAdvisory advisory(String ghsa, AlertSeverity severity, String state, String cve, int daysAgo) {
        boolean published = state.equals("published") || state.equals("closed");
        return new SecurityAdvisory(
                ghsa,
                cve,
                state,
                severity,
                "Path traversal in the archive reader",
                "### Impact\n\nA crafted archive writes files outside the folder it is extracted to.\n\n"
                        + "### Patches\n\nUpgrade to 1.2.3.",
                Optional.of(new DependabotAlert.Cvss(9.1, "CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:N")),
                List.of(new SecurityAdvisory.Cwe("CWE-22", "Path Traversal")),
                List.of(
                        new SecurityAdvisory.Vulnerability(
                                "maven", "io.github.jonesbusy:gh-luna", "< 1.2.3", "1.2.3", List.of("Archive.extract")),
                        new SecurityAdvisory.Vulnerability("npm", "gh-luna-web", "<= 0.4.0", "", List.of())),
                // Each state its case: credited reporters, a finder only, a private report, nobody
                switch (state) {
                    case "published" ->
                        List.of(
                                new SecurityAdvisory.Credit("alice", "reporter", "accepted"),
                                new SecurityAdvisory.Credit("dave", "reporter", "pending"),
                                new SecurityAdvisory.Credit("bob", "finder", "accepted"),
                                new SecurityAdvisory.Credit("carol", "remediation_developer", "declined"));
                    case "draft" -> List.of(new SecurityAdvisory.Credit("bob", "finder", "accepted"));
                    default -> List.of();
                },
                state.equals("triage") ? "eve" : "octocat",
                published ? "hubot" : "",
                NOW.minusSeconds(daysAgo * 86_400L),
                NOW.minusSeconds(daysAgo * 43_200L),
                published ? NOW.minusSeconds(daysAgo * 21_600L) : Instant.EPOCH,
                state.equals("closed") ? NOW.minusSeconds(86_400L) : Instant.EPOCH,
                "https://github.com/octocat/gh-luna/security/advisories/" + ghsa,
                state.equals("triage"));
    }

    private static final List<SecurityAlert> ADVISORIES = List.of(
            advisory("GHSA-mnop-qrst-uvwx", AlertSeverity.MEDIUM, "triage", "", 3),
            advisory("GHSA-abcd-efgh-ijkl", AlertSeverity.CRITICAL, "published", "CVE-2026-1234", 40),
            advisory("GHSA-wxyz-2345-6789", AlertSeverity.LOW, "closed", "CVE-2025-0042", 200),
            advisory("GHSA-hjkm-npqr-stuv", AlertSeverity.HIGH, "draft", "", 10));

    private static List<String> ids(RepoPopup.Security popup) {
        return popup.alerts().orElseThrow().stream().map(SecurityAlert::id).toList();
    }

    /** The popup on the advisories tab, Shift+Tab from Dependabot's coming round to the last, with {@link #ADVISORIES}. */
    private static AppModel advisories() {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertEquals(SecurityKind.ADVISORIES, load.kind());
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ADVISORIES));
        return model;
    }

    @Test
    void theAdvisoriesOfEveryStateAreSortedWorstFirst() {
        AppModel model = advisories();
        assertEquals(
                List.of("GHSA-abcd-efgh-ijkl", "GHSA-hjkm-npqr-stuv", "GHSA-mnop-qrst-uvwx", "GHSA-wxyz-2345-6789"),
                ids(popup(model)));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/advisories/GHSA-abcd-efgh-ijkl"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void aRefreshKeepsTheCursorOnItsAdvisoryByItsGhsaIdentifier() {
        AppModel model = advisories();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(SecurityKind.ADVISORIES, again.kind());
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ADVISORIES.subList(0, 2)));
        assertEquals(
                "GHSA-mnop-qrst-uvwx", popup(model).selected().orElseThrow().id());
    }

    @Test
    void enterShowsTheAdvisoryFromTheListAndAsksNothing() {
        AppModel model = advisories();
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        RepoPopup.Security.AlertPage page = popup(model).page().orElseThrow();
        assertEquals(ADVISORIES.get(1), page.alert());
        assertTrue(!page.reading());
        assertEquals(
                new KeyMap.Hint("↑↓", "scroll"), AppView.hintsFor(model.state()).getFirst());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).page().isPresent());
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/advisories/GHSA-abcd-efgh-ijkl"),
                model.update(Command.OPEN_BROWSER));
        String text = SecurityModel.alertDescription(page.alert(), AppView.readerTextWidth(80));
        assertTrue(text.contains("`io.github.jonesbusy:gh-luna (maven)`: vulnerable < 1.2.3, patched 1.2.3"));
        assertTrue(text.contains("`gh-luna-web (npm)`: vulnerable <= 0.4.0, patched in no version yet"));
        assertTrue(text.contains("@carol (remediation developer, declined)"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).page().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void noAdvisoryOpensTheAdvisoriesPageOnGitHub() {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of()));
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/advisories"),
                model.update(Command.OPEN_BROWSER));
    }

    @Test
    void advisories80x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-advisories-80x24.txt", advisories(), 80, 24);
    }

    @Test
    void advisories120x24() throws IOException {
        ScreensGoldenTest.assertGolden("security-advisories-120x24.txt", advisories(), 120, 24);
    }

    @Test
    void advisories60x16() throws IOException {
        ScreensGoldenTest.assertGolden("security-advisories-60x16.txt", advisories(), 60, 16);
    }

    @Test
    void noAdvisory80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of()));
        ScreensGoldenTest.assertGolden("security-advisories-none-80x24.txt", model, 80, 24);
    }

    @Test
    void advisoriesRefused80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        model.security()
                .onSecurityAlertsFailure(
                        load.requestId(),
                        "GitHub refused the security advisories (Must have admin rights to Repository.): a classic token needs"
                                + " the repo scope, a fine-grained token the \"Repository security advisories\" read"
                                + " permission, and you need admin access (or the security manager role) to the repository");
        ScreensGoldenTest.assertGolden("security-advisories-refused-80x24.txt", model, 80, 24);
    }

    @Test
    void theAdvisoriesNameWhoReportedThem() {
        AppModel model = advisories();
        RepoPopup.Security popup =
                (RepoPopup.Security) model.state().repoPopup().orElseThrow();
        assertEquals(
                List.of("alice +1", "bob", "eve", "–"),
                popup.rows().stream()
                        .map(alert -> ((SecurityAdvisory) alert).reporterLabel())
                        .toList());
        assertTrue(SecurityModel.alertDescription(popup.rows().getFirst(), AppView.readerTextWidth(80))
                .contains("- @dave (reporter, pending)"));
    }

    @Test
    void advisoryReportedPrivately80x24() throws IOException {
        AppModel model = advisories();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("security-advisories-private-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-advisory-private-80x24.txt", model, 80, 24);
    }

    @Test
    void advisory80x24() throws IOException {
        AppModel model = advisories();
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-advisory-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-advisory-120x24.txt", model, 120, 24);
        ScreensGoldenTest.assertGolden("security-advisory-60x16.txt", model, 60, 16);
    }

    @Test
    void aListReadAgainWhileAFileShowedIsAskedOnTheWayBack() {
        AppModel model = scanned();
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        model.update(Command.OPEN);
        assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(List.of(SCANNING.getFirst())));

        Effect back = model.update(Command.CLOSE_OVERLAY);

        Effect.LoadSecurityAlerts asked = Effects.find(back, Effect.LoadSecurityAlerts.class);
        model.security().onSecurityAlerts(asked.requestId(), new SecurityClient.Listed(List.of(SCANNING.getFirst())));
        assertEquals(1, popup(model).allRows().size());
    }
}
