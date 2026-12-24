package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Stack;
import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** m on a stacked pull request merges it with GitHub's asynchronous merge API, the pull requests below it along. */
class StackMergeTest {

    private static final String UUID = "5f1c4a2e-6d0b-4e8a-9a7e-1b2c3d4e5f60";

    /** #42 is the second of stack #7: #40 is merged, #41 below it is open, #43 above it. */
    private static Stack stack() {
        return new Stack(
                7,
                "main",
                true,
                List.of(
                        pull(40, WorkItem.State.MERGED),
                        pull(41, WorkItem.State.OPEN),
                        pull(42, WorkItem.State.OPEN),
                        pull(43, WorkItem.State.OPEN)));
    }

    private static Stack.Pull pull(int number, WorkItem.State state) {
        return new Stack.Pull(
                number,
                "Change " + number,
                "alice",
                "feat/" + number,
                "sha" + number,
                "",
                "sha" + (number - 1),
                state,
                false);
    }

    private static PullRequest stacked() {
        return PullFixtures.clean().withStack(Optional.of(new StackPlace(7, 3, 4, "main")));
    }

    private static AppModel onStacked() {
        return PullFixtures.openPull(PullFixtures.detail(stacked()));
    }

    /** m, then the stack GitHub gives: the popup offers the methods. */
    private static AppModel inPopup() {
        AppModel model = onStacked();
        Effect.LoadStack load = assertInstanceOf(Effect.LoadStack.class, model.update(Command.MERGE));
        model.onStack(load.requestId(), stack());
        return model;
    }

    /** The method under the cursor chosen, then confirmed: the merge is asked for. */
    private static Effect.MergeStack merged(AppModel model) {
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        return assertInstanceOf(Effect.MergeStack.class, model.update(Command.OPEN));
    }

    private static PullScreen screen(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    @Test
    void mOnAStackedPullRequestOffersOnlyTheMethodsAndReadsTheStackAgain() {
        AppModel model = onStacked();

        Effect effect = model.update(Command.MERGE);

        assertInstanceOf(Effect.LoadStack.class, effect, "what the merge takes must be read now");
        PullPopup.StackMerge popup = assertInstanceOf(
                PullPopup.StackMerge.class, screen(model).popup().orElseThrow());
        assertEquals(List.of(MergeMethod.values()), popup.methods(), "no admin merge, no auto-merge");
    }

    @Test
    void theQuestionNamesEveryPullRequestTheMergeTakesBottomFirst() {
        AppModel model = inPopup();
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        String frame = frame(model, 100, 30);
        assertTrue(frame.contains("Merge #41 and #42 of stack #7 into main by squash?"), frame);
        assertTrue(frame.contains("no admin merge or auto-merge for a stack"), frame);
    }

    @Test
    void enterBeforeTheStackIsReadAsksNothing() {
        AppModel model = onStacked();
        model.update(Command.MERGE);

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertFalse(((PullPopup.StackMerge) screen(model).popup().orElseThrow()).confirming());
    }

    @Test
    void escGoesBackFromTheQuestionThenCloses() {
        AppModel model = inPopup();
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);
        PullPopup.StackMerge popup = assertInstanceOf(
                PullPopup.StackMerge.class, screen(model).popup().orElseThrow());
        assertFalse(popup.confirming());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(screen(model).popup().isEmpty());
        assertTrue(model.state().stackMerge().isEmpty(), "nothing was asked of GitHub");
    }

    @Test
    void aSecondEnterMergesAtTheHeadSeenWithTheMethodChosen() {
        AppModel model = inPopup();

        Effect.MergeStack merge = merged(model);

        assertEquals(42, merge.number());
        assertEquals("abc123", merge.headSha());
        assertEquals(MergeMethod.SQUASH, merge.method());
        StackMerge running = model.state().stackMerge().orElseThrow();
        assertEquals(List.of(41, 42), running.pulls());
        assertTrue(frame(model, 80, 24).contains("⋯ Merging #41 and #42 of stack #7 into main by squash"));
    }

