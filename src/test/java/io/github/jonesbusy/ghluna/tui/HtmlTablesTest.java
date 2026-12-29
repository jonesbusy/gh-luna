package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;

class HtmlTablesTest {

    /** Two people as All Contributors writes them, the second with a site gh-luna cannot open. */
    private static final String CONTRIBUTORS = """
            ## Contributors

            <!-- ALL-CONTRIBUTORS-LIST:START - Do not remove or modify this section -->
            <table>
              <tbody>
                <tr>
                  <td align="center" valign="top" width="14.28%%"><a href="https://github.com/octocat"><img src="https://avatars.githubusercontent.com/u/1?v=4?s=100" width="100px;" alt="Mona Lisa"/><br /><sub><b>Mona Lisa</b></sub></a><br /><a href="#infra-octocat" title="Infrastructure (Hosting, Build-Tools, etc)">🚇</a> <a href="#code-octocat" title="Code">💻</a></td>
                  <td align="center" valign="top" width="14.28%%"><a href="%s"><img src="https://avatars.githubusercontent.com/u/2?v=4?s=100" width="100px;" alt="Hubot"/><br /><sub><b>Hubot</b></sub></a><br /><a href="#doc-hubot" title="Documentation">📖</a></td>
                </tr>
                <tr>
                  <td align="center" valign="top" width="14.28%%"><a href="https://github.com/monalisa"><img src="https://avatars.githubusercontent.com/u/3?v=4?s=100" width="100px;" alt="Monalisa"/><br /><sub><b>Monalisa</b></sub></a><br /><a href="#code-monalisa" title="Code">💻</a></td>
                </tr>
              </tbody>
            </table>

            <!-- ALL-CONTRIBUTORS-LIST:END -->

            ## License
            """;

    private static List<String> texts(List<Row> rows) {
        return rows.stream().map(row -> row.text().replace('\u00A0', ' ')).toList();
    }

    private static List<String> texts(String body) {
        return texts(CommentText.layout(body, 80));
    }

    @Test
    void allContributorsReadsAsAGridOfNamesOverTheirContributions() {
        List<Row> rows = CommentText.layout(
                CONTRIBUTORS.formatted("https://github.com/hubot"), 80, Links.of("o/r", "HEAD", "README.md"));

        assertEquals(
                List.of(
                        "Contributors",
                        "",
                        "┌───────────┬───────┐",
                        "│ Mona Lisa │ Hubot │",
                        "│   🚇 💻   │  📖   │",
                        "├───────────┼───────┤",
                        "│ Monalisa  │       │",
                        "│    💻     │       │",
                        "└───────────┴───────┘",
                        "",
                        "License"),
                texts(rows));
        assertEquals(
                List.of(
                        "https://github.com/octocat",
                        "https://github.com/hubot",
                        "https://github.com/o/r/blob/HEAD/README.md#infra-octocat",
                        "https://github.com/o/r/blob/HEAD/README.md#code-octocat",
                        "https://github.com/o/r/blob/HEAD/README.md#doc-hubot",
                        "https://github.com/monalisa",
                        "https://github.com/o/r/blob/HEAD/README.md#code-monalisa"),
                CommentText.links(rows).stream().map(CommentText.Link::target).toList());
    }

    @Test
    void aGridTooNarrowForItsWordsReadsAsOneCellPerLine() {
        List<Row> rows = CommentText.layout(
                CONTRIBUTORS.formatted("https://hubot.example.com/about"), 45, Links.of("o/r", "HEAD", "README.md"));

        assertEquals(
                List.of(
                        "Contributors",
                        "",
                        "Mona Lisa 🚇 💻",
                        "Hubot (https://hubot.example.com/about) 📖",
                        "────────────────────────────────────────",
                        "Monalisa 💻",
                        "",
                        "License"),
                texts(rows));
    }

