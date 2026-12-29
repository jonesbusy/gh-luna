package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Headless render tests at fixed sizes. Update the golden file with {@code ./mvnw test -Dgolden.update=true} and
 * review the diff.
 */
class AppViewTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3");
    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef DOTFILES = new RepoRef("octocat", "dotfiles");
    private static final RepoRef PLUGIN = new RepoRef("jenkins-infra", "plugin-modernizer");

    private static LocalClone clone(RepoRef repo) {
        Remote remote = new Remote("origin", "git@github.com:" + repo.fullName() + ".git");
        return new LocalClone(repo, ROOT.resolve(repo.name()), new Match(remote, repo));
    }

    /** A picker with a scan result, and the given GitHub answer (empty means still loading). */
    private static AppModel picker(Optional<RepoListing> remote) {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of(clone(GH_LUNA)));
        remote.ifPresent(listing -> model.onRemote(id, listing));
        return model;
    }

    private static RepoListing.Listed listed() {
        return new RepoListing.Listed("octocat", "GH_TOKEN", List.of(GH_LUNA, DOTFILES, PLUGIN));
    }

    // Paths print with the platform separator: the golden frames use "/" everywhere
    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height))
                .replace('\\', '/');
    }

    @Test
    void pickerMatchesTheGoldenFrame() throws IOException {
        String actual = frame(picker(Optional.of(listed())), 80, 24);
        String name = "picker-80x24.txt";
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
        }
        try (InputStream in = Objects.requireNonNull(getClass().getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
    }

    @Test
    void loadingStateSaysWhatIsHappening() {
        String frame = frame(picker(Optional.empty()), 80, 24);
        assertTrue(frame.contains("Asking GitHub for the repositories of this scope"), frame);
        assertTrue(frame.contains("⋯ loading"), frame);
        assertTrue(frame.contains("octocat/gh-luna"), frame);
    }

    @Test
    void partialListingSaysHowFarItHasGot() {
        AppModel model = picker(Optional.of(new RepoListing.Partial("octocat", "GH_TOKEN", List.of(GH_LUNA))));
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("1 repositories so far, still loading"), frame);
        assertTrue(frame.contains("⋯ 1 repos"), frame);
    }

    @Test
    void eachRepositorySitsUnderTheGroupThatSaysWhereItWasFound() {
        String frame = frame(picker(Optional.of(listed())), 80, 24);
        assertTrue(frame.contains("octocat/gh-luna"), frame);
        assertFalse(frame.contains("local · API"), "the group says it: " + frame);
        assertTrue(frame.contains("jenkins-infra/plugin-modernizer"), frame);
        assertTrue(frame.contains("▾ Cloned locally (1)"), frame);
        assertTrue(frame.contains("▾ Personal (1)"), frame);
        assertTrue(frame.contains("▾ jenkins-infra (1)"), frame);
    }

    @Test
    void noTokenShowsLocalClonesAndHowToSignIn() {
        String frame = frame(picker(Optional.of(new RepoListing.NoToken())), 80, 24);
        assertTrue(frame.contains("! No GitHub token"), frame);
        assertTrue(frame.contains("gh auth login"), frame);
        assertTrue(frame.contains("GH_TOKEN"), frame);
        assertTrue(frame.contains("octocat/gh-luna"), frame);
        assertTrue(frame.contains("! no token"), frame);
    }

    @Test
    void rejectedTokenShowsHowToRefresh() {
        String frame = frame(picker(Optional.of(new RepoListing.Rejected("GH_TOKEN"))), 80, 24);
        assertTrue(frame.contains("GitHub rejected the token from GH_TOKEN"), frame);
        assertTrue(frame.contains("gh auth refresh"), frame);
        assertTrue(frame.contains("✗ token rejected"), frame);
    }

    @Test
    void failureShowsTheMessage() {
        String frame = frame(picker(Optional.of(new RepoListing.Failed("Connection refused"))), 80, 24);
        assertTrue(frame.contains("Could not list repositories: Connection refused"), frame);
        assertTrue(frame.contains("✗ offline or error"), frame);
    }

    @Test
    void emptyFolderSaysHowToFindClones() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), true), TestClock.FIXED);
        long id = ((AppModel.Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        model.onRemote(id, new RepoListing.Listed("octocat", "GH_TOKEN", List.of()));
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("No repositories in this scope."), frame);
        assertTrue(frame.contains("c to choose another scope"), frame);
    }

    @Test
    void filterShowsTypedTextAndNoMatches() {
        AppModel model = picker(Optional.of(listed()));
        model.update(Action.Command.START_FILTER);
        model.update(new Action.Type('q'));
        model.update(new Action.Type('q'));
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("/ qq▏"), frame);
        assertTrue(frame.contains("No repository matches \"qq\"."), frame);
        assertTrue(frame.contains("type  to filter"), frame);
    }

    @Test
    void repositoryScreenWithAndWithoutALocalClone() {
        // Rows: Cloned locally heading, gh-luna (cloned), Personal heading, dotfiles (GitHub only)
        AppModel cloned = picker(Optional.of(listed()));
        cloned.update(Action.Command.MOVE_DOWN);
        cloned.update(Action.Command.OPEN);
        String clonedFrame = frame(cloned, 80, 24);
        assertTrue(clonedFrame.contains("Local clone") && clonedFrame.contains("/work/gh-luna"), clonedFrame);
        assertTrue(clonedFrame.contains("Reading the clone"), clonedFrame);
        assertTrue(clonedFrame.contains("Changes"), clonedFrame);

        AppModel remoteOnly = picker(Optional.of(listed()));
        for (int i = 0; i < 3; i++) {
            remoteOnly.update(Action.Command.MOVE_DOWN);
        }
        remoteOnly.update(Action.Command.OPEN);
        String remoteFrame = frame(remoteOnly, 80, 24);
        assertTrue(remoteFrame.contains("not cloned yet"), remoteFrame);
        assertTrue(remoteFrame.contains(" c  clone "), remoteFrame);
    }

    @Test
    void aSavedDashboardSaysWhenItWasSavedAndWhy() {
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().dashboard().requestId();
        model.onDashboard(
                id,
                Dashboard.Group.MINE,
                new Items.Ready(
                        List.of(WorkNavigationTest.pull(GH_LUNA, 42)),
                        Optional.of("Saved copy from 2026-12-14 09:12: GitHub answered HTTP 403 for /search/issues")));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));

        String frame = frame(model, 100, 24);

        assertTrue(frame.contains("! Saved copy from 2026-12-14 09:12: GitHub answered HTTP 403"), frame);
    }

    @Test
    void aSavedRepositoryListSaysWhenItWasSavedAndWhy() {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone = new LocalClone(GH_LUNA, ROOT.resolve("gh-luna"), new Match(remote, GH_LUNA));
        AppModel model =
                new AppModel(new AppModel.Startup(ROOT, Optional.of(clone), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(
                id,
                new Items.Ready(
                        List.of(WorkNavigationTest.pull(GH_LUNA, 42)),
                        Optional.of("Saved copy from 2026-12-14 09:12: GitHub answered HTTP 403")));
        model.update(Action.Command.TAB_PULLS);

        String frame = frame(model, 100, 24);

        assertTrue(frame.contains("! Saved copy from 2026-12-14 09:12: GitHub answered HTTP 403"), frame);
        assertTrue(frame.contains("#42"), frame);
    }

    @Test
    void statusBarShowsKeyHintsOnThePicker() {
        String[] lines = frame(picker(Optional.of(listed())), 80, 24).split("\n");
        String statusBar = lines[lines.length - 1];
        assertTrue(
                statusBar.startsWith("  enter  open  tab  dashboard  /  filter  c  scope  ?  help  q  quit"),
                statusBar);
    }

    @Test
    void aRepositoryAlwaysShowsTheWayBackHelpAndQuit() {
        AppModel model = picker(Optional.of(listed()));
        model.update(Action.Command.MOVE_DOWN);
        model.update(Action.Command.OPEN);
        for (int width : new int[] {80, 60}) {
            String[] lines = frame(model, width, 24).split("\n");
            String statusBar = lines[lines.length - 1];
            // A narrow bar says only "back": the header names the repository list it goes back to
            assertTrue(statusBar.contains("esc  back"), statusBar);
            assertTrue(statusBar.contains("?  help"), statusBar);
            assertTrue(statusBar.contains("q  quit"), statusBar);
        }
    }

    @Test
    void aLongRepositoryNameNeverHidesTheTabs() {
        RepoRef long40 = new RepoRef("an-organisation-with-a-long-name", "a-repository-with-a-long-name-too");
        AppModel model = picker(Optional.of(new RepoListing.Listed("octocat", "GH_TOKEN", List.of(long40))));
        model.update(Action.Command.MOVE_DOWN);
        model.update(Action.Command.MOVE_DOWN);
        model.update(Action.Command.MOVE_DOWN);
        model.update(Action.Command.OPEN);
        String header = frame(model, 80, 24).split("\n")[0];
        // Short of room, the tabs take their short labels before the name is cut further
        assertTrue(
                header.contains("Overview")
                        && header.contains("Pulls")
                        && header.contains("Issues")
                        && header.contains("Actions"),
                header);
        assertTrue(header.contains("an-organisation"), header);
    }

    @Test
    void helpOverlayListsEveryBinding() {
        AppModel model = picker(Optional.of(listed()));
        model.update(Action.Command.TOGGLE_HELP);
        // Taller than the list, so no row is scrolled out of sight
        String frame = frame(model, 80, KeyMap.helpRows(KeyMap.SECTIONS) + 2);
        assertTrue(frame.contains("Keyboard shortcuts · / filter"), frame);
        for (KeyMap.HelpSection section : KeyMap.SECTIONS) {
            assertTrue(frame.contains(section.title()), section.title() + "\n" + frame);
            for (KeyMap.Hint hint : section.hints()) {
                assertTrue(frame.contains(hint.label()), hint.label() + "\n" + frame);
            }
        }
    }

    @Test
    void helpFilterShowsOnlyTheMatchingShortcuts() {
        AppModel model = picker(Optional.of(listed()));
        model.update(Action.Command.TOGGLE_HELP);
        model.update(Action.Command.START_FILTER);
        model.update(new Action.Type('i'));
        model.update(new Action.Type('n'));
        model.update(new Action.Type('b'));
        String frame = frame(model, 80, 24);
        // "inbox" is in the dashboard's row and in two of the inbox's own; no other section has a match
        assertTrue(frame.contains("/ inb▏"), frame);
        assertTrue(frame.contains("Keyboard shortcuts · 3 of "), frame);
        assertTrue(frame.contains("Inbox: done, read, unsubscribe"), frame);
        assertFalse(frame.contains("Pull requests and issues"), frame);
        assertFalse(frame.contains("Approve, review, merge"), frame);
    }

    @Test
    void helpFilterWithNoMatchSaysSo() {
        AppModel model = picker(Optional.of(listed()));
        model.update(Action.Command.TOGGLE_HELP);
        model.update(Action.Command.START_FILTER);
        for (char c : "zzz".toCharArray()) {
            model.update(new Action.Type(c));
        }
        String frame = frame(model, 80, 24);
        assertTrue(frame.contains("No shortcut matches \"zzz\"."), frame);
        assertTrue(frame.contains("Esc clears the keyword."), frame);
    }

    @Test
    void tooSmallBelowTheMinimum() {
        String frame = frame(picker(Optional.empty()), 59, 16);
        assertTrue(frame.contains("Terminal too small"), frame);
        assertTrue(frame.contains("59×16, needs at least 60×16"), frame);
        assertFalse(frame.contains("╭"), frame);
    }

    @Test
    void rendersAtTheMinimumSize() {
        String frame = frame(picker(Optional.of(listed())), 60, 16);
        assertFalse(frame.contains("Terminal too small"), frame);
        // The status bar is cut at the width, so the first hint is the one that must survive
        assertTrue(frame.contains("enter  open"), frame);
    }

    @Test
    void theCursorStaysOnScreenInAShortTerminal() {
        AppModel model = picker(Optional.of(listed()));
        for (int i = 0; i < 5; i++) {
            model.update(Action.Command.MOVE_DOWN);
        }
        String frame = frame(model, 80, 16);
        assertTrue(frame.contains("› "), frame);
        assertTrue(frame.contains("jenkins-infra/plugin-modernizer"), frame);
    }

    @Test
    void theBorderStaysAlignedWithTheLongestRows() {
        // GitHub names are ASCII, so the risk is length: a long path or name must not push the border out
        RepoRef long40 = new RepoRef("an-organisation-with-a-long-name", "a-repository-with-a-long-name-too");
        AppModel model = picker(Optional.of(new RepoListing.Listed("octocat", "GH_TOKEN", List.of(GH_LUNA, long40))));
        Buffer buffer = Frames.render(VIEW.render(model.state(), 80, 24), 80, 24);
        // Rows inside the repository tile, below the context tile and above the status bar
        for (int y = 7; y < 22; y++) {
            assertEquals("│", buffer.get(79, y).symbol(), "right border on row " + y);
        }
    }

    @Test
    void whileAChangeRunsTheBarOffersNoOtherChange() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        assertTrue(lastLine(frame(model, 120, 24)).contains("approve"), frame(model, 120, 24));
        model.update(Action.Command.APPROVE);
        model.update(Action.Command.OPEN);

        String bar = lastLine(frame(model, 120, 24));
        assertFalse(bar.contains("approve"), bar);
        assertFalse(bar.contains("merge"), bar);
        assertTrue(frame(model, 120, 24).contains("Approving …"), frame(model, 120, 24));
    }

    private static String lastLine(String frame) {
        List<String> lines = frame.lines().filter(line -> !line.isBlank()).toList();
        return lines.getLast();
    }

    @Test
    void theHelpScrollsToEveryKeyAtTheMinimumSize() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.update(Action.Command.TOGGLE_HELP, 10, 60, 16);
        String frame = frame(model, 60, 16);
        assertTrue(frame.contains("↑ ↓ scroll"), frame);
        assertTrue(frame.contains("Move; J links"), frame);
        assertFalse(frame.contains("Inbox: done"), frame);
        model.update(Action.Command.END, 10, 60, 16);
        frame = frame(model, 60, 16);
        assertTrue(frame.contains("Inbox: done"), frame);
        assertFalse(frame.contains("Move; J links"), frame);
    }

    @Test
    void theFocusedDashboardTileKeepsARowAtTheMinimumSize() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((AppModel.Effect.LoadDashboard)
                        ((AppModel.Effect.Batch) model.start()).effects().get(1))
                .requestId();
        RepoRef repo = new RepoRef("octocat", "gh-luna");
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of(WorkNavigationTest.pull(repo, 1))));
        model.onDashboard(
                id,
                Dashboard.Group.REVIEW,
                new Items.Ready(List.of(
                        WorkNavigationTest.pull(repo, 2),
                        WorkNavigationTest.pull(repo, 3),
                        WorkNavigationTest.pull(repo, 4),
                        WorkNavigationTest.pull(repo, 5))));
        model.onDashboard(
                id,
                Dashboard.Group.ASSIGNED,
                new Items.Ready(List.of(
                        WorkNavigationTest.issue(repo, 6),
                        WorkNavigationTest.issue(repo, 7),
                        WorkNavigationTest.issue(repo, 8),
                        WorkNavigationTest.issue(repo, 9))));
        String frame = frame(model, 60, 16);
        assertTrue(frame.contains("#1"), frame);
    }
}
