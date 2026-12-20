package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.tui.event.MouseEvent;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The README of a clone on its overview: beside the files from 100 columns, R to read it all, the wheel over it. */
class CloneReadmeTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final ContentClient.Readme README = new ContentClient.Readme("README.md", """
            # gh-luna

            A read-only terminal UI for **GitHub** pull requests and issues.

            ## Install

            - Homebrew: `brew install gh-luna`
            - Nix: `nix run`
            """);

    /** A README longer than any tile: a heading, then numbered lines. */
    private static final ContentClient.Readme LONG = new ContentClient.Readme(
            "README.md",
            "# Long\n\n"
                    + IntStream.rangeClosed(1, 60)
                            .mapToObj(line -> "Line " + line + ".")
                            .collect(Collectors.joining("\n\n")));

    private static AppModel withReadme(ContentClient.Readme readme, int width, int height) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.NONE, 10, width, height);
        model.onLocalReadme(model.state().open().requestId(), Optional.of(readme));
        return model;
    }

    private static ReadmeTile tile(AppModel model) {
        return model.state().open().work().readme();
    }

    private static Buffer screen(AppModel model, int width, int height) {
        return Frames.render(VIEW.render(model.state(), width, height), width, height);
    }

    /** The wheel, down, over the first cell of {@code text} on screen. */
    private static Action wheelOver(AppModel model, String text, int width, int height) {
        Buffer buffer = screen(model, width, height);
        List<String> rows = new ArrayList<>(List.of(Frames.toPlainText(buffer).split("\n")));
        for (int y = 0; y < rows.size(); y++) {
            int x = rows.get(y).indexOf(text);
            if (x >= 0) {
                return MouseMap.actionFor(MouseEvent.scrollDown(x, y), buffer, false);
            }
        }
        throw new AssertionError("\"" + text + "\" is not on screen");
    }

    @Test
    void theReadmeOfTheCloneIsKeptForItsOverview() {
        AppModel model = withReadme(README, 120, 24);

        assertTrue(tile(model).read());
        assertEquals(Optional.of(README), tile(model).readme());
        assertTrue(tile(model).markdown());
    }

    @Test
    void anAnswerForAnOlderReadOfTheCloneIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        long first = model.state().open().requestId();
        model.update(Command.REFRESH);

        model.onLocalReadme(first, Optional.of(README));

        assertFalse(tile(model).read());
    }

    @Test
    void aRefreshKeepsWhereTheWheelLeftTheSameReadme() {
        AppModel model = withReadme(LONG, 120, 24);
        model.update(new Action.ScrollReadme(6));
        model.update(Command.REFRESH);

        model.onLocalReadme(model.state().open().requestId(), Optional.of(LONG));

        assertEquals(6, tile(model).scroll());
    }

    @Test
    void enterOnTheReadmeLaysItOutAndEStillEditsIt() {
        AppModel model = withReadme(README, 120, 24);
        model.update(Command.END);

        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));

        assertEquals("README.md", read.path());
        RepoPopup.File file = assertInstanceOf(
                RepoPopup.File.class, model.state().open().work().popup().orElseThrow());
        assertTrue(file.markdown());
        assertEquals(new Effect.EditFile(CloneFixtures.CLONE, "README.md"), model.update(Command.EDIT_TITLE));
    }

    @Test
    void anyMarkdownFileIsLaidOutWhateverTheCaseOfItsExtension() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        long id = model.state().open().requestId();
        model.onFiles(id, List.of("src/App.java", "GUIDE.MD"));
        model.onLocalReadme(id, Optional.empty());
        model.update(Command.END);

        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));

        assertEquals("GUIDE.MD", read.path());
        RepoPopup.File file =
                (RepoPopup.File) model.state().open().work().popup().orElseThrow();
        assertTrue(file.markdown());
    }

    @Test
    void aReadmeThatIsNotMarkdownIsShownAsItIs() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        long id = model.state().open().requestId();
        model.onFiles(id, List.of("README.txt", "src/App.java"));
        model.onLocalReadme(id, Optional.of(new ContentClient.Readme("README.txt", "# not a heading\n")));
        model.update(Command.END);

        model.update(Command.OPEN);

        RepoPopup.File file =
                (RepoPopup.File) model.state().open().work().popup().orElseThrow();
        assertEquals("README.txt", file.path());
        assertFalse(file.markdown());
        assertEquals("# not a heading", tile(model).rows(40).getFirst().text());
    }

    @Test
    void belowTheTileROpensTheWholeReadmeWhateverTheRow() {
        AppModel model = withReadme(README, 80, 24);
        model.update(Command.END);

        assertEquals(Effect.NONE, model.update(Command.REPLY), "the text is already read");

        RepoPopup.File file =
                (RepoPopup.File) model.state().open().work().popup().orElseThrow();
        assertEquals("README.md", file.path());
        assertEquals(Optional.of(README.text()), file.text());
        assertTrue(file.laidOut());
        assertEquals(new Effect.EditFile(CloneFixtures.CLONE, "README.md"), model.update(Command.EDIT_TITLE));
    }

    @Test
    void besideTheFilesRGivesTheKeysToTheReadmeAndTheArrowsScrollIt() {
        AppModel model = withReadme(LONG, 120, 24);
        int room = AppView.readmeRows(model.state().open(), 120, 24);

        assertEquals(Effect.NONE, model.update(Command.REPLY));
        assertTrue(tile(model).focused());
        assertTrue(model.state().open().work().popup().isEmpty(), "the tile scrolls in place");

        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(2, tile(model).scroll());
        model.update(Command.PAGE_DOWN);
        assertEquals(2 + room - 1, tile(model).scroll());
        model.update(Command.END);
        assertEquals(LONG.text().split("\n").length - room, tile(model).scroll());
        model.update(Command.HOME);
        assertEquals(0, tile(model).scroll());
        assertEquals(0, model.state().open().work().files().clampedCursor(), "the files keep their cursor");
    }

    @Test
    void enterReadsTheFocusedReadmeWholeAndEscOrRGivesTheKeysBack() {
        AppModel model = withReadme(LONG, 120, 24);
        model.update(Command.REPLY);

        model.update(Command.OPEN);
        RepoPopup.File file =
                (RepoPopup.File) model.state().open().work().popup().orElseThrow();
        assertEquals("README.md", file.path());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(tile(model).focused(), "closing the viewer comes back to the tile");

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(tile(model).focused());
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen(), "Esc leaves the tile, not the repository");
        model.update(Command.MOVE_DOWN);
        assertEquals(0, tile(model).scroll());
        assertEquals(1, model.state().open().work().files().clampedCursor());

        model.update(Command.REPLY);
        model.update(Command.REPLY);
        assertFalse(tile(model).focused());
    }

    @Test
    void onANarrowTerminalTheArrowsGoBackToTheFiles() {
        AppModel model = withReadme(LONG, 120, 24);
        model.update(Command.REPLY);

        model.update(Command.MOVE_DOWN, 10, 80, 24);

        assertEquals(0, tile(model).scroll());
        assertEquals(1, model.state().open().work().files().clampedCursor());
    }

    @Test
    void rWithoutAReadmeSaysSoAndLowercaseRStillRefreshes() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onLocalReadme(model.state().open().requestId(), Optional.empty());

        assertEquals(Effect.NONE, model.update(Command.REPLY));

        assertTrue(model.state().open().work().popup().isEmpty());
        assertEquals(
                Optional.of(Note.info("No README to read.")),
                model.state().open().note());
        assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
    }

    @Test
    void theWheelScrollsTheReadmeWithinItsRows() {
        AppModel model = withReadme(LONG, 120, 24);
        int rows = LONG.text().split("\n").length;

        model.update(new Action.ScrollReadme(-3));
        assertEquals(0, tile(model).scroll());
        model.update(new Action.ScrollReadme(1000));

        int room = AppView.readmeRows(model.state().open(), 120, 24);
        assertEquals(rows - room, tile(model).scroll());
        assertTrue(Frames.toPlainText(screen(model, 120, 24)).contains("Line 60."));
    }

    @Test
    void theWheelOverTheReadmeScrollsItAndOverTheFilesMovesTheCursor() {
        AppModel model = withReadme(LONG, 120, 24);

        assertEquals(new Action.ScrollReadme(MouseMap.WHEEL_ROWS), wheelOver(model, "Line 1.", 120, 24));
        assertEquals(Command.MOVE_DOWN, wheelOver(model, "src/", 120, 24));
    }

    @Test
    void theTileSaysHowMuchIsLeft() {
        AppModel model = withReadme(LONG, 120, 24);
        int left = LONG.text().split("\n").length
                - AppView.readmeRows(model.state().open(), 120, 24)
                + 1;

        assertTrue(Frames.toPlainText(screen(model, 120, 24)).contains("… " + left + " more lines"));
    }

    @Test
    void readme120x24() throws IOException {
        ScreensGoldenTest.assertGolden("overview-clone-readme-120x24.txt", withReadme(LONG, 120, 24), 120, 24);
    }

    @Test
    void readmeWithLocalChanges120x24() throws IOException {
        AppModel model = withReadme(README, 120, 24);
        model.onGitStatus(
                model.state().open().requestId(),
                GitStatus.parse(List.of(
                        "# branch.head main",
                        "# branch.upstream origin/main",
                        "# branch.ab +0 -0",
                        "1 .M N... 100644 100644 100644 abc abc README.md")));
        ScreensGoldenTest.assertGolden("overview-clone-readme-changed-120x24.txt", model, 120, 24);
    }

    @Test
    void readingTheReadme120x24() throws IOException {
        ScreensGoldenTest.assertGolden(
                "overview-clone-readme-reading-120x24.txt", CloneFixtures.insideAClone(CloneFixtures.clean()), 120, 24);
    }

    @Test
    void focusedReadme120x24() throws IOException {
        AppModel model = withReadme(LONG, 120, 24);
        model.update(Command.REPLY);
        model.update(Command.PAGE_DOWN);
        ScreensGoldenTest.assertGolden("overview-clone-readme-focused-120x24.txt", model, 120, 24);
    }

    @Test
    void readmeInTheViewer80x24() throws IOException {
        AppModel model = withReadme(README, 80, 24);
        model.update(Command.REPLY);
        ScreensGoldenTest.assertGolden("overview-clone-readme-viewer-80x24.txt", model, 80, 24);
    }

    /** A click on the first cell of {@code text} on screen. */
    private static Action clickOn(AppModel model, String text, int width, int height) {
        Buffer buffer = screen(model, width, height);
        List<String> rows = new ArrayList<>(List.of(Frames.toPlainText(buffer).split("\n")));
        for (int y = 0; y < rows.size(); y++) {
            int x = rows.get(y).indexOf(text);
            if (x >= 0) {
                return MouseMap.actionFor(
                        MouseEvent.press(dev.tamboui.tui.event.MouseButton.LEFT, x, y), buffer, false);
            }
        }
        throw new AssertionError("\"" + text + "\" is not on screen");
    }

    private static final String BADGE = "https://github.com/octocat/gh-luna/actions/workflows/ci.yml/badge.svg";

    private static final ContentClient.Readme LINKED = new ContentClient.Readme("README.md", """
            [![CI](%s)](https://github.com/octocat/gh-luna/actions)

            Read the [guide](docs/guide.md) first.
            """.formatted(BADGE));

    @Test
    void aRelativeLinkInTheReadmeOpensOnGitHubOnAClick() {
        AppModel model = withReadme(LINKED, 120, 24);

        assertEquals(
                new Action.OpenLink("https://github.com/octocat/gh-luna/blob/HEAD/docs/guide.md"),
                clickOn(model, "guide", 120, 24));
        assertFalse(Frames.toPlainText(screen(model, 120, 24)).contains("docs/guide.md"));
    }

    @Test
    void theBadgesSayWhatTheirWorkflowDidOnceRead() {
        AppModel model = withReadme(LINKED, 120, 24);
        assertFalse(Frames.toPlainText(screen(model, 120, 24)).contains("passing"));

        model.onBadges(model.state().open().requestId(), java.util.Map.of(BADGE, "passing"));

        assertTrue(Frames.toPlainText(screen(model, 120, 24)).contains("CI  ✓ passing"));
        assertEquals(
                new Action.OpenLink("https://github.com/octocat/gh-luna/actions"), clickOn(model, "passing", 120, 24));
    }

    @Test
    void anOlderReadsBadgesAreDroppedAndARereadKeepsThemUntilNewOnesCome() {
        AppModel model = withReadme(LINKED, 120, 24);
        model.onBadges(model.state().open().requestId() - 1, java.util.Map.of(BADGE, "failing"));
        assertEquals(java.util.Map.of(), tile(model).links().badges());

        model.onBadges(model.state().open().requestId(), java.util.Map.of(BADGE, "passing"));
        model.onLocalReadme(model.state().open().requestId(), Optional.of(LINKED));

        assertEquals(java.util.Map.of(BADGE, "passing"), tile(model).links().badges());
    }
}
