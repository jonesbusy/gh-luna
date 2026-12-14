package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import java.util.List;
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
}
