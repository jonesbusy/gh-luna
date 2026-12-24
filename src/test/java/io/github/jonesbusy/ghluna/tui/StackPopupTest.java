package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.Stack;
import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** S on a stacked pull request shows its stack; [ and ] move along it; Esc comes back one step at a time. */
class StackPopupTest {

    private static Stack.Pull pull(int number, String title, String base, WorkItem.State state) {
        return new Stack.Pull(
                number, title, "alice", "feat/" + number, "sha" + number, base, "sha" + (number - 1), state, false);
    }

    /** #41 at the bottom, #42 (the one on screen) in the middle, #43 on top. */
    static Stack open() {
        return new Stack(
                7,
                "main",
                true,
                List.of(
                        pull(41, "Read the model", "main", WorkItem.State.OPEN),
                        pull(42, "Add the thing", "feat/41", WorkItem.State.OPEN),
                        pull(43, "Show the screen", "feat/42", WorkItem.State.OPEN)));
    }

    private static PullRequest stacked(int number, int position) {
        PullRequest pull = PullFixtures.clean().withStack(Optional.of(new StackPlace(7, position, 3, "main")));
        return number == 42 ? pull : renumbered(pull, number);
    }

    private static PullRequest renumbered(PullRequest pull, int number) {
        return new PullRequest(
                pull.repo(),
                number,
                "Pull " + number,
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url().replace("/42", "/" + number),
                pull.assignees(),
                pull.labels(),
                pull.body(),
                pull.labelColors(),
                pull.autoMerge(),
                pull.settings(),
                pull.reactions(),
                pull.headBranch(),
                pull.lock(),
                pull.subscription(),
                pull.association(),
                pull.reviewRequests(),
                pull.headRepo(),
                pull.stack());
    }

    private static AppModel onStacked() {
        return PullFixtures.openPull(PullFixtures.detail(stacked(42, 2)));
    }

    /** S, then GitHub's answer: the popup lists the stack with the cursor on the pull request on screen. */
    private static AppModel withPopup(Stack stack) {
        AppModel model = onStacked();
        Effect.LoadStack load = assertInstanceOf(Effect.LoadStack.class, model.update(Command.SORT));
        assertEquals(7, load.stack());
        model.onStack(load.requestId(), stack);
        return model;
    }

    private static PullScreen screen(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    private static List<String> hints(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    @Test
    void sOpensTheStackWithTheCursorOnThePullRequestOnScreen() {
        AppModel model = withPopup(open());

        PullPopup.Stack popup =
                assertInstanceOf(PullPopup.Stack.class, screen(model).popup().orElseThrow());
        assertEquals(1, popup.cursor(), "the top comes first: #43, then #42");
        assertTrue(hints(model).contains("enter open"), hints(model).toString());
    }

    @Test
    void aPullRequestInNoStackSaysSo() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        assertEquals(Effect.NONE, model.update(Command.SORT));

        assertTrue(screen(model).popup().isEmpty());
        assertEquals(
                "#42 is in no stack of pull requests",
                screen(model).note().orElseThrow().text());
    }

    @Test
    void theStatusBarOffersSOnAStackedPullRequestOnly() {
        assertTrue(hints(onStacked()).contains("S stack"), hints(onStacked()).toString());
        AppModel plain = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertTrue(
                hints(plain).stream().noneMatch(hint -> hint.startsWith("S ")),
                hints(plain).toString());
    }

    @Test
    void anAnswerToAnOlderReadIsDropped() {
        AppModel model = onStacked();
        Effect.LoadStack first = assertInstanceOf(Effect.LoadStack.class, model.update(Command.SORT));
        Effect.LoadStack second = assertInstanceOf(Effect.LoadStack.class, model.update(Command.REFRESH));

        model.onStack(first.requestId(), open());
        assertTrue(screen(model).stack().stack().isEmpty(), "the first read is no longer awaited");

        model.onStack(second.requestId(), open());
        assertEquals(Optional.of(open()), screen(model).stack().stack());
    }

    @Test
    void enterOpensThePullRequestAndEscComesBackToTheStackThenToThePullRequest() {
        AppModel model = withPopup(open());
        model.update(Command.MOVE_UP);

        Effect opened = model.update(Command.OPEN);
        model.onPullDetail(PullFixtures.openedPull(opened), PullFixtures.detail(stacked(43, 3)));

        assertEquals(43, screen(model).number());
        assertTrue(screen(model).popup().isEmpty());
        assertTrue(hints(model).contains("esc back to stack #7"), hints(model).toString());

        Effect back = model.update(Command.CLOSE_OVERLAY);
        assertEquals(42, screen(model).number());
        assertInstanceOf(PullPopup.Stack.class, screen(model).popup().orElseThrow(), "Esc comes back to the stack");
        assertTrue(
                Effects.flatten(back).stream().anyMatch(Effect.LoadStack.class::isInstance),
                "the stack is read again, as its answers were dropped meanwhile");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(42, screen(model).number());
        assertTrue(screen(model).popup().isEmpty());
        assertTrue(hints(model).contains("esc back to pulls"), hints(model).toString());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty(), "then the pull requests tab");
    }

