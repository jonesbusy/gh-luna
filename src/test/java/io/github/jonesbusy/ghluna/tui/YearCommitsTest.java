package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.ActivityClient.Read;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntUnaryOperator;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The commits of the last year on the overview: the graph, its total, and what stands for them without one. */
class YearCommitsTest {

    private static final AppView VIEW =
            new AppView(Theme.detect(Map.of("NO_COLOR", "1")::get), "1.2.3", TestClock.FIXED);

    private static final Read READY = new Read.Ready(year(index -> index % 13 == 0 ? 0 : 1 + index * index % 47));

    private static Activity year(IntUnaryOperator commits) {
        LocalDate first = LocalDate.of(2025, 1, 5);
        return new Activity(
                IntStream.range(0, 52)
                        .mapToObj(index -> new Activity.Week(first.plusWeeks(index), commits.applyAsInt(index)))
                        .toList(),
                List.of(),
                false);
    }

    private static AppModel clone(String branch) {
        return CloneFixtures.insideAClone(new GitStatus(branch, Optional.of("origin/" + branch), 0, 0, 0, 0));
    }

    private static AppModel answered(Read read) {
        AppModel model = clone("main");
        model.onYearCommits(commits(model).requestId(), read);
        return model;
    }

    private static YearCommits commits(AppModel model) {
        return model.state().open().work().commits();
    }

    private static Stream<Effect> flat(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream().flatMap(YearCommitsTest::flat)
                : Stream.of(effect);
    }

    private static List<Effect.LoadYearCommits> loads(Effect effect) {
        return flat(effect)
                .filter(Effect.LoadYearCommits.class::isInstance)
                .map(Effect.LoadYearCommits.class::cast)
                .toList();
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height));
    }

    /** The row of the frame that starts with the tile's or the line's name. */
    private static int rowOf(String frame, String text) {
        List<String> rows = frame.lines().toList();
        return IntStream.range(0, rows.size())
                .filter(row -> rows.get(row).contains(text))
                .findFirst()
                .orElse(-1);
    }

    @Test
    void frames() throws IOException {
        ScreensGoldenTest.assertGolden("overview-commits-120x24.txt", answered(READY), 120, 24);
        ScreensGoldenTest.assertGolden("overview-commits-100x24.txt", answered(READY), 100, 24);
        ScreensGoldenTest.assertGolden("overview-commits-80x24.txt", answered(READY), 80, 24);
        ScreensGoldenTest.assertGolden("overview-commits-60x24.txt", answered(READY), 60, 24);
        ScreensGoldenTest.assertGolden("overview-commits-60x16.txt", answered(READY), 60, 16);
    }

    @Test
    void framesWithoutAGraph() throws IOException {
        AppModel notReady = answered(new Read.NotReady());
        ScreensGoldenTest.assertGolden("overview-commits-not-ready-120x24.txt", notReady, 120, 24);
        ScreensGoldenTest.assertGolden("overview-commits-not-ready-80x24.txt", notReady, 80, 24);
        AppModel none = answered(new Read.Ready(year(index -> 0)));
        ScreensGoldenTest.assertGolden("overview-commits-none-120x24.txt", none, 120, 24);
        ScreensGoldenTest.assertGolden("overview-commits-none-80x24.txt", none, 80, 24);
        AppModel failed = clone("main");
        failed.onYearCommitsFailure(commits(failed).requestId(), "GitHub answered 500");
        ScreensGoldenTest.assertGolden("overview-commits-failed-120x24.txt", failed, 120, 24);
        ScreensGoldenTest.assertGolden("overview-commits-failed-80x24.txt", failed, 80, 24);
    }

    @Test
    void theAnswerMovesNothingOnScreen() {
        for (int width : List.of(80, 120)) {
            AppModel model = clone("main");
            String before = frame(model, width, 24);
            model.onYearCommits(commits(model).requestId(), READY);
            String after = frame(model, width, 24);

            assertEquals(rowOf(before, "╭ Files"), rowOf(after, "╭ Files"));
            assertEquals(rowOf(before, "Commits"), rowOf(after, "Commits"));
        }
    }

    @Test
    void aBranchOtherThanTheDefaultOneIsToldApart() {
        AppModel model = clone("feature");
        model.onYearCommits(commits(model).requestId(), READY);

        assertTrue(frame(model, 120, 24).contains("in the last year, on main"));
        assertFalse(frame(answered(READY), 120, 24).contains("in the last year, on main"));
    }

    @Test
    void aRepositoryGitHubLostHasNoneAvailable() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Gone(PullFixtures.GH_LUNA));
        model.onYearCommitsFailure(commits(model).requestId(), "Not Found");

        String frame = frame(model, 120, 24);
        assertTrue(frame.contains("not available"), frame);
        assertFalse(frame.contains("Not Found"), frame);
    }

    @Test
    void aRefreshKeepsTheGraphUntilTheAnswer() {
        AppModel model = answered(READY);
        long old = commits(model).requestId();

        List<Effect.LoadYearCommits> loads = loads(model.update(Command.REFRESH));

        assertEquals(1, loads.size());
        assertEquals(Optional.of(READY), commits(model).read());
        model.onYearCommits(old, new Read.NotReady());
        assertEquals(Optional.of(READY), commits(model).read(), "an answer nobody waits for is dropped");
        model.onYearCommits(loads.getFirst().requestId(), new Read.NotReady());
        assertEquals(Optional.of(new Read.NotReady()), commits(model).read());
    }

    @Test
    void anotherTabReadsThemOnlyOnceTheOverviewShows() {
        AppModel model = answered(READY);
        assertEquals(List.of(), loads(model.update(Command.TAB_ISSUES)));
        assertEquals(List.of(), loads(model.update(Command.TAB_OVERVIEW)), "nothing asked for them again");
        model.update(Command.TAB_ISSUES);

        assertEquals(List.of(), loads(model.update(Command.REFRESH)));
        assertEquals(1, loads(model.update(Command.TAB_OVERVIEW)).size());
        assertEquals(Optional.of(READY), commits(model).read());
    }

    @Test
    void leavingTheRepositoryStopsTheWaitAndComingBackAsksAgain() {
        AppModel model = clone("main");
        long id = commits(model).requestId();
        assertTrue(model.wantsYearCommits(id));

        model.update(Command.SHOW_DASHBOARD);

        assertFalse(model.wantsYearCommits(id));
        assertTrue(commits(model).due());
    }

    @Test
    void theWeeksAreGroupedFromTheLastOneWhenTheyDoNotFit() {
        assertArrayEquals(new long[] {80, 40, 80}, AppView.barHeights(new int[] {80, 40, 80}, 3, 1));
        assertArrayEquals(new long[] {80, 120}, AppView.barHeights(new int[] {80, 40, 80}, 2, 1));
        assertArrayEquals(new long[] {}, AppView.barHeights(new int[] {}, 10, 1));
    }

    @Test
    void aQuietWeekIsNotDrawnAsAnEmptyOne() {
        assertArrayEquals(new long[] {0, 100, 800}, AppView.barHeights(new int[] {0, 1, 800}, 3, 1));
        assertArrayEquals(new long[] {0, 50, 800}, AppView.barHeights(new int[] {0, 1, 800}, 3, 2));
    }
}
