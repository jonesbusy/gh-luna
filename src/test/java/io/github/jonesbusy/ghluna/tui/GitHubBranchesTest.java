package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.PullDraft;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The branches on GitHub, to choose the one whose commits the history lists, cloned or not, or the one whose files the
 * overview of a repository that is not cloned shows.
 */
class GitHubBranchesTest {

    private static final BranchClient.BranchPage PAGE = new BranchClient.BranchPage(
            List.of(
                    new Branch("feat/picker", Optional.of(new Branch.Gap(3, 1))),
                    new Branch(
                            "main",
                            Optional.of(new Branch.Gap(0, 0)),
                            Optional.of(new Branch.Protection("main", 2, true, true, true, true, false, false))),
                    new Branch("fix/typo", Optional.of(new Branch.Gap(0, 12))),
                    new Branch("docs/old", Optional.of(new Branch.Gap(0, 0))),
                    new Branch("orphan", Optional.empty())),
            true);

    private static RepoPopup popup(AppModel model) {
        return model.state().open().work().popup().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    /** A clone's history of the default branch, then b over it, with the branches read. */
    private static AppModel pickingFromHistory() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory load = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(load.requestId(), new CommitClient.CommitPage(List.of(), false));
        Effect.LoadGitHubBranches branches =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));
        model.onGitHubBranches(branches.requestId(), PAGE);
        return model;
    }

    private static AppModel notCloned() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.onRepoInfo(
                model.state().open().requestId(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        return model;
    }

    @Test
    void bInTheHistoryAsksGitHubForTheBranchesCountedAgainstTheDefaultBranch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.HISTORY);

        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));

        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals("main", load.defaultBranch());
        RepoPopup.GitHubBranches picker = assertInstanceOf(RepoPopup.GitHubBranches.class, popup(model));
        assertTrue(picker.readOnly());
        assertTrue(model.state().filtering(), "letters go to the filter");
    }

    @Test
    void theCursorStartsOnTheBranchTheHistoryShows() {
        AppModel model = pickingFromHistory();

        RepoPopup.GitHubBranches picker = (RepoPopup.GitHubBranches) popup(model);
        assertEquals(Optional.of("main"), picker.selected().map(Branch::name));
    }

    @Test
    void enterListsTheCommitsOfTheChosenBranch() {
        AppModel model = pickingFromHistory();
        type(model, "fix");

        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.OPEN));

        assertEquals("fix/typo", load.branch());
        assertEquals(1, load.page());
        assertEquals(
                "fix/typo",
                assertInstanceOf(RepoPopup.History.class, popup(model)).branch());
    }

    @Test
    void enterOnTheBranchAlreadyShownGoesBackToItsHistoryWithoutReadingItAgain() {
        AppModel model = pickingFromHistory();

        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertEquals(
                "main", assertInstanceOf(RepoPopup.History.class, popup(model)).branch());
    }

    @Test
    void aTypedNameNoBranchReadHasIsListedAsItIs() {
        AppModel model = pickingFromHistory();
        type(model, "release/1.x");

        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.OPEN));

        assertEquals("release/1.x", load.branch());
    }

    @Test
    void escClearsTheFilterThenGoesBackToTheHistory() {
        AppModel model = pickingFromHistory();
        type(model, "fix");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", ((RepoPopup.GitHubBranches) popup(model)).filter());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                "main", assertInstanceOf(RepoPopup.History.class, popup(model)).branch());
    }

    @Test
    void bOnARepositoryNotClonedShowsTheFilesOfTheChosenBranchAndLListsItsCommits() {
        AppModel model = notCloned();

        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.BRANCHES));
        model.onGitHubBranches(load.requestId(), PAGE);
        assertEquals(
                Optional.of("main"),
                ((RepoPopup.GitHubBranches) popup(model)).selected().map(Branch::name),
                "the cursor starts on the branch the overview shows");
        model.update(Command.MOVE_DOWN);

        Effect.LoadRemoteFiles files = assertInstanceOf(Effect.LoadRemoteFiles.class, model.update(Command.OPEN));
        assertEquals(Optional.of("fix/typo"), files.branch());
        assertTrue(model.state().open().work().popup().isEmpty());

        Effect.LoadHistory history = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));
        assertEquals("fix/typo", history.branch());

        AppModel other = notCloned();
        other.update(Command.BRANCHES);
        other.update(Command.CLOSE_OVERLAY);
        assertTrue(other.state().open().work().popup().isEmpty());
    }

    @Test
    void choosingTheDefaultBranchAgainFromTheOverviewReadsTheDefaultBranch() {
        AppModel model = notCloned();
        Effect.LoadGitHubBranches load = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        model.onGitHubBranches(load.requestId(), PAGE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        load = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        model.onGitHubBranches(load.requestId(), PAGE);
        model.update(Command.MOVE_UP);

        Effect.LoadRemoteFiles files = assertInstanceOf(Effect.LoadRemoteFiles.class, model.update(Command.OPEN));

        assertEquals(Optional.empty(), files.branch());
    }

    @Test
    void anAnswerForAnotherReadIsDroppedAndAFailureIsShown() {
        AppModel model = notCloned();
        Effect.LoadGitHubBranches first = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadGitHubBranches second = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);

        model.onGitHubBranches(first.requestId(), PAGE);
        assertTrue(((RepoPopup.GitHubBranches) popup(model)).branches().isEmpty());

        model.onGitHubBranchesFailure(second.requestId(), "Could not resolve to a Repository");
        assertEquals(
                Optional.of("Could not resolve to a Repository"), ((RepoPopup.GitHubBranches) popup(model)).failure());
    }

    @Test
    void aCloneKeepsItsOwnBranchPickerOnB() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        assertInstanceOf(Effect.LoadBranches.class, model.update(Command.BRANCHES));
    }

    @Test
    void githubBranches80x24() throws IOException {
        ScreensGoldenTest.assertGolden("github-branches-80x24.txt", pickingFromHistory(), 80, 24);
    }

    @Test
    void githubBranches60x16() throws IOException {
        AppModel model = notCloned();
        Effect.LoadGitHubBranches load = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        model.onGitHubBranches(load.requestId(), PAGE);
        ScreensGoldenTest.assertGolden("github-branches-60x16.txt", model, 60, 16);
    }

    @Test
    void openBetweenTwoGitHubBranchesOnlyAfterConfirmation() throws IOException {
        AppModel model = notCloned();
        model.update(Command.NEXT_TAB);
        Effect.LoadGitHubBranches load = assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.FORK));
        ScreensGoldenTest.assertGolden("pull-head-loading-80x24.txt", model, 80, 24);
        model.onGitHubBranches(load.requestId(), PAGE);
        type(model, "feat");
        model.update(Command.OPEN);
        assertEquals(Optional.of("main"), ((RepoPopup.GitHubBranches) popup(model)).chosen());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("feat", ((RepoPopup.GitHubBranches) popup(model)).filter());
        model.update(Command.OPEN);
        type(model, "fix");
        Effect.LoadRemotePullForm form = assertInstanceOf(Effect.LoadRemotePullForm.class, model.update(Command.OPEN));
        assertEquals("feat/picker", form.head());
        assertEquals("fix/typo", form.base());
        model.onPullForm(
                form.requestId(),
                List.of(new RepoPopup.NewPull.Target(form.repo(), form.base())),
                Optional.of("## Problem"),
                Optional.of("Add picker\n\nDetails"));
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(((RepoPopup.NewPull) popup(model)).proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((RepoPopup.NewPull) popup(model)).writing());
        model.update(Command.SAVE);
        Effect.CreatePull create = assertInstanceOf(Effect.CreatePull.class, model.update(Command.OPEN));
        assertEquals(PullFixtures.GH_LUNA, create.repo());
        assertEquals(new PullDraft("Add picker", "## Problem", "feat/picker", "fix/typo"), create.draft());
    }

    @Test
    void failedBranchReadClosesOntoPullRequests() throws IOException {
        AppModel model = notCloned();
        model.update(Command.NEXT_TAB);
        Effect.LoadGitHubBranches load = (Effect.LoadGitHubBranches) model.update(Command.FORK);
        model.onGitHubBranchesFailure(load.requestId(), "Branches unavailable");
        ScreensGoldenTest.assertGolden("pull-head-failure-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(Section.PULLS, model.state().open().work().section());
    }

    private static AppModel choosingHead() {
        AppModel model = notCloned();
        model.update(Command.NEXT_TAB);
        Effect.LoadGitHubBranches load = (Effect.LoadGitHubBranches) model.update(Command.FORK);
        model.onGitHubBranches(load.requestId(), PAGE);
        return model;
    }

    @Test
    void pullHead60x16() throws IOException {
        ScreensGoldenTest.assertGolden("pull-head-60x16.txt", choosingHead(), 60, 16);
    }

    @Test
    void pullBase120x24() throws IOException {
        AppModel model = choosingHead();
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("pull-base-120x24.txt", model, 120, 24);
    }
}
