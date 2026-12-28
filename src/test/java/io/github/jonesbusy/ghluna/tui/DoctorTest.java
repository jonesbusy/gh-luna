package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.Quota;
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
                new Diagnosis.Agents(
                        Optional.of("Herdr"),
                        List.of(
                                agent("Claude Code", "2.1.347 (Claude Code)", QuotaFixtures.CLAUDE),
                                new Diagnosis.Agent(
                                        new Diagnosis.Tool("OpenCode", Optional.empty(), Optional.empty(), ""),
                                        Optional.empty()),
                                new Diagnosis.Agent(
                                        new Diagnosis.Tool("pi", Optional.of("/usr/bin/pi"), Optional.empty(), ""),
                                        Optional.of(new Quota.ByProvider())))),
                new Diagnosis.Environment(
                        "1.2.3",
                        "Linux 6.1 (amd64)",
                        List.of(
                                new Diagnosis.Variable("GH_LUNA_THEME", Optional.of("dracula")),
                                new Diagnosis.Variable("NO_COLOR", Optional.empty()))));
    }

    private static Diagnosis.Agent agent(String name, String version, Quota quota) {
        return new Diagnosis.Agent(
                new Diagnosis.Tool(name, Optional.of("/usr/bin/claude"), Optional.of(version), ""), Optional.of(quota));
    }

    /** The rows under {@code quota}'s agent, as {@code y} copies them. */
    private static String quotaRows(Quota quota) {
        return DoctorText.report(QuotaText.rows(quota, TestClock.NOW)).strip().replaceAll("\\n +", "\n");
    }

    @Test
    void theQuotasAreCopiedWithTheirMarksAndResets() {
        assertEquals(
                "✓ 5h: 82% left · resets in 3h 20m\n✓ week: 61% left · resets in 4d 2h",
                quotaRows(QuotaFixtures.CLAUDE));
        assertEquals(
                "✗ 5h: 0% left · resets in 42 min\n! week: 9% left · resets in 6d 0h", quotaRows(QuotaFixtures.CODEX));
        assertEquals("✓ credits: 70% left, 1,050 of 1,500 · resets in 12d 0h", quotaRows(QuotaFixtures.COPILOT));
        assertEquals("✓ quota: unlimited", quotaRows(new Quota.Unlimited()));
        assertEquals("! quota not read: no answer in time", quotaRows(new Quota.Unread("no answer in time")));
        assertEquals("quota: depends on the provider", quotaRows(new Quota.ByProvider()));
    }

    @Test
    void openingReusesTheQuotasAndRAsksAgain() {
        AppModel model = picker();
        Effect.Diagnose opened = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        assertFalse(opened.fresh());
        model.onDiagnosis(opened.requestId(), diagnosis());
        assertTrue(assertInstanceOf(Effect.Diagnose.class, model.update(Command.REFRESH))
                .fresh());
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

    /** The rows the doctor shows for a token of {@code kind} with {@code scopes}. */
    private static List<DoctorText.Row> rowsFor(Diagnosis.TokenKind kind, Optional<List<String>> scopes) {
        Diagnosis base = diagnosis();
        Diagnosis diagnosis = new Diagnosis(
                new Diagnosis.Account.SignedIn("GH_TOKEN", kind, "octocat", scopes),
                base.limits(),
                base.limitsProblem(),
                base.tools(),
                base.agents(),
                base.environment());
        AppModel model = picker();
        Effect.Diagnose diagnose = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        model.onDiagnosis(diagnose.requestId(), diagnosis);
        return DoctorText.rows(model.state().doctor().orElseThrow(), 120, 80, TestClock.NOW);
    }

    private static List<DoctorText.Row> security(List<DoctorText.Row> rows) {
        int at = rows.stream().map(DoctorText.Row::label).toList().indexOf("Security");
        assertTrue(at >= 0, "a Security row");
        int end = at + 1;
        while (end < rows.size()
                && rows.get(end).label().isEmpty()
                && !rows.get(end).heading()) {
            end++;
        }
        return rows.subList(at, end);
    }

    @Test
    void aTokenWithRepoReadsTheSecurityAlerts() {
        List<DoctorText.Row> rows =
                security(rowsFor(Diagnosis.TokenKind.OAUTH, Optional.of(List.of("repo", "read:org"))));
        assertEquals(1, rows.size());
        assertEquals(DoctorText.Status.PASSED, rows.getFirst().status());
        assertTrue(rows.getFirst().value().contains("repo covers them"));
    }

    @Test
    void aTokenWithSecurityEventsReadsTheAlertsAndIsToldAdvisoriesNeedRepo() {
        List<DoctorText.Row> rows =
                security(rowsFor(Diagnosis.TokenKind.CLASSIC, Optional.of(List.of("public_repo", "security_events"))));
        assertEquals(DoctorText.Status.PASSED, rows.getFirst().status());
        assertTrue(rows.getFirst().value().contains("advisories need repo"));
    }

    @Test
    void aTokenWithNeitherIsANoteWithTheCommandNotAFailure() {
        List<DoctorText.Row> rows = security(rowsFor(Diagnosis.TokenKind.CLASSIC, Optional.of(List.of("public_repo"))));
        assertEquals(DoctorText.Status.WARNING, rows.getFirst().status());
        assertTrue(rows.getFirst().value().contains("refuses the $ popup's alerts"));
        assertEquals("gh auth refresh -s security_events", rows.get(1).value());
    }

    @Test
    void aFineGrainedTokenIsToldThePermissionsWithoutTryingThem() {
        List<DoctorText.Row> rows = security(rowsFor(Diagnosis.TokenKind.FINE_GRAINED, Optional.empty()));
        assertEquals(DoctorText.Status.MUTED, rows.getFirst().status());
        String words = rows.stream().map(DoctorText.Row::value).reduce("", (left, right) -> left + " " + right);
        assertTrue(words.contains("Dependabot"));
        assertTrue(words.contains("Code scanning alerts"));
        assertTrue(words.contains("Secret scanning alerts"));
        assertTrue(words.contains("Repository security advisories"));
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
    void namesTheBackendAndTheAgentsWithoutFailingForAMissingOne() {
        String report = DoctorText.report(
                DoctorText.rows(withDoctor(picker()).state().doctor().orElseThrow(), 120, 80, TestClock.NOW));
        assertTrue(report.contains("## Coding agents\nRuns in        ✓ Herdr\n"), report);
        assertTrue(report.contains("Claude Code    ✓ 2.1.347 (Claude Code) · /usr/bin/claude\n"), report);
        assertTrue(report.contains("OpenCode       not installed\n"), report);
        assertTrue(report.contains("pi             ! no answer to --version · /usr/bin/pi\n"), report);
    }

    @Test
    void outsideEveryBackendItSaysWhatAgentsNeed() {
        Diagnosis base = diagnosis();
        Diagnosis outside = new Diagnosis(
                base.account(),
                base.limits(),
                base.limitsProblem(),
                base.tools(),
                new Diagnosis.Agents(Optional.empty(), List.of()),
                base.environment());
        AppModel model = picker();
        Effect.Diagnose diagnose = assertInstanceOf(Effect.Diagnose.class, model.update(Command.DOCTOR));
        model.onDiagnosis(diagnose.requestId(), outside);
        String report =
                DoctorText.report(DoctorText.rows(model.state().doctor().orElseThrow(), 120, 80, TestClock.NOW));
        assertTrue(report.contains("Runs in        neither Herdr nor Herdr App: agents need one\n"), report);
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
