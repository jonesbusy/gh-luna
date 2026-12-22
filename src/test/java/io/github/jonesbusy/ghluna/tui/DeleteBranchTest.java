package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.HeadBranch;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.EnumSet;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a merged pull request, b proposes deleting its head branch, as GitHub's "Delete branch" does, and Enter sends it.
 * It is refused where the branch is gone, still needed, protected, or out of the user's reach.
 */
class DeleteBranchTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final RepoRef FORK = new RepoRef("alice", "gh-luna");

    private static PullRequest merged(HeadBranch branch) {
        return PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)
                .withHeadBranch(branch);
    }

    private static HeadBranch.Present branch(boolean deletable, boolean defaultBranch, boolean protect, int pulls) {
        return new HeadBranch.Present(
                "REF_1", "feature", PullFixtures.GH_LUNA, "abc123", deletable, defaultBranch, protect, pulls);
    }

    private static HeadBranch.Present deletable() {
        return branch(true, false, false, 0);
    }

    private static AppModel pullWith(PullRequest pull) {
        return PullFixtures.openPull(PullFixtures.detail(pull));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    private static Optional<String> refusal(PullRequest pull) {
        return PullPlan.refusal(Optional.of(PullFixtures.detail(pull)), PullOperation.DELETE_BRANCH);
    }

    @Test
    void bProposesDeletingTheBranchAndEnterSendsIt() {
        AppModel model = pullWith(merged(deletable()));
        assertTrue(frame(model).contains("delete branch"), frame(model));

        model.update(Command.BRANCHES);
        assertEquals(Optional.of(PullOperation.DELETE_BRANCH), detail(model).proposed());
        assertTrue(detail(model).popup().isEmpty(), "no update popup on a merged pull request");
        String frame = frame(model);
        assertTrue(frame.contains("Delete the branch feature of #42?"), frame);

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.DELETE_BRANCH, run.operation());
        assertEquals("abc123", run.headSha());

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.DELETE_BRANCH, 42, true, "Deleted the branch feature"));
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, after);
        assertEquals(EnumSet.of(PullScreen.Part.HEAD, PullScreen.Part.EVENTS), load.parts());
    }

    @Test
    void escCancelsTheProposalAndNothingIsSent() {
        AppModel model = pullWith(merged(deletable()));
        model.update(Command.BRANCHES);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(detail(model).proposed().isEmpty());
    }

    @Test
    void theConfirmationNamesTheForkOfTheBranch() {
        HeadBranch.Present onFork = new HeadBranch.Present("REF_1", "feature", FORK, "abc123", true, false, false, 0);
        assertEquals(
                "Delete the branch feature of alice/gh-luna of #42? GitHub can restore it from the pull request.",
                PullPlan.question(PullFixtures.detail(merged(onFork)), PullOperation.DELETE_BRANCH));
    }

    @Test
    void eachReasonToKeepTheBranchIsNamed() {
        assertEquals(Optional.of("The branch feature is already deleted"), refusal(merged(HeadBranch.GONE)));
        assertEquals(Optional.of("Could not read the branch feature: press r"), refusal(merged(HeadBranch.UNKNOWN)));
        assertEquals(
                Optional.of("feature is the default branch of octocat/gh-luna"),
                refusal(merged(branch(true, true, false, 0))));
        assertEquals(
                Optional.of("feature is protected: it cannot be deleted"),
                refusal(merged(branch(true, false, true, 0))));
        assertEquals(
                Optional.of("feature is still used by 2 open pull requests"),
                refusal(merged(branch(true, false, false, 2))));
        assertEquals(
                Optional.of("You cannot push to octocat/gh-luna"), refusal(merged(branch(false, false, false, 0))));
        HeadBranch.Present moved =
                new HeadBranch.Present("REF_1", "feature", PullFixtures.GH_LUNA, "def456", true, false, false, 0);
        assertEquals(Optional.of("feature has commits pushed after #42: press r"), refusal(merged(moved)));
        assertEquals(Optional.empty(), refusal(merged(deletable())));
    }

    @Test
    void onlyAMergedPullRequestOffersIt() {
        assertEquals(
                Optional.of("#42 was closed without merging: its branch stays"),
                refusal(PullFixtures.pull(WorkItem.State.CLOSED, false, Optional.empty(), "unknown", false)
                        .withHeadBranch(deletable())));
        assertFalse(PullPlan.deleteBranchOffer(Optional.of(PullFixtures.detail(PullFixtures.clean()))));
        assertFalse(PullPlan.deleteBranchOffer(Optional.of(PullFixtures.detail(merged(HeadBranch.GONE)))));
        assertTrue(PullPlan.deleteBranchOffer(Optional.of(PullFixtures.detail(merged(deletable())))));
    }

    @Test
    void aRefusedDeletionSaysWhyAndProposesNothing() {
        AppModel model = pullWith(merged(HeadBranch.GONE));
        assertFalse(frame(model).contains("delete branch"), frame(model));
        model.update(Command.BRANCHES);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "The branch feature is already deleted",
                detail(model).note().orElseThrow().text());
    }

    @Test
    void anIssueRefusesIt() {
        assertEquals(
                Optional.of("Delete branch is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.DELETE_BRANCH, Optional.empty()));
    }
}
