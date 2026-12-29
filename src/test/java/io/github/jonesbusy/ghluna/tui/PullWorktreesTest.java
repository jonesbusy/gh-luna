package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Y on a pull request: the worktrees of the clone over it, to remove the one it leaves behind. */
class PullWorktreesTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
    private static final RepoRef FORK = new RepoRef("alice", "gh-luna");
    private static final Remote ALICE = new Remote("alice", "https://github.com/alice/gh-luna.git");
    private static final GitWorktree MAIN = new GitWorktree(
            CloneFixtures.CLONE, Optional.of("main"), "a".repeat(40), true, Optional.empty(), Optional.empty());

    private static GitWorktree on(String branch) {
        return new GitWorktree(
                Path.of("/work/worktrees/" + branch.replace('/', '-')),
                Optional.of(branch),
                "b".repeat(40),
                false,
                Optional.empty(),
                Optional.empty());
    }

    private static PullRequest merged(RepoRef head) {
        return PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)
                .withHeadRepo(Optional.of(head));
    }

    private static AppModel open(PullRequest pull, Remote... more) {
        List<Remote> remotes =
                new ArrayList<>(CloneFixtures.withOrigin(CloneFixtures.clean()).remotes());
        remotes.addAll(List.of(more));
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean().withRemotes(remotes));
        model.update(Command.TAB_PULLS);
        model.onPullDetail(PullFixtures.openedPull(model.update(Command.OPEN)), PullFixtures.detail(pull));
        return model;
    }

    private static void list(AppModel model, GitWorktree... worktrees) {
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        assertEquals(Effect.CloneList.WORKTREES, read.list());
        model.onWorktrees(read.requestId(), List.of(worktrees), List.of());
    }

    private static RepoPopup.Worktrees popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.Worktrees.class, model.state().repoPopup().orElseThrow());
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 120, 30), 120, 30));
    }

    @Test
    void yFindsTheWorktreeAndDeleteRemovesItAfterAConfirmation() {
        AppModel model = open(merged(PullFixtures.GH_LUNA));
        assertTrue(VIEW.hintsFor(model.state()).contains(new KeyMap.Hint("Y", "worktree")));
        GitWorktree own = on("feature");
        list(model, MAIN, on("other"), own);
        assertEquals(Optional.of(own), popup(model).selected());
        assertTrue(frame(model).contains(" Worktrees "));

        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertEquals(KeyMap.CONFIRM_HINTS, VIEW.hintsFor(model.state()));
        String question = frame(model);
        assertTrue(question.contains("Remove the worktree"), question);
        assertTrue(question.contains("(feature)?"), question);

        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.RemoveWorktrees(List.of(own)), change.change());
        model.onCloneChanged(change.requestId(), true, "removed it");
        assertTrue(frame(model).contains("removed it"));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
    }

    @Test
    void theBranchGhLunaMadeForThePullRequestComesFirst() {
        AppModel model = open(merged(PullFixtures.GH_LUNA));
        GitWorktree own = on("pr/42");
        list(model, MAIN, on("feature"), own);
        assertEquals(Optional.of(own), popup(model).selected());
    }

    @Test
    void aForksBranchMatchesOnlyWhenTheForkIsARemote() {
        AppModel unknown = open(merged(FORK));
        list(unknown, MAIN, on("feature"));
        assertEquals(Optional.of(MAIN), popup(unknown).selected());
        assertTrue(frame(unknown).contains("No worktree has the branch of #42 checked out"));

        AppModel known = open(merged(FORK), ALICE);
        list(known, MAIN, on("feature"));
        assertEquals(Optional.of(on("feature")), popup(known).selected());
    }

    @Test
    void enterOpensNoWorktreeOverAPullRequest() {
        AppModel model = open(merged(PullFixtures.GH_LUNA));
        list(model, MAIN, on("feature"));
        assertFalse(VIEW.hintsFor(model.state()).contains(new KeyMap.Hint("enter", "open")));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(CloneFixtures.CLONE, model.state().open().path().orElseThrow());
        assertTrue(popup(model).list().note().orElseThrow().text().contains("overview"));
    }

    @Test
    void anOpenPullRequestAnswersYWithoutOfferingIt() {
        AppModel model = open(PullFixtures.clean().withHeadRepo(Optional.of(PullFixtures.GH_LUNA)));
        assertFalse(VIEW.hintsFor(model.state()).contains(new KeyMap.Hint("Y", "worktree")));
        list(model, MAIN, on("feature"));
        assertEquals(Optional.of(on("feature")), popup(model).selected());
    }

    @Test
    void aRepositoryThatIsNotClonedSaysSo() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(merged(PullFixtures.GH_LUNA)));
        assertFalse(VIEW.hintsFor(model.state()).contains(new KeyMap.Hint("Y", "worktree")));
        assertEquals(Effect.NONE, model.update(Command.WORKTREES));
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(frame(model).contains("#42 has no worktree: octocat/gh-luna is not cloned"));
    }

    @Test
    void thePopupStaysWithThePullRequestItWasOpenedOn() {
        AppModel model = open(merged(PullFixtures.GH_LUNA));
        list(model, MAIN, on("feature"));
        AppState state = model.state();
        RepoWork work = state.open().work();
        AppState other =
                state.withOpen(state.open().withWork(work.withPull(Optional.of(PullScreen.opening(43, false)))));
        assertTrue(other.repoPopup().isEmpty());
        AppState tab = state.withOpen(state.open().withWork(work.withPull(Optional.empty())));
        assertTrue(tab.repoPopup().isEmpty());
    }
}
