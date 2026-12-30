package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitLog.Kind;
import io.github.jonesbusy.ghluna.git.GitLog.Ref;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The tags in the commit history, and / in it: on GitHub's side and on the clone's. */
class CommitSearchTest {

    private static final List<Commit> COMMITS = List.of(
            commit(0, "Fix the crash on start", ""),
            commit(1, "Update the docs", "Explains the CRASH report"),
            commit(2, "Release 1.1.0", ""),
            commit(3, "Add a key", ""));

    private static final Commit OLD_FIX = commit(40, "Avoid a crash in the parser", "");
    private static final Commit OLD_RELEASE = commit(50, "Cut a release", "");

    private static Commit commit(int age, String headline, String body) {
        return new Commit(
                        "%07d".formatted(age) + "abcdef0123456789",
                        headline,
                        "alice",
                        TestClock.NOW.minus(Duration.ofDays(age)))
                .withBody(body);
    }

    private static Tag tag(String name, Commit commit) {
        return Tag.onGitHub(name, commit.sha(), Optional.empty(), false);
    }

    private static GitLog found(boolean more, Commit... commits) {
        return new GitLog(List.of(commits), Map.of(), more, Set.of(), List.of());
    }

    private static RepoPopup.CommitLog log(AppModel model) {
        return assertInstanceOf(
                RepoPopup.CommitLog.class, model.state().open().work().popup().orElseThrow());
    }

    private static List<Commit> shown(AppModel model) {
        return log(model).shown().commits().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    private static String plain(AppModel model) {
        return Frames.toPlainText(
                Frames.render(new AppView(Theme.RGB, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24));
    }

    private static AppModel notCloned(boolean fork) {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.onRepoInfo(
                model.state().open().requestId(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, fork, Optional.empty(), "main"));
        return model;
    }

    /** The history with its first page read; the read of the tags is returned. */
    private static Effect.LoadHistoryTags open(AppModel model, boolean more) {
        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));
        Effect after = model.onHistory(load.requestId(), new CommitClient.CommitPage(COMMITS, more));
        Effect.LoadHistoryTags tags = Effects.find(after, Effect.LoadHistoryTags.class);
        assertEquals(Optional.empty(), tags.after());
        return tags;
    }

    private static AppModel history(boolean more, Tag... tags) {
        AppModel model = notCloned(false);
        Effect.LoadHistoryTags load = open(model, more);
        model.onHistoryTags(load.requestId(), new BranchClient.TagPage(List.of(tags), Optional.empty()));
        return model;
    }

    @Test
    void theCommitsShowBeforeTheirTagsAndEveryPageOfTagsIsRead() {
        AppModel model = notCloned(false);
        Effect.LoadHistoryTags first = open(model, false);
        assertEquals(COMMITS, shown(model));
        assertFalse(plain(model).contains("tag:"));

        Effect.LoadHistoryTags second = assertInstanceOf(
                Effect.LoadHistoryTags.class,
                model.onHistoryTags(
                        first.requestId(),
                        new BranchClient.TagPage(
                                List.of(tag("v1.1.0", COMMITS.get(2)), tag("latest", COMMITS.get(2))),
                                Optional.of("next"))));
        assertEquals(Optional.of("next"), second.after());
        assertTrue(plain(model).contains("tag:v1.1.0"), plain(model));
        assertEquals(
                Effect.NONE,
                model.onHistoryTags(
                        second.requestId(),
                        new BranchClient.TagPage(List.of(tag("v1.0.0", COMMITS.get(3))), Optional.empty())));

        assertEquals(2, log(model).names().get(COMMITS.get(2).sha()).size(), "both tags of one commit");
        assertTrue(plain(model).contains("tag:v1.0.0"), plain(model));
    }