    @Test
    void anHtmlTableWithAHeaderReadsAsTheMarkdownOne() {
        String markdown = """
                | Key | Action |
                |:---:|-------:|
                | `q` | Quit \\| leave |
                | **?** | [Help](https://github.com/o/r) |
                """;
        String html = """
                <TABLE class="keys">
                <colgroup><col width="10"><col></colgroup>
                <thead><tr><th>Key</th><th>Action</th></tr></thead>
                <tbody>
                <tr align="center"><td><code>q</code></td><td
                  align="right"
                >Quit | leave</td></tr>
                <tr><td><b>?</b>
                <td><a href="https://github.com/o/r">Help</a>
                </tbody>
                </TABLE>
                """;

        assertEquals(CommentText.layout(markdown, 80), CommentText.layout(html, 80));
        assertEquals(CommentText.layout(markdown, 14), CommentText.layout(html, 14));
        assertEquals(Kind.TABLE_HEAD, CommentText.layout(html, 80).get(1).kind());
    }

    @Test
    void aRowOfHeaderCellsIsTheHeaderOnlyWhenTheOthersAreNot() {
        assertEquals(
                List.of("┌───┬───┐", "│ a │ b │", "╞═══╪═══╡", "│ 1 │ 2 │", "└───┴───┘"),
                texts("<table><tr><th>a</th><th>b</th></tr><tr><th>1</th><td>2</td></tr></table>"));
        assertEquals(
                List.of("┌───┬───┐", "│ a │ b │", "│ 1 │ 2 │", "└───┴───┘"),
                texts("<table><tr><th>a</th><th>b</th></tr><tr><th>1</th><th>2</th></tr></table>"));
    }

    @Test
    void spansKeepTheOtherCellsInTheirColumnAndEmptyColumnsAndRowsGo() {
        assertEquals(
                List.of(
                        "┌───┬───┬───┐",
                        "│ a │ b │ c │",
                        "╞═══╪═══╪═══╡",
                        "│ 1 │ 2 │ 3 │",
                        "│   │ 4 │ 5 │",
                        "│ 6 │   │ 7 │",
                        "└───┴───┴───┘"),
                texts("""
                        <table>
                        <tr><th>a</th><th>b</th><th>c</th><th></th></tr>
                        <tr><td rowspan="2">1</td><td>2</td><td>3</td></tr>
                        <tr><td>4</td><td>5</td></tr>
                        <tr><td></td></tr>
                        <tr><td colspan="2">6</td><td>7</td></tr>
                        </table>
                        """));
    }

    @Test
    void theBlocksOfACellReadAsItsLines() {
        assertEquals(
                List.of(
                        "┌────────────────┬───────────────┐",
                        "│ Before         │ After         │",
                        "╞════════════════╪═══════════════╡",
                        "│ ─ java         │ Title         │",
                        "│ if (a < b) {   │ One paragraph │",
                        "│     *p | `q` ; │ on two lines  │",
                        "│                │ • first       │",
                        "│ }              │   ◦ inner     │",
                        "│                │ 1. ordered    │",
                        "│                │ ▾ More        │",
                        "│                │ a   │ b       │",
                        "│                │ 1 2 │ 3       │",
                        "└────────────────┴───────────────┘"),
                texts("""
                        <table>
                        <tr><th>Before</th><th>After</th></tr>
                        <tr><td>

                        ```java
                        if (a < b) {
                            *p | `q` ;

                        }
                        ```

                        </td><td>

                        ### Title
                        <p>One paragraph<br>on two lines</p>
                        <ul><li>first<ul><li>inner</li></ul></li></ul>

                        1. ordered
                        <details><summary>More</summary>

                        | a | b |
                        |---|---|
                        | 1 2 | 3 |

                        </details>
                        </td></tr>
                        </table>
                        """));
    }

    @Test
    void codeInAGridTooNarrowKeepsItsLines() {
        String code = "<pre>int firstNumber = 1;\n  int second = 2;</pre>";

        assertEquals(
                List.of("int firstNumber = 1;", "    int second = 2;", "other"),
                texts(CommentText.layout("<table><tr><td>" + code + "</td><td>other</td></tr></table>", 21)));
    }

    @Test
    void aTableOfOneCellKeepsItsBoxWhateverItHolds() {
        assertEquals(
                List.of(
                        "┌──────────────────┐",
                        "│ Warning          │",
                        "│ aaaaaaaaaaaaaaaa │",
                        "│ aaaa             │",
                        "└──────────────────┘"),
                texts(CommentText.layout(
                        "<table><tr><td>\n<b>Warning</b>\n\n" + "a".repeat(20) + "\n</td></tr></table>", 20)));
    }

