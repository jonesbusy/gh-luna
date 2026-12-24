package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * On the overview of a clone, w resets the branch to its upstream, b switches to another branch, and Enter on a file
 * shows it. Each git change waits for Enter on its confirm line.
 */
class CloneOperationsTest {

    private static AppState.OpenRepo open(AppModel model) {
        return model.state().open();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    @Test
    void wProposesAResetThatNamesWhatItDrops() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 2, 0, 3, 1));
        model.update(Command.RESET);
        assertEquals(Optional.of(RepoOperation.RESET), open(model).proposed());
        String offer = RepoPlan.reset(open(model)).orElseThrow().text();
        assertEquals("Reset to origin/main, dropping 3 changed files and 2 unpushed commits", offer);

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.RESET, run.operation());
        assertEquals(Optional.of(CloneFixtures.CLONE), run.path());
    }

    @Test
    void aResetWithNothingToDropIsRefused() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.RESET);
        assertTrue(open(model).proposed().isEmpty());
        assertEquals(
                "main already matches origin/main: nothing to reset",
                open(model).note().orElseThrow().text());
    }

    @Test
    void aBranchThatIsOnlyBehindIsUpdatedNotReset() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 0, 4, 0, 0));
        model.update(Command.RESET);
        assertTrue(open(model).proposed().isEmpty());
        assertEquals(
                "main is 4 commits behind origin/main: press u to update it",
                open(model).note().orElseThrow().text());
        assertTrue(!RepoPlan.alreadyReset(open(model)));
    }

    @Test
    void aResetNeedsAnUpstream() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("solo", Optional.empty(), 0, 0, 1, 0));
        model.update(Command.RESET);
        assertEquals(
                "solo has no upstream branch to reset to",
                open(model).note().orElseThrow().text());
    }

    @Test
    void bOpensTheBranchPickerAndAsksGitForTheBranches() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = assertInstanceOf(Effect.LoadBranches.class, model.update(Command.BRANCHES));
        assertEquals(CloneFixtures.CLONE, load.checkout());
        assertTrue(model.state().pickingBranch());
    }

    @Test
    void typingFiltersTheBranchesAndEnterProposesTheSwitch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("feature/login", "feature/logout", "main"));
        type(model, "logo");
        RepoPopup.Branches picker =
                (RepoPopup.Branches) model.state().repoPopup().orElseThrow();
        assertEquals(
                List.of("feature/logout"),
                picker.shown().stream().map(GitBranch::name).toList());

        model.update(Command.OPEN);
        assertEquals(Optional.of(RepoOperation.SWITCH_BRANCH), open(model).proposed());
        assertTrue(model.state().repoPopup().isEmpty(), "the picker waits behind the confirm line");

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.SWITCH_BRANCH, run.operation());
        assertEquals(Optional.of("feature/logout"), run.branch());
        assertTrue(open(model).work().popup().isEmpty());
    }

    @Test
    void escOnTheSwitchGoesBackToThePickerThenClearsTheFilterThenCloses() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("dev", "main"));
        type(model, "d");
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(open(model).proposed().isEmpty());
        assertTrue(model.state().pickingBranch());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", ((RepoPopup.Branches) model.state().repoPopup().orElseThrow()).filter());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void theCurrentBranchIsNotProposed() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("main"));
        model.update(Command.OPEN);
        assertTrue(open(model).proposed().isEmpty());
        assertEquals("Already on main", open(model).note().orElseThrow().text());
    }

    @Test
    void localChangesRefuseTheSwitchInThePicker() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 0, 0, 2, 0));
        // The picker opens: a new branch takes the changes along, only a switch refuses them
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("feature", "main"));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(open(model).proposed().isEmpty());
        RepoPopup.Branches branches =
                (RepoPopup.Branches) model.state().repoPopup().orElseThrow();
        assertTrue(branches.failure().orElseThrow().startsWith("2 changed files"));
    }

    @Test
    void anOlderBranchListIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches first = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.BRANCHES);
        model.onBranches(first.requestId(), CloneFixtures.branches("stale"));
        assertTrue(((RepoPopup.Branches) model.state().repoPopup().orElseThrow())
                .branches()
                .isEmpty());
    }

    @Test
    void anotherProposalDropsThePickedBranch() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 0, 0, 0, 0));
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("dev", "main"));
        model.update(Command.OPEN);
        model.update(Command.SYNC_FORK);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void enterOnAFileShowsItAndAsksForItsText() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.MOVE_DOWN);
        Effect effect = model.update(Command.OPEN);
        // README.md is the second row, after the src folder
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, effect);
        assertEquals("README.md", read.path());
        assertEquals(CloneFixtures.CLONE, read.checkout());
        model.onFile(read.requestId(), "line 1\nline 2\n");
        RepoPopup.File file = (RepoPopup.File) model.state().repoPopup().orElseThrow();
        assertEquals(Optional.of("line 1\nline 2\n"), file.text());
    }

    @Test
    void theFileViewerScrollsAndShiftsAndClosesWithEsc() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        // A Markdown file is laid out and has no columns: a plain file shows its lines as they are
        model.onFiles(model.state().open().requestId(), List.of("notes.txt", "src/App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        String text = String.join(
                "\n",
                IntStream.rangeClosed(1, 50)
                        .mapToObj(index -> "line " + index + " of a file with long enough lines to shift")
                        .toList());
        model.onFile(read.requestId(), text);
        model.update(Command.END, 10, 80, 24);
        assertEquals(
                50 - AppView.readerRows(24),
                ((RepoPopup.File) model.state().repoPopup().orElseThrow()).scroll());
        model.update(Command.UNFOLD, 10, 80, 24);
        assertEquals(8, ((RepoPopup.File) model.state().repoPopup().orElseThrow()).column());
        for (int presses = 0; presses < 100; presses++) {
            model.update(Command.UNFOLD, 10, 80, 24);
        }
        int widest = ("line 50 of a file with long enough lines to shift").length();
        assertEquals(
                widest - 1,
                ((RepoPopup.File) model.state().repoPopup().orElseThrow()).column(),
                "the last column stays in view");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void enterOnAFolderStillOpensIt() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(open(model).work().files().expanded().contains("src"));
    }

    @Test
    void aFileThatCannotBeShownSaysWhy() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFileFailure(read.requestId(), "A binary file: nothing to show");
        assertEquals(
                Optional.of("A binary file: nothing to show"),
                ((RepoPopup.File) model.state().repoPopup().orElseThrow()).failure());
    }

    @Test
    void theDiffOnScreenIsReadAgainOnceAnOperationEnds() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 2, 0, 3, 1));
        model.update(Command.RESET);
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        Effect.LoadLocalDiff before = assertInstanceOf(Effect.LoadLocalDiff.class, model.update(Command.VIEW_DIFF));

        Effect after = model.onOperationDone(
                new OperationResult(run.requestId(), RepoOperation.RESET, true, "Reset.", Optional.empty()));

        assertTrue(Effects.find(after, Effect.LoadLocalDiff.class).requestId() > before.requestId());
    }

    @Test
    void aPushKeepsTheBlameOnScreenAndReadsTheRunsOnceLater() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 2, 0, 0, 0));
        model.update(Command.TAB_ACTIONS);
        model.update(Command.TAB_OVERVIEW);
        model.update(Command.PUSH);
        Effect.Run run = Effects.find(model.update(Command.OPEN), Effect.Run.class);
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = Effects.find(model.update(Command.OPEN), Effect.ReadFile.class);
        model.onFile(read.requestId(), "class App {}\n");
        assertInstanceOf(Effect.LoadBlame.class, model.update(Command.BRANCHES));

        Effect after = model.onOperationDone(
                new OperationResult(run.requestId(), RepoOperation.PUSH, true, "Pushed.", Optional.empty()));

        RepoPopup.File file =
                assertInstanceOf(RepoPopup.File.class, model.state().repoPopup().orElseThrow());
        assertTrue(file.blaming().isPresent());
        List<Effect.LoadRuns> runs = Effects.flatten(after).stream()
                .filter(Effect.LoadRuns.class::isInstance)
                .map(Effect.LoadRuns.class::cast)
                .toList();
        assertEquals(1, runs.size());
        assertFalse(runs.getFirst().delay().isZero(), "GitHub needs a moment to start them");
    }
}
