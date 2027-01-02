package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CodeMatches;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The Search tab on code: the query, the matching lines, and the file opened at the line under the cursor. */
class CodeSearchTest {

    private static final String SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String JAVA = "src/main/java/io/example/App.java";
    private static final String EXCERPT =
            "    /** Starts the app. */\n    void start() {\n        App app = new App();\n        app.run();\n    }";

    private final AppModel model = new AppModel(
            new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);

    private static CodeMatches.File file(String repo, String path, CodeMatches.Hit... hits) {
        return new CodeMatches.File(
                RepoRef.parse(repo).orElseThrow(),
                path,
                SHA,
                "https://github.com/" + repo + "/blob/" + SHA + "/" + path,
                List.of(hits));
    }

    private static CodeMatches.Hit hit(String excerpt, int row, int from, int to) {
        return new CodeMatches.Hit(excerpt, row, List.of(new CodeMatches.Range(from, to)));
    }

    /** Two matching lines in one file, and a file whose path alone matches. */
    static CodeMatches matches() {
        return new CodeMatches(
                List.of(
                        file("octocat/gh-luna", JAVA, hit(EXCERPT, 2, 8, 11), hit(EXCERPT, 3, 8, 11)),
                        file("octo-org/a-repository-with-a-long-name", "docs/guides/getting-started/App.md")),
                2,
                false,
                false);
    }

    private Effect.SearchCode submit(String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
        return assertInstanceOf(Effect.SearchCode.class, model.update(Command.OPEN));
    }

    private void onCode() {
        model.update(Command.NEXT_TAB);
        model.update(Command.CHANGE_SCOPE);
        assertEquals(Screen.SEARCH, model.state().screen());
    }

    private CodeSearch code() {
        return model.state().search().code();
    }

    private CodeJump.File open(String text) {
        Effect.ReadFound read = assertInstanceOf(Effect.ReadFound.class, model.update(Command.OPEN));
        assertEquals(SHA, read.commit());
        ScreensGoldenTest.frame(model, 80, 24);
        model.onBlob(read.requestId(), new ContentClient.Blob(read.path(), SHA, text));
        return assertInstanceOf(CodeJump.File.class, model.state().jump().orElseThrow());
    }

    @Test
    void repositoryOpensFromTheResultAndItsFileAndEscReturnsToTheMatch() {
        onCode();
        model.update(Command.COPILOT);
        assertEquals(Screen.SEARCH, model.state().screen());
        model.onCodeSearch(submit("App").requestId(), matches());
        model.update(Command.END);
        for (boolean preview : List.of(false, true)) {
            if (preview) open("# App");
            model.update(Command.COPILOT);
            assertEquals(Screen.REPOSITORY, model.state().screen());
            assertEquals(
                    "octo-org/a-repository-with-a-long-name",
                    model.state().open().repo().fullName());
            assertEquals(Section.OVERVIEW, model.state().open().work().section());
            assertTrue(model.state().jump().isEmpty());
            model.update(Command.CLOSE_OVERLAY);
            assertEquals(Screen.SEARCH, model.state().screen());
            assertEquals("App", code().query());
            assertEquals(2, code().cursor());
        }
    }

