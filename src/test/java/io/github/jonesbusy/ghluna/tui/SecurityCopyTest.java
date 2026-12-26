package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Small things of the security popup found by comparing it with the other screens: y copies an alert's identifier, $
 * opens on the kind last used in the repository, a kind GitHub refused reads dimmed, and O is named where o is.
 */
class SecurityCopyTest {

    private static final List<SecurityAlert> ALERTS =
            List.of(SecurityTest.alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40));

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

    private static AppModel listed(List<SecurityAlert> alerts) {
        AppModel model = repository();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(alerts));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void yCopiesADependabotAlertsCveThenItsGhsaAndTheNoteSaysWhat() {
        AppModel model = listed(ALERTS);
        assertEquals(new Effect.Copy("CVE-2020-8203", "CVE-2020-8203 of #5"), model.update(Command.COPY_SHA));
        assertEquals(
                new Effect.Copy("GHSA-p6mc-m468-83gw", "GHSA-p6mc-m468-83gw of #5"), model.update(Command.COPY_SHA));
        assertEquals(new Effect.Copy("CVE-2020-8203", "CVE-2020-8203 of #5"), model.update(Command.COPY_SHA));
        model.onCopied(new AppState.OpenRepo.Note(true, "Copied CVE-2020-8203 of #5"));
        assertEquals(
                Optional.of("Copied CVE-2020-8203 of #5"), popup(model).note().map(AppState.OpenRepo.Note::text));
        // From the alert's page too
        model.update(Command.OPEN);
        assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
    }

    @Test
    void anAdvisoryWithoutCveCopiesItsGhsaACodeScanningAlertItsRuleASecretItsKind() {
        AppModel advisory = listed(List.of());
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, advisory.update(Command.PREVIOUS_TAB));
        advisory.security()
                .onSecurityAlerts(
                        load.requestId(),
                        new SecurityClient.Listed(List.of(
                                SecurityTest.advisory("GHSA-aaaa-bbbb-cccc", AlertSeverity.HIGH, "draft", "", 3))));
        assertEquals(
                new Effect.Copy("GHSA-aaaa-bbbb-cccc", "GHSA-aaaa-bbbb-cccc of GHSA-aaaa-bbbb-cccc"),
                advisory.update(Command.COPY_SHA));
        assertEquals(
                "GHSA-aaaa-bbbb-cccc",
                assertInstanceOf(Effect.Copy.class, advisory.update(Command.COPY_SHA))
                        .text());

        AppModel scanning = listed(List.of());
        Effect.LoadSecurityAlerts code =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, scanning.update(Command.NEXT_TAB));
        scanning.security()
                .onSecurityAlerts(
                        code.requestId(),
                        new SecurityClient.Listed(List.of(
                                SecurityTest.scanning(9, "critical", "error", "js/zipslip", "src/a.js", 3, 1))));
        assertEquals(new Effect.Copy("js/zipslip", "js/zipslip of #9"), scanning.update(Command.COPY_SHA));
    }

    @Test
    void dollarOpensOnTheKindLastUsedInTheRepositoryDuringTheSession() {
        AppModel model = listed(ALERTS);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        assertEquals(SecurityKind.SECRET_SCANNING, popup(model).kind());
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        assertEquals(SecurityKind.SECRET_SCANNING, again.kind());
    }

    @Test
    void aKindGitHubRefusedReadsDimmedAfterItsFirstReadAndWhileThePopupIsOpenedAgain() throws IOException {
        AppModel model = listed(ALERTS);
        Effect.LoadSecurityAlerts code =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security()
                .onSecurityAlertsFailure(code.requestId(), "Advanced Security must be enabled for this repository");
        assertEquals(Set.of(SecurityKind.CODE_SCANNING), popup(model).choices().refused());
        Effect.LoadSecurityAlerts back =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        model.security().onSecurityAlerts(back.requestId(), new SecurityClient.Listed(ALERTS));
        assertEquals(Set.of(SecurityKind.CODE_SCANNING), popup(model).choices().refused());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SECURITY);
        assertEquals(Set.of(SecurityKind.CODE_SCANNING), popup(model).choices().refused());
        // A later read that works makes it plain again
        Effect.LoadSecurityAlerts retry =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.NEXT_TAB));
        model.security().onSecurityAlerts(retry.requestId(), new SecurityClient.Listed(List.of()));
        assertFalse(popup(model).choices().refused().contains(SecurityKind.CODE_SCANNING));
    }

    @Test
    void oAndOAreNamedInThePopupAndTheHelp() throws IOException {
        AppModel model = listed(ALERTS);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("o browser · O copy"));
        model.update(Command.OPEN);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("o browser · O copy · esc back"));
        assertTrue(KeyMap.SECTIONS.stream()
                .flatMap(section -> section.hints().stream())
                .anyMatch(hint -> hint.key().equals("$") && hint.label().contains("O copies link")));
    }
}
