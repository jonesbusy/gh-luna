package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * A pull request from a fork whose author is new to the repository has its workflow runs held until a maintainer
 * approves them: they have no check run until then. The checks popup lists them and a proposes their approval, as a
 * held run on the actions tab does. The confirmation names the author and the fork, and warns before code runs.
 */
class RunApprovalTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final Instant AT = TestClock.NOW;

    static WorkflowRun held(long id, String workflow) {
        return new WorkflowRun(
                id,
                7,
                workflow,
                "Add stats",
                12,
                1,
                "feature",
                "pull_request",
                "newcomer",
                Check.Outcome.FAILING,
                "action required",
                AT,
                AT,
                "https://github.com/octocat/gh-luna/actions/runs/" + id,
                "newcomer/gh-luna",
                "",
                "",
                WorkflowRun.Origin.FORK);
    }

    /** As GitHub answers for Copilot cloud agent: the actor is the user who asked, the branch is not in a fork. */
    private static WorkflowRun heldInRepository(WorkflowRun.Origin origin) {
        return new WorkflowRun(
                901,
                7,
                "CI",
                "Copy the log",
                12,
                1,
                "copilot/copy-log",
                "pull_request",
                "octocat",
                Check.Outcome.FAILING,
                "action required",
                AT,
                AT,
                "https://github.com/octocat/gh-luna/actions/runs/901",
                "octocat/gh-luna",
                "",
                "",
                origin);
    }

    private static RunApproval copilotApproval() {
        return new RunApproval(
                List.of(heldInRepository(WorkflowRun.Origin.COPILOT)), Optional.of(42), Optional.of(List.of()));
    }

    static RunApproval approval(Optional<List<String>> workflowFiles) {
        return new RunApproval(List.of(held(901, "CI"), held(902, "Lint")), Optional.of(42), workflowFiles);
    }

    private static AppModel pullHeld(Optional<List<String>> workflowFiles) {
        return pullWith(approval(workflowFiles));
    }

    private static AppModel pullWith(RunApproval approval) {
        PullDetail detail = PullFixtures.detail(PullFixtures.clean());
        return PullFixtures.openPull(new PullDetail(
                detail.pull(),
                List.of(),
                List.of(),
                new PullDetail.Checks(List.of(), Optional.empty(), Optional.of(approval))));
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height));
    }

    @Test
    void theChecksTileSaysRunsAwaitApprovalInsteadOfNoChecks() {
        String frame = frame(pullHeld(Optional.of(List.of())), 80, 30);
        assertTrue(frame.contains("2 workflow runs await approval · C to approve"), frame);
        assertFalse(frame.contains("No checks reported"), frame);
    }

    @Test
    void aInTheChecksPopupProposesTheHeldRunsAndEnterApprovesThem() {
        AppModel model = pullHeld(Optional.of(List.of()));
        model.update(Command.CHECKS);
        String popup = frame(model, 80, 24);
        assertTrue(popup.contains("from newcomer/gh-luna"), popup);
        assertTrue(popup.contains("a approve runs"), popup);

        assertEquals(Effect.NONE, model.update(Command.APPROVE));
        assertEquals(Optional.of(PullOperation.APPROVE_RUNS), pull(model).proposed());
        String confirm = frame(model, 80, 24);
        assertTrue(confirm.contains("Approve 2 workflow runs (CI, Lint) of #42"), confirm);
        assertTrue(confirm.contains("Read the diff (v) first"), confirm);
        assertTrue(confirm.contains("✓ It changes nothing under .github/"), confirm);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.APPROVE_RUNS, run.operation());
        PullChange.ApproveRuns change =
                assertInstanceOf(PullChange.ApproveRuns.class, run.change().orElseThrow());
        assertEquals(
                List.of(901L, 902L),
                change.approval().runs().stream().map(WorkflowRun::id).toList());
        assertInstanceOf(
                PullPopup.Checks.class,
                model.state().detailPopup().orElseThrow(),
                "the checks stay on screen while the runs are approved");

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.APPROVE_RUNS, 42, true, "Approved 2 workflow runs on #42"));
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(Set.of(PullScreen.Part.CHECKS), reload.parts());
        assertEquals(AppModel.DISPATCH_DELAY, reload.delay(), "the runs start a moment after GitHub answers");
    }

    @Test
    void escCancelsTheApprovalAndKeepsTheChecksOpen() {
        AppModel model = pullHeld(Optional.of(List.of()));
        model.update(Command.CHECKS);
        model.update(Command.APPROVE);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(pull(model).proposed().isEmpty());
        PullPopup.Checks checks = assertInstanceOf(
                PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        assertTrue(checks.change().isEmpty());
    }

    @Test
    void aChangeToTheWorkflowsIsNamedAndTurnsTheConfirmationRed() {
        List<String> files = List.of(
                ".github/workflows/ci.yml",
                ".github/actions/setup/action.yml",
                ".github/dependabot.yml",
                ".github/CODEOWNERS");
        List<RunApprovalText.Caution> cautions = RunApprovalText.cautions(approval(Optional.of(files)), true);
        assertEquals(RunApprovalText.Level.DANGER, cautions.getFirst().level());
        assertEquals(
                "It changes .github/: .github/workflows/ci.yml, .github/actions/setup/action.yml,"
                        + " .github/dependabot.yml and 1 more. The run follows these files as the pull request wrote"
                        + " them.",
                cautions.getFirst().text());
    }

    @Test
    void aPullRequestPastTheFilesGitHubListsSaysTheRestWasNotChecked() {
        RunApproval partial = new RunApproval(
                List.of(held(901, "CI")), Optional.of(42), Optional.of(List.of(".github/workflows/ci.yml")), false);

        RunApprovalText.Caution first = RunApprovalText.cautions(partial, true).getFirst();

        assertEquals(RunApprovalText.Level.DANGER, first.level());
        assertTrue(
                first.text().endsWith("GitHub lists only the first 3000 files of #42: check the others on GitHub."),
                first.text());
    }

    @Test
    void filesThatCouldNotBeReadAreNotPassedOffAsUnchanged() {
        List<RunApprovalText.Caution> cautions = RunApprovalText.cautions(approval(Optional.empty()), true);
        assertEquals(
                "Could not read every file of #42: check .github/ on GitHub.",
                cautions.getLast().text());
        assertTrue(cautions.stream().noneMatch(caution -> caution.level() == RunApprovalText.Level.FINE));
    }

    @Test
    void aWithoutHeldRunsSaysSo() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CHECKS);
        model.update(Command.APPROVE);
        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "No workflow run waits for approval",
                pull(model).note().orElseThrow().text());
    }

    @Test
    void aStillApprovesThePullRequestOutsideTheChecksPopup() {
        AppModel model = pullHeld(Optional.of(List.of()));
        model.update(Command.APPROVE);
        assertEquals(Optional.of(PullOperation.APPROVE), pull(model).proposed());
    }

    @Test
    void anIssueRefusesTheApproval() {
        assertEquals(
                Optional.of("Approve workflow runs is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.APPROVE_RUNS, Optional.empty()));
    }

    // The actions tab

    private static AppModel actionsWithHeldRun() {
        return actionsWithHeldRun(held(901, "CI"));
    }

    private static AppModel actionsWithHeldRun(WorkflowRun run) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadRuns load = assertInstanceOf(Effect.LoadRuns.class, model.update(Command.TAB_ACTIONS));
        List<WorkflowRun> runs = new ArrayList<>(ActionsTest.runs());
        runs.addFirst(run);
        model.onRuns(load.requestId(), runs);
        return model;
    }

    private static RepoPopup.ApproveRun popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.ApproveRun.class, model.state().open().work().popup().orElseThrow());
    }

    private static AppModel actionsProposed(Optional<List<String>> workflowFiles) {
        AppModel model = actionsWithHeldRun();
        Effect.LoadRunApproval load = assertInstanceOf(Effect.LoadRunApproval.class, model.update(Command.APPROVE));
        model.onRunApproval(load.requestId(), new RunApproval(List.of(load.run()), Optional.of(196), workflowFiles));
        return model;
    }

    @Test
    void aOnAHeldRunReadsItsPullRequestThenConfirmsThenApproves() {
        AppModel model = actionsWithHeldRun();
        String tab = frame(model, 120, 24);
        assertTrue(tab.contains("a  approve run"), tab);

        Effect.LoadRunApproval load = assertInstanceOf(Effect.LoadRunApproval.class, model.update(Command.APPROVE));
        assertEquals(901, load.run().id());
        assertFalse(popup(model).proposed());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter waits for the pull request to be read");

        model.onRunApproval(
                load.requestId(), new RunApproval(List.of(load.run()), Optional.of(196), Optional.of(List.of())));
        assertTrue(popup(model).proposed());
        String confirm = frame(model, 80, 24);
        assertTrue(confirm.contains("Approve the workflow run “CI” of #196 from"), confirm);
        assertTrue(confirm.contains("Read the pull request's diff first"), confirm);

        Effect.ApproveRuns approve = assertInstanceOf(Effect.ApproveRuns.class, model.update(Command.OPEN));
        assertEquals(901, approve.approval().runs().getFirst().id());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "a second Enter sends nothing more");

        Effect after = model.onRunsApproved(approve.requestId(), "Approved CI on #196: it starts in a few seconds");
        assertInstanceOf(Effect.LoadRuns.class, after);
        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(
                Optional.of("Approved CI on #196: it starts in a few seconds"),
                model.state().open().work().actions().notice());
    }

    @Test
    void aRefusedApprovalStaysWithGitHubsReason() {
        AppModel model = actionsProposed(Optional.of(List.of()));
        Effect.ApproveRuns approve = assertInstanceOf(Effect.ApproveRuns.class, model.update(Command.OPEN));
        model.onRunsApproveRefused(approve.requestId(), "Resource not accessible by integration");
        assertEquals(
                Optional.of("Not approved: Resource not accessible by integration"),
                popup(model).failure());
        assertFalse(popup(model).proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void aOnARunThatDoesNotWaitSaysSo() {
        AppModel model = actionsWithHeldRun();
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.APPROVE));
        assertTrue(model.state().open().work().popup().isEmpty());
        assertTrue(model.state().open().work().actions().notice().orElseThrow().endsWith("does not wait for approval"));
    }

    // Runs held in the repository itself, as Copilot cloud agent's

    @Test
    void aCopilotRunNamesCopilotRatherThanTheUserWhoAsked() {
        AppModel model = pullWith(copilotApproval());
        model.update(Command.CHECKS);
        String popup = frame(model, 100, 30);
        assertTrue(popup.contains("by Copilot"), popup);

        model.update(Command.APPROVE);
        assertEquals(Optional.of(PullOperation.APPROVE_RUNS), pull(model).proposed());
        assertEquals(
                "Approve the workflow run “CI” of #42 from this repository by Copilot?",
                RunApprovalText.question(copilotApproval()));
        List<String> cautions = RunApprovalText.cautions(copilotApproval(), true).stream()
                .map(RunApprovalText.Caution::text)
                .toList();
        assertTrue(cautions.getFirst().contains("code written by Copilot"), cautions.toString());
        assertTrue(cautions.get(1).contains("may read the secrets"), cautions.toString());
        assertTrue(
                RunApprovalText.cautions(approval(Optional.of(List.of())), true).stream()
                        .noneMatch(caution -> caution.text().contains("secrets")),
                "a fork's run gets none");

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(Optional.of(new PullChange.ApproveRuns(copilotApproval())), run.change());
    }

    @Test
    void anUnknownAuthorInTheRepositoryIsNotPassedOffAsTheActor() {
        RunApproval approval = new RunApproval(
                List.of(heldInRepository(WorkflowRun.Origin.REPOSITORY)), Optional.of(42), Optional.of(List.of()));
        assertEquals("Approve the workflow run “CI” of #42 from this repository?", RunApprovalText.question(approval));
        assertTrue(RunApprovalText.cautions(approval, true).getFirst().text().contains("written by the author"));
    }

    @Test
    void rOnHeldRunsWithoutACheckSaysWhichKeyApprovesThem() {
        AppModel one = pullWith(copilotApproval());
        one.update(Command.CHECKS);
        assertEquals(Effect.NONE, one.update(Command.REPLY));
        assertTrue(pull(one).proposed().isEmpty());
        assertEquals(
                "CI waits for approval: a approves it",
                pull(one).note().orElseThrow().text());

        AppModel two = pullHeld(Optional.of(List.of()));
        two.update(Command.CHECKS);
        two.update(Command.REPLY);
        assertEquals(
                "2 workflow runs wait for approval: a approves them",
                pull(two).note().orElseThrow().text());
    }

    @Test
    void rOnAHeldRunOfTheActionsTabSaysWhichKeyApprovesIt() {
        AppModel model = actionsWithHeldRun();
        assertEquals(Effect.NONE, model.update(Command.REPLY));
        assertEquals(
                Optional.of("CI #12 waits for approval: a on the actions tab approves it"),
                model.state().open().work().actions().notice());
    }

    @Test
    void oOpensThePullRequestWhereGitHubApprovesTheRun() {
        String page = "https://github.com/octocat/gh-luna/pull/42";
        AppModel checks = pullWith(copilotApproval());
        checks.update(Command.CHECKS);
        assertEquals(new Effect.OpenUrl(page), checks.update(Command.OPEN_BROWSER));

        AppModel tab = actionsWithHeldRun(copilotApproval().runs().getFirst());
        Effect.LoadRunApproval load = assertInstanceOf(Effect.LoadRunApproval.class, tab.update(Command.APPROVE));
        assertEquals(WorkflowRun.Origin.COPILOT, load.run().origin());
        tab.onRunApproval(load.requestId(), copilotApproval());
        Effect.ApproveRuns approve = assertInstanceOf(Effect.ApproveRuns.class, tab.update(Command.OPEN));
        assertEquals(copilotApproval(), approve.approval());
        tab.onRunsApproveRefused(approve.requestId(), "Refused");
        assertEquals(new Effect.OpenUrl(page), tab.update(Command.OPEN_BROWSER));
    }

    // Frames

    @Test
    void pullApprovalConfirmation80x24() throws IOException {
        AppModel model = pullHeld(Optional.of(List.of(".github/workflows/ci.yml")));
        model.update(Command.CHECKS);
        model.update(Command.APPROVE);
        ScreensGoldenTest.assertGolden("pull-approve-runs-80x24.txt", model, 80, 24);
    }

    @Test
    void actionsApprovalConfirmation80x24() throws IOException {
        ScreensGoldenTest.assertGolden(
                "actions-approve-run-80x24.txt", actionsProposed(Optional.of(List.of())), 80, 24);
    }
}
