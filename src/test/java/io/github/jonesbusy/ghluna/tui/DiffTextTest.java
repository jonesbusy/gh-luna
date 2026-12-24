package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DiffTextTest {

    private static final FileDiff CHANGED =
            new FileDiff("src/App.java", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new\n same"));

    @Test
    void anIndexOfTheFilesComesFirstThenEachPatch() {
        DiffText.Layout layout =
                DiffText.layout(List.of(CHANGED, new FileDiff("logo.png", "", "added", 0, 0, Optional.empty())), 60);
        List<DiffText.Row> rows = layout.rows();
        assertEquals(new DiffText.Row("M src/App.java +1 -1", DiffText.Kind.INDEX), rows.get(0));
        assertEquals(new DiffText.Row("A logo.png +0 -0", DiffText.Kind.INDEX), rows.get(1));
        assertEquals(List.of(3, 9), layout.fileStarts());
        assertEquals(DiffText.Kind.FILE, rows.get(3).kind());
        assertEquals(DiffText.Kind.HUNK, rows.get(4).kind());
        assertEquals(new DiffText.Row("-old", DiffText.Kind.REMOVED), rows.get(5));
        assertEquals(new DiffText.Row("+new", DiffText.Kind.ADDED), rows.get(6));
        assertEquals(new DiffText.Row(" same", DiffText.Kind.CONTEXT), rows.get(7));
        assertEquals(DiffText.Kind.NOTE, rows.get(10).kind());
        assertTrue(rows.get(10).text().contains("binary"), rows.get(10).text());
    }

    @Test
    void aRenameNamesItsOldPath() {
        DiffText.Layout layout =
                DiffText.layout(List.of(new FileDiff("b.txt", "a.txt", "renamed", 0, 0, Optional.empty())), 60);
        assertEquals("R b.txt +0 -0", layout.rows().get(0).text());
        assertTrue(
                layout.rows().get(2).text().contains("(from a.txt)"),
                layout.rows().get(2).text());
        assertEquals("Renamed without changes.", layout.rows().get(3).text());
    }

    @Test
    void aLongLineIsSplitNotCutAndKeepsItsKind() {
        String line = "+" + "x".repeat(25);
        DiffText.Layout layout =
                DiffText.layout(List.of(new FileDiff("a", "", "modified", 1, 0, Optional.of(line))), 10);
        List<DiffText.Row> added = layout.rows().stream()
                .filter(row -> row.kind() == DiffText.Kind.ADDED)
                .toList();
        assertEquals(
                line, String.join("", added.stream().map(DiffText.Row::text).toList()));
        assertTrue(added.size() > 1);
    }

    @Test
    void jumpsGoToTheNextOrPreviousFileAndStopAtTheEnds() {
        DiffText.Layout layout = new DiffText.Layout(List.of(), List.of(3, 9));
        assertEquals(3, layout.nextFile(0));
        assertEquals(9, layout.nextFile(3));
        assertEquals(9, layout.nextFile(9));
        assertEquals(3, layout.previousFile(9));
        assertEquals(0, layout.previousFile(3));
    }

    @Test
    void noFilesSaysSo() {
        assertEquals(
                "No files changed.",
                DiffText.layout(List.of(), 40).rows().getFirst().text());
    }

    @Test
    void proposingToResolveAThreadDoesNotLayTheDiffOutAgain() {
        PullPopup.ReviewThreads threads = PullPopup.ReviewThreads.reading(1, Optional.of("octocat"));
        PullPopup.ReviewThreads proposed = new PullPopup.ReviewThreads(
                2,
                threads.threads(),
                threads.failure(),
                threads.viewer(),
                threads.deletion(),
                threads.resolution(),
                threads.pending());
        PullPopup.Diff diff = PullPopup.Diff.loading(1).withFiles(List.of(CHANGED));

        assertSame(
                DiffText.layout(diff.withThreads(threads), 80, true),
                DiffText.layout(diff.withThreads(proposed), 80, true));
    }
}
