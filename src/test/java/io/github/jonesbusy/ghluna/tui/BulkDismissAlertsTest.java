package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AlertSeverity;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * {@code space} marks alerts of the kind shown and {@code Ctrl+A} every one the filter shows; {@code x} then dismisses
 * the marked alerts together, with one reason, one comment and one confirmation, a few at a time, counting them. A
 * refusal leaves the others dismissed and is listed with GitHub's reason; afterwards the list is read again and the
 * marks cleared.
 */
class BulkDismissAlertsTest {

    private static final List<SecurityAlert> ALERTS = List.of(
            SecurityTest.alert(3, AlertSeverity.MEDIUM, "minimist", "npm", "package-lock.json", 2),
            SecurityTest.alert(5, AlertSeverity.CRITICAL, "lodash", "npm", "web/package-lock.json", 40),
            SecurityTest.alert(4, AlertSeverity.LOW, "jackson-databind", "maven", "pom.xml", 1),
            SecurityTest.alert(6, AlertSeverity.HIGH, "requests", "pip", "requirements.txt", 400),
            SecurityTest.alert(7, AlertSeverity.LOW, "qs", "npm", "package-lock.json", 3));

    private static AppModel listed() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of()));
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.SECURITY));
        model.security().onSecurityAlerts(load.requestId(), new SecurityClient.Listed(ALERTS));
        return model;
    }

    private static RepoPopup.Security popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Security.class, model.state().repoPopup().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    /** The npm alerts (5, 3, 7) marked with Ctrl+A on a filter. */
    private static AppModel markedNpm() {
        AppModel model = listed();
        model.update(Command.START_FILTER);
        type(model, "npm");
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK_ALL);
        return model;
    }

    @Test
    void spaceMarksAndUnmarksTheAlertUnderTheCursor() {
        AppModel model = listed();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("space", "mark")));
        model.update(Command.MARK);
        assertEquals(Set.of("5"), popup(model).marked());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertEquals(Set.of("5", "6"), popup(model).marked());
        model.update(Command.MARK);
        assertEquals(Set.of("5"), popup(model).marked());
    }

    @Test
    void ctrlAMarksWhatTheFilterShowsAndAgainUnmarksThem() {
        AppModel model = markedNpm();
        assertEquals(Set.of("5", "3", "7"), popup(model).marked());
        // Ctrl+A works while the keyword is typed too
        model.update(Command.START_FILTER);
        model.update(Command.MARK_ALL);
        assertEquals(Set.of(), popup(model).marked());
    }

    @Test
    void aFilterChangeKeepsTheMarksAndTabToAnotherKindDropsThem() {
        AppModel model = markedNpm();
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", popup(model).filter().keyword());
        assertEquals(Set.of("5", "3", "7"), popup(model).marked());
        model.update(Command.NEXT_TAB);
        model.update(Command.PREVIOUS_TAB);
        assertEquals(Set.of(), popup(model).marked());
    }

    @Test
    void advisoriesCannotBeMarked() {
        AppModel model = listed();
        Effect.LoadSecurityAlerts load =
                assertInstanceOf(Effect.LoadSecurityAlerts.class, model.update(Command.PREVIOUS_TAB));
        model.security()
                .onSecurityAlerts(
                        load.requestId(),
                        new SecurityClient.Listed(List.of(
                                SecurityTest.advisory("GHSA-aaaa-bbbb-cccc", AlertSeverity.HIGH, "draft", "", 3))));
        model.update(Command.MARK);
        assertEquals(Set.of(), popup(model).marked());
        assertEquals(
                Optional.of("An advisory cannot be marked: GitHub does not dismiss it"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
        assertTrue(AppView.hintsFor(model.state()).stream()
                .noneMatch(hint -> hint.key().equals("space")));
    }

    @Test
    void xWithMarksDismissesThemWithOneReasonOneCommentAndOneConfirmation() throws IOException {
        AppModel model = markedNpm();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        RepoPopup.Security.Dismissal dismissal = popup(model).dismissal().orElseThrow();
        assertTrue(dismissal.several());
        assertEquals(
                List.of("5", "3", "7"),
                dismissal.alerts().stream().map(NumberedAlert::id).toList());
        ScreensGoldenTest.assertGolden("security-bulk-reason-80x24.txt", model, 80, 24);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        type(model, "build tooling only");
        model.update(Command.OPEN);
        assertEquals(
                "Dismiss 3 Dependabot alerts of octocat/gh-luna as “Risk is tolerable to this project”, with"
                        + " the comment “build tooling only”? #5, #3, #7",
                SecurityView.dismissalQuestion(
                        PullFixtures.GH_LUNA, popup(model).dismissal().orElseThrow()));
        ScreensGoldenTest.assertGolden("security-bulk-confirm-80x24.txt", model, 80, 24);

        Effect.DismissAlerts dismiss = assertInstanceOf(Effect.DismissAlerts.class, model.update(Command.OPEN));
        assertEquals(DismissReason.DEPENDABOT_TOLERABLE_RISK, dismiss.reason());
        assertEquals(Optional.of("build tooling only"), dismiss.comment());
        assertEquals(3, dismiss.alerts().size());

        model.security()
                .onAlertDismissStep(
                        dismiss.requestId(),
                        dismiss.alerts().get(0),
                        new SecurityClient.Result(Optional.empty(), Optional.empty()));
        assertEquals(1, popup(model).dismissal().orElseThrow().done());
        ScreensGoldenTest.assertGolden("security-bulk-running-80x24.txt", model, 80, 24);
        model.security()
                .onAlertDismissStep(
                        dismiss.requestId(),
                        dismiss.alerts().get(1),
                        new SecurityClient.Result(Optional.empty(), Optional.empty()));
        model.security()
                .onAlertDismissStep(
                        dismiss.requestId(),
                        dismiss.alerts().get(2),
                        new SecurityClient.Result(Optional.empty(), Optional.empty()));

        Effect.LoadSecurityAlerts again = assertInstanceOf(
                Effect.LoadSecurityAlerts.class, model.security().onAlertsDismissed(dismiss.requestId()));
        assertTrue(popup(model).dismissal().isEmpty());
        assertEquals(Set.of(), popup(model).marked());
        assertEquals(
                Optional.of("Dismissed 3 Dependabot alerts: Risk is tolerable to this project"),
                popup(model).note().map(AppState.OpenRepo.Note::text));
        model.security().onSecurityAlerts(again.requestId(), new SecurityClient.Listed(ALERTS.subList(1, 4)));
    }

    @Test
    void aPartialFailureListsTheRefusalsWithGitHubsReasonAndTheOthersStayDismissed() throws IOException {
        AppModel model = markedNpm();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlerts dismiss = assertInstanceOf(Effect.DismissAlerts.class, model.update(Command.OPEN));
        SecurityClient.Result ok = new SecurityClient.Result(Optional.empty(), Optional.empty());
        model.security()
                .onAlertDismissStep(dismiss.requestId(), dismiss.alerts().get(0), ok);
        model.security()
                .onAlertDismissStep(
                        dismiss.requestId(),
                        dismiss.alerts().get(1),
                        new SecurityClient.Result(Optional.empty(), Optional.of("Validation Failed")));
        model.security()
                .onAlertDismissStep(dismiss.requestId(), dismiss.alerts().get(2), ok);
        assertInstanceOf(Effect.LoadSecurityAlerts.class, model.security().onAlertsDismissed(dismiss.requestId()));
        RepoPopup.Security.Dismissal done = popup(model).dismissal().orElseThrow();
        assertTrue(done.finishedWithFailures());
        assertEquals(List.of("#3: Validation Failed"), done.failures());
        assertEquals(Set.of(), popup(model).marked());
        ScreensGoldenTest.assertGolden("security-bulk-refused-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).dismissal().isEmpty());
        assertTrue(model.state().repoPopup().isPresent());
    }

    @Test
    void answersForAnotherDismissalAreDropped() {
        AppModel model = markedNpm();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.OPEN);
        Effect.DismissAlerts dismiss = assertInstanceOf(Effect.DismissAlerts.class, model.update(Command.OPEN));
        model.security()
                .onAlertDismissStep(
                        dismiss.requestId() + 100,
                        dismiss.alerts().getFirst(),
                        new SecurityClient.Result(Optional.empty(), Optional.empty()));
        assertEquals(0, popup(model).dismissal().orElseThrow().done());
        assertEquals(Effect.NONE, model.security().onAlertsDismissed(dismiss.requestId() + 100));
        assertFalse(popup(model).dismissal().isEmpty());
    }

    @Test
    void marks80x24() throws IOException {
        AppModel model = markedNpm();
        ScreensGoldenTest.assertGolden("security-marked-80x24.txt", model, 80, 24);
    }
}
