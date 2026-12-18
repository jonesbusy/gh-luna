package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.BranchDeletion;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Delete in the branch picker: the ways to delete a branch, what each loses, then the confirmation. */
class BranchCleanupTest {

    private static final GitBranch FEATURE = new GitBranch("feature", true, List.of("origin"), true);
    private static final GitBranch MAIN = new GitBranch("main", true, List.of("origin"), false);

    private static AppModel picker(GitBranch... branches) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), List.of(branches));
        return model;
    }

    private static RepoPopup.Branches branches(AppModel model) {
        return (RepoPopup.Branches) model.state().open().work().popup().orElseThrow();
    }

    @Test
    void deleteOffersTheLocalBranchEachRemoteAndBothOnceGitHasCounted() {
        AppModel model = picker(FEATURE, MAIN);

        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));

        assertEquals(
                List.of(
                        new BranchDeletion("feature", true, Optional.empty()),
                        new BranchDeletion("feature", false, Optional.of("origin")),
                        new BranchDeletion("feature", true, Optional.of("origin"))),
                count.choices());
        assertEquals(CloneFixtures.CLONE, count.checkout());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "nothing is proposed before git has counted");

        model.onLostCommits(count.requestId(), List.of(0, 0, 2));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(RepoOperation.DELETE_BRANCH), model.state().open().proposed());

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.DELETE_BRANCH, run.operation());
        assertEquals(Optional.of(new BranchDeletion("feature", true, Optional.of("origin"))), run.deletion());
    }

    @Test
    void theDefaultBranchIsNeverOffered() {
        AppModel model = picker(FEATURE, MAIN);
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.DELETE));

        assertTrue(branches(model).deletion().isEmpty());
        assertEquals(
                "main is the default branch: gh-luna does not delete it",
                branches(model).failure().orElseThrow());
    }

    @Test
    void theCheckedOutBranchGoesOnlyOnItsRemote() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0));
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), List.of(FEATURE, GitBranch.local("solo")));

        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));
        assertEquals(List.of(new BranchDeletion("feature", false, Optional.of("origin"))), count.choices());
    }

    @Test
    void theCheckedOutBranchWithNoRemoteCopyIsRefused() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("solo", Optional.empty(), 0, 0, 0, 0));
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), List.of(GitBranch.local("solo")));

        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertEquals(
                "You are on solo: switch to another branch to delete it",
                branches(model).failure().orElseThrow());
    }

    @Test
    void typingIsIgnoredAndEscGoesBackToTheListThenTheConfirmationGoesBackToTheChoices() {
        AppModel model = picker(FEATURE, MAIN);
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(1, 0, 1));

        model.update(new Action.Type('x'));
        assertEquals("", branches(model).filter());

        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(branches(model).deletion().isPresent(), "Esc on the confirmation goes back to the choices");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(branches(model).deletion().isEmpty());
        assertTrue(model.state().pickingBranch());
    }

    @Test
    void anOlderCountIsDropped() {
        AppModel model = picker(FEATURE, MAIN);
        Effect.CountLostCommits first = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.DELETE);

        model.onLostCommits(first.requestId(), List.of(0, 0, 0));

        assertTrue(branches(model).deletion().orElseThrow().lost().isEmpty());
    }

    @Test
    void afterADeletionThePickerComesBackWithTheNote() {
        AppModel model = picker(FEATURE, MAIN);
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0, 0, 0));
        model.update(Command.OPEN);
        Effect.Run run = (Effect.Run) model.update(Command.OPEN);

        Effect next = model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.DELETE_BRANCH, true, "Deleted feature locally.", Optional.empty()));

        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, next);
        assertTrue(batch.effects().stream().anyMatch(Effect.LoadBranches.class::isInstance));
        assertTrue(model.state().pickingBranch());
        assertEquals(
                "Deleted feature locally.",
                model.state().open().note().orElseThrow().text());
    }
}
