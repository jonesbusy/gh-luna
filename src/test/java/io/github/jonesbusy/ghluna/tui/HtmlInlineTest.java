package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import io.github.jonesbusy.ghluna.tui.CommentText.Run;
import io.github.jonesbusy.ghluna.tui.CommentText.Tone;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlInlineTest {

    private static List<String> texts(List<Row> rows) {
        return rows.stream().map(Row::text).toList();
    }

    private static List<String> texts(String body) {
        return texts(CommentText.layout(body, 60));
    }

    private static List<Run> runs(String body) {
        return CommentText.layout(body, 60).stream()
                .flatMap(row -> row.runs().stream())
                .toList();
    }

    @Test
    void anHtmlLinkReadsAsTheSameLinkAsAMarkdownOne() {
        String target = "https://github.com/o/r/pull/1";

        assertEquals(
                CommentText.layout("See [the pull](" + target + ") now", 60),
                CommentText.layout("See <a href=\"" + target + "\">the pull</a> now", 60));
        assertEquals(
                CommentText.layout("See [the pull](" + target + ") now", 60),
                CommentText.layout("See <A class=x HREF='" + target + "' title=\"t\">the pull</A> now", 60));
        assertEquals(
                List.of(new CommentText.Link(target, List.of(new CommentText.Place(0, 1)))),
                CommentText.links(CommentText.layout("See <a href=\"" + target + "\">the pull</a> now", 60)));
    }

    @Test
    void aLinksAddressIsDecodedAndAnAddressMarkdownCannotHoldStillOpensWhole() {
        assertEquals(
                List.of(
                        new Run(4, Tone.PLAIN, ""),
                        new Run(4, Tone.LINK, "https://github.com/o/r?b=1&c=2"),
                        new Run(4, Tone.PLAIN, "")),
                runs("See <a href=\"https://github.com/o/r?b=1&amp;c=2\">docs</a> now"));
        assertEquals(
                List.of(new Run(4, Tone.LINK, "https://github.com/o/r/a%20%28b%29")),
                runs("<a href=\"https://github.com/o/r/a (b)\">docs</a>"));
        assertEquals(texts("[docs](https://x.y/a?b=1&c=2)"), texts("<a href=\"https://x.y/a?b=1&amp;c=2\">docs</a>"));
        assertEquals(List.of("docs (https://x.y/a?b=1&c=2)"), texts("<a href=\"https://x.y/a?b=1&amp;c=2\">docs</a>"));
    }

    @Test
    void aLinkWhoseTagRunsOverTwoLinesReadsAsOneLink() {
        List<Row> rows = CommentText.layout(
                "OWASP - <a href=\"https://github.com/OWASP/Top10\">Top 10 2021 Category A7 - Identification and\n"
                        + "  Authentication Failures</a></li>",
                80);

        assertEquals(
                List.of("OWASP - Top 10 2021 Category A7 - Identification and Authentication Failures"), texts(rows));
        assertEquals(
                new Run(68, Tone.LINK, "https://github.com/OWASP/Top10"),
                rows.getFirst().runs().getLast());
        assertEquals(
                List.of("before the end (https://x.y)"),
                texts(CommentText.layout("before <a\nhref=\"https://x.y\">the end</a>", 60)));
    }

    @Test
    void aLinkWithoutAnAddressItMayOpenKeepsOnlyItsText() {
        assertEquals(
                List.of("none, empty, script, data, mail (mailto:a@b.c)"),
                texts("<a name=\"x\">none</a>, <a href=\"\">empty</a>, <a href=\" JavaScript:alert(1)\">script</a>,"
                        + " <a href=\"data:text/html,x\">data</a>, <a href='mailto:a@b.c'>mail</a>"));
        assertEquals(List.of(), runs("<a href=\"javascript:alert(1)\">script</a>"));
    }

    @Test
    void codeKeepsWhatItHoldsAsTypedAndEmphasisTagsGo() {
        assertEquals(
                List.of("a*b*c, x `t` y [n](1) #12, bold strong em i."),
                texts(
                        "<code>a*b*c</code>, <CODE class=\"c\">x `t` y [n](1) #12</CODE>, <b>bold</b> <STRONG>strong</STRONG>"
                                + " <em>em</em> <i class=\"x\">i</i>."));
        assertEquals(List.of(), runs("<code>#12 https://x.y</code>"));
    }

    @Test
    void unclosedAndStrayTagsLoseNoText() {
        assertEquals(
                List.of("open code, open link, open bold, stray end."),
                texts("<code>open code, <a href=\"https://x.y\">open link, <b>open bold, stray</a> end</code>."));
    }

    @Test
    void tagsThatOnlyStyleTheirTextGoAndARaisedOrLoweredNumberStaysApart() {
        assertEquals(
                List.of("Ctrl+C x² 10⁻³ H₂O 2 the 4th pic (i.png)"),
                texts("<kbd>Ctrl</kbd>+<kbd>C</kbd> x<sup>2</sup> 10<sup>-3</sup> H<sub>2</sub>O <sup>2</sup>"
                        + " <sub><b>the</b></sub> 4<sup>th</sup> <img src=\"i.png\" alt=\"pic\">"));
    }

    @Test
    void aLinkHoldsItsImagesAsTheirWordsBesideItsText() {
        String target = "https://github.com/octocat";

        assertEquals(
                CommentText.layout("[The Octocat](" + target + ")", 60),
                CommentText.layout(
                        "<a href=\"" + target + "\"><img src=\"https://x.y/1\" alt=\"The Octocat\"/><br />"
                                + "<sub><b>The Octocat</b></sub></a>",
                        60));
        assertEquals(
                CommentText.layout("[logo Home](" + target + ")", 60),
                CommentText.layout("<a href=\"" + target + "\"><img src=\"l.png\" alt=\"logo\"> Home</a>", 60));
        assertEquals(
                CommentText.layout("[one two](" + target + ")", 60),
                CommentText.layout(
                        "<a href=\"" + target + "\"><img src=\"1\" alt=\"one\"><img src=\"2\" alt=\"two\"></a>", 60));
    }

    @Test
    void referencesAreDecodedOnceAndWhatTheyGiveIsNeverReadAgain() {
        assertEquals(
                List.of("&lt; <ul><li>x</li></ul> <a href=\"https://x.y\">t</a> **b** #12 `c` [l](https://x.y)"),
                texts(CommentText.layout(
                        "&amp;lt; &lt;ul&gt;&lt;li&gt;x&lt;/li&gt;&lt;/ul&gt; &lt;a href=&quot;https://x.y&quot;&gt;t&lt;/a&gt;"
                                + " &#42;&#42;b&#42;&#42; &#35;12 &#96;c&#96; &#91;l&#93;&#40;https://x.y&#41;",
                        200)));
        assertEquals(List.of(), runs("&#35;12 &lt;https://x.y&gt;"));
    }

    @Test
    void namedAndNumericReferencesDecodeAndUnknownOnesStay() {
        assertEquals(
                List.of("& < > \" ' a b — – … ‘’ “” © ® ™ → A B é &bogus; &amp"),
                texts("&amp; &lt; &gt; &quot; &apos; a&nbsp;b &mdash; &ndash; &hellip; &lsquo;&rsquo; &ldquo;&rdquo;"
                        + " &copy; &reg; &trade; &rarr; &#65; &#x42; &#233; &bogus; &amp"));
    }

    @Test
    void aNumericReferenceNeverSendsAControlCharacterToTheTerminal() {
        String shown = String.join("", texts("a&#27;[31mb&#x9b;c&#0;d&#x202E;e&#7;f&#xD800;g&#1114112;h&#xFDD0;i"));

        assertEquals("a�[31mb�c�d�e�f�g�h�i", shown);
        assertTrue(shown.chars().noneMatch(c -> TerminalText.unsafe((char) c)));
    }

    @Test
    void codeSpansAndFencedCodeKeepTheirReferencesAndTagsAsTyped() {
        assertEquals(List.of("Code &amp; <b>x</b> stays & goes"), texts("Code `&amp; <b>x</b>` stays &amp; goes"));
        List<Row> rows = CommentText.layout("```\n<a href=\"https://x.y\">x</a> &amp; <code>c</code>\n```", 60);
        assertEquals(List.of("  <a href=\"https://x.y\">x</a> &amp; <code>c</code>"), texts(rows));
        assertEquals(Kind.CODE, rows.getFirst().kind());
    }

    @Test
    void headingsAndTableCellsReadTheirInlineHtml() {
        assertEquals(List.of("Heading with code & more"), texts("## Heading with <code>code</code> &amp; more"));
        List<Row> table = CommentText.layout(
                "| h &amp; | <code>c</code> |\n|---|---|\n| <a href=\"https://github.com/o\">l</a> | &lt;b&gt; |", 60);
        assertEquals(
                List.of("┌─────┬─────┐", "│ h & │ c   │", "╞═════╪═════╡", "│ l   │ <b> │", "└─────┴─────┘"),
                texts(table));
        assertTrue(table.get(3).runs().contains(new Run(1, Tone.LINK, "https://github.com/o")));
    }

    @Test
    void aStandInTheTextBringsIsDroppedNotTakenForTheCharacterItStandsFor() {
        assertEquals(List.of("ab"), texts("a﷐b"));
        assertEquals("ab", CommentText.inline("a﷖b"));
    }

    @Test
    void theOneLineFactsReadTheirInlineHtml() {
        assertEquals(
                "Use String & char[] here", CommentText.inline("Use <code>String</code> &amp; `char[]` <b>here</b>"));
    }

    @Test
    void aLongLineFullOfOpenTagsAndAmpersandsLaysOutQuickly() {
        String line = "<a href=\"x\" <code <b &amp &#9 `".repeat(20_000);

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> CommentText.layout(line + "\n" + line, 80));
        assertTimeoutPreemptively(
                Duration.ofSeconds(5), () -> CommentText.layout("<a href=\"https://x.y\"><code>".repeat(20_000), 80));
    }

    @Test
    void anAnchorLinkResolvesAgainstTheFileItIsIn() {
        List<Run> runs = CommentText.layout("<a href=\"#usage\">Usage</a>", 60, Links.of("o/r", "main", "README.md"))
                .getFirst()
                .runs();

        assertEquals(List.of(new Run(5, Tone.LINK, "https://github.com/o/r/blob/main/README.md#usage")), runs);
    }
}
