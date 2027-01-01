package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Modifier;
import dev.tamboui.style.Style;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** {@code /} in a text: what it finds, how n and N go over it, and how Esc gives the keys back. */
class TextSearchTest {

    private static final KeyMap.Hint FIND = new KeyMap.Hint("/", "find");

    @Test
    void aLongSourceLineShiftsToTheMatch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.onFiles(model.state().open().requestId(), List.of("App.java"));
        model.update(Command.MOVE_DOWN);
        Effect.ReadFile read = assertInstanceOf(Effect.ReadFile.class, model.update(Command.OPEN));
        model.onFile(read.requestId(), "// " + "x".repeat(130) + "needle");
        find(model, "NEEDLE");
        assertTrue(frame(model).contains("needle"), frame(model));
        assertTrue(TextReferenceNavigationTest.file(model).column() > 0);
    }

    @Test
    void aJobLogSearchScrollsBackFromTheError() {
        AppModel model = ActionsTest.onLog();
        find(model, "checkout");
        assertTrue(frame(model).contains("actions/checkout"), frame(model));
        assertTrue(frame(model).contains("1 of 1"), frame(model));
    }

    @Test
    void searchMovesTheDiffCursorAndEscKeepsTheDiffOpen() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        Effect.LoadDiff load = assertInstanceOf(Effect.LoadDiff.class, model.update(Command.VIEW_DIFF));
        String patch = "@@ -1 +1,42 @@\n-Needle\n" + "+other\n".repeat(41) + "+needle";
        model.onDiff(load.requestId(), List.of(new FileDiff("app.txt", "", "modified", 42, 1, Optional.of(patch))));
        assertTrue(hints(model).contains(FIND));
        find(model, "needle");
        assertTrue(frame(model).contains("1 of 2"), frame(model));
        int first = diff(model).cursor();
        model.update(Command.SHOW_INBOX);
        assertTrue(diff(model).cursor() > first);
        assertTrue(frame(model).contains("+needle"));
        model.update(Command.FORK);
        assertEquals(first, diff(model).cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(first, diff(model).cursor());
        assertFalse(search(model).active());
    }

    private static PullPopup.Diff diff(AppModel model) {
        return assertInstanceOf(
                PullPopup.Diff.class, model.state().detailPopup().orElseThrow());
    }

    /** Forty lines, the word on the thirtieth only. */
    private static final String LONG = IntStream.rangeClosed(1, 40)
            .mapToObj(line -> "- Change " + line + (line == 30 ? " about the needle" : ""))
            .collect(Collectors.joining("\n"));

    private static void type(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static void find(AppModel model, String text) {
        type(model, text);
        model.update(Command.OPEN);
    }

    private static TextSearch search(AppModel model) {
        return model.state().open().work().textSearch();
    }

    private static String frame(AppModel model) {
        return ScreensGoldenTest.frame(model, 80, 24);
    }

    private static List<KeyMap.Hint> hints(AppModel model) {
        return AppView.hintsFor(model.state());
    }

    private static Comment comment(String author, String body, int hour) {
        return new Comment(
                author,
                Instant.parse("2026-12-02T10:00:00Z").plusSeconds(hour * 3600L),
                body,
                false,
                hour,
                "IC_" + hour,
                new Comment.Moderation(false, Optional.empty(), false, false));
    }

    /** #7: its description names a token, then the newest comment and the oldest one, but not the one between. */
    private static AppModel issue() {
        return IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.OPEN, "", List.of(), List.of(), "The token is lost."),
                List.of(
                        comment("carol", "Which Token? A token of the host.", 3),
                        comment("bob", "Same here.", 2),
                        comment("alice", LONG + "\n\nThe token again.", 1)));
    }

    private static int cursor(AppModel model) {
        return model.state().open().work().detail().orElseThrow().clampedCursor();
    }

    // Matching

    private static List<CommentText.Row> rows(String text, int width) {
        return CommentText.layout(text, width);
    }

    @Test
    void aKeywordIsFoundWhateverItsCaseAndTakenAsWritten() {
        assertEquals(2, TextSearch.matches(rows("Token and TOKEN", 40), "token").size());
        assertEquals(1, TextSearch.matches(rows("a.b and aXb", 40), "a.b").size(), "no pattern is read in it");
        assertEquals(1, TextSearch.matches(rows("Élan", 40), "élan").size());
        assertEquals(0, TextSearch.matches(rows("anything", 40), "  ").size());
        assertEquals(0, TextSearch.matches(List.of(), "token").size());
    }

    @Test
    void aPhraseIsFoundWhereItsParagraphWraps() {
        for (String text :
                List.of("one two three four five", "> one two three four five", "- one two three four five")) {
            List<CommentText.Row> rows = rows(text, 12);
            assertTrue(rows.size() > 1, text);
            List<TextSearch.Match> matches = TextSearch.matches(rows, "two  three four");
            assertEquals(1, matches.size(), text);
            String found = matches.getFirst().pieces().stream()
                    .map(piece -> rows.get(piece.row()).text().substring(piece.start(), piece.end()))
                    .map(String::strip)
                    .collect(Collectors.joining(" "));
            assertEquals("two three four", found, text);
        }
    }

    @Test
    void aPhraseDoesNotRunFromOneParagraphOrLineOfCodeToTheNext() {
        assertEquals(0, TextSearch.matches(rows("one\n\ntwo", 40), "one two").size());
        assertEquals(
                0, TextSearch.matches(rows("```\none\ntwo\n```", 40), "one two").size());
        assertEquals(
                1, TextSearch.matches(rows("```\none two\n```", 40), "one two").size());
    }

    // A conversation

    @Test
    void inAnIssueTheMatchesMoveTheCursorAndTheEndsMeet() {
        AppModel model = issue();
        assertTrue(hints(model).contains(FIND));
        type(model, "token");
        assertTrue(model.state().filtering(), "the letters are the keyword");
        assertEquals(KeyMap.FIND_HINTS, hints(model));
        assertEquals(0, cursor(model));
        assertTrue(frame(model).contains("/ token▏ 1 of 4"), frame(model));

        model.update(Command.OPEN);
        assertFalse(model.state().filtering());
        assertTrue(model.state().reader().isEmpty(), "Enter ends the typing, it opens nothing");

        model.update(Command.FORK);
        assertEquals(1, cursor(model));
        model.update(Command.FORK);
        assertEquals(1, cursor(model), "the second match of the same comment");
        assertTrue(frame(model).contains("/ token 3 of 4"), frame(model));
        model.update(Command.FORK);
        assertEquals(3, cursor(model), "the comment without a match is passed");
        model.update(Command.FORK);
        assertEquals(0, cursor(model));
        model.update(Command.SHOW_INBOX);
        assertEquals(3, cursor(model));
        assertEquals(Screen.REPOSITORY, model.state().screen(), "N is not the inbox while a search is set");
    }

    @Test
    void aMatchPastTheFirstLinesOfACommentShowsWithTheLinesAroundIt() {
        AppModel model = issue();
        assertFalse(frame(model).contains("needle"));
        find(model, "needle");
        assertEquals(3, cursor(model));
        String frame = frame(model);
        assertTrue(frame.contains("Change 30 about the needle"), frame);
        assertTrue(frame.contains("earlier lines"), frame);
        assertTrue(frame.contains("more lines"), frame);
    }

    @Test
    void escClearsTheSearchThenGoesBackAndGivesTheKeysBack() {
        AppModel model = issue();
        find(model, "token");
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "clear")));
        assertTrue(hints(model).contains(new KeyMap.Hint("n", "next")));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(TextSearch.NONE, search(model));
        assertTrue(model.state().open().work().issue().isPresent());
        model.update(Command.FORK);
        assertTrue(model.state().repoPopup().isPresent(), "n opens the new sub-issue again");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().issue().isEmpty());
    }

    @Test
    void escWhileTypingClearsAndAnEmptyKeywordLeavesNoSearch() {
        AppModel model = issue();
        type(model, "tok");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(TextSearch.NONE, search(model));
        assertTrue(model.state().open().work().issue().isPresent());

        model.update(Command.START_FILTER);
        model.update(Command.OPEN);
        assertEquals(TextSearch.NONE, search(model));
    }

    @Test
    void backspaceAPasteAndAKeywordWithoutAMatch() {
        AppModel model = issue();
        type(model, "tokenx");
        assertTrue(frame(model).contains("no match"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.BACKSPACE));
        assertTrue(frame(model).contains("1 of 4"), frame(model));
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.START_FILTER);
        model.update(new Action.Paste("Same\nhere"));
        assertEquals("Same here", search(model).keyword());
        assertEquals(2, cursor(model));
    }

    @Test
    void theArrowsEndTheTypingAndTheNextMatchIsFromTheCursor() {
        AppModel model = issue();
        type(model, "token");
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertFalse(model.state().filtering());
        assertEquals(2, cursor(model));
        assertTrue(frame(model).contains("/ token 4 matches"), frame(model));
        model.update(Command.FORK);
        assertEquals(3, cursor(model));
        model.update(Command.MOVE_UP);
        model.update(Command.SHOW_INBOX);
        assertEquals(1, cursor(model));
        assertEquals(1, search(model).match(), "the last match before the cursor");
    }

    @Test
    void aCommentThatArrivesLeavesTheMatchWhereItIs() {
        AppModel model = issue();
        find(model, "token");
        model.update(Command.FORK);
        assertTrue(frame(model).contains("2 of 4"), frame(model));
        Effect.LoadIssue again = Effects.find(model.update(Command.REFRESH), Effect.LoadIssue.class);
        model.onIssueComments(
                again.requestId(),
                7,
                List.of(
                        comment("dave", "My token too", 9),
                        comment("carol", "Which Token? A token of the host.", 3),
                        comment("alice", "The token again.", 1)));
        assertEquals(2, cursor(model));
        assertTrue(frame(model).contains("3 of 5"), frame(model));
    }

    @Test
    void aHiddenCommentIsNotSearched() {
        Comment hidden = new Comment(
                "bob",
                Instant.parse("2026-12-02T10:00:00Z"),
                "a token",
                false,
                5,
                "IC_5",
                new Comment.Moderation(true, Optional.of(HideReason.SPAM), false, false));
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of(hidden));
        find(model, "token");
        assertTrue(frame(model).contains("no match"), frame(model));
        assertEquals(Effect.NONE, model.update(Command.FORK));
    }

    @Test
    void aProposalKeepsItsKeys() {
        AppModel model = issue();
        find(model, "token");
        model.update(Command.CLOSE);
        assertTrue(model.state().open().work().issue().orElseThrow().proposed().isPresent());
        model.update(Command.START_FILTER);
        assertFalse(model.state().filtering(), "Enter would confirm what waits");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().issue().orElseThrow().proposed().isEmpty());
        assertEquals("token", search(model).keyword(), "Esc cancelled the proposal, not the search");
    }

    @Test
    void inAPullRequestTheDescriptionAndTheCommentsAreSearched() {
        PullRequest pull = PullFixtures.clean();
        AppModel model = PullFixtures.openPull(PullFixtures.withComments(
                pull, List.of(PullFixtures.comment("bob", "Look at the cache", "2026-12-02T10:00:00Z")), List.of()));
        assertTrue(hints(model).contains(FIND));
        find(model, "cache");
        assertEquals(1, cursor(model));
        assertTrue(model.state().open().work().pull().isPresent());
    }

    @Test
    void inADiscussionTheRepliesAreSearchedToo() {
        AppModel model = DiscussionScreenTest.onDiscussion();
        assertTrue(hints(model).contains(FIND));
        List<DiscussionScreen.Entry> entries =
                DiscussionScreenTest.screen(model).entries();
        DiscussionScreen.Entry reply = entries.stream()
                .filter(entry -> entry.kind() == DiscussionScreen.Kind.REPLY && !entry.deleted())
                .findFirst()
                .orElseThrow();
        find(model, reply.comment().body());
        assertEquals(
                reply.id(),
                DiscussionScreenTest.screen(model).selected().orElseThrow().id());
        assertTrue(frame(model).contains("1 of 1"), frame(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().discussion().isPresent(), "Esc clears the search first");
    }

    // The comment popup

    @Test
    void theCommentPopupOpensOnTheMatchOfItsConversationWhichOutlivesIt() {
        AppModel model = issue();
        find(model, "needle");
        model.update(Command.OPEN);
        AppState.Reader reader = model.state().reader().orElseThrow();
        assertTrue(reader.scroll() > 0, "the match is in view");
        assertTrue(frame(model).contains("Change 30 about the needle"), frame(model));
        assertTrue(hints(model).contains(new KeyMap.Hint("esc", "close")));

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isEmpty(), "Esc closes the popup first");
        assertEquals("needle", search(model).keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(TextSearch.NONE, search(model));
    }

    @Test
    void aSearchStartedInTheCommentPopupStaysInItAndGoesWithIt() {
        AppModel model = issue();
        model.update(Command.END);
        model.update(Command.OPEN);
        assertTrue(hints(model).contains(FIND));
        find(model, "token");
        int scroll = model.state().reader().orElseThrow().scroll();
        assertTrue(scroll > 0);
        model.update(Command.FORK);
        assertEquals(3, cursor(model), "the only match of this comment");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().reader().isPresent(), "Esc clears the search first");

        find(model, "token");
        model.update(Command.CHANGE_SCOPE);
        assertTrue(model.state().reader().isEmpty(), "c left the popup for the comment composer");
        assertEquals(TextSearch.NONE, search(model));
    }

    // Pages that scroll

    private static void scrollsToTheNeedle(AppModel model, ToIntFunction<AppModel> scroll) {
        assertTrue(hints(model).contains(FIND));
        assertTrue(frame(model).contains("/ find · esc"), frame(model));
        assertFalse(frame(model).contains("needle"));
        type(model, "needle");
        assertTrue(scroll.applyAsInt(model) > 0);
        assertTrue(frame(model).contains("Change 30 about the needle"), frame(model));
        assertTrue(frame(model).contains("/ needle▏  1 of 1  enter done · esc clear"), frame(model));
        model.update(Command.OPEN);
        assertTrue(frame(model).contains("n next · N previous · esc clear"), frame(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().repoPopup().isPresent(), "Esc clears the search, the page stays");
        assertFalse(search(model).active());
    }

    @Test
    void inAReleasesNotes() {
        scrollsToTheNeedle(
                TextReferenceNavigationTest.onRelease(LONG),
                model -> TextReferenceNavigationTest.page(model).scroll());
    }

    @Test
    void inAnAdvisory() {
        scrollsToTheNeedle(
                TextReferenceNavigationTest.onAdvisory(LONG),
                model -> TextReferenceNavigationTest.alertPage(model).scroll());
    }

    @Test
    void inAMarkdownFile() {
        scrollsToTheNeedle(
                TextReferenceNavigationTest.onMarkdown(LONG),
                model -> TextReferenceNavigationTest.file(model).scroll());
    }

    @Test
    void theSearchHoldsOnlyInItsText() {
        AppModel model = TextReferenceNavigationTest.onRelease("Fixes the token, see #7.");
        find(model, "token");
        model.update(Command.NEXT_LINK);
        Effect.ResolveReference resolve = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.OPEN));
        model.onReference(resolve.requestId(), WorkItem.Kind.ISSUE);
        assertTrue(TextSearch.shown(model.state()).isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("token", TextSearch.shown(model.state()).orElseThrow().keyword(), "back on the release");
    }

    // What the view draws

    @Test
    void theCurrentMatchIsReversedAndTheOthersUnderlinedWithoutColour() {
        AppModel model = TextReferenceNavigationTest.onRelease("alpha beta alpha");
        find(model, "alpha");
        AppView view = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
        Buffer buffer = Frames.render(view.render(model.state(), 80, 24), 80, 24);
        String[] lines = Frames.toPlainText(buffer).split("\n");
        int row = IntStream.range(0, lines.length)
                .filter(index -> lines[index].contains("alpha beta alpha"))
                .findFirst()
                .orElseThrow();
        int first = lines[row].indexOf("alpha");
        Style current = buffer.get(first, row).style();
        Style other = buffer.get(first + "alpha beta ".length(), row).style();
        assertTrue(current.addModifiers().contains(Modifier.REVERSED));
        assertFalse(other.addModifiers().contains(Modifier.REVERSED));
        assertTrue(other.addModifiers().contains(Modifier.UNDERLINED));
        assertFalse(buffer.get(first + "alpha ".length(), row)
                .style()
                .addModifiers()
                .contains(Modifier.UNDERLINED));
    }

    @Test
    void theRowsOfACutEntryAlwaysHoldTheMatchInTheSameNumberOfLines() {
        for (int limit = 1; limit <= 8; limit++) {
            for (int size = 1; size <= 20; size++) {
                for (int row = -1; row < size; row++) {
                    AppView.EntryRows shown = AppView.EntryRows.of(size, limit, row);
                    String at = "size " + size + ", limit " + limit + ", row " + row + ": " + shown;
                    int lines = shown.end() - shown.start() + (shown.above() ? 1 : 0) + (shown.below() ? 1 : 0);
                    assertEquals(Math.min(size, limit), lines, at);
                    assertTrue(shown.start() >= 0 && shown.end() <= size, at);
                    assertTrue(row < 0 || row >= shown.start() && row < shown.end(), at);
                }
            }
        }
    }

    @Test
    void searchFrames() {
        AppModel conversation = issue();
        find(conversation, "needle");
        AppModel popup = issue();
        find(popup, "needle");
        popup.update(Command.OPEN);
        AppModel release = TextReferenceNavigationTest.onRelease(LONG);
        type(release, "needle");
        assertAll(
                () -> ScreensGoldenTest.assertGolden("find-conversation-60x16.txt", conversation, 60, 16),
                () -> ScreensGoldenTest.assertGolden("find-conversation-80x24.txt", conversation, 80, 24),
                () -> ScreensGoldenTest.assertGolden("find-conversation-120x24.txt", conversation, 120, 24),
                () -> ScreensGoldenTest.assertGolden("find-comment-80x24.txt", popup, 80, 24),
                () -> ScreensGoldenTest.assertGolden("find-release-60x16.txt", release, 60, 16),
                () -> ScreensGoldenTest.assertGolden("find-release-80x24.txt", release, 80, 24));
    }
}
