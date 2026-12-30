package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.PullDraft;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** On the overview of a clone: a new branch, a commit of the marked files, a push, then a new pull request. */
class LocalGitFlowTest {

    private static final RepoRef PARENT = new RepoRef("upstream", "gh-luna");

    /** On feat/x, with README.md changed and src/App.java new. */
    static GitStatus changed() {
        return GitStatus.parse(List.of(
                "# branch.head feat/x",
                "# branch.upstream origin/feat/x",
                "# branch.ab +0 -0",
                "1 .M N... 100644 100644 100644 abc abc README.md",
                "? src/App.java"));
    }

    /** On feat/x, pushed with every commit. */
    static GitStatus pushed() {
        return new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 0, 0);
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static AppState.OpenRepo open(AppModel model) {
        return model.state().open();
    }

    @Test
    void aNewBranchIsProposedFromTheTypedName() {
        AppModel model = CloneFixtures.insideAClone(changed());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(load.requestId(), CloneFixtures.branches("feat/x", "main"));
        type(model, "feat/new");
        RepoPopup.Branches branches =
                (RepoPopup.Branches) model.state().repoPopup().orElseThrow();
        assertTrue(branches.onNew(), "no branch matches: the cursor is on the new one");
        model.update(Command.OPEN);
        assertEquals(Optional.of(RepoOperation.CREATE_BRANCH), open(model).proposed());

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.CREATE_BRANCH, run.operation());
        assertEquals(Optional.of("feat/new"), run.branch());
    }

    @Test
    void discardFolderOnlyAfterConfirmation() throws Exception {
        AppModel model = CloneFixtures.insideAClone(changed());
        model.update(Command.MARK);
        model.update(Command.DELETE);
        ScreensGoldenTest.assertGolden("discard-80x20.txt", model, 80, 20);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        model.update(Command.DELETE);
        Effect.Discard run = assertInstanceOf(Effect.Discard.class, model.update(Command.OPEN));
        assertEquals(List.of("src/App.java"), run.plan().paths());
        model.onDiscarded(run.requestId(), new AppState.OpenRepo.Note(true, "Discarded"));
        assertTrue(open(model).work().files().marked().isEmpty());
    }

    @Test
    void refuseConflicts() {
        AppModel model = CloneFixtures.insideAClone(GitStatus.parse(
                List.of("# branch.head feat/x", "u UU N... 100644 100644 100644 100644 abc abc abc README.md")));
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertTrue(open(model).note().orElseThrow().text().contains("merge"));
    }

    @Test
    void spaceMarksFilesAndTheCommitTakesThem() {
        AppModel model = CloneFixtures.insideAClone(changed());
        // README.md is the second row, after the src folder
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertEquals(Set.of("README.md"), open(model).work().files().marked());

        model.update(Command.CHECKS);
        RepoPopup.Commit commit = (RepoPopup.Commit) model.state().repoPopup().orElseThrow();
        assertEquals(List.of("README.md"), commit.paths());
        assertTrue(model.state().editingText());

        model.update(Command.SAVE);
        commit = (RepoPopup.Commit) model.state().repoPopup().orElseThrow();
        assertEquals(Optional.of("A commit needs a message"), commit.note());

        type(model, "Fix the readme");
        model.update(Command.NEXT_TAB);
        type(model, "Details");
        model.update(Command.SAVE);
        commit = (RepoPopup.Commit) model.state().repoPopup().orElseThrow();
        assertTrue(commit.proposed());

        Effect.CommitChanges run = assertInstanceOf(Effect.CommitChanges.class, model.update(Command.OPEN));
        assertEquals("Fix the readme\n\nDetails", run.message());
        assertEquals(List.of("README.md"), run.paths());

        Effect reload = model.onCommitted(run.requestId(), "Committed README.md as abc1234.");
        assertEquals(
                new Effect.LoadClone(open(model).requestId(), CloneFixtures.CLONE),
                reload,
                "the clone is read again, GitHub is not asked");
        assertTrue(open(model).progress().busy());
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(open(model).work().files().marked().isEmpty());
        assertEquals(
                "Committed README.md as abc1234.",
                open(model).note().orElseThrow().text());
    }

    @Test
    void withNoMarkTheCommitTakesEveryChangeAndARefusalKeepsTheForm() {
        AppModel model = CloneFixtures.insideAClone(changed());
        model.update(Command.CHECKS);
        type(model, "All");
        model.update(Command.SAVE);
        Effect.CommitChanges run = (Effect.CommitChanges) model.update(Command.OPEN);
        assertEquals(List.of(), run.paths());
        model.onCommitRefused(run.requestId(), "Commit failed: a hook refused it");
        RepoPopup.Commit commit = (RepoPopup.Commit) model.state().repoPopup().orElseThrow();
        assertEquals(Optional.of("Commit failed: a hook refused it"), commit.note());
        assertEquals("All", commit.message().title().text());
    }

    @Test
    void cleanCloneCanAmendOnlyTheMessage() throws Exception {
        AppModel model = CloneFixtures.insideAClone(pushed());
        model.update(Command.CHECKS);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        Effect.LoadHead load = assertInstanceOf(Effect.LoadHead.class, model.update(new Action.Type(' ')));
        model.onAmendHead(
                load.requestId(), new Git.Head("feat/x", "123456789", "Old title", Optional.of("origin/feat/x")));
        model.update(Command.SAVE);
        assertEquals(
                Optional.of("Nothing to amend"),
                ((RepoPopup.Commit) model.state().repoPopup().orElseThrow()).note());
        model.update(Command.NEXT_TAB);
        type(model, " changed");
        model.update(Command.SAVE);
        ScreensGoldenTest.assertGolden("amend-100x24.txt", model, 100, 24);
        Effect.CommitChanges effect = assertInstanceOf(Effect.CommitChanges.class, model.update(Command.OPEN));
        assertTrue(effect.paths().isEmpty());
        assertTrue(effect.amend().isPresent());
    }

    @Test
    void leaseNeedsConfirmation() throws Exception {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 1, 0, 0));
        Effect.CheckLease check = assertInstanceOf(Effect.CheckLease.class, model.update(Command.PUSH));
        Git.Lease lease = new Git.Lease("feat/x", "origin", "new", "old", List.of("1234567 Previous title"));
        model.onLease(check.requestId(), lease);
        ScreensGoldenTest.assertGolden("lease-80x20.txt", model, 80, 20);
        assertEquals(
                lease,
                assertInstanceOf(Effect.ForcePush.class, model.update(Command.OPEN))
                        .lease());
    }

    @Test
    void defaultBranchCannotBeRewritten() {
        AppModel blocked = CloneFixtures.insideAClone(
                new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 1, 0, 0).withBlocked(Set.of("origin")));
        assertEquals(Effect.NONE, blocked.update(Command.PUSH));
        assertTrue(open(blocked).note().isPresent());
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 1, 1, 1, 0));
        assertEquals(Effect.NONE, model.update(Command.PUSH));
        model.update(Command.CHECKS);
        model.update(Command.NEXT_TAB);
        model.update(Command.NEXT_TAB);
        assertEquals(Effect.NONE, model.update(Command.MARK));
        assertTrue(((RepoPopup.Commit) model.state().repoPopup().orElseThrow())
                .note()
                .isPresent());
    }

    @Test
    void capitalPPushesOnTheRepositoryAndShowsTheListElsewhere() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 2, 0, 0, 0));
        model.update(Command.PUSH);
        assertEquals(Optional.of(RepoOperation.PUSH), open(model).proposed());
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.PUSH, run.operation());
    }

    @Test
    void aForkOpensItsPullRequestInTheParent() {
        RepoInfo.Details fork = new RepoInfo.Details(PullFixtures.GH_LUNA, true, Optional.of(PARENT), "main");
        AppModel model = CloneFixtures.insideAClone(pushed(), fork);
        Effect.LoadPullForm load = assertInstanceOf(Effect.LoadPullForm.class, model.update(Command.FORK));
        assertEquals(Optional.of(PARENT), load.parent());

        model.onPullForm(
                load.requestId(),
                List.of(
                        new RepoPopup.NewPull.Target(PARENT, "trunk"),
                        new RepoPopup.NewPull.Target(PullFixtures.GH_LUNA, "main")),
                Optional.of("## Problem\n"),
                Optional.of("Add a key\n\nBody of the commit"));
        RepoPopup.NewPull pull = (RepoPopup.NewPull) model.state().repoPopup().orElseThrow();
        assertEquals("Add a key", pull.message().title().text());
        assertEquals("## Problem", pull.message().body().text().strip(), "the template wins over the commit's body");
        assertEquals("trunk", pull.base().text());
        assertEquals("octocat:feat/x", pull.head());

        model.update(Command.SAVE);
        Effect.CreatePull create = assertInstanceOf(Effect.CreatePull.class, model.update(Command.OPEN));
        assertEquals(PARENT, create.repo());
        assertEquals(new PullDraft("Add a key", "## Problem", "octocat:feat/x", "trunk"), create.draft());

        model.onPullCreated(create.requestId(), PARENT, new PullDraft.Created(5, "https://github.com/x"));
        assertTrue(model.state().repoPopup().isEmpty());
        assertTrue(open(model).note().orElseThrow().text().startsWith("Opened upstream/gh-luna#5"));
    }

    @Test
    void theTargetSwitchesWithTheArrowsAndTheBaseFollows() {
        RepoInfo.Details fork = new RepoInfo.Details(PullFixtures.GH_LUNA, true, Optional.of(PARENT), "main");
        AppModel model = CloneFixtures.insideAClone(pushed(), fork);
        Effect.LoadPullForm load = (Effect.LoadPullForm) model.update(Command.FORK);
        model.onPullForm(
                load.requestId(),
                List.of(
                        new RepoPopup.NewPull.Target(PARENT, "trunk"),
                        new RepoPopup.NewPull.Target(PullFixtures.GH_LUNA, "main")),
                Optional.empty(),
                Optional.of("Add a key"));
        // The title came from the commit, so the form starts on the description: Tab goes to the target
        model.update(Command.NEXT_TAB);
        model.update(Command.UNFOLD);
        RepoPopup.NewPull pull = (RepoPopup.NewPull) model.state().repoPopup().orElseThrow();
        assertEquals(PullFixtures.GH_LUNA, pull.chosen().orElseThrow().repo());
        assertEquals("main", pull.base().text());
        assertEquals("feat/x", pull.head());

        model.update(Command.SAVE);
        Effect.CreatePull create = (Effect.CreatePull) model.update(Command.OPEN);
        model.onPullCreated(create.requestId(), PullFixtures.GH_LUNA, new PullDraft.Created(9, "https://github.com/x"));
        assertEquals(Section.PULLS, open(model).work().section());
        assertEquals(9, open(model).work().pull().orElseThrow().number());
    }

    @Test
    void aNewPullRequestJoinsTheUsersTileAtOnce() {
        RepoInfo.Details fork = new RepoInfo.Details(PullFixtures.GH_LUNA, true, Optional.of(PARENT), "main");
        AppModel model = CloneFixtures.insideAClone(pushed(), fork);
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        // The dashboard read earlier: GitHub's search would not list the new pull request for a while
        long id = model.state().dashboard().requestId();
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboard(id, group, new Items.Ready(List.of()));
            model.onDashboardDone(id, group);
        }
        Effect.LoadPullForm load = (Effect.LoadPullForm) model.update(Command.FORK);
        model.onPullForm(
                load.requestId(),
                List.of(new RepoPopup.NewPull.Target(PARENT, "trunk")),
                Optional.empty(),
                Optional.of("Add a key"));
        model.update(Command.SAVE);
        Effect.CreatePull create = (Effect.CreatePull) model.update(Command.OPEN);

        model.onPullCreated(create.requestId(), PARENT, new PullDraft.Created(5, "https://github.com/x"));

        WorkItem row = model.state().dashboard().rows(Dashboard.Group.MINE).getFirst();
        assertEquals(PARENT, row.repo());
        assertEquals(5, row.number());
        assertEquals("Add a key", row.title());
        assertEquals("octocat", row.author());
    }

    @Test
    void aPullRequestWaitsForThePush() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.empty(), 0, 0, 0, 0));
        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertEquals(
                "feat/x is not on GitHub yet: push it with P first",
                open(model).note().orElseThrow().text());
    }

    @Test
    void gitHubsRefusalStaysInTheForm() {
        AppModel model = CloneFixtures.insideAClone(pushed());
        Effect.LoadPullForm load = (Effect.LoadPullForm) model.update(Command.FORK);
        model.onPullForm(
                load.requestId(),
                List.of(new RepoPopup.NewPull.Target(PullFixtures.GH_LUNA, "main")),
                Optional.empty(),
                Optional.of("Add"));
        model.update(Command.SAVE);
        Effect.CreatePull create = (Effect.CreatePull) model.update(Command.OPEN);
        model.onPullRefused(create.requestId(), "A pull request already exists");
        RepoPopup.NewPull pull = (RepoPopup.NewPull) model.state().repoPopup().orElseThrow();
        assertEquals(Optional.of("A pull request already exists"), pull.note());
        assertTrue(pull.writing());
    }

    private static List<String> bar(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    @Test
    void theBarLeadsWithTheNextGitStep() {
        // Changes and a commit not pushed: commit and push come right after esc, before the other keys
        AppModel model = CloneFixtures.insideAClone(GitStatus.parse(List.of(
                "# branch.head feat/x",
                "# branch.upstream origin/feat/x",
                "# branch.ab +1 -0",
                "1 .M N... 100644 100644 100644 abc abc README.md")));
        assertEquals(
                List.of("C commit all", "P push", ": ask agent", "space mark"),
                bar(model).subList(1, 5));

        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertEquals("C commit 1 marked", bar(model).get(1));
    }

    @Test
    void aPushedBranchOffersAPullRequestUntilOneIsOpen() {
        assertEquals("n pull request", bar(CloneFixtures.insideAClone(pushed())).get(1));
        // The list has #42 open from the branch feature
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0));
        assertTrue(
                bar(model).stream().noneMatch(hint -> hint.startsWith("n ")),
                bar(model).toString());
        model.update(Command.FORK);
        assertEquals(
                "#42 is already open from feature: the pull requests tab has it",
                open(model).note().orElseThrow().text());
    }

    @Test
    void theDefaultBranchDoesNotAdvertiseAPullRequest() {
        RepoInfo.Details fork = new RepoInfo.Details(PullFixtures.GH_LUNA, true, Optional.of(PARENT), "main");
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), fork);
        assertTrue(
                bar(model).stream().noneMatch(hint -> hint.startsWith("n ")),
                bar(model).toString());
        // n still works there: a fork's default branch may go to its parent
        assertInstanceOf(Effect.LoadPullForm.class, model.update(Command.FORK));
    }

    @Test
    void localChangesKeepTheBranchKeyOnTheBar() {
        AppModel model = CloneFixtures.insideAClone(changed());
        assertTrue(bar(model).contains("b branch"), bar(model).toString());
    }
}
