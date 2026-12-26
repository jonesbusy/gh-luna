package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** On the overview of a clone whose repository GitHub no longer has, x deletes the clone once its name is typed. */
class CloneDeleteTest {

    private static final RepoInfo GONE = new RepoInfo.Gone(PullFixtures.GH_LUNA);

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static RepoAction.Delete popup(AppModel model) {
        return assertInstanceOf(
                RepoAction.Delete.class, model.state().repoAction().orElseThrow());
    }

    @Test
    void xOnAGoneRepositoryAsksForTheNameInsteadOfAReset() {
        AppModel model = CloneFixtures.insideAClone(
                CloneFixtures.withOrigin(new GitStatus("main", Optional.of("origin/main"), 1, 0, 2, 3)), GONE);
        model.update(Command.CLOSE);
        assertTrue(model.state().open().proposed().isEmpty());
        RepoAction.Delete delete = popup(model);
        assertEquals(Optional.of(CloneFixtures.CLONE), delete.folder());
        assertTrue(delete.lost().contains("2 changed files not committed"));
        assertTrue(delete.lost().contains("3 untracked files"));
        assertTrue(model.state().typingRepoName());
    }

    @Test
    void enterDeletesOnlyOnceTheFullNameIsTyped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.withOrigin(CloneFixtures.clean()), GONE);
        model.update(Command.CLOSE);
        type(model, "octocat/gh-lun");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        type(model, "a");
        Effect.DeleteClone delete = assertInstanceOf(Effect.DeleteClone.class, model.update(Command.OPEN));
        assertEquals(CloneFixtures.CLONE, delete.folder());
        assertEquals(CloneFixtures.ROOT, delete.root());
        assertEquals(PullFixtures.GH_LUNA, delete.repo());
    }

    @Test
    void aDeletedCloneLeavesForTheRepositoryList() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.withOrigin(CloneFixtures.clean()), GONE);
        model.update(Command.CLOSE);
        type(model, "octocat/gh-luna");
        Effect.DeleteClone delete = assertInstanceOf(Effect.DeleteClone.class, model.update(Command.OPEN));
        Effect after = model.onRepoActionDone(delete.requestId(), true, "Deleted /work/gh-luna.");
        assertInstanceOf(Effect.Load.class, after);
        assertEquals(AppState.Screen.PICKER, model.state().screen());
        assertTrue(model.state().open().path().isEmpty());
        assertTrue(RepoPlan.of(model.state().open()).cloneOffer().isEmpty());
    }

    @Test
    void aFailedDeleteStaysOnTheClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.withOrigin(CloneFixtures.clean()), GONE);
        model.update(Command.CLOSE);
        type(model, "octocat/gh-luna");
        Effect.DeleteClone delete = assertInstanceOf(Effect.DeleteClone.class, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.onRepoActionDone(delete.requestId(), false, "Nothing deleted: reasons"));
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        assertEquals(Optional.of(CloneFixtures.CLONE), model.state().open().path());
    }

    @Test
    void xOnARepositoryGitHubStillHasNeverDeletesTheClone() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 1, 0, 0, 0));
        model.update(Command.CLOSE);
        RepoAction.Bulk delete = assertInstanceOf(
                RepoAction.Bulk.class, model.state().repoAction().orElseThrow());
        assertEquals(RepoAction.Change.DELETE_FORKS, delete.change(), "x asks to delete the fork, not the clone");
        assertTrue(delete.finished(), "not the user's fork: refused");
        assertTrue(model.state().open().proposed().isEmpty());
    }

    @Test
    void wOnAGoneRepositoryIsStillTheReset() {
        AppModel model =
                CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 1, 0, 0, 0), GONE);
        model.update(Command.RESET);
        assertTrue(model.state().repoAction().isEmpty());
        assertEquals(Optional.of(RepoOperation.RESET), model.state().open().proposed());
    }

    @Test
    void aRepositoryGitHubCannotReachIsNeverGone() {
        AppModel model = CloneFixtures.insideAClone(
                new GitStatus("main", Optional.of("origin/main"), 1, 0, 0, 0), new RepoInfo.Unavailable("offline"));
        model.update(Command.CLOSE);
        assertInstanceOf(RepoAction.Bulk.class, model.state().repoAction().orElseThrow(), "never the clone");
        assertFalse(RepoPlan.cloneGone(model.state().open()));
    }

    @Test
    void aCloneOutsideTheScannedFolderIsRefused() {
        AppState.OpenRepo open = AppState.OpenRepo.of(
                        PullFixtures.GH_LUNA, Optional.of(CloneFixtures.ROOT), CloneFixtures.ROOT.resolve("gh-luna"))
                .withInfo(GONE)
                .withGit(Optional.of(CloneFixtures.clean()));
        PickerState picker = PickerState.initial(CloneFixtures.ROOT, Optional.empty(), new RepoScope.Personal());
        assertTrue(RepoPlan.deleteCloneRefusal(open, picker).isPresent());
        assertTrue(RepoPlan.deleteCloneOffer(open, picker).isEmpty());
    }

    private static final RepoRef PARENT = new RepoRef("them", "gh-luna");

    /**
     * Inside the clone of the fork octocat/gh-luna, which GitHub no longer has, with them/gh-luna as upstream, and what
     * the repository list found gone.
     */
    private static AppModel goneFork(Path root, Set<RepoRef> gone) {
        Match origin = new Match(new Remote("origin", "git@github.com:octocat/gh-luna.git"), PullFixtures.GH_LUNA);
        Match upstream = new Match(new Remote("upstream", "git@github.com:them/gh-luna.git"), PARENT);
        LocalClone clone = new LocalClone(PullFixtures.GH_LUNA, CloneFixtures.CLONE, origin, List.of(origin, upstream));
        AppModel model = new AppModel(
                new AppModel.Startup(
                        root,
                        Optional.of(clone),
                        Optional.empty(),
                        false,
                        CloneFixtures.ROOT,
                        new WorktreeFolders(Path.of("/data/worktrees"))),
                TestClock.FIXED);
        model.start();
        model.onGone(model.state().picker().requestId(), gone);
        long id = model.state().open().requestId();
        model.onRepoInfo(id, GONE);
        model.onGitStatus(id, CloneFixtures.clean().withRemotes(List.of(origin.remote(), upstream.remote())));
        model.onRepoDone(id);
        return model;
    }

    @Test
    void aGoneForkWhoseParentExistsKeepsItsClone() {
        AppModel model = goneFork(CloneFixtures.ROOT, Set.of());
        assertTrue(RepoPlan.cloneGone(model.state().open()));
        assertTrue(RepoPlan.deleteCloneOffer(model.state().open(), model.state().picker())
                .isEmpty());

        model.update(Command.CLOSE);

        RepoAction.Delete delete = popup(model);
        assertTrue(delete.finished(), "refused before any name is typed");
        assertTrue(delete.folder().isEmpty());
        assertTrue(delete.outcome().orElseThrow().text().contains("them/gh-luna"));
    }

    @Test
    void aGoneForkWhoseParentIsGoneTooIsOfferedForDeletion() {
        AppModel model = goneFork(CloneFixtures.ROOT, Set.of(PARENT));
        assertTrue(RepoPlan.deleteCloneOffer(model.state().open(), model.state().picker())
                .isPresent());
        model.update(Command.CLOSE);
        assertEquals(Optional.of(CloneFixtures.CLONE), popup(model).folder());
    }

    @Test
    void aCloneWhoseRemotesWereNotReadIsKept() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), GONE);
        model.update(Command.CLOSE);
        RepoAction.Delete delete = popup(model);
        assertTrue(delete.finished(), "no remote names the repository: nothing proves the rest is gone");
        assertTrue(delete.folder().isEmpty());
    }

    @Test
    void theCloneGhLunaRunsInIsNeverDeleted() {
        AppModel model = goneFork(CloneFixtures.CLONE.resolve("src"), Set.of(PARENT));
        assertEquals(CloneFixtures.ROOT, model.state().open().root(), "the root of a new clone is outside this one");
        assertTrue(
                RepoPlan.deleteCloneRefusal(model.state().open(), model.state().picker())
                        .orElseThrow()
                        .startsWith("gh-luna runs in"));
    }

    @Test
    void anUpdateOfAGoneRepositoryIsRefused() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.withOrigin(CloneFixtures.clean()), GONE);
        model.update(Command.UPDATE);
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertFalse(note.ok());
        assertEquals("GitHub no longer has octocat/gh-luna: there is nothing to update from", note.text());
    }

    @Test
    void anUpToDateBranchIsInformationNotAFailure() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.UPDATE);
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertTrue(note.info());
        assertEquals("main is up to date with origin/main", note.text());
    }

    @Test
    void aDirtyCloneIsStillAFailure() {
        AppModel model = CloneFixtures.insideAClone(new GitStatus("main", Optional.of("origin/main"), 0, 0, 1, 0));
        model.update(Command.UPDATE);
        AppState.OpenRepo.Note note = model.state().open().note().orElseThrow();
        assertFalse(note.ok());
        assertFalse(note.info());
    }
}
