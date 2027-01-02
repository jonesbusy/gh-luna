package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

/**
 * On the overview: / finds a file by name, g searches the text of a clone's files, - closes every folder, and Enter on
 * a line of the clone's diff shows the file at that line.
 */
class FileNavigationTest {

    private static final List<String> PATHS = List.of(
            "README.md",
            "pom.xml",
            "src/main/java/io/example/App.java",
            "src/main/java/io/example/AppView.java",
            "src/test/java/io/example/AppTest.java");

    private static AppModel inAClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), PATHS);
        return model;
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static Optional<RepoPopup> popup(AppModel model) {
        return model.state().open().work().popup();
    }

    private static String underCursor(AppModel model) {
        return model.state()
                .open()
                .work()
                .files()
                .selected()
                .orElseThrow()
                .node()
                .path();
    }

    private static List<String> keys(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    @Test
    void slashFindsAFileByNameAndEnterShowsItWithTheTreeOnIt() {
        AppModel model = inAClone();
        assertEquals(Effect.NONE, model.update(Command.START_FILTER));
        RepoPopup.FindFile find =
                assertInstanceOf(RepoPopup.FindFile.class, popup(model).orElseThrow());
        assertEquals(PATHS.size(), find.found().total(), "nothing typed lists every file");
        assertTrue(model.state().filtering(), "the letters type the name");

        type(model, "appview");
        find = (RepoPopup.FindFile) popup(model).orElseThrow();
        assertEquals(
                "src/main/java/io/example/AppView.java",
                find.selected().orElseThrow().path());

        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        assertEquals("src/main/java/io/example/AppView.java", read.path());
        assertInstanceOf(RepoPopup.File.class, popup(model).orElseThrow());
        assertEquals("src/main/java/io/example/AppView.java", underCursor(model), "the tree opened its folders");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty(), "Esc on the file goes back to the tree");
    }

    @Test
    void escClearsTheNameThenClosesTheFinder() {
        AppModel model = inAClone();
        model.update(Command.START_FILTER);
        type(model, "pom");
        assertTrue(keys(model).contains("esc clear"));
        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.FindFile find = (RepoPopup.FindFile) popup(model).orElseThrow();
        assertEquals("", find.filter());
        assertTrue(keys(model).contains("esc close"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
    }

    @Test
    void theFinderFindsTheFilesOfABranchOnGitHubToo() {
        AppModel model = notCloned();
        model.update(Command.START_FILTER);
        type(model, "apptest");
        Effect.ReadRemoteFile read = assertInstanceOf(Effect.ReadRemoteFile.class, model.update(Command.OPEN));
        assertEquals("src/test/java/io/example/AppTest.java", read.path());
        assertEquals("src/test/java/io/example/AppTest.java", underCursor(model));
    }

    @Test
    void gSearchesTheCloneAndEnterShowsTheFileAtTheMatchThenEscComesBack() {
        AppModel model = inAClone();
        assertEquals(Effect.NONE, model.update(Command.COPILOT));
        assertInstanceOf(RepoPopup.Search.class, popup(model).orElseThrow());
        assertTrue(keys(model).contains("enter search"));

        type(model, "render");
        Effect.SearchFiles search = assertInstanceOf(Effect.SearchFiles.class, model.update(Command.OPEN));
        assertEquals(new Effect.SearchFiles(search.requestId(), CloneFixtures.CLONE, "render"), search);
        assertTrue(((RepoPopup.Search) popup(model).orElseThrow()).searching());

        GrepMatch first = new GrepMatch("src/main/java/io/example/App.java", 3, "render();");
        GrepMatch second = new GrepMatch("src/main/java/io/example/AppView.java", 120, "void render() {");
        model.onSearch(search.requestId(), new GrepMatch.Found(List.of(first, second), false));
        assertTrue(keys(model).contains("enter open at line"));
        model.update(Command.MOVE_DOWN);

        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        assertEquals(second.path(), read.path());
        RepoPopup.File file =
                assertInstanceOf(RepoPopup.File.class, popup(model).orElseThrow());
        assertEquals(OptionalInt.of(119), file.line());
        assertTrue(file.scroll() > 0 && file.scroll() <= 119, "the line is in view");
        assertEquals(second.path(), underCursor(model));
        assertTrue(keys(model).contains("esc back"));

        model.onFile(read.requestId(), "line\n".repeat(300));
        assertEquals(OptionalInt.of(119), ((RepoPopup.File) popup(model).orElseThrow()).line());

        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.Search back =
                assertInstanceOf(RepoPopup.Search.class, popup(model).orElseThrow());
        assertEquals(second, back.selected().orElseThrow(), "the search is back on the same match");

        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", ((RepoPopup.Search) popup(model).orElseThrow()).query());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(popup(model).isEmpty());
    }

    @Test
    void aChangedTextSearchesAgainInsteadOfOpening() {
        AppModel model = inAClone();
        model.update(Command.COPILOT);
        type(model, "a");
        Effect.SearchFiles first = (Effect.SearchFiles) model.update(Command.OPEN);
        model.onSearch(first.requestId(), new GrepMatch.Found(List.of(new GrepMatch("README.md", 1, "a")), false));
        type(model, "b");
        Effect.SearchFiles second = assertInstanceOf(Effect.SearchFiles.class, model.update(Command.OPEN));
        assertEquals("ab", second.text());

        model.onSearch(first.requestId(), new GrepMatch.Found(List.of(), false));
        assertTrue(((RepoPopup.Search) popup(model).orElseThrow()).searching(), "the older answer is dropped");
    }

    @Test
    void aFailedSearchSaysWhy() {
        AppModel model = inAClone();
        model.update(Command.COPILOT);
        type(model, "x");
        Effect.SearchFiles search = (Effect.SearchFiles) model.update(Command.OPEN);
        model.onSearchFailure(search.requestId(), "git grep failed");
        assertEquals(
                Optional.of("Cannot search the files: git grep failed"),
                ((RepoPopup.Search) popup(model).orElseThrow()).failure());
    }

    @Test
    void withoutACloneTheSearchAsksGitHubForTheRepository() {
        AppModel model = notCloned();
        AppState.Screen home = model.state().home();
        assertEquals(Effect.NONE, model.update(Command.COPILOT));
        assertEquals(AppState.Screen.SEARCH, model.state().screen());
        assertEquals(List.of("enter search GitHub", "tab complete", "esc back to gh-luna"), keys(model));
        type(model, "App");
        Effect.SearchCode search = assertInstanceOf(Effect.SearchCode.class, model.update(Command.OPEN));
        assertEquals("repo:octocat/gh-luna App", search.terms());
        model.onCodeSearch(search.requestId(), CodeSearchTest.matches());
        assertTrue(keys(model).contains("esc back to gh-luna"), keys(model).toString());

        model.update(Command.START_FILTER);
        type(model, "x");
        assertTrue(keys(model).contains("esc cancel"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.SEARCH, model.state().screen(), "the edit is given up first");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        assertEquals(home, model.state().home());

        model.update(Command.COPILOT);
        assertEquals(3, model.state().search().code().rows().size(), "the results are shown again");
        assertFalse(model.state().filtering());
    }

    @Test
    void minusClosesEveryFolder() {
        AppModel model = inAClone();
        model.update(Command.START_FILTER);
        type(model, "apptest");
        Effect.ReadFile read = (Effect.ReadFile) model.update(Command.OPEN);
        model.onFile(read.requestId(), "x\n");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().files().rows().size() > 3);

        model.update(Command.COLLAPSE_ALL);
        FileTree files = model.state().open().work().files();
        assertEquals(
                List.of("src", "README.md", "pom.xml"),
                files.rows().stream().map(row -> row.node().path()).toList());
        assertEquals("src", underCursor(model), "the cursor goes to the folder that held it");
    }

    @Test
    void enterOnALineOfTheClonesDiffShowsTheFileAtThatLine() {
        AppModel model = inAClone();
        FileDiff app = new FileDiff(
                "src/main/java/io/example/App.java",
                "",
                "modified",
                1,
                1,
                Optional.of("@@ -10,3 +10,3 @@\n a\n-b\n+c\n d"));
        Effect.LoadLocalDiff load = (Effect.LoadLocalDiff) model.update(Command.VIEW_DIFF);
        model.onLocalDiff(load.requestId(), List.of(app));
        RepoPopup.Changes changes = (RepoPopup.Changes) popup(model).orElseThrow();
        DiffText.Layout layout = DiffText.layout(changes.diff(), AppView.readerTextWidth(80), false);
        int removed = -1;
        for (int row = 0; row < layout.rows().size(); row++) {
            if (layout.anchorAt(row)
                    .filter(anchor -> anchor.side() == DiffText.Side.LEFT)
                    .isPresent()) {
                removed = row;
            }
        }
        assertTrue(removed >= 0);
        while (((RepoPopup.Changes) popup(model).orElseThrow()).diff().cursor() < removed) {
            model.update(Command.MOVE_DOWN);
        }
        assertTrue(keys(model).contains("enter open file"));

        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        assertEquals("src/main/java/io/example/App.java", read.path());
        RepoPopup.File file = (RepoPopup.File) popup(model).orElseThrow();
        assertEquals(OptionalInt.of(10), file.line(), "a removed line shows the line that took its place, 11");

        model.update(Command.CLOSE_OVERLAY);
        RepoPopup.Changes back =
                assertInstanceOf(RepoPopup.Changes.class, popup(model).orElseThrow());
        assertEquals(removed, back.diff().cursor(), "the diff is back where it was");
    }

    @Test
    void theOverviewOfACloneOffersTheFinderAndTheSearch() {
        AppModel model = inAClone();
        List<String> keys = keys(model);
        assertTrue(keys.contains("/ find file"));
        assertTrue(keys.contains("g search"));
        assertFalse(keys.contains("/ filter"));
    }

    private static AppModel notCloned() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of()));
        model.onRepoDone(id);
        model.onWorkDone(id);
        model.onRemoteTree(
                model.state().open().work().remote().requestId(),
                new ContentClient.Tree("0123456789abcdef0123456789abcdef01234567", PATHS, false));
        return model;
    }
}
