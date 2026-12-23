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
                        List.of(new BranchDeletion("feature", true, Optional.empty())),
                        List.of(new BranchDeletion("feature", false, Optional.of("origin"))),
                        List.of(new BranchDeletion("feature", true, Optional.of("origin")))),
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
        assertEquals(List.of(new BranchDeletion("feature", true, Optional.of("origin"))), run.deletions());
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
        assertEquals(List.of(List.of(new BranchDeletion("feature", false, Optional.of("origin")))), count.choices());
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

    private static void mark(AppModel model) {
        model.update(new Action.Type(' '));
    }

    @Test
    void spaceMarksBranchesAndDeleteOffersToDeleteThemAllTogether() {
        GitBranch solo = GitBranch.local("solo");
        GitBranch remoteOnly = new GitBranch("renovate/x", false, List.of("origin"), false);
        AppModel model = picker(FEATURE, MAIN, remoteOnly, solo);

        mark(model);
        assertEquals(List.of("feature"), branches(model).marked());
        assertEquals("", branches(model).filter(), "space marks, it is not typed");
        model.update(Command.MOVE_DOWN);
        mark(model);
        mark(model);

        assertEquals(List.of("feature", "renovate/x", "solo"), branches(model).marked());
        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));

        assertEquals(
                List.of(
                        List.of(
                                new BranchDeletion("feature", true, Optional.empty()),
                                new BranchDeletion("solo", true, Optional.empty())),
                        List.of(
                                new BranchDeletion("feature", false, Optional.of("origin")),
                                new BranchDeletion("renovate/x", false, Optional.of("origin"))),
                        List.of(
                                new BranchDeletion("feature", true, Optional.of("origin")),
                                new BranchDeletion("renovate/x", false, Optional.of("origin")),
                                new BranchDeletion("solo", true, Optional.empty()))),
                count.choices());

        model.onLostCommits(count.requestId(), List.of(0, 0, 1));
        model.update(Command.END);
        model.update(Command.OPEN);
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(3, run.deletions().size());
    }

    @Test
    void spaceAgainUnmarksAndTheMarksSurviveTheFilter() {
        AppModel model = picker(FEATURE, MAIN, GitBranch.local("solo"));
        mark(model);
        "so".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        mark(model);
        assertEquals(List.of("feature", "solo"), branches(model).marked());
        assertEquals(2, branches(model).targets().size(), "a marked branch the filter hides still goes");

        model.update(Command.MOVE_UP);
        mark(model);
        assertEquals(List.of("feature"), branches(model).marked());
    }

    @Test
    void theDefaultBranchCannotBeMarked() {
        AppModel model = picker(FEATURE, MAIN);
        model.update(Command.MOVE_DOWN);
        mark(model);
        assertTrue(branches(model).marked().isEmpty());
        assertEquals(
                "main is the default branch: gh-luna does not delete it",
                branches(model).failure().orElseThrow());
    }

    @Test
    void capitalUProposesToUpdateTheDefaultBranchWithoutLeavingTheCurrentOne() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 3, 0));

        model.update(Command.UPDATE_DEFAULT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(RepoOperation.UPDATE_DEFAULT), model.state().open().proposed());

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.UPDATE_DEFAULT, run.operation());
        assertEquals("main", run.defaultBranch());
    }

    @Test
    void capitalUOnTheDefaultBranchIsTheUsualUpdate() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 0, 2, 0, 0));
        model.update(Command.UPDATE_DEFAULT);
        assertEquals(Optional.of(RepoOperation.UPDATE), model.state().open().proposed());
    }

    @Test
    void capitalBPullsTheCheckedOutFeatureBranch() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 1, 0, 0));

        model.update(Command.PULL_BRANCH);
        assertEquals(Optional.of(RepoOperation.PULL), model.state().open().proposed());

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.PULL, run.operation());
    }

    @Test
    void capitalBOnABranchUpToDateSaysSoAsInformation() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0));
        model.update(Command.PULL_BRANCH);
        assertTrue(model.state().open().proposed().isEmpty());
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertEquals("feature is up to date with origin/feature", note.text());
        assertTrue(note.info(), "up to date is information, not an error");
    }

    @Test
    void capitalBWaitsForChangesToBeCommitted() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 1, 2, 0));
        model.update(Command.PULL_BRANCH);
        assertTrue(model.state().open().proposed().isEmpty());
        assertEquals(
                "2 changed files: commit them (C) or stash them (z) to pull",
                model.state().open().note().orElseThrow().text());
    }

    @Test
    void aBranchInAnotherWorktreeGoesOnlyOnItsRemote() {
        GitBranch side = new GitBranch("side", true, List.of("origin"), false, Optional.of("/work/side"));
        AppModel model = picker(side, MAIN);

        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));

        assertEquals(List.of(List.of(new BranchDeletion("side", false, Optional.of("origin")))), count.choices());
    }

    @Test
    void aBranchOnlyInAnotherWorktreeIsRefusedWithTheCommandToRemoveIt() {
        GitBranch side = new GitBranch("side", true, List.of(), false, Optional.of("/work/side"));
        AppModel model = picker(side, MAIN);

        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertEquals(
                "side is checked out in another worktree: run git worktree remove /work/side first",
                branches(model).failure().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void goneBranchesAreMarkedAllAtOnceThenDeletedTogether() {
        AppModel model = picker(
                new GitBranch("fix/a", true, List.of(), true),
                new GitBranch("fix/b", true, List.of("origin"), true),
                new GitBranch("fresh", true, List.of("origin"), false),
                MAIN);
        type(model, "is:gone");

        model.update(Command.MARK_ALL);
        assertEquals(List.of("fix/a", "fix/b"), branches(model).marked());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", branches(model).filter());
        assertEquals(List.of("fix/a", "fix/b"), branches(model).marked(), "the marks outlive the filter");

        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));
        assertEquals(
                List.of(
                        List.of(
                                new BranchDeletion("fix/a", true, Optional.empty()),
                                new BranchDeletion("fix/b", true, Optional.empty())),
                        List.of(new BranchDeletion("fix/b", false, Optional.of("origin"))),
                        List.of(
                                new BranchDeletion("fix/a", true, Optional.empty()),
                                new BranchDeletion("fix/b", true, Optional.of("origin")))),
                count.choices());
    }

    @Test
    void markAllSkipsTheDefaultBranchAndUnmarksWhenEverythingShownIsMarked() {
        AppModel model = picker(FEATURE, MAIN, GitBranch.local("solo"));

        model.update(Command.MARK_ALL);
        assertEquals(List.of("feature", "solo"), branches(model).marked());

        model.update(Command.MARK_ALL);
        assertEquals(List.of(), branches(model).marked());
    }

    @Test
    void markAllSaysWhyWhenNothingShownCanBeMarked() {
        AppModel model = picker(FEATURE, MAIN);
        type(model, "remote:origin -is:gone");

        model.update(Command.MARK_ALL);

        assertEquals(List.of(), branches(model).marked());
        assertEquals(
                "main is the default branch: gh-luna does not delete it",
                branches(model).failure().orElseThrow());
    }

    @Test
    void spaceAfterAQualifierStartsTheNextWordAndMarksOtherwise() {
        AppModel model = picker(
                new GitBranch("fix/a", true, List.of(), true), new GitBranch("other", true, List.of(), true), MAIN);
        type(model, "is:gone fix");
        assertEquals("is:gone fix", branches(model).filter());
        assertEquals(List.of(), branches(model).marked());

        type(model, " ");
        assertEquals("is:gone fix", branches(model).filter());
        assertEquals(List.of("fix/a"), branches(model).marked());
    }

    @Test
    void tabCompletesARemoteTheBranchesName() {
        AppModel model = picker(FEATURE, new GitBranch("main", true, List.of("origin", "upstream"), false));
        type(model, "-rem");

        model.update(Command.COMPLETE);
        assertEquals("-remote:", branches(model).filter());

        type(model, "u");
        model.update(Command.COMPLETE);
        assertEquals("-remote:upstream ", branches(model).filter());
        assertEquals(
                List.of("feature"),
                branches(model).shown().stream().map(GitBranch::name).toList());
    }
}