    @Test
    void aPendingMergeIsAskedAgainLaterThenItsResultIsReadAgain() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);

        Effect poll = model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(AsyncMerge.Status.PENDING, Optional.of(UUID), "Merge requested", Optional.empty()));
        Effect.PollStackMerge again = assertInstanceOf(Effect.PollStackMerge.class, poll);
        assertEquals(UUID, again.uuid());
        assertEquals(AppModel.STACK_POLL, again.delay());

        Effect done = model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(AsyncMerge.Status.MERGED, Optional.of(UUID), "Merged", Optional.of("m3rg3d")));

        List<Effect> effects = Effects.flatten(done);
        assertTrue(effects.stream().anyMatch(Effect.LoadWork.class::isInstance), effects.toString());
        assertTrue(effects.stream().anyMatch(Effect.LoadPull.class::isInstance), effects.toString());
        assertTrue(effects.stream().anyMatch(Effect.LoadStack.class::isInstance), effects.toString());
        assertTrue(frame(model, 80, 24).contains("✓ Merged #41 and #42 of stack #7 into main"));
    }

    @Test
    void theResultIsReportedOnAnotherScreenThenGoesWithTheNextKey() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_DASHBOARD);

        model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(AsyncMerge.Status.ENQUEUED, Optional.of(UUID), "Queued", Optional.empty()));

        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("Dashboard"), frame);
        assertTrue(frame.contains("✓ #41 and #42 of stack #7 are in the merge queue of main"), frame);
        model.update(Command.MOVE_DOWN);
        assertTrue(model.state().stackMerge().isEmpty());
    }

    @Test
    void aFailureSaysNothingWasMerged() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);

        Effect after = model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(
                        AsyncMerge.Status.FAILED,
                        Optional.of(UUID),
                        "Required status check is failing",
                        Optional.empty()));

        assertTrue(
                assertInstanceOf(Effect.LoadPull.class, after).parts().contains(PullScreen.Part.CHECKS),
                "the head and its checks say why");

        assertTrue(
                frame(model, 120, 24)
                        .contains("✗ The merge of #41 and #42 of stack #7 failed: Required status check is failing."
                                + " Nothing was merged"),
                frame(model, 120, 24));
    }

    @Test
    void aRepositoryWithoutAsyncMergeSaysSo() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);

        model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(
                        AsyncMerge.Status.UNAVAILABLE,
                        Optional.empty(),
                        "GitHub's asynchronous merge is not available for octocat/gh-luna",
                        Optional.empty()));

        assertTrue(frame(model, 120, 24).contains("not available for octocat/gh-luna: nothing was merged"));
    }

    @Test
    void anAnswerForAnotherMergeIsDropped() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);

        assertEquals(
                Effect.NONE,
                model.onStackMerge(
                        merge.requestId() + 100,
                        new AsyncMerge(AsyncMerge.Status.MERGED, Optional.empty(), "", Optional.empty())));

        assertFalse(model.state().stackMerge().orElseThrow().done());
    }

    @Test
    void aPlainPullRequestKeepsTheMergePopupOfToday() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        assertEquals(Effect.NONE, model.update(Command.MERGE));

        assertInstanceOf(PullPopup.Merge.class, screen(model).popup().orElseThrow());
    }

    @Test
    void aStackedPullRequestNeverTakesTheLegacyMergeEvenWhenMarked() {
        Optional<PullDetail> detail = Optional.of(PullFixtures.detail(stacked()));

        assertTrue(PullPlan.refusal(detail, PullOperation.MERGE).orElseThrow().contains("stack #7"));
        assertTrue(PullPlan.refusal(detail, PullOperation.ADMIN_MERGE).isPresent());
        assertTrue(PullPlan.refusal(detail, PullOperation.AUTO_MERGE).isPresent());
        assertEquals(List.of(), PullPlan.mergeChoices(detail.get()));
        assertEquals(Optional.of(PullOperation.MERGE), PullPlan.mergeOffer(detail), "m is still offered");
    }

    @Test
    void theMergePopup80x24() throws IOException {
        assertGolden("pull-stack-merge-80x24.txt", inPopup(), 80, 24);
    }

    @Test
    void theQuestion80x24() throws IOException {
        AppModel model = inPopup();
        model.update(Command.OPEN);
        assertGolden("pull-stack-merge-question-80x24.txt", model, 80, 24);
    }

    @Test
    void theMergeRunning80x24() throws IOException {
        AppModel model = inPopup();
        merged(model);
        assertGolden("pull-stack-merge-running-80x24.txt", model, 80, 24);
    }

    @Test
    void nothingIsMergedFromAStackBeingReadAgain() {
        AppModel model = inPopup();
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadStack again = assertInstanceOf(Effect.LoadStack.class, model.update(Command.MERGE));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertFalse(((PullPopup.StackMerge) screen(model).popup().orElseThrow()).confirming());
        model.onStackFailure(again.requestId(), "HTTP 502");
        model.update(Command.OPEN);
        assertFalse(((PullPopup.StackMerge) screen(model).popup().orElseThrow()).confirming());
        assertTrue(frame(model, 100, 30).contains("Cannot read the stack: HTTP 502"));
    }

    @Test
    void theMergedPullRequestsLeaveTheListsAtOnce() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);

        model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(AsyncMerge.Status.MERGED, Optional.of(UUID), "Merged", Optional.of("m3rg3d")));

        assertTrue(model.state().open().work().pulls().allRows().isEmpty());
    }

    @Test
    void aMissedAnswerIsAskedAgainBeforeTheMergeCountsAsLost() {
        AppModel model = inPopup();
        Effect.MergeStack merge = merged(model);
        Effect.PollStackMerge poll = assertInstanceOf(
                Effect.PollStackMerge.class,
                model.onStackMerge(
                        merge.requestId(),
                        new AsyncMerge(AsyncMerge.Status.PENDING, Optional.of(UUID), "", Optional.empty())));

        for (int missed = 1; missed < 3; missed++) {
            poll = assertInstanceOf(Effect.PollStackMerge.class, model.onStackPollFailure(poll, "timed out"));
            assertEquals(UUID, poll.uuid());
            assertFalse(model.state().stackMerge().orElseThrow().done());
        }
        Effect lost = model.onStackPollFailure(poll, "timed out");

        assertEquals(
                AsyncMerge.Status.EXPIRED,
                model.state().stackMerge().orElseThrow().status());
        Effects.find(lost, Effect.LoadWork.class);
        Effects.find(lost, Effect.LoadPull.class);
    }
}
