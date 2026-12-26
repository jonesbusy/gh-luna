package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertClosure;
import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * {@code x} on a dismissed or resolved alert, once {@code c} lists it, proposes reopening it: the confirmation names the
 * kind, the number, the repository and how it was closed, Enter alone reopens it, Esc gives it up. GitHub reopens a fixed
 * alert itself, so x there only says so.
 */
class ReopenAlertTest {

    private static final Instant NOW = Instant.parse("2026-12-12T13:00:00Z");

    private static final DependabotAlert DISMISSED = SecurityClosedTest.closed(
            8,
            AlertSeverity.CRITICAL,
            "lodash",
            new AlertClosure("dismissed", "octocat", NOW.minusSeconds(86_400L), "tolerable_risk", "Build only."));

    private static final DependabotAlert FIXED = SecurityClosedTest.closed(
            9, AlertSeverity.HIGH, "axios", new AlertClosure("fixed", "", NOW.minusSeconds(86_400L), "", ""));

    private static final List<SecurityAlert> ALERTS = List.of(DISMISSED, FIXED);

    private static AppModel listed() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.SECURITY);
        Effect.LoadSecurityAlerts closed =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.CHANGE_SCOPE));
        model.security().onSecurityAlerts(closed.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void xOnADismissedAlertProposesReopeningItAndEnterAloneDoesIt() {
        AppModel model = listed();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "reopen")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        RepoPopup.Security.Dismissal reopening = popup(model).dismissal().orElseThrow();
        assertTrue(reopening.reopen());
        assertTrue(reopening.proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        assertEquals(
                "Reopen the Dependabot alert #8 in octocat/gh-luna, dismissed as “Risk is tolerable to this"
                        + " project” by octocat?",
                SecurityView.reopenQuestion(PullFixtures.GH_LUNA, reopening.alert()));

        Effect.ReopenAlert reopen = assertInstanceOf(Effect.ReopenAlert.class, model.update(Command.OPEN));
        assertEquals(DISMISSED, reopen.alert());
        // While GitHub makes it, nothing else is asked
        assertEquals(Effect.NONE, model.update(Command.OPEN));

        DependabotAlert open = SecurityTest.alert(8, AlertSeverity.CRITICAL, "lodash", "npm", "package-lock.json", 8);
        Effect.LoadSecurityAlerts again = assertInstanceOf(
                Effect.LoadSecurityAlerts.class, model.security().onAlertReopened(reopen.requestId(), open));
        assertTrue(again.closed());
        assertEquals(Optional.of("Reopened #8"), popup(model).note().map(AppState.OpenRepo.Note::text));
        assertTrue(popup(model).dismissal().isEmpty());
    }

    @Test
    void escGivesTheReopeningUpAndTheListStays() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).dismissal().isEmpty());
        assertTrue(model.state().repoPopup().isPresent());
    }

    @Test
    void aFixedAlertIsNotReopenedAndTheNoteSaysWhy() {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        assertTrue(AppView.hintsFor(model.state()).stream()
                .noneMatch(hint -> hint.key().equals("x")));
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertTrue(popup(model).dismissal().isEmpty());
        assertEquals(
                Optional.of("#9 is fixed: GitHub reopens it itself if the vulnerability comes back"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
    }

    @Test
    void anAnswerForAnEarlierReopeningIsDroppedAndARefusalSaysWhy() {
        AppModel model = listed();
        model.update(Command.CLOSE);
        Effect.ReopenAlert first = assertInstanceOf(Effect.ReopenAlert.class, model.update(Command.OPEN));
        model.security().onAlertReopenFailure(first.requestId(), "GitHub refused to reopen the Dependabot alerts");
        assertEquals(
                Optional.of("Not reopened: GitHub refused to reopen the Dependabot alerts"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
        model.update(Command.CLOSE);
        Effect.ReopenAlert second = assertInstanceOf(Effect.ReopenAlert.class, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.security().onAlertReopened(first.requestId(), DISMISSED));
        assertTrue(popup(model).dismissal().orElseThrow().running());
        assertInstanceOf(
                Effect.LoadSecurityAlerts.class, model.security().onAlertReopened(second.requestId(), DISMISSED));
    }

    @Test
    void fromThePageToo() {
        AppModel model = listed();
        model.update(Command.OPEN);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("x", "reopen")));
        model.update(Command.CLOSE);
        assertTrue(popup(model).dismissal().orElseThrow().reopen());
    }

    @Test
    void confirm80x24() throws IOException {
        AppModel model = listed();
        model.update(Command.CLOSE);
        ScreensGoldenTest.assertGolden("security-reopen-confirm-80x24.txt", model, 80, 24);
    }
}
