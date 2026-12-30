package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The commits of the default branch over the overview, read a page at a time, and the diff of one. */
class BranchHistoryTest {

    private static Commit commit(int index) {
        return new Commit(
                "%07d".formatted(index) + "abcdef0123456789",
                "Change number " + index,
                index % 2 == 0 ? "alice" : "bob",
                TestClock.NOW.minus(Duration.ofHours(index)),
                Optional.of(
                        switch (index % 3) {
                            case 0 -> Signature.VERIFIED;
                            case 1 -> Signature.UNSIGNED;
                            default -> Signature.unverified("bad_email");
                        }));
    }

    private static List<Commit> commits(int from, int count) {
        return IntStream.range(from, from + count)
                .mapToObj(BranchHistoryTest::commit)
                .toList();
    }

    private static RepoPopup.History history(AppModel model) {
        return assertInstanceOf(
                RepoPopup.History.class, model.state().open().work().popup().orElseThrow());
    }

    /** A clone on its overview with the history open and its first page read. */
    private static AppModel withHistory(List<Commit> page, boolean more) {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));
        model.onHistory(load.requestId(), new CommitClient.CommitPage(page, more));
        return model;
    }

    @Test
    void lOnTheOverviewReadsTheFirstPageOfTheDefaultBranch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());

        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));

        assertEquals(PullFixtures.GH_LUNA, load.repo());
        assertEquals("main", load.branch());
        assertEquals(1, load.page());
        assertTrue(history(model).commits().commits().isEmpty(), "loading");
        assertTrue(history(model).readOnly());
    }

    @Test
    void aRepositoryNotClonedListsItsHistoryToo() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        model.onRepoInfo(
                model.state().open().requestId(),
                new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "trunk"));

        Effect.LoadHistory load = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.HISTORY));

        assertEquals("trunk", load.branch());
    }

    @Test
    void withoutADefaultBranchTheCloneShowsItsOwnCommits() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Unavailable("offline"));

        assertInstanceOf(Effect.LoadCloneGraph.class, model.update(Command.HISTORY));

        assertInstanceOf(
                RepoPopup.CloneGraph.class, model.state().open().work().popup().orElseThrow());
    }

    @Test
    void theNextPageIsAskedOnceTheCursorReachesTheLastCommitAndIsAppended() {
        AppModel model = withHistory(commits(0, 3), true);

        assertEquals(Effect.NONE, model.update(Command.MOVE_DOWN));
        Effect.LoadHistory next = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.MOVE_DOWN));
        assertEquals(2, next.page());
        assertEquals(Effect.NONE, model.update(Command.END), "one read of the next page at a time");

        model.onHistory(next.requestId(), new CommitClient.CommitPage(commits(3, 2), false));

        RepoPopup.History history = history(model);
        assertEquals(commits(0, 5), history.commits().commits().orElseThrow());
        assertEquals(2, history.commits().cursor(), "the cursor stays on the commit it was on");
        assertEquals(2, history.pages());
        assertFalse(history.more());
        assertEquals(Effect.NONE, model.update(Command.END), "GitHub has nothing after the last page");
        assertEquals(4, history(model).commits().cursor());
    }

    @Test
    void anAnswerForAnotherReadIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadHistory first = (Effect.LoadHistory) model.update(Command.HISTORY);
        model.update(Command.CLOSE_OVERLAY);
        Effect.LoadHistory second = (Effect.LoadHistory) model.update(Command.HISTORY);

        model.onHistory(first.requestId(), new CommitClient.CommitPage(commits(0, 1), false));
        assertTrue(history(model).commits().commits().isEmpty());

        model.onHistory(second.requestId(), new CommitClient.CommitPage(commits(0, 2), false));
        assertEquals(2, history(model).commits().commits().orElseThrow().size());
    }

    @Test
    void aFailedNextPageKeepsTheCommitsAndIsAskedAgainOnTheNextMove() {
        AppModel model = withHistory(commits(0, 2), true);
        Effect.LoadHistory next = (Effect.LoadHistory) model.update(Command.MOVE_DOWN);

        model.onHistoryFailure(next.requestId(), "GitHub is down");

        RepoPopup.History history = history(model);
        assertEquals(2, history.commits().commits().orElseThrow().size());
        assertEquals(Optional.of("GitHub is down"), history.commits().failure());
        Effect.LoadHistory again = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.END));
        assertEquals(2, again.page());
    }

    @Test
    void enterShowsTheDiffOfTheCommitAndEscGoesBackToTheList() {
        AppModel model = withHistory(commits(0, 3), false);
        model.update(Command.MOVE_DOWN);

        Effect.LoadCommitDiff load = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);
        assertEquals(commit(1).sha(), load.sha());
        model.onDiff(
                load.requestId(), List.of(new FileDiff("a.txt", "", "modified", 1, 0, Optional.of("@@ -1 +1 @@"))));

        PullPopup.Diff diff = history(model).commits().diff().orElseThrow();
        assertEquals(1, diff.files().orElseThrow().size());
        assertEquals(Optional.of(commit(1)), diff.commit());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(history(model).commits().diff().isEmpty());
        assertEquals(1, history(model).commits().cursor());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void oOpensTheCommitOnGitHubOrTheBranchHistoryWhenThereIsNone() {
        AppModel model = withHistory(commits(0, 2), false);

        Effect.OpenUrl commit = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/commit/" + commit(0).sha(), commit.url());

        model.update(Command.OPEN);
        Effect.OpenUrl fromDiff = assertInstanceOf(Effect.OpenUrl.class, model.update(Command.OPEN_BROWSER));
        assertEquals(commit.url(), fromDiff.url());

        AppModel empty = withHistory(List.of(), false);
        Effect.OpenUrl branch = assertInstanceOf(Effect.OpenUrl.class, empty.update(Command.OPEN_BROWSER));
        assertEquals("https://github.com/octocat/gh-luna/commits/main", branch.url());
    }

    @Test
    void shiftLStillEditsTheLabelsOfAPullRequest() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        assertInstanceOf(Effect.LoadLabels.class, model.update(Command.HISTORY));
    }

    private static final String[] MERGED = {"m1: b2 x2", "x2: x1", "b2: b1", "x1: b1", "b1: a0", "a0:"};

    /** A merge of {@code count} branches of one commit each, wider than any screen. */
    private static List<Commit> octopus(int count) {
        List<String> rows = new ArrayList<>();
        rows.add(
                "m: " + IntStream.range(0, count).mapToObj(index -> "p" + index).collect(Collectors.joining(" ")));
        IntStream.range(0, count).forEach(index -> rows.add("p" + index + ": a"));
        rows.add("a:");
        return CommitGraphTest.commits(rows.toArray(String[]::new));
    }

    @Test
    void gHidesTheGraphAndTheNextHistoryOpensWithoutIt() {
        AppModel model = withHistory(CommitGraphTest.commits(MERGED), false);
        assertTrue(history(model).graphShown());

        assertEquals(Effect.NONE, model.update(Command.COPILOT));
        assertFalse(history(model).graphShown());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.HISTORY);

        assertFalse(history(model).graphShown());
        model.update(Command.COPILOT);
        assertTrue(history(model).graphShown());
    }

    @Test
    void theNextPageExtendsTheGraph() {
        List<Commit> all = CommitGraphTest.commits(MERGED);
        AppModel model = withHistory(all.subList(0, 3), true);
        Effect.LoadHistory next = (Effect.LoadHistory) model.update(Command.END);

        model.onHistory(next.requestId(), new CommitClient.CommitPage(all.subList(3, 6), false));

        assertEquals(CommitGraph.of(all), history(model).graph());
    }

    @Test
    void historyGraph80x24() throws IOException {
        AppModel model = withHistory(CommitGraphTest.commits(MERGED), true);
        ScreensGoldenTest.assertGolden("history-graph-80x24.txt", model, 80, 24);
        model.update(Command.COPILOT);
        ScreensGoldenTest.assertGolden("history-graph-hidden-80x24.txt", model, 80, 24);
    }

    @Test
    void aGraphTooWideSaysHowManyLanesItCuts() throws IOException {
        AppModel model = withHistory(octopus(9), false);
        ScreensGoldenTest.assertGolden("history-graph-cut-60x16.txt", model, 60, 16);
    }

    @Test
    void history80x24() throws IOException {
        AppModel model = withHistory(commits(0, 3), true);
        model.onCheckRollups(
                history(model).commits().rollups().requestId(),
                Map.of(
                        commit(0).sha(),
                        new CheckRollup(CheckRollup.State.PENDING, 2, 4),
                        commit(1).sha(),
                        new CheckRollup(CheckRollup.State.FAILURE, 3, 4),
                        commit(2).sha(),
                        CheckRollup.NONE));
        ScreensGoldenTest.assertGolden("history-80x24.txt", model, 80, 24);
    }

    @Test
    void history60x16() throws IOException {
        AppModel model = withHistory(commits(0, 20), true);
        model.onCheckRollups(
                history(model).commits().rollups().requestId(),
                Map.of(commit(19).sha(), new CheckRollup(CheckRollup.State.SUCCESS, 12, 12)));
        model.update(Command.PAGE_DOWN);
        ScreensGoldenTest.assertGolden("history-60x16.txt", model, 60, 16);
    }

    @Test
    void historyCommitDiff80x24() throws IOException {
        AppModel model = withHistory(commits(0, 3), false);
        Effect.LoadCommitDiff load = Effects.find(model.update(Command.OPEN), Effect.LoadCommitDiff.class);
        model.onDiff(
                load.requestId(),
                List.of(new FileDiff("README.md", "", "modified", 1, 1, Optional.of("@@ -1 +1 @@\n-old\n+new"))));
        ScreensGoldenTest.assertGolden("history-diff-80x24.txt", model, 80, 24);
    }

    @Test
    void aPushBetweenTwoPagesListsNoCommitTwice() {
        AppModel model = withHistory(commits(0, 3), true);
        Effect.LoadHistory next = assertInstanceOf(Effect.LoadHistory.class, model.update(Command.END));

        var checks = assertInstanceOf(
                Effect.LoadCheckRollups.class,
                model.onHistory(next.requestId(), new CommitClient.CommitPage(commits(2, 3), false)));
        assertEquals(2, checks.shas().size());

        assertEquals(commits(0, 5), history(model).commits().commits().orElseThrow());
    }
}