    @Test
    void theTagsStopAtTheirLastPage() {
        AppModel model = notCloned(false);
        Effect next = open(model, false);
        int pages = 0;
        while (next instanceof Effect.LoadHistoryTags load) {
            pages++;
            next = model.onHistoryTags(
                    load.requestId(),
                    new BranchClient.TagPage(List.of(tag("v" + pages, OLD_FIX)), Optional.of("c" + pages)));
        }
        assertEquals(RepoPopup.HistoryTags.MAX_PAGES, pages);
        model.update(Command.START_FILTER);
        type(model, "crash");
        assertTrue(plain(model).contains("newest 10 tags"), plain(model));
    }

    @Test
    void withoutItsTagsTheHistoryWorksAsBefore() {
        AppModel model = notCloned(false);
        Effect.LoadHistoryTags tags = open(model, false);
        String before = plain(model);

        model.onHistoryTagsFailure(tags.requestId());

        assertEquals(before, plain(model));
        model.update(Command.MOVE_DOWN);
        assertEquals(COMMITS.get(1), log(model).shown().chosen().orElseThrow());
    }

    @Test
    void theTagsAnswerUnderTheCommitsOfTheClone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistoryTags tags = open(model, false);
        model.update(Command.NEXT_TAB);
        model.onHistoryTags(
                tags.requestId(), new BranchClient.TagPage(List.of(tag("v1.1.0", COMMITS.get(2))), Optional.empty()));

