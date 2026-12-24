package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.FixingPull;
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
 * $ opens the security alerts of a repository from any of its tabs: Dependabot's open alerts, worst first, Enter reads
 * one in full and looks for the pull request that fixes it, and Enter there opens that pull request here.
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
        model.onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS, false));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static List<Integer> numbers(RepoPopup.Security popup) {
        return popup.alerts().orElseThrow().stream().map(SecurityAlert::number).toList();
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
        model.onSecurityAlerts(first.requestId(), new SecurityClient.Listed(ALERTS, false));
        assertTrue(popup(model).alerts().isEmpty());
        model.onSecurityAlerts(second.requestId(), new SecurityClient.Listed(ALERTS.subList(0, 1), false));
        assertEquals(List.of(3), numbers(popup(model)));
    }

    @Test
    void aRefreshKeepsTheAlertsAndTheCursorOnItsAlert() {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        Effect.LoadSecurityAlerts again =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.REFRESH));
        assertEquals(List.of(5, 6, 3, 4), numbers(popup(model)));
        model.onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS.subList(1, 4), false));
        assertEquals(6, popup(model).selected().orElseThrow().number());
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

        model.onFixingPull(
                fix.requestId(),
                new FixingPull(
                        Optional.of(new FixingPull.Pull(
                                77, "Bump lodash from 4.17.15 to 4.17.21", "open", "https://github.com/x/pull/77")),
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
        assertEquals(5, popup(model).page().orElseThrow().alert().number());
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

        model.onFixingPull(fix.requestId(), FixingPull.NONE);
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
        model.onFixingPull(fix.requestId(), FixingPull.NONE);
        assertTrue(popup(model).page().orElseThrow().lookingForFix());
        model.onFixingPullFailure(other.requestId(), "GitHub's search limit is spent");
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
        model.onSecurityAlerts(open(model).requestId(), new SecurityClient.Listed(List.of(), false));
        ScreensGoldenTest.assertGolden("security-none-80x24.txt", model, 80, 24);
    }

    @Test
    void refused80x24() throws IOException {
        AppModel model = repository();
        model.onSecurityAlertsFailure(
                open(model).requestId(),
                "The token cannot read Dependabot alerts: it needs the security_events scope (with gh: gh auth"
                        + " refresh -s security_events)");
        ScreensGoldenTest.assertGolden("security-refused-80x24.txt", model, 80, 24);
    }

    @Test
    void alert80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.onFixingPull(
                fix.requestId(),
                new FixingPull(
                        Optional.of(new FixingPull.Pull(
                                77, "Bump lodash from 4.17.15 to 4.17.21", "open", "https://github.com/x/pull/77")),
                        false,
                        Optional.empty()));
        ScreensGoldenTest.assertGolden("security-alert-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("security-alert-60x16.txt", model, 60, 16);
    }

    @Test
    void alertWithoutAFix80x24() throws IOException {
        AppModel model = listed();
        Effect.LoadFixingPull fix = assertInstanceOf(Effect.LoadFixingPull.class, model.update(Command.OPEN));
        model.onFixingPull(fix.requestId(), FixingPull.NONE);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("security-alert-no-fix-80x24.txt", model, 80, 24);
    }
}