    @Test
    void enterOnThePullRequestOnScreenClosesThePopup() {
        AppModel model = withPopup(open());

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertEquals(42, screen(model).number());
        assertTrue(screen(model).popup().isEmpty());
    }

    @Test
    void aBracketReadsTheStackThenOpensThePullRequestAboveWithoutThePopup() {
        AppModel model = onStacked();
        Effect.LoadStack load = assertInstanceOf(Effect.LoadStack.class, model.update(Command.NEXT_LINK));

        Effect opened = model.onStack(load.requestId(), open());

        assertEquals(43, screen(model).number());
        assertTrue(screen(model).popup().isEmpty());
        model.onPullDetail(PullFixtures.openedPull(opened), PullFixtures.detail(stacked(43, 3)));
        assertTrue(hints(model).contains("esc back to #42"), hints(model).toString());

        Effect below = model.update(Command.PREVIOUS_LINK);
        assertEquals(42, screen(model).number(), "the stack came along: no read before the move");
        assertInstanceOf(Effect.LoadPull.class, below);

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(43, screen(model).number(), "Esc goes back one step at a time");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(42, screen(model).number());
    }

    @Test
    void theBottomHasNothingBelow() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(stacked(42, 1)));

        assertEquals(Effect.NONE, model.update(Command.PREVIOUS_LINK));

        assertEquals(
                "#42 is the bottom of stack #7: it merges into main",
                screen(model).note().orElseThrow().text());
    }

    @Test
    void aFailedReadSaysWhyInThePopup() {
        AppModel model = onStacked();
        Effect.LoadStack load = assertInstanceOf(Effect.LoadStack.class, model.update(Command.SORT));

        model.onStackFailure(load.requestId(), "GitHub refused the stack #7");

        assertTrue(frame(model, 80, 24).contains("Cannot read the stack: GitHub refused"), frame(model, 80, 24));
    }

    @Test
    void eachRowShowsTheReviewAndTheChecksThePullRequestsTabRead() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(
                id,
                new Items.Ready(List.of(
                        PullFixtures.item(42),
                        PullFixtures.item(43)
                                .withReview(ReviewDecision.APPROVED)
                                .withChecks(new CheckRollup(CheckRollup.State.SUCCESS, 4, 4)))));
        model.onIssues(id, new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        model.onPullDetail(PullFixtures.openedPull(model.update(Command.OPEN)), PullFixtures.detail(stacked(42, 2)));
        model.onStack(((Effect.LoadStack) model.update(Command.SORT)).requestId(), open());

        String row = frame(model, 100, 30)
                .lines()
                .filter(line -> line.contains("#43"))
                .findFirst()
                .orElseThrow();
        assertTrue(row.contains("✓ approved") && row.contains("✓"), row);
    }

    @Test
    void anOpenStack80x24() throws IOException {
        assertGolden("pull-stack-80x24.txt", withPopup(open()), 80, 24);
    }

    @Test
    void aPartlyMergedStackThatNeedsARebase80x24() throws IOException {
        Stack partly = new Stack(
                7,
                "main",
                true,
                List.of(
                        pull(41, "Read the model", "main", WorkItem.State.MERGED),
                        pull(42, "Add the thing", "main", WorkItem.State.OPEN),
                        new Stack.Pull(
                                43,
                                "Show the screen",
                                "alice",
                                "feat/43",
                                "sha43",
                                "feat/42",
                                "older",
                                WorkItem.State.OPEN,
                                false)));
        assertGolden("pull-stack-partly-merged-80x24.txt", withPopup(partly), 80, 24);
    }

    @Test
    void aMergedStackIsComplete80x24() throws IOException {
        Stack merged = new Stack(
                7,
                "main",
                false,
                List.of(
                        pull(41, "Read the model", "main", WorkItem.State.MERGED),
                        pull(42, "Add the thing", "main", WorkItem.State.MERGED),
                        pull(43, "Show the screen", "main", WorkItem.State.MERGED)));
        assertGolden("pull-stack-merged-80x24.txt", withPopup(merged), 80, 24);
    }

    @Test
    void theStackStaysReadableAtTheMinimumSize60x16() throws IOException {
        assertGolden("pull-stack-60x16.txt", withPopup(open()), 60, 16);
    }

    @Test
    void theCursorStaysOnItsPullRequestWhenTheStackIsReadAgain() {
        AppModel model = withPopup(open());
        model.update(Command.MOVE_DOWN);
        Effect.LoadStack again = Effects.find(model.update(Command.REFRESH), Effect.LoadStack.class);
        List<Stack.Pull> taller = new ArrayList<>(open().pulls());
        taller.add(pull(44, "One more", "feat/43", WorkItem.State.OPEN));

        model.onStack(again.requestId(), new Stack(7, "main", true, taller));

        PullPopup.Stack popup = (PullPopup.Stack) screen(model).popup().orElseThrow();
        assertEquals(3, popup.cursor(), "still on #41, one row lower");
    }

    @Test
    void aRenameReadsTheStackAgain() {
        AppModel model = withPopup(open());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.EDIT_TITLE);
        model.update(new Action.Type('!'));
        model.update(Command.OPEN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.RENAME, 42, true, "Renamed #42"));

        assertEquals(7, Effects.find(after, Effect.LoadStack.class).stack());
    }
}
