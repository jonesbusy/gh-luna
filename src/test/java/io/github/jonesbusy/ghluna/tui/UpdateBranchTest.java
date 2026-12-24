package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.UpdateMethod;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request, b opens the update popup: a merge commit or a rebase brings the base branch into its branch. Enter
 * on a row only proposes it, and a second Enter sends it.
 */
class UpdateBranchTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static AppModel pullWith(PullRequest pull) {
        return PullFixtures.openPull(PullFixtures.detail(pull));
    }

    private static PullRequest behind() {
        return PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(true), "behind", false);
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Update popup(AppModel model) {
        return (PullPopup.Update) model.state().detailPopup().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    @Test
    void bOpensThePopupWithBothMethods() {
        AppModel model = pullWith(behind());
        model.update(Command.BRANCHES);
        assertEquals(
                List.of(UpdateMethod.MERGE, UpdateMethod.REBASE), popup(model).choices());
        String frame = frame(model);
        assertTrue(frame.contains("Update the branch of #42"), frame);
        assertTrue(frame.contains("Bring the latest main into feature"), frame);
        assertTrue(frame.contains("Branch protection asks for it before a merge"), frame);
        assertTrue(frame.contains("Update with a merge commit"), frame);
        assertTrue(frame.contains("Update with rebase"), frame);
    }

    @Test
    void enterProposesARebaseThatWarnsAboutNewShasAndASecondEnterSendsIt() {
        AppModel model = pullWith(behind());
        model.update(Command.BRANCHES);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.UPDATE_BRANCH), detail(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("Update #42 with main by rebasing its commits?"), frame);
        assertTrue(frame.contains("new shas"), frame);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.UPDATE_BRANCH, run.operation());
        assertEquals("abc123", run.headSha());
        assertEquals(Optional.of(new PullChange.UpdateBranch(UpdateMethod.REBASE)), run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes while GitHub updates the branch");

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.UPDATE_BRANCH, 42, true, "Updated #42"));
        Effect.LoadPull load = Effects.find(after, Effect.LoadPull.class);
        Effects.find(after, Effect.LoadWork.class);
        assertTrue(load.parts().contains(PullScreen.Part.HEAD));
        assertTrue(load.parts().contains(PullScreen.Part.CHECKS));
    }

    @Test
    void aMergeCommitIsTheFirstRow() {
        AppModel model = pullWith(PullFixtures.clean());
        model.update(Command.BRANCHES);
        model.update(Command.OPEN);
        assertTrue(frame(model).contains("Update #42 with main with a merge commit?"), frame(model));
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(Optional.of(new PullChange.UpdateBranch(UpdateMethod.MERGE)), run.change());
    }

    @Test
    void escOnTheProposalGoesBackToThePopupAndNothingIsSent() {
        AppModel model = pullWith(behind());
        model.update(Command.BRANCHES);
        model.update(Command.END);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(1, popup(model).cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void aClosedOrConflictingPullRequestIsRefusedWithTheReason() {
        assertEquals(
                Optional.of("#42 is already merged"),
                PullPlan.refusal(
                        Optional.of(PullFixtures.detail(
                                PullFixtures.pull(WorkItem.State.MERGED, false, Optional.of(true), "clean", false))),
                        PullOperation.UPDATE_BRANCH));

        AppModel closed = pullWith(PullFixtures.pull(WorkItem.State.CLOSED, false, Optional.empty(), "unknown", false));
        closed.update(Command.BRANCHES);
        assertTrue(detail(closed).popup().isEmpty());
        assertEquals(
                "#42 is closed: reopen it with x first",
                detail(closed).note().orElseThrow().text());

        AppModel dirty = pullWith(PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(false), "dirty", false));
        dirty.update(Command.BRANCHES);
        assertTrue(detail(dirty).popup().isEmpty());
        assertEquals(
                "#42 conflicts with main: resolve the conflicts first",
                detail(dirty).note().orElseThrow().text());
    }

    @Test
    void theStatusBarOffersBOnlyWhenGitHubSaysTheBranchIsBehind() {
        assertTrue(PullPlan.updateOffer(Optional.of(PullFixtures.detail(behind()))));
        assertFalse(PullPlan.updateOffer(Optional.of(PullFixtures.detail(PullFixtures.clean()))));
        assertTrue(frame(pullWith(behind())).contains("update branch"), frame(pullWith(behind())));
    }

    @Test
    void anIssueRefusesABranchUpdate() {
        assertEquals(
                Optional.of("Update branch is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.UPDATE_BRANCH, Optional.empty()));
    }
}
