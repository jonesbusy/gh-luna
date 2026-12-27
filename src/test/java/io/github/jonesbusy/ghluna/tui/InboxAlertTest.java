package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import org.junit.jupiter.api.Test;

/**
 * Enter on a security alert thread of the inbox opens its repository with the security popup on the thread's kind and,
 * when the thread names one alert, that alert's page. Esc closes the page, then the popup, then comes back to the inbox.
 * Opening changes nothing on GitHub: the thread stays unread.
 */
class InboxAlertTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    private static Notification thread(SecurityKind kind, Optional<String> alert) {
        return new Notification(
                "201",
                GH_LUNA,
                Notification.Subject.ALERT,
                OptionalInt.empty(),
                OptionalLong.empty(),
                "Prototype pollution in lodash",
                "security_alert",
                true,
                TestClock.NOW.minus(Duration.ofHours(2)),
                "https://github.com/octocat/gh-luna/security",
                Optional.of(new Notification.AlertLink(kind, alert)));
    }

    private static final List<SecurityAlert> ALERTS = List.of(
            SecurityTest.alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2),
            SecurityTest.alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40));

    private static AppModel inbox(Notification thread) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        Effect start = model.start();
        long id = ((Effect.Batch) start)
                .effects().stream()
                        .filter(Effect.LoadInbox.class::isInstance)
                        .map(effect -> ((Effect.LoadInbox) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onInbox(id, List.of(thread));
        model.update(Command.SHOW_INBOX);
        return model;
    }

    private static Effect.LoadSecurityAlerts securityRead(Effect effect) {
        return assertInstanceOf(Effect.Batch.class, effect).effects().stream()
                .filter(Effect.LoadSecurityAlerts.class::isInstance)
                .map(Effect.LoadSecurityAlerts.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void enterOnADependabotThreadOpensTheAlertsPageAndEscGoesBackStepByStepToTheInbox() throws IOException {
        AppModel model = inbox(thread(SecurityKind.DEPENDABOT, Optional.of("5")));
        Effect.LoadSecurityAlerts load = securityRead(model.update(Command.OPEN));
        assertEquals(SecurityKind.DEPENDABOT, load.kind());
        assertEquals(GH_LUNA, load.repo());
        assertEquals(Screen.REPOSITORY, model.state().screen());
        Effect.LoadFixingPull fix = assertInstanceOf(
                Effect.LoadFixingPull.class,
                model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS)));
        assertEquals(5, fix.alert().number());
        assertEquals("5", popup(model).page().orElseThrow().alert().id());
        ScreensGoldenTest.assertGolden("inbox-security-alert-80x24.txt", model, 80, 24);

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).page().isEmpty());
        assertEquals("5", popup(model).selected().orElseThrow().id());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to inbox")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
        // Opening changed nothing: the thread is still unread
        assertEquals(1, model.state().inbox().unread());
    }

    @Test
    void anAlertTheFirstPageDoesNotHoldIsReadAlone() {
        AppModel model = inbox(thread(SecurityKind.CODE_SCANNING, Optional.of("41")));
        Effect.LoadSecurityAlerts load = securityRead(model.update(Command.OPEN));
        assertEquals(SecurityKind.CODE_SCANNING, load.kind());
        Effect.LoadSecurityAlert read = assertInstanceOf(
                Effect.LoadSecurityAlert.class,
                model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of())));
        assertEquals("41", read.id());
        model.security()
                .onSecurityAlert(
                        read.requestId(), SecurityTest.scanning(41, "high", "error", "js/zipslip", "src/a.js", 3, 1));
        assertEquals("41", popup(model).page().orElseThrow().alert().id());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void anAlertThatCannotBeReadSaysWhyOnTheList() {
        AppModel model = inbox(thread(SecurityKind.SECRET_SCANNING, Optional.of("9")));
        Effect.LoadSecurityAlerts load = securityRead(model.update(Command.OPEN));
        Effect.LoadSecurityAlert read = assertInstanceOf(
                Effect.LoadSecurityAlert.class,
                model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(List.of())));
        model.security().onSecurityAlertFailure(read.requestId(), "Not Found");
        assertTrue(popup(model).page().isEmpty());
        assertEquals(
                Optional.of("Cannot read the alert the notification names: Not Found"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void aThreadThatNamesNoAlertOpensTheKindsListAndSaysSo() throws IOException {
        AppModel model = inbox(thread(SecurityKind.DEPENDABOT, Optional.empty()));
        Effect.LoadSecurityAlerts load = securityRead(model.update(Command.OPEN));
        assertEquals(
                Effect.NONE, model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS)));
        assertTrue(popup(model).page().isEmpty());
        assertEquals(
                Optional.of("The notification names no alert: here are the Dependabot alerts"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
        ScreensGoldenTest.assertGolden("inbox-security-list-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.INBOX, model.state().screen());
    }

    @Test
    void theAdvisoryOfAThreadOpensOnTheAdvisoriesTab() {
        AppModel model = inbox(thread(SecurityKind.ADVISORIES, Optional.of("GHSA-abcd-efgh-ijkl")));
        Effect.LoadSecurityAlerts load = securityRead(model.update(Command.OPEN));
        assertEquals(SecurityKind.ADVISORIES, load.kind());
        assertEquals(
                Effect.NONE,
                model.security()
                        .onSecurityAlerts(
                                load.requestId(),
                                new SecurityClient.Listed(List.of(SecurityTest.advisory(
                                        "GHSA-abcd-efgh-ijkl", AlertSeverity.HIGH, "published", "", 3)))));
        assertEquals(
                "GHSA-abcd-efgh-ijkl", popup(model).page().orElseThrow().alert().id());
    }
}
