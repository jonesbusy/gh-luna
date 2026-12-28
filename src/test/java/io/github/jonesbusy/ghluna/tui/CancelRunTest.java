package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** x cancels a queued or running run, from the actions tab or from the popup of the run, after a confirmation. */
class CancelRunTest {

    private static final KeyMap.Hint CANCEL = new KeyMap.Hint("x", "cancel");

    private static final WorkflowRun RUNNING =
            ActionsTest.run(102, "Docs", "Publish the docs", Check.Outcome.PENDING, "in progress", 12);

    private static final WorkflowRun CANCELLED =
            ActionsTest.run(102, "Docs", "Publish the docs", Check.Outcome.FAILING, "cancelled", 12);

    /** The actions tab, the cursor on the run that runs. */
    static AppModel onRunningRun() {
        AppModel model = ActionsTest.onActions();
        model.update(Command.MOVE_DOWN);
        assertEquals(102, actions(model).selected().orElseThrow().id());
        return model;
    }

    /** The popup of the run that runs, its job read. */
    static AppModel inRunningRun() {
        AppModel model = onRunningRun();
        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        Effect.LoadJobs jobs =
                assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst());
        model.onJobs(jobs.requestId(), List.of(job(Check.Outcome.PENDING, "in progress")));
        model.onArtifacts(jobs.requestId(), List.of());
        return model;
    }

    private static RunJob job(Check.Outcome outcome, String state) {
        Instant start = TestClock.NOW.minusSeconds(600);
        return new RunJob(
                9,
                "publish",
                outcome,
                state,
                start,
                start,
                "https://github.com/octocat/gh-luna/actions/runs/102/job/9",
                List.of());
    }

    /** {@code run} in another attempt, with that attempt's state. */
    private static WorkflowRun attempt(WorkflowRun run, int attempt, Check.Outcome outcome, String state) {
        return new WorkflowRun(
                run.id(),
                run.workflowId(),
                run.workflow(),
                run.title(),
                run.number(),
                attempt,
                run.branch(),
                run.event(),
                run.actor(),
                outcome,
                state,
                run.startedAt(),
                run.updatedAt(),
                run.url(),
                run.headRepo(),
                run.sha(),
                run.path(),
                WorkflowRun.Origin.FORK);
    }

    /** The popup of the running run, cancelled from it and accepted: the reads that follow. */
    private static Effect.Batch cancelledFromThePopup(AppModel model) {
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        return assertInstanceOf(Effect.Batch.class, model.onRunCancelled(effect.requestId(), "Cancelling Docs #102"));
    }

    private static RepoPopup.Run runPopup(AppModel model) {
        return assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
    }

    private static ActionsTab actions(AppModel model) {
        return model.state().open().work().actions();
    }

    private static Optional<RepoPopup> popup(AppModel model) {
        return model.state().open().work().popup();
    }

    private static WorkflowRun listed(AppModel model, long id) {
        return actions(model).allRows().stream()
                .filter(run -> run.id() == id)
                .findFirst()
                .orElseThrow();
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(
                Frames.render(new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void xOnARunningRunAsksFirstNamingTheRunAndEnterCancelsIt() {
        AppModel model = onRunningRun();
        assertTrue(
                AppView.hintsFor(model.state()).contains(CANCEL),
                AppView.hintsFor(model.state()).toString());

        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        RepoPopup.CancelRun cancel =
                assertInstanceOf(RepoPopup.CancelRun.class, popup(model).orElseThrow());
        assertEquals(Optional.empty(), cancel.back());
        String confirm = screen(model);
        assertTrue(confirm.contains("Cancel the run Docs #102 \u201cPublish the docs\u201d on main in"), confirm);
        assertTrue(confirm.contains("octocat/gh-luna?"), confirm);
        assertEquals(
                List.of(
                        new KeyMap.Hint("enter", "confirm"),
                        new KeyMap.Hint("esc", "keep running"),
                        new KeyMap.Hint("q", "quit")),
                AppView.hintsFor(model.state()),
                "Esc leaves the run alone: a plain \"cancel\" would read as Enter's");

        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        assertEquals(102, effect.run().id());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a second Enter does not cancel it twice");
        assertTrue(screen(model).contains("Asking GitHub to cancel the run"), screen(model));
    }

    @Test
    void aCancelledRunShowsAsCancellingUntilGitHubSaysItFinished() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));

        Effect.LoadRuns later = assertInstanceOf(
                Effect.LoadRuns.class, model.onRunCancelled(effect.requestId(), "Cancelling Docs #102"));
        // GitHub answers 202 and stops the jobs a moment later: read at once, the run still runs
        assertEquals(AppModel.DISPATCH_DELAY, later.delay());
        assertEquals(Optional.empty(), popup(model));
        assertEquals(Optional.of("Cancelling Docs #102"), actions(model).notice());
        assertTrue(listed(model, 102).cancelling());
        assertFalse(AppView.hintsFor(model.state()).contains(CANCEL), "a run already cancelled is not offered");
        assertTrue(screen(model).contains("cancelling"), screen(model));

        // Still listed as running: it stays cancelling, and is read again
        Effect.LoadRuns again =
                assertInstanceOf(Effect.LoadRuns.class, model.onRuns(later.requestId(), List.of(RUNNING)));
        assertEquals(AppModel.FOLLOW_INTERVAL, again.delay());
        assertTrue(listed(model, 102).cancelling());

        // Finished: GitHub's state, and no more reads
        assertEquals(Effect.NONE, model.onRuns(again.requestId(), List.of(CANCELLED)));
        assertEquals(CANCELLED, listed(model, 102));
        assertFalse(actions(model).loading());
    }

    @Test
    void theRunsAreNotReadAgainOnceTheTabIsLeft() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        Effect.LoadRuns later =
                assertInstanceOf(Effect.LoadRuns.class, model.onRunCancelled(effect.requestId(), "Cancelling"));

        model.update(Command.TAB_OVERVIEW);

        assertEquals(Effect.NONE, model.onRuns(later.requestId(), List.of(RUNNING)));
    }

    @Test
    void aFinishedRunIsNotOfferedAndXSaysWhy() {
        AppModel model = ActionsTest.onActions();
        assertEquals(103, actions(model).selected().orElseThrow().id());
        assertFalse(AppView.hintsFor(model.state()).contains(CANCEL));

        assertEquals(Effect.NONE, model.update(Command.CLOSE));

        assertEquals(Optional.empty(), popup(model));
        assertEquals(
                Optional.of("CI #103 has finished (failure): only a queued or running run can be cancelled"),
                actions(model).notice());
    }

    @Test
    void aRefusalKeepsTheConfirmationWithGitHubsReasonUntilEsc() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));

        model.onRunCancelRefused(effect.requestId(), "Cannot cancel a workflow run that is completed.");

        RepoPopup.CancelRun cancel =
                assertInstanceOf(RepoPopup.CancelRun.class, popup(model).orElseThrow());
        assertEquals(Optional.of("Not cancelled: Cannot cancel a workflow run that is completed."), cancel.failure());
        assertTrue(screen(model).contains("Not cancelled: Cannot cancel a workflow run"), screen(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter does not retry a refused cancel");
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "close")));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.empty(), popup(model));
        assertEquals(RUNNING, listed(model, 102), "a refused cancel leaves the run as it was");
    }

    @Test
    void anAnswerForACancelNoLongerShownIsDropped() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));

        assertEquals(Effect.NONE, model.onRunCancelled(effect.requestId() + 1, "Cancelling"));
        model.onRunCancelRefused(effect.requestId() + 1, "Forbidden");

        RepoPopup.CancelRun cancel =
                assertInstanceOf(RepoPopup.CancelRun.class, popup(model).orElseThrow());
        assertTrue(cancel.running().isPresent());
    }

    @Test
    void xInTheRunPopupCancelsItsRunAndEscGoesBackToIt() {
        AppModel model = inRunningRun();
        assertTrue(
                AppView.hintsFor(model.state()).contains(CANCEL),
                AppView.hintsFor(model.state()).toString());

        model.update(Command.CLOSE);
        RepoPopup.CancelRun cancel =
                assertInstanceOf(RepoPopup.CancelRun.class, popup(model).orElseThrow());
        assertTrue(cancel.back().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                102,
                assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow())
                        .run()
                        .id());

        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        Effect.Batch reads =
                assertInstanceOf(Effect.Batch.class, model.onRunCancelled(effect.requestId(), "Cancelling Docs #102"));

        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertTrue(run.run().cancelling());
        assertTrue(listed(model, 102).cancelling());
        assertFalse(AppView.hintsFor(model.state()).contains(CANCEL));
        assertInstanceOf(Effect.LoadRuns.class, reads.effects().getFirst());
        Effect.Batch follow =
                assertInstanceOf(Effect.Batch.class, reads.effects().get(1));
        Effect.LoadJobs jobs =
                assertInstanceOf(Effect.LoadJobs.class, follow.effects().getFirst());
        Effect.LoadRun read =
                assertInstanceOf(Effect.LoadRun.class, follow.effects().get(1));
        assertEquals(AppModel.DISPATCH_DELAY, jobs.delay());
        assertEquals(AppModel.DISPATCH_DELAY, read.delay());
        assertEquals(run.requestId(), read.requestId());

        // Still running: the popup keeps saying cancelling, and reads it again later
        Effect.Batch again = assertInstanceOf(Effect.Batch.class, model.onRun(read.requestId(), RUNNING));
        Effect.LoadRun next =
                assertInstanceOf(Effect.LoadRun.class, again.effects().get(1));
        assertEquals(AppModel.FOLLOW_INTERVAL, next.delay());
        assertTrue(assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow())
                .run()
                .cancelling());

        // Finished: its jobs once more, as the ones read beside it may be older
        Effect.LoadJobs last = assertInstanceOf(Effect.LoadJobs.class, model.onRun(next.requestId(), CANCELLED));
        assertEquals(Duration.ZERO, last.delay());
        assertEquals(
                CANCELLED,
                assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow())
                        .run());
        assertEquals(CANCELLED, listed(model, 102));
        model.onJobs(last.requestId(), List.of(job(Check.Outcome.FAILING, "cancelled")));
        assertEquals(
                "cancelled",
                assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow())
                        .selected()
                        .orElseThrow()
                        .state());
    }

    @Test
    void xInTheRunPopupOfAFinishedRunSaysWhy() {
        AppModel model = ActionsTest.onRunScreen();

        assertFalse(AppView.hintsFor(model.state()).contains(CANCEL));
        model.update(Command.CLOSE);

        RepoPopup.Run run = assertInstanceOf(RepoPopup.Run.class, popup(model).orElseThrow());
        assertEquals(
                Optional.of("CI #103 has finished (failure): only a queued or running run can be cancelled"),
                run.failure());
    }

    @Test
    void escFromTheTabGoesBackOneStepAtATime() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        assertEquals(KeyMap.CANCEL_RUN_HINTS, AppView.hintsFor(model.state()));
        assertTrue(screen(model).contains("esc  keep running"), screen(model));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Optional.empty(), popup(model));
        assertEquals(Section.ACTIONS, model.state().open().work().section());
    }

    @Test
    void whatIsReadWhileTheCancelIsAskedReachesTheRunBehindIt() {
        AppModel model = onRunningRun();
        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        long id = assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst())
                .requestId();
        // x before the jobs are read
        model.update(Command.CLOSE);
        assertInstanceOf(RepoPopup.CancelRun.class, popup(model).orElseThrow());

        model.onJobs(id, List.of(job(Check.Outcome.PENDING, "in progress")));
        model.onArtifactsFailure(id, "Server Error");
        model.update(Command.CLOSE_OVERLAY);

        RepoPopup.Run run = runPopup(model);
        assertEquals(Optional.of(List.of(job(Check.Outcome.PENDING, "in progress"))), run.jobs());
        assertEquals(Optional.of("Server Error"), run.artifacts().failure());
        assertFalse(screen(model).contains("Asking GitHub"), screen(model));
    }

    @Test
    void aFailedReadWhileTheCancelIsAskedReachesTheRunBehindIt() {
        AppModel model = onRunningRun();
        Effect.Batch reads = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        long id = assertInstanceOf(Effect.LoadJobs.class, reads.effects().getFirst())
                .requestId();
        model.update(Command.CLOSE);

        model.onJobsFailure(id, "Server Error");
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Optional.of("Server Error"), runPopup(model).failure());
    }

    @Test
    void theJobsAreReadAgainWhenTheRunsSayFirstThatTheRunFinished() {
        AppModel model = inRunningRun();
        Effect.Batch reads = cancelledFromThePopup(model);
        Effect.LoadRuns runs =
                assertInstanceOf(Effect.LoadRuns.class, reads.effects().getFirst());
        Effect.Batch follow =
                assertInstanceOf(Effect.Batch.class, reads.effects().get(1));
        Effect.LoadJobs jobs =
                assertInstanceOf(Effect.LoadJobs.class, follow.effects().getFirst());
        Effect.LoadRun read =
                assertInstanceOf(Effect.LoadRun.class, follow.effects().get(1));

        // The runs answer first, with the run finished: the popup shows it, and its jobs are read once more
        Effect.LoadJobs last =
                assertInstanceOf(Effect.LoadJobs.class, model.onRuns(runs.requestId(), List.of(CANCELLED)));
        assertEquals(CANCELLED, runPopup(model).run());
        assertEquals(Duration.ZERO, last.delay());
        // The jobs and the run read beside the runs come next, older: they change nothing and ask for nothing
        model.onJobs(jobs.requestId(), List.of(job(Check.Outcome.PENDING, "in progress")));
        assertEquals(Effect.NONE, model.onRun(read.requestId(), RUNNING));
        assertEquals(CANCELLED, runPopup(model).run());

        model.onJobs(last.requestId(), List.of(job(Check.Outcome.FAILING, "cancelled")));
        assertEquals("cancelled", runPopup(model).selected().orElseThrow().state());
    }

    @Test
    void cancellingStaysOnTheAttemptCancelledOnly() {
        WorkflowRun cancelling = RUNNING.asCancelling();
        WorkflowRun next = attempt(RUNNING, 2, Check.Outcome.PENDING, "queued");

        assertEquals(cancelling, RUNNING.after(cancelling), "the same attempt, still running, stays cancelling");
        assertEquals(next, next.after(cancelling), "a later attempt shows its own state");
        assertEquals(CANCELLED, CANCELLED.after(cancelling));
    }

    @Test
    void aRunReRunOnGitHubWhileCancellingShowsItsNewAttempt() {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        Effect.LoadRuns later =
                assertInstanceOf(Effect.LoadRuns.class, model.onRunCancelled(effect.requestId(), "Cancelling"));

        WorkflowRun next = attempt(RUNNING, 2, Check.Outcome.PENDING, "in progress");
        assertEquals(Effect.NONE, model.onRuns(later.requestId(), List.of(next)));

        assertEquals(next, listed(model, 102));
        assertTrue(AppView.hintsFor(model.state()).contains(CANCEL), "the new attempt can be cancelled");
    }

    @Test
    void aRunCancelledThenReRunWithRShowsItsNewAttempt() {
        AppModel model = inRunningRun();
        Effect.Batch reads = cancelledFromThePopup(model);
        Effect.LoadRun read = assertInstanceOf(
                Effect.LoadRun.class,
                assertInstanceOf(Effect.Batch.class, reads.effects().get(1))
                        .effects()
                        .get(1));
        Effect.LoadJobs last = assertInstanceOf(Effect.LoadJobs.class, model.onRun(read.requestId(), CANCELLED));
        model.onJobs(last.requestId(), List.of(job(Check.Outcome.FAILING, "cancelled")));

        // R, All jobs, Enter, Enter: GitHub queues attempt 2
        model.update(Command.REPLY);
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.RerunRun rerun = assertInstanceOf(Effect.RerunRun.class, model.update(Command.OPEN));
        Effect.Batch again = assertInstanceOf(Effect.Batch.class, model.onRerun(rerun.requestId(), "Started"));

        assertEquals(2, runPopup(model).run().attempt());
        assertEquals("queued", runPopup(model).run().state());
        assertFalse(listed(model, 102).cancelling());

        Effect.LoadRun reread = again.effects().stream()
                .filter(Effect.LoadRun.class::isInstance)
                .map(Effect.LoadRun.class::cast)
                .findFirst()
                .orElseThrow();
        WorkflowRun running = attempt(RUNNING, 2, Check.Outcome.PENDING, "in progress");
        assertEquals(Effect.NONE, model.onRun(reread.requestId(), running));
        assertEquals(running, runPopup(model).run());
        assertEquals(running, listed(model, 102));
    }

    // Frames

    @Test
    void runningRunOnTheTab80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-running-80x24.txt", onRunningRun(), 80, 24);
    }

    @Test
    void cancelRunConfirm80x24() throws IOException {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        ScreensGoldenTest.assertGolden("actions-cancel-run-80x24.txt", model, 80, 24);
    }

    @Test
    void cancellingRun80x24() throws IOException {
        AppModel model = onRunningRun();
        model.update(Command.CLOSE);
        Effect.CancelRun effect = assertInstanceOf(Effect.CancelRun.class, model.update(Command.OPEN));
        model.onRunCancelled(effect.requestId(), "Cancelling Docs #102: GitHub stops its jobs in a few seconds");
        ScreensGoldenTest.assertGolden("actions-cancelling-80x24.txt", model, 80, 24);
    }

    @Test
    void runningRunPopup80x24() throws IOException {
        ScreensGoldenTest.assertGolden("actions-running-run-80x24.txt", inRunningRun(), 80, 24);
    }
}
