package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.JobLog;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The actions tab, a run and its jobs, the log of a job, and every check of a pull request. */
class ActionsTest {

    private static final Instant NOW = TestClock.NOW;

    static WorkflowRun run(
            long id, String workflow, String title, Check.Outcome outcome, String state, int minutesAgo) {
        Instant started = NOW.minus(Duration.ofMinutes(minutesAgo));
        return new WorkflowRun(
                id,
                workflow.equals("CI") ? 7 : 8,
                workflow,
                title,
                (int) id,
                1,
                "main",
                "push",
                "alice",
                outcome,
                state,
                started,
                outcome == Check.Outcome.PENDING ? started : started.plusSeconds(195),
                "https://github.com/octocat/gh-luna/actions/runs/" + id);
    }

    static List<WorkflowRun> runs() {
        return List.of(
                run(103, "CI", "Fix the parser", Check.Outcome.FAILING, "failure", 5),
                run(102, "Docs", "Publish the docs", Check.Outcome.PENDING, "in progress", 12),
                run(101, "CI", "Add the actions tab", Check.Outcome.PASSING, "success", 180));
    }

    static List<RunJob> jobs() {
        Instant start = NOW.minus(Duration.ofMinutes(5));
        return List.of(
                new RunJob(
                        1,
                        "lint",
                        Check.Outcome.PASSING,
                        "success",
                        start,
                        start.plusSeconds(40),
                        "https://github.com/octocat/gh-luna/actions/runs/103/job/1",
                        List.of(new RunJob.Step(1, "Set up job", Check.Outcome.PASSING, "success", Optional.empty()))),
                new RunJob(
                        2,
                        "test",
                        Check.Outcome.FAILING,
                        "failure",
                        start,
                        start.plusSeconds(150),
                        "https://github.com/octocat/gh-luna/actions/runs/103/job/2",
                        List.of(
                                new RunJob.Step(
                                        1,
                                        "Set up job",
                                        Check.Outcome.PASSING,
                                        "success",
                                        Optional.of(Duration.ofSeconds(2))),
                                new RunJob.Step(
                                        2,
                                        "Run ./mvnw verify",
                                        Check.Outcome.FAILING,
                                        "failure",
                                        Optional.of(Duration.ofSeconds(140))),
                                new RunJob.Step(
                                        3, "Upload reports", Check.Outcome.NEUTRAL, "skipped", Optional.empty()))));
    }

    static JobLog log() {
        List<String> lines = new ArrayList<>(List.of(
                "﻿2026-12-12T12:55:00.1234567Z ##[group]Run actions/checkout@v4",
                "2026-12-12T12:55:00.2Z with:",
                "2026-12-12T12:55:00.3Z ##[endgroup]",
                "2026-12-12T12:55:01.0Z ##[group]Run ./mvnw verify",
                "2026-12-12T12:55:01.1Z [command]/usr/bin/bash -e script.sh"));
        for (int index = 1; index <= 30; index++) {
            lines.add("2026-12-12T12:55:02.0Z [INFO] \u001B[1mBuilding module " + index + "\u001B[m");
        }
        lines.add("2026-12-12T12:57:00.0Z [ERROR] Tests run: 12, Failures: 1");
        lines.add("2026-12-12T12:57:00.1Z ##[error]Process completed with exit code 1.");
        return new JobLog(lines, 0);
    }

