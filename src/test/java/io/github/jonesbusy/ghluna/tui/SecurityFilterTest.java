package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@code /} filters the alerts of the kind shown in the security popup, in the language of the other lists: words,
 * {@code -}, quotes, and qualifiers close to GitHub's own alert filters, each kind with its own. Tab completes a
 * qualifier while the keyword is typed and switches the kind only otherwise, Esc clears the keyword before it closes,
 * and each kind keeps its keyword while the popup is open.
 */
class SecurityFilterTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    private static DependabotAlert dependabot(
            int number, AlertSeverity severity, String name, String ecosystem, String scope, boolean patched) {
        DependabotAlert base = SecurityTest.alert(number, severity, name, ecosystem, "package-lock.json", number);
        return new DependabotAlert(
                base.number(),
                base.state(),
                base.severity(),
                base.packageName(),
                base.ecosystem(),
                ecosystem.equals("maven") ? "pom.xml" : "web/package-lock.json",
                scope,
                base.summary(),
                base.description(),
                base.ids(),
                base.vulnerableRange(),
                patched ? base.patchedVersion() : Optional.empty(),
                base.cvss(),
                base.createdAt(),
                base.url());
    }

    private static final List<SecurityAlert> ALERTS = List.of(
            dependabot(3, AlertSeverity.MEDIUM, "minimist", "npm", "development", true),
            dependabot(5, AlertSeverity.CRITICAL, "lodash", "npm", "runtime", true),
            dependabot(4, AlertSeverity.LOW, "jackson-databind", "maven", "runtime", false),
            dependabot(6, AlertSeverity.HIGH, "requests", "pip", "development", true));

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

    private static AppModel listed() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static Effect type(AppModel model, String text) {
        Effect last = Effect.NONE;
        for (int codePoint : text.codePoints().toArray()) {
            last = model.update(new Action.Type(codePoint));
        }
        return last;
    }

    private static List<String> ids(AppModel model) {
        return popup(model).rows().stream().map(SecurityAlert::id).toList();
    }

    private static List<String> filtered(List<SecurityAlert> alerts, String keyword) {
        FilterQuery query = FilterQuery.parse(keyword);
        return alerts.stream()
                .filter(alert -> SecurityFilter.keeps(alert, query, Map.of()))
                .map(SecurityAlert::id)
                .toList();
    }

    @Test
    void slashTypesTheKeywordAndTheListNarrowsAsItIsTyped() {
        AppModel model = listed();
        assertEquals(Effect.NONE, model.update(Command.START_FILTER));
        assertTrue(model.state().filtering());
        assertEquals(KeyMap.SECURITY_FILTER_HINTS, AppView.hintsFor(model.state()));
        type(model, "lod");
        assertEquals(List.of("5"), ids(model));
        // The letters are text, x and o among them
        type(model, "x");
        assertEquals(List.of(), ids(model));
    }

    @Test
    void wordsMinusAndQuotesWorkAsOnTheOtherLists() {
        assertEquals(List.of("5", "3"), filtered(sorted(), "npm"));
        assertEquals(List.of("6", "4"), filtered(sorted(), "-npm"));
        assertEquals(List.of("3"), filtered(sorted(), "\"in minimist\""));
        // An unknown qualifier is text
        assertEquals(List.of(), filtered(sorted(), "milestone:1"));
        // The number and the advisory's identifiers are on screen: they match
        assertEquals(List.of("4"), filtered(sorted(), "#4"));
        assertEquals(4, filtered(sorted(), "CVE-2020-8203").size());
    }

    private static List<SecurityAlert> sorted() {
        return ALERTS.stream().sorted(RepoPopup.Security.ORDER).toList();
    }

    @Test
    void dependabotQualifiers() {
        assertEquals(List.of("5"), filtered(sorted(), "severity:critical"));
        assertEquals(List.of("3"), filtered(sorted(), "severity:moderate"));
        assertEquals(List.of("4"), filtered(sorted(), "ecosystem:maven"));
        assertEquals(List.of("4"), filtered(sorted(), "package:jackson"));
        assertEquals(List.of("4"), filtered(sorted(), "manifest:pom"));
        assertEquals(List.of("6", "3"), filtered(sorted(), "scope:development"));
        assertEquals(List.of("5", "6", "3"), filtered(sorted(), "has:patch"));
        assertEquals(List.of("4"), filtered(sorted(), "-has:patch"));
        // has:fix knows only what a lookup said
        assertEquals(List.of(), filtered(sorted(), "has:fix"));
        assertEquals(
                List.of("6"),
                sorted().stream()
                        .filter(alert -> SecurityFilter.keeps(
                                alert, FilterQuery.parse("has:fix"), Map.of("6", true, "5", false)))
                        .map(SecurityAlert::id)
                        .toList());
    }

    @Test
    void codeScanningQualifiers() {
        List<SecurityAlert> scanning = List.of(
                SecurityTest.scanning(7, "", "warning", "js/unused-local-variable", "src/app.js", 30, 3),
                SecurityTest.scanning(9, "critical", "error", "js/zipslip", "src/unzip.js", 12, 20));
        assertEquals(List.of("9"), filtered(scanning, "severity:critical"));
        assertEquals(List.of("7"), filtered(scanning, "severity:warning"));
        assertEquals(List.of("7", "9"), filtered(scanning, "tool:codeql"));
        assertEquals(List.of("9"), filtered(scanning, "rule:zipslip"));
        assertEquals(List.of("9"), filtered(scanning, "path:unzip"));
        assertEquals(List.of("7", "9"), filtered(scanning, "tag:security"));
        assertEquals(List.of("7", "9"), filtered(scanning, "cwe:22"));
        assertEquals(List.of("7", "9"), filtered(scanning, "cwe:CWE-022"));
        assertEquals(List.of(), filtered(scanning, "cwe:79"));
        assertEquals(List.of("7", "9"), filtered(scanning, "branch:main"));
    }

    private static SecretScanningAlert secret(int number, String validity, boolean bypassed, boolean leaked) {
        return new SecretScanningAlert(
                number,
                "open",
                AlertSeverity.ofSecretScanning(validity, leaked),
                number == 3 ? "github_personal_access_token" : "aws_access_key_id",
                number == 3 ? "GitHub Personal Access Token" : "AWS Access Key ID",
                number == 3 ? "GitHub" : "AWS",
                validity,
                leaked,
                number == 4,
                bypassed ? Optional.of(new SecretScanningAlert.Bypass("hubot", NOW)) : Optional.empty(),
                Optional.empty(),
                List.of(),
                false,
                NOW,
                NOW,
                "https://github.com/octocat/gh-luna/security/secret-scanning/" + number);
    }

    @Test
    void secretScanningQualifiers() {
        List<SecurityAlert> secrets = List.of(secret(3, "active", true, true), secret(4, "inactive", false, false));
        assertEquals(List.of("3"), filtered(secrets, "validity:active"));
        assertEquals(List.of("4"), filtered(secrets, "validity:inactive"));
        assertEquals(List.of("4"), filtered(secrets, "provider:aws"));
        assertEquals(List.of("3"), filtered(secrets, "type:personal"));
        assertEquals(List.of("3"), filtered(secrets, "is:bypassed"));
        assertEquals(List.of("3"), filtered(secrets, "is:public"));
        assertEquals(List.of("4"), filtered(secrets, "is:multi-repo"));
    }

    @Test
    void isGenericKeepsTheSecretsOfAGenericPattern() {
        SecretScanningAlert header = SecurityTest.secret(
                6,
                "http_basic_authentication_header",
                "HTTP basic authentication header",
                "Generic",
                "unknown",
                false,
                false,
                List.of(),
                1);
        List<SecurityAlert> secrets = List.of(secret(3, "active", true, true), header);
        assertTrue(header.generic());
        assertEquals(List.of("6"), filtered(secrets, "is:generic"));
        assertEquals(List.of("3"), filtered(secrets, "-is:generic"));
        assertTrue(SecurityFilter.qualifiers(SecurityKind.SECRET_SCANNING).contains("is:generic"));
    }

    private static SecurityAdvisory advisory(String ghsa, String state, String cve, String ecosystem, String name) {
        return new SecurityAdvisory(
                ghsa,
                cve,
                state,
                AlertSeverity.HIGH,
                "Path traversal in " + name,
                "",
                Optional.empty(),
                List.of(),
                List.of(new SecurityAdvisory.Vulnerability(ecosystem, name, "< 2", "2", List.of())),
                List.of(),
                "",
                "",
                NOW,
                NOW,
                Instant.EPOCH,
                Instant.EPOCH,
                "https://github.com/octocat/gh-luna/security/advisories/" + ghsa);
    }

    @Test
    void advisoryQualifiers() {
        List<SecurityAlert> advisories = List.of(
                advisory("GHSA-aaaa-bbbb-cccc", "draft", "", "npm", "gh-luna-web"),
                advisory("GHSA-dddd-eeee-ffff", "published", "CVE-2026-1234", "maven", "gh-luna-core"));
        assertEquals(List.of("GHSA-aaaa-bbbb-cccc"), filtered(advisories, "state:draft"));
        assertEquals(List.of("GHSA-aaaa-bbbb-cccc"), filtered(advisories, "is:private"));
        assertEquals(List.of("GHSA-dddd-eeee-ffff"), filtered(advisories, "-is:private"));
        assertEquals(List.of("GHSA-dddd-eeee-ffff"), filtered(advisories, "cve:2026"));
        assertEquals(List.of("GHSA-dddd-eeee-ffff"), filtered(advisories, "ecosystem:maven"));
        assertEquals(List.of("GHSA-aaaa-bbbb-cccc"), filtered(advisories, "package:web"));
        assertEquals(2, filtered(advisories, "severity:high").size());
        List<SecurityAlert> credited = List.of(
                SecurityTest.advisory("GHSA-pppp-pppp-pppp", AlertSeverity.HIGH, "published", "", 3),
                SecurityTest.advisory("GHSA-dddd-dddd-dddd", AlertSeverity.HIGH, "draft", "", 3),
                SecurityTest.advisory("GHSA-tttt-tttt-tttt", AlertSeverity.HIGH, "triage", "", 3));
        assertEquals(List.of("GHSA-pppp-pppp-pppp"), filtered(credited, "reporter:alice"));
        // A finder reports too, and so does the author of a private report
        assertEquals(List.of("GHSA-pppp-pppp-pppp", "GHSA-dddd-dddd-dddd"), filtered(credited, "reporter:bob"));
        assertEquals(List.of("GHSA-tttt-tttt-tttt"), filtered(credited, "reporter:eve"));
        assertEquals(List.of("GHSA-pppp-pppp-pppp"), filtered(credited, "credit:carol"));
        assertEquals(List.of(), filtered(credited, "reporter:carol"));
    }

    @Test
    void tabCompletesAQualifierWhileTypingAndSwitchesTheKindOnlyOtherwise() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "sev");
        // KeyMap gives Tab as COMPLETE while the keyword is typed
        assertEquals(Effect.NONE, model.update(Command.COMPLETE));
        assertEquals("severity:", popup(model).filter().keyword());
        assertEquals(SecurityKind.DEPENDABOT, popup(model).kind());
        type(model, "cr");
        model.update(Command.COMPLETE);
        assertEquals("severity:critical ", popup(model).filter().keyword());
        assertEquals(List.of("5"), ids(model));

        // A move ends typing: Tab now switches the kind
        model.update(Command.MOVE_DOWN);
        assertFalse(model.state().filtering());
        assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertEquals(SecurityKind.CODE_SCANNING, popup(model).kind());
    }

    @Test
    void eachKindKeepsItsOwnKeywordWhileThePopupIsOpen() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "lodash");
        model.update(Command.MOVE_UP);
        Effect.LoadSecurityAlerts scanning =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertEquals("", popup(model).filter().keyword());
        model.security().onSecurityAlerts(scanning.requestId(), new SecurityClient.Listed(List.of()));
        model.update(Command.PREVIOUS_TAB);
        assertEquals("lodash", popup(model).filter().keyword());
        assertFalse(popup(model).filter().typing());
    }

    @Test
    void escClearsTheKeywordThenClosesThePopup() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "npm");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", popup(model).filter().keyword());
        assertEquals(4, ids(model).size());

        model.update(Command.START_FILTER);
        type(model, "npm");
        model.update(Command.MOVE_DOWN);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "clear")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", popup(model).filter().keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aMoveKeepsTheKeywordSoEnterXAndOActOnTheFilteredList() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "pip");
        model.update(Command.MOVE_DOWN);
        assertEquals("pip", popup(model).filter().keyword());
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/security/dependabot/6"),
                model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE);
        assertEquals("6", popup(model).dismissal().orElseThrow().alert().id());
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        assertEquals(6, fix.alert().number());
    }

    @Test
    void enterWhileTypingReadsTheAlertUnderTheCursor() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "requests");
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        assertEquals(6, fix.alert().number());
        assertFalse(popup(model).filter().typing());
    }

    @Test
    void hasFixLooksTheFixesUpOnceAndFiltersOnTheAnswer() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        Effect.LoadAlertFixes lookup = assertInstanceOf(Effect.LoadAlertFixes.class, type(model, "has:fix"));
        assertEquals(List.of(5, 6, 3, 4), lookup.numbers());
        assertEquals(List.of(), ids(model));
        // Asked already: typing on asks nothing more
        assertEquals(Effect.NONE, type(model, " "));
        model.security().onAlertFixes(lookup.requestId(), Map.of(5, true, 6, false, 3, true, 4, false));
        assertEquals(List.of("5", "3"), ids(model));
        assertEquals(Effect.NONE, model.update(Command.BACKSPACE));
    }

    @Test
    void aFailedLookupIsNotAskedAgainUntilRefresh() throws IOException {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        Effect.LoadAlertFixes lookup = assertInstanceOf(Effect.LoadAlertFixes.class, type(model, "has:fix"));
        model.security().onAlertFixesFailure(lookup.requestId(), "Resource not accessible by integration");
        assertEquals(Effect.NONE, type(model, " "));
        model.update(Command.MOVE_DOWN);
        assertEquals(KeyMap.SECURITY_NO_MATCH_HINTS, AppView.hintsFor(model.state()));
        ScreensGoldenTest.assertGolden("security-filter-fixes-failed-80x24.txt", model, 80, 24);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertInstanceOf(
                Effect.LoadAlertFixes.class,
                model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS)));
    }

    @Test
    void filtering80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "scope:");
        ScreensGoldenTest.assertGolden("security-filter-typing-80x24.txt", model, 80, 24);
    }

    @Test
    void filtered80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "npm");
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("security-filtered-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-filtered-60x16.txt", model, 60, 16);
    }

    @Test
    void noMatch80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "severity:critical -lodash");
        ScreensGoldenTest.assertGolden("security-filter-none-80x24.txt", model, 80, 24);
    }

    @Test
    void aPastedKeywordLooksTheFixesUpToo() {
        AppModel model = listed();
        model.update(Command.START_FILTER);

        Effect pasted = model.update(new Action.Paste("has:fix"));

        assertEquals(
                List.of(5, 6, 3, 4),
                Effects.find(pasted, Effect.LoadAlertFixes.class).numbers());
    }

    @Test
    void theFixesKnownKeepFilteringWhileTheyAreReadAgain() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        Effect.LoadAlertFixes lookup = assertInstanceOf(Effect.LoadAlertFixes.class, type(model, "has:fix"));
        model.security().onAlertFixes(lookup.requestId(), Map.of(5, true, 6, false, 3, true, 4, false));
        model.update(Command.MOVE_DOWN);

        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(List.of("5", "3"), ids(model));
        Effect.LoadAlertFixes fresh = Effects.find(
                model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS)),
                Effect.LoadAlertFixes.class);
        assertEquals(List.of("5", "3"), ids(model), "nothing blinks while GitHub is asked again");
        assertEquals(List.of(5, 6, 3, 4), fresh.numbers());

        model.security().onAlertFixes(fresh.requestId(), Map.of(5, false, 6, true, 3, true, 4, false));
        assertEquals(List.of("6", "3"), ids(model));
    }

    @Test
    void theFixesOfAlertsReadAgainOnTheWayBackAreLookedUpOnceTheyAreThere() {
        DependabotAlert base = dependabot(5, AlertSeverity.CRITICAL, "lodash", "npm", "runtime", true);
        DependabotAlert linking = new DependabotAlert(
                base.number(),
                base.state(),
                base.severity(),
                base.packageName(),
                base.ecosystem(),
                base.manifest(),
                base.scope(),
                base.summary(),
                "See #7.",
                base.ids(),
                base.vulnerableRange(),
                base.patchedVersion(),
                base.cvss(),
                base.createdAt(),
                base.url());
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of(linking)));
        model.update(Command.START_FILTER);
        Effect.LoadAlertFixes lookup = assertInstanceOf(Effect.LoadAlertFixes.class, type(model, "has:fix"));
        model.security().onAlertFixes(lookup.requestId(), Map.of(5, true));
        model.update(Command.MOVE_DOWN);
        model.update(Command.REFRESH);
        model.update(Command.OPEN);
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference reference = Effects.find(model.update(Command.OPEN), Effect.ResolveReference.class);
        model.onReference(reference.requestId(), WorkItem.Kind.ISSUE);

        Effect back = model.update(Command.CLOSE_OVERLAY);

        assertTrue(
                Effects.flatten(back).stream().noneMatch(Effect.LoadAlertFixes.class::isInstance),
                "a lookup of the old rows would stand in for the one of the new rows");
        Effect.LoadSecurityAlerts alerts = Effects.find(back, Effect.LoadSecurityAlerts.class);
        assertEquals(
                List.of(5, 6, 3, 4),
                Effects.find(
                                model.security()
                                        .onSecurityAlerts(alerts.requestId(), new SecurityClient.Listed(ALERTS)),
                                Effect.LoadAlertFixes.class)
                        .numbers());
    }
}
