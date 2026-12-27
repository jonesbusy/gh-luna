package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
import io.github.jonesbusy.ghluna.github.SecurityAdvisory;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@code S} in the security popup offers the orders of the kind shown, in the popup the other lists use: Enter sorts,
 * Esc closes unchanged, the cursor stays on its alert, the count names an order other than the default, and each kind
 * keeps its own while the popup is open.
 */
class SecuritySortTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    private static final List<SecurityAlert> ALERTS = List.of(
            SecurityTest.alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2),
            SecurityTest.alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40),
            SecurityTest.alert(4, AlertSeverity.LOW, "jackson-databind", "maven", "pom.xml", 1),
            SecurityTest.alert(6, AlertSeverity.HIGH, "requests", "pip", "requirements.txt", 400));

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

    private static AppModel listed(List<SecurityAlert> alerts, Optional<String> next) {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(alerts, next));
        return model;
    }

    private static AppModel listed() {
        return listed(ALERTS, Optional.empty());
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static List<String> ids(AppModel model) {
        return popup(model).rows().stream().map(SecurityAlert::id).toList();
    }

    /** S, then the order {@code label} chosen with the arrows and Enter. */
    private static void sortBy(AppModel model, String label) {
        model.update(Command.SORT);
        AppState.SortMenu menu = model.state().sortMenu().orElseThrow();
        int target = menu.options().indexOf(label);
        assertTrue(target >= 0, label + " is offered");
        while (model.state().sortMenu().orElseThrow().cursor() < target) {
            model.update(Command.MOVE_DOWN);
        }
        while (model.state().sortMenu().orElseThrow().cursor() > target) {
            model.update(Command.MOVE_UP);
        }
        model.update(Command.OPEN);
        assertTrue(model.state().sortMenu().isEmpty());
    }

    @Test
    void sOffersTheOrdersOfTheKindShownTheDefaultFirstAndTheCurrentOneUnderTheCursor() {
        AppModel model = listed();
        model.update(Command.SORT);
        AppState.SortMenu menu = model.state().sortMenu().orElseThrow();
        assertEquals(List.of("severity", "newest", "oldest", "package", "manifest", "EPSS"), menu.options());
        assertEquals(0, menu.cursor());
        model.update(Command.CLOSE_OVERLAY);
        sortBy(model, "package");
        model.update(Command.SORT);
        assertEquals(3, model.state().sortMenu().orElseThrow().cursor());
    }

    @Test
    void eachKindOffersItsOwnOrders() {
        assertEquals(
                List.of(
                        AlertSort.SEVERITY,
                        AlertSort.NEWEST,
                        AlertSort.OLDEST,
                        AlertSort.RULE,
                        AlertSort.FILE,
                        AlertSort.TOOL),
                AlertSort.choices(SecurityKind.CODE_SCANNING));
        assertEquals(
                List.of("validity", "newest", "oldest", "kind of secret", "provider"),
                AlertSort.choices(SecurityKind.SECRET_SCANNING).stream()
                        .map(sort -> sort.label(SecurityKind.SECRET_SCANNING))
                        .toList());
        assertEquals(
                List.of("severity", "recently updated", "newest published", "state", "GHSA", "reporter"),
                AlertSort.choices(SecurityKind.ADVISORIES).stream()
                        .map(sort -> sort.label(SecurityKind.ADVISORIES))
                        .toList());
    }

    @Test
    void dependabotOrders() {
        AppModel model = listed();
        assertEquals(List.of("5", "6", "3", "4"), ids(model));
        sortBy(model, "newest");
        assertEquals(List.of("4", "3", "5", "6"), ids(model));
        sortBy(model, "oldest");
        assertEquals(List.of("6", "5", "3", "4"), ids(model));
        sortBy(model, "package");
        assertEquals(List.of("4", "5", "3", "6"), ids(model));
        sortBy(model, "manifest");
        assertEquals(List.of("3", "4", "6", "5"), ids(model));
        sortBy(model, "severity");
        assertEquals(List.of("5", "6", "3", "4"), ids(model));
    }

    @Test
    void codeScanningOrders() {
        List<SecurityAlert> scanning = List.of(
                SecurityTest.scanning(7, "", "warning", "js/unused-local-variable", "src/app.js", 30, 3),
                SecurityTest.scanning(9, "critical", "error", "js/zipslip", "src/unzip.js", 12, 20),
                SecurityTest.scanning(8, "medium", "warning", "js/regex/missing-anchor", "src/app.js", 4, 1));
        assertEquals(List.of("8", "7", "9"), sorted(scanning, AlertSort.RULE));
        assertEquals(List.of("8", "7", "9"), sorted(scanning, AlertSort.FILE));
        assertEquals(List.of("8", "7", "9"), sorted(scanning, AlertSort.NEWEST));
        // Every alert has the same tool: the default order breaks the tie
        assertEquals(List.of("9", "8", "7"), sorted(scanning, AlertSort.TOOL));
    }

    private static List<String> sorted(List<SecurityAlert> alerts, AlertSort sort) {
        return sort.sorted(alerts.stream().sorted(RepoPopup.Security.ORDER).toList()).stream()
                .map(SecurityAlert::id)
                .toList();
    }

    private static SecretScanningAlert secret(int number, String type, String provider, String validity) {
        return new SecretScanningAlert(
                number,
                "open",
                AlertSeverity.ofSecretScanning(validity, false),
                type,
                type,
                provider,
                validity,
                false,
                false,
                Optional.empty(),
                Optional.empty(),
                List.of(),
                false,
                NOW.minusSeconds(number * 3600L),
                NOW,
                "https://github.com/octocat/gh-luna/security/secret-scanning/" + number);
    }

    @Test
    void secretScanningOrders() {
        List<SecurityAlert> secrets = List.of(
                secret(1, "Slack Token", "Slack", "inactive"),
                secret(2, "AWS Access Key ID", "AWS", "active"),
                secret(3, "GitHub Personal Access Token", "GitHub", "unknown"));
        assertEquals(List.of("2", "3", "1"), sorted(secrets, AlertSort.SEVERITY));
        assertEquals(List.of("2", "3", "1"), sorted(secrets, AlertSort.SECRET_TYPE));
        assertEquals(List.of("2", "3", "1"), sorted(secrets, AlertSort.PROVIDER));
        assertEquals(List.of("3", "2", "1"), sorted(secrets, AlertSort.OLDEST));
    }

    private static SecurityAdvisory advisory(
            String ghsa, String state, int updatedDaysAgo, Optional<Integer> published) {
        return new SecurityAdvisory(
                ghsa,
                "",
                state,
                AlertSeverity.HIGH,
                "Summary of " + ghsa,
                "",
                Optional.empty(),
                List.of(),
                List.of(),
                List.of(),
                "",
                "",
                NOW.minusSeconds(86_400L * 100),
                NOW.minusSeconds(86_400L * updatedDaysAgo),
                published.map(days -> NOW.minusSeconds(86_400L * days)).orElse(Instant.EPOCH),
                Instant.EPOCH,
                "https://github.com/octocat/gh-luna/security/advisories/" + ghsa);
    }

    @Test
    void advisoryOrders() {
        List<SecurityAlert> advisories = List.of(
                advisory("GHSA-cccc-cccc-cccc", "published", 9, Optional.of(9)),
                advisory("GHSA-aaaa-aaaa-aaaa", "draft", 1, Optional.empty()),
                advisory("GHSA-bbbb-bbbb-bbbb", "closed", 5, Optional.of(30)));
        assertEquals(
                List.of("GHSA-aaaa-aaaa-aaaa", "GHSA-bbbb-bbbb-bbbb", "GHSA-cccc-cccc-cccc"),
                sorted(advisories, AlertSort.UPDATED));
        assertEquals(
                List.of("GHSA-cccc-cccc-cccc", "GHSA-bbbb-bbbb-bbbb", "GHSA-aaaa-aaaa-aaaa"),
                sorted(advisories, AlertSort.PUBLISHED));
        assertEquals(
                List.of("GHSA-aaaa-aaaa-aaaa", "GHSA-cccc-cccc-cccc", "GHSA-bbbb-bbbb-bbbb"),
                sorted(advisories, AlertSort.STATE));
        assertEquals(
                List.of("GHSA-aaaa-aaaa-aaaa", "GHSA-bbbb-bbbb-bbbb", "GHSA-cccc-cccc-cccc"),
                sorted(advisories, AlertSort.GHSA));
    }

    @Test
    void advisoriesSortByReporterNobodyLast() {
        List<SecurityAlert> advisories = List.of(
                SecurityTest.advisory("GHSA-cccc-cccc-cccc", AlertSeverity.HIGH, "closed", "", 3),
                SecurityTest.advisory("GHSA-tttt-tttt-tttt", AlertSeverity.HIGH, "triage", "", 3),
                SecurityTest.advisory("GHSA-pppp-pppp-pppp", AlertSeverity.HIGH, "published", "", 3),
                SecurityTest.advisory("GHSA-dddd-dddd-dddd", AlertSeverity.HIGH, "draft", "", 3));
        assertEquals(
                List.of("GHSA-pppp-pppp-pppp", "GHSA-dddd-dddd-dddd", "GHSA-tttt-tttt-tttt", "GHSA-cccc-cccc-cccc"),
                sorted(advisories, AlertSort.REPORTER));
    }

    @Test
    void theCursorStaysOnItsAlertAndEscLeavesTheOrderUnchanged() {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        assertEquals("6", popup(model).selected().orElseThrow().id());
        sortBy(model, "package");
        assertEquals("6", popup(model).selected().orElseThrow().id());
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().sortMenu().isEmpty());
        assertEquals(AlertSort.PACKAGE, popup(model).sort());
        assertTrue(model.state().repoPopup().isPresent());
    }

    @Test
    void eachKindKeepsItsOwnOrderAndTheOrderWorksOnTheFilteredList() {
        AppModel model = listed();
        sortBy(model, "package");
        model.update(Command.START_FILTER);
        "npm".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertEquals(List.of("5", "3"), ids(model));
        model.update(Command.MOVE_DOWN);
        model.update(Command.NEXT_TAB);
        assertEquals(AlertSort.SEVERITY, popup(model).sort());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(AlertSort.PACKAGE, popup(model).sort());
    }

    @Test
    void aPageReadLaterTakesItsPlaceInTheOrder() {
        AppModel model = listed(ALERTS, Optional.of("/repositories/1/dependabot/alerts?after=x"));
        sortBy(model, "package");
        Effect.LoadMoreSecurityAlerts more =
                assertInstanceOf(Effect.LoadMoreSecurityAlerts.class, model.update(Command.END));
        model.security()
                .onMoreSecurityAlerts(
                        more.requestId(),
                        new SecurityClient.Listed(List.of(
                                SecurityTest.alert(2, AlertSeverity.LOW, "axios", "npm", "package-lock.json", 3))));
        assertEquals(List.of("2", "4", "5", "3", "6"), ids(model));
        assertEquals("6", popup(model).selected().orElseThrow().id());
    }

    @Test
    void ordersPopup80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("security-sort-80x24.txt", model, 80, 24);
    }

    @Test
    void sortedByPackage80x24() throws IOException {
        AppModel model = listed();
        sortBy(model, "package");
        ScreensGoldenTest.assertGolden("security-sorted-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-sorted-120x24.txt", model, 120, 24);
    }
}
