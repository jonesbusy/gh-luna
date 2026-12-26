package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertClosure;
import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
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
 * {@code c} in the security popup lists the closed alerts of the kind shown too, as on the pull requests and issues
 * tabs: dismissed, fixed and auto-dismissed Dependabot alerts, dismissed and fixed code scanning alerts, resolved secret
 * scanning alerts. They sort after the open ones, a column says how each was closed, and the page says by whom, when
 * and why.
 */
class SecurityClosedTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    static DependabotAlert closed(int number, AlertSeverity severity, String name, AlertClosure closure) {
        DependabotAlert base = SecurityTest.alert(number, severity, name, "npm", "package-lock.json", number);
        return new DependabotAlert(
                base.number(),
                closure.state(),
                base.severity(),
                base.packageName(),
                base.ecosystem(),
                base.manifest(),
                base.scope(),
                base.summary(),
                base.description(),
                base.ids(),
                base.vulnerableRange(),
                base.patchedVersion(),
                base.cvss(),
                base.createdAt(),
                base.url(),
                Optional.empty(),
                "direct",
                Optional.of(closure));
    }

    private static final AlertClosure DISMISSED = new AlertClosure(
            "dismissed",
            "octocat",
            NOW.minusSeconds(3 * 86_400L),
            "tolerable_risk",
            "Only used by the build, never shipped.");

    private static final List<SecurityAlert> ALERTS = List.of(
            SecurityTest.alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2),
            closed(8, AlertSeverity.CRITICAL, "lodash", DISMISSED),
            closed(9, AlertSeverity.HIGH, "axios", new AlertClosure("fixed", "", NOW.minusSeconds(86_400L), "", "")),
            closed(
                    10,
                    AlertSeverity.LOW,
                    "qs",
                    new AlertClosure("auto_dismissed", "", NOW.minusSeconds(86_400L), "", "")),
            SecurityTest.alert(4, AlertSeverity.LOW, "jackson-databind", "maven", "pom.xml", 1));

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

    /** The popup with the open alerts read, then c, answered with {@link #ALERTS}. */
    private static AppModel withClosed() {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security()
                .onSecurityAlerts(
                        load.requestId(), new SecurityClient.Listed(List.of(ALERTS.getFirst(), ALERTS.getLast())));
        Effect.LoadSecurityAlerts closed =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.CHANGE_SCOPE));
        assertTrue(closed.closed());
        model.security().onSecurityAlerts(closed.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static List<String> ids(AppModel model) {
        return popup(model).rows().stream().map(SecurityAlert::id).toList();
    }

    @Test
    void cListsTheClosedAlertsTooAfterTheOpenOnesAndCAgainOnlyTheOpenOnes() {
        AppModel model = withClosed();
        assertTrue(popup(model).closed());
        assertEquals(List.of("3", "4", "8", "9", "10"), ids(model));
        Effect.LoadSecurityAlerts open =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.CHANGE_SCOPE));
        assertFalse(open.closed());
        // The list on screen stays until GitHub answers
        assertEquals(5, ids(model).size());
    }

    @Test
    void eachKindHasItsOwnChoiceAndTheAdvisoriesListEveryStateAlready() {
        AppModel model = withClosed();
        Effect.LoadSecurityAlerts scanning =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        assertFalse(scanning.closed());
        Effect.LoadSecurityAlerts back =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        assertTrue(back.closed());
        model.update(Command.PREVIOUS_TAB);
        assertEquals(SecurityKind.ADVISORIES, popup(model).kind());
        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE));
    }

    @Test
    void theFilterKnowsTheStates() {
        AppModel model = withClosed();
        assertEquals(List.of("3", "4"), filtered("is:open"));
        assertEquals(List.of("8", "10"), filtered("is:dismissed"));
        assertEquals(List.of("9"), filtered("is:fixed"));
        assertEquals(List.of("8", "9", "10"), filtered("-is:open"));
        assertEquals(5, ids(model).size());
    }

    private static List<String> filtered(String keyword) {
        FilterQuery query = FilterQuery.parse(keyword);
        return ALERTS.stream()
                .sorted(RepoPopup.Security.ORDER)
                .filter(alert -> SecurityFilter.keeps(alert, query, Map.of()))
                .map(SecurityAlert::id)
                .toList();
    }

    @Test
    void aClosedCodeScanningAlertIsAResolvedSecretIsNotOpen() {
        CodeScanningAlert scanning = SecurityTest.scanning(7, "high", "error", "js/zipslip", "src/a.js", 3, 1);
        assertEquals(
                List.of(),
                List.of(scanning).stream()
                        .filter(alert -> SecurityFilter.keeps(alert, FilterQuery.parse("is:fixed"), Map.of()))
                        .toList());
    }

    @Test
    void thePageOfADismissedAlertSaysByWhomWhenWhyAndItsComment() throws IOException {
        AppModel model = withClosed();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals("8", popup(model).selected().orElseThrow().id());
        model.update(Command.OPEN);
        String text =
                SecurityModel.alertDescription(popup(model).page().orElseThrow().alert(), AppView.readerTextWidth(80));
        assertTrue(text.startsWith("## Dismissal comment\n\nOnly used by the build, never shipped."));
        ScreensGoldenTest.assertGolden("security-dismissed-alert-80x24.txt", model, 80, 24);
        // A dismissed alert is not dismissed again: x proposes reopening it
        model.update(Command.CLOSE);
        assertTrue(popup(model).dismissal().orElseThrow().reopen());
    }

    @Test
    void list80x24() throws IOException {
        AppModel model = withClosed();
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("2 open, 3 closed"));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("c", "closed")));
        ScreensGoldenTest.assertGolden("security-closed-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-closed-120x24.txt", model, 120, 24);
    }
}
