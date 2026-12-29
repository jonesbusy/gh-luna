package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.HeadBranch;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Right after m merged a pull request, a popup offers to delete its branch and its agent sessions, and only then. */
class CleanUpAfterMergeTest {

    private static final AgentTask WRITE = task("PR #42");

    private static AgentTask task(String context) {
        return AgentTask.plan(
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                context,
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
    }

    private static AgentTasks.Recovered saved(AgentTask task, boolean write, boolean working) {
        String id = task.id().substring(0, 4);
        return new AgentTasks.Recovered(
                task, write, new Tab("w1:" + id, "term_" + id, "gl-claude"), new Tab.Look(Tab.State.READY, working, 1));
    }

    private static HeadBranch deletable() {
        return new HeadBranch.Present("REF_1", "feature", PullFixtures.GH_LUNA, "abc123", true, false, false, 0);
    }

    private static PullRequest merged(HeadBranch branch) {
        return PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)
                .withHeadBranch(branch);
    }

    /** #42 open on its screen, in a clone where {@code saved} are the agent sessions. */
    private static AppModel opened(AgentTasks.Recovered... saved) {
        AppModel model = AgentFixtures.overview();
        model.agents().recovered(model.state().agents().list().checkId(), List.of(saved));
        model.update(Command.TAB_PULLS);
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(PullFixtures.clean()));
        return model;
    }

    /** m and Enter, then GitHub's yes: the id of the read of the head that follows. */
    private static long merge(AppModel model) {
        model.update(Command.MERGE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        return PullFixtures.openedPull(model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.MERGE, 42, true, "Merged #42")));
    }

    private static AppModel afterMerge(HeadBranch branch, AgentTasks.Recovered... saved) {
        AppModel model = opened(saved);
        model.onPullHead(merge(model), merged(branch));
        return model;
    }

    private static Optional<PullPopup> popup(AppModel model) {
        return model.state().detailPopup();
    }

    private static PullPopup.CleanUp cleanUp(AppModel model) {
        return assertInstanceOf(PullPopup.CleanUp.class, popup(model).orElseThrow());
    }

    private static Note note(AppModel model) {
        return model.state().open().work().pull().flatMap(PullScreen::note).orElseThrow();
    }

    private static PullActionResult deleted(Effect.RunPull run, boolean ok, String message) {
        return new PullActionResult(run.requestId(), PullOperation.DELETE_BRANCH, 42, ok, message);
    }

    @Test
    void thePopupWaitsForTheHeadThenDeletesTheBranch() {
        AppModel model = opened();
        long read = merge(model);
        assertTrue(popup(model).isEmpty(), "not before the pull request shows as merged");

        model.onPullHead(read, merged(deletable()));
        assertEquals(Optional.of("feature"), cleanUp(model).branch());
        assertTrue(cleanUp(model).sessions().isEmpty());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.DELETE_BRANCH, run.operation());
        assertEquals("abc123", run.headSha());
        assertTrue(popup(model).isEmpty());

        model.onPullActionDone(deleted(run, true, "Deleted the branch feature"));
        assertEquals(new Note(true, "Deleted the branch feature"), note(model));
    }

    @Test
    void escDeletesNothingAndBStillWorks() {
        AppModel model = afterMerge(deletable(), saved(WRITE, true, false));
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(popup(model).isEmpty());
        assertEquals(1, model.state().agents().runs().size());
        assertTrue(model.state().open().work().pull().isPresent(), "Esc only closes the popup");

        model.update(Command.BRANCHES);
        assertEquals(
                Optional.of(PullOperation.DELETE_BRANCH),
                model.state().open().work().pull().orElseThrow().proposed());
    }

    @Test
    void bothGoAndBothOutcomesAreSaidWhicheverComesFirst() {
        AppModel model = afterMerge(deletable(), saved(task("PR #42"), false, false));
        Effect sent = model.update(Command.OPEN);
        Effect.CloseTab close = Effects.find(sent, Effect.CloseTab.class);
        Effect.RunPull run = Effects.find(sent, Effect.RunPull.class);

        model.agents().onTabClosed(close.runId(), Optional.empty());
        model.onPullActionDone(deleted(run, true, "Deleted the branch feature"));

        assertTrue(model.state().agents().runs().isEmpty());
        assertEquals(new Note(true, "Deleted the branch feature · Removed 1 agent session"), note(model));
    }

    @Test
    void aTabThatDoesNotCloseIsSaidOnThePullRequest() {
        AppModel model = afterMerge(deletable(), saved(task("PR #42"), false, false));
        Effect sent = model.update(Command.OPEN);
        model.onPullActionDone(deleted(Effects.find(sent, Effect.RunPull.class), true, "Deleted the branch feature"));
        model.agents().onTabClosed(Effects.find(sent, Effect.CloseTab.class).runId(), Optional.of("herdr is gone"));

        assertEquals(1, model.state().agents().runs().size());
        assertFalse(note(model).ok());
        assertTrue(
                note(model).text().startsWith("Deleted the branch feature · "),
                note(model).text());
        assertTrue(
                note(model).text().contains("could not close 1 tab"),
                note(model).text());
    }

    @Test
    void aBranchDeletedLaterWithBSaysOnlyThat() {
        AppModel model = afterMerge(deletable(), saved(task("PR #42"), false, false));
        model.update(Command.MARK);
        assertEquals(Set.of(1), cleanUp(model).ticked());
        Effect.CloseTab close = assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        assertEquals("Removing the agent sessions", note(model).text());
        model.agents().onTabClosed(close.runId(), Optional.empty());
        assertEquals("Removed 1 agent session", note(model).text());

        model.update(Command.BRANCHES);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        model.onPullActionDone(deleted(run, true, "Deleted the branch feature"));
        assertEquals("Deleted the branch feature", note(model).text());
    }

    @Test
    void nothingTickedDeletesNothing() {
        AppModel model = afterMerge(deletable());
        model.update(Command.MARK);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(popup(model).isEmpty());
    }

    @Test
    void theTickedWorktreeOfAWriteTaskGoesAndUncommittedWorkStays() {
        AppModel model = afterMerge(HeadBranch.GONE, saved(WRITE, true, false));
        assertTrue(cleanUp(model).branch().isEmpty(), "the branch is gone already");
        assertFalse(cleanUp(model).worktreeTicked(), "it stays unless asked");
        model.update(Command.END);
        model.update(Command.MARK);
        Effect.RemoveTask remove = assertInstanceOf(Effect.RemoveTask.class, model.update(Command.OPEN));
        assertFalse(remove.discard());

        model.agents().onTaskRemoved(remove.id(), new AgentTasks.Removal.Uncommitted(List.of("a.txt")));
        assertEquals(1, model.state().agents().runs().size());
        assertFalse(note(model).ok());
        assertTrue(note(model).text().contains("kept 1 worktree"), note(model).text());
    }

    @Test
    void theWorktreeIsNeverTickedWithoutItsSession() {
        AppModel model = afterMerge(deletable(), saved(WRITE, true, false));
        model.update(Command.END);
        model.update(Command.MARK);
        assertEquals(Set.of(0, 1, 2), cleanUp(model).ticked());
        model.update(Command.MOVE_UP);
        model.update(Command.MARK);
        assertEquals(Set.of(0), cleanUp(model).ticked(), "the worktree stays with its session");
        model.update(Command.END);
        model.update(Command.MARK);
        assertEquals(Set.of(0, 1, 2), cleanUp(model).ticked(), "the session goes with its worktree");
        model.update(Command.MARK);
        assertEquals(Set.of(0, 1), cleanUp(model).ticked());
        assertInstanceOf(Effect.CloseTab.class, Effects.find(model.update(Command.OPEN), Effect.CloseTab.class));
    }

    @Test
    void aSessionWithoutAWorktreeOffersNone() {
        AppModel model = afterMerge(deletable(), saved(task("PR #42"), false, false));
        assertEquals(2, cleanUp(model).rows());
        assertFalse(ScreensGoldenTest.frame(model, 80, 24).contains("worktree"));
    }

    @Test
    void onlyTheFinishedSessionsOfThePullRequestAreOffered() {
        AppModel model = afterMerge(
                HeadBranch.GONE,
                saved(task("PR #42"), false, true),
                saved(task("PR #43"), false, false),
                saved(task(""), false, false));
        assertTrue(popup(model).isEmpty(), "one works, the others are not about it");
    }

    @Test
    void aSessionThatStartsAgainMeanwhileStays() {
        AppModel model = afterMerge(HeadBranch.GONE, saved(task("PR #42"), false, false));
        long run = cleanUp(model).sessions().getFirst().id();
        model.agents().onTabState(run, Tab.State.READY, true);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(1, model.state().agents().runs().size());
        assertTrue(note(model).text().contains("skipped 1"), note(model).text());
    }

    @Test
    void nothingToDeleteShowsNoPopup() {
        assertTrue(popup(afterMerge(HeadBranch.GONE)).isEmpty());
    }

    @Test
    void aMergedPullRequestOpenedOrReadAgainLaterShowsNoPopup() {
        AppModel model = opened();
        long first = merge(model);
        model.onPullHead(first, merged(deletable()));
        model.onPullEvents(first, 42, List.of());
        model.update(Command.CLOSE_OVERLAY);
        long again = PullFixtures.openedPull(model.update(Command.REFRESH));
        model.onPullHead(again, merged(deletable()));
        assertTrue(popup(model).isEmpty());

        AppModel left = opened();
        long read = merge(left);
        left.update(Command.CLOSE_OVERLAY);
        left.onPullHead(read, merged(deletable()));
        left.onPulls(left.state().open().listsId(), new Items.Ready(List.of(PullFixtures.item(42))));
        long reopened = PullFixtures.openedPull(left.update(Command.OPEN));
        left.onPullHead(reopened, merged(deletable()));
        assertTrue(popup(left).isEmpty(), "the user left before the answer");
    }

    @Test
    void somethingOpenedMeanwhileIsNotCovered() {
        AppModel model = opened();
        long read = merge(model);
        model.update(Command.OPEN);
        assertTrue(model.state().reader().isPresent());
        model.onPullHead(read, merged(deletable()));
        assertTrue(popup(model).isEmpty());
        assertTrue(model.state().reader().isPresent());
    }

    @Test
    void aStackMergeOffersItToo() {
        PullRequest stacked = PullFixtures.clean().withStack(Optional.of(new StackPlace(7, 1, 1, "main")));
        AppModel model = PullFixtures.openPull(PullFixtures.detail(stacked));
        Effect.LoadStack load = assertInstanceOf(Effect.LoadStack.class, model.update(Command.MERGE));
        model.onStack(load.requestId(), StackMergeTest.stack());
        model.update(Command.OPEN);
        Effect.MergeStack merge = assertInstanceOf(Effect.MergeStack.class, model.update(Command.OPEN));
        Effect after = model.onStackMerge(
                merge.requestId(),
                new AsyncMerge(AsyncMerge.Status.MERGED, Optional.of("u"), "Merged", Optional.of("m3rg3d")));
        model.onPullHead(PullFixtures.openedPull(after), merged(deletable()));
        assertEquals(Optional.of("feature"), cleanUp(model).branch());
    }

    @Test
    void frames() throws IOException {
        AgentTask task = new AgentTask(
                UUID.fromString("7a1c2f30-0000-4000-8000-000000000001"),
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                "7a1c2f30-0000-4000-8000-000000000002",
                "PR #42",
                Path.of("/work/luna-7a1c2f30-0000-4000-8000-000000000001"));
        AppModel model = afterMerge(deletable(), saved(task, true, false));
        assertGolden("pull-clean-up-80x24.txt", model, 80, 24);
        assertGolden("pull-clean-up-60x16.txt", model, 60, 16);
        model.update(Command.END);
        model.update(Command.MARK);
        assertGolden("pull-clean-up-worktree-80x24.txt", model, 80, 24);
        assertGolden("pull-clean-up-worktree-60x16.txt", model, 60, 16);
    }
}