        assertTrue(Effects.flatten(model.update(Command.NEXT_TAB)).stream()
                .noneMatch(Effect.LoadHistoryTags.class::isInstance));
        assertTrue(log(model).names().containsKey(COMMITS.get(2).sha()));
    }

    @Test
    void theTagsAreReadAgainAfterTheirPopup() {
        AppModel model = history(false, tag("v1.1.0", COMMITS.get(2)));
        model.update(Command.TAGS);

        Effect.LoadHistoryTags again = Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.LoadHistoryTags.class);

        assertTrue(plain(model).contains("tag:v1.1.0"), "shown until GitHub answers");
        model.onHistoryTags(
                again.requestId(), new BranchClient.TagPage(List.of(tag("v2", COMMITS.get(0))), Optional.empty()));
        assertEquals(Set.of(COMMITS.get(0).sha()), log(model).names().keySet());
    }

    @Test
    void typingFindsMessagesBodiesAndTagsIgnoringCase() {
        AppModel model = history(false, tag("v1.1.0-Crash", COMMITS.get(3)));
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        assertEquals(COMMITS, shown(model), "nothing typed yet");

        type(model, "cRaSh");

        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), COMMITS.get(3)), shown(model));
        model.update(Command.END);
        assertFalse(model.state().filtering(), "a move ends typing");
        assertInstanceOf(
                Effect.LoadCommitDiff.class, Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class));
        assertEquals(
                Optional.of(COMMITS.get(3)),
                log(model).commits().diff().orElseThrow().commit());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(new Effect.Copy(COMMITS.get(3).sha(), "commit"), copied(model));
    }

    /** Only the text copied matters here, not how the note words it. */
    private static Effect copied(AppModel model) {
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        return new Effect.Copy(copy.text(), "commit");
    }

    @Test
    void escClearsTheSearchOnTheCommitFoundThenCloses() {
        AppModel model = history(false);
        model.update(Command.START_FILTER);
        type(model, "key");
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "clear")));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(COMMITS, shown(model));
        assertEquals(3, log(model).commits().cursor());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "close")));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void noMatchSaysSoAndBackspaceWidensAgain() {
        AppModel model = history(true);
        model.update(Command.START_FILTER);
        type(model, "docsx");
        String screen = plain(model);
        assertTrue(screen.contains("No commit read matches."), screen);
        assertTrue(screen.contains("Only commits read so far: enter searches the rest"), screen);

        model.update(Command.BACKSPACE);

        assertEquals(List.of(COMMITS.get(1)), shown(model));
    }

    @Test
    void enterSearchesTheOlderCommitsAndTheTagsNotRead() {
        AppModel model = history(true, tag("crash-fix", OLD_RELEASE), tag("v0", OLD_RELEASE));
        model.update(Command.START_FILTER);
        type(model, "crash");

        Effect asked = model.update(Command.OPEN);

        Effect.SearchCommits search = Effects.find(asked, Effect.SearchCommits.class);
        assertEquals("crash", search.text());
        assertEquals(1, search.page());
        assertEquals(Optional.empty(), search.checkout());
        Effect.LoadTaggedCommits tagged = Effects.find(asked, Effect.LoadTaggedCommits.class);
        assertEquals(List.of(OLD_RELEASE.sha()), tagged.shas());
        assertTrue(plain(model).contains("Searching GitHub for older commits"), plain(model));

        model.onCommitsFound(tagged.requestId(), found(false, OLD_RELEASE));
        Effect checks = model.onCommitsFound(search.requestId(), found(true, COMMITS.get(0), OLD_FIX));

        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), OLD_FIX, OLD_RELEASE), shown(model), "each one once");
        assertEquals(
                List.of(COMMITS.get(0).sha(), OLD_FIX.sha()),
                Effects.find(checks, Effect.LoadCheckRollups.class).shas());

        Effect.SearchCommits next = Effects.find(model.update(Command.END), Effect.SearchCommits.class);
        assertEquals(2, next.page());
        model.onCommitsFound(next.requestId(), found(false));
        assertEquals(Effect.NONE, model.update(Command.END));
        assertFalse(plain(model).contains("Only commits read"), "everything was searched");
        assertFalse(plain(model).contains("More "), "moving down reads nothing more");
    }

    @Test
    void anAnswerForAnotherKeywordIsDropped() {
        AppModel model = history(true);
        model.update(Command.START_FILTER);
        type(model, "crash");
        Effect.SearchCommits search = Effects.find(model.update(Command.OPEN), Effect.SearchCommits.class);
        model.update(Command.START_FILTER);
        type(model, "es");

        model.onCommitsFound(search.requestId(), found(false, OLD_FIX));

        assertEquals(List.of(), shown(model));
    }

    @Test
    void aFailedSearchKeepsTheCommitsFoundAndSaysWhy() {
        AppModel model = history(true);
        model.update(Command.START_FILTER);
        type(model, "crash");
        Effect.SearchCommits search = Effects.find(model.update(Command.OPEN), Effect.SearchCommits.class);

        model.onCommitSearchFailure(search.requestId(), "rate limited");

        assertEquals(2, shown(model).size());
        assertTrue(plain(model).contains("Older commits not searched: rate limited"), plain(model));
        assertInstanceOf(Effect.LoadHistory.class, model.update(Command.END), "the pages still reach them");
    }

    @Test
    void aForkIsReadOnPageByPageSinceGitHubDoesNotSearchIt() {
        AppModel model = notCloned(true);
        open(model, true);
        model.update(Command.START_FILTER);
        type(model, "crash");

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(plain(model).contains("Only commits read so far: move down"), plain(model));

        Effect.LoadHistory next = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.END));
        model.onHistory(next.requestId(), new CommitClient.CommitPage(List.of(OLD_FIX, OLD_RELEASE), false));
        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), OLD_FIX), shown(model));
        assertEquals(1, log(model).shown().cursor(), "the cursor stays on its commit");
    }

    @Test
    void aPageAndTagsThatArriveDuringTheSearchAreSearchedToo() {
        AppModel model = notCloned(false);
        Effect.LoadHistoryTags tags = open(model, true);
        Effect.LoadHistory page = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.END));
        model.update(Command.START_FILTER);
        type(model, "crash");
        model.update(Command.OPEN);

        model.onHistory(page.requestId(), new CommitClient.CommitPage(List.of(OLD_FIX), true));
        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), OLD_FIX), shown(model));

        Effect.LoadTaggedCommits tagged = assertInstanceOf(
                Effect.LoadTaggedCommits.class,
                model.onHistoryTags(
                        tags.requestId(),
                        new BranchClient.TagPage(
                                List.of(tag("crash-1", COMMITS.get(3)), tag("crash-0", OLD_RELEASE)),
                                Optional.empty())));
        assertEquals(List.of(OLD_RELEASE.sha()), tagged.shas(), "the other one is on a commit read");
        assertTrue(shown(model).contains(COMMITS.get(3)));
    }

    @Test
    void aSearchHiddenByAnotherPopupIsAskedAgain() {
        AppModel model = history(true);
        model.update(Command.START_FILTER);
        type(model, "crash");
        Effect.SearchCommits lost = Effects.find(model.update(Command.OPEN), Effect.SearchCommits.class);
        model.update(Command.BRANCHES);
        model.onCommitsFound(lost.requestId(), found(false, OLD_FIX));

        Effect.SearchCommits again = Effects.find(model.update(Command.CLOSE_OVERLAY), Effect.SearchCommits.class);
        model.onCommitsFound(again.requestId(), found(false, OLD_FIX));

        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), OLD_FIX), shown(model));
    }

    @Test
    void theCloneIsSearchedByGitAndTheNamesOfItsCommitsAreKept() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Unavailable("offline"));
        Ref old = new Ref(Kind.TAG, "crash-0", false);
        Effect.LoadCloneGraph load = assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.HISTORY));
        model.onCloneGraph(load.requestId(), new GitLog(COMMITS, Map.of(), true, Set.of(), List.of(old)));
        model.update(Command.START_FILTER);
        type(model, "crash");
        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1)), shown(model));

        Effect asked = model.update(Command.OPEN);

        Effect.SearchCommits search = Effects.find(asked, Effect.SearchCommits.class);
        assertEquals(Optional.of(CloneFixtures.CLONE), search.checkout());
        Effect.LoadTaggedCommits tagged = Effects.find(asked, Effect.LoadTaggedCommits.class);
        assertEquals(List.of(old), tagged.tags());
        model.onCommitsFound(
                tagged.requestId(),
                new GitLog(List.of(OLD_RELEASE), Map.of(OLD_RELEASE.sha(), List.of(old)), false, Set.of(), List.of()));
        assertEquals(
                Effect.NONE, model.onCommitsFound(search.requestId(), found(false, OLD_FIX)), "no checks in a clone");

        assertEquals(List.of(COMMITS.get(0), COMMITS.get(1), OLD_FIX, OLD_RELEASE), shown(model));
        assertTrue(plain(model).contains("tag:crash-0"), plain(model));
        model.update(Command.END);
        Effect.LoadLocalCommitDiff diff =
                assertInstanceOf(Effect.LoadLocalCommitDiff.class, model.update(Command.OPEN));
        assertEquals(OLD_RELEASE.sha(), diff.sha());
    }

    @Test
    void frames() throws IOException {
        AppModel model = history(
                true,
                tag("v1.1.0", COMMITS.get(2)),
                tag("a-very-long-name-of-a-tag", COMMITS.get(2)),
                tag("latest", COMMITS.get(2)),
                tag("nightly", COMMITS.get(0)));
        ScreensGoldenTest.assertGolden("history-tags-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("history-tags-60x16.txt", model, 60, 16);
        model.update(Command.START_FILTER);
        type(model, "crash");
        ScreensGoldenTest.assertGolden("history-search-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("history-search-60x16.txt", model, 60, 16);
        Effect.SearchCommits search = Effects.find(model.update(Command.OPEN), Effect.SearchCommits.class);
        model.onCommitsFound(search.requestId(), found(false, OLD_FIX));
        ScreensGoldenTest.assertGolden("history-search-found-80x24.txt", model, 80, 24);
    }

    @Test
    void aSearchClosedBeforeItsAnswerDoesNotAskForChecks() {
        AppModel model = history(true);
        model.update(Command.START_FILTER);
        type(model, "crash");
        var search = Effects.find(model.update(Command.OPEN), Effect.SearchCommits.class);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Effect.NONE, model.onCommitsFound(search.requestId(), found(false, COMMITS.getFirst())));
    }
}
