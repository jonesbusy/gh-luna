package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
                List.of("  ─ html", "  <p align=\"center\">x</p>", "", "             mid"),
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
        assertEquals(
                List.of("<prefix>x</prefix> <pa> <abbr>y</abbr> <codex>"),
                texts(CommentText.layout("<prefix>x</prefix> <pa> <abbr>y</abbr> <codex>", 60)));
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

    @Test
    void anHtmlListReadsAsAMarkdownOneWithoutItsTags() {
        assertEquals(
                List.of("- one", "- two", ""),
                HtmlBlocks.lists(HtmlBlocks.split(List.of("<ul><li>one</li><li>two</li></ul>"))));
        assertEquals(List.of("• one", "• two"), texts(CommentText.layout("<ul><li>one</li><li>two</li></ul>", 30)));
    }

    @Test
    void listsNestedEitherWayGoTwoColumnsDeeperEach() {
        assertEquals(
                List.of("1. one", "  ◦ a", "  ◦ b", "2. two"),
                texts(CommentText.layout("<ol><li>one<ul><li>a</li><li>b</li></ul></li><li>two</li></ol>", 30)));
        assertEquals(
                List.of("• one", "  1. a", "  2. b", "• two"),
                texts(CommentText.layout("<ul><li>one<ol><li>a</li><li>b</li></ol></li><li>two</li></ul>", 30)));
    }

    @Test
    void aNumberedListStartsWhereItsStartSaysAndAnItemsValueSetsItsNumber() {
        assertEquals(
                List.of("3. c", "9. i", "10. j"),
                texts(CommentText.layout("<ol start=\"3\"><li>c</li><li value='9'>i</li><li>j</li></ol>", 30)));
    }

    @Test
    void upperCaseTagsWithAttributesAndItemsLeftOpenStillMakeItems() {
        assertEquals(
                List.of("• up", "• no close"),
                texts(CommentText.layout("<UL class=\"x\"><LI CLASS=\"y\">up<LI>no close</UL>", 30)));
    }

    @Test
    void aListSpreadOverIndentedLinesReadsAsTheSameListOnOneLine() {
        String spread = "<ol start=\"3\">\n  <li>three\n\n    <ul>\n      <li>nested</li>\n    </ul>\n  </li>\n</ol>";

        assertEquals(List.of("3. three", "  ◦ nested"), texts(CommentText.layout(spread, 30)));
        assertEquals(
                texts(CommentText.layout(spread, 30)),
                texts(CommentText.layout("<ol start=3><li>three<ul><li>nested</li></ul></li></ol>", 30)));
    }

    @Test
    void theLinesOfAnItemHangUnderItsTextAndAParagraphInsideSetsThemApart() {
        assertEquals(
                List.of("• one", "", "  two", "", "• three", "  line"),
                texts(CommentText.layout("<ul>\n<li><p>one</p><p>two</p></li>\n<li>three\nline</li>\n</ul>", 30)));
    }

    @Test
    void aLongItemWrapsUnderItsTextAndKeepsItsInlineMarks() {
        List<Row> rows = CommentText.layout(
                "<ol><li>Use `<li>` and **bold** and [the pull](https://github.com/o/r/pull/1) in one long item</li></ol>",
                30);

        assertEquals(List.of("1. Use <li> and bold and the", "   pull in one long item"), texts(rows));
        assertEquals(
                new Run(3, Tone.LINK, "https://github.com/o/r/pull/1"),
                rows.getFirst().runs().getLast());
    }

    @Test
    void textNextToAListIsSetApartByOneBlankRowAndNeverJoinsAnItem() {
        assertEquals(
                List.of("Before", "", "• x", "", "After"),
                texts(CommentText.layout("Before<ul><li>x</li></ul>After", 30)));
        assertEquals(
                List.of("Before", "", "• x", "", "After"),
                texts(CommentText.layout("Before\n\n<ul>\n  <li>x</li>\n</ul>\n\nAfter", 30)));
        assertEquals(List.of("Intro", "", "• x"), texts(CommentText.layout("<p>Intro</p>\n<ul><li>x</li></ul>\n", 30)));
    }

    @Test
    void listTagsInCodeStayAsTheyAre() {
        assertEquals(
                List.of("Text <ul><li> stays", "  <ul><li>code</li></ul>"),
                texts(CommentText.layout("Text `<ul><li>` stays\n```\n<ul><li>code</li></ul>\n```", 40)));
    }

    @Test
    void codeInsideAnItemKeepsItsLines() {
        List<Row> rows = CommentText.layout(
                "<ul>\n<li>item\n```js\nlet x = 1;\n```\n</li>\n<li><pre>\n  a\n  b\n</pre></li>\n</ul>", 30);

        assertEquals(List.of("• item", "  ─ js", "  let x = 1;", "•", "    a", "    b"), texts(rows));
        assertEquals(Kind.CODE, rows.get(2).kind());
        assertEquals(Kind.CODE, rows.get(4).kind());
    }

    @Test
    void aListInsideDetailsOrACentredBlockKeepsItsPlace() {
        assertEquals(
                List.of("▾ More", "  • a", "  • b", "", "after"),
                texts(CommentText.layout(
                        "<details><summary>More</summary>\n<ul><li>a</li><li>b</li></ul>\n</details>\nafter", 30)));
        assertEquals(
                List.of("     • mid"),
                texts(CommentText.layout("<div align=\"center\"><ul><li>mid</li></ul></div>", 16)));
    }

    @Test
    void strayAndUnclosedListTagsNeverLoseText() {
        assertEquals(
                List.of("stray", "", "• x", "  unclosed"),
                texts(CommentText.layout("</ul></li>stray <li>x <ol>unclosed", 30)));
        assertEquals(List.of("• x"), texts(CommentText.layout("<ul><li></li><li>x</li></ul>", 30)));
        assertEquals(List.of("<li"), texts(CommentText.layout("<li", 30)));
    }

    @Test
    void aPreBlockReadsAsCodeItsIndentationBlankLinesAndReferencesKept() {
        List<Row> rows = CommentText.layout(
                "Before\n<pre data-diff-id=\"1\" class=x>\nif (a &lt; b &amp;&amp; c) {\n    run(); // **not** [a](b) #12\n\n}\n</pre>\nAfter",
                40);

        assertEquals(
                List.of("Before", "  if (a < b && c) {", "      run(); // **not** [a](b) #12", " ", "  }", "After"),
                texts(rows));
        assertEquals(
                List.of(Kind.TEXT, Kind.CODE, Kind.CODE, Kind.CODE, Kind.CODE, Kind.TEXT),
                rows.stream().map(Row::kind).toList());
        assertTrue(rows.stream().allMatch(row -> row.runs().stream().noneMatch(run -> run.tone() == Tone.LINK)));
    }

    @Test
    void aPreWithCodeInsideOrItsTextOnItsOwnLineDropsBothTagsAndTheTagsInIt() {
        assertEquals(
                List.of("  x = <b>1</b>;", "  y"),
                texts(CommentText.layout(
                        "<PRE><code class=\"java\">x = &lt;b&gt;<b>1</b>&lt;/b&gt;;\ny</code></PRE>", 40)));
        assertEquals(List.of("text", "  one", "after"), texts(CommentText.layout("text <pre>one</pre> after", 40)));
    }

    @Test
    void nothingInAPreIsReadAsAListABlockOrAFence() {
        assertEquals(
                List.of("  <ul><li>a</li></ul>", "  ```", "  # not a heading", "  - not an item", "  ```"),
                texts(CommentText.layout(
                        "<pre>&lt;ul&gt;&lt;li&gt;a&lt;/li&gt;&lt;/ul&gt;<ul><li></li></ul>\n```\n# not a heading\n- not an item\n```</pre>",
                        40)));
    }

    @Test
    void aPreLeftOpenRunsToTheEndOfTheText() {
        assertEquals(
                List.of("before", "  open", "    rest", " ", "  x"),
                texts(CommentText.layout("before\n<pre>open\n  rest\n\n<p>x</p>", 40)));
    }

    @Test
    void aPreInsideAnItemIsCodeUnderItsMark() {
        assertEquals(
                List.of("• Example:", "    if (a < b) {", "        run();", "    }", "• next"),
                texts(CommentText.layout(
                        "<ul><li>Example:<pre><code>\n  if (a &lt; b) {\n      run();\n  }\n</code></pre></li><li>next</li></ul>",
                        40)));
    }

    @Test
    void preTagsInCodeStayAsTyped() {
        assertEquals(
                List.of("Write <pre> and <ul> then", "  <pre>x</pre>"),
                texts(CommentText.layout("Write ``<pre>`` and ``<ul>`` then\n```\n<pre>x</pre>\n```", 40)));
    }

    @Test
    void aListNeverClosedEndsAtABlankLineBeforeUnindentedText() {
        assertEquals(
                List.of("• open item", "  under it", "", "Text after.", "", "More text."),
                texts(CommentText.layout("<ul>\n<li>open item\n  under it\n\nText after.\n\nMore text.", 40)));
        assertEquals(List.of("• open", "", "Text"), texts(CommentText.layout("<li>open\n\nText", 40)));
    }

    @Test
    void aListNeverClosedEndsAtAHeading() {
        assertEquals(
                List.of("1. one", "2. two", "", "Heading", "text"),
                texts(CommentText.layout("<ol><li>one\n<li>two\n## Heading\ntext", 40)));
        assertEquals(List.of("• one", "", "Heading"), texts(CommentText.layout("<ul><li>one\n<h2>Heading</h2>", 40)));
    }

    @Test
    void aListNeverClosedGoesOnAcrossABlankLineBeforeAnItemOrAnIndentedLine() {
        assertEquals(List.of("• a", "• b", "  more"), texts(CommentText.layout("<ul>\n<li>a\n\n<li>b\n\n  more", 40)));
    }

    @Test
    void aClosedListKeepsItsTextAcrossBlankLinesAndHeadings() {
        assertEquals(
                List.of("• a", "• b", "  para", "Title", "", "after"),
                texts(CommentText.layout("<ul>\n<li>a</li>\n\n<li>b\n\npara\n# Title\n</li>\n</ul>\nafter", 40)));
    }

    @Test
    void aCloseTagPairsWithTheInnermostListAndTheUnclosedOuterOneEndsWithEveryListInIt() {
        assertEquals(
                List.of("• outer", "  ◦ inner", "", "back in outer", "after"),
                texts(CommentText.layout("<ul><li>outer\n<ul><li>inner\n\nback in outer</li></ul>\nafter", 40)));
    }
}
