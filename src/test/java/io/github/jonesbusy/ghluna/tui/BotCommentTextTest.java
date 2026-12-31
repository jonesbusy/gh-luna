package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What bots write in descriptions and comments: Updatecli's report, Codecov's coverage. */
class BotCommentTextTest {

    /** The description of a pull request Updatecli opens, its changelog and its footer shortened. */
    private static final String UPDATECLI = """
            <Actions>
                <action id="c8e1c8877cac171a44d484c2740cc1232ce3c8876860306b19e484f1c34d89ad">
                    <h3>Update the tool</h3>
                    <details id="b5ee3ba68ccb486a6a47a1732c116662c9ec4d4a75cc4c79058633cf91e855b3">
                        <summary>Update tool in urls.properties</summary>
                        <p>1 file(s) updated with &#34;tool=1.2&#34;:&#xA;&#xA;* core/urls.properties&#xA;</p>
                        <details>
                            <summary>v1.2</summary>
                            <pre>## Fixed&#xD;&#xA;&#xD;&#xA;- a `null`&#xA;&#x9;more</pre>
                        </details>
                    </details>
                    <a href="https://github.com/o/r/actions/runs/1">GitHub Action workflow link</a>
                </action>
            </Actions>

            ---

            <table>
              <tr>
                <td width="77">
                  <img src="https://www.updatecli.io/images/updatecli.png" alt="Updatecli logo" width="50" height="50" />
                </td>
                <td>
                  <p>
                    Created automatically by <a href="https://www.updatecli.io/">Updatecli</a>
                  </p>
                  <details><summary>Options:</summary>
                    <br />
                    <ul>
                      <li>If you close this pull request, Updatecli will reopen it.</li>
                    </ul>
                    <p>
                      Feel free to report any issues.<br />
                      Or star us!
                    </p>
                  </details>
                </td>
              </tr>
            </table>
            """;

    private static final String QUERY = "?dropdown=coverage&src=pr&utm_medium=referral&utm_source=github";

    private static List<String> texts(String body, int width) {
        return CommentText.layout(body, width, Links.in("o/r")).stream()
                .map(Row::text)
                .toList();
    }

    private static String line(String body) {
        List<String> rows = texts(body, 200);
        assertEquals(1, rows.size(), rows::toString);
        return rows.getFirst();
    }

    @Test
    void anUpdatecliDescriptionReadsWithoutItsTagsItsLinesApartAndItsFooterAsBlocks() {
        assertEquals(
                List.of(
                        "Update the tool",
                        "▾ Update tool in urls.properties",
                        "  1 file(s) updated with \"tool=1.2\":",
                        "",
                        "  • core/urls.properties",
                        "",
                        "  ▾ v1.2",
                        "      ## Fixed",
                        "     ",
                        "      - a `null`",
                        "          more",
                        "GitHub Action workflow link",
                        "",
                        "─".repeat(40),
                        "",
                        "Updatecli logo (https://www.updatecli.io/images/updatecli.png)",
                        "",
                        "Created automatically by Updatecli (https://www.updatecli.io/)",
                        "",
                        "▾ Options:",
                        "  • If you close this pull request, Updatecli will reopen it.",
                        "",
                        "  Feel free to report any issues.",
                        "  Or star us!"),
                texts(UPDATECLI, 64));
    }

    @Test
    void anActionOnOneLineReadsWithoutItsTagsAndOneInCodeStaysAsTyped() {
        assertEquals(
                List.of("Bump", "done"), texts("<Actions><action id=\"1\"><h3>Bump</h3>done</action></Actions>", 40));
        assertEquals("use <action> here", line("use `<action>` here"));
        assertEquals("<actionable>", line("<actionable>"));
    }

    @Test
    void anXmlLineBreakInCodeOrInATableStaysOnItsLine() {
        assertEquals("write &#xA; here", line("write `&#xA;` here"));
        List<Row> rows = CommentText.layout("| a |\n| - |\n| b&#xA;c |", 40);
        assertTrue(rows.stream().anyMatch(row -> row.text().contains("b c")), rows::toString);
    }

    @Test
    void aTableOfOneRowWithoutDetailsStaysAGrid() {
        List<Row> rows = CommentText.layout("<table><tr><td>a</td><td>b</td></tr></table>", 40);
        assertTrue(rows.stream().allMatch(row -> row.kind() == Kind.TABLE), rows::toString);
    }

    @Test
    void aCodecovCommentReadsItsEmojiAndNoTrackingQuery() {
        assertEquals(
                List.of(
                        "Codecov (https://app.codecov.io/gh/o/r/pull/1) Report",
                        "✅ All lines are covered.",
                        "❌ Patch coverage is 10%.",
                        "",
                        "☔ View full report (https://app.codecov.io/gh/o/r/pull/1).",
                        "📢 Feedback? Share it (https://about.codecov.io/feedback/)."),
                texts(
                        "## [Codecov](https://app.codecov.io/gh/o/r/pull/1" + QUERY + ") Report\n"
                                + ":white_check_mark: All lines are covered.\n:x: Patch coverage is 10%.\n\n"
                                + "[:umbrella: View full report](https://app.codecov.io/gh/o/r/pull/1" + QUERY + ").\n"
                                + ":loudspeaker: Feedback? [Share it](https://about.codecov.io/feedback/?utm_medium=a&utm_term=b).",
                        100));
    }

    @Test
    void anAddressLosesItsTrackingParametersOnly() {
        assertEquals(
                "https://a.io/x?page=2#top",
                CommentText.untracked("https://a.io/x?utm_source=g&page=2&utm_term=t#top"));
        assertEquals("https://a.io/x?page=2&b", CommentText.untracked("https://a.io/x?page=2&b"));
        assertEquals("https://a.io/x", CommentText.untracked("https://a.io/x"));
    }
}
