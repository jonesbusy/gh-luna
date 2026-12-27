package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** An answer that comes while the user works in a popup neither moves the cursor to another row nor gets lost. */
class PopupKeepsPlaceTest {

    private static final GitStash FIRST = stash(0, "first");
    private static final GitStash SECOND = stash(1, "second");

    private static GitStash stash(int index, String message) {
        return new GitStash("stash@{" + index + "}", Optional.of("main"), message, Optional.empty());
    }

    private static <T extends RepoPopup> T popup(AppModel model, Class<T> kind) {
        return assertInstanceOf(kind, model.state().repoPopup().orElseThrow());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(point -> model.update(new Action.Type(point)));
    }

    private static List<Commit> commits(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(index -> new Commit("%07dabcdef".formatted(index), "Change " + index, "alice", TestClock.NOW))
                .toList();
    }

    private static GitStatus changed(int files) {
        return new GitStatus("main", Optional.of("origin/main"), 0, 0, files, 0);
    }

    private static AppModel withHistory(boolean more) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory load = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.onHistory(load.requestId(), new CommitClient.CommitPage(commits(0, 3), more));
        return model;
    }

    @Test
    void aPageOfTheHistoryLostBehindAPickerIsAskedAgain() {
        AppModel model = withHistory(true);
        Effect.LoadHistory older = (Effect.LoadHistory) model.update(Command.END);
        model.update(Command.BRANCHES);
        model.onHistory(older.requestId(), new CommitClient.CommitPage(commits(3, 2), false));

        Effect.LoadHistory again = Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.LoadHistory.class);
        assertEquals(2, again.page());
        model.onHistory(again.requestId(), new CommitClient.CommitPage(commits(3, 2), false));

        assertEquals(
                commits(0, 5),
                popup(model, RepoPopup.History.class).commits().commits().orElseThrow());
    }

    @Test
    void theFirstPageOfTheHistoryLostBehindTheTagsIsAskedAgain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.HISTORY);
        model.update(Command.TAGS);

        Effect.LoadHistory again = Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.LoadHistory.class);

        assertEquals(1, again.page());
    }

    @Test
    void aComparisonLostBehindAPickerIsAskedAgain() {
        AppModel model = withHistory(false);
        Effect pick = model.update(Command.CHANGE_SCOPE);
        model.onGitHubBranches(
                Effects.find(pick, Effect.LoadGitHubBranches.class).requestId(),
                new BranchClient.BranchPage(List.of(new Branch("dev", Optional.empty())), false));
        Effect.LoadCompare compare = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.OPEN));
        model.update(Command.BRANCHES);
        model.onComparison(
                compare.requestId(),
                new Comparison(Comparison.Status.DIVERGED, 1, 0, 1, "sha", commits(0, 1), List.of()));

        Effect.LoadCompare again = assertInstanceOf(Effect.LoadCompare.class, model.update(Command.CLOSE_OVERLAY));

        assertEquals("dev", again.base());
    }

    @Test
    void afterAStashThePopupNoLongerOffersToStashAndStaysOnItsStash() {
        AppModel model = CloneFixtures.insideAClone(changed(3));
        Effect.ReadClone read = (Effect.ReadClone) model.update(Command.LOCK);
        model.onStashes(read.requestId(), List.of(FIRST, SECOND));
        model.update(Command.END);
        assertEquals(Optional.of(SECOND), popup(model, RepoPopup.Stashes.class).selected());

        model.onGitStatus(model.state().open().requestId(), CloneFixtures.clean());
        assertFalse(popup(model, RepoPopup.Stashes.class).offersStash());
        assertEquals(Optional.of(SECOND), popup(model, RepoPopup.Stashes.class).selected());

        model.onGitStatus(model.state().open().requestId(), changed(1));
        assertTrue(popup(model, RepoPopup.Stashes.class).offersStash());
        assertEquals(Optional.of(SECOND), popup(model, RepoPopup.Stashes.class).selected());
    }

    private static final GitBranch A = GitBranch.local("a-done");
    private static final GitBranch B = GitBranch.local("b-wip");
    private static final GitBranch C = GitBranch.local("c-wip");

    private static BranchPull merged(GitBranch branch) {
        return new BranchPull(
                branch.name(),
                PullFixtures.GH_LUNA,
                7,
                "Work",
                WorkItem.State.MERGED,
                "main",
                "abc",
                "octocat",
                Instant.EPOCH);
    }

    private static Effect.LoadBranchPulls picking(AppModel model) {
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        return (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(A, B, C));
    }

    @Test
    void thePullRequestsOfTheBranchesLeaveTheCursorOnItsBranch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranchPulls ask = picking(model);
        type(model, "-pr:merged");
        model.update(Command.MOVE_DOWN);
        assertEquals(Optional.of(B), popup(model, RepoPopup.Branches.class).selected());

        model.onBranchPulls(ask.requestId(), ask.branches(), List.of(merged(A)));

        assertEquals(Optional.of(B), popup(model, RepoPopup.Branches.class).selected());
    }

    @Test
    void aDeletionKeepsTheFilterAndThePullRequestsAnsweredMeanwhile() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranchPulls ask = picking(model);
        type(model, "wip");
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0));
        model.update(Command.OPEN);
        Effect.Run run = (Effect.Run) model.update(Command.OPEN);
        model.onBranchPulls(ask.requestId(), ask.branches(), List.of(merged(C)));

        Effect after = model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.DELETE_BRANCH, true, "Deleted b-wip.", Optional.empty()));
        model.onBranches(Effects.find(after, Effect.LoadBranches.class).requestId(), List.of(A, C));

        RepoPopup.Branches branches = popup(model, RepoPopup.Branches.class);
        assertFalse(branches.pulls().reading());
        assertEquals(7, branches.pull(C).orElseThrow().number());
        assertEquals("wip", branches.filter());
        assertEquals(List.of(C), branches.shown());
    }

    @Test
    void aFilterThatNamedOnlyTheDeletedBranchIsCleared() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        picking(model);
        type(model, "a-done");
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0));
        model.update(Command.OPEN);
        Effect.Run run = (Effect.Run) model.update(Command.OPEN);

        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.DELETE_BRANCH, true, "Deleted a-done.", Optional.empty()));

        assertEquals("", popup(model, RepoPopup.Branches.class).filter(), "else Enter would create it again");
    }

    @Test
    void aNameTypedBeforeGitHubsBranchesArriveSelectsItsFirstMatch() {
        AppModel model = withHistory(false);
        Effect.LoadGitHubBranches load = (Effect.LoadGitHubBranches) model.update(Command.BRANCHES);
        type(model, "fix");

        model.onGitHubBranches(
                load.requestId(),
                new BranchClient.BranchPage(
                        List.of(
                                new Branch("fix/a", Optional.empty()),
                                new Branch("fix/b", Optional.empty()),
                                new Branch("main", Optional.empty())),
                        false));

        assertEquals(
                Optional.of("fix/a"),
                popup(model, RepoPopup.GitHubBranches.class).selected().map(Branch::name));
    }

    @Test
    void theTagsReadAgainLeaveTheCursorWhereTheUserMovedIt() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadTags load = (Effect.LoadTags) model.update(Command.TAGS);
        Tag.Local local = new Tag.Local(
                List.of(
                        Tag.onGitHub("v3", "3333333", Optional.of(TestClock.NOW), false),
                        Tag.onGitHub("v2", "2222222", Optional.of(TestClock.NOW), false),
                        Tag.onGitHub("v1", "1111111", Optional.of(TestClock.NOW), false)),
                "origin",
                Optional.empty());
        model.onLocalTags(load.requestId(), local);
        RepoPopup.Tags read = popup(model, RepoPopup.Tags.class);

        RepoPopup.Tags moved = read.reading(9, "v3", new AppState.OpenRepo.Note(true, "Pushed"))
                .moved(1)
                .withLocal(local);

        assertEquals("v2", moved.selected().orElseThrow().name());
    }

    private static Check check(String name, Check.Outcome outcome, long id) {
        return new Check(name, outcome, "", "", Optional.empty(), Optional.of(id), Optional.empty());
    }

    @Test
    void theChecksReadAgainKeepTheCursorOnItsCheck() {
        AppModel model = PullFixtures.openPull(new PullDetail(
                PullFixtures.clean(),
                List.of(),
                List.of(),
                new PullDetail.Checks(
                        List.of(check("build", Check.Outcome.FAILING, 1), check("lint", Check.Outcome.FAILING, 2)),
                        Optional.empty())));
        model.update(Command.CHECKS);
        assertInstanceOf(PullPopup.Checks.class, model.state().detailPopup().orElseThrow());
        Effect.LoadPull again = Effects.find(model.update(Command.REFRESH), Effect.LoadPull.class);

        model.onPullChecks(
                again.requestId(),
                42,
                new PullDetail.Checks(
                        List.of(check("lint", Check.Outcome.FAILING, 2), check("build", Check.Outcome.PENDING, 3)),
                        Optional.empty()));

        PullPopup.Checks checks = (PullPopup.Checks) model.state().detailPopup().orElseThrow();
        assertEquals(1, checks.cursor(), "build was run again under a new id");
    }

    @Test
    void theDiffOfTheCloneIsReadAgainAfterAFileOpenedFromItWasEdited() {
        FileDiff file = new FileDiff("README.md", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new"));
        AppModel model = CloneFixtures.insideAClone(changed(1));
        Effect.LoadLocalDiff load = assertInstanceOf(Effect.LoadLocalDiff.class, model.update(Command.VIEW_DIFF));
        model.onLocalDiff(load.requestId(), List.of(file));
        model.update(Command.END);
        int cursor = popup(model, RepoPopup.Changes.class).diff().cursor();
        assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty());

        Effect.LoadLocalDiff again = assertInstanceOf(Effect.LoadLocalDiff.class, model.update(Command.CLOSE_OVERLAY));
        assertEquals(
                Optional.of(List.of(file)),
                popup(model, RepoPopup.Changes.class).diff().files(),
                "the old diff stays until git answers");
        FileDiff edited = new FileDiff("README.md", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+newer"));
        model.onLocalDiff(again.requestId(), List.of(edited));

        PullPopup.Diff diff = popup(model, RepoPopup.Changes.class).diff();
        assertEquals(Optional.of(List.of(edited)), diff.files());
        assertEquals(cursor, diff.cursor());
    }

    @Test
    void theTextSearchRunsAgainAfterAFileOpenedFromItWasEdited() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.COPILOT);
        type(model, "todo");
        Effect.SearchFiles search = assertInstanceOf(Effect.SearchFiles.class, model.update(Command.OPEN));
        GrepMatch one = new GrepMatch("README.md", 1, "todo");
        GrepMatch two = new GrepMatch("README.md", 2, "todo two");
        model.onSearch(search.requestId(), new GrepMatch.Found(List.of(one, two), false));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        model.onEdited(CloneFixtures.CLONE, "README.md", Optional.empty());

        Effect.SearchFiles again = assertInstanceOf(Effect.SearchFiles.class, model.update(Command.CLOSE_OVERLAY));
        assertEquals("todo", again.text());
        model.onSearch(again.requestId(), new GrepMatch.Found(List.of(one, two), false));

        assertEquals(Optional.of(two), popup(model, RepoPopup.Search.class).selected());
    }
}
