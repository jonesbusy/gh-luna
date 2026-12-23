package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** x on a merged pull request opens a new pull request that reverts it, once the user confirms. */
class RevertTest {

    private static PullDetail withState(WorkItem.State state) {
        return PullFixtures.detail(PullFixtures.pull(state, false, Optional.empty(), "unknown", false));
    }

    @Test
    void xOnAMergedPullRequestProposesRevertingItThenEnterRunsIt() {
        AppModel model = PullFixtures.openPull(withState(WorkItem.State.MERGED));

        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertEquals(
                Optional.of(PullOperation.REVERT),
                model.state().open().work().pull().orElseThrow().proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.REVERT, run.operation());
        assertEquals(42, run.number());
    }

    @Test
    void escDropsTheProposedRevert() {
        AppModel model = PullFixtures.openPull(withState(WorkItem.State.MERGED));
        model.update(Command.CLOSE);

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(
                Optional.empty(),
                model.state().open().work().pull().orElseThrow().proposed());
    }

    @Test
    void aRevertReadsThePullRequestsTabAgainAndSaysWhichPullRequestReverts() {
        AppModel model = PullFixtures.openPull(withState(WorkItem.State.MERGED));
        model.update(Command.CLOSE);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.REVERT, 42, true, "Opened #57 to revert #42"));

        List<Effect> effects = assertInstanceOf(Effect.Batch.class, after).effects();
        Effect.LoadPull reload = assertInstanceOf(Effect.LoadPull.class, effects.getFirst());
        assertEquals(EnumSet.of(PullScreen.Part.EVENTS, PullScreen.Part.LINKED), reload.parts());
        assertEquals(AppModel.DISPATCH_DELAY, reload.delay(), "GitHub adds the mention a moment later");
        assertInstanceOf(Effect.LoadWork.class, effects.getLast());
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(Optional.empty(), pull.running());
        assertEquals("Opened #57 to revert #42", pull.note().orElseThrow().text());
    }

    @Test
    void onlyAMergedPullRequestIsReverted() {
        assertEquals(
                Optional.empty(),
                PullPlan.refusal(Optional.of(withState(WorkItem.State.MERGED)), PullOperation.REVERT));
        assertEquals(
                Optional.of("#42 is not merged: there is nothing to revert"),
                PullPlan.refusal(Optional.of(PullFixtures.detail(PullFixtures.clean())), PullOperation.REVERT));
        assertEquals(
                Optional.of("#42 was closed without merging: there is nothing to revert"),
                PullPlan.refusal(Optional.of(withState(WorkItem.State.CLOSED)), PullOperation.REVERT));
    }

    @Test
    void xStillClosesAnOpenPullRequestAndReopensAClosedOne() {
        AppModel open = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        open.update(Command.CLOSE);
        assertEquals(
                Optional.of(PullOperation.CLOSE),
                open.state().open().work().pull().orElseThrow().proposed());

        AppModel closed = PullFixtures.openPull(withState(WorkItem.State.CLOSED));
        closed.update(Command.CLOSE);
        assertEquals(
                Optional.of(PullOperation.REOPEN),
                closed.state().open().work().pull().orElseThrow().proposed());
    }

    @Test
    void theQuestionNamesTheBaseBranchAndSaysTheMergedPullRequestStays() {
        assertEquals(
                "Open a pull request that reverts #42 on main? GitHub makes the branch and the revert commit; #42 stays"
                        + " merged.",
                PullPlan.question(withState(WorkItem.State.MERGED), PullOperation.REVERT));
    }

    @Test
    void theStatusBarOffersRevertOnlyWhenItWouldBeAccepted() {
        KeyMap.Offers revert =
                new KeyMap.Offers(false, Optional.empty(), false, false, false, false, false, Optional.empty(), true);
        assertTrue(KeyMap.pullHints(revert, false, false, false).contains(new KeyMap.Hint("x", "revert")));
        assertFalse(KeyMap.pullHints(KeyMap.Offers.NONE, false, false, false).contains(new KeyMap.Hint("x", "revert")));
    }

    @Test
    void theRevertingPullRequestJoinsTheUsersTileAtOnce() {
        AppModel model = PullFixtures.openPull(withState(WorkItem.State.MERGED));
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        long id = model.state().dashboard().requestId();
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(id, group, new Items.Ready(List.of()));
            model.onDashboardDone(id, group);
        }
        model.update(Command.CLOSE);
        Effect.RunPull run = (Effect.RunPull) model.update(Command.OPEN);

        model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.REVERT, 42, true, "Opened #57 to revert #42")
                        .withReverted(new PullClient.Reverted(
                                57, "Revert \"Add the thing\"", "https://github.com/octocat/gh-luna/pull/57")));

        List<WorkItem> mine = model.state().dashboard().rows(Dashboard.Group.MINE);
        assertEquals(1, mine.size());
        assertEquals(57, mine.getFirst().number());
        assertEquals("Revert \"Add the thing\"", mine.getFirst().title());
        assertEquals("octocat", mine.getFirst().author());
    }
}
