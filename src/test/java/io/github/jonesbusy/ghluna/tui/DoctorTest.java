package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Diagnosis;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The doctor popup: opened by its key from any screen, read off the UI thread, and closed by Esc back to the screen. */
class DoctorTest {

    /** A classic token without the optional scopes, a search limit nearly spent, and git but no gh. */
    static Diagnosis diagnosis() {
        return new Diagnosis(
                new Diagnosis.Account.SignedIn(
                        "gh auth token",
                        Diagnosis.TokenKind.OAUTH,
                        "octocat",
                        Optional.of(List.of("repo", "read:org"))),
                List.of(
                        new Diagnosis.RateLimit("core", 4990, 5000, TestClock.NOW.plus(Duration.ofMinutes(42))),
                        new Diagnosis.RateLimit("search", 2, 30, TestClock.NOW.plusSeconds(30)),
                        new Diagnosis.RateLimit("graphql", 5000, 5000, TestClock.NOW.plus(Duration.ofHours(1)))),
                Optional.empty(),
                List.of(
                        new Diagnosis.Tool(
                                "git",
                                Optional.of("/usr/bin/git"),
                                Optional.of("git version 2.47.0"),
                                "clones, branches, commits and pushes"),
                        new Diagnosis.Tool(
                                "gh", Optional.empty(), Optional.empty(), "the token, when GH_TOKEN is not set")),
                new Diagnosis.Environment(
                        "1.2.3",
                        "Linux 6.1 (amd64)",
                        List.of(
                                new Diagnosis.Variable("GH_LUNA_THEME", Optional.of("dracula")),
                                new Diagnosis.Variable("NO_COLOR", Optional.empty()))));
    }

    private static AppModel picker() {
        return new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
    }

    /** Opens the doctor and answers it, as {@link GhLunaApp} does. */
    static AppModel withDoctor(AppModel model) {
        Effect.Diagnose diagnose = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        model.onDiagnosis(diagnose.requestId(), diagnosis());
        return model;
    }

    @Test
    void opensReadsAndClosesBackToTheScreen() {
        AppModel model = picker();
        Effect.Diagnose diagnose = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        Doctor doctor = model.state().doctor().orElseThrow();
        assertTrue(doctor.reading());
        assertTrue(model.state().overlaid());
        assertEquals(KeyMap.DOCTOR_HINTS, AppView.hintsFor(model.state()));

        model.onDiagnosis(diagnose.requestId(), diagnosis());
        assertEquals(
                Optional.of(diagnosis()), model.state().doctor().orElseThrow().diagnosis());
        assertFalse(model.state().doctor().orElseThrow().reading());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().doctor().isEmpty());
        assertEquals(AppState.Screen.PICKER, model.state().screen());
        assertFalse(
                AppView.hintsFor(model.state()).stream()
                        .anyMatch(hint -> hint.key().contains("!")),
                "the status bar never offers the doctor");
    }

    @Test
    void itsOwnKeyClosesIt() {
        AppModel model = withDoctor(picker());
        model.update(Command.DOCTOR);
        assertTrue(model.state().doctor().isEmpty());
    }

    @Test
    void anAnswerForAClosedOrOlderReadingIsDropped() {
        AppModel model = picker();
        Effect.Diagnose first = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        model.update(Command.CLOSE_OVERLAY);
        model.onDiagnosis(first.requestId(), diagnosis());
        assertTrue(model.state().doctor().isEmpty());

        Effect.Diagnose second = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        model.onDiagnosis(first.requestId(), diagnosis());
        assertTrue(model.state().doctor().orElseThrow().diagnosis().isEmpty());
        model.onDiagnosis(second.requestId(), diagnosis());
        assertTrue(model.state().doctor().orElseThrow().diagnosis().isPresent());
    }

    @Test
    void readingAgainKeepsTheLastAnswerOnScreen() {
        AppModel model = withDoctor(picker());
        Effect.Diagnose again = assertInstanceOf(Effect.Diagnose.class, model.update(Command.REFRESH));
        Doctor doctor = model.state().doctor().orElseThrow();
        assertTrue(doctor.reading());
        assertEquals(Optional.of(diagnosis()), doctor.diagnosis());
        // A second r while it reads asks nothing more
        assertEquals(Effect.NONE, model.update(Command.REFRESH));
        model.onDiagnosis(again.requestId(), diagnosis());
        assertFalse(model.state().doctor().orElseThrow().reading());
    }

    @Test
    void copiesItsReportAsPlainTextWithoutTheToken() {
        AppModel model = withDoctor(picker());
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        assertTrue(copy.text().startsWith("## Account\n"), copy.text());
        assertTrue(copy.text().contains("Login          ✓ octocat\n"), copy.text());
        assertTrue(copy.text().contains("from gh auth token · OAuth token · ***"), copy.text());
        assertTrue(copy.text().contains("Missing        ! workflow: run a workflow\n"), copy.text());
        assertTrue(copy.text().contains("Search         ! 2 of 30 left · resets in 1 min\n"), copy.text());
        assertTrue(copy.text().contains("gh             ! not found on the PATH"), copy.text());
    }

    @Test
    void otherKeysDoNothingUnderIt() {
        AppModel model = withDoctor(picker());
        assertEquals(Effect.NONE, model.update(Command.SHOW_DASHBOARD));
        assertEquals(AppState.Screen.PICKER, model.state().screen());
        assertEquals(Effect.NONE, model.update(new Action.Type('x')));
        assertEquals(Effect.NONE, model.update(new Action.Pick(Optional.empty(), 0)));
        assertTrue(model.state().doctor().isPresent());
    }

    @Test
    void opensOverTheHelpAndEscapeGoesBackToIt() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        withDoctor(model);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().doctor().isEmpty());
        assertTrue(model.state().helpVisible());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().helpVisible());
    }

    @Test
    void qAsksOverItAndEscapeComesBackToIt() {
        AppModel model = withDoctor(picker());
        assertEquals(Effect.NONE, model.update(Command.QUIT));
        assertTrue(model.state().quitAsked());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().quitAsked());
        assertTrue(model.state().doctor().isPresent());
    }

    @Test
    void scrollsToItsLastRowOnly() {
        AppModel model = picker();
        model.update(Command.DOCTOR, AppModel.DEFAULT_PAGE_ROWS, 80, 10);
        model.onDiagnosis(model.state().doctor().orElseThrow().requestId(), diagnosis());
        model.update(Command.END, AppModel.DEFAULT_PAGE_ROWS, 80, 10);
        int rows = DoctorText.rows(model.state().doctor().orElseThrow(), 80, 10, TestClock.NOW)
                .size();
        assertEquals(
                rows - AppView.doctorRows(10),
                model.state().doctor().orElseThrow().scroll());
        model.update(Command.HOME, AppModel.DEFAULT_PAGE_ROWS, 80, 10);
        assertEquals(0, model.state().doctor().orElseThrow().scroll());
    }
}
