package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.tui.CommentText.Alert;
import io.github.jonesbusy.ghluna.tui.CommentText.Kind;
import io.github.jonesbusy.ghluna.tui.CommentText.Links;
import io.github.jonesbusy.ghluna.tui.CommentText.Row;
import io.github.jonesbusy.ghluna.tui.CommentText.Run;
import io.github.jonesbusy.ghluna.tui.CommentText.Tone;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CommentTextTest {
    @Test
    void profileLinks() {
        var links = CommentText.links(CommentText.layout(
                "(@Alice), @bob. @org/team @types/node me@example.com owner@1a2b3c4 `@Override` [@x](https://github.com/pricing)",
                9,
                CommentText.Links.in("a/b")));
        Assertions.assertEquals(
                List.of("Alice", "bob"),
                links.stream()
                        .filter(CommentText.Link::mention)
                        .map(CommentText.Link::login)
                        .toList());
        Assertions.assertTrue(CommentText.links(CommentText.layout("@bot", 20, CommentText.Links.ofAgent("a/b")))
                .isEmpty());
    }

    @Test
    void mentionsAreTheIssuesAndPullRequestsATextNamesOnceEachOutsideCode() {
        String body = """
                Follows #12 and tamboui/tamboui#659, see GH-12 again.
                Also https://github.com/octocat/other/pull/3 and [the plan](https://github.com/octocat/gh-luna/issues/5).
                Not `#99`, not the commit octocat@abc1234, not [#77](https://example.com).

                ```
                #98
                ```
                """;

        assertEquals(
                List.of(
                        new CommentText.Numbered("octocat/gh-luna", 12),
                        new CommentText.Numbered("tamboui/tamboui", 659),
                        new CommentText.Numbered("octocat/other", 3),
                        new CommentText.Numbered("octocat/gh-luna", 5)),
                CommentText.mentions(body, "octocat/gh-luna"));
    }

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
                        new Row("  ─ java", Kind.CODE_LABEL),
                        new Row(
                                "  int x = 1;",
                                Kind.CODE,
                                Optional.empty(),
                                rows.getLast().runs())),
                rows);
    }

    @Test
    void codeInAKnownLanguageCarriesItsTokens() {
        Row row = CommentText.layout("```java\nint x = \"a\";\n```", 40).getLast();

        assertEquals("  int x = \"a\";", row.text());
        assertEquals(new Run(2, Tone.PLAIN), row.runs().getFirst());
        assertTrue(row.runs().contains(new Run(3, Tone.STRING)), row.runs().toString());
        assertEquals(
                row.text().length(), row.runs().stream().mapToInt(Run::length).sum());
    }

    @Test
    void codeInAnUnknownLanguageOrNoneIsPlain() {
        assertEquals(
                List.of(),
                CommentText.layout("```klingon\nqapla\n```", 40).getLast().runs());
        assertEquals(
                List.of(), CommentText.layout("```\nint x;\n```", 40).getFirst().runs());
    }

    @Test
    void aFenceNamesItsLanguageByExtensionOrAlias() {
        assertEquals(Optional.of("bash"), CodeView.fenceLanguage("sh"));
        assertEquals(Optional.of("bash"), CodeView.fenceLanguage("console"));
        assertEquals(Optional.of("yaml"), CodeView.fenceLanguage("yml title=\"a.yml\""));
        assertEquals(Optional.of("python"), CodeView.fenceLanguage("{.python}"));
        assertEquals(Optional.empty(), CodeView.fenceLanguage(""));
    }

    @Test
    void aDiffBlockTonesEachLineByItsMark() {
        List<Row> rows = CommentText.layout("```diff\n--- a/x\n+++ b/x\n@@ -1 +1 @@\n-old\n+new\n same\n```", 40);

        assertEquals(
                List.of(Tone.META, Tone.META, Tone.HUNK, Tone.REMOVED, Tone.ADDED, Tone.PLAIN),
                rows.stream().skip(1).map(row -> row.runs().getLast().tone()).toList());
    }

    @Test
    void aSplitCodeLineKeepsItsTonesOnEveryRow() {
        List<Row> rows = CommentText.layout("```diff\n+" + "x".repeat(20) + "\n```", 10).stream()
                .filter(row -> row.kind() == Kind.CODE)
                .toList();

        assertEquals(3, rows.size());
        assertTrue(rows.stream().allMatch(row -> row.runs().getLast().tone() == Tone.ADDED), rows.toString());
        rows.forEach(row -> assertEquals(
                row.text().length(), row.runs().stream().mapToInt(Run::length).sum()));
    }

    @Test
    void aFenceClosesOnlyOnItsOwnMark() {
        assertEquals(
                List.of("  ```", "  inside", "after"), texts(CommentText.layout("~~~~\n```\ninside\n~~~~\nafter", 40)));
    }

    @Test
    void anUnclosedFenceRunsToTheEnd() {
        assertEquals(List.of("  one", "  two"), texts(CommentText.layout("```\none\ntwo", 40)));
    }

    @Test
    void nestedBulletsChangeTheirMarkByDepth() {
        assertEquals(
                List.of("• one", "  ◦ two", "    ▪ three", "      ▪ four"),
                texts(CommentText.layout("- one\n  - two\n    - three\n      - four", 40)));
    }

    @Test
    void aTaskListCanBeNumbered() {
        assertEquals(
                List.of("1. ☐ todo", "2. ☑ done", "• ☑ also done"),
                texts(CommentText.layout("1. [ ] todo\n2. [x] done\n- [X] also done", 40)));
    }

    @Test
    void aTaskWrapsUnderItsBullet() {
        assertEquals(List.of("• ☐ one two", "  three"), texts(CommentText.layout("- [ ] one two three", 12)));
    }

    @Test
    void aLineIndentedUnderAnItemStaysInIt() {
        assertEquals(
                List.of("• item", "  more text", "", "  a second paragraph", "", "after"),
                texts(CommentText.layout("- item\nmore text\n\n  a second paragraph\n\nafter", 40)));
    }

    @Test
    void codeInsideAnItemLosesTheFenceIndent() {
        assertEquals(
                List.of("1. step", "  ─ sh", "  run it"),
                texts(CommentText.layout("1. step\n   ```sh\n   run it\n   ```", 40)));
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
            String marker = "> [!" + alert.name().toLowerCase(Locale.ROOT) + "]\n> text";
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

    private static final CommentText.Links LINKS = CommentText.Links.of("octocat/hello", "HEAD", "docs/guide.md");

    private static List<Run> marks(Row row) {
        return row.runs().stream().filter(run -> run.tone() != Tone.PLAIN).toList();
    }

    @Test
    void aLinkToGitHubReadsAsItsTextAndKeepsItsTarget() {
        Row row = CommentText.layout("See [the issue](https://github.com/o/r/issues/1) now.", 40)
                .getFirst();

        assertEquals("See the issue now.", row.text());
        assertEquals(List.of(new Run(9, Tone.LINK, "https://github.com/o/r/issues/1")), marks(row));
        assertEquals(
                row.text().length(), row.runs().stream().mapToInt(Run::length).sum());
    }

    @Test
    void aLinkElsewhereKeepsItsAddressAndOpensNothing() {
        Row row = CommentText.layout("See [docs](https://x.y) and https://x.y/z.", 60)
                .getFirst();

        assertEquals("See docs (https://x.y) and https://x.y/z.", row.text());
        assertEquals(List.of(), row.runs());
    }

    @Test
    void aBareOrAngledGitHubAddressKeepsItsTarget() {
        Row row = CommentText.layout("Read https://github.com/o/r. Or <https://github.com/o/s>", 60)
                .getFirst();

        assertEquals("Read https://github.com/o/r. Or https://github.com/o/s", row.text());
        assertEquals(
                List.of(
                        new Run(22, Tone.LINK, "https://github.com/o/r"),
                        new Run(22, Tone.LINK, "https://github.com/o/s")),
                marks(row));
    }

    @Test
    void relativeLinksAndAnchorsOpenOnGitHubFromTheFilesFolder() {
        List<Run> runs = marks(CommentText.layout(
                        "[a](#install) [b](setup.md) [c](../LICENSE) [d](/src/App.java) [e](./img/x.png)", 80, LINKS)
                .getFirst());

        assertEquals(
                List.of(
                        "https://github.com/octocat/hello/blob/HEAD/docs/guide.md#install",
                        "https://github.com/octocat/hello/blob/HEAD/docs/setup.md",
                        "https://github.com/octocat/hello/blob/HEAD/LICENSE",
                        "https://github.com/octocat/hello/blob/HEAD/src/App.java",
                        "https://github.com/octocat/hello/blob/HEAD/docs/img/x.png"),
                runs.stream().map(Run::target).toList());
    }

    @Test
    void withNothingToResolveAgainstARelativeLinkKeepsItsAddress() {
        assertEquals(List.of("Setup (setup.md)"), texts(CommentText.layout("[Setup](setup.md)", 40)));
    }

    @Test
    void aLinkKeepsItsMarkOnEveryRowItWrapsOnto() {
        List<Row> rows = CommentText.layout("[one two three four](https://github.com/o/r)", 10);

        assertEquals(List.of("one two", "three four"), texts(rows));
        assertTrue(
                rows.stream()
                        .allMatch(row ->
                                row.runs().size() == 1 && row.runs().getFirst().tone() == Tone.LINK),
                rows.toString());
    }

    private static final CommentText.Links HERE = CommentText.Links.in("octocat/hello");

    private static List<String> targets(String text, CommentText.Links links) {
        return CommentText.layout(text, 200, links).stream()
                .flatMap(row -> marks(row).stream())
                .map(Run::target)
                .toList();
    }

    @Test
    void shortReferencesReadAsLinksToTheirIssueOrCommit() {
        Row row = CommentText.layout("Fixes #12, GH-13 and tamboui/tamboui#659.", 80, HERE)
                .getFirst();

        assertEquals("Fixes #12, GH-13 and tamboui/tamboui#659.", row.text());
        assertEquals(
                List.of(
                        new Run(3, Tone.LINK, "https://github.com/octocat/hello/issues/12"),
                        new Run(5, Tone.LINK, "https://github.com/octocat/hello/issues/13"),
                        new Run(19, Tone.LINK, "https://github.com/tamboui/tamboui/issues/659")),
                marks(row));
        assertEquals(
                List.of(
                        "https://github.com/tamboui/tamboui/commit/a1b2c3d",
                        "https://github.com/jonesbusy/hello/commit/0123456789abcdef"),
                targets("See tamboui/tamboui@a1b2c3d and jonesbusy@0123456789abcdef.", HERE));
    }

    /** The line as it reads, laid out in the comments of octocat/hello. */
    private static String shown(String text) {
        return CommentText.layout(text, 200, HERE).getFirst().text();
    }

    @Test
    void aGitHubAddressReadsAsTheShortReferenceGitHubShows() {
        assertEquals(
                "See #12 and #13",
                shown("See https://github.com/octocat/hello/issues/12 and <https://github.com/octocat/hello/pull/13>"));
        assertEquals("quarkusio/quarkus#123", shown("https://github.com/quarkusio/quarkus/pull/123"));
        assertEquals("#4 (comment)", shown("https://github.com/octocat/hello/pull/4#issuecomment-5"));
        assertEquals("o/r#4 (comment)", shown("https://github.com/o/r/pull/4#discussion_r99"));
        assertEquals("o/r#4 (review)", shown("https://github.com/o/r/pull/4#pullrequestreview-7"));
        assertEquals("#4 (files)", shown("https://github.com/octocat/hello/pull/4/files"));
        assertEquals("o/r@abc1234", shown("https://github.com/o/r/pull/4/commits/abc1234def5678"));
        assertEquals("abc1234", shown("https://github.com/octocat/hello/commit/abc1234def5678"));
        assertEquals("abc1234", shown("https://github.com/octocat/hello/commit/abc1234" + "0".repeat(57)), "SHA-256");
        assertEquals("o/r@abc1234.", shown("https://github.com/o/r/commit/abc1234def5678."));
        // Same repository, whatever the case of its name
        assertEquals("#2", shown("https://github.com/Octocat/Hello/issues/2"));
    }

    @Test
    void aShortenedAddressStillOpensTheAddress() {
        Row row = CommentText.layout("Moved to https://github.com/o/r/issues/12#issuecomment-1", 200, HERE)
                .getFirst();
        assertEquals("Moved to o/r#12 (comment)", row.text());
        assertEquals(List.of(new Run(16, Tone.LINK, "https://github.com/o/r/issues/12#issuecomment-1")), marks(row));
        // A comment of a conversation still names its item
        assertEquals(
                Optional.of(new CommentText.Numbered("o/r", 12)),
                CommentText.numbered("https://github.com/o/r/issues/12#issuecomment-1"));
        assertEquals(
                Optional.of(new CommentText.Numbered("o/r", 12)),
                CommentText.numbered("https://github.com/o/r/pull/12?w=1"));
    }

    @Test
    void anyOtherAddressALinkWithTextAndAnAddressInCodeReadAsWritten() {
        assertEquals("https://github.com/o/r/blob/main/README.md", shown("https://github.com/o/r/blob/main/README.md"));
        assertEquals("https://github.com/o/r/issues", shown("https://github.com/o/r/issues"));
        assertEquals("https://example.org/o/r/issues/1", shown("https://example.org/o/r/issues/1"));
        assertEquals("the fix", shown("[the fix](https://github.com/o/r/pull/1)"));
        assertEquals("https://github.com/o/r/pull/1", shown("`https://github.com/o/r/pull/1`"));
    }

    @Test
    void aReferenceToItsOwnRepositoryLinksOnlyWhenTheRepositoryIsKnown() {
        assertEquals(
                List.of("https://github.com/o/r/issues/2"), targets("#1 and o/r#2 and GH-3 and o@abcdef0", Links.NONE));
    }

    @Test
    void noReferenceInCodeAnAddressALinkOrAWord() {
        // The address is its own link, and no reference
        assertEquals(
                List.of("https://github.com/o/r/pull/4#issuecomment-5"),
                targets(
                        "`#12` and ``see o/r#3`` and https://github.com/o/r/pull/4#issuecomment-5 and"
                                + " C#7 issue#8 a/b/c#9 &#10; #0 #12abc mail@deadbeef1.com",
                        HERE));
        assertEquals(
                List.of("https://github.com/o/r/pull/1"), targets("[fixes #12](https://github.com/o/r/pull/1)", HERE));
        assertEquals(List.of(), targets("```\n#12\n```", HERE));
        assertEquals(List.of("https://github.com/octocat/hello/issues/5"), targets("an ` alone, then #5", HERE));
    }

    @Test
    void aReferenceOrAnIssueAddressNamesItsRepositoryAndNumber() {
        assertEquals(
                Optional.of(new CommentText.Numbered("o/r", 12)),
                CommentText.numbered("https://github.com/o/r/issues/12"));
        assertEquals(
                Optional.of(new CommentText.Numbered("o/r.js", 4)),
                CommentText.numbered("https://github.com/o/r.js/pull/4"));
        assertEquals(Optional.empty(), CommentText.numbered("https://github.com/o/r/pull/4/files"));
        assertEquals(Optional.empty(), CommentText.numbered("https://github.com/o/r/commit/abcdef0"));
    }

    @Test
    void theLinksOfATextAreFoundOnceInReadingOrder() {
        List<Row> rows = CommentText.layout("#1 [one two three four](https://github.com/o/r) #1 #2", 10, HERE);

        List<CommentText.Link> links = CommentText.links(rows);

        assertEquals(
                List.of(
                        "https://github.com/octocat/hello/issues/1",
                        "https://github.com/o/r",
                        "https://github.com/octocat/hello/issues/1",
                        "https://github.com/octocat/hello/issues/2"),
                links.stream().map(CommentText.Link::target).toList());
        // The link that wraps is one link over two rows
        assertEquals(2, links.get(1).places().size());
        assertEquals(1, links.get(3).places().size());
    }

    @Test
    void badgesOnTheirOwnLinesReadAsOneRowOfChips() {
        List<Row> rows = CommentText.layout(
                "[![Build](https://github.com/o/r/actions/workflows/ci.yml/badge.svg)](https://github.com/o/r/actions)\n"
                        + "![License](https://img.shields.io/badge/license-MIT-blue)\n"
                        + "[![Chat](https://img.shields.io/badge/zulip-join__chat-brightgreen.svg)](https://z.example)\n"
                        + "[![Discord](https://img.shields.io/badge/Discord-%235865F2.svg)](https://d.example)\n\nText.",
                80);

        assertEquals(
                List.of(" Build   license  MIT   zulip  join_chat   Discord ", "", "Text."),
                texts(rows).stream().map(text -> text.replace('\u00A0', ' ')).toList());
        List<Run> chips = marks(rows.getFirst());
        assertEquals(
                List.of(Tone.BADGE, Tone.BADGE, Tone.BADGE_VALUE, Tone.BADGE, Tone.BADGE_VALUE, Tone.BADGE),
                chips.stream().map(Run::tone).toList());
        assertEquals("https://github.com/o/r/actions", chips.getFirst().target());
        assertEquals("", chips.get(3).target(), "a badge linking elsewhere opens nothing");
    }

    @Test
    void anActionsBadgeSaysWhatItsWorkflowDid() {
        String image = "https://github.com/o/r/actions/workflows/ci.yml/badge.svg";
        Row row = CommentText.layout("![CI](" + image + ")", 40, LINKS.withBadges(Map.of(image, "failing")))
                .getFirst();

        assertEquals(" CI  ✗ failing ", row.text().replace('\u00A0', ' '));
        assertEquals(Tone.BADGE_FAILING, marks(row).getLast().tone());
    }

    @Test
    void aChipIsNeverSplitByAWrap() {
        List<Row> rows = CommentText.layout(
                "![a](https://img.shields.io/badge/first-one-blue) ![b](https://img.shields.io/badge/second-two-red)",
                20);

        assertEquals(
                List.of(" first  one ", " second  two "),
                texts(rows).stream().map(text -> text.replace('\u00A0', ' ')).toList());
    }

    @Test
    void anHtmlBadgeReadsAsAMarkdownOne() {
        Row row = CommentText.layout(
                        "<a href=\"https://github.com/o/r\"><img src=\"https://img.shields.io/pypi/v/uv.svg\" alt=\"PyPI\" /></a>",
                        40)
                .getFirst();

        assertEquals(" PyPI ", row.text().replace('\u00A0', ' '));
        assertEquals(List.of(new Run(6, Tone.BADGE, "https://github.com/o/r")), marks(row));
    }

    @Test
    void anImageReadsAsItsAltTextOpeningItOrTheLinkAroundIt() {
        assertEquals(
                List.of("Logo (https://x.y/logo.png) Site (https://x.y)"),
                texts(CommentText.layout("![Logo](https://x.y/logo.png) [![Site](logo.png)](https://x.y)", 80)));
        Row row = CommentText.layout("![Shot](img/shot.png)", 40, LINKS).getFirst();
        assertEquals("Shot", row.text());
        assertEquals(
                "https://github.com/octocat/hello/blob/HEAD/docs/img/shot.png",
                row.runs().getFirst().target());
    }

    @Test
    void aShieldsBadgeSpellsItsLabelAndMessage() {
        assertEquals(
                List.of("license", "AGPL-3.0-only"),
                List.of(CommentText.spelled("https://img.shields.io/badge/license-%20%09AGPL--3.0--only-blue.svg")
                        .orElseThrow()));
        assertEquals(
                List.of("", "Discord"),
                List.of(CommentText.spelled("https://img.shields.io/badge/Discord-%235865F2.svg?logo=discord")
                        .orElseThrow()));
        assertEquals(Optional.empty(), CommentText.spelled("https://img.shields.io/github/license/o/r"));
    }

    @Test
    void theActionsBadgesOfATextAreFoundOutsideItsCode() {
        String body = "![a](https://github.com/o/r/actions/workflows/a.yml/badge.svg)\n"
                + "```\n![b](https://github.com/o/r/actions/workflows/b.yml/badge.svg)\n```\n"
                + "<img src=\"https://github.com/o/r/workflows/Tests/badge.svg\">\n"
                + "![a again](https://github.com/o/r/actions/workflows/a.yml/badge.svg)\n"
                + "![shields](https://img.shields.io/badge/a-b-c)";

        assertEquals(
                List.of(
                        "https://github.com/o/r/actions/workflows/a.yml/badge.svg",
                        "https://github.com/o/r/workflows/Tests/badge.svg"),
                CommentText.workflowBadges(body));
    }

    @Test
    void aDetailsBlockReadsOpenWithItsSummaryAboveItsTextAndNoTags() {
        List<Row> rows = CommentText.layout("""
                <details>
                <summary>Logs of the **failed** run</summary>

                Step 3 failed.

                </details>

                After.""", 40);

        assertEquals(List.of("▾ Logs of the failed run", "  Step 3 failed.", "", "After."), texts(rows));
        assertEquals(Kind.SUMMARY, rows.getFirst().kind());
        assertEquals(2, rows.get(1).margin());
        assertEquals(0, rows.getLast().margin());
    }

    @Test
    void aRenovateDashboardReadsAsATreeOfItsDetailsAndQuotes() {
        String body = """
                ## Detected Dependencies

                <details><summary>maven (1)</summary>
                <blockquote>

                <details><summary>pom.xml (2)</summary>

                 - `io.quarkus.platform:quarkus-bom 4.0.2`
                 - `dev.tamboui:tamboui-bom 0.7.0`

                </details>

                </blockquote>
                </details>

                <details><summary>npm (1)</summary>
                </details>
                """;

        assertEquals(
                List.of(
                        "Detected Dependencies",
                        "",
                        "▾ maven (1)",
                        "  │ ▾ pom.xml (2)",
                        "  │   • io.quarkus.platform:quarkus-bom 4.0.2",
                        "  │   • dev.tamboui:tamboui-bom 0.7.0",
                        "  │",
                        "▾ npm (1)"),
                texts(CommentText.layout(body, 60)));
    }

    @Test
    void aDetailsBlockWithoutASummaryIsNamedAsOnGitHub() {
        assertEquals(
                List.of("▾ Details", "  hidden text"),
                texts(CommentText.layout("<details open>\nhidden text\n</details>", 40)));
    }

    @Test
    void aSummaryOverSeveralLinesReadsAsOne() {
        assertEquals(
                List.of("▾ Build output for main", "  ok"),
                texts(CommentText.layout(
                        "<details>\n<summary>\n<b>Build output</b>\nfor main\n</summary>\nok\n</details>", 40)));
    }

    @Test
    void tagsInsideCodeAreKept() {
        assertEquals(
                List.of("  ─ html", "  <details><summary>x</summary>", "  a<br>b"),
                texts(CommentText.layout("```html\n<details><summary>x</summary>\na<br>b\n```", 40)));
    }

    @Test
    void aLineBreakStartsANewRowThatStaysUnderItsItem() {
        assertEquals(
                List.of("Read the docs.", "Then ask.", "• first", "  second"),
                texts(CommentText.layout("Read the docs.<br>Then ask.\n- first<br/>second", 40)));
    }

    @Test
    void aLinkInsideDetailsKeepsItsRunAfterTheMargin() {
        Row row = CommentText.layout(
                        "<details><summary>s</summary>\n\n[the pull](https://github.com/o/r/pull/1)\n</details>", 40)
                .get(1);

        assertEquals("  the pull", row.text());
        assertEquals(2, row.margin());
        assertEquals(List.of(new Run(8, Tone.LINK, "https://github.com/o/r/pull/1")), row.runs());
    }

    @Test
    void deepDetailsNeverPushTheTextPastTheWidth() {
        String body = "<details><summary>level</summary>\n".repeat(30) + "word ".repeat(40) + "\n</details>".repeat(30);
        List<Row> rows = CommentText.layout(body, 30);

        assertTrue(
                rows.stream().allMatch(row -> CharWidth.of(row.text()) <= 30),
                texts(rows).toString());
        assertEquals(
                40,
                rows.stream()
                        .mapToLong(row -> row.text().split("word", -1).length - 1)
                        .sum());
    }

    @Test
    void aVeryLongLineIsSplitWithoutMeasuringItsEndForEachRow() {
        String line = "x".repeat(2_000_000);
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            assertEquals(20_000, CommentText.split(line, 100).size());
            assertEquals(20_000, CommentText.wrap(line, "", "", 100).size());
        });
        assertEquals(List.of("日本", "語"), CommentText.split("日本語", 5));
    }

    /** The struck characters of a text laid out on wide rows, each run of them apart. */
    private static List<String> struck(String body) {
        return struck(CommentText.layout(body, 80));
    }

    private static List<String> struck(List<Row> rows) {
        List<String> struck = new ArrayList<>();
        for (Row row : rows) {
            int at = row.margin();
            for (Run run : row.runs()) {
                if (run.struck()) {
                    struck.add(row.text().substring(at, at + run.length()));
                }
                at += run.length();
            }
        }
        return struck;
    }

    @Test
    void deletedTextLosesItsMarksAndReadsAsStruck() {
        assertEquals(List.of("Was old, now new"), texts(CommentText.layout("Was ~~old~~, now <del>new</del>", 80)));
        assertEquals(List.of("old", "new"), struck("Was ~~old~~, now <del>new</del>"));
        assertEquals(List.of("a", "b", "c"), struck("~a~ <s>b</s> and <strike>c</strike>"));
        assertEquals(List.of("bold", "bold"), struck("**~~bold~~** ~~**bold**~~"));
        assertEquals(List.of("in code"), struck("~~in `code`~~"));
        assertEquals(List.of("a b c"), struck("<del>a ~~b~~ c</del>"));
    }

    @Test
    void deletedTextIsStruckInEveryKindOfRow() {
        assertEquals(List.of("one"), struck("# ~~one~~ title"));
        assertEquals(List.of("one"), struck("- [x] ~~one~~ item"));
        assertEquals(List.of("one"), struck("> ~~one~~ quote"));
        assertEquals(List.of("one"), struck("> [!NOTE]\n> ~~one~~ alert"));
        assertEquals(List.of("one"), struck("<details><summary><s>one</s> summary</summary>\ntext\n</details>"));
        assertEquals(List.of("one", "two"), struck("| h | i |\n|---|---|\n| ~~one~~ | x <del>two</del> |"));
        assertEquals(List.of("one"), struck("<table><tr><td>x</td><td><del>one</del></td></tr></table>"));
    }

    @Test
    void deletedTextStaysStruckOnTheRowsItWrapsOnto() {
        List<Row> rows = CommentText.layout("- x ~~one two three four~~ y", 12);

        assertEquals(List.of("• x one two", "  three four", "  y"), texts(rows));
        assertEquals(List.of("one two", "three four"), struck(rows));
    }

    @Test
    void aTildeThatDeletesNothingStaysAsTyped() {
        for (String text :
                List.of("from ~5 to ~10", "in ~/a and ~/b", "a ~~ b ~~ c", "~~open", "~~~a~~~b", "~~a~ b", "close~~")) {
            assertEquals(
                    List.of(text),
                    texts(CommentText.layout("x " + text, 80)).stream()
                            .map(row -> row.substring(2))
                            .toList());
            assertEquals(List.of(), struck("x " + text), text);
        }
        assertEquals("keep ~~this~~", CommentText.inline("keep `~~this~~`"));
        assertEquals(List.of(), struck("`~~code~~` and &#126;&#126;typed&#126;&#126;"));
        assertEquals("a b", CommentText.inline("<del>a b"));
        assertEquals("a b", CommentText.inline("a b</del>"));
    }

    @Test
    void anAddressKeepsItsTildesAndALinkInDeletedTextStillOpens() {
        assertEquals(List.of("https://github.com/o/r/a~b~c"), targets("[x](https://github.com/o/r/a~b~c)", Links.NONE));
        assertEquals(List.of("https://github.com/o/r/~~b~~c"), targets("https://github.com/o/r/~~b~~c", Links.NONE));

        String body = "~~see #12, https://github.com/pricing~~ and [~~old~~ page](https://github.com/about)";
        List<Row> rows = CommentText.layout(body, 80, HERE);
        assertEquals(
                "see #12, https://github.com/pricing and old page",
                rows.getFirst().text());
        assertEquals(
                List.of(
                        "https://github.com/octocat/hello/issues/12",
                        "https://github.com/pricing",
                        "https://github.com/about"),
                CommentText.links(rows).stream().map(CommentText.Link::target).toList());
        assertEquals(List.of("see ", "#12", ", ", "https://github.com/pricing", "old"), struck(rows));
    }

    @Test
    void aLineFullOfTildesIsLaidOutInTime() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> CommentText.layout("~a ~~b ](".repeat(20_000), 80));
    }

    @Test
    void aFenceShowsItsLanguageAboveItsCode() {
        List<Row> rows = CommentText.layout("```Java title=\"A.java\"\nint x;\n```", 40);

        assertEquals(List.of("  ─ Java", "  int x;"), texts(rows));
        assertEquals(
                List.of(Kind.CODE_LABEL, Kind.CODE),
                rows.stream().map(Row::kind).toList());
        assertEquals(
                "  ─ python",
                CommentText.layout("~~~{.python}\nx\n~~~", 40).getFirst().text());
        assertEquals(
                List.of("┃ Tip", "┃   ─ sh", "┃   ls"),
                texts(CommentText.layout("> [!TIP]\n> ```sh\n> ls\n> ```", 40)));
        assertEquals(List.of("(no text)"), texts(CommentText.layout("```java\n```", 40)));
        assertEquals(List.of("  x"), texts(CommentText.layout("```\nx\n```", 40)));
    }
}
