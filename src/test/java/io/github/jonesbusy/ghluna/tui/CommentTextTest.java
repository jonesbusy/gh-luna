package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Alert;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CommentTextTest {

    private static List<String> texts(List<Row> rows) {
        return rows.stream().map(Row::text).toList();
    }

    @Test
    void wrapsWordsToTheWidth() {
        assertEquals(List.of("one two", "three four", "five"), CommentText.wrap("one two three four five", "", "", 10));
    }

    @Test
    void splitsAWordWiderThanTheRowWithoutLosingAnything() {
        List<String> rows = CommentText.wrap("see abcdefghijklmnop end", "", "", 8);
        assertEquals(
                "see abcdefghijklmnop end",
                String.join("", rows)
                        .replace("see", "see ")
                        .replace("end", " end")
                        .replace("  ", " "));
        assertTrue(rows.stream().allMatch(row -> CharWidth.of(row) <= 8), rows.toString());
    }

    @Test
    void wrapsWideCharactersByDisplayWidth() {
        List<String> rows = CommentText.wrap("日本語の文章です", "", "", 6);
        assertTrue(rows.stream().allMatch(row -> CharWidth.of(row) <= 6), rows.toString());
        assertEquals("日本語の文章です", String.join("", rows));
    }

    @Test
    void keepsEveryWordOfALongComment() {
        String body = "word ".repeat(500).strip();
        List<Row> rows = CommentText.layout(body, 30);
        long words = rows.stream()
                .flatMap(row -> List.of(row.text().split(" ")).stream())
                .filter(word -> word.equals("word"))
                .count();
        assertEquals(500, words);
        assertTrue(rows.size() > 50);
    }

    @Test
    void listItemsHangUnderTheirBullet() {
        assertEquals(
                List.of("• first item that", "  wraps", "1. second"),
                texts(CommentText.layout("- first item that wraps\n1. second", 17)));
    }

    @Test
    void headingsQuotesAndCodeKeepTheirKind() {
        List<Row> rows = CommentText.layout("## Title\n\n> quoted\n\n```java\nint x = 1;\n```", 40);
        assertEquals(
                List.of(
                        new Row("Title", Kind.HEADING),
                        new Row("", Kind.TEXT),
                        new Row("│ quoted", Kind.QUOTE),
                        new Row("", Kind.TEXT),
                        new Row("  int x = 1;", Kind.CODE)),
                rows);
    }

    @Test
    void linksReadAsTextAndAddressAndMarksGo() {
        assertEquals(
                "See docs (https://x.y) and logo (https://x.y/a.png)",
                CommentText.inline("See [docs](https://x.y) and ![logo](https://x.y/a.png)"));
        assertEquals("a bold and code", CommentText.inline("a **bold** and `code`"));
    }

    @Test
    void dropsHtmlCommentsAndShowsAnEmptyBody() {
        assertEquals(List.of("visible"), texts(CommentText.layout("<!-- bot\nmeta -->\nvisible", 20)));
        assertEquals(List.of("(no text)"), texts(CommentText.layout("", 20)));
    }

    @Test
    void codeLinesAreSplitNotCut() {
        List<Row> rows = CommentText.layout("```\n" + "x".repeat(25) + "\n```", 10);
        assertEquals("  " + "x".repeat(25), String.join("", texts(rows)));
    }

    @Test
    void anAlertReadsAsItsLabelBehindAHeavyBar() {
        List<Row> rows = CommentText.layout("> [!WARNING]\n> Back up your data\n> before you run it.\n\nAfter.", 40);

        assertEquals(List.of("┃ Warning", "┃ Back up your data", "┃ before you run it.", "", "After."), texts(rows));
        assertEquals(new Row("┃ Warning", Kind.ALERT_TITLE, Optional.of(Alert.WARNING)), rows.getFirst());
        assertEquals(Kind.ALERT, rows.get(1).kind());
        assertEquals(Optional.of(Alert.WARNING), rows.get(1).alert());
        assertEquals(Kind.TEXT, rows.getLast().kind());
    }

    @Test
    void everyAlertIsKnownWhateverItsCase() {
        for (Alert alert : Alert.values()) {
            String marker = "> [!" + alert.name().toLowerCase(java.util.Locale.ROOT) + "]\n> text";
            Row title = CommentText.layout(marker, 40).getFirst();
            assertEquals("┃ " + alert.label(), title.text());
            assertEquals(Optional.of(alert), title.alert());
        }
    }

    @Test
    void anAlertKeepsItsBarOnWrappedRowsListsBlankLinesAndCode() {
        List<Row> rows = CommentText.layout(
                "> [!TIP]\n> one two three four five six\n>\n> - an item\n> ```\n> code here\n> ```", 16);

        assertEquals(
                List.of("┃ Tip", "┃ one two three", "┃ four five six", "┃", "┃ • an item", "┃   code here"),
                texts(rows));
        assertTrue(rows.stream().allMatch(row -> row.alert().equals(Optional.of(Alert.TIP))), rows.toString());
        assertTrue(rows.stream().allMatch(row -> CharWidth.of(row.text()) <= 16), rows.toString());
    }

    @Test
    void aPlainQuoteOrAnUnknownMarkerStaysAQuote() {
        List<Row> rows = CommentText.layout("> [!TODO]\n> later", 40);

        assertEquals(List.of("│ [!TODO]", "│ later"), texts(rows));
        assertTrue(rows.stream()
                .allMatch(row -> row.kind() == Kind.QUOTE && row.alert().isEmpty()));
    }

    @Test
    void aMarkerInsideCodeIsCode() {
        List<Row> rows = CommentText.layout("```\n> [!NOTE]\n```", 40);

        assertEquals(List.of(new Row("  > [!NOTE]", Kind.CODE)), rows);
    }
}
