package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoCatalog;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The filter of the repository list: Enter asks GitHub's repository search, so a repository of any owner, and its
 * forks, can be found by name and opened without cloning it.
 */
class SearchRepositoriesTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef MY_FORK = new RepoRef("octocat", "opencode");
    private static final RepoRef OTHER = new RepoRef("octocat", "notes");
    private static final RepoRef ORIGINAL = new RepoRef("anomalyco", "opencode");
    private static final RepoRef THEIR_FORK = new RepoRef("someone", "opencode");
    private static final RepoRef CLONED = new RepoRef("octocat", "opencode-cli");

    private static AppModel list() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(
                id,
                List.of(new LocalClone(
                        CLONED,
                        ROOT.resolve("opencode-cli"),
                        new Match(new Remote("origin", "git@github.com:" + CLONED.fullName()), CLONED))));
        model.onOwners(id, new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        model.onRemote(
                id,
                new RepoListing.Listed(
                        "octocat", "GH_TOKEN", List.of(MY_FORK, OTHER), Map.of(MY_FORK, new RepoFlags(true, false))));
        return model;
    }

    private static void type(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static FoundRepos found() {
        return new FoundRepos(
                List.of(ORIGINAL, MY_FORK, THEIR_FORK),
                Map.of(MY_FORK, new RepoFlags(true, false), THEIR_FORK, new RepoFlags(true, false)),
                Map.of(),
                Map.of(ORIGINAL, 41_234, MY_FORK, 0, THEIR_FORK, 3),
                2417);
    }

    private static List<String> shown(AppModel model) {
        return model.state().picker().rows().stream()
                .map(row -> switch (row) {
                    case PickerState.Row.Header header -> "# " + header.group();
                    case PickerState.Row.Item item -> item.entry().repo().fullName();
                })
                .toList();
    }

    private static String screen(AppModel model) {
        return Frames.toPlainText(Frames.render(
                new AppView(Theme.MONO, "1.2.3", TestClock.FIXED).render(model.state(), 120, 40), 120, 40));
    }

    @Test
    void enterWhileTypingAsksGitHubsRepositorySearchInsteadOfOpening() {
        AppModel model = list();
        type(model, "opencode -is:archived owner:anomalyco");
        assertEquals(KeyMap.SEARCH_HINTS, AppView.hintsFor(model.state()));
        assertTrue(screen(model).contains("Enter searches all of GitHub's repositories"), screen(model));

        Effect.SearchRepos search = assertInstanceOf(Effect.SearchRepos.class, model.update(Command.OPEN));

        assertEquals("opencode archived:false user:anomalyco fork:true", search.terms());
        assertFalse(model.state().picker().filtering(), "the keys are commands again");
        assertEquals(Screen.PICKER, model.state().screen());
        assertTrue(screen(model).contains("Searching GitHub for repositories matching"), screen(model));
    }

    @Test
    void whatGitHubFoundShowsUnderItsOwnGroupAndTheListKeepsItsRepositories() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        assertEquals(
                List.of(
                        "# " + RepoCatalog.LOCAL_GROUP,
                        CLONED.fullName(),
                        "# " + RepoCatalog.PERSONAL,
                        "octocat/opencode"),
                shown(model));

        model.onRepoSearch(search.requestId(), found());

        assertEquals(
                List.of(
                        "# " + RepoCatalog.LOCAL_GROUP,
                        CLONED.fullName(),
                        "# " + RepoCatalog.PERSONAL,
                        "octocat/opencode",
                        "# " + PickerSearch.GROUP,
                        "anomalyco/opencode",
                        "someone/opencode"),
                shown(model));
        String screen = screen(model);
        assertTrue(screen.contains("2417 found on GitHub"), screen);
        assertTrue(screen.contains("GitHub gives its best 3 of 2417: narrow the keyword"), screen);
        assertTrue(screen.contains("★ 41.2k"), screen);
    }

    @Test
    void searchingTheSameKeywordAgainKeepsWhatWasFoundUntilGitHubAnswers() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        model.onRepoSearch(search.requestId(), found());
        List<String> before = shown(model);

        model.update(Command.START_FILTER);
        Effect.SearchRepos again = assertInstanceOf(Effect.SearchRepos.class, model.update(Command.OPEN));

        assertEquals(search.terms(), again.terms());
        assertEquals(before, shown(model));
        assertTrue(screen(model).contains("2417 found on GitHub"), screen(model));
    }

    @Test
    void aFoundRepositoryOpensWithoutACloneAndEscComesBackToTheSearch() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        model.onRepoSearch(search.requestId(), found());
        model.update(Command.END);
        model.update(Command.MOVE_UP);
        assertEquals(ORIGINAL, model.state().picker().selected().orElseThrow().repo());

        model.update(Command.OPEN);

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(ORIGINAL, model.state().open().repo());
        assertTrue(model.state().open().path().isEmpty(), "opened from GitHub, not cloned");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.PICKER, model.state().screen());
        assertEquals(ORIGINAL, model.state().picker().selected().orElseThrow().repo());
        assertTrue(shown(model).contains("someone/opencode"), "the search is still shown");
    }

    @Test
    void aSearchThatStartsOnNothingPutsTheCursorOnTheFirstRepositoryFound() {
        AppModel model = list();
        type(model, "zig");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        assertTrue(model.state().picker().rows().isEmpty());

        model.onRepoSearch(search.requestId(), new FoundRepos(List.of(THEIR_FORK), Map.of(), Map.of(), Map.of(), 1));

        assertEquals(THEIR_FORK, model.state().picker().selected().orElseThrow().repo());
    }

    @Test
    void anotherKeywordShowsOnlyTheListsOwnMatchesUntilEnterSearchesIt() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        model.onRepoSearch(search.requestId(), found());

        type(model, "-cli");

        assertFalse(shown(model).contains("anomalyco/opencode"), shown(model).toString());
        assertInstanceOf(Effect.SearchRepos.class, model.update(Command.OPEN));
    }

    @Test
    void enterOnceTypingEndsOpensTheRepositoryUnderTheCursor() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        model.onRepoSearch(search.requestId(), found());

        assertFalse(model.update(Command.OPEN) instanceof Effect.SearchRepos);
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void anOlderSearchAnsweringLateChangesNothing() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos first = (Effect.SearchRepos) model.update(Command.OPEN);
        model.update(Command.START_FILTER);
        model.update(new Action.Type('x'));
        Effect.SearchRepos second = (Effect.SearchRepos) model.update(Command.OPEN);

        model.onRepoSearch(first.requestId(), found());

        assertTrue(model.state().picker().search().isSearching());
        model.onRepoSearch(second.requestId(), found());
        assertTrue(shown(model).contains("someone/opencode"));
    }

    @Test
    void aFailedSearchKeepsTheListsOwnMatchesAndSaysWhy() {
        AppModel model = list();
        type(model, "opencode");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);

        model.onRepoSearchFailed(search.requestId(), "GitHub's search limit is spent until 12:00:00");

        assertEquals(
                List.of(
                        "# " + RepoCatalog.LOCAL_GROUP,
                        CLONED.fullName(),
                        "# " + RepoCatalog.PERSONAL,
                        "octocat/opencode"),
                shown(model));
        String screen = screen(model);
        assertTrue(screen.contains("Cannot search GitHub: GitHub's search limit is spent until 12:00:00"), screen);
    }

    @Test
    void gHLunasOwnQualifiersAreCheckedOnWhatGitHubFound() {
        AppModel model = list();
        type(model, "opencode is:cloned");
        Effect.SearchRepos search = (Effect.SearchRepos) model.update(Command.OPEN);
        assertEquals("opencode fork:true", search.terms());

        model.onRepoSearch(search.requestId(), found());

        assertEquals(List.of("# " + RepoCatalog.LOCAL_GROUP, CLONED.fullName()), shown(model));
    }

    @Test
    void theLocalScopeAsksGitHubForNothing() {
        AppModel model = list();
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.HOME);
        model.update(Command.OPEN);
        assertInstanceOf(RepoScope.Local.class, model.state().picker().scope());
        type(model, "opencode");

        assertEquals(KeyMap.FILTER_HINTS, AppView.hintsFor(model.state()));
        assertFalse(model.update(Command.OPEN) instanceof Effect.SearchRepos);
    }

    @Test
    void theKeywordBecomesGitHubsTerms() {
        assertEquals("opencode fork:true", PickerSearch.terms("opencode"));
        assertEquals("opencode fork:only", PickerSearch.terms("opencode is:fork"));
        assertEquals("opencode fork:false", PickerSearch.terms("opencode -is:fork"));
        assertEquals("is:private archived:true fork:true", PickerSearch.terms("is:private is:archived"));
        assertEquals("is:private fork:true", PickerSearch.terms("-is:public"));
        assertEquals("language:go stars:>100 fork:true", PickerSearch.terms("language:go stars:>100"));
        assertEquals("cli -user:octocat fork:true", PickerSearch.terms("cli -owner:octocat is:gone"));
        assertFalse(PickerSearch.searchable("is:cloned -is:gone"));
        assertTrue(PickerSearch.searchable("opencode is:cloned"));
    }

    @Test
    void aClickWhileTypingOpensTheRepositoryInsteadOfSearching() {
        AppModel model = list();
        type(model, "notes");
        int row = shown(model).indexOf(OTHER.fullName());

        model.update(new Action.Pick(Optional.empty(), row));

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(OTHER, model.state().open().repo());
    }

    @Test
    void theFilterOpensOnTheRepositoryUnderTheCursor() {
        AppModel model = list();
        model.update(Command.END);
        int cursor = model.state().picker().clampedCursor();
        assertTrue(cursor > 1);

        model.update(Command.START_FILTER);

        assertEquals(cursor, model.state().picker().clampedCursor());
    }

    @Test
    void theScopeDialogKeepsItsOptionWhenTheOrganisationsArrive() {
        AppModel model = list();
        model.update(Command.CHANGE_SCOPE);
        model.update(Command.END);
        RepoScope chosen = model.state().picker().chosenOption();

        model.onOwners(
                model.state().picker().requestId(),
                new RepoListing.Owners("octocat", "GH_TOKEN", List.of("acme", "beta")));

        assertEquals(chosen, model.state().picker().chosenOption());
    }
}