    @Test
    void aTableInACellReadsAsLinesOfThatCell() {
        assertEquals(
                List.of(
                        "┌───────┬──────┐",
                        "│ in    │ side │",
                        "│ a │ b │      │",
                        "│ c │ d │      │",
                        "└───────┴──────┘"),
                texts("""
                        <table><tr><td>in
                          <table>
                            <tr><td>a</td><td>b</td></tr>
                            <tr>
                              <td>c</td>
                              <td>d</td>
                            </tr>
                          </table>
                        </td><td>side</td></tr></table>
                        """));
    }

    @Test
    void aMarkdownTableKeepsTheHtmlBlocksOfItsCells() {
        assertEquals(
                List.of(
                        "┌──────┬─────────┐",
                        "│ Name │ Notes   │",
                        "╞══════╪═════════╡",
                        "│ one  │ • a     │",
                        "│      │ • b | c │",
                        "├──────┼─────────┤",
                        "│ two  │ x = 1   │",
                        "│      │ y = 2   │",
                        "└──────┴─────────┘"),
                texts("""
                        | Name | Notes |
                        | --- | --- |
                        | one | <ul><li>a</li><li>b \\| c</li></ul> |
                        | two | <pre>x = 1<br>y = 2</pre>   |
                        """).stream().map(text -> text).toList());
    }

    @Test
    void aCentredTableItsCaptionAndTheTextAroundItKeepTheirPlace() {
        assertEquals(
                List.of("before", "", "Caption", "", "       ┌───┐", "       │ x │", "       └───┘", "", "after | all"),
                texts(CommentText.layout(
                        "before <table align=\"center\"><caption>Caption</caption><tr><td>x</td></tr></table> after | all",
                        20)));
        assertEquals(
                texts("- item\n\nend"), texts("<ul><li>item</li></ul>end"), "the list the next assertion builds on");
        assertEquals(
                List.of("•", "┌───┐", "│ x │", "└───┘", "", "┌───┐", "│ y │", "└───┘"),
                texts("<ul><li><table><tr><td>x</td></tr></table><table><tr><td>y</td></tr></table></li></ul>").stream()
                        .map(String::strip)
                        .toList());
    }

    @Test
    void whatIsNoTableStaysAsTyped() {
        for (String text : List.of(
                "Use a <table> here, and `<table><tr><td>x</td></tr></table>` there",
                "> <table><tr><td>x</td></tr></table>",
                "<table><tr><td>never closed")) {
            assertEquals(List.of(text.replace("`", "").replaceFirst("^> ", "│ ")), texts(text));
        }
        String fenced = "```html\n<table><tr><td>x</td></tr></table>\n```";
        assertEquals(List.of("  ─ html", "  <table><tr><td>x</td></tr></table>"), texts(fenced));
        assertEquals(
                List.of("Use a <table> here.", "", "┌───┐", "│ x │", "└───┘"),
                texts("Use a <table> here.\n\n<table><tr><td>x</td></tr></table>"));
        assertEquals(List.of("(no text)"), texts("<table><tr><td></td></tr></table>"));
    }

    @Test
    void hostileTablesStayFastAndInTheRoom() {
        for (String body : List.of(
                "<table>".repeat(50_000),
                "<table><tr><td>".repeat(20_000),
                "<table><tr><td>".repeat(20_000) + "x" + "</td></tr></table>".repeat(20_000),
                "<table>" + "<tr><td colspan=\"9999\" rowspan=\"9999\">x</td></tr>".repeat(500) + "</table>",
                "<table><tr><td>" + "<a><br>".repeat(20_000) + "</td></tr></table>",
                "<table><tr><td>" + "<a href=\"x\"><img src=\"y\">".repeat(10_000) + "</td></tr></table>",
                "<td\n".repeat(50_000))) {
            List<Row> rows = assertTimeoutPreemptively(Duration.ofSeconds(10), () -> CommentText.layout(body, 80));
            assertTrue(rows.stream().allMatch(row -> CharWidth.of(row.text()) <= 80));
        }
    }
}
