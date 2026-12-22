package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.process.Executables;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The local scope of the repository picker, the key o that opens a pull request or an issue in the browser, and O that
 * copies the same link.
 */
class LocalScopeAndBrowserTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");

    @Test
    void localIsTheFirstScopeOfTheDialogAndNeedsNoGitHub() {
        assertEquals("local", RepoScope.label(new RepoScope.Local(), Optional.empty()));
        assertTrue(RepoScope.includes(new RepoScope.Local(), GH_LUNA, Optional.of("someone")));

        AppModel picker = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        assertInstanceOf(
                RepoScope.Local.class, picker.state().picker().options().get(0));
    }

    @Test
    void oOnTheDashboardOpensTheSelectedItem() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.LoadDashboard) ((Effect.Batch) model.start())
                        .effects().stream()
                                .filter(Effect.LoadDashboard.class::isInstance)
                                .findFirst()
                                .orElseThrow())
                .requestId();
        WorkItem pull = WorkNavigationTest.pull(GH_LUNA, 42);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull)));

        Effect effect = model.update(Command.OPEN_BROWSER);

        assertEquals(new Effect.OpenUrl(pull.url()), effect);
    }

    @Test
    void oOnAPullRequestScreenOpensThatPullRequest() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        Effect effect = model.update(Command.OPEN_BROWSER);

        assertEquals(new Effect.OpenUrl("https://github.com/octocat/gh-luna/pull/42"), effect);
    }

    @Test
    void capitalOOnTheDashboardCopiesTheLinkOWouldOpen() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.LoadDashboard) ((Effect.Batch) model.start())
                        .effects().stream()
                                .filter(Effect.LoadDashboard.class::isInstance)
                                .findFirst()
                                .orElseThrow())
                .requestId();
        WorkItem pull = WorkNavigationTest.pull(GH_LUNA, 42);
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(pull)));

        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_LINK));
        assertEquals(pull.url(), copy.text());

        model.onCopied(new AppState.OpenRepo.Note(true, "Copied " + copy.what()));
        assertEquals(
                "Copied " + pull.url(),
                model.state().dashboard().bulk().note().orElseThrow().text());
        assertTrue(AppView.hintsFor(model.state()).contains(KeyMap.COPY_LINK_HINT));
    }

    @Test
    void capitalOOnAPullRequestScreenCopiesItsLinkAndSaysSo() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_LINK));
        assertEquals("https://github.com/octocat/gh-luna/pull/42", copy.text());

        model.onCopied(new AppState.OpenRepo.Note(true, "Copied " + copy.what()));
        assertEquals(
                "Copied https://github.com/octocat/gh-luna/pull/42",
                model.state()
                        .open()
                        .work()
                        .pull()
                        .orElseThrow()
                        .note()
                        .orElseThrow()
                        .text());
        List<String> keys =
                AppView.hintsFor(model.state()).stream().map(KeyMap.Hint::key).toList();
        assertEquals(keys.indexOf("o") + 1, keys.indexOf("O"), keys.toString());
    }

    @Test
    void capitalOWithNothingToOpenCopiesNothing() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        assertEquals(Effect.NONE, model.update(Command.COPY_LINK));
    }

    @Test
    void oWithNothingSelectedDoesNothing() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        assertEquals(Effect.NONE, model.update(Command.OPEN_BROWSER));
    }

    @Test
    void onlyGitHubLinksReachTheBrowser() {
        assertTrue(Browser.accepts("https://github.com/octocat/gh-luna/pull/42"));
        assertFalse(Browser.accepts("file:///etc/passwd"));
        assertFalse(Browser.accepts("https://github.com/x y"));
        assertFalse(Browser.accepts("https://evil.example/\"; rm"));
        assertThrows(IllegalArgumentException.class, () -> Browser.open("javascript:alert(1)"));
    }

    @Test
    void eachSystemHasItsOwnOpener() {
        String link = "https://github.com/octocat/gh-luna/issues/7";
        assertEquals(List.of("open", link), Browser.command("Mac OS X", link));
        assertEquals(
                List.of(Executables.system("rundll32"), "url.dll,FileProtocolHandler", link),
                Browser.command("Windows 11", link));
        assertEquals(List.of("xdg-open", link), Browser.command("Linux", link));
    }
}
