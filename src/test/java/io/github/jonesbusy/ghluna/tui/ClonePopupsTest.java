package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The stash, remotes, worktrees and push target popups on the overview of a clone. */
class ClonePopupsTest {

    private static final Remote ORIGIN = new Remote("origin", "git@github.com:octocat/gh-luna.git");
    private static final Remote FORK = new Remote("me", "git@github.com:me/gh-luna.git");
    private static final GitStash STASH = new GitStash("stash@{0}", Optional.of("main"), "half done", Optional.empty());

    private static AppModel withChanges() {
        return CloneFixtures.insideAClone(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 2, 1));
    }

    private static <T extends RepoPopup> T popup(AppModel model, Class<T> kind) {
        return assertInstanceOf(kind, model.state().repoPopup().orElseThrow());
    }

    private static List<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream()
                        .flatMap(inner -> flat(inner).stream())
                        .toList()
                : List.of(effect);
    }

    private static GitWorktree worktree(String name, Optional<String> locked) {
        return new GitWorktree(
                Path.of("/work/gh-luna.worktrees/" + name),
                Optional.of(name),
                "c".repeat(40),
                false,
                locked,
                Optional.empty());
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(point -> model.update(new Action.Type(point)));
    }

    private static GitStatus remotes(GitStatus status, Set<String> blocked, Remote... remotes) {
        return status.withRemotes(List.of(remotes)).withBlocked(blocked);
    }

    @Test
    void zStashesTheChangesWithAMessageAfterAConfirmation() {
        AppModel model = withChanges();
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.LOCK));
        assertEquals(Effect.CloneList.STASHES, read.list());
        model.onStashes(read.requestId(), List.of(STASH));

        RepoPopup.Stashes stashes = popup(model, RepoPopup.Stashes.class);
        assertTrue(stashes.onNew(), "the first row stashes the 3 changes");
        model.update(Command.OPEN);
        assertTrue(model.state().filtering(), "the message is typed");
        type(model, "wip p");
        // Tab leaves the untracked files out
        model.update(Command.COMPLETE);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new CloneChange.Stash("wip p", false)),
                popup(model, RepoPopup.Stashes.class).list().proposed());
        assertFalse(model.state().filtering());

        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.Stash("wip p", false), change.change());
        assertEquals(CloneFixtures.CLONE, change.checkout());

        Effect done = model.onCloneChanged(change.requestId(), true, "Stashed the changes as stash@{0}.");
        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, done);
        assertTrue(flat(batch).stream().anyMatch(Effect.ReadClone.class::isInstance), "the list is read again");
        assertTrue(flat(batch).stream().anyMatch(Effect.LoadClone.class::isInstance), "and the clone");
        RepoPopup.Stashes after = popup(model, RepoPopup.Stashes.class);
        assertEquals(
                "Stashed the changes as stash@{0}.",
                after.list().note().orElseThrow().text());
        assertEquals(1, after.list().list().size(), "the old list stays until git answers");
    }

    @Test
    void aStashIsShownAppliedPoppedOrDroppedEachAfterAConfirmation() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.LOCK));
        model.onStashes(read.requestId(), List.of(STASH));
        assertFalse(popup(model, RepoPopup.Stashes.class).offersStash(), "a clean clone has nothing to stash");

        Effect.LoadStashDiff diff = assertInstanceOf(Effect.LoadStashDiff.class, model.update(Command.OPEN));
        assertEquals(STASH, diff.stash());
        model.onStashDiff(diff.requestId(), List.of());
        assertTrue(popup(model, RepoPopup.Stashes.class)
                .diff()
                .orElseThrow()
                .files()
                .isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model, RepoPopup.Stashes.class).diff().isEmpty(), "Esc goes back to the stashes");

        model.update(Command.APPROVE);
        assertEquals(
                Optional.of(new CloneChange.ApplyStash(STASH, false)),
                popup(model, RepoPopup.Stashes.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_PICKER);
        assertEquals(
                Optional.of(new CloneChange.ApplyStash(STASH, true)),
                popup(model, RepoPopup.Stashes.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.DELETE);
        assertEquals(
                Optional.of(new CloneChange.DropStash(STASH)),
                popup(model, RepoPopup.Stashes.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void aFailedPopKeepsThePopupWithGitsReason() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.LOCK));
        model.onStashes(read.requestId(), List.of(STASH));
        model.update(Command.SHOW_PICKER);
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));

        model.onCloneChanged(change.requestId(), false, "Not done: conflicts in 1 file, the stash was kept");

        AppState.OpenRepo.Note note =
                popup(model, RepoPopup.Stashes.class).list().note().orElseThrow();
        assertFalse(note.ok());
        assertTrue(note.text().contains("the stash was kept"));
    }

    @Test
    void anAnswerForAPopupNoLongerOpenIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.LOCK));
        model.update(Command.CLOSE_OVERLAY);
        model.onStashes(read.requestId(), List.of(STASH));
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(Effect.NONE, model.onCloneChanged(read.requestId(), true, "late"));
    }

    @Test
    void theRemotesSuggestYourForkAndTheParentAndAddOneAfterAConfirmation() {
        RepoInfo fork = new RepoInfo.Details(
                PullFixtures.GH_LUNA, true, Optional.of(new RepoRef("upstream", "gh-luna")), "main");
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN), fork);
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("someone", "GH_TOKEN", List.of()));

        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        assertEquals(Effect.CloneList.REMOTES, read.list());
        model.onRemotes(read.requestId(), List.of(new GitRemote("origin", ORIGIN.url(), Optional.empty(), false)));

        RepoPopup.Remotes remotes = popup(model, RepoPopup.Remotes.class);
        assertEquals(
                List.of("upstream", "someone"),
                remotes.offered().stream().map(RepoPopup.RemoteSuggestion::name).toList());
        // The clone's remote uses SSH: so do the suggestions
        assertEquals(
                "git@github.com:upstream/gh-luna.git",
                remotes.offered().getFirst().url());

        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().filtering(), "the suggestion fills the form, still editable");
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new CloneChange.AddRemote("upstream", "git@github.com:upstream/gh-luna.git")),
                popup(model, RepoPopup.Remotes.class).list().proposed());
        assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
    }

    @Test
    void aTypedRemoteNeedsAPlainNameAndAnAddress() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN));
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        model.onRemotes(read.requestId(), List.of(new GitRemote("origin", ORIGIN.url(), Optional.empty(), false)));

        model.update(Command.APPROVE);
        type(model, "my fork");
        model.update(Command.OPEN);
        assertTrue(popup(model, RepoPopup.Remotes.class).list().proposed().isEmpty());
        assertFalse(popup(model, RepoPopup.Remotes.class)
                .list()
                .note()
                .orElseThrow()
                .ok());
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.COMPLETE);
        type(model, "https://github.com/me/gh-luna.git");
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new CloneChange.AddRemote("my", "https://github.com/me/gh-luna.git")),
                popup(model, RepoPopup.Remotes.class).list().proposed());
    }

    @Test
    void theRemoteThatNamesTheRepositoryIsNeverRemovedAndAnyRemoteIsBlocked() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN, FORK));
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        GitRemote origin = new GitRemote("origin", ORIGIN.url(), Optional.empty(), false);
        GitRemote me = new GitRemote("me", FORK.url(), Optional.empty(), false);
        model.onRemotes(read.requestId(), List.of(origin, me));

        model.update(Command.DELETE);
        assertTrue(popup(model, RepoPopup.Remotes.class).list().proposed().isEmpty());
        assertEquals(
                "origin names octocat/gh-luna: gh-luna does not remove it",
                popup(model, RepoPopup.Remotes.class)
                        .list()
                        .note()
                        .orElseThrow()
                        .text());

        model.update(Command.CLOSE);
        assertEquals(
                Optional.of(new CloneChange.BlockRemote(origin, true)),
                popup(model, RepoPopup.Remotes.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertEquals(
                Optional.of(new CloneChange.RemoveRemote("me")),
                popup(model, RepoPopup.Remotes.class).list().proposed());
    }

    @Test
    void eRenamesARemoteToOriginOnceOriginIsGone() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN));
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        model.onRemotes(read.requestId(), List.of(new GitRemote("fork", ORIGIN.url(), Optional.empty(), false)));

        model.update(Command.EDIT_TITLE);
        assertTrue(model.state().filtering(), "the new name is typed");
        assertEquals(
                List.of("origin"),
                popup(model, RepoPopup.Remotes.class)
                        .list()
                        .input()
                        .orElseThrow()
                        .values());
        assertEquals(KeyMap.inputHints(), AppView.hintsFor(model.state()));
        model.update(Command.OPEN);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.RenameRemote("fork", "origin"), change.change());

        // The remote that names the repository has another name now: that one is kept from a removal
        Effect.ReadClone again = flat(model.onCloneChanged(change.requestId(), true, "Renamed")).stream()
                .filter(Effect.ReadClone.class::isInstance)
                .map(Effect.ReadClone.class::cast)
                .findFirst()
                .orElseThrow();
        model.onRemotes(again.requestId(), List.of(new GitRemote("origin", ORIGIN.url(), Optional.empty(), false)));
        assertEquals(
                Optional.of("origin"), popup(model, RepoPopup.Remotes.class).named());
    }

    @Test
    void aRenameNeedsAnotherPlainNameNoRemoteHasAndAddingStillAsksForAnAddress() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN, FORK));
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        model.onRemotes(
                read.requestId(),
                List.of(
                        new GitRemote("origin", ORIGIN.url(), Optional.empty(), false),
                        new GitRemote("me", FORK.url(), Optional.empty(), false)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.EDIT_TITLE);

        model.update(Command.OPEN);
        assertRefused(model, "Type another name: it is already me");
        type(model, " x");
        model.update(Command.OPEN);
        assertRefused(model, "Type a name: letters, digits, - _ or .");
        "me x".chars().forEach(_ -> model.update(Command.BACKSPACE));
        type(model, "origin");
        model.update(Command.OPEN);
        assertRefused(model, "The clone already has origin");

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.APPROVE);
        assertEquals(
                List.of("Name", "Address"),
                popup(model, RepoPopup.Remotes.class)
                        .list()
                        .input()
                        .orElseThrow()
                        .labels());
        assertTrue(popup(model, RepoPopup.Remotes.class).renamed().isEmpty());
    }

    private static void assertRefused(AppModel model, String reason) {
        RepoPopup.ListState<GitRemote> list =
                popup(model, RepoPopup.Remotes.class).list();
        assertTrue(list.proposed().isEmpty());
        assertTrue(list.input().isPresent(), "what was typed stays");
        assertEquals(reason, list.note().orElseThrow().text());
    }

    @Test
    void eIsStillEOutsideTheOverviewOfAClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        assertEquals(Effect.NONE, model.update(Command.REMOTES));
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void severalWorktreesAreMarkedAndRemovedTogetherAndTheOneLeftStaysMarked() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        GitWorktree main = new GitWorktree(
                CloneFixtures.CLONE, Optional.of("main"), "a".repeat(40), true, Optional.empty(), Optional.empty());
        GitWorktree one = worktree("one", Optional.empty());
        GitWorktree locked = worktree("locked", Optional.of("in use"));
        GitWorktree two = worktree("two", Optional.empty());
        model.onWorktrees(read.requestId(), List.of(main, one, locked, two), List.of("main", "one", "locked", "two"));

        // Space refuses the main worktree and a locked one, with the reason
        model.update(Command.MARK);
        assertTrue(popup(model, RepoPopup.Worktrees.class)
                .list()
                .note()
                .orElseThrow()
                .text()
                .contains("main worktree"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertTrue(popup(model, RepoPopup.Worktrees.class)
                .list()
                .note()
                .orElseThrow()
                .text()
                .contains("is locked"));
        assertTrue(popup(model, RepoPopup.Worktrees.class).markedWorktrees().isEmpty());

        // Ctrl+A marks the two that can go, and unmarks them when they are all marked
        model.update(Command.MARK_ALL);
        assertEquals(List.of(one, two), popup(model, RepoPopup.Worktrees.class).markedWorktrees());
        model.update(Command.MARK_ALL);
        assertTrue(popup(model, RepoPopup.Worktrees.class).markedWorktrees().isEmpty());

        // Delete proposes the marked ones, once, and Esc takes the proposal back without unmarking
        model.update(Command.MOVE_UP);
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.DELETE);
        assertEquals(
                Optional.of(new CloneChange.RemoveWorktrees(List.of(one, two))),
                popup(model, RepoPopup.Worktrees.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(List.of(one, two), popup(model, RepoPopup.Worktrees.class).markedWorktrees());

        model.update(Command.DELETE);
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.RemoveWorktrees(List.of(one, two)), change.change());
        assertEquals(
                new RepoPopup.Worktrees.Progress(0, 2),
                popup(model, RepoPopup.Worktrees.class).progress().orElseThrow());

        // Progress answers only for the removal that is running
        model.onCloneProgress(change.requestId(), 1, 2);
        model.onCloneProgress(change.requestId() + 99, 2, 2);
        assertEquals(
                new RepoPopup.Worktrees.Progress(1, 2),
                popup(model, RepoPopup.Worktrees.class).progress().orElseThrow());

        // git removed one and left the other: the list is read again, the marks of the removed one go
        Effect reread = model.onCloneChanged(change.requestId(), false, "removed 1 of 2 worktrees, left: two");
        Effect.ReadClone list = flat(reread).stream()
                .filter(Effect.ReadClone.class::isInstance)
                .map(Effect.ReadClone.class::cast)
                .findFirst()
                .orElseThrow();
        assertTrue(popup(model, RepoPopup.Worktrees.class).progress().isEmpty());
        model.onWorktrees(list.requestId(), List.of(main, locked, two), List.of("main", "locked", "two"));
        RepoPopup.Worktrees after = popup(model, RepoPopup.Worktrees.class);
        assertEquals(List.of(two), after.markedWorktrees());
        assertTrue(after.list().note().orElseThrow().text().contains("left: two"));
    }

    @Test
    void aWorktreeIsTheOverviewWhateverTheSpellingOfItsFolder() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        GitWorktree main = new GitWorktree(
                CloneFixtures.CLONE, Optional.of("main"), "a".repeat(40), true, Optional.empty(), Optional.empty());
        GitWorktree here = new GitWorktree(
                CloneFixtures.CLONE.resolve("sub").resolve(".."),
                Optional.of("here"),
                "b".repeat(40),
                false,
                Optional.empty(),
                Optional.empty());
        GitWorktree other = worktree("other", Optional.empty());
        model.onWorktrees(read.requestId(), List.of(main, here, other), List.of("main", "here", "other"));
        RepoPopup.Worktrees popup = popup(model, RepoPopup.Worktrees.class);
        assertTrue(popup.isHere(here));
        assertFalse(popup.isHere(other));
        assertEquals(
                CloneFixtures.CLONE.toAbsolutePath().normalize(), popup.real().get(here.path()));
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertTrue(popup(model, RepoPopup.Worktrees.class)
                .list()
                .note()
                .orElseThrow()
                .text()
                .contains("open another"));
    }

    @Test
    void theArrowsMoveInALineAndInTheBranchFilterWhereDeleteKeepsToTheRow() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        model.onWorktrees(read.requestId(), List.of(), List.of("main"));
        model.update(Command.APPROVE);
        type(model, "fx");
        model.update(Command.FOLD);
        type(model, "i");
        assertEquals(
                "fix",
                popup(model, RepoPopup.Worktrees.class)
                        .list()
                        .input()
                        .orElseThrow()
                        .value(0));

        AppModel picking = CloneFixtures.insideAClone(CloneFixtures.clean());
        picking.update(Command.BRANCHES);
        type(picking, "fx");
        picking.update(Command.FOLD);
        picking.update(Command.DELETE);
        assertEquals("fx", popup(picking, RepoPopup.Branches.class).filter());
        type(picking, "i");
        assertEquals("fix", popup(picking, RepoPopup.Branches.class).filter());
    }

    @Test
    void backspaceInAnEmptyLineOfAClonePopupErasesNothing() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        model.onWorktrees(read.requestId(), List.of(), List.of("main"));
        model.update(Command.APPROVE);
        assertEquals(Effect.NONE, model.update(Command.BACKSPACE));
        type(model, "a\uD83D\uDE80");
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        RepoPopup.LineInput branch =
                popup(model, RepoPopup.Worktrees.class).list().input().orElseThrow();
        assertEquals("", branch.value(0), "the emoji goes in one press, then the letter, then nothing");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        AppModel stashing = withChanges();
        read = assertInstanceOf(Effect.ReadClone.class, stashing.update(Command.LOCK));
        stashing.onStashes(read.requestId(), List.of());
        stashing.update(Command.OPEN);
        stashing.update(Command.BACKSPACE);
        assertEquals(
                "",
                popup(stashing, RepoPopup.Stashes.class)
                        .list()
                        .input()
                        .orElseThrow()
                        .value(0));

        AppModel adding = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN));
        read = assertInstanceOf(Effect.ReadClone.class, adding.update(Command.REMOTES));
        adding.onRemotes(read.requestId(), List.of());
        adding.update(Command.APPROVE);
        adding.update(Command.BACKSPACE);
        adding.update(Command.COMPLETE);
        adding.update(Command.BACKSPACE);
        assertTrue(popup(adding, RepoPopup.Remotes.class).list().input().isPresent());
    }

    @Test
    void aWorktreeIsAddedInTheFolderOfItsCloneOpenedAndRemoved() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        assertEquals(Effect.CloneList.WORKTREES, read.list());
        GitWorktree main = new GitWorktree(
                CloneFixtures.CLONE, Optional.of("main"), "a".repeat(40), true, Optional.empty(), Optional.empty());
        Path other = Path.of("/work/gh-luna.worktrees/feat-y");
        GitWorktree side = new GitWorktree(
                other, Optional.of("feat/y"), "b".repeat(40), false, Optional.empty(), Optional.empty());
        model.onWorktrees(read.requestId(), List.of(main, side), List.of("main", "feat/y", "feat/zed"));

        model.update(Command.APPROVE);
        type(model, "feat/z");
        model.update(Command.COMPLETE);
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(new CloneChange.AddWorktree(
                        new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees"))
                                .of(CloneFixtures.CLONE)
                                .resolve("feat-zed"),
                        "feat/zed",
                        false)),
                popup(model, RepoPopup.Worktrees.class).list().proposed());
        // Esc goes back to the name, Esc again stops typing
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.APPROVE);
        type(model, "fresh");
        model.update(Command.OPEN);
        CloneChange.AddWorktree fresh = (CloneChange.AddWorktree)
                popup(model, RepoPopup.Worktrees.class).list().proposed().orElseThrow();
        assertTrue(fresh.create(), "a name no branch has creates one");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        // The main worktree, which is also the one on screen, is never removed
        model.update(Command.DELETE);
        assertTrue(popup(model, RepoPopup.Worktrees.class).list().proposed().isEmpty());

        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        assertEquals(
                Optional.of(new CloneChange.RemoveWorktrees(List.of(side))),
                popup(model, RepoPopup.Worktrees.class).list().proposed());
        model.update(Command.CLOSE_OVERLAY);

        Effect open = model.update(Command.OPEN);
        assertInstanceOf(
                Effect.LoadRepo.class,
                open instanceof Effect.Batch batch ? batch.effects().getFirst() : open);
        assertEquals(Optional.of(other), model.state().open().path());
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void pChoosesTheRemoteWhenTheCloneHasSeveralAndRefusesABlockedOne() {
        GitStatus ahead =
                remotes(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 0, 0, 0), Set.of("me"), ORIGIN, FORK);
        AppModel model = CloneFixtures.insideAClone(ahead);

        model.update(Command.PUSH);
        RepoPopup.PushTarget target = popup(model, RepoPopup.PushTarget.class);
        assertEquals("origin", target.selected().orElseThrow().name(), "the upstream's remote first");

        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertTrue(model.state().open().proposed().isEmpty());
        assertEquals(
                "me is blocked against pushes: E, then x on it, unblocks it",
                popup(model, RepoPopup.PushTarget.class).note().orElseThrow().text());

        model.update(Command.MOVE_UP);
        model.update(Command.OPEN);
        assertEquals(Optional.of(RepoOperation.PUSH), model.state().open().proposed());
        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(Optional.of("origin"), run.remote());
    }

    @Test
    void aPushToAnotherRemoteThanTheUpstreamSaysTheUpstreamStays() {
        GitStatus upToDate =
                remotes(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 0, 0), Set.of(), ORIGIN, FORK);
        AppModel model = CloneFixtures.insideAClone(upToDate);
        model.update(Command.PUSH);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        // Nothing to push to origin, but the fork may lack the branch
        assertEquals(Optional.of(RepoOperation.PUSH), model.state().open().proposed());
        assertEquals(
                "Push feat/x to me; it keeps tracking origin/feat/x",
                RepoPlan.pushWords(model.state().open()));
    }

    @Test
    void aRefusedPushKeepsThePopupWithTheReason() {
        GitStatus upToDate =
                remotes(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 0, 0), Set.of(), ORIGIN, FORK);
        AppModel model = CloneFixtures.insideAClone(upToDate);
        model.update(Command.PUSH);
        model.update(Command.OPEN);
        RepoPopup.PushTarget target = popup(model, RepoPopup.PushTarget.class);
        assertTrue(target.chosen().isEmpty());
        assertEquals(
                "Nothing to push: feat/x matches origin/feat/x",
                target.note().orElseThrow().text());
        assertTrue(model.state().open().note().isEmpty());
    }

    @Test
    void aSingleBlockedRemoteRefusesThePushAtOnce() {
        GitStatus ahead =
                remotes(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 0, 0, 0), Set.of("origin"), ORIGIN);
        AppModel model = CloneFixtures.insideAClone(ahead);
        model.update(Command.PUSH);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(
                "origin is blocked against pushes: E, then x on it, unblocks it",
                model.state().open().note().orElseThrow().text());
    }

    @Test
    void aTagIsPushedToTheRemoteChosen() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN, FORK));
        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));
        Tag tag = new Tag("v1.0.0", "c".repeat(40), Optional.empty(), false, Optional.of(Tag.Remote.PUSHED));
        model.onLocalTags(load.requestId(), new Tag.Local(List.of(tag), "origin", Optional.empty()));

        model.update(Command.OPEN);
        RepoPopup.PushTarget target = popup(model, RepoPopup.PushTarget.class);
        assertEquals(Optional.of(tag), target.tag());
        // origin already has it
        model.update(Command.OPEN);
        assertTrue(popup(model, RepoPopup.PushTarget.class).chosen().isEmpty());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Optional.of("me"), popup(model, RepoPopup.PushTarget.class).chosen());

        Effect.PushTag push = assertInstanceOf(Effect.PushTag.class, model.update(Command.OPEN));
        assertEquals("me", push.remote());
        assertEquals("v1.0.0", push.name());
        assertInstanceOf(RepoPopup.Tags.class, model.state().repoPopup().orElseThrow());
    }

    @Test
    void escFromThePushTargetOfATagGoesBackToTheTags() {
        AppModel model = CloneFixtures.insideAClone(remotes(CloneFixtures.clean(), Set.of(), ORIGIN, FORK));
        Effect.LoadTags load = assertInstanceOf(Effect.LoadTags.class, model.update(Command.TAGS));
        Tag tag = new Tag("v1.0.0", "c".repeat(40), Optional.empty(), false, Optional.of(Tag.Remote.MISSING));
        model.onLocalTags(load.requestId(), new Tag.Local(List.of(tag), "origin", Optional.empty()));
        model.update(Command.OPEN);
        assertEquals(
                List.of(
                        new KeyMap.Hint("enter", "choose"),
                        new KeyMap.Hint("↑↓", "move"),
                        new KeyMap.Hint("esc", "back"),
                        new KeyMap.Hint("q", "quit")),
                AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(RepoPopup.Tags.class, model.state().repoPopup().orElseThrow());
    }

    private static final Remote PARENT = new Remote("upstream", "git@github.com:jenkins-infra/gh-luna.git");

    private static GitStatus untracking(String branch, Remote... remotes) {
        return remotes(new GitStatus(branch, Optional.empty(), 0, 0, 0, 0), Set.of(), remotes)
                .withUntracking(Set.of("main"));
    }

    private static RepoInfo fork() {
        return new RepoInfo.Details(
                PullFixtures.GH_LUNA, true, Optional.of(new RepoRef("jenkins-infra", "gh-luna")), "main");
    }

    private static Optional<RepoOperation> proposed(AppModel model) {
        return model.state().open().proposed();
    }

    @Test
    void openingACloneWhoseDefaultBranchPullsFromNowhereOffersTheFork() {
        AppModel model = CloneFixtures.insideAClone(untracking("main", PARENT, ORIGIN), fork());
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));

        Effect.Run run = assertInstanceOf(Effect.Run.class, model.update(Command.OPEN));
        assertEquals(RepoOperation.TRACK_DEFAULT, run.operation());
        assertEquals(Optional.of("origin"), run.remote());
        assertEquals("main", run.defaultBranch());
    }

    @Test
    void theOnlyRemoteIsOfferedAlsoOnAnotherBranchAndWithoutAUser() {
        AppModel model = CloneFixtures.insideAClone(untracking("feat/x", ORIGIN));
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));
    }

    @Test
    void theUsersForkWinsOverTheRepositoryOnScreenOnceTheUserIsKnown() {
        AppModel model = CloneFixtures.insideAClone(untracking("main", ORIGIN, FORK));
        assertTrue(proposed(model).isEmpty(), "origin may be the parent");

        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners("me", "GH_TOKEN", List.of()));
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));
        assertEquals(
                Optional.of("me"),
                assertInstanceOf(Effect.Run.class, model.update(Command.OPEN)).remote());
    }

    @Test
    void escAnswersTheOfferForGoodWhileUAndShiftUStillRepair() {
        AppModel model = CloneFixtures.insideAClone(untracking("main", ORIGIN));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(proposed(model).isEmpty());
        model.onGitStatus(model.state().open().requestId(), untracking("main", ORIGIN));
        assertTrue(proposed(model).isEmpty(), "a refresh does not ask again");

        model.update(Command.UPDATE);
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.UPDATE_DEFAULT);
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));
    }

    @Test
    void aTrackedDefaultBranchOrACloneWithoutARemoteIsLeftAlone() {
        assertTrue(proposed(CloneFixtures.insideAClone(CloneFixtures.withOrigin(CloneFixtures.clean())))
                .isEmpty());
        assertTrue(proposed(CloneFixtures.insideAClone(untracking("main"))).isEmpty());
    }

    @Test
    void removingTheRemoteTheDefaultBranchPullsFromOffersAnotherOnceThePopupCloses() {
        GitStatus tracked = new GitStatus("main", Optional.of("upstream/main"), 0, 0, 0, 0);
        AppModel model = CloneFixtures.insideAClone(untracking("main", PARENT, ORIGIN), fork());
        model.update(Command.CLOSE_OVERLAY);
        model.onGitStatus(model.state().open().requestId(), remotes(tracked, Set.of(), PARENT, ORIGIN));

        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        model.onRemotes(
                read.requestId(),
                List.of(
                        new GitRemote("upstream", PARENT.url(), Optional.empty(), false),
                        new GitRemote("origin", ORIGIN.url(), Optional.empty(), false)));
        model.update(Command.DELETE);
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        assertEquals(new CloneChange.RemoveRemote("upstream"), change.change());
        model.onCloneChanged(change.requestId(), true, "Removed the remote upstream.");

        model.onGitStatus(model.state().open().requestId(), untracking("main", ORIGIN));
        assertTrue(proposed(model).isEmpty(), "the popup still takes the keys");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isEmpty());
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model), "Esc answered the earlier offer only");
    }

    @Test
    void aStatusReadBeforeTheRemotesChangedOffersNothing() {
        AppModel model = CloneFixtures.insideAClone(untracking("main", PARENT, ORIGIN), fork());
        model.update(Command.CLOSE_OVERLAY);
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.REMOTES));
        model.onRemotes(read.requestId(), List.of(new GitRemote("origin", ORIGIN.url(), Optional.empty(), false)));
        model.update(Command.CLOSE);
        Effect.ChangeClone change = assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN));
        model.onCloneChanged(change.requestId(), true, "Done.");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(proposed(model).isEmpty(), "its remotes may be gone");
        model.onGitStatus(model.state().open().requestId(), untracking("main", ORIGIN));
        assertEquals(Optional.of(RepoOperation.TRACK_DEFAULT), proposed(model));
    }
}
