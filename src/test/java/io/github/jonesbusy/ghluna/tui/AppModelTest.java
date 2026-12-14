package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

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
        return new AppModel(new AppModel.Startup(ROOT, enclosing, requested, pick));
    }

    private static AppModel picker() {
        return model(Optional.empty(), Optional.empty(), false);
    }

    /** Starts a load and answers it, so the picker has rows to move through. */
    private static AppModel loaded(AppModel model) {
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of(clone(GH_LUNA, "/work/gh-luna")));
        model.onRemote(id, new RepoListing.Listed("octocat", "test", List.of(GH_LUNA, DOTFILES, PLUGIN)));
        return model;
    }

    @Test
    void outsideAClonePickerOpens() {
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
        AppModel.Effect.Load first = (AppModel.Effect.Load) model.start();
        model.update(Command.REFRESH);
        model.onRemote(first.requestId(), new RepoListing.Listed("old", "x", List.of()));
        assertTrue(model.state().picker().remote().isEmpty(), "a stale answer must not end the newer load");
        assertFalse(model.state().picker().scanned());
    }

    @Test
    void groupsOwnRepositoriesFirst() {
        AppState state = loaded(picker()).state();
        List<RepoRef> order =
                state.picker().visible().stream().map(entry -> entry.repo()).toList();
        // Personal first, sorted by name inside the group; the organisation after it
        assertEquals(List.of(DOTFILES, GH_LUNA, PLUGIN), order);
        assertEquals("Personal", state.picker().visible().get(0).group());
    }

    @Test
    void cursorMovesAndStaysInside() {
        AppModel model = loaded(picker());
        model.update(Command.MOVE_UP);
        assertEquals(0, model.state().picker().clampedCursor());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(2, model.state().picker().clampedCursor());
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
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onRemote(id, new RepoListing.Partial("octocat", "GH_TOKEN", List.of(GH_LUNA)));
        assertTrue(model.state().picker().loadingRemote());
        assertEquals(1, model.state().picker().found().orElseThrow().repos().size());

        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", List.of(GH_LUNA, DOTFILES)));
        assertFalse(model.state().picker().loadingRemote());
        assertEquals(2, model.state().picker().found().orElseThrow().repos().size());
    }

    @Test
    void aPageFromAnOlderLoadIsIgnored() {
        AppModel model = picker();
        long first = ((AppModel.Effect.Load) model.start()).requestId();
        model.update(Command.REFRESH);
        model.onRemote(first, new RepoListing.Partial("old", "x", List.of(PLUGIN)));
        assertTrue(model.state().picker().remote().isEmpty());
    }

    @Test
    void quitIsAnEffect() {
        assertEquals(AppModel.Effect.QUIT, picker().update(Command.QUIT));
        assertEquals(AppModel.Effect.NONE, picker().update(Command.NONE));
    }
}
