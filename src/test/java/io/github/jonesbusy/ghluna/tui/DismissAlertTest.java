package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.CodeScanningAlert;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.SecretScanningAlert;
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
 * x dismisses an open alert from the security popup, in the list or on its page: a reason among the ones GitHub takes
 * for its kind, then an optional comment, then the confirmation that names it all, which Enter alone sends. Esc goes
 * back one step at a time. An advisory is never dismissed, nor an alert already closed.
 */
class DismissAlertTest {

    private static final List<SecurityAlert> ALERTS = List.of(
            SecurityTest.alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40),
            SecurityTest.alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2));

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

    /** The popup open on {@code kind}, Tab after Tab, with {@code alerts} read. */
    private static AppModel listed(SecurityKind kind, List<SecurityAlert> alerts) {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        while (load.kind() != kind) {
            load = assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        }
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(alerts));
        return model;
    }

    private static AppModel listed() {
        return listed(SecurityKind.DEPENDABOT, ALERTS);
    }

    private static SecurityPopup popup(AppModel model) {
        return assertInstanceOf(SecurityPopup.class, model.state().repoPopup().orElseThrow());
    }

    private static SecurityPopup.Dismissal dismissal(AppModel model) {
        return popup(model).dismissal().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static DependabotAlert dismissed(DependabotAlert alert) {
        return new DependabotAlert(
                alert.number(),
                "dismissed",
                alert.severity(),
                alert.packageName(),
                alert.ecosystem(),
                alert.manifest(),
                alert.scope(),
                alert.summary(),
                alert.description(),
                alert.ids(),
                alert.vulnerableRange(),
                alert.patchedVersion(),
                alert.cvss(),
                alert.createdAt(),
                alert.url());
    }

    @Test
    void theArrowsMoveInTheCommentAndAFullOneKeepsItsEnd() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        type(model, "a".repeat(DismissReason.MAX_COMMENT - 2) + "z");
        model.update(Command.FOLD);
        type(model, "bcd");
        String comment = dismissal(model).comment();
        assertEquals(DismissReason.MAX_COMMENT, comment.length());
        assertTrue(comment.endsWith("abz"), "what no longer fits is what is typed, not the end");
    }

    @Test
    void xPicksAReasonThenACommentThenEnterOnTheConfirmationDismisses() {
        AppModel model = listed();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "dismiss")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        SecurityPopup.Dismissal reason = dismissal(model);
        assertEquals("5", reason.alert().id());
        assertEquals(SecurityPopup.Dismissal.Step.REASON, reason.step());
        assertEquals(DismissReason.of(SecurityKind.DEPENDABOT), reason.reasons());

        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(DismissReason.DEPENDABOT_TOLERABLE_RISK, dismissal(model).reason());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(dismissal(model).typing());
        assertTrue(model.state().filtering(), "the keys are text while the comment is typed");

        // q is a letter of the comment, and Backspace takes the last one back
        type(model, "only in quick tests!");
        model.update(Command.BACKSPACE);
        assertEquals("only in quick tests", dismissal(model).comment());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(dismissal(model).proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        assertEquals(
                "Dismiss the Dependabot alert #5 in octocat/gh-luna as “Risk is tolerable to this project”,"
                        + " with the comment “only in quick tests”?",
                SecurityView.dismissalQuestion(PullFixtures.GH_LUNA, dismissal(model)));

        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, dismiss.repo());
        assertEquals("5", dismiss.alert().id());
        assertEquals(DismissReason.DEPENDABOT_TOLERABLE_RISK, dismiss.reason());
        assertEquals(Optional.of("only in quick tests"), dismiss.comment());
        assertTrue(dismissal(model).running());
        // While GitHub makes it, nothing but q answers
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(dismissal(model).running());

        Effect.LoadSecurityAlerts again = assertInstanceOf(
                Effect.LoadSecurityAlerts.class,
                model.security().onAlertDismissed(dismiss.requestId(), dismissed((DependabotAlert) ALERTS.getFirst())));
        assertEquals(SecurityKind.DEPENDABOT, again.kind());
        SecurityPopup security = popup(model);
        assertTrue(security.dismissal().isEmpty());
        assertEquals(
                Optional.of(new AppState.OpenRepo.Note(
                        true, "Dismissed #5: Risk is tolerable to this project, with a comment")),
                security.note());
        // The list stays until GitHub answers again, without the dismissed alert
        assertEquals(2, security.alerts().orElseThrow().size());
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS.subList(1, 2)));
        assertEquals(
                List.of("3"),
                popup(model).alerts().orElseThrow().stream()
                        .map(SecurityAlert::id)
                        .toList());
    }

    @Test
    void noCommentSendsNone() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        type(model, "   ");
        model.update(Command.OPEN);
        assertEquals(
                "Dismiss the Dependabot alert #5 in octocat/gh-luna as “A fix has already been started”,"
                        + " with no comment?",
                SecurityView.dismissalQuestion(PullFixtures.GH_LUNA, dismissal(model)));
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertEquals(Optional.empty(), dismiss.comment());
    }

    @Test
    void theCommentStopsAtGitHubsLimit() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        type(model, "a".repeat(DismissReason.MAX_COMMENT + 20));
        assertEquals(DismissReason.MAX_COMMENT, dismissal(model).comment().length());
    }

    @Test
    void escGoesBackOneStepAtATimeAndNothingIsSent() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        type(model, "later");
        model.update(Command.OPEN);
        assertTrue(dismissal(model).proposed());

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(dismissal(model).typing());
        assertEquals("later", dismissal(model).comment());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertEquals(SecurityPopup.Dismissal.Step.REASON, dismissal(model).step());
        assertEquals(DismissReason.DEPENDABOT_NO_BANDWIDTH, dismissal(model).reason());
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(popup(model).dismissal().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "dismiss")));
        // The popup is still there: the next Esc closes it
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void xOnTheAlertsPageDismissesItAndThePageShowsItDismissed() {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.security().onFixingPull(fix.requestId(), FixingPull.NONE);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "dismiss")));
        model.update(Command.CLOSE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertEquals(DismissReason.DEPENDABOT_INACCURATE, dismiss.reason());
        model.security().onAlertDismissed(dismiss.requestId(), dismissed((DependabotAlert) ALERTS.getFirst()));
        SecurityPopup.AlertPage page = popup(model).page().orElseThrow();
        assertEquals("dismissed", page.alert().state());
        assertEquals(
                Optional.of(new AppState.OpenRepo.Note(true, "Dismissed #5: This alert is inaccurate or incorrect")),
                page.note());
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "dismiss")));

        // A dismissed alert is not dismissed again: x proposes reopening it
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "reopen")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertTrue(popup(model).dismissal().orElseThrow().reopen());
    }

    @Test
    void aRefusalClosesTheDismissalAndSaysWhy() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        model.security()
                .onAlertDismissFailure(
                        dismiss.requestId(),
                        "GitHub refused to dismiss the Dependabot alerts: a classic token needs the security_events (or repo)"
                                + " scope");
        SecurityPopup security = popup(model);
        assertTrue(security.dismissal().isEmpty());
        assertFalse(security.note().orElseThrow().ok());
        assertTrue(security.note().orElseThrow().text().startsWith("Not dismissed: GitHub refused"));
        assertEquals(2, security.alerts().orElseThrow().size());
    }

    @Test
    void anAnswerForAnotherDismissalIsDropped() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertEquals(
                Effect.NONE, model.security().onAlertDismissed(dismiss.requestId() + 1000, dismissed((DependabotAlert)
                        ALERTS.getFirst())));
        model.security().onAlertDismissFailure(dismiss.requestId() + 1000, "late");
        assertTrue(dismissal(model).running());
        assertTrue(popup(model).note().isEmpty());
    }

    @Test
    void anAdvisoryIsNeverDismissed() {
        AppModel model = listed(
                SecurityKind.ADVISORIES,
                List.of(SecurityTest.advisory("GHSA-abcd-efgh-ijkl", AlertSeverity.HIGH, "published", "", 3)));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "dismiss")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertTrue(popup(model).dismissal().isEmpty());
        assertEquals(
                "GitHub does not dismiss a security advisory: o opens it on GitHub",
                popup(model).note().orElseThrow().text());
        // On its page too
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertTrue(popup(model).dismissal().isEmpty());
    }

    @Test
    void xWithNoAlertDoesNothing() {
        AppModel model = listed(SecurityKind.DEPENDABOT, List.of());
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertTrue(popup(model).dismissal().isEmpty());
        assertTrue(popup(model).note().isEmpty());
    }

    @Test
    void eachKindOffersItsOwnReasons() {
        AppModel scanning = listed(
                SecurityKind.CODE_SCANNING,
                List.of(SecurityTest.scanning(9, "critical", "error", "js/zipslip", "src/unzip.js", 12, 20)));
        scanning.update(Command.CLOSE);
        assertEquals(
                DismissReason.of(SecurityKind.CODE_SCANNING),
                dismissal(scanning).reasons());

        AppModel secrets = listed(SecurityKind.SECRET_SCANNING, List.of(secret()));
        secrets.update(Command.CLOSE);
        assertEquals(
                DismissReason.of(SecurityKind.SECRET_SCANNING),
                dismissal(secrets).reasons());
    }

    @Test
    void aResolvedSecretKeepsThePlacesThePageRead() {
        SecretScanningAlert open = secret();
        AppModel model = listed(SecurityKind.SECRET_SCANNING, List.of(open));
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        SecretScanningAlert everyPlace = open.withLocations(List.of(IN_FILE, IN_FILE), true);
        model.security().onSecurityAlert(read.requestId(), everyPlace);
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        SecretScanningAlert resolved = new SecretScanningAlert(
                open.number(),
                "resolved",
                open.severity(),
                open.secretType(),
                open.secretTypeDisplayName(),
                open.provider(),
                open.validity(),
                open.publiclyLeaked(),
                open.multiRepo(),
                open.bypass(),
                Optional.of(new SecretScanningAlert.Resolution("false_positive", "octocat", NOW)),
                List.of(IN_FILE),
                false,
                open.createdAt(),
                NOW,
                open.url());
        model.security().onAlertDismissed(dismiss.requestId(), resolved);
        SecretScanningAlert shown =
                (SecretScanningAlert) popup(model).page().orElseThrow().alert();
        assertEquals("resolved", shown.state());
        assertEquals(2, shown.locations().size());
        assertTrue(shown.moreLocations());
    }

    @Test
    void aDismissedCodeScanningAlertKeepsTheRulesHelp() {
        CodeScanningAlert open = SecurityTest.scanning(9, "critical", "error", "js/zipslip", "src/unzip.js", 12, 20);
        AppModel model = listed(SecurityKind.CODE_SCANNING, List.of(open));
        Effect.LoadSecurityAlert read = assertInstanceOf(Effect.LoadSecurityAlert.class, model.update(Command.OPEN));
        model.security().onSecurityAlert(read.requestId(), open.withDescription("# Help\n\nCheck the paths."));
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        assertEquals(DismissReason.CODE_SCANNING_FALSE_POSITIVE, dismiss.reason());
        CodeScanningAlert answer = new CodeScanningAlert(
                9,
                "dismissed",
                open.severity(),
                open.ruleId(),
                open.ruleName(),
                open.ruleSeverity(),
                open.securitySeverity(),
                open.summary(),
                "",
                open.tags(),
                open.toolName(),
                open.toolVersion(),
                open.instance(),
                open.createdAt(),
                open.url());
        model.security().onAlertDismissed(dismiss.requestId(), answer);
        CodeScanningAlert shown =
                (CodeScanningAlert) popup(model).page().orElseThrow().alert();
        assertEquals("dismissed", shown.state());
        assertEquals("# Help\n\nCheck the paths.", shown.description());
    }

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    private static final SecretScanningAlert.Location IN_FILE = new SecretScanningAlert.Location(
            "commit", "config/app.yml", 3, 3, "f14d7debf9775f957cf4f1e8176da0786431f72b", "");

    private static SecretScanningAlert secret() {
        return SecurityTest.secret(
                3,
                "github_personal_access_token",
                "GitHub Personal Access Token",
                "GitHub",
                "active",
                false,
                false,
                List.of(IN_FILE),
                14);
    }

    @Test
    void reasons80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.MOVE_DOWN);
        ScreensGoldenTest.assertGolden("security-dismiss-reason-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-dismiss-reason-60x16.txt", model, 60, 16);
    }

    @Test
    void comment80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        type(model, "Only reached from the build scripts");
        ScreensGoldenTest.assertGolden("security-dismiss-comment-80x24.txt", model, 80, 24);
    }

    @Test
    void confirm80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        type(model, "Only reached from the build scripts");
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-dismiss-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void confirmSecret80x24() throws IOException {
        AppModel model = listed(SecurityKind.SECRET_SCANNING, List.of(secret()));
        model.update(Command.CLOSE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-dismiss-confirm-secret-80x24.txt", model, 80, 24);
    }

    @Test
    void dismissed80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlert dismiss = assertInstanceOf(Effect.DismissAlert.class, model.update(Command.OPEN));
        ScreensGoldenTest.assertGolden("security-dismiss-running-80x24.txt", model, 80, 24);
        Effect.LoadSecurityAlerts again = assertInstanceOf(
                Effect.LoadSecurityAlerts.class,
                model.security().onAlertDismissed(dismiss.requestId(), dismissed((DependabotAlert) ALERTS.getFirst())));
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS.subList(1, 2)));
        ScreensGoldenTest.assertGolden("security-dismissed-80x24.txt", model, 80, 24);
    }
}