    @Test
    void enterOpensTheFileAtTheMatchAndEscComesBackToIt() throws IOException {
        onCode();
        ScreensGoldenTest.assertGolden("code-search-empty-80x24.txt", model, 80, 24);
        Effect.SearchCode search = submit("App language:java");
        assertEquals("App language:java", search.terms());
        assertEquals(1, search.page());
        model.onCodeSearch(search.requestId(), matches());
        model.update(Command.MOVE_DOWN);
        for (int[] size : List.of(new int[] {60, 16}, new int[] {80, 24}, new int[] {120, 24})) {
            ScreensGoldenTest.assertGolden("code-search-" + size[0] + "x" + size[1] + ".txt", model, size[0], size[1]);
        }

        CodeJump.File file = open("package io.example;\n\n".repeat(20) + "class App {\n" + EXCERPT + "\n}\n");

        assertEquals(44, file.file().line().orElseThrow());
        assertTrue(file.url().endsWith(JAVA + "#L45"), file.url());
        ScreensGoldenTest.assertGolden("code-search-opened-80x24.txt", model, 80, 24);
        assertEquals(new Effect.OpenUrl(file.url()), model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().jump().isEmpty());
        assertEquals(1, code().cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", code().query());
        assertTrue(code().shown(), "the tab stays on code");
    }

    private void find(String text) {
        model.update(Command.START_FILTER);
        assertEquals(KeyMap.Mode.FILTER, GhLunaApp.modeOf(model.state()));
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    private int scroll() {
        return ((CodeJump.File) model.state().jump().orElseThrow()).file().scroll();
    }

    @Test
    void slashFindsTextInTheOpenedFileAndEscClearsItBeforeItGoesBack() throws IOException {
        onCode();
        model.onCodeSearch(submit("App").requestId(), matches());
        open(EXCERPT + "\nfiller".repeat(60) + "\ngo north\n" + "filler\n".repeat(60) + "go north\n");
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("/", "find")));
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("g", "repository")));

        // g, o, n and q are text while typed, not the repository, the browser, the next match and quit
        find("go n");
        assertEquals(Effect.NONE, model.update(new Action.Paste("orthq")));
        assertEquals("go northq", model.state().jump().orElseThrow().search().keyword());
        model.update(Command.BACKSPACE);
        assertEquals(KeyMap.FIND_HINTS, AppView.hintsFor(model.state(), 80));
        ScreensGoldenTest.assertGolden("code-search-find-80x24.txt", model, 80, 24);
        int first = scroll();
        assertTrue(first > 0, "the match is brought in view");

        model.update(Command.OPEN);
        assertEquals(KeyMap.Mode.BROWSE, GhLunaApp.modeOf(model.state()));
        model.update(Command.FORK);
        assertTrue(scroll() > first);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("2 of 2"));
        model.update(Command.SHOW_INBOX);
        assertEquals(Screen.SEARCH, model.state().screen());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("1 of 2"));

        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("esc", "clear")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(TextSearch.NONE, model.state().jump().orElseThrow().search());
        assertTrue(AppView.hintsFor(model.state(), 80).contains(new KeyMap.Hint("esc", "back")));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().jump().isEmpty());
        assertEquals("App", code().query());
    }

    @Test
    void theRepositoryOpensFromAFileWithASearchSet() {
        onCode();
        model.onCodeSearch(submit("App").requestId(), matches());
        open(EXCERPT);
        find("app");
        model.update(Command.OPEN);
        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals("octocat/gh-luna", model.state().open().repo().fullName());
    }

    @Test
    void aMatchPastTheRightEdgeIsShiftedIntoViewAndMarkdownShowsItsSource() {
        onCode();
        String line = "x".repeat(300) + "needle";
        CodeMatches.Hit far = hit("# Title\n" + line, 1, 300, 306);
        model.onCodeSearch(
                submit("needle").requestId(),
                new CodeMatches(List.of(file("octocat/gh-luna", "README.md", far)), 1, false, false));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("needle"));
        CodeJump.File file = open("intro\n# Title\n" + line);
        assertTrue(file.url().endsWith("README.md?plain=1#L3"), file.url());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("needle"));
    }

    @Test
    void aFileWhosePathAloneMatchesOpensAtItsTop() {
        onCode();
        model.onCodeSearch(submit("App in:path").requestId(), matches());
        model.update(Command.END);
        CodeJump.File file = open("# App\n");
        assertTrue(file.file().line().isEmpty());
        assertEquals("", file.notice());
    }

    @Test
    void aTextWithoutTheMatchOpensAtItsTopAndSaysSo() {
        onCode();
        model.onCodeSearch(submit("App").requestId(), matches());
        assertEquals("The match is not in this file", open("nothing\n").notice());
    }

    @Test
    void codeAndIssuesKeepTheirOwnQueryAndResults() {
        model.update(Command.NEXT_TAB);
        Effect.GlobalQuery issues = GlobalSearchTest.submit(model, "is:pr");
        model.onGlobalSearch(issues.requestId(), new Items.Ready(List.of(PullFixtures.item(42))));
        model.update(Command.CHANGE_SCOPE);
        assertEquals("", model.state().search().typed().keyword());
        model.onCodeSearch(submit("App").requestId(), matches());
        model.update(Command.CHANGE_SCOPE);
        assertEquals("is:pr", model.state().search().typed().keyword());
        assertEquals(1, model.state().search().rows().size());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", model.state().search().query());
        assertEquals("App", code().query(), "clearing the issues leaves the code");
    }

    @Test
    void theLastRowReadsTheNextPageAndARefreshOnlyTheFirst() {
        onCode();
        CodeMatches first = new CodeMatches(matches().files(), 120, true, false);
        Effect.SearchCode old = submit("Ap");
        Effect.SearchCode search = submit("p");
        model.onCodeSearch(old.requestId(), first);
        assertTrue(code().found().isEmpty(), "the older answer is dropped");
        model.onCodeSearch(search.requestId(), first);
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        Effect.SearchCode next = assertInstanceOf(Effect.SearchCode.class, model.update(Command.MOVE_DOWN));
        assertEquals(2, next.page());
        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN), "one page at a time");
        List<CodeMatches.File> more =
                List.of(file("octocat/gh-luna", JAVA, hit(EXCERPT, 2, 8, 11)), file("octocat/other", "App.java"));
        model.onCodeSearch(next.requestId(), new CodeMatches(more, 120, true, false));
        assertEquals(4, code().rows().size(), "a file listed on both pages shows once");
        assertEquals(2, code().cursor());

        model.update(Command.MOVE_UP);
        Effect.SearchCode refresh = assertInstanceOf(Effect.SearchCode.class, model.update(Command.REFRESH));
        assertEquals(1, refresh.page());
        assertEquals(4, code().rows().size(), "the results stay meanwhile");
        model.onCodeSearchFailure(refresh.requestId(), "search again after 16:42:10");
        assertEquals(4, code().rows().size());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("16:42:10"));
        assertFalse(code().loading());
    }

    @Test
    void noMatchAndAnIncompleteSearchSaySo() {
        onCode();
        model.onCodeSearch(submit("App").requestId(), new CodeMatches(List.of(), 0, false, true));
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("No matches"), frame);
        assertTrue(frame.contains("may be missing"), frame);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }
}
