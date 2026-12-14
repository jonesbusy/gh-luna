package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The local scope of the repository picker, and the key o that opens a pull request or an issue in the browser. */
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
        assertEquals(List.of("rundll32", "url.dll,FileProtocolHandler", link), Browser.command("Windows 11", link));
        assertEquals(List.of("xdg-open", link), Browser.command("Linux", link));
    }
}
