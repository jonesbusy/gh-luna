package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import io.github.jonesbusy.ghluna.tui.CommentText.Tone;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarkdownTableTest {

    private static List<String> texts(List<Row> rows) {
        return rows.stream().map(Row::text).toList();
    }

    @Test
    void aTableReadsAsAGridWithItsHeaderAboveADoubleRule() {
        List<Row> rows = CommentText.layout("""
                Before.

                | Key | Action |
                |-----|--------|
                | `q` | Quit |
                | `?` | Help |

                After.
                """, 80);

        assertEquals(
                List.of(
                        "Before.",
                        "",
                        "┌─────┬────────┐",
                        "│ Key │ Action │",
                        "╞═════╪════════╡",
                        "│ q   │ Quit   │",
                        "│ ?   │ Help   │",
                        "└─────┴────────┘",
                        "",
                        "After."),
                texts(rows));
        assertEquals(Kind.TABLE_HEAD, rows.get(3).kind());
        assertEquals(Kind.TABLE, rows.get(5).kind());
        assertEquals(Tone.BORDER, rows.get(2).runs().getFirst().tone());
        assertEquals(Tone.BORDER, rows.get(5).runs().getFirst().tone());
        assertEquals(Tone.BORDER, rows.get(5).runs().getLast().tone());
    }

    @Test
    void columnsAlignAsTheDelimiterLineSays() {
        List<Row> rows = CommentText.layout("""
                Left | Center | Right
                :--- | :----: | ----:
                a | b | c
                """, 80);

        assertEquals(
                List.of(
                        "┌──────┬────────┬───────┐",
                        "│ Left │ Center │ Right │",
                        "╞══════╪════════╪═══════╡",
                        "│ a    │   b    │     c │",
                        "└──────┴────────┴───────┘"),
                texts(rows));
    }

    @Test
    void anEscapedPipeStaysInItsCellAndMissingCellsAreEmpty() {
        List<Row> rows = CommentText.layout("""
                | Operator | Meaning |
                | --- | --- |
                | `a \\| b` | either |
                | alone |
                """, 80);

        assertEquals(
                List.of(
                        "┌──────────┬─────────┐",
                        "│ Operator │ Meaning │",
                        "╞══════════╪═════════╡",
                        "│ a | b    │ either  │",
                        "│ alone    │         │",
                        "└──────────┴─────────┘"),
                texts(rows));
    }

    @Test
    void aLinkInACellStillOpensItsPage() {
        List<Row> rows = CommentText.layout("""
                | Issue | State |
                | --- | --- |
                | #12 | **open** |
                """, 80, Links.in("octocat/gh-luna"));

        assertEquals("│ #12   │ open  │", rows.get(3).text());
        List<CommentText.Link> links = CommentText.links(rows);
        assertEquals(1, links.size());
        assertEquals(
                "https://github.com/octocat/gh-luna/issues/12", links.getFirst().target());
        assertEquals(3, links.getFirst().row());
    }

    @Test
    void aTableWiderThanTheRoomWrapsItsWidestColumnWithARuleBetweenRows() {
        List<Row> rows = CommentText.layout("""
                | Key | What it does |
                |-----|--------------|
                | q | Quits the application after asking |
                | r | Reloads |
                """, 30);

        assertEquals(
                List.of(
                        "┌─────┬──────────────────────┐",
                        "│ Key │ What it does         │",
                        "╞═════╪══════════════════════╡",
                        "│ q   │ Quits the            │",
                        "│     │ application after    │",
                        "│     │ asking               │",
                        "├─────┼──────────────────────┤",
                        "│ r   │ Reloads              │",
                        "└─────┴──────────────────────┘"),
                texts(rows));
        assertTrue(
                rows.stream().allMatch(row -> CharWidth.of(row.text()) <= 30),
                texts(rows).toString());
    }

    @Test
    void aBreakInACellStartsANewLineInIt() {
        List<Row> rows = CommentText.layout("""
                | Name | Notes |
                | --- | --- |
                | one | first<br>second |
                """, 80);

        assertEquals(
                List.of(
                        "┌──────┬────────┐",
                        "│ Name │ Notes  │",
                        "╞══════╪════════╡",
                        "│ one  │ first  │",
                        "│      │ second │",
                        "└──────┴────────┘"),
                texts(rows));
    }

    @Test
    void aTableTooWideForItsColumnsReadsAsRecords() {
        List<Row> rows = CommentText.layout("""
                | A | B | C | D | E |
                |---|---|---|---|---|
                | one | two | three | four | five |
                | 1 | 2 | 3 | 4 | 5 |
                """, 20);

        assertEquals(
                List.of(
                        "A: one",
                        "B: two",
                        "C: three",
                        "D: four",
                        "E: five",
                        "────────────────────",
                        "A: 1",
                        "B: 2",
                        "C: 3",
                        "D: 4",
                        "E: 5"),
                texts(rows));
    }

    @Test
    void aPipeWithoutADelimiterLineIsNoTable() {
        assertEquals(
                List.of("a | b", "", "c | d", "--- | ---x"),
                texts(CommentText.layout("a | b\n\nc | d\n--- | ---x", 80)));
    }

    @Test
    void aHeaderAndADelimiterWithDifferentCountsAreNoTable() {
        assertEquals(List.of("a | b | c", "|---|---|"), texts(CommentText.layout("a | b | c\n|---|---|", 80)));
    }

    @Test
    void aTableInsideDetailsKeepsItsMargin() {
        List<Row> rows = CommentText.layout("""
                <details><summary>Keys</summary>

                | Key | Action |
                |-----|--------|
                | q | Quit |

                </details>
                """, 80);

        assertEquals("▾ Keys", rows.getFirst().text());
        assertTrue(
                rows.stream().anyMatch(row -> row.text().equals("  │ q   │ Quit   │")),
                texts(rows).toString());
    }

    @Test
    void anEmptyHeaderIsNotDrawn() {
        assertEquals(
                List.of("┌───┬───┐", "│ a │ b │", "└───┴───┘"),
                texts(CommentText.layout("| | |\n|---|---|\n| a | b |", 80)));
    }
}
