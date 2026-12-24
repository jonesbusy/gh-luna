package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.DiffText.Anchor;
import io.github.jonesbusy.ghluna.tui.DiffText.Side;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class DiffCursorTest {

    private static final String PATH = "src/main/java/App.java";

    private static final FileDiff APP = new FileDiff(
            PATH,
            "",
            "modified",
            3,
            2,
            Optional.of(String.join(
                    "\n",
                    "@@ -10,4 +10,5 @@ class App {",
                    "     void run() {",
                    "-        old();",
                    "+        thing();",
                    "+        more();",
                    "     }",
                    "@@ -30,2 +31,2 @@",
                    "-a",
                    "\\ No newline at end of file",
                    "+b")));

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static DiffText.Layout layout() {
        return DiffText.layout(List.of(APP), AppView.readerTextWidth(80));
    }

    /** The row that shows {@code line} on {@code side}. */
    private static int rowOf(Side side, int line) {
        DiffText.Layout layout = layout();
        return IntStream.range(0, layout.rows().size())
                .filter(row -> layout.anchorAt(row)
                        .filter(anchor -> anchor.side() == side && anchor.line() == line)
                        .isPresent())
                .findFirst()
                .orElseThrow();
    }

    @Test
    void eachLineOfAPatchKnowsItsSideItsNumberItsPositionAndItsHunk() {
        DiffText.Layout layout = layout();
        List<Anchor> anchors =
                layout.anchors().stream().flatMap(Optional::stream).toList();
        assertEquals(
                List.of(
                        new Anchor(PATH, Side.RIGHT, 10, 1, 0),
                        new Anchor(PATH, Side.LEFT, 11, 2, 0),
                        new Anchor(PATH, Side.RIGHT, 11, 3, 0),
                        new Anchor(PATH, Side.RIGHT, 12, 4, 0),
                        new Anchor(PATH, Side.RIGHT, 13, 5, 0),
                        // the second header takes position 6, the note under -a position 8
                        new Anchor(PATH, Side.LEFT, 30, 7, 1),
                        new Anchor(PATH, Side.RIGHT, 31, 9, 1)),
                anchors);
        assertEquals(layout.rows().size(), layout.anchors().size());
        assertTrue(layout.anchorAt(0).isEmpty(), "the index shows no line of a patch");
        assertTrue(layout.anchorAt(-1).isEmpty());
        assertTrue(layout.anchorAt(layout.rows().size()).isEmpty());
    }

    @Test
    void aLineSplitOverSeveralRowsHasTheSameAnchorOnEach() {
        FileDiff wide = new FileDiff("a", "", "modified", 1, 0, Optional.of("@@ -1 +1 @@\n+" + "x".repeat(25)));
        DiffText.Layout layout = DiffText.layout(List.of(wide), 10);
        List<Optional<Anchor>> added = IntStream.range(0, layout.rows().size())
                .filter(row -> layout.rows().get(row).kind() == DiffText.Kind.ADDED)
                .mapToObj(layout::anchorAt)
                .toList();
        assertTrue(added.size() > 1);
        added.forEach(anchor -> assertEquals(Optional.of(new Anchor("a", Side.RIGHT, 1, 1, 0)), anchor));
    }

    @Test
    void aPatchWithoutAHeaderHasNoAnchors() {
        DiffText.Layout layout =
                DiffText.layout(List.of(new FileDiff("a", "", "modified", 1, 0, Optional.of("+x"))), 40);
        assertTrue(layout.anchors().stream().allMatch(Optional::isEmpty));
    }

    @Test
    void aRangeRunsFromTheMarkToTheCursorInsideOneHunk() {
        DiffText.Layout layout = layout();
        int first = rowOf(Side.RIGHT, 10);
        int last = rowOf(Side.RIGHT, 12);
        DiffText.Lines down = layout.lines(last, OptionalInt.of(first)).orElseThrow();
        DiffText.Lines up = layout.lines(first, OptionalInt.of(last)).orElseThrow();
        assertEquals(down, up, "the order the range was chosen in does not matter");
        assertEquals(10, down.start().line());
        assertEquals(12, down.end().line());
        assertEquals("App.java lines 10–12", down.words());

        assertEquals(
                "App.java old line 11 to line 12",
                layout.lines(last, OptionalInt.of(rowOf(Side.LEFT, 11)))
                        .orElseThrow()
                        .words());
        assertEquals(
                "App.java old line 11",
                layout.lines(rowOf(Side.LEFT, 11), OptionalInt.empty())
                        .orElseThrow()
                        .words());

        assertTrue(
                layout.lines(rowOf(Side.RIGHT, 31), OptionalInt.of(first)).isEmpty(),
                "GitHub comments on the lines of one hunk only");
        assertTrue(layout.lines(0, OptionalInt.empty()).isEmpty(), "the index is no line");
        assertTrue(layout.lines(first, OptionalInt.of(0)).isEmpty(), "a mark off the lines is no range");
    }

    @Test
    void aRangeLinksToGitHubsDiffPageByTheHashOfThePath() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", DiffText.sha256("abc"));
        DiffText.Layout layout = layout();
        String file = "#diff-" + DiffText.sha256(PATH);
        assertEquals(
                file + "R12",
                layout.lines(rowOf(Side.RIGHT, 12), OptionalInt.empty())
                        .orElseThrow()
                        .fragment());
        assertEquals(
                file + "L11-R13",
                layout.lines(rowOf(Side.RIGHT, 13), OptionalInt.of(rowOf(Side.LEFT, 11)))
                        .orElseThrow()
                        .fragment());
    }

    private static AppModel openDiff() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP));
        return model;
    }

    private static PullPopup.Diff diff(AppModel model) {
        return (PullPopup.Diff)
                model.state().open().work().pull().orElseThrow().shownPopup().orElseThrow();
    }

    private static void moveTo(AppModel model, int row) {
        while (diff(model).cursor() < row) {
            model.update(Command.MOVE_DOWN, 10, 80, 24);
        }
    }

    @Test
    void oOpensTheLineOrTheRangeUnderTheCursorOnGitHub() {
        AppModel model = openDiff();
        String files = "https://github.com/octocat/gh-luna/pull/42/files";
        assertEquals(
                files,
                assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER))
                        .url());

        moveTo(model, rowOf(Side.RIGHT, 11));
        assertEquals(
                files + "#diff-" + DiffText.sha256(PATH) + "R11",
                ((Effect.OpenUrl) model.update(Command.OPEN_BROWSER)).url());

        model.update(Command.MARK, 10, 80, 24);
        moveTo(model, rowOf(Side.RIGHT, 13));
        assertEquals(
                files + "#diff-" + DiffText.sha256(PATH) + "R11-R13",
                ((Effect.OpenUrl) model.update(Command.OPEN_BROWSER)).url());
    }

    @Test
    void spaceMarksARangeOnALineOnlyAndEscDropsItBeforeClosing() {
        AppModel model = openDiff();
        model.update(Command.MARK, 10, 80, 24);
        assertTrue(diff(model).mark().isEmpty(), "the index is no line to start a range on");

        int start = rowOf(Side.RIGHT, 10);
        moveTo(model, start);
        model.update(Command.MARK, 10, 80, 24);
        assertEquals(OptionalInt.of(start), diff(model).mark());
        model.update(Command.MOVE_DOWN, 10, 80, 24);
        assertEquals(OptionalInt.of(start), diff(model).mark(), "moving keeps the mark");
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "drop range")));

        model.update(Command.CLOSE_OVERLAY, 10, 80, 24);
        assertTrue(diff(model).mark().isEmpty());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "close")));

        model.update(Command.MARK, 10, 80, 24);
        model.update(Command.MARK, 10, 80, 24);
        assertTrue(diff(model).mark().isEmpty(), "space again drops the range");

        model.update(Command.CLOSE_OVERLAY, 10, 80, 24);
        assertTrue(model.state().open().work().pull().orElseThrow().shownPopup().isEmpty());
    }

    @Test
    void enterOnAFileOfTheIndexGoesToItsPatchAndNeverClosesTheDiff() {
        FileDiff other = new FileDiff("b.txt", "", "added", 1, 0, Optional.of("@@ -0,0 +1 @@\n+b"));
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF);
        model.onDiff(load.requestId(), List.of(APP, other));
        DiffText.Layout layout = DiffText.layout(List.of(APP, other), AppView.readerTextWidth(80));

        model.update(Command.MOVE_DOWN, 10, 80, 24);
        assertEquals(Effect.NONE, model.update(Command.OPEN, 10, 80, 24));
        assertEquals(layout.fileStarts().get(1), diff(model).cursor(), "the second row of the index is b.txt");
        assertEquals(
                Optional.of(DiffText.Kind.FILE),
                Optional.of(layout.rows().get(diff(model).cursor()).kind()));

        moveTo(model, diff(model).cursor() + 2);
        assertEquals(Effect.NONE, model.update(Command.OPEN, 10, 80, 24));
        assertInstanceOf(
                PullPopup.Diff.class,
                model.state().open().work().pull().orElseThrow().shownPopup().orElseThrow(),
                "Enter on a line keeps the diff open");
    }

    @Test
    void theIndexOfAWideFileJumpsFromEachOfItsRows() {
        FileDiff wide = new FileDiff("a/" + "x".repeat(30), "", "added", 1, 0, Optional.of("@@ -0,0 +1 @@\n+x"));
        DiffText.Layout layout = DiffText.layout(List.of(wide), 12);
        int start = layout.fileStarts().getFirst();
        assertTrue(start > 2, "the name takes several rows");
        for (int row = 0; row < start - 1; row++) {
            assertEquals(OptionalInt.of(start), layout.jumpFrom(row), "row " + row);
        }
        assertTrue(layout.jumpFrom(start).isEmpty());
    }

    @Test
    void theHeadingNamesTheLinesUnderTheCursor() {
        AppModel model = openDiff();
        moveTo(model, rowOf(Side.LEFT, 11));
        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
        assertTrue(frame.contains("App.java old line 11"), frame);

        model.update(Command.MARK, 10, 80, 24);
        moveTo(model, rowOf(Side.RIGHT, 31));
        frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
        assertTrue(frame.contains("a range stays in one hunk"), frame);
        String heading = frame.lines()
                .filter(line -> line.contains("#42 · 1 file"))
                .findFirst()
                .orElseThrow();
        assertFalse(heading.contains("line"), heading);
    }

    @Test
    void theCursorStaysInViewOnceTheTerminalIsMadeSmaller() {
        String patch = "@@ -0,0 +1,60 @@"
                + IntStream.rangeClosed(1, 60)
                        .mapToObj(line -> "\n+line " + line + ".")
                        .collect(Collectors.joining());
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = (Effect.LoadDiff) model.update(Command.VIEW_DIFF, 10, 160, 40);
        model.onDiff(load.requestId(), List.of(new FileDiff("a.txt", "", "added", 60, 0, Optional.of(patch))));
        for (int step = 0; step < 28; step++) {
            model.update(Command.MOVE_DOWN, 10, 160, 40);
        }
        String line = DiffText.layout(diff(model), AppView.readerTextWidth(160), true)
                .rows()
                .get(diff(model).cursor())
                .text();
        assertTrue(line.contains("line "), line);

        String frame = Frames.toPlainText(Frames.render(VIEW.render(model.state(), 160, 20), 160, 20));
        assertTrue(frame.contains(line.substring(line.indexOf("line "))), frame);
    }
}