    /** A clone open on the actions tab, its runs read. */
    static AppModel onActions() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect effect = model.update(Command.TAB_ACTIONS);
        Effect.LoadRuns load = assertInstanceOf(Effect.LoadRuns.class, effect);
        model.onRuns(load.requestId(), runs());
        return model;
    }

    static AppModel onRun() {
        AppModel model = onActions();
        Effect.LoadJobs load = assertInstanceOf(Effect.LoadJobs.class, model.update(Command.OPEN));
        model.onJobs(load.requestId(), jobs());
        return model;
    }

    static AppModel onLog() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(load.requestId(), log());
        return model;
    }

    private static Optional<RepoPopup> popup(AppModel model) {
        return model.state().open().work().popup();
    }

    @Test
    void theRunsAreReadTheFirstTimeTheTabIsShownOnly() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect first = model.update(Command.TAB_ACTIONS);
        Effect.LoadRuns load = assertInstanceOf(Effect.LoadRuns.class, first);
        assertEquals(Optional.empty(), load.workflowId());
        assertTrue(model.state().open().work().actions().loading());

        model.onRuns(load.requestId(), runs());
        model.update(Command.TAB_OVERVIEW);

        assertEquals(Effect.NONE, model.update(Command.TAB_ACTIONS), "the runs read before stay");
        assertEquals(3, model.state().open().work().actions().rows().size());
    }

    @Test
    void anAnswerToAnOlderReadIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadRuns stale = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.TAB_ACTIONS));
        Effect.LoadWorkflows workflows = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(workflows.requestId(), List.of(new Workflow(7, "CI", "ci.yml", "active", "")));
        model.update(Command.MOVE_DOWN);
        Effect.LoadRuns narrowed = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.OPEN));

        model.onRuns(stale.requestId(), runs());

        assertTrue(model.state().open().work().actions().runs().isEmpty(), "the runs of every workflow came late");
        model.onRuns(narrowed.requestId(), List.of(runs().getFirst()));
        assertEquals(1, model.state().open().work().actions().rows().size());
    }

    @Test
    void wChoosesAWorkflowAndEscGoesBackToEveryWorkflow() {
        AppModel model = onActions();
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        Workflow ci = new Workflow(7, "CI", ".github/workflows/ci.yml", "active", "");
        model.onWorkflows(load.requestId(), List.of(ci));
        model.update(Command.MOVE_DOWN);

        Effect.LoadRuns narrowed = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.OPEN));

        assertEquals(Optional.of(7L), narrowed.workflowId());
        assertTrue(popup(model).isEmpty());
        ActionsTab actions = model.state().open().work().actions();
        assertEquals(Optional.of(ci), actions.workflow());
        assertTrue(actions.runs().isEmpty(), "the runs of every workflow are not the runs of CI");

        model.onRuns(narrowed.requestId(), List.of(runs().getFirst()));
        Effect.LoadRuns every = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.CLOSE_OVERLAY));

        assertEquals(Optional.empty(), every.workflowId());
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen(), "Esc clears the workflow before going home");
    }

    @Test
    void enterOnARunReadsItsJobsWithTheCursorOnTheFirstFailure() {
        AppModel model = onActions();
        Effect.LoadJobs load = assertInstanceOf(Effect.LoadJobs.class, model.update(Command.OPEN));
        assertEquals(103, load.runId());

        model.onJobs(load.requestId(), jobs());

        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertEquals("test", run.selected().orElseThrow().name());
    }

    @Test
    void enterOnAJobReadsItsLogFromTheFirstError() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        assertEquals(2, load.jobId());

        model.onJobLog(load.requestId(), log());

        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        LogView view = run.log().orElseThrow();
        LogText.Layout layout = view.layout(AppView.readerTextWidth(80));
        assertTrue(view.scroll() > 0, "a long log opens near its error");
        assertTrue(layout.errors().getFirst() >= view.scroll());
        assertTrue(layout.errors().getFirst() < view.scroll() + AppView.readerRows(24));
    }

    @Test
    void theArrowsJumpBetweenStepsAndEscGoesBackToTheRun() {
        AppModel model = onLog();
        model.update(Command.HOME, 10, 80, 24);
        model.update(Command.UNFOLD, 10, 80, 24);
        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertEquals(2, run.log().orElseThrow().scroll(), "the second group starts on the third row");

        model.update(Command.CLOSE_OVERLAY);
        run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertTrue(run.log().isEmpty());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
        assertEquals(Section.ACTIONS, model.state().open().work().section());
    }

    @Test
    void anOldLogAnswerIsDropped() {
        AppModel model = onRun();
        Effect.LoadJobLog first = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadJobLog second = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));

        model.onJobLog(first.requestId(), log());

        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertTrue(run.log().orElseThrow().lines().isEmpty());
        assertTrue(second.requestId() > first.requestId());
    }

    @Test
    void wOnTheOverviewStillResets() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.RESET);
        assertTrue(popup(model).isEmpty());
    }

    private static AppModel pullWithChecks() {
        return PullFixtures.openPull(PullFixtures.withChecks(
                PullFixtures.detail(PullFixtures.clean()),
                List.of(
                        new Check(
                                "build",
                                Check.Outcome.FAILING,
                                "failure",
                                "https://github.com/octocat/gh-luna/actions/runs/1/job/55",
                                Optional.of(55L),
                                Optional.of(Duration.ofSeconds(83))),
                        new Check(
                                "ci/jenkins",
                                Check.Outcome.FAILING,
                                "error: Build broke",
                                "https://jenkins.example/job/1",
                                Optional.empty(),
                                Optional.empty()),
                        new Check(
                                "unit",
                                Check.Outcome.PASSING,
                                "success",
                                "",
                                Optional.of(56L),
                                Optional.of(Duration.ofSeconds(12)))),
                Optional.empty()));
    }

    @Test
    void cListsEveryCheckAndEnterReadsTheLogOfAnActionsJob() {
        AppModel model = pullWithChecks();
        assertEquals(Effect.NONE, model.update(Command.CHECKS));
        assertInstanceOf(PullPopup.Checks.class, model.state().detailPopup().orElseThrow());

        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        assertEquals(55, load.jobId());
        model.onJobLog(load.requestId(), log());

        PullPopup.Checks checks = assertInstanceOf(
                PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        assertTrue(checks.log().orElseThrow().lines().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void enterOnACheckOfAnotherAppOpensItWhereItLives() {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);
        model.update(Command.MOVE_DOWN);

        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN));

        assertEquals("https://jenkins.example/job/1", open.url());
    }

    @Test
    void theLogLosesItsTimestampsColoursAndCommands() {
        List<LogText.Line> lines = LogText.parse(log().lines());

        assertEquals(new LogText.Line("▸ Run actions/checkout@v4", LogText.Kind.GROUP), lines.getFirst());
        assertEquals(new LogText.Line("with:", LogText.Kind.TEXT), lines.get(1));
        assertEquals(new LogText.Line("▸ Run ./mvnw verify", LogText.Kind.GROUP), lines.get(2));
        assertEquals(new LogText.Line("$ /usr/bin/bash -e script.sh", LogText.Kind.COMMAND), lines.get(3));
        assertEquals(new LogText.Line("[INFO] Building module 1", LogText.Kind.TEXT), lines.get(4));
        assertEquals(new LogText.Line("✗ Process completed with exit code 1.", LogText.Kind.ERROR), lines.getLast());
        assertFalse(lines.stream().anyMatch(line -> line.text().contains("endgroup")));
    }

    // Frames

    @Test
    void actions80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-80x24.txt", onActions(), 80, 24);
    }

    @Test
    void actionsRun80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-run-80x24.txt", onRun(), 80, 24);
    }

    @Test
    void actionsLog80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-log-80x24.txt", onLog(), 80, 24);
    }

    @Test
    void actionsWorkflows80x24() throws IOException {
        AppModel model = onActions();
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(
                load.requestId(),
                List.of(
                        new Workflow(7, "CI", ".github/workflows/ci.yml", "active", ""),
                        new Workflow(8, "Docs", ".github/workflows/docs.yml", "active", ""),
                        new Workflow(9, "Nightly", ".github/workflows/nightly.yml", "disabled_inactivity", "")));
        ScreensGoldenTest.assertGolden("actions-workflows-80x24.txt", model, 80, 24);
    }

    @Test
    void pullChecksPopup80x24() throws IOException {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);
        ScreensGoldenTest.assertGolden("pull-checks-popup-80x24.txt", model, 80, 24);
    }

    @Test
    void theChecksTileSaysHowToSeeTheRest() {
        List<Check> many = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            many.add(PullFixtures.check("check " + index, Check.Outcome.PASSING));
        }
        AppModel model = PullFixtures.openPull(
                PullFixtures.withChecks(PullFixtures.detail(PullFixtures.clean()), many, Optional.empty()));
        String frame = Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 30), 80, 30));
        assertTrue(frame.contains("C lists every check"), frame);
    }
}
