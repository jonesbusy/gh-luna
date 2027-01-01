package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.JobLog;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowDispatch;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.IntStream;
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
                "https://github.com/octocat/gh-luna/actions/runs/" + id,
                "octocat/gh-luna",
                "abc1234def5678",
                ".github/workflows/" + workflow.toLowerCase(Locale.ROOT) + ".yml",
                WorkflowRun.Origin.FORK);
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
                        List.of(new RunJob.Step(
                                1, "Set up job", Check.Outcome.PASSING, "success", start, start.plusSeconds(2)))),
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
                                        start.minusSeconds(1),
                                        start.plusSeconds(1)),
                                new RunJob.Step(
                                        2,
                                        "Run ./mvnw verify",
                                        Check.Outcome.FAILING,
                                        "failure",
                                        start.plusSeconds(1),
                                        start.plusSeconds(141)),
                                new RunJob.Step(
                                        3,
                                        "Upload reports",
                                        Check.Outcome.NEUTRAL,
                                        "skipped",
                                        start.plusSeconds(141),
                                        start.plusSeconds(141)))));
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
        return new JobLog(lines, 0, jobs().get(1).steps());
    }

    /** A clone open on the actions tab, its runs read. */
    static AppModel onActions() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect effect = model.update(Command.TAB_ACTIONS);
        Effect.LoadRuns load = assertInstanceOf(Effect.LoadRuns.class, effect);
        model.onRuns(load.requestId(), runs());
        return model;
    }

    static List<RunArtifact> artifacts() {
        return List.of(
                new RunArtifact(71, "coverage", 1_900_000, false, NOW.plus(Duration.ofDays(6))),
                new RunArtifact(72, "test-reports", 76_748, true, NOW.minus(Duration.ofDays(1))));
    }

    /** Enter on a run of the tab: its jobs and its artifacts are asked together. */
    private static Effect.LoadJobs openRun(AppModel model) {
        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        Effect.LoadArtifacts artifacts =
                assertInstanceOf(Effect.LoadArtifacts.class, reads.effects().get(1));
        Effect.LoadJobs jobs =
                assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst());
        assertEquals(jobs.runId(), artifacts.runId());
        assertEquals(jobs.requestId(), artifacts.requestId());
        return jobs;
    }

    /** A run open over the tab, its jobs and artifacts read. */
    static AppModel onRunScreen() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), jobs());
        model.onArtifacts(load.requestId(), artifacts());
        return model;
    }

    /** The jobs and steps of a run, on its failed job. */
    static AppModel onRun() {
        AppModel model = onRunScreen();
        assertEquals(Effect.NONE, model.update(Command.OPEN), "the jobs read for the run have their steps");
        return model;
    }

    static AppModel onLog() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(load.requestId(), LogText.clean(log()));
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
        Effect.LoadJobs load = openRun(model);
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

        model.onJobLog(load.requestId(), LogText.clean(log()));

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
        assertEquals(3, run.log().orElseThrow().scroll(), "the heading of the second step");

        model.update(Command.CLOSE_OVERLAY);
        run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertTrue(run.log().isEmpty());
        assertTrue(run.stepsShown());

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(runPopup(model).stepsShown(), "the run, before its tab");
        assertEquals("test", runPopup(model).selected().orElseThrow().name());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
        assertEquals(Section.ACTIONS, model.state().open().work().section());
    }

    private static RepoPopup.Run runPopup(AppModel model) {
        return assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
    }

    @Test
    void aRunShowsItsJobsWithoutTheirStepsAndEnterOpensTheOneUnderTheCursor() {
        AppModel model = onRunScreen();
        assertEquals(2, runPopup(model).rows().size(), "the failed job shows no step here");
        assertTrue(AppView.hintsFor(model.state())
                .containsAll(List.of(new KeyMap.Hint("enter", "steps"), new KeyMap.Hint("esc", "close"))));

        model.update(Command.FOLD);
        model.update(Command.MOVE_UP);
        model.update(Command.OPEN);

        assertTrue(runPopup(model).stepsShown());
        assertEquals("lint", runPopup(model).selected().orElseThrow().name());
        assertEquals(Set.of("lint", "test"), runPopup(model).unfolded());
        assertTrue(AppView.hintsFor(model.state())
                .containsAll(List.of(new KeyMap.Hint("enter", "log"), new KeyMap.Hint("esc", "back"))));
    }

    @Test
    void enterOnARunWhoseJobsAreNotReadDoesNothing() {
        AppModel model = onActions();
        model.update(Command.OPEN);

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertFalse(runPopup(model).stepsShown());
    }

    @Test
    void oOnARunOpensTheRunRatherThanAJob() {
        Effect.OpenUrl open =
                assertInstanceOf(Effect.OpenUrl.class, onRunScreen().update(Command.OPEN_BROWSER));

        assertEquals("https://github.com/octocat/gh-luna/actions/runs/103", open.url());
    }

    @Test
    void aRefreshReadsTheRunAgainForThePopupAndTheTab() {
        AppModel model = onRunScreen();
        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadRun load =
                assertInstanceOf(Effect.LoadRun.class, refresh.effects().get(1));
        assertEquals(103, load.runId());
        assertTrue(runPopup(model).jobs().isPresent(), "the jobs stay until the answer");
        WorkflowRun passed = run(103, "CI", "Fix the parser", Check.Outcome.PASSING, "success", 5);

        model.onRun(load.requestId() - 1, passed);
        assertEquals("failure", runPopup(model).run().state(), "an older answer is dropped");
        model.onRun(load.requestId(), passed);

        assertEquals("success", runPopup(model).run().state());
        assertEquals(
                "success",
                model.state().open().work().actions().selected().orElseThrow().state());
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void theCursorGoesFromTheJobsToTheArtifactsWhichHaveNoLogNorRerun() {
        AppModel model = onRunScreen();
        model.update(Command.MOVE_DOWN);

        assertEquals(
                "coverage", runPopup(model).artifacts().selected().orElseThrow().name());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertFalse(runPopup(model).stepsShown());
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "steps")));
        // R on an artifact re-runs the run, not a job
        assertEquals(Effect.NONE, model.update(Command.REPLY));
        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(List.of(RepoPopup.Rerun.Scope.FAILED, RepoPopup.Rerun.Scope.ALL), rerun.choices());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(runPopup(model).artifacts().selected().isPresent(), "Esc goes back to the artifact");

        model.update(Command.MOVE_UP);
        assertEquals("test", runPopup(model).selected().orElseThrow().name());
        model.update(Command.END);
        assertEquals(
                "test-reports",
                runPopup(model).artifacts().selected().orElseThrow().name());
        model.update(Command.HOME);
        assertEquals("lint", runPopup(model).selected().orElseThrow().name());
    }

    @Test
    void oOnAnArtifactOpensItsArchiveAndTheRunOnceItExpired() {
        AppModel model = onRunScreen();
        model.update(Command.MOVE_DOWN);
        String run = "https://github.com/octocat/gh-luna/actions/runs/103";
        assertEquals(new Effect.OpenUrl(run + "/artifacts/71"), model.update(Command.OPEN_BROWSER));

        model.update(Command.MOVE_DOWN);
        assertEquals(new Effect.OpenUrl(run), model.update(Command.OPEN_BROWSER));
    }

    @Test
    void aRefreshKeepsTheCursorOnItsArtifact() {
        AppModel model = onRunScreen();
        model.update(Command.MOVE_DOWN);
        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadArtifacts load =
                assertInstanceOf(Effect.LoadArtifacts.class, refresh.effects().get(2));
        RunArtifact added = new RunArtifact(73, "a-new-one", 10, false, Instant.EPOCH);

        model.onArtifacts(
                load.requestId(), List.of(added, artifacts().get(0), artifacts().get(1)));
        assertEquals(
                "coverage", runPopup(model).artifacts().selected().orElseThrow().name());

        model.onArtifacts(load.requestId(), List.of());
        assertEquals("test", runPopup(model).selected().orElseThrow().name(), "back on the job once none is left");
    }

    @Test
    void theArtifactsNotReadLeaveTheJobsAndSayWhy() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        assertTrue(screen(model).contains("Asking GitHub for the artifacts"));

        model.onArtifactsFailure(load.requestId(), "Server Error");
        model.onJobs(load.requestId(), jobs());

        assertEquals("test", runPopup(model).selected().orElseThrow().name());
        assertTrue(screen(model).contains("Cannot read the artifacts: Server Error"), screen(model));
    }

    @Test
    void artifactsThatArriveBehindARerunShowOnceItIsClosed() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), jobs());
        model.update(Command.REPLY);
        assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());

        model.onArtifacts(load.requestId(), artifacts());
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(2, runPopup(model).artifacts().rows().size());
    }

    @Test
    void theArtifactsOfALargeRunAreReachedPastItsJobs() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        List<RunJob> many = new ArrayList<>();
        for (int index = 0; index < 60; index++) {
            many.add(jobs().getFirst());
        }
        model.onJobs(load.requestId(), many);
        model.onArtifacts(load.requestId(), artifacts());
        assertTrue(screen(model).contains("2 artifacts"), "counted on top, as their rows are out of sight");
        assertFalse(screen(model).contains("coverage"));

        model.update(Command.END);

        assertTrue(screen(model).contains("› test-reports"), screen(model));
    }

    @Test
    void theArrowsShowAndHideTheStepsOfAJob() {
        AppModel model = onRun();
        assertEquals(Set.of("test"), runPopup(model).unfolded(), "the failed job shows its steps");

        model.update(Command.MOVE_UP);
        assertEquals("lint", runPopup(model).selected().orElseThrow().name());
        model.update(Command.UNFOLD);
        assertEquals(6, runPopup(model).rows().size(), "both jobs show their steps");
        model.update(Command.MOVE_DOWN);
        assertEquals(OptionalInt.of(0), runPopup(model).step());

        model.update(Command.FOLD);
        assertEquals(Set.of("test"), runPopup(model).unfolded());
        assertEquals(OptionalInt.empty(), runPopup(model).step(), "the cursor goes back to the job");
        assertEquals("lint", runPopup(model).selected().orElseThrow().name());
    }

    @Test
    void enterOnAStepOpensTheLogAtThatStep() {
        AppModel model = onRun();
        model.update(Command.MOVE_DOWN);
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        assertEquals(2, load.jobId());
        assertEquals(jobs().get(1).steps(), load.steps(), "the steps read with the job are not read again");
        model.onJobLog(load.requestId(), LogText.clean(log()));
        assertEquals(0, runPopup(model).log().orElseThrow().scroll(), "the first step, not the job's first error");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(OptionalInt.of(0), runPopup(model).step(), "Esc goes back to the step");
        model.update(Command.MOVE_DOWN);
        load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(load.requestId(), LogText.clean(log()));
        assertTrue(runPopup(model).log().orElseThrow().scroll() > 3, "a failed step opens near its error");
    }

    @Test
    void oOnAStepOpensItOnGitHub() {
        AppModel model = onRun();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);

        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));

        assertEquals("https://github.com/octocat/gh-luna/actions/runs/103/job/2#step:2:1", open.url());
    }

    @Test
    void aRefreshKeepsTheCursorOnItsStepWhenTheJobsMove() {
        AppModel model = onRun();
        model.update(Command.MOVE_DOWN);
        Effect.Batch refresh = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        Effect.LoadJobs load =
                assertInstanceOf(Effect.LoadJobs.class, refresh.effects().getFirst());

        model.onJobs(load.requestId(), List.of(jobs().get(1), jobs().get(0)));

        assertEquals("test", runPopup(model).selected().orElseThrow().name());
        assertEquals(OptionalInt.of(0), runPopup(model).step());
        assertEquals(Set.of("test"), runPopup(model).unfolded());
    }

    /** The job as it runs: its first step is running, the others wait. */
    static RunJob runningJob(RunJob done) {
        Instant start = done.startedAt();
        return new RunJob(
                done.id(),
                done.name(),
                Check.Outcome.PENDING,
                "in progress",
                start,
                Instant.EPOCH,
                done.url(),
                List.of(
                        new RunJob.Step(1, "Set up job", Check.Outcome.PASSING, "success", start, start.plusSeconds(2)),
                        new RunJob.Step(
                                2,
                                "Run ./mvnw verify",
                                Check.Outcome.PENDING,
                                "in progress",
                                start.plusSeconds(2),
                                Instant.EPOCH),
                        new RunJob.Step(
                                3, "Upload reports", Check.Outcome.PENDING, "queued", Instant.EPOCH, Instant.EPOCH)));
    }

    /** The jobs and steps of a run, on its job that runs. */
    static AppModel onRunningLog() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), List.of(runningJob(jobs().get(1))));
        model.update(Command.OPEN);
        return model;
    }

    @Test
    void theLogOfARunningJobFollowsItsStepsInsteadOfAskingForTheLog() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), List.of(runningJob(jobs().get(1))));
        model.update(Command.OPEN);

        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));

        assertEquals(2, read.jobId());
        assertTrue(runPopup(model).log().isPresent());
    }

    @Test
    void aRunningJobIsReadAgainAfterTheIntervalWhileItsLogIsOpen() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));

        Effect.WaitJob wait =
                assertInstanceOf(Effect.WaitJob.class, model.onJob(read.requestId(), runningJob(jobs().get(1))));
        assertEquals(AppModel.FOLLOW_INTERVAL, wait.delay());

        Effect.ReadJob again = assertInstanceOf(Effect.ReadJob.class, model.onJobDue(wait.requestId(), wait.jobId()));
        assertEquals(read.requestId(), again.requestId());
    }

    @Test
    void theLogOpensOnceTheFollowedJobHasFinished() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));
        Effect.WaitJob wait =
                assertInstanceOf(Effect.WaitJob.class, model.onJob(read.requestId(), runningJob(jobs().get(1))));

        Effect.LoadJobLog log = assertInstanceOf(Effect.LoadJobLog.class, model.onJob(wait.requestId(), jobs().get(1)));
        model.onJobLog(log.requestId(), LogText.clean(log()));

        LogView view = runPopup(model).log().orElseThrow();
        assertTrue(view.live().isEmpty(), "the job is no longer followed");
        assertTrue(view.lines().isPresent(), "its log is shown");
    }

    @Test
    void aReadOfAClosedLogStopsFollowing() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));
        Effect.WaitJob wait =
                assertInstanceOf(Effect.WaitJob.class, model.onJob(read.requestId(), runningJob(jobs().get(1))));
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Effect.NONE, model.onJobDue(wait.requestId(), wait.jobId()));
        assertEquals(Effect.NONE, model.onJob(read.requestId(), jobs().get(1)));
        assertTrue(runPopup(model).log().isEmpty());
    }

    @Test
    void aFailedReadStopsFollowingAndSaysWhy() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));
        model.onJobLogFailure(read.requestId(), "rate limit exceeded");

        LogView view = runPopup(model).log().orElseThrow();
        assertEquals(Optional.of("rate limit exceeded"), view.failure());
    }

    @Test
    void scrollingStopsFollowingAndEndResumesIt() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));
        model.onJob(read.requestId(), runningJob(jobs().get(1)));
        assertTrue(runPopup(model).log().orElseThrow().tracking());

        model.update(Command.MOVE_UP, 10, 80, 24);
        assertFalse(runPopup(model).log().orElseThrow().tracking(), "a scroll stops the following");

        model.update(Command.END, 10, 80, 24);
        assertTrue(runPopup(model).log().orElseThrow().tracking(), "End follows the step that runs again");
    }

    @Test
    void aSkippedStepSaysSoRatherThanZeroSeconds() {
        assertEquals(Optional.empty(), jobs().get(1).steps().get(2).took());
    }

    @Test
    void anOldLogAnswerIsDropped() {
        AppModel model = onRun();
        Effect.LoadJobLog first = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadJobLog second = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));

        model.onJobLog(first.requestId(), LogText.clean(log()));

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

    static AppModel pullWithChecks() {
        return PullFixtures.openPull(checkedPull());
    }

    static PullDetail checkedPull() {
        return PullFixtures.withChecks(
                PullFixtures.detail(PullFixtures.clean()),
                List.of(
                        new Check(
                                "build",
                                Check.Outcome.FAILING,
                                "failure",
                                "https://github.com/octocat/gh-luna/actions/runs/1/job/55",
                                Optional.of(55L),
                                Optional.of(55L),
                                Optional.of(Duration.ofSeconds(83))),
                        new Check(
                                "ci/jenkins",
                                Check.Outcome.FAILING,
                                "error: Build broke",
                                "https://jenkins.example/job/1",
                                Optional.empty(),
                                Optional.empty(),
                                Optional.empty()),
                        new Check(
                                "unit",
                                Check.Outcome.PASSING,
                                "success",
                                "",
                                Optional.of(56L),
                                Optional.of(56L),
                                Optional.of(Duration.ofSeconds(12)))),
                Optional.empty());
    }

    @Test
    void cListsEveryCheckAndEnterReadsTheLogOfAnActionsJob() {
        AppModel model = pullWithChecks();
        assertEquals(Effect.NONE, model.update(Command.CHECKS));
        assertInstanceOf(PullPopup.Checks.class, model.state().detailPopup().orElseThrow());

        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN));
        assertEquals(55, load.jobId());
        model.onJobLog(load.requestId(), LogText.clean(log()));

        PullPopup.Checks checks = assertInstanceOf(
                PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        assertTrue(checks.log().orElseThrow().lines().isPresent());
        assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        model.onCopied(AppState.OpenRepo.Note.info("Copied visible lines"));
        checks = assertInstanceOf(
                PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        assertEquals(
                "Copied visible lines",
                checks.log().orElseThrow().note().orElseThrow().text());
        assertTrue(screen(model).contains("Copied visible lines"));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void enterOnACheckOfAnotherAppDoesNotOpenTheBrowserButOOpensIt() {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        Effect.OpenUrl open = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));

        assertEquals("https://jenkins.example/job/1", open.url());
    }

    @Test
    void rInTheChecksPopupProposesToRerunTheActionsJobAndEnterRerunsIt() {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);

        assertEquals(Effect.NONE, model.update(Command.REPLY));
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(Optional.of(PullOperation.RERUN_CHECK), pull.proposed());
        String confirm = Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
        assertTrue(confirm.contains("Re-run the check \u201cbuild\u201d of #42"), confirm);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RERUN_CHECK, run.operation());
        PullChange.RerunCheck change =
                assertInstanceOf(PullChange.RerunCheck.class, run.change().orElseThrow());
        assertEquals(new PullChange.RerunCheck("build", Optional.of(55L), 55L), change);
        assertInstanceOf(PullPopup.Checks.class, model.state().detailPopup().orElseThrow());

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.RERUN_CHECK, 42, true, "Asked GitHub"));
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(Set.of(PullScreen.Part.CHECKS), reload.parts());
        assertEquals(Optional.of("main"), reload.base(), "the checks it requires are read without the head");
        assertEquals(AppModel.DISPATCH_DELAY, reload.delay(), "the check starts again a moment after GitHub answers");
    }

    @Test
    void escCancelsTheRerunAndKeepsTheChecksOpen() {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);
        model.update(Command.REPLY);

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));

        assertTrue(model.state().open().work().pull().orElseThrow().proposed().isEmpty());
        PullPopup.Checks checks = assertInstanceOf(
                PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        assertTrue(checks.change().isEmpty());
    }

    @Test
    void aCommitStatusCannotBeRerun() {
        AppModel model = pullWithChecks();
        model.update(Command.CHECKS);
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.REPLY));

        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.proposed().isEmpty());
        assertTrue(
                pull.note().orElseThrow().text().contains("commit status"),
                pull.note().toString());
    }

    @Test
    void aCheckOfAnotherAppIsRerunByItsCheckRun() {
        AppModel model = PullFixtures.openPull(PullFixtures.withChecks(
                PullFixtures.detail(PullFixtures.clean()),
                List.of(new Check(
                        "Jenkins",
                        Check.Outcome.FAILING,
                        "failure",
                        "https://github.com/octocat/gh-luna/runs/77",
                        Optional.empty(),
                        Optional.of(77L),
                        Optional.empty())),
                Optional.empty()));
        model.update(Command.CHECKS);
        model.update(Command.REPLY);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        assertEquals(
                new PullChange.RerunCheck("Jenkins", Optional.empty(), 77L),
                run.change().orElseThrow());
    }

    @Test
    void rInARunOffersTheJobFirstAndEnterTwiceRerunsIt() {
        AppModel model = onRun();

        assertEquals(Effect.NONE, model.update(Command.REPLY));
        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(
                List.of(RepoPopup.Rerun.Scope.JOB, RepoPopup.Rerun.Scope.FAILED, RepoPopup.Rerun.Scope.ALL),
                rerun.choices());
        assertEquals(Optional.of(RepoPopup.Rerun.Scope.JOB), rerun.chosen());
        assertEquals("test", rerun.job().orElseThrow().name());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back")));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(screen(model).contains("Re-run the job \u201ctest\u201d of CI #103"), screen(model));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.RerunJob effect = assertInstanceOf(Effect.RerunJob.class, model.update(Command.OPEN));
        assertEquals(2, effect.jobId());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a second Enter does not re-run it twice");

        Effect.Batch reload =
                assertInstanceOf(Effect.Batch.class, model.onRerun(effect.requestId(), "Started test again"));
        Effect.LoadJobs jobs =
                assertInstanceOf(Effect.LoadJobs.class, reload.effects().get(0));
        assertEquals(103, jobs.runId());
        // GitHub starts the new attempt a moment after it answers: read at once, the old one still shows
        assertEquals(AppModel.DISPATCH_DELAY, jobs.delay());
        Effect.LoadRuns runs =
                assertInstanceOf(Effect.LoadRuns.class, reload.effects().get(1));
        assertEquals(AppModel.DISPATCH_DELAY, runs.delay());
        Effect.LoadRun read =
                assertInstanceOf(Effect.LoadRun.class, reload.effects().get(3));
        assertEquals(AppModel.DISPATCH_DELAY, read.delay());
        assertEquals(jobs.requestId(), read.requestId());
        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertEquals("test", run.selected().orElseThrow().name());
        assertEquals(
                Optional.of("Started test again"),
                model.state().open().work().actions().notice());
        // Until it is read again, the run shows as queued, in its next attempt: not as the attempt that failed
        assertEquals(Check.Outcome.PENDING, run.run().outcome());
        assertEquals(2, run.run().attempt());
        assertEquals(
                Check.Outcome.PENDING,
                model.state().open().work().actions().selected().orElseThrow().outcome());

        // The runs read again show the new attempt, in the list and in the popup's header
        WorkflowRun again = run(103, "CI", "Fix the parser", Check.Outcome.PENDING, "in progress", 0);
        model.onRuns(runs.requestId(), List.of(again));
        assertEquals(again, ((RepoPopup.Run) popup(model).orElseThrow()).run());
        assertEquals(List.of(again), model.state().open().work().actions().allRows());
    }

    @Test
    void escOnTheRerunGoesBackOneStepAtATimeAndARefusalSaysWhy() {
        AppModel model = onRun();
        model.update(Command.REPLY);
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        RepoPopup.Rerun choices =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertFalse(choices.proposed(), "Esc in the confirmation comes back to the choices");
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(runPopup(model).stepsShown(), "Esc on the choices goes back to the run, as it was");

        model.update(Command.REPLY);
        model.update(Command.OPEN);
        Effect.RerunJob effect = assertInstanceOf(Effect.RerunJob.class, model.update(Command.OPEN));
        model.onRerunRefused(effect.requestId(), "Resource not accessible by integration");

        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(Optional.of("Not started again: Resource not accessible by integration"), rerun.failure());
        assertTrue(screen(model).contains("Resource not accessible by integration"), screen(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter asks again before a retry");
        assertTrue(((RepoPopup.Rerun) popup(model).orElseThrow()).proposed());
    }

    @Test
    void theFailedJobsOfARunRunAgainByTheirOwnEndpoint() {
        AppModel model = onRun();
        model.update(Command.REPLY);
        model.update(Command.MOVE_DOWN);
        assertEquals(
                Optional.of(RepoPopup.Rerun.Scope.FAILED),
                ((RepoPopup.Rerun) popup(model).orElseThrow()).chosen());
        assertTrue(screen(model).contains("Failed jobs  1: test"), screen(model));

        model.update(Command.OPEN);
        assertTrue(
                screen(model).contains("Re-run the failed job \u201ctest\u201d of CI #103 on the same"), screen(model));
        assertTrue(screen(model).contains("Attempt 2 runs test and the jobs that need it."), screen(model));

        Effect.RerunRun effect = assertInstanceOf(Effect.RerunRun.class, model.update(Command.OPEN));
        assertTrue(effect.failedOnly());
        assertEquals(103, effect.runId());
        assertEquals("the failed job \u201ctest\u201d of CI #103", effect.what());
        assertInstanceOf(Effect.Batch.class, model.onRerun(effect.requestId(), "Started"));
        assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
    }

    @Test
    void everyJobOfARunRunsAgainFromTheLastChoice() {
        AppModel model = onRun();
        model.update(Command.REPLY);
        model.update(Command.END);
        model.update(Command.OPEN);
        assertTrue(screen(model).contains("Re-run every job of CI #103 on the same commit?"), screen(model));

        Effect.RerunRun effect = assertInstanceOf(Effect.RerunRun.class, model.update(Command.OPEN));
        assertFalse(effect.failedOnly());
        assertEquals("every job of CI #103", effect.what());
    }

    @Test
    void aRunWithoutAFailedJobOffersNoFailedJobs() {
        AppModel model = onActions();
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), List.of(jobs().getFirst()));
        model.update(Command.REPLY);

        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(List.of(RepoPopup.Rerun.Scope.JOB, RepoPopup.Rerun.Scope.ALL), rerun.choices());
        assertFalse(screen(model).contains("Failed jobs"), screen(model));
    }

    @Test
    void rOnTheTabReadsTheJobsThenOffersTheFailedOnesFirst() {
        AppModel model = onActions();
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("R", "re-run")));

        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.REPLY));
        Effect.LoadJobs load =
                assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst());
        assertEquals(103, load.runId());
        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertTrue(rerun.fromList());
        assertEquals(List.of(), rerun.choices());
        assertTrue(screen(model).contains("Reading the jobs of this run"), screen(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing to choose before the jobs are read");

        model.onJobs(load.requestId(), jobs());
        rerun = assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(List.of(RepoPopup.Rerun.Scope.FAILED, RepoPopup.Rerun.Scope.ALL), rerun.choices());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "close")));

        // Esc closes onto the tab, on the run
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
        assertEquals(
                103,
                model.state().open().work().actions().selected().orElseThrow().id());
    }

    @Test
    void aRerunFromTheTabShowsTheRunItStartedAgain() {
        AppModel model = onActions();
        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.REPLY));
        Effect.LoadJobs load =
                assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst());
        model.onJobs(load.requestId(), jobs());
        model.update(Command.OPEN);

        Effect.RerunRun effect = assertInstanceOf(Effect.RerunRun.class, model.update(Command.OPEN));
        assertTrue(effect.failedOnly());
        Effect.Batch reload = assertInstanceOf(Effect.Batch.class, model.onRerun(effect.requestId(), "Started"));

        RepoPopup.Run run = runPopup(model);
        assertEquals(2, run.jobs().orElseThrow().size(), "the jobs stay until the new attempt replaces them");
        Effect.LoadJobs again =
                assertInstanceOf(Effect.LoadJobs.class, reload.effects().getFirst());
        model.onJobs(load.requestId(), List.of());
        assertEquals(2, runPopup(model).jobs().orElseThrow().size(), "an answer to the old read is dropped");
        model.onJobs(again.requestId(), List.of(jobs().getFirst()));
        assertEquals(1, runPopup(model).jobs().orElseThrow().size());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
    }

    @Test
    void aRunStillRunningIsNotRerun() {
        AppModel model = onActions();
        model.update(Command.MOVE_DOWN);
        assertEquals(
                102,
                model.state().open().work().actions().selected().orElseThrow().id());

        assertEquals(Effect.NONE, model.update(Command.REPLY));

        assertTrue(popup(model).isEmpty());
        assertEquals(
                Optional.of("Docs #102 is still running: it can run again once it has finished"),
                model.state().open().work().actions().notice());

        // In its popup too, R says so and nothing is proposed
        Effect.LoadJobs load = openRun(model);
        model.onJobs(load.requestId(), List.of());
        model.update(Command.REPLY);
        assertEquals(
                Optional.of("Docs #102 is still running: it can run again once it has finished"),
                runPopup(model).failure());
    }

    @Test
    void aRefusalOfTheWholeRunShowsGitHubsReason() {
        AppModel model = onRun();
        model.update(Command.REPLY);
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.RerunRun effect = assertInstanceOf(Effect.RerunRun.class, model.update(Command.OPEN));

        model.onRerunRefused(
                effect.requestId(), "Unable to re-run this workflow run because it was created over a month ago");

        RepoPopup.Rerun rerun =
                assertInstanceOf(RepoPopup.Rerun.class, popup(model).orElseThrow());
        assertEquals(Optional.of(RepoPopup.Rerun.Scope.ALL), rerun.chosen(), "the choice stays");
        assertTrue(screen(model).contains("created over a month ago"), screen(model));
        assertEquals(Effect.NONE, model.onRerun(effect.requestId(), "late"), "a refused re-run never starts later");
    }

    @Test
    void theLogLosesItsTimestampsColoursAndCommands() {
        List<LogText.Line> lines = LogText.parse(new JobLog(log().lines(), 0, List.of()));

        assertEquals(new LogText.Line("▸ Run actions/checkout@v4", LogText.Kind.GROUP, 1), lines.getFirst());
        assertEquals(new LogText.Line("with:", LogText.Kind.TEXT, 1), lines.get(1));
        assertEquals(new LogText.Line("▸ Run ./mvnw verify", LogText.Kind.GROUP, 1), lines.get(2));
        assertEquals(new LogText.Line("$ /usr/bin/bash -e script.sh", LogText.Kind.COMMAND, 1), lines.get(3));
        assertEquals(new LogText.Line("[INFO] Building module 1", LogText.Kind.TEXT, 1), lines.get(4));
        assertEquals(new LogText.Line("✗ Process completed with exit code 1.", LogText.Kind.ERROR, 1), lines.getLast());
        assertFalse(lines.stream().anyMatch(line -> line.text().contains("endgroup")));
    }

    @Test
    void logCopiesOriginalLinesAndSelectsAcrossWrappedRows() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 40, 12));
        String longLine = "wide ".repeat(30);
        model.onJobLog(
                load.requestId(),
                LogText.clean(new JobLog(
                        List.of("2026-12-12T12:55:00Z \u001b[31m" + longLine + "\u001b[m", "second", "third"),
                        0,
                        List.of())));

        Effect.Copy visible = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA, 10, 40, 12));
        assertTrue(visible.text().startsWith(longLine + "\n"));
        assertFalse(visible.text().contains("\u001b"));
        assertFalse(visible.text().contains("2026-"));
        model.update(Command.MARK, 10, 40, 12);
        model.update(Command.MOVE_DOWN, 10, 40, 12);
        Effect.Copy selection = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA, 10, 40, 12));
        assertEquals(longLine + "\nsecond", selection.text());
        model.update(Command.MOVE_UP, 10, 40, 12);
        assertEquals(
                longLine,
                assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA, 10, 40, 12))
                        .text());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(runPopup(model).log().orElseThrow().selection().isEmpty());
    }

    @Test
    void selectionCursorShowsOnTheVisiblePartOfAWrappedLine() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 60, 16));
        model.onJobLog(load.requestId(), LogText.clean(new JobLog(List.of("wide ".repeat(200)), 0, List.of())));
        model.update(Command.MOVE_DOWN, 10, 60, 16);
        model.update(Command.MARK, 10, 60, 16);
        String frame = Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 60, 16), 60, 16));
        assertTrue(frame.contains("│ │›"), frame);
        assertTrue(frame.contains("esc clear"), frame);
    }

    @Test
    void logCopiesGroupsErrorsAndWarnsAboutTruncationAndLargeCopies() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        String big = "x".repeat(100_001);
        model.onJobLog(
                load.requestId(),
                LogText.clean(new JobLog(
                        List.of(
                                "##[group]outer",
                                "before",
                                "##[group]inner",
                                "inside",
                                "##[endgroup]",
                                "after",
                                "##[endgroup]",
                                "outside",
                                "##[error]broken",
                                big),
                        12,
                        List.of())));
        model.update(Command.HOME, 10, 80, 24);
        Effect.Copy group = assertInstanceOf(Effect.Copy.class, model.update(Command.COPILOT, 10, 80, 24));
        assertEquals("▸ outer\nbefore\n▸ inner\ninside\nafter", group.text());
        Effect.Copy error = assertInstanceOf(Effect.Copy.class, model.update(Command.EDIT_TITLE, 10, 80, 24));
        assertEquals("after\noutside\n✗ broken\n" + big, error.text());
        Effect.Copy all = assertInstanceOf(Effect.Copy.class, model.update(Command.WORKTREES, 10, 80, 24));
        assertTrue(all.what().contains("12 lines omitted"));
        assertEquals("the whole log (12 lines omitted)", all.what(), "how it is copied is not known yet");
        model.onCopied(AppState.OpenRepo.Note.info("Copied " + all.what()));
        assertTrue(screen(model).contains("12 lines omitted"));
    }

    @Test
    void copyingAGroupStopsAtTheNextSiblingGroup() {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJobLog(
                load.requestId(),
                LogText.clean(new JobLog(
                        List.of("##[group]first", "one", "##[endgroup]", "##[group]second", "two", "##[endgroup]"),
                        0,
                        List.of())));
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPILOT, 10, 80, 24));
        assertEquals("▸ first\none", copy.text());
        model.onCopied(AppState.OpenRepo.Note.info("Copied group"));
        model.update(Command.MOVE_DOWN);
        assertTrue(runPopup(model).log().orElseThrow().note().isEmpty());
    }

    /** The log of the job under the cursor, read as {@code log} at 80×24. */
    private static AppModel onLog(JobLog log) {
        AppModel model = onRun();
        Effect.LoadJobLog load = assertInstanceOf(Effect.LoadJobLog.class, press(model, Command.OPEN));
        model.onJobLog(load.requestId(), LogText.clean(log));
        return model;
    }

    private static Effect press(AppModel model, Command command) {
        return model.update(command, 10, 80, 24);
    }

    private static String copied(AppModel model, Command command) {
        return assertInstanceOf(Effect.Copy.class, press(model, command)).text();
    }

    private static LogView shownLog(AppModel model) {
        return runPopup(model).log().orElseThrow();
    }

    private static List<String> numbered(int count) {
        return IntStream.range(0, count).mapToObj(index -> "line " + index).toList();
    }

    @Test
    void copyingAGroupOutsideOneSaysThereIsNone() {
        AppModel model = onLog(new JobLog(List.of("outside", "##[group]one", "in", "##[endgroup]"), 0, List.of()));

        assertEquals(Effect.NONE, press(model, Command.COPILOT));

        assertEquals(
                "No group at this line", shownLog(model).note().orElseThrow().text());
        assertTrue(screen(model).contains("No group at this line"), screen(model));
    }

    @Test
    void copyingTheFirstErrorOfALogWithoutOneSaysThereIsNone() {
        AppModel model = onLog(new JobLog(numbered(3), 0, List.of()));

        assertEquals(Effect.NONE, press(model, Command.EDIT_TITLE));

        assertEquals(
                "No error in this log", shownLog(model).note().orElseThrow().text());
    }

    @Test
    void aGroupLeftOpenEndsAtTheNextOne() {
        AppModel model = onLog(new JobLog(
                List.of("##[group]one", "1", "##[group]two", "2", "##[group]three", "3", "##[endgroup]", "after"),
                0,
                List.of()));

        assertEquals("▸ one\n1", copied(model, Command.COPILOT));
        press(model, Command.MARK);
        press(model, Command.MOVE_DOWN);
        press(model, Command.MOVE_DOWN);
        assertEquals("▸ two\n2", copied(model, Command.COPILOT));
        press(model, Command.END);
        assertEquals(Effect.NONE, press(model, Command.COPILOT), "the last group is closed before the last line");
    }

    @Test
    void aGroupLeftOpenEndsWithItsStep() {
        // The first group is never closed, and the step below starts with a line outside any group
        List<String> open = new ArrayList<>(log().lines());
        open.subList(2, 5).clear();
        JobLog log = new JobLog(open, 0, log().steps());
        List<LogText.Line> lines = LogText.parse(log);
        int with = lines.indexOf(new LogText.Line("with:", LogText.Kind.TEXT, 1));
        int plain = lines.indexOf(new LogText.Line("[INFO] Building module 1", LogText.Kind.TEXT, 0));
        assertTrue(with >= 0 && plain > with + 1, lines.toString());
        assertTrue(lines.get(plain - 1).text().startsWith("━━"), lines.toString());

        AppModel model = onLog(log);
        press(model, Command.HOME);
        press(model, Command.MARK);
        IntStream.range(0, with).forEach(_ -> press(model, Command.MOVE_DOWN));
        assertEquals("▸ Run actions/checkout@v4\nwith:", copied(model, Command.COPILOT));
        IntStream.range(with, plain).forEach(_ -> press(model, Command.MOVE_DOWN));
        assertEquals(Effect.NONE, press(model, Command.COPILOT), "the group of the step above does not reach here");
    }

    private static String lineAtCursor(AppModel model) {
        LogView log = shownLog(model);
        return log.lines()
                .orElseThrow()
                .get(log.selection().orElseThrow().cursor())
                .text();
    }

    /** Whether the line under the selection's cursor has its first row on screen. */
    private static void assertCursorShown(AppModel model) {
        LogView log = shownLog(model);
        int row = log.layout(AppView.readerTextWidth(80))
                .lineStarts()
                .get(log.selection().orElseThrow().cursor());
        assertTrue(row >= log.scroll() && row < log.scroll() + AppView.readerRows(24), row + " from " + log.scroll());
    }

    @Test
    void pageHomeAndEndExtendTheSelection() {
        AppModel model = onLog(new JobLog(numbered(100), 0, List.of()));
        int page = AppView.readerRows(24) - 1;
        press(model, Command.MARK);

        press(model, Command.PAGE_DOWN);
        assertEquals(new LineSelection(0, page), shownLog(model).selection().orElseThrow());
        assertEquals(page, shownLog(model).scroll());
        assertCursorShown(model);
        assertEquals(String.join("\n", numbered(page + 1)), copied(model, Command.COPY_SHA));

        press(model, Command.MOVE_DOWN);
        assertEquals(page, shownLog(model).scroll(), "the next arrow does not jump the view back");

        press(model, Command.END);
        assertEquals(String.join("\n", numbered(100)), copied(model, Command.COPY_SHA));
        assertCursorShown(model);

        press(model, Command.PAGE_UP);
        assertEquals(99 - page, shownLog(model).selection().orElseThrow().cursor());
        assertCursorShown(model);

        press(model, Command.HOME);
        assertEquals("line 0", copied(model, Command.COPY_SHA));
        assertEquals(0, shownLog(model).scroll());
    }

    @Test
    void pageDownPassesALineLongerThanThePage() {
        AppModel model = onLog(new JobLog(List.of("wide ".repeat(1000), "next", "last"), 0, List.of()));
        press(model, Command.MARK);

        press(model, Command.PAGE_DOWN);

        assertEquals("next", lineAtCursor(model));
        assertCursorShown(model);
    }

    @Test
    void theStepKeysExtendTheSelection() {
        AppModel model = onLog(log());
        press(model, Command.HOME);
        press(model, Command.MARK);

        press(model, Command.UNFOLD);
        assertTrue(lineAtCursor(model).startsWith("━━"), lineAtCursor(model));
        assertTrue(shownLog(model).selection().orElseThrow().cursor() > 0);
        assertCursorShown(model);

        press(model, Command.FOLD);
        assertEquals(0, shownLog(model).selection().orElseThrow().cursor());
        assertCursorShown(model);
    }

    @Test
    void theKeysShownFollowTheSelection() {
        AppModel model = onLog(new JobLog(numbered(3), 0, List.of()));
        AppView view = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
        String wide = Frames.toPlainText(Frames.render(view.render(model.state(), 140, 24), 140, 24));
        assertTrue(wide.contains("o browser · / find · esc back"), wide);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("↑↓", "scroll")));

        press(model, Command.MARK);

        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("/", "find")));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("↑↓", "select")));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("↑↓", "scroll")));
    }

    // Frames

    @Test
    void actions80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-80x24.txt", onActions(), 80, 24);
    }

    @Test
    void actionsRun80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-run-80x24.txt", onRunScreen(), 80, 24);
    }

    @Test
    void actionsRerun80x24() throws IOException {
        AppModel model = onRun();
        model.update(Command.REPLY);
        ScreensGoldenTest.assertGolden("actions-rerun-80x24.txt", model, 80, 24);
    }

    @Test
    void actionsRerunConfirm80x24() throws IOException {
        AppModel model = onRun();
        model.update(Command.REPLY);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("actions-rerun-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void actionsRunSteps80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-run-steps-80x24.txt", onRun(), 80, 24);
    }

    @Test
    void actionsLog80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-log-80x24.txt", onLog(), 80, 24);
    }

    @Test
    void actionsLogSteps80x24() throws IOException {
        AppModel model = onLog();
        model.update(Command.HOME, 10, 80, 24);
        ScreensGoldenTest.assertGolden("actions-log-steps-80x24.txt", model, 80, 24);
    }

    @Test
    void actionsLogOfARunningJob80x24() throws IOException {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN, 10, 80, 24));
        model.onJob(read.requestId(), runningJob(jobs().get(1)));
        ScreensGoldenTest.assertGolden("actions-log-running-80x24.txt", model, 80, 24);
    }

    /** The workflow popup with three workflows, the filter typed with {@code /}. */
    static AppModel onWorkflowFilter(String text) {
        AppModel model = onActions();
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(
                load.requestId(),
                List.of(
                        new Workflow(7, "CI", ".github/workflows/ci.yml", "active", ""),
                        new Workflow(8, "Docs", ".github/workflows/docs.yml", "active", ""),
                        new Workflow(9, "Nightly", ".github/workflows/nightly.yml", "disabled_inactivity", "")));
        model.update(Command.START_FILTER);
        type(model, text);
        return model;
    }

    @Test
    void slashFiltersTheWorkflowsByNameOrFileIgnoringCase() {
        AppModel model = onWorkflowFilter("NIGHT");
        assertEquals(List.of(9L), workflowIds(model));

        model = onWorkflowFilter("docs.yml");
        assertEquals(List.of(8L), workflowIds(model));
    }

    @Test
    void whileTypedTheLettersOfTheWorkflowAreTheFilter() {
        // o opens the workflow in the browser and t runs it, unless they are typed
        AppModel model = onWorkflowFilter("ot");

        assertEquals("ot", workflowFilter(model));
        assertTrue(popup(model).isPresent(), "the popup stays open while typed");
    }

    @Test
    void theMovementKeysGoThroughTheFilteredListAndEnterShowsItsRuns() {
        AppModel model = onWorkflowFilter("ci");
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);

        Effect.LoadRuns narrowed = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.OPEN));

        assertEquals(Optional.of(7L), narrowed.workflowId(), "the only workflow kept is CI, the cursor stops on it");
    }

    @Test
    void aFilterThatKeepsNothingSaysSoAndEnterDoesNothing() throws IOException {
        AppModel model = onWorkflowFilter("zzz");

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).isPresent());
        ScreensGoldenTest.assertGolden("actions-workflows-nomatch-80x24.txt", model, 80, 24);
    }

    @Test
    void escClearsTheFilterBeforeClosingTheWorkflowPopup() {
        AppModel model = onWorkflowFilter("ci");
        model.update(Command.CLOSE_OVERLAY);

        assertTrue(popup(model).isPresent(), "the first Esc clears the filter and keeps the popup");
        assertEquals("", workflowFilter(model));
        assertEquals(3, workflowIds(model).size());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty(), "the second closes it");
    }

    @Test
    void aFilteredWorkflowsPopup80x24() throws IOException {
        AppModel model = onWorkflowFilter("do");
        ScreensGoldenTest.assertGolden("actions-workflows-filtered-80x24.txt", model, 80, 24);
    }

    private static List<Long> workflowIds(AppModel model) {
        return ((RepoPopup.Workflows) popup(model).orElseThrow())
                .shown().stream().map(Workflow::id).toList();
    }

    private static String workflowFilter(AppModel model) {
        return ((RepoPopup.Workflows) popup(model).orElseThrow()).filter();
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
    void aRequiredCheckStillExpectedShowsGitHubsWordsInTheChecksPopup() throws IOException {
        AppModel model = PullFixtures.openPull(PullFixtures.withChecks(
                PullFixtures.detail(PullFixtures.clean()),
                List.of(
                        Check.expected("CI Sanity Check"),
                        new Check(
                                "unit",
                                Check.Outcome.PASSING,
                                "success",
                                "",
                                Optional.empty(),
                                Optional.empty(),
                                Optional.of(Duration.ofSeconds(12)))),
                Optional.empty()));
        model.update(Command.CHECKS);
        ScreensGoldenTest.assertGolden("pull-checks-expected-80x24.txt", model, 80, 24);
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

    // Search and sort

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static List<Long> shownIds(AppModel model) {
        return model.state().open().work().actions().rows().stream()
                .map(WorkflowRun::id)
                .toList();
    }

    @Test
    void slashFiltersTheRunsWithQualifiers() {
        AppModel model = onActions();
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        type(model, "is:failing");
        assertEquals(List.of(103L), shownIds(model));

        model.update(Command.CLOSE_OVERLAY);
        type(model, "");
        assertEquals(3, shownIds(model).size(), "Esc clears the keyword");

        model.update(Command.START_FILTER);
        type(model, "workflow:ci -parser");
        assertEquals(List.of(101L), shownIds(model));
        model.update(Command.OPEN);
        assertFalse(model.state().filtering(), "Enter ends typing and keeps the keyword");
        assertEquals(List.of(101L), shownIds(model));
    }

    @Test
    void tabCompletesARunQualifier() {
        AppModel model = onActions();
        model.update(Command.START_FILTER);
        type(model, "wor");
        model.update(Command.COMPLETE);
        assertEquals("workflow:", model.state().open().work().actions().filter().keyword());
    }

    @Test
    void escClearsTheKeywordBeforeTheWorkflow() {
        AppModel model = onActions();
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(load.requestId(), List.of(new Workflow(7, "CI", "ci.yml", "active", "")));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.update(Command.START_FILTER);
        type(model, "parser");

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().open().work().actions().workflow().isPresent());
        assertInstanceOf(Effect.LoadRuns.class, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().open().work().actions().workflow().isEmpty());
    }

    @Test
    void sOrdersTheRunsAndTheCursorStaysOnItsRun() {
        AppModel model = onActions();
        model.update(Command.MOVE_DOWN);
        model.update(Command.SORT);
        AppState.SortMenu menu = model.state().sortMenu().orElseThrow();
        assertEquals(RunSort.NEWEST.label(), menu.options().getFirst());

        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);

        assertEquals(RunSort.OLDEST, model.state().open().work().actions().sort());
        assertEquals(List.of(101L, 102L, 103L), shownIds(model));
        assertEquals(
                102L,
                model.state().open().work().actions().selected().orElseThrow().id());
    }

    @Test
    void failingFirstPutsTheRunsThatNeedAttentionOnTop() {
        AppModel model = onActions();
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(RunSort.OUTCOME, model.state().open().work().actions().sort());
        assertEquals(List.of(103L, 102L, 101L), shownIds(model));
    }

    // Running a workflow

    static WorkflowDispatch release() {
        return new WorkflowDispatch(
                new Workflow(7, "CI", ".github/workflows/ci.yml", "active", ""),
                List.of(
                        new WorkflowDispatch.Input(
                                "version", "The version to release", WorkflowDispatch.Type.STRING, true, "", List.of()),
                        new WorkflowDispatch.Input(
                                "level",
                                "",
                                WorkflowDispatch.Type.CHOICE,
                                false,
                                "minor",
                                List.of("patch", "minor", "major")),
                        new WorkflowDispatch.Input(
                                "dry-run",
                                "",
                                WorkflowDispatch.Type.BOOLEAN,
                                false,
                                "true",
                                List.of("true", "false"))));
    }

    static AppModel onDispatchForm() {
        AppModel model = onActions();
        Effect.LoadDispatch load = assertInstanceOf(Effect.LoadDispatch.class, model.update(Command.DRAFT));
        assertEquals(7, load.workflowId(), "the workflow of the run under the cursor");
        model.onDispatchForm(load.requestId(), Optional.of(release()));
        return model;
    }

    private static RepoPopup.Dispatch dispatch(AppModel model) {
        return assertInstanceOf(RepoPopup.Dispatch.class, popup(model).orElseThrow());
    }

    @Test
    void tOpensTheFormOnTheDefaultBranchWithTheDefaults() {
        AppModel model = onDispatchForm();
        RepoPopup.Dispatch dispatch = dispatch(model);
        assertTrue(model.state().editingText(), "the keys are text in the form");
        assertEquals("main", dispatch.ref());
        assertEquals(Map.of("version", "", "level", "minor", "dry-run", "true"), dispatch.inputs());
    }

    @Test
    void aRequiredInputKeepsTheRunFromBeingProposed() {
        AppModel model = onDispatchForm();
        model.update(Command.SAVE);
        RepoPopup.Dispatch dispatch = dispatch(model);
        assertFalse(dispatch.proposed());
        assertEquals(1, dispatch.focus(), "the focus goes to the field to fix");
        assertEquals(Optional.of("version is required"), dispatch.note());
    }

    @Test
    void theFormIsFilledThenConfirmedThenSent() {
        AppModel model = onDispatchForm();
        model.update(Command.NEXT_TAB);
        type(model, "1.2.3");
        model.update(Command.NEXT_TAB);
        model.update(Command.UNFOLD);
        model.update(Command.NEXT_TAB);
        type(model, " ");
        model.update(Command.SAVE);
        assertTrue(dispatch(model).proposed());
        assertFalse(model.state().editingText(), "the confirmation takes Enter and Esc");

        Effect.Dispatch sent = assertInstanceOf(Effect.Dispatch.class, model.update(Command.OPEN));

        assertEquals("main", sent.ref());
        assertEquals(7, sent.workflowId());
        assertEquals(Map.of("version", "1.2.3", "level", "major", "dry-run", "false"), sent.inputs());

        Effect.LoadRuns reload = assertInstanceOf(Effect.LoadRuns.class, model.onDispatched(sent.requestId()));
        assertTrue(reload.delay().isPositive(), "GitHub starts the run a moment later");
        assertTrue(popup(model).isEmpty());
        assertTrue(model.state().open().work().actions().notice().orElseThrow().startsWith("Started CI on main"));
    }

    @Test
    void escOnTheConfirmationGoesBackToTheForm() {
        AppModel model = onDispatchForm();
        model.update(Command.NEXT_TAB);
        type(model, "1.0");
        model.update(Command.SAVE);
        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.Dispatch dispatch = dispatch(model);
        assertFalse(dispatch.proposed());
        assertEquals("1.0", dispatch.inputs().get("version"));
    }

    @Test
    void aRefusedRunBringsTheFormBackWithGitHubsReason() {
        AppModel model = onDispatchForm();
        model.update(Command.NEXT_TAB);
        type(model, "1.0");
        model.update(Command.SAVE);
        Effect.Dispatch sent = assertInstanceOf(Effect.Dispatch.class, model.update(Command.OPEN));

        model.onDispatchRefused(sent.requestId(), "Workflow does not have 'workflow_dispatch' trigger");

        RepoPopup.Dispatch dispatch = dispatch(model);
        assertTrue(dispatch.writing());
        assertEquals("1.0", dispatch.inputs().get("version"));
        assertTrue(dispatch.note().orElseThrow().startsWith("Not started"));
    }

    @Test
    void aWorkflowWithoutTheTriggerSaysSo() {
        AppModel model = onActions();
        Effect.LoadDispatch load = assertInstanceOf(Effect.LoadDispatch.class, model.update(Command.DRAFT));
        model.onDispatchForm(load.requestId(), Optional.empty());
        RepoPopup.Dispatch dispatch = dispatch(model);
        assertFalse(dispatch.writing());
        assertTrue(dispatch.failure().orElseThrow().contains("no workflow_dispatch trigger"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
    }

    @Test
    void tInTheWorkflowPopupRunsTheWorkflowUnderTheCursor() {
        AppModel model = onActions();
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(
                load.requestId(),
                List.of(
                        new Workflow(7, "CI", "ci.yml", "active", ""),
                        new Workflow(9, "Release", "release.yml", "active", "")));
        model.update(Command.END);

        Effect.LoadDispatch form = assertInstanceOf(Effect.LoadDispatch.class, model.update(Command.DRAFT));

        assertEquals(9, form.workflowId());
    }

    @Test
    void aWorkflowStartedOutsideTheNarrowedOneNarrowsTheTabToItSoItsRunShows() {
        AppModel model = onActions();
        Workflow ci = new Workflow(7, "CI", "ci.yml", "active", "");
        Workflow release = new Workflow(9, "Release", "release.yml", "active", "");
        Effect.LoadWorkflows load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(load.requestId(), List.of(ci, release));
        model.update(Command.MOVE_DOWN);
        Effect.LoadRuns narrowed = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.OPEN));
        assertEquals(Optional.of(7L), narrowed.workflowId());
        model.onRuns(narrowed.requestId(), List.of(runs().getFirst()));

        load = assertInstanceOf(Effect.LoadWorkflows.class, model.update(Command.RESET));
        model.onWorkflows(load.requestId(), List.of(ci, release));
        model.update(Command.END);
        Effect.LoadDispatch form = assertInstanceOf(Effect.LoadDispatch.class, model.update(Command.DRAFT));
        model.onDispatchForm(form.requestId(), Optional.of(new WorkflowDispatch(release, List.of())));
        model.update(Command.SAVE);
        Effect.Dispatch sent = assertInstanceOf(Effect.Dispatch.class, model.update(Command.OPEN));

        Effect.LoadRuns reload = assertInstanceOf(Effect.LoadRuns.class, model.onDispatched(sent.requestId()));

        assertEquals(Optional.of(9L), reload.workflowId(), "the runs of the workflow just started");
        assertTrue(reload.delay().isPositive());
        ActionsTab actions = model.state().open().work().actions();
        assertEquals(Optional.of(release), actions.workflow());
        assertTrue(actions.notice().orElseThrow().startsWith("Started Release on main"));
        model.onRuns(reload.requestId(), List.of(runs().getFirst()));
        assertEquals(1, model.state().open().work().actions().rows().size());
    }

    @Test
    void actionsFiltered80x24() throws IOException {
        AppModel model = onActions();
        model.update(Command.START_FILTER);
        type(model, "workflow:ci");
        ScreensGoldenTest.assertGolden("actions-filter-80x24.txt", model, 80, 24);
    }

    @Test
    void dispatchForm80x24() throws IOException {
        AppModel model = onDispatchForm();
        model.update(Command.NEXT_TAB);
        type(model, "1.2.3");
        model.update(Command.NEXT_TAB);
        ScreensGoldenTest.assertGolden("actions-dispatch-80x24.txt", model, 80, 24);
    }

    @Test
    void dispatchConfirmation80x24() throws IOException {
        AppModel model = onDispatchForm();
        model.update(Command.NEXT_TAB);
        type(model, "1.2.3");
        model.update(Command.SAVE);
        ScreensGoldenTest.assertGolden("actions-dispatch-confirm-80x24.txt", model, 80, 24);
    }

    @Test
    void aFailedReadLeavesTheLastStepAndTheKeysInView() {
        AppModel model = onRunningLog();
        Effect.ReadJob read = assertInstanceOf(Effect.ReadJob.class, model.update(Command.OPEN));
        RunJob job = runningJob(jobs().get(1));
        List<RunJob.Step> steps = IntStream.rangeClosed(1, 40)
                .mapToObj(number -> new RunJob.Step(
                        number,
                        "Step " + number + ".",
                        number < 40 ? Check.Outcome.PASSING : Check.Outcome.PENDING,
                        "in progress",
                        job.startedAt(),
                        Instant.EPOCH))
                .toList();
        model.onJob(
                read.requestId(),
                new RunJob(
                        job.id(),
                        job.name(),
                        job.outcome(),
                        job.state(),
                        job.startedAt(),
                        job.completedAt(),
                        job.url(),
                        steps));
        model.onJobLogFailure(read.requestId(), "rate limit exceeded");

        String frame = Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
        assertTrue(frame.contains("Step 40."), frame);
        assertTrue(frame.contains("rate limit exceeded"), frame);
        assertTrue(frame.contains("end follow"), frame);
        assertTrue(frame.contains("–40 of 40"), frame);
    }

    @Test
    void theLogOnScreenIsLaidOutOnce() {
        List<LogText.Line> lines = LogText.clean(log()).lines();
        assertSame(lines, List.copyOf(lines), "LogView keeps this very list, which the layout is remembered by");
    }
}
