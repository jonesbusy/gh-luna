package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import io.github.jonesbusy.ghluna.tui.CommentText.Run;
import io.github.jonesbusy.ghluna.tui.CommentText.Tone;
import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlBlocksTest {

    private static List<String> texts(List<Row> rows) {
        return rows.stream().map(Row::text).toList();
    }

    @Test
    void aCentredParagraphIsPaddedToTheMiddleOfTheWidthWithoutItsTags() {
        assertEquals(
                List.of("        gh-luna", "", "Read on."),
                texts(CommentText.layout("<p align=\"center\">gh-luna</p>\nRead on.", 23)));
    }

    @Test
    void aCentredBlockOverSeveralLinesCentresEachRowAndBreaksWhereABrIs() {
        assertEquals(
                List.of("   one", "  three", "   four", "", "left"),
                texts(CommentText.layout("<div align='center'>\none<br/>three<br />four\n</div>\n\nleft", 10)));
    }

    @Test
    void aWrappedCentredParagraphCentresEveryRow() {
        assertEquals(
                List.of("  one two", " three four", "    five"),
                texts(CommentText.layout("<p align=center>one two three four five</p>", 12)));
    }

    @Test
    void aRightAlignedBlockEndsAtTheRightEdge() {
        assertEquals(List.of("      end"), texts(CommentText.layout("<div align=\"right\">end</div>", 9)));
    }

    @Test
    void aBlockWithoutAlignKeepsTheAlignmentAroundIt() {
        assertEquals(
                List.of("    in", "", "    p", "", "out"),
                texts(CommentText.layout("<DIV ALIGN=CENTER>\n<div>in</div>\n<p>p</p>\n</DIV>\nout", 10)));
    }

    @Test
    void aParagraphIsSetApartByABlankRowAndADivIsNot() {
        assertEquals(
                List.of("before", "", "para", "", "inside", "after"),
                texts(CommentText.layout("before\n<p>para</p>\n<div>inside</div>\nafter", 40)));
    }

    @Test
    void anHtmlHeadingReadsAsAHeadingCentredWhenAligned() {
        List<Row> rows = CommentText.layout("<h1 align=\"center\">Title</h1>\n<h3>Small</h3>", 15);

        assertEquals(List.of("     Title", "Small"), texts(rows));
        assertEquals(
                List.of(Kind.HEADING, Kind.HEADING),
                rows.stream().map(Row::kind).toList());
    }

    @Test
    void aCentredLinkKeepsItsRunAfterThePadding() {
        Row row = CommentText.layout("<p align=\"center\">[the pull](https://github.com/o/r/pull/1)</p>", 20)
                .getFirst();

        assertEquals("      the pull", row.text());
        assertEquals(6, row.margin());
        assertEquals(List.of(new Run(8, Tone.LINK, "https://github.com/o/r/pull/1")), row.runs());
    }

    @Test
    void codeInsideACentredBlockKeepsItsLeftEdge() {
        assertEquals(
                List.of("  <p align=\"center\">x</p>", "", "             mid"),
                texts(CommentText.layout(
                        "<div align=center>\n\n```html\n<p align=\"center\">x</p>\n```\n\nmid\n</div>", 30)));
    }

    @Test
    void tagsInACodeSpanAreKept() {
        assertEquals(
                List.of("Write <p align=center> to centre."),
                texts(CommentText.layout("Write `<p align=center>` to centre.", 40)));
    }

    @Test
    void aCentredBlockInsideDetailsIsCentredInTheRoomLeftBesideTheMargin() {
        assertEquals(
                List.of("▾ s", "     mid"),
                texts(CommentText.layout(
                        "<details><summary>s</summary>\n<p align=\"center\">mid</p>\n</details>", 12)));
    }

    @Test
    void anUnclosedOrStrayTagShowsNothing() {
        assertEquals(List.of("text", "", "more"), texts(CommentText.layout("</div>text</p>\n<p>more", 40)));
    }

    @Test
    void wordsThatStartLikeATagAreNotOne() {
        assertEquals(List.of("<pre>x</pre> <pa>"), texts(CommentText.layout("<pre>x</pre> <pa>", 40)));
    }

    @Test
    void aBreakAtTheEndOfALineAddsNoBlankRowButABreakAloneDoes() {
        assertEquals(List.of("one", "two", "", "three"), texts(CommentText.layout("one<br>\ntwo\n<br>\nthree", 40)));
    }

    @Test
    void aQuotedLineStaysInItsQuote() {
        assertEquals(List.of("│ <p>quoted</p>"), texts(CommentText.layout("> <p>quoted</p>", 40)));
    }

    @Test
    void aTableInACentredBlockIsCentredWholeAndKeepsTheBreaksInItsCells() {
        assertEquals(
                List.of(
                        "          ┌───┬───┐",
                        "          │ a │ c │",
                        "          │ b │   │",
                        "          ╞═══╪═══╡",
                        "          │ d │ f │",
                        "          │ e │   │",
                        "          └───┴───┘"),
                texts(CommentText.layout(
                        "<div align=\"center\">\n\n| a<br>b | c |\n|---|---|\n| d<br>e | f |\n\n</div>", 30)));
    }
}
