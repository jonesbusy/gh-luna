package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoCatalog;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AppModelTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");
    private static final RepoRef PLUGIN = new RepoRef("jenkins-infra", "plugin-modernizer");

    private static LocalClone clone(RepoRef repo, String path) {
        Remote remote = new Remote("origin", "git@github.com:" + repo.fullName() + ".git");
        return new LocalClone(repo, Path.of(path), new Match(remote, repo));
    }

    private static AppModel model(Optional<LocalClone> enclosing, Optional<RepoRef> requested, boolean pick) {
        return new AppModel(new AppModel.Startup(ROOT, enclosing, requested, pick), TestClock.FIXED);
    }

    /** The repository list: what --pick shows outside a clone. Without the flag the start page is the dashboard. */
    private static AppModel picker() {
        return model(Optional.empty(), Optional.empty(), true);
    }

    /** The effect of the given type, looking inside a batch. */
    private static <T extends AppModel.Effect> T find(AppModel.Effect effect, Class<T> type) {
        if (effect instanceof AppModel.Effect.Batch batch) {
            return batch.effects().stream()
                    .filter(type::isInstance)
                    .map(type::cast)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("no " + type.getSimpleName() + " in " + batch));
        }
        return assertInstanceOf(type, effect);
    }

    private static AppModel.Effect.Load startLoad(AppModel model) {
        return find(model.start(), AppModel.Effect.Load.class);
    }

    private static AppModel loaded(AppModel model) {
        long id = startLoad(model).requestId();
        model.onLocals(id, List.of(clone(GH_LUNA, "/work/gh-luna")));
        model.onRemote(id, new RepoListing.Listed("octocat", "test", List.of(GH_LUNA, DOTFILES, PLUGIN)));
        return model;
    }

    @Test
    void outsideAClonePlacesTheDashboardAndPickFlagShowsTheList() {
        assertEquals(
                Screen.DASHBOARD,
                model(Optional.empty(), Optional.empty(), false).state().screen());
        assertEquals(Screen.PICKER, picker().state().screen());
    }

    @Test
    void insideAClonePickerOpensThatRepository() {
        LocalClone here = clone(GH_LUNA, "/work/gh-luna/src");
        AppState state = model(Optional.of(here), Optional.empty(), false).state();
        assertEquals(Screen.REPOSITORY, state.screen());
        assertEquals(GH_LUNA, state.open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna/src")), state.open().path());
    }

    @Test
    void pickFlagShowsTheListInsideAClone() {
        LocalClone here = clone(GH_LUNA, "/work/gh-luna");
        assertEquals(
                Screen.PICKER,
                model(Optional.of(here), Optional.empty(), true).state().screen());
    }

    @Test
    void requestedRepositoryOpensDirectlyAndKeepsAKnownPath() {
        LocalClone here = clone(GH_LUNA, "/work/gh-luna");
        AppState state = model(Optional.of(here), Optional.of(GH_LUNA), false).state();
        assertEquals(Screen.REPOSITORY, state.screen());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), state.open().path());

        AppState other = model(Optional.empty(), Optional.of(PLUGIN), false).state();
        assertEquals(PLUGIN, other.open().repo());
        assertEquals(Optional.empty(), other.open().path());
    }

    @Test
    void startLoadsAndNewerLoadsDropStaleResults() {
        AppModel model = picker();
        AppModel.Effect.Load first = startLoad(model);
        model.update(Command.REFRESH);
        model.onRemote(first.requestId(), new RepoListing.Listed("old", "x", List.of()));
        assertTrue(model.state().picker().remote().isEmpty(), "a stale answer must not end the newer load");
        assertFalse(model.state().picker().scanned());
    }

    @Test
    void clonesComeFirstThenOwnRepositoriesThenOthers() {
        AppState state = loaded(picker()).state();
        List<RepoRef> order =
                state.picker().visible().stream().map(entry -> entry.repo()).toList();
        assertEquals(List.of(GH_LUNA, DOTFILES, PLUGIN), order);
        assertEquals(RepoCatalog.LOCAL_GROUP, state.picker().visible().get(0).group());
    }

    @Test
    void cursorMovesOverHeadingsAndRepositoriesAndStaysInside() {
        AppModel model = loaded(picker());
        // Rows: Cloned locally, gh-luna, Personal, dotfiles, jenkins-infra, plugin-modernizer
        model.update(Command.MOVE_UP);
        assertEquals(0, model.state().picker().clampedCursor());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(3, model.state().picker().clampedCursor());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(5, model.state().picker().clampedCursor());
    }

    @Test
    void enterOpensTheSelectedRepository() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), model.state().open().path());
    }

    @Test
    void showPickerIsIdempotent() {
        AppModel model = model(Optional.of(clone(GH_LUNA, "/work/gh-luna")), Optional.empty(), false);
        model.update(Command.SHOW_PICKER);
        assertEquals(Screen.PICKER, model.state().screen());
        model.update(Command.SHOW_PICKER);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void filterNarrowsTheListAndEscapeClearsIt() {
        AppModel model = loaded(picker());
        model.update(Command.START_FILTER);
        model.update(new Action.Type('P'));
        model.update(new Action.Type('L'));
        assertEquals("PL", model.state().picker().filter());
        assertEquals(
                List.of(PLUGIN),
                model.state().picker().visible().stream().map(e -> e.repo()).toList());

        model.update(Command.BACKSPACE);
        assertEquals("P", model.state().picker().filter());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", model.state().picker().filter());
        assertFalse(model.state().picker().filtering());
        assertEquals(3, model.state().picker().visible().size());
    }

    @Test
    void typingWithoutTheFilterDoesNothing() {
        AppModel model = loaded(picker());
        model.update(new Action.Type('x'));
        assertEquals("", model.state().picker().filter());
    }

    @Test
    void helpTogglesAndEscapeCloses() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        assertTrue(model.state().helpVisible());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().helpVisible());
    }

    @Test
    void escapeGoesBackFromTheRepositoryScreen() {
        AppModel model = loaded(picker());
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void partialPagesShowUntilTheFinalListingReplacesThem() {
        AppModel model = picker();
        long id = startLoad(model).requestId();
        model.onRemote(id, new RepoListing.Partial("octocat", "GH_TOKEN", List.of(GH_LUNA)));
        assertTrue(model.state().picker().loadingRemote());
        assertEquals(1, model.state().picker().found().orElseThrow().repos().size());

        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", List.of(GH_LUNA, DOTFILES)));
        assertFalse(model.state().picker().loadingRemote());
        assertEquals(2, model.state().picker().found().orElseThrow().repos().size());
    }

    @Test
    void aCursorMovedWhileThePagesArriveStaysOnItsRepository() {
        AppModel model = picker();
        long id = startLoad(model).requestId();
        model.onRemote(id, new RepoListing.Partial("octocat", "GH_TOKEN", List.of(GH_LUNA, DOTFILES)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        RepoRef chosen = model.state().picker().selected().orElseThrow().repo();
        assertEquals(GH_LUNA, chosen);

        RepoRef above = new RepoRef("octocat", "aaa-first");
        model.onRemote(id, new RepoListing.Partial("octocat", "GH_TOKEN", List.of(above, GH_LUNA, DOTFILES)));
        assertEquals(chosen, model.state().picker().selected().orElseThrow().repo());

        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", List.of(above, GH_LUNA, DOTFILES)));
        assertEquals(chosen, model.state().picker().selected().orElseThrow().repo());
    }

    @Test
    void aPageFromAnOlderLoadIsIgnored() {
        AppModel model = picker();
        long first = startLoad(model).requestId();
        model.update(Command.REFRESH);
        model.onRemote(first, new RepoListing.Partial("old", "x", List.of(PLUGIN)));
        assertTrue(model.state().picker().remote().isEmpty());
    }

    @Test
    void quitAsksFirst() {
        AppModel model = picker();
        assertEquals(AppModel.Effect.NONE, model.update(Command.QUIT));
        assertTrue(model.state().quitAsked());
        assertTrue(model.state().overlaid());
        assertEquals(AppModel.Effect.QUIT, model.update(Command.OPEN));
    }

    @Test
    void qAgainQuits() {
        AppModel model = picker();
        model.update(Command.QUIT);
        assertEquals(AppModel.Effect.QUIT, model.update(Command.QUIT));
    }

    @Test
    void escapeCancelsTheQuit() {
        AppModel model = picker();
        model.update(Command.QUIT);
        assertEquals(AppModel.Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertFalse(model.state().quitAsked());
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void otherKeysWaitForAnAnswer() {
        AppModel model = picker();
        model.update(Command.QUIT);
        assertEquals(AppModel.Effect.NONE, model.update(Command.SHOW_DASHBOARD));
        assertEquals(AppModel.Effect.NONE, model.update(new Action.Type('x')));
        assertEquals(Screen.PICKER, model.state().screen());
        assertTrue(model.state().quitAsked());
    }

    @Test
    void ctrlCQuitsAtOnce() {
        assertEquals(AppModel.Effect.QUIT, picker().update(Command.EXIT));
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        assertEquals(AppModel.Effect.QUIT, model.update(Command.EXIT));
    }

    @Test
    void qFromTheHelpAsksToo() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        assertEquals(AppModel.Effect.NONE, model.update(Command.QUIT));
        assertTrue(model.state().quitAsked());
    }

    @Test
    void noneDoesNothing() {
        assertEquals(AppModel.Effect.NONE, picker().update(Command.NONE));
    }

    private static AppModel withOwners(AppModel model, String... organisations) {
        long id = model.state().picker().requestId();
        model.onOwners(id, new RepoListing.Owners("octocat", "test", List.of(organisations)));
        return model;
    }

    private static AppModel.Effect.Load loadOf(AppModel.Effect effect) {
        return find(effect, AppModel.Effect.Load.class);
    }

    @Test
    void changeScopeOpensTheDialogAndEnterOnTheCurrentScopeReloadsIt() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        assertTrue(model.state().picker().context().open());
        AppModel.Effect.Load load = loadOf(model.update(Command.OPEN));
        assertEquals(new RepoScope.Personal(), load.scope());
        assertFalse(model.state().picker().context().open());
    }

    @Test
    void theDialogLoadsAnOrganisationFromTheList() {
        AppModel model = withOwners(loaded(picker()), "jenkins-infra");
        model.update(Command.CHANGE_SCOPE);
        // Past starred, which follows personal
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(
                new RepoScope.Owner("jenkins-infra"),
                loadOf(model.update(Command.OPEN)).scope());
    }

    @Test
    void theDialogLoadsTheStarredRepositoriesAfterPersonal() {
        AppModel model = withOwners(loaded(picker()), "jenkins-infra");
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        assertEquals(new RepoScope.Starred(), loadOf(model.update(Command.OPEN)).scope());
        assertEquals("starred", RepoScope.label(model.state().picker().scope(), Optional.empty()));
    }

    @Test
    void theStarredScopeShowsOnlyTheClonesGitHubListsAsStarred() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        long id = loadOf(model.update(Command.OPEN)).requestId();
        LocalClone dotfiles = clone(DOTFILES, "/work/dotfiles");
        model.onLocals(id, List.of(clone(GH_LUNA, "/work/gh-luna"), dotfiles));
        assertTrue(model.state().picker().entries().isEmpty(), "no clone shows before GitHub says which are starred");

        model.onRemote(id, new RepoListing.Listed("octocat", "test", List.of(DOTFILES, PLUGIN)));
        assertEquals(
                List.of(PLUGIN, DOTFILES),
                model.state().picker().entries().stream()
                        .map(entry -> entry.repo())
                        .sorted(Comparator.comparing(RepoRef::fullName))
                        .toList());
    }

    @Test
    void aTypedLoginLoadsThatOwnerEvenWithoutMembership() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        for (char c : "acme-tools".toCharArray()) {
            model.update(new Action.Type(c));
        }
        assertEquals(
                new RepoScope.Owner("acme-tools"),
                loadOf(model.update(Command.OPEN)).scope());
    }

    @Test
    void backspaceOnAnEmptyFilterDoesNothing() {
        AppModel model = loaded(picker());
        model.update(Command.START_FILTER);
        model.update(Command.BACKSPACE);
        assertEquals("", model.state().picker().filter());
        assertTrue(model.state().picker().filtering());
        model.update(new Action.Type('P'));
        model.update(Command.BACKSPACE);
        model.update(Command.BACKSPACE);
        assertEquals("", model.state().picker().filter());
    }

    @Test
    void tabCompletesAQualifierAndAHalfTypedOneHidesNothing() {
        AppModel model = loaded(picker());
        int all = model.state().picker().visible().size();
        model.update(Command.START_FILTER);
        "is:".codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
        assertEquals(all, model.state().picker().visible().size());
        model.update(new Action.Type('a'));
        model.update(Command.COMPLETE);
        assertEquals("is:archived ", model.state().picker().filter());
        assertTrue(model.state().picker().filtering());
    }

    @Test
    void backspaceEditsTheTypedLogin() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        model.update(new Action.Type('a'));
        model.update(new Action.Type('b'));
        model.update(Command.BACKSPACE);
        assertEquals("a", model.state().picker().context().slug());
    }

    @Test
    void everythingNeedsASecondEnterAfterTheWarning() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().picker().context().confirmEverything());
        assertEquals(
                new RepoScope.Everything(), loadOf(model.update(Command.OPEN)).scope());
    }

    @Test
    void escStepsBackOutOfTheDialog() {
        AppModel model = loaded(picker());
        model.update(Command.CHANGE_SCOPE);
        model.update(new Action.Type('x'));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().picker().context().open(), "first Esc clears the typed login");
        assertEquals("", model.state().picker().context().slug());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().picker().context().open(), "second Esc closes the dialog");
    }

    @Test
    void pageKeysMoveByOnePageOfRows() {
        AppModel model = loaded(picker());
        model.update(Command.PAGE_DOWN, 2);
        assertEquals(2, model.state().picker().clampedCursor());
        model.update(Command.PAGE_UP, 5);
        assertEquals(0, model.state().picker().clampedCursor());
        model.update(Command.END);
        assertEquals(
                model.state().picker().rows().size() - 1, model.state().picker().clampedCursor());
        model.update(Command.HOME);
        assertEquals(0, model.state().picker().clampedCursor());
    }

    @Test
    void foldingARepositoryHidesItsGroupAndMovesTheCursorToTheHeading() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN); // gh-luna, in Cloned locally
        model.update(Command.FOLD);
        PickerState picker = model.state().picker();
        assertEquals(0, picker.clampedCursor());
        assertTrue(picker.folded().contains(RepoCatalog.LOCAL_GROUP));
        assertEquals(Optional.empty(), picker.selected());
        assertEquals(5, picker.rows().size(), "the Cloned group keeps only its heading");
    }

    @Test
    void unfoldingExpandsAFoldedGroupAgain() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        model.update(Command.FOLD);
        model.update(Command.UNFOLD);
        assertEquals(6, model.state().picker().rows().size());
        assertFalse(model.state().picker().folded().contains(RepoCatalog.LOCAL_GROUP));
    }

    @Test
    void unfoldDoesNothingOnAnExpandedGroup() {
        AppModel model = loaded(picker());
        model.update(Command.UNFOLD);
        assertEquals(6, model.state().picker().rows().size());
        assertTrue(model.state().picker().folded().isEmpty());
    }

    @Test
    void enterOnAHeadingTogglesItsGroup() {
        AppModel model = loaded(picker());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().picker().folded().contains(RepoCatalog.LOCAL_GROUP));
        assertEquals(Screen.PICKER, model.state().screen());
        model.update(Command.OPEN);
        assertFalse(model.state().picker().folded().contains(RepoCatalog.LOCAL_GROUP));
    }

    @Test
    void theCursorSkipsRowsHiddenByAFoldedGroup() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN); // gh-luna
        model.update(Command.FOLD); // cursor on the Cloned heading
        model.update(Command.MOVE_DOWN); // Personal heading
        model.update(Command.MOVE_DOWN); // dotfiles
        assertEquals(DOTFILES, model.state().picker().selected().orElseThrow().repo());
    }

    private static AppModel openRow(int row) {
        AppModel model = loaded(picker());
        for (int i = 0; i < row; i++) {
            model.update(Command.MOVE_DOWN);
        }
        model.update(Command.OPEN);
        return model;
    }

    private static RepoInfo.Details details(RepoRef repo, boolean fork) {
        return new RepoInfo.Details(repo, fork, fork ? Optional.of(PLUGIN) : Optional.empty(), "main");
    }

    @Test
    void openingARepositoryReadsGitHubAndTheClone() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN); // gh-luna, cloned
        Effect effect = model.update(Command.OPEN);
        AppModel.Effect.LoadRepo load = find(effect, AppModel.Effect.LoadRepo.class);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), load.path());
        assertEquals(load.requestId(), model.state().open().requestId());
    }

    @Test
    void cProposesCloneForARepositoryThatIsNotCloned() {
        AppModel model = openRow(3); // dotfiles, GitHub only
        assertEquals(Effect.NONE, model.update(Command.CHANGE_SCOPE));
        assertEquals(Optional.of(RepoOperation.CLONE), model.state().open().proposed());
        assertTrue(model.state().open().running().isEmpty());
        assertFalse(model.state().picker().context().open());
    }

    @Test
    void enterOnlyConfirmsItNeverStartsAnOperation() {
        AppModel model = openRow(3);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(model.state().open().running().isEmpty());

        AppModel behind = openRow(1);
        behind.onGitStatus(behind.state().open().requestId(), behind(2));
        assertEquals(Effect.NONE, behind.update(Command.OPEN));
        assertTrue(behind.state().open().proposed().isEmpty());
    }

    @Test
    void uOnARepositoryThatIsNotClonedSaysWhichKeyClones() {
        AppModel model = openRow(3);
        model.update(Command.UPDATE);
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(model.state().open().note().orElseThrow().text().contains("press c"));
    }

    @Test
    void onlyTheUpstreamRemoteMatchesEvenWhenTheFolderNameIsTheSame(@TempDir Path root) throws IOException {
        Path folder = Files.createDirectory(root.resolve("dotfiles"));
        String url = "git@github.com:upstream/dotfiles.git";
        CloneFinder finder = new CloneFinder(_ -> List.of(new Remote("origin", url)));
        RepoRef parent = new RepoRef("upstream", "dotfiles");
        assertTrue(GhLunaApp.matchingRemote(finder, folder, parent).isEmpty());
        Files.createDirectory(folder.resolve(".git"));
        assertEquals(Optional.of(url), GhLunaApp.matchingRemote(finder, folder, parent));
        assertTrue(GhLunaApp.matchingRemote(finder, folder, DOTFILES).isEmpty());
    }

    @Test
    void cancellingTheForkRemoteLeavesTheForkUncloned() {
        AppModel model = openRow(3);
        model.onRepoInfo(model.state().open().requestId(), details(DOTFILES, true));
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run clone = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        model.onUpstreamClone(clone.requestId(), PLUGIN);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().open().proposed().isEmpty());
        assertTrue(model.state().open().path().isEmpty());
        assertTrue(model.state().open().running().isEmpty());
    }

    @Test
    void upstreamCloneNeedsSeparateConfirmationBeforeAddingTheFork() {
        AppModel model = openRow(3);
        model.onRepoInfo(model.state().open().requestId(), details(DOTFILES, true));
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run clone = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        assertEquals(Optional.of(PLUGIN), clone.forkParent());
        model.onUpstreamClone(clone.requestId() + 1, PLUGIN);
        assertTrue(model.state().open().proposed().isEmpty());
        model.onUpstreamClone(clone.requestId(), PLUGIN);
        assertEquals(
                Optional.of(RepoOperation.ADD_FORK_REMOTE), model.state().open().proposed());
        assertTrue(model.state().open().path().isEmpty());
        AppModel.Effect.Run add = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        assertEquals(RepoOperation.ADD_FORK_REMOTE, add.operation());
        assertEquals(Optional.of(PLUGIN), add.forkParent());
    }

    @Test
    void enterOnAProposalRunsIt() {
        AppModel model = openRow(3);
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        assertEquals(RepoOperation.CLONE, run.operation());
        assertEquals(DOTFILES, run.repo());
        assertEquals(Path.of("/work"), run.root());
        assertEquals(Optional.of(RepoOperation.CLONE), model.state().open().running());
        assertTrue(model.state().open().proposed().isEmpty());
    }

    /** A clean clone of the default branch, behind its upstream by {@code behind} commits. */
    private static GitStatus behind(int behind) {
        return new GitStatus("main", Optional.of("origin/main"), 0, behind, 0, 0);
    }

    @Test
    void uProposesAnUpdateForACloneThatIsBehindAndEscCancelsIt() {
        AppModel model = openRow(1);
        model.onGitStatus(model.state().open().requestId(), behind(2));
        assertEquals(Effect.NONE, model.update(Command.UPDATE));
        assertEquals(Optional.of(RepoOperation.UPDATE), model.state().open().proposed());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().proposed().isEmpty());
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void aCloneWithLocalChangesIsNeverUpdated() {
        AppModel model = openRow(1);
        model.onGitStatus(
                model.state().open().requestId(), new GitStatus("main", Optional.of("origin/main"), 0, 2, 1, 0));
        model.update(Command.UPDATE);
        assertTrue(model.state().open().proposed().isEmpty());
        assertFalse(model.state().open().note().orElseThrow().ok());
        assertTrue(model.state().open().note().orElseThrow().text().contains("(C) or stash it (z) to update"));
    }

    @Test
    void uPullsAFeatureBranchAndCapitalUChoosesHowToUpdateTheDefaultBranch() {
        AppModel model = openRow(1);
        model.onRepoInfo(model.state().open().requestId(), details(GH_LUNA, false));
        model.onGitStatus(
                model.state().open().requestId(), new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 2, 0, 0));
        model.update(Command.UPDATE);
        assertEquals(Optional.of(RepoOperation.PULL), model.state().open().proposed());
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.UPDATE_DEFAULT);
        RepoPopup.DefaultBranch choice = assertInstanceOf(
                RepoPopup.DefaultBranch.class, model.state().repoPopup().orElseThrow());
        assertEquals(RepoOperation.SWITCH_AND_UPDATE, choice.chosen().operation());
        // U, Enter, Enter: what u did before
        model.update(Command.OPEN);
        assertEquals(
                Optional.of(RepoOperation.SWITCH_AND_UPDATE),
                model.state().open().proposed());
        // Esc goes back to the choice, not past it
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(
                RepoPopup.DefaultBranch.class, model.state().repoPopup().orElseThrow());
        model.update(Command.OPEN);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        assertEquals(RepoOperation.SWITCH_AND_UPDATE, run.operation());
        assertEquals("main", run.defaultBranch());
        assertTrue(model.state().repoPopup().isEmpty());
    }

    @Test
    void theArrowsAndEnterBrowseTheFilesOfTheClone() {
        AppModel model = openRow(1);
        model.onFiles(model.state().open().requestId(), List.of("src/App.java", "README.md"));
        model.update(Command.OPEN);
        model.update(Command.MOVE_DOWN);
        FileTree files = model.state().open().work().files();
        assertEquals("src/App.java", files.selected().orElseThrow().node().path());
        model.update(Command.FOLD);
        model.update(Command.FOLD);
        assertEquals(2, model.state().open().work().files().rows().size());
    }

    @Test
    void aDeletedFileStaysInTheTree() {
        AppModel model = openRow(1);
        long id = model.state().open().requestId();
        model.onFiles(id, List.of("src/App.java", "src/Old.java"));
        model.onGitStatus(
                id,
                GitStatus.parse(List.of("# branch.head main", "1 D. N... 100644 000000 000000 abc 000 src/Old.java")));
        model.update(Command.UNFOLD);
        List<String> paths = model.state().open().work().files().rows().stream()
                .map(row -> row.node().path())
                .toList();
        assertEquals(List.of("src", "src/App.java", "src/Old.java"), paths);
    }

    @Test
    void enterConfirmsAProposalBeforeItOpensAFolder() {
        AppModel model = openRow(1);
        model.onFiles(model.state().open().requestId(), List.of("src/App.java"));
        model.onGitStatus(model.state().open().requestId(), behind(1));
        model.update(Command.UPDATE);
        find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        assertTrue(model.state().open().work().files().expanded().isEmpty());
    }

    @Test
    void syncIsRefusedForARepositoryThatIsNotAFork() {
        AppModel model = openRow(1);
        model.onRepoInfo(model.state().open().requestId(), details(GH_LUNA, false));
        model.update(Command.SYNC_FORK);
        assertTrue(model.state().open().proposed().isEmpty());
        assertEquals(
                "This is not a fork: there is nothing to sync",
                model.state().open().note().orElseThrow().text());
    }

    @Test
    void syncIsProposedForAFork() {
        AppModel model = openRow(1);
        model.onRepoInfo(model.state().open().requestId(), details(GH_LUNA, true));
        model.update(Command.SYNC_FORK);
        assertEquals(Optional.of(RepoOperation.SYNC_FORK), model.state().open().proposed());
    }

    @Test
    void syncSaysWhyForkStatusIsUnknown() {
        AppModel model = openRow(1);
        model.onRepoInfo(model.state().open().requestId(), new RepoInfo.Unavailable("Sign in to see forks"));
        model.update(Command.SYNC_FORK);
        assertTrue(model.state().open().note().orElseThrow().text().contains("Sign in to see forks"));
    }

    @Test
    void aFinishedOperationShowsItsOutcomeAndReadsTheRepositoryAgain() {
        AppModel model = openRow(1);
        model.onGitStatus(model.state().open().requestId(), behind(1));
        model.update(Command.UPDATE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        Effect next = model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.UPDATE, true, "Already up to date.", Optional.empty()));
        find(next, AppModel.Effect.LoadRepo.class);
        assertTrue(model.state().open().running().isEmpty());
        assertEquals(
                "Already up to date.", model.state().open().note().orElseThrow().text());
    }

    @Test
    void aCloneThatFinishesGivesTheRepositoryItsPath() {
        AppModel model = openRow(3);
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.CLONE, true, "Cloned", Optional.of(Path.of("/work/dotfiles"))));
        assertEquals(
                Optional.of(Path.of("/work/dotfiles")), model.state().open().path());
    }

    @Test
    void aFinishedCloneIsKnownToTheListSoReopeningUsesIt() {
        AppModel model = openRow(3);
        RepoRef repo = model.state().open().repo();
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.CLONE, true, "Cloned", Optional.of(Path.of("/work/dotfiles"))));
        assertTrue(model.state().picker().locals().stream()
                .anyMatch(clone -> clone.repo().equals(repo) && clone.path().equals(Path.of("/work/dotfiles"))));
        assertTrue(model.state().picker().entries().stream()
                .filter(entry -> entry.repo().equals(repo))
                .anyMatch(entry -> entry.path().equals(Optional.of(Path.of("/work/dotfiles")))));
    }

    @Test
    void aScanThatStartedBeforeACloneKeepsTheCloneWhenItAnswers() {
        AppModel model = loaded(picker());
        long id =
                find(model.update(Command.REFRESH), AppModel.Effect.Load.class).requestId();
        model.onRemote(id, new RepoListing.Listed("octocat", "test", List.of(GH_LUNA, DOTFILES, PLUGIN)));
        for (int i = 0; i < 3; i++) {
            model.update(Command.MOVE_DOWN);
        }
        model.update(Command.OPEN);
        RepoRef repo = model.state().open().repo();
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.CLONE, true, "Cloned", Optional.of(Path.of("/work/dotfiles"))));

        model.onLocals(id, List.of(clone(GH_LUNA, "/work/gh-luna")));

        List<LocalClone> locals = model.state().picker().locals();
        assertTrue(locals.stream().anyMatch(clone -> clone.repo().equals(GH_LUNA)), "the scan's own clones");
        assertTrue(
                locals.stream()
                        .anyMatch(clone ->
                                clone.repo().equals(repo) && clone.path().equals(Path.of("/work/dotfiles"))),
                "the clone made while the scan ran");
    }

    @Test
    void aNewLoadForgetsTheClonesItsScanCanFind() {
        AppModel model = openRow(3);
        RepoRef repo = model.state().open().repo();
        model.update(Command.CHANGE_SCOPE);
        AppModel.Effect.Run run = find(model.update(Command.OPEN), AppModel.Effect.Run.class);
        model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.CLONE, true, "Cloned", Optional.of(Path.of("/work/dotfiles"))));

        PickerState picker =
                model.state().picker().withLoad(model.state().picker().requestId() + 1);

        assertTrue(picker.remembered().isEmpty(), "a scan started after the clone sees it on disk");
        assertTrue(picker.withLocals(List.of()).locals().stream()
                .noneMatch(clone -> clone.repo().equals(repo)));
    }

    @Test
    void overviewLooksForMissingClonesUnderTheScanRootEvenWhenNewClonesGoBesideIt() {
        Path root = forkClone().path();
        AppModel model = insideForkClone(root, Optional.of(PLUGIN));
        long id = model.state().open().requestId();
        model.onRepoDone(id);
        model.onWorkDone(id);
        Effect.LoadRepo load = find(model.update(Command.REFRESH), Effect.LoadRepo.class);
        assertTrue(load.path().isEmpty());
        assertEquals(root, load.root());
        assertEquals(ROOT, model.state().open().root());
    }

    @Test
    void aCloneAlreadyOnDiskIsUsedInsteadOfOffered() {
        AppModel model = openRow(3);
        AppState.OpenRepo open = model.state().open();
        AppModel.Effect.LoadRepo reload =
                find(model.onFoundClone(open.requestId(), Path.of("/work/dotfiles")), AppModel.Effect.LoadRepo.class);
        assertEquals(Optional.of(Path.of("/work/dotfiles")), reload.path());
        assertEquals(
                Optional.of(Path.of("/work/dotfiles")), model.state().open().path());
        assertTrue(model.state().open().note().orElseThrow().info());
        assertTrue(RepoPlan.of(model.state().open()).cloneOffer().isEmpty());
    }

    @Test
    void aFoundCloneForAnOlderLoadIsDropped() {
        AppModel model = openRow(3);
        assertEquals(Effect.NONE, model.onFoundClone(-1, Path.of("/work/dotfiles")));
        assertTrue(model.state().open().path().isEmpty());
    }

    @Test
    void resultsForAnOlderRequestAreDropped() {
        AppModel model = openRow(1);
        model.onGitStatus(-1, new GitStatus("old", Optional.empty(), 0, 0, 0, 0));
        model.onRepoInfo(-1, new RepoInfo.Unavailable("late"));
        assertTrue(model.state().open().git().isEmpty());
        assertTrue(model.state().open().info().isEmpty());
    }

    @Test
    void theCloneAnswersBeforeGitHubsFactsLeaveTheOverviewAsAfterThem() {
        RepoInfo info = new RepoInfo.Details(GH_LUNA, false, Optional.empty(), "main").withTopics(List.of("tui"));
        GitStatus status = new GitStatus("main", Optional.of("origin/main"), 1, 0, 0, 0);
        ContentClient.Readme readme = new ContentClient.Readme("README.md", "# gh-luna");
        AppModel factsFirst = overviewOf(info);
        long first = factsFirst.state().open().requestId();
        factsFirst.onGitStatus(first, status);
        factsFirst.onFiles(first, List.of("README.md"));
        factsFirst.onLocalReadme(first, Optional.of(readme));

        AppModel model = model(Optional.of(clone(GH_LUNA, "/work/gh-luna")), Optional.empty(), false);
        model.start();
        long id = model.state().open().requestId();
        model.onGitStatus(id, status);
        model.onFiles(id, List.of("README.md"));
        model.onLocalReadme(id, Optional.of(readme));
        model.onRepoInfo(id, info);

        assertEquals(factsFirst.state().open(), model.state().open());
    }

    @Test
    void refreshOnTheRepositoryScreenReadsItAgain() {
        AppModel model = openRow(1);
        long id = model.state().open().requestId();
        model.onRepoDone(id);
        model.onWorkDone(id);
        find(model.update(Command.REFRESH), AppModel.Effect.LoadRepo.class);
    }

    @Test
    void startingOnARepositoryLoadsThePickerAndTheRepository() {
        AppModel model = new AppModel(
                new AppModel.Startup(ROOT, Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        AppModel.Effect.Batch batch = assertInstanceOf(AppModel.Effect.Batch.class, model.start());
        assertInstanceOf(AppModel.Effect.Load.class, batch.effects().get(0));
        find(batch.effects().get(1), AppModel.Effect.LoadRepo.class);
    }

    private static final RepoRef PARENT = new RepoRef("upstream", "gh-luna");
    private static final RepoRef SOURCE = new RepoRef("origin", "gh-luna");

    private static AppModel overviewOf(RepoInfo info) {
        AppModel model = model(Optional.of(clone(GH_LUNA, "/work/gh-luna")), Optional.empty(), false);
        model.start();
        model.onRepoInfo(model.state().open().requestId(), info);
        return model;
    }

    @Test
    void upstreamOnTheOverviewOpensTheParentAtOnce() {
        AppModel model = overviewOf(new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main"));
        Effect effect = model.update(Command.UPSTREAM);
        assertEquals(PARENT, model.state().open().repo());
        assertEquals(PARENT, find(effect, Effect.LoadRepo.class).repo());
        assertTrue(model.state().upstream().isEmpty());
    }

    /** The clone of the fork GH_LUNA, whose upstream remote names PARENT. */
    private static LocalClone forkClone() {
        Match origin = new Match(new Remote("origin", "git@github.com:" + GH_LUNA.fullName() + ".git"), GH_LUNA);
        Match upstream = new Match(new Remote("upstream", "https://github.com/" + PARENT.fullName()), PARENT);
        return new LocalClone(GH_LUNA, Path.of("/work/gh-luna"), origin, List.of(origin, upstream));
    }

    /** Inside the clone of the fork GH_LUNA, with gh-luna started in {@code root}. */
    private static AppModel insideForkClone(Path root, Optional<RepoRef> requested) {
        AppModel model = new AppModel(
                new AppModel.Startup(
                        root,
                        Optional.of(forkClone()),
                        requested,
                        false,
                        ROOT,
                        new WorktreeFolders(Path.of("/data/worktrees"))),
                TestClock.FIXED);
        model.start();
        return model;
    }

    @Test
    void upstreamFromAForkCloneKeepsTheClone() {
        // Started below the clone's top: the scan never finds the clone, the model still knows it
        AppModel model = insideForkClone(Path.of("/work/gh-luna/src"), Optional.empty());
        assertEquals(GH_LUNA, model.state().open().repo());
        model.onRepoInfo(
                model.state().open().requestId(), new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main"));

        Effect effect = model.update(Command.UPSTREAM);

        assertEquals(PARENT, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), model.state().open().path());
        assertEquals(
                Optional.of(Path.of("/work/gh-luna")),
                find(effect, Effect.LoadRepo.class).path());
    }

    @Test
    void theParentAndTheForkKeepTheCloneTheListFound() {
        AppModel model = picker();
        long load = startLoad(model).requestId();
        model.onLocals(load, List.of(forkClone()));
        model.update(Command.MOVE_DOWN);
        assertEquals(GH_LUNA, model.state().picker().selected().orElseThrow().repo());
        model.update(Command.OPEN);
        assertEquals(GH_LUNA, model.state().open().repo());
        model.onRepoInfo(
                model.state().open().requestId(), new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main"));

        model.update(Command.UPSTREAM);
        assertEquals(PARENT, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), model.state().open().path(), "f keeps the clone");
        model.onRepoInfo(
                model.state().open().requestId(), new RepoInfo.Details(PARENT, false, Optional.empty(), "main"));

        long id = assertInstanceOf(Effect.FindForks.class, model.update(Command.FORKS))
                .requestId();
        model.onForks(id, RepoForks.of(List.of(GH_LUNA)));
        model.update(Command.OPEN);

        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), model.state().open().path(), "F keeps the clone");
    }

    @Test
    void theParentKeepsTheCloneGhLunaWasStartedIn() {
        AppModel model = insideForkClone(Path.of("/work/gh-luna"), Optional.of(PARENT));
        assertEquals(PARENT, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/gh-luna")), model.state().open().path());
    }

    @Test
    void aCloneMadeFromInsideACloneGoesBesideIt() {
        AppModel model = insideForkClone(Path.of("/work/gh-luna"), Optional.of(DOTFILES));
        assertTrue(model.state().open().path().isEmpty());
        assertEquals(ROOT, model.state().open().root());
        assertEquals(
                "Clone octocat/dotfiles into " + ROOT.resolve("dotfiles"),
                RepoPlan.of(model.state().open()).cloneOffer().orElseThrow().text());
    }

    @Test
    void upstreamOffersAChoiceWhenParentAndSourceDiffer() {
        AppModel model = overviewOf(
                new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main", Optional.of(SOURCE), false));
        assertEquals(Effect.NONE, model.update(Command.UPSTREAM));
        assertEquals(
                List.of(PARENT, SOURCE), model.state().upstream().orElseThrow().options());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(SOURCE, model.state().open().repo());
        assertTrue(model.state().upstream().isEmpty());
    }

    @Test
    void escClosesTheUpstreamChoiceAndOtherKeysWait() {
        AppModel model = overviewOf(
                new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main", Optional.of(SOURCE), false));
        model.update(Command.UPSTREAM);
        assertEquals(Effect.NONE, model.update(Command.SYNC_FORK));
        assertTrue(model.state().open().proposed().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().upstream().isEmpty());
        assertEquals(GH_LUNA, model.state().open().repo());
    }

    @Test
    void upstreamWaitsForTheRunningOperationSoItsResultStillLands() {
        AppModel model = overviewOf(new RepoInfo.Details(GH_LUNA, true, Optional.of(PARENT), "main"));
        model.update(Command.SYNC_FORK);
        Effect.Run run = find(model.update(Command.OPEN), Effect.Run.class);

        assertEquals(Effect.NONE, model.update(Command.UPSTREAM));

        assertEquals(GH_LUNA, model.state().open().repo());
        assertEquals(
                "Wait for the running operation to finish",
                model.state().open().note().orElseThrow().text());
        model.onOperationDone(
                new OperationResult(run.requestId(), RepoOperation.SYNC_FORK, true, "Synced", Optional.empty()));
        assertTrue(model.state().open().running().isEmpty());
    }

    @Test
    void upstreamOfANonForkLeavesANote() {
        AppModel model = overviewOf(new RepoInfo.Details(GH_LUNA, false, Optional.empty(), "main"));
        model.update(Command.UPSTREAM);
        assertEquals(GH_LUNA, model.state().open().repo());
        assertFalse(model.state().open().note().orElseThrow().ok());
    }

    @Test
    void upstreamFromThePickerAsksGitHubThenOpens() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        RepoRef selected = model.state().picker().selected().orElseThrow().repo();
        Effect.FindUpstream find = assertInstanceOf(Effect.FindUpstream.class, model.update(Command.UPSTREAM));
        assertEquals(selected, find.fork());
        assertTrue(model.state().upstream().orElseThrow().loading());
        assertEquals(Effect.NONE, model.onUpstream(find.requestId() + 1, new RepoInfo.Unavailable("late")));
        Effect open =
                model.onUpstream(find.requestId(), new RepoInfo.Details(selected, true, Optional.of(PARENT), "main"));
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(PARENT, find(open, Effect.LoadRepo.class).repo());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void upstreamFromThePickerShowsWhyItFailed() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        Effect.FindUpstream find = (Effect.FindUpstream) model.update(Command.UPSTREAM);
        model.onUpstream(find.requestId(), new RepoInfo.Unavailable("offline"));
        assertEquals(
                Optional.of("offline"), model.state().upstream().orElseThrow().note());
        model.update(Command.OPEN);
        assertTrue(model.state().upstream().isEmpty());
        assertEquals(Screen.PICKER, model.state().screen());
    }

    private static final RepoRef MINE = new RepoRef("octocat", "gh-luna-fork");
    private static final RepoRef CLONED = new RepoRef("someone", "gh-luna");
    private static final RepoRef STRANGER = new RepoRef("stranger", "gh-luna");

    private static final RepoRef ORGANISATION = new RepoRef("My-Org", "gh-luna");

    @Test
    void theUsersOnlyForkStillGoesToThePopup() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        Effect.FindForks find = assertInstanceOf(Effect.FindForks.class, model.update(Command.FORKS));
        assertEquals(Optional.of("octocat"), find.login());
        assertTrue(model.state().upstream().orElseThrow().loading());
        assertEquals(Effect.NONE, model.onForks(find.requestId() + 1, RepoForks.of(List.of(MINE))));
        assertEquals(Effect.NONE, model.onForks(find.requestId(), RepoForks.of(List.of(MINE))));
        assertEquals(Screen.PICKER, model.state().screen());
        assertEquals(List.of(MINE), model.state().upstream().orElseThrow().options());
        Effect open = model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(MINE, find(open, Effect.LoadRepo.class).repo());
        assertTrue(model.state().upstream().isEmpty());
    }

    @Test
    void everyForkGoesToThePopupTheUsersAndTheirOrganisationsFirst() {
        AppModel model = withOwners(loaded(picker()), "my-org");
        model.update(Command.MOVE_DOWN);
        long id = assertInstanceOf(Effect.FindForks.class, model.update(Command.FORKS))
                .requestId();
        long scan = model.state().picker().requestId();
        model.onLocals(scan, List.of(clone(GH_LUNA, "/work/gh-luna"), clone(CLONED, "/work/someone")));
        assertEquals(Effect.NONE, model.onForks(id, RepoForks.of(List.of(CLONED, STRANGER, ORGANISATION, MINE))));
        AppState.Upstream popup = model.state().upstream().orElseThrow();
        assertEquals(AppState.Upstream.Kind.FORK, popup.kind());
        assertEquals(List.of(MINE, ORGANISATION, CLONED, STRANGER), popup.options());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(CLONED, model.state().open().repo());
        assertEquals(Optional.of(Path.of("/work/someone")), model.state().open().path());
    }

    @Test
    void theForkPopupPagesAndJumpsToItsEnds() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        long id = ((Effect.FindForks) model.update(Command.FORKS)).requestId();
        List<RepoRef> forks = new ArrayList<>();
        for (int index = 0; index < 50; index++) {
            forks.add(new RepoRef("user" + index, "gh-luna"));
        }
        model.onForks(id, RepoForks.of(forks));
        int page = AppView.upstreamRows(24);
        model.update(Command.PAGE_DOWN, 10, 80, 24);
        assertEquals(page, model.state().upstream().orElseThrow().cursor());
        model.update(Command.PAGE_UP, 10, 80, 24);
        assertEquals(0, model.state().upstream().orElseThrow().cursor());
        model.update(Command.END, 10, 80, 24);
        assertEquals(49, model.state().upstream().orElseThrow().cursor());
        model.update(Command.HOME, 10, 80, 24);
        assertEquals(0, model.state().upstream().orElseThrow().cursor());
    }

    @Test
    void anotherOwnersForkOpensFromThePopup() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        long id = ((Effect.FindForks) model.update(Command.FORKS)).requestId();
        model.onForks(id, RepoForks.of(List.of(STRANGER)));
        assertEquals(List.of(STRANGER), model.state().upstream().orElseThrow().options());
        model.update(Command.OPEN);
        assertEquals(STRANGER, model.state().open().repo());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void noForkLeavesANoteInThePopup() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_DOWN);
        long id = ((Effect.FindForks) model.update(Command.FORKS)).requestId();
        model.onForks(id, RepoForks.of(List.of()));
        assertTrue(model.state().upstream().orElseThrow().note().orElseThrow().endsWith("has no fork"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().upstream().isEmpty());
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void forksFromTheOverviewAskAboutTheOpenRepository() {
        AppModel model = overviewOf(new RepoInfo.Details(GH_LUNA, false, Optional.empty(), "main"));
        Effect.FindForks find = assertInstanceOf(Effect.FindForks.class, model.update(Command.FORKS));
        assertEquals(GH_LUNA, find.repo());
        model.onForks(find.requestId(), RepoForks.failed("offline"));
        assertEquals(
                Optional.of("offline"), model.state().upstream().orElseThrow().note());
    }

    @Test
    void helpFilterTypesKeepsAndClearsItsKeyword() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        model.update(Command.START_FILTER);
        assertTrue(model.state().help().typing());
        // While typing, q is a letter of the keyword and does not quit
        model.update(new Action.Type('q'));
        model.update(new Action.Type('?'));
        assertEquals("q?", model.state().help().keyword());
        model.update(Command.BACKSPACE);
        assertEquals("q", model.state().help().keyword());
        // Enter keeps the keyword and gives the keys back to the popup
        model.update(Command.OPEN);
        assertFalse(model.state().help().typing());
        assertEquals("q", model.state().help().keyword());
        assertTrue(model.state().helpVisible());
        // Esc clears the keyword first, then closes the popup
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", model.state().help().keyword());
        assertTrue(model.state().helpVisible());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().helpVisible());
    }

    @Test
    void escapeWhileTypingClearsTheKeywordAndStopsTyping() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        model.update(Command.START_FILTER);
        model.update(new Action.Type('x'));
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().help().typing());
        assertEquals("", model.state().help().keyword());
        assertTrue(model.state().helpVisible());
    }

    @Test
    void helpClosesWithItsQuestionMarkEvenWithAKeyword() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP);
        model.update(Command.START_FILTER);
        model.update(new Action.Type('a'));
        model.update(Command.OPEN);
        model.update(Command.TOGGLE_HELP);
        assertFalse(model.state().helpVisible());
        // Reopened, the popup starts with every shortcut
        model.update(Command.TOGGLE_HELP);
        assertEquals("", model.state().help().keyword());
    }

    @Test
    void helpScrollsToItsLastRowAndTypingStartsOver() {
        AppModel model = picker();
        model.update(Command.TOGGLE_HELP, 10, 80, 24);
        int last = KeyMap.helpRows(KeyMap.SECTIONS) - 22;
        model.update(Command.END, 10, 80, 24);
        assertEquals(last, model.state().help().scroll());
        model.update(Command.MOVE_DOWN, 10, 80, 24);
        assertEquals(last, model.state().help().scroll());
        model.update(Command.HOME, 10, 80, 24);
        assertEquals(0, model.state().help().scroll());
        model.update(Command.PAGE_DOWN, 10, 80, 24);
        assertEquals(10, model.state().help().scroll(), "a page of ten rows");
        model.update(Command.START_FILTER, 10, 80, 24);
        model.update(new Action.Type('q'), 10, 80, 24);
        assertEquals(0, model.state().help().scroll());
    }
}
