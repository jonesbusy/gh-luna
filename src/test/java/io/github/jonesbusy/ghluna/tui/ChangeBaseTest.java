package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.StackPlace;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * On a pull request, B opens the base popup: the branches of the repository, filtered as typed. Enter only proposes the
 * new base, naming both branches, and a second Enter sends it. Everything compared with the base is read again.
 */
class ChangeBaseTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final BranchClient.BranchPage BRANCHES = new BranchClient.BranchPage(
            List.of(
                    new Branch("main", Optional.of(new Branch.Gap(0, 0))),
                    new Branch("release-1.x", Optional.of(new Branch.Gap(2, 14))),
                    new Branch("release-2.x", Optional.of(new Branch.Gap(1, 3))),
                    new Branch("feature", Optional.of(new Branch.Gap(4, 0)))),
            false);

    private static AppModel pullWith(PullRequest pull) {
        return PullFixtures.openPull(PullFixtures.detail(pull));
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static PullPopup.Base popup(AppModel model) {
        return (PullPopup.Base) model.state().detailPopup().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    /** B on an open pull request, with the branches GitHub answers. */
    static AppModel withBranches() {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.PULL_BRANCH));
        model.onGitHubBranches(load.requestId(), BRANCHES);
        return model;
    }

    /** The base popup with release-1.x proposed, waiting behind the confirmation. */
    static AppModel proposed() {
        AppModel model = withBranches();
        type(model, "release-1");
        model.update(Command.OPEN);
        return model;
    }

    @Test
    void bReadsTheBranchesOfTheRepositoryAndTheCursorSkipsTheCurrentBase() {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.PULL_BRANCH));
        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertTrue(model.state().filtering(), "the keys type the filter");
        assertTrue(frame(model).contains("Asking GitHub for the branches"), frame(model));

        model.onGitHubBranches(load.requestId(), BRANCHES);
        assertEquals(Optional.of("release-1.x"), popup(model).chosen());
        String frame = frame(model);
        assertTrue(frame.contains("Base of #42: main"), frame);
        assertTrue(frame.contains("· current"), frame);
    }

    @Test
    void anAnswerForAnotherReadIsDropped() {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.PULL_BRANCH));
        model.onGitHubBranches(load.requestId() + 1000, BRANCHES);
        assertTrue(popup(model).branches().isEmpty());
        model.onGitHubBranchesFailure(load.requestId(), "Server Error");
        assertTrue(frame(model).contains("Server Error"), frame(model));
    }

    @Test
    void typingFiltersAndEnterProposesNamingBothBranches() {
        AppModel model = withBranches();
        type(model, "2.x");
        assertEquals(
                List.of("release-2.x"),
                popup(model).shown().stream().map(Branch::name).toList());
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        type(model, "1");
        model.update(Command.OPEN);

        assertEquals(Optional.of(PullOperation.CHANGE_BASE), detail(model).proposed());
        assertFalse(model.state().filtering(), "the confirmation takes the keys");
        String frame = frame(model);
        assertTrue(frame.contains("Change the base of #42 from main to release-1.x?"), frame);
    }

    @Test
    void aSecondEnterSendsTheChangeAndEverythingComparedWithTheBaseIsReadAgain() {
        AppModel model = proposed();
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CHANGE_BASE, run.operation());
        assertEquals(Optional.of(new PullChange.Base("main", "release-1.x")), run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes while GitHub moves the pull request");

        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.CHANGE_BASE, 42, true, "Moved #42 from main onto release-1.x"));
        Effect.LoadPull load = Effects.find(after, Effect.LoadPull.class);
        assertTrue(load.parts().contains(PullScreen.Part.HEAD), "the base, the merge state and the conflicts");
        assertTrue(load.parts().contains(PullScreen.Part.CHECKS));
        assertTrue(load.parts().contains(PullScreen.Part.LINKED), "GitHub closes issues from the default branch only");
        assertTrue(load.parts().contains(PullScreen.Part.EVENTS));
        assertTrue(frame(model).contains("Moved #42 from main onto release-1.x"), frame(model));
    }

    @Test
    void theHeadReadAfterTheChangeShowsTheNewBaseAndTheChecksAreAskedWithIt() {
        AppModel model = proposed();
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        Effect.LoadPull load = Effects.find(
                model.onPullActionDone(
                        new PullActionResult(run.requestId(), PullOperation.CHANGE_BASE, 42, true, "Moved")),
                Effect.LoadPull.class);
        PullRequest moved = PullFixtures.pull(WorkItem.State.OPEN, false, Optional.empty(), "unknown", false);
        moved = new PullRequest(
                moved.repo(),
                moved.number(),
                moved.title(),
                moved.author(),
                moved.state(),
                moved.draft(),
                "release-1.x",
                moved.head(),
                moved.headSha(),
                moved.mergeable(),
                moved.mergeState(),
                moved.adminAccess(),
                moved.url());
        model.onPullHead(load.requestId(), moved);
        String frame = frame(model);
        assertTrue(frame.contains("feature into release-1.x"), frame);
        assertFalse(frame.contains("feature into main"), frame);
    }

    @Test
    void aRefusalComesBackWithGitHubsReasonAndTheHeadIsReadAgain() {
        AppModel model = proposed();
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(),
                PullOperation.CHANGE_BASE,
                42,
                false,
                "Change base failed: Validation Failed: Proposed base branch 'release-1.x' was not found"));
        assertTrue(Effects.find(after, Effect.LoadPull.class).parts().contains(PullScreen.Part.HEAD));
        assertTrue(frame(model).contains("Proposed base branch"), frame(model));
    }

    @Test
    void aNameNoBranchReadHasIsProposedAsTyped() {
        AppModel model = withBranches();
        type(model, "hotfix/old");
        assertEquals(Optional.of("hotfix/old"), popup(model).typedName());
        assertTrue(frame(model).contains("enter proposes it as typed"), frame(model));
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.CHANGE_BASE), detail(model).proposed());
        assertEquals(
                Optional.of(new PullChange.Base("main", "hotfix/old")),
                detail(model).change());
    }

    /** B on an open pull request, with {@code page} as GitHub's answer. */
    private static AppModel withPage(BranchClient.BranchPage page) {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.PULL_BRANCH));
        model.onGitHubBranches(load.requestId(), page);
        return model;
    }

    private static BranchClient.BranchPage cut() {
        return new BranchClient.BranchPage(BRANCHES.branches(), BranchClient.BranchPage.Cut.UNREAD);
    }

    @Test
    void aCutListOffersTheNameTypedAfterTheBranchesThatHoldIt() {
        AppModel model = withPage(cut());
        type(model, "release");
        assertEquals(
                List.of("release-1.x", "release-2.x"),
                popup(model).shown().stream().map(Branch::name).toList());
        assertEquals(Optional.of("release"), popup(model).typedName());
        assertEquals(3, popup(model).rows());
        assertEquals(Optional.of("release-1.x"), popup(model).chosen(), "the cursor starts on the first branch");
        assertTrue(frame(model).contains("typed, not among those read"), frame(model));

        model.update(Command.END);
        assertTrue(popup(model).onTyped());
        model.update(Command.MOVE_DOWN);
        assertEquals(2, popup(model).clampedCursor(), "the typed name is the last row");
        model.update(Command.OPEN);
        assertEquals(Optional.of(PullOperation.CHANGE_BASE), detail(model).proposed());
        assertEquals(
                Optional.of(new PullChange.Base("main", "release")),
                detail(model).change());
    }

    @Test
    void theBranchNamedExactlyAsTypedComesFirstAndACutListThenOffersNoTypedRow() {
        BranchClient.BranchPage page = new BranchClient.BranchPage(
                List.of(
                        new Branch("release-old", Optional.empty()),
                        new Branch("main", Optional.empty()),
                        new Branch("release", Optional.empty())),
                BranchClient.BranchPage.Cut.OLDER);
        AppModel model = withPage(page);
        type(model, "release");
        assertEquals(
                List.of("release", "release-old"),
                popup(model).shown().stream().map(Branch::name).toList());
        assertEquals(Optional.empty(), popup(model).typedName(), "a branch read has that name");
        assertEquals(2, popup(model).rows());
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new PullChange.Base("main", "release")),
                detail(model).change());
    }

    @Test
    void aCompleteListOffersNoNameGitHubDoesNotHaveBesideTheBranchesItHas() {
        AppModel model = withBranches();
        type(model, "release");
        assertEquals(Optional.empty(), popup(model).typedName());
        assertEquals(2, popup(model).rows());
        model.update(Command.END);
        model.update(Command.MOVE_DOWN);
        assertEquals(Optional.of("release-2.x"), popup(model).chosen());
        assertFalse(frame(model).contains("typed, not among those read"), frame(model));
    }

    @Test
    void typedRowInACutList80x24() throws IOException {
        AppModel model = withPage(cut());
        type(model, "release");
        model.update(Command.END);
        ScreensGoldenTest.assertGolden("pull-base-typed-80x24.txt", model, 80, 24);
    }

    @Test
    void aSpaceIsNoPartOfABranchName() {
        AppModel model = withBranches();
        type(model, "rel ease");
        assertEquals("release", popup(model).filter());
    }

    @Test
    void theCurrentBaseAndTheHeadBranchAreRefusedWithTheReason() {
        AppModel model = withBranches();
        model.update(Command.HOME);
        model.update(Command.OPEN);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(
                "#42 is already based on main",
                detail(model).note().orElseThrow().text());

        AppModel own = pullWith(PullFixtures.clean().withHeadRepo(Optional.of(PullFixtures.GH_LUNA)));
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, own.update(Command.PULL_BRANCH));
        own.onGitHubBranches(load.requestId(), BRANCHES);
        type(own, "feature");
        own.update(Command.OPEN);
        assertTrue(detail(own).proposed().isEmpty());
        assertEquals(
                "feature is the head branch of #42: choose another base",
                detail(own).note().orElseThrow().text());
    }

    @Test
    void escOnTheProposalGoesBackToThePopupThenClearsTheFilterThenCloses() {
        AppModel model = proposed();
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals("release-1", popup(model).filter());
        assertEquals(KeyMap.BASE_PICK_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", popup(model).filter());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("B", "base")));
    }

    @Test
    void aClosedMergedOrStackedPullRequestIsRefusedBeforeAnyRead() {
        AppModel merged = pullWith(PullFixtures.pull(WorkItem.State.MERGED, false, Optional.of(true), "clean", false));
        assertEquals(Effect.NONE, merged.update(Command.PULL_BRANCH));
        assertTrue(detail(merged).popup().isEmpty());
        assertEquals(
                "GitHub changes the base of open pull requests only: #42 is merged",
                detail(merged).note().orElseThrow().text());
        assertFalse(AppView.hintsFor(merged.state()).contains(new KeyMap.Hint("B", "base")));

        AppModel closed = pullWith(PullFixtures.pull(WorkItem.State.CLOSED, false, Optional.empty(), "unknown", false));
        assertEquals(Effect.NONE, closed.update(Command.PULL_BRANCH));
        assertEquals(
                "GitHub changes the base of open pull requests only: #42 is closed",
                detail(closed).note().orElseThrow().text());

        AppModel stacked = pullWith(PullFixtures.clean().withStack(Optional.of(new StackPlace(397, 3, 5, "main"))));
        assertEquals(Effect.NONE, stacked.update(Command.PULL_BRANCH));
        assertEquals(
                "#42 is in stack #397, which sets its base: change it with gh stack or on GitHub",
                detail(stacked).note().orElseThrow().text());
    }

    @Test
    void lineCommentsKeptForAReviewAreSentOrDroppedFirst() {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadDiff load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        model.onDiff(
                load.requestId(),
                List.of(new FileDiff(
                        "README.md", "", "modified", 1, 0, Optional.of("@@ -1,1 +1,2 @@\n # App\n+More"))));
        model.onReviewThreads(load.threadsId(), List.of());
        PullPopup.Diff diff = (PullPopup.Diff) model.state().detailPopup().orElseThrow();
        DiffText.Layout layout = DiffText.layout(diff, AppView.readerTextWidth(80), true);
        int row = IntStream.range(0, layout.rows().size())
                .filter(index -> layout.anchorAt(index).isPresent())
                .findFirst()
                .orElseThrow();
        for (int index = 0; index < row; index++) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
        model.update(Command.CHANGE_SCOPE, 10, 80, 24);
        model.update(Command.NEXT_TAB);
        type(model, "Why?");
        model.update(Command.SAVE, 10, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                1, model.state().open().work().pull().orElseThrow().pending().size());

        assertEquals(Effect.NONE, model.update(Command.PULL_BRANCH));
        assertTrue(detail(model).popup().isEmpty());
        assertTrue(detail(model).note().orElseThrow().text().startsWith("Send your review with w"));
        assertFalse(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("B", "base")));
    }

    @Test
    void anIssueRefusesABaseChange() {
        assertEquals(
                Optional.of("Change base is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.CHANGE_BASE, Optional.empty()));
    }

    @Test
    void theHelpNamesTheKey() {
        assertTrue(KeyMap.matching("base").stream()
                .flatMap(section -> section.hints().stream())
                .anyMatch(hint -> hint.key().contains("B")));
    }

    @Test
    void basePopup80x24() throws IOException {
        ScreensGoldenTest.assertGolden("pull-base-80x24.txt", withBranches(), 80, 24);
    }

    @Test
    void baseConfirmation80x24() throws IOException {
        ScreensGoldenTest.assertGolden("pull-base-confirm-80x24.txt", proposed(), 80, 24);
    }

    @Test
    void manyBranches80x24() throws IOException {
        AppModel model = pullWith(PullFixtures.clean());
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.PULL_BRANCH));
        model.onGitHubBranches(
                load.requestId(), new BranchClient.BranchPage(BRANCHES.branches(), BranchClient.BranchPage.Cut.UNREAD));
        ScreensGoldenTest.assertGolden("pull-base-many-80x24.txt", model, 80, 24);
    }
}
