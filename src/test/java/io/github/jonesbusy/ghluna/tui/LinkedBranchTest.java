package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.PullCheckout;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchSource;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** b on an issue creates a branch linked to it, and J lists the linked branches and switches to them. */
class LinkedBranchTest {

    private static final RepoRef REPO = PullFixtures.GH_LUNA;
    private static final RepoRef FORK = new RepoRef("alice", "gh-luna");
    private static final BranchSource WRITABLE =
            new BranchSource(REPO, "I7", "main", true, Optional.empty(), true, "octocat");
    private static final BranchSource FORKED =
            new BranchSource(REPO, "I7", "main", false, Optional.of(FORK), false, "alice");
    private static final BranchSource UNFORKED =
            new BranchSource(REPO, "I7", "main", false, Optional.empty(), true, "alice");
    private static final LinkedBranch BRANCH = new LinkedBranch(REPO, "7-crash-on-start");

    private static AppModel issueInAClone(GitStatus status, List<LinkedBranch> branches) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.withOrigin(status));
        model.update(Command.TAB_ISSUES);
        model.update(Command.OPEN);
        return answered(model, branches);
    }

    private static AppModel issueWithoutAClone(List<LinkedBranch> branches) {
        return answered(IssueFixtures.opening(), branches);
    }

    private static AppModel answered(AppModel model, List<LinkedBranch> branches) {
        long id = IssueFixtures.request(model);
        model.onIssueHead(id, IssueFixtures.open());
        model.onIssueComments(id, 7, List.of());
        model.onIssueLinked(id, 7, List.of(), branches);
        model.onIssueEvents(id, 7, List.of());
        return model;
    }

    private static AppModel form(AppModel model, BranchSource source) {
        Effect.LoadBranchSource load = assertInstanceOf(Effect.LoadBranchSource.class, model.update(Command.BRANCHES));
        assertEquals(7, load.number());
        model.onBranchSource(load.requestId(), source);
        return model;
    }

    private static IssueScreen issue(AppModel model) {
        return model.state().open().work().issue().orElseThrow();
    }

    private static PullPopup.LinkBranch popup(AppModel model) {
        return assertInstanceOf(PullPopup.LinkBranch.class, issue(model).popup().orElseThrow());
    }

    private static String note(AppModel model) {
        return issue(model).note().orElseThrow().text();
    }

    private static Stream<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream().flatMap(LinkedBranchTest::flat)
                : Stream.of(effect);
    }

    @Test
    void theBranchIsCreatedOnlyOnceConfirmedThenTheCloneSwitches() throws IOException {
        AppModel model = form(issueInAClone(CloneFixtures.clean(), List.of()), WRITABLE);
        ScreensGoldenTest.assertGolden("issue-branch-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("issue-branch-60x16.txt", model, 60, 16);

        assertEquals(Effect.NONE, model.update(Command.SAVE), "Ctrl+S only proposes");
        assertEquals(Optional.of(PullOperation.LINK_BRANCH), issue(model).proposed());
        ScreensGoldenTest.assertGolden("issue-branch-confirm-80x24.txt", model, 80, 24);

        Effect.LinkBranch run = assertInstanceOf(Effect.LinkBranch.class, model.update(Command.OPEN));
        assertEquals(new PullChange.LinkBranch(WRITABLE, "7-crash-on-start", "main"), run.change());
        assertEquals(REPO, run.change().target());
        assertEquals(Optional.of(CloneFixtures.CLONE), run.checkout());
        assertEquals(Optional.of("origin"), run.remote());

        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.LINK_BRANCH, 7, true, "Created"));
        assertTrue(flat(after)
                .anyMatch(effect -> effect instanceof Effect.LoadIssue load
                        && load.parts().contains(IssueScreen.Part.LINKED)
                        && load.parts().contains(IssueScreen.Part.EVENTS)));
        assertTrue(flat(after).anyMatch(Effect.LoadClone.class::isInstance), "the overview shows the new branch");
        assertTrue(issue(model).popup().isEmpty());
        assertEquals("Created", note(model));
    }

    @Test
    void theStatusBarOffersBOnceTheIssueIsRead() {
        assertTrue(AppView.hintsFor(issueWithoutAClone(List.of()).state()).contains(new KeyMap.Hint("b", "branch")));
        assertTrue(AppView.hintsFor(IssueFixtures.opening().state()).stream()
                .noneMatch(hint -> hint.key().equals("b")));
    }

    @Test
    void escGoesBackFromTheProposalToTheNameTyped() {
        AppModel model = form(issueInAClone(CloneFixtures.clean(), List.of()), WRITABLE);
        model.update(new Action.Type('x'));
        model.update(new Action.Type(' '));
        assertEquals("7-crash-on-startx", popup(model).name().text(), "a branch name has no space");
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(issue(model).proposed().isEmpty());
        assertEquals("7-crash-on-startx", popup(model).name().text());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(issue(model).popup().isEmpty());
    }

    @Test
    void nothingIsProposedBeforeGitHubAnswersNorWithABadName() {
        AppModel model = issueInAClone(CloneFixtures.clean(), List.of());
        Effect.LoadBranchSource old = assertInstanceOf(Effect.LoadBranchSource.class, model.update(Command.BRANCHES));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(issue(model).proposed().isEmpty());
        model.update(Command.CLOSE_OVERLAY);

        Effect.LoadBranchSource current =
                assertInstanceOf(Effect.LoadBranchSource.class, model.update(Command.BRANCHES));
        model.onBranchSource(old.requestId(), WRITABLE);
        assertTrue(popup(model).source().isEmpty(), "the older answer is dropped");
        model.onBranchSourceFailure(current.requestId(), "Forbidden");
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        model.update(Command.CLOSE_OVERLAY);

        form(model, WRITABLE);
        model.update(new Action.Type('.'));
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        assertEquals(
                Optional.of("Not a branch name: 7-crash-on-start."),
                popup(model).refusal());
    }

    @Test
    void tabPicksTheBaseBranch() throws IOException {
        AppModel model = form(issueInAClone(CloneFixtures.clean(), List.of()), WRITABLE);
        Effect.LoadGitHubBranches load =
                assertInstanceOf(Effect.LoadGitHubBranches.class, model.update(Command.NEXT_TAB));
        assertEquals(REPO, load.repo());
        model.onGitHubBranches(
                load.requestId(),
                new BranchClient.BranchPage(
                        List.of(new Branch("main", Optional.empty()), new Branch("release/1.x", Optional.empty())),
                        false));
        model.update(new Action.Type('r'));
        ScreensGoldenTest.assertGolden("issue-branch-base-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        assertEquals(Optional.of("release/1.x"), popup(model).startsFrom());
        model.update(Command.OPEN);
        Effect.LinkBranch run = assertInstanceOf(Effect.LinkBranch.class, model.update(Command.OPEN));
        assertEquals("release/1.x", run.change().base());
    }

    @Test
    void escInTheBasePickerComesBackToTheName() {
        AppModel model = form(issueInAClone(CloneFixtures.clean(), List.of()), WRITABLE);
        model.update(Command.NEXT_TAB);
        model.update(new Action.Type('z'));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).picking().isPresent(), "the filter is cleared first");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).picking().isEmpty());
        assertEquals(Optional.of("main"), popup(model).startsFrom());
    }

    @Test
    void changedFilesKeepTheCloneWhereItIs() throws IOException {
        AppModel model =
                form(issueInAClone(new GitStatus("main", Optional.of("origin/main"), 0, 0, 2, 0), List.of()), WRITABLE);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("issue-branch-dirty-confirm-80x24.txt", model, 80, 24);
        Effect.LinkBranch run = assertInstanceOf(Effect.LinkBranch.class, model.update(Command.OPEN));
        assertEquals(Optional.empty(), run.checkout());
        assertTrue(
                run.stays().orElseThrow().contains("2 changed files"),
                run.stays().toString());
    }

    @Test
    void withoutWriteAccessTheBranchGoesToTheFork() throws IOException {
        AppModel model = form(issueInAClone(CloneFixtures.clean(), List.of()), FORKED);
        ScreensGoldenTest.assertGolden("issue-branch-fork-80x24.txt", model, 80, 24);
        model.update(Command.OPEN);
        Effect.LinkBranch run = assertInstanceOf(Effect.LinkBranch.class, model.update(Command.OPEN));
        assertEquals(FORK, run.change().target());
        assertEquals(Optional.empty(), run.checkout(), "no remote of the clone is the fork");
        assertTrue(run.stays().orElseThrow().contains("alice/gh-luna"));
    }

    @Test
    void withoutAForkTheConfirmationNamesTheForkItMakes() throws IOException {
        AppModel model = form(issueWithoutAClone(List.of()), UNFORKED);
        model.update(Command.OPEN);
        ScreensGoldenTest.assertGolden("issue-branch-new-fork-confirm-80x24.txt", model, 80, 24);
        Effect.LinkBranch run = assertInstanceOf(Effect.LinkBranch.class, model.update(Command.OPEN));
        assertTrue(run.change().source().needsFork());
        assertEquals(FORK, run.change().target());
        assertTrue(run.stays().orElseThrow().contains("not cloned"));
    }

    @Test
    void aRepositoryThatCannotBeForkedRefuses() {
        AppModel model = form(
                issueWithoutAClone(List.of()),
                new BranchSource(REPO, "I7", "main", false, Optional.empty(), false, "alice"));
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        assertTrue(popup(model).refusal().orElseThrow().contains("cannot be forked"));
    }

    @Test
    void jListsTheLinkedBranchesAndEnterSwitchesTheClone() throws IOException {
        AppModel model = issueInAClone(CloneFixtures.clean(), List.of(BRANCH, new LinkedBranch(FORK, "7-another-way")));
        ScreensGoldenTest.assertGolden("issue-linked-branches-80x24.txt", model, 80, 24);
        model.update(Command.LINKED);
        ScreensGoldenTest.assertGolden("issue-linked-branches-popup-80x24.txt", model, 80, 24);
        assertEquals(
                new Effect.OpenUrl("https://github.com/octocat/gh-luna/tree/7-crash-on-start"),
                model.update(Command.OPEN_BROWSER));

        assertEquals(Effect.NONE, model.update(Command.OPEN), "the switch waits for Enter");
        assertEquals(Optional.of(PullOperation.SWITCH_BRANCH), issue(model).proposed());
        Effect.SwitchBranch run = assertInstanceOf(Effect.SwitchBranch.class, model.update(Command.OPEN));
        assertEquals(new PullCheckout(7, "origin", Optional.of("7-crash-on-start")), run.checkout());
        assertInstanceOf(
                Effect.LoadClone.class,
                model.onIssueActionDone(
                        new PullActionResult(run.requestId(), PullOperation.SWITCH_BRANCH, 7, true, "On it")));
    }

    @Test
    void changedFilesRefuseTheSwitch() {
        AppModel model = issueInAClone(new GitStatus("main", Optional.of("origin/main"), 0, 0, 1, 0), List.of(BRANCH));
        model.update(Command.LINKED);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(issue(model).proposed().isEmpty());
        assertTrue(note(model).contains("1 changed file"), note(model));
    }

    @Test
    void withoutACloneTheRepositoryOpensOnTheBranchAndEscComesBack() {
        AppModel model = issueWithoutAClone(List.of(BRANCH));
        model.update(Command.LINKED);
        Effect opened = model.update(Command.OPEN);
        assertTrue(flat(opened)
                .anyMatch(effect -> effect instanceof Effect.LoadRemoteFiles files
                        && files.repo().equals(REPO)
                        && files.branch().equals(Optional.of("7-crash-on-start"))));
        assertTrue(!model.state().issueOpen());
        assertTrue(AppView.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals("esc") && hint.label().contains("back")));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().issueOpen());
        assertEquals(7, issue(model).number());
    }
}
