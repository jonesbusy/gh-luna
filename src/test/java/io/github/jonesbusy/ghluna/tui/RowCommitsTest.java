package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.ActivityClient.Read;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntUnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The trend of the last year's commits on the rows of the repository list: which rows are read, when, and drawn. */
class RowCommitsTest {

    private static final AppView VIEW =
            new AppView(Theme.detect(Map.of("NO_COLOR", "1")::get), "1.2.3", TestClock.FIXED);

    private static final Instant PUSHED = Instant.parse("2026-12-01T10:00:00Z");
    private static final RepoRef FIRST = repo(0);

    private static final Read READY = new Read.Ready(year(index -> index % 13 == 0 ? 0 : 1 + index * index % 47));

    private static RepoRef repo(int index) {
        return new RepoRef("octocat", "repo-%02d".formatted(index));
    }

    private static Activity year(IntUnaryOperator commits) {
        LocalDate first = LocalDate.of(2025, 1, 5);
        return new Activity(
                IntStream.range(0, 52)
                        .mapToObj(index -> new Activity.Week(first.plusWeeks(index), commits.applyAsInt(index)))
                        .toList(),
                List.of(),
                false);
    }

    private static AppModel loading() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/home/octocat/git"), Optional.empty(), Optional.empty(), true),
                TestClock.FIXED);
        long id = ((Effect.Load) model.start()).requestId();
        model.onLocals(id, List.of());
        return model;
    }

    private static RepoListing.Listed listing(int count, Map<RepoRef, RepoFlags> flags, Instant pushed) {
        List<RepoRef> repos =
                IntStream.range(0, count).mapToObj(RowCommitsTest::repo).toList();
        return new RepoListing.Listed(
                "octocat",
                "GH_TOKEN",
                repos,
                flags,
                repos.stream().collect(Collectors.toMap(repo -> repo, repo -> pushed)));
    }

    private static void list(AppModel model, RepoListing listing) {
        model.onRemote(model.state().picker().requestId(), listing);
    }

    private static AppModel listed(int count) {
        AppModel model = loading();
        list(model, listing(count, Map.of(), PUSHED));
        return model;
    }

    /** What drawing a frame asks for, as the app does. */
    private static List<Effect.LoadRowCommits> drawn(AppModel model, int width, int height) {
        return flat(model.onRowsShown(VIEW.rowsWithTrend(model.state(), width, height)))
                .map(Effect.LoadRowCommits.class::cast)
                .toList();
    }

    private static Stream<Effect> flat(Effect effect) {
        return switch (effect) {
            case Effect.Batch batch -> batch.effects().stream().flatMap(RowCommitsTest::flat);
            case Effect.Nothing ignored -> Stream.empty();
            default -> Stream.of(effect);
        };
    }

    private static List<RepoRef> repos(List<Effect.LoadRowCommits> loads) {
        return loads.stream().map(Effect.LoadRowCommits::repo).toList();
    }

    private static void answer(AppModel model, List<Effect.LoadRowCommits> loads, Read read) {
        loads.forEach(load -> model.onRowCommits(load.repo(), load.requestId(), read));
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height));
    }

    @Test
    void frames() throws IOException {
        AppModel model = loading();
        Map<RepoRef, RepoFlags> flags = new HashMap<>();
        flags.put(repo(1), new RepoFlags(true, false));
        flags.put(repo(2), new RepoFlags(false, true));
        list(model, listing(6, flags, PUSHED));
        List<Effect.LoadRowCommits> loads = drawn(model, 120, 24);
        assertEquals(6, loads.size());
        List<IntUnaryOperator> years =
                List.of(week -> week / 4, week -> (51 - week) / 4, week -> 3, week -> week == 51 ? 5 : 0);
        for (int index = 0; index < years.size(); index++) {
            Effect.LoadRowCommits load = loads.get(index);
            model.onRowCommits(load.repo(), load.requestId(), new Read.Ready(year(years.get(index))));
        }
        model.onRowCommits(loads.get(4).repo(), loads.get(4).requestId(), new Read.NotReady());
        model.onRowCommitsFailure(loads.get(5).repo(), loads.get(5).requestId());
        model.update(Command.MOVE_DOWN);

        ScreensGoldenTest.assertGolden("picker-commits-120x24.txt", model, 120, 24);
        ScreensGoldenTest.assertGolden("picker-commits-60x24.txt", model, 60, 24);
        ScreensGoldenTest.assertGolden("picker-commits-80x24.txt", model, 80, 24);
    }

    @Test
    void onlyTheRowsOnScreenAreReadAndEachOnce() {
        AppModel model = listed(60);

        List<Effect.LoadRowCommits> loads = drawn(model, 120, 24);

        assertEquals(
                IntStream.range(0, loads.size()).mapToObj(RowCommitsTest::repo).toList(), repos(loads));
        assertTrue(loads.size() > 5 && loads.size() < 24, loads.size() + " rows");
        loads.forEach(
                load -> assertTrue(frame(model, 120, 24).contains(load.repo().fullName())));
        assertEquals(Optional.of(PUSHED), loads.getFirst().pushed());
        assertEquals(List.of(), drawn(model, 120, 24), "the next frame asks for nothing more");
        answer(model, loads, READY);
        assertEquals(List.of(), drawn(model, 120, 24));
    }

    @Test
    void aTallerTerminalReadsTheRowsItAdds() {
        AppModel model = listed(60);
        int before = drawn(model, 120, 24).size();

        assertEquals(6, drawn(model, 120, 30).size());
        assertTrue(before > 0);
    }

    @Test
    void theRowsScrolledAwayStopAndAreReadWhenTheyComeBack() {
        AppModel model = listed(60);
        List<Effect.LoadRowCommits> first = drawn(model, 120, 24);
        model.onRowCommits(repo(1), first.get(1).requestId(), READY);
        model.update(Command.END);

        List<Effect.LoadRowCommits> last = drawn(model, 120, 24);

        assertTrue(repos(last).contains(repo(59)));
        assertFalse(model.wantsRowCommits(FIRST, first.getFirst().requestId()));
        model.onRowCommits(FIRST, first.getFirst().requestId(), READY);
        assertEquals(Optional.empty(), model.state().picker().commits().year(FIRST), "nobody waits for it");
        model.update(Command.HOME);
        List<RepoRef> again = repos(drawn(model, 120, 24));
        assertTrue(again.contains(FIRST));
        assertFalse(again.contains(repo(1)), "it was read before");
    }

    @Test
    void leavingTheListStopsEveryRead() {
        AppModel model = listed(3);
        List<Effect.LoadRowCommits> loads = drawn(model, 120, 24);
        model.update(Command.SHOW_DASHBOARD);

        assertEquals(List.of(), drawn(model, 120, 24));

        loads.forEach(load -> assertFalse(model.wantsRowCommits(load.repo(), load.requestId())));
    }

    @Test
    void nothingIsReadBeforeTheListIsWhole() {
        AppModel model = loading();
        assertEquals(List.of(), drawn(model, 120, 24));
        list(model, new RepoListing.Partial("octocat", "GH_TOKEN", List.of(FIRST)));
        assertEquals(List.of(), drawn(model, 120, 24));
        list(model, listing(2, Map.of(), PUSHED));
        assertEquals(List.of(FIRST, repo(1)), repos(drawn(model, 120, 24)));
    }

    @Test
    void nothingIsReadOnANarrowTerminalNorWithoutGitHubsList() {
        assertEquals(List.of(), drawn(listed(3), 79, 24));
        AppModel local = loading();
        list(local, new RepoListing.Skipped());
        assertEquals(List.of(), drawn(local, 140, 24));
        AppModel signedOut = loading();
        list(signedOut, new RepoListing.NoToken());
        assertEquals(List.of(), drawn(signedOut, 140, 24));
    }

    @Test
    void aRepositoryGitHubLostIsNotRead() {
        AppModel model = listed(2);
        model.onGone(model.state().picker().requestId(), Set.of(FIRST));

        assertEquals(List.of(repo(1)), repos(drawn(model, 120, 24)));
    }

    @Test
    void aRepositoryNotPushedToForAYearCostsNoCall() {
        AppModel model = loading();
        Instant now = Instant.now(TestClock.FIXED);
        list(model, listing(2, Map.of(), now.minus(RowCommits.YEAR).minusSeconds(1)));
        assertEquals(List.of(), drawn(model, 120, 24));

        list(model, listing(2, Map.of(), now.minus(RowCommits.YEAR).plusSeconds(1)));
        assertEquals(2, drawn(model, 120, 24).size());
    }

    @Test
    void theAnswerMovesNothingOnTheRow() {
        AppModel model = loading();
        list(model, listing(3, Map.of(FIRST, new RepoFlags(true, false)), PUSHED));
        List<Effect.LoadRowCommits> loads = drawn(model, 120, 24);
        List<String> before = frame(model, 120, 24).lines().toList();
        answer(model, loads, READY);
        List<String> after = frame(model, 120, 24).lines().toList();

        assertEquals(before.size(), after.size());
        for (int row = 0; row < before.size(); row++) {
            assertEquals(before.get(row), after.get(row).replaceAll("[▁▂▃▄▅▆▇█↑↓→]", " "));
        }
        assertFalse(before.equals(after));
    }

    @Test
    void aRefreshKeepsTheGraphsAndAsksAgainOnceTheListIsBack() {
        AppModel model = listed(2);
        answer(model, drawn(model, 120, 24), READY);
        model.update(Command.REFRESH);
        assertEquals(List.of(), drawn(model, 120, 24));

        Instant later = PUSHED.plusSeconds(60);
        list(model, listing(2, Map.of(), later));
        List<Effect.LoadRowCommits> again = drawn(model, 120, 24);

        assertEquals(2, again.size());
        assertEquals(Optional.of(later), again.getFirst().pushed());
        answer(model, again, new Read.NotReady());
        assertTrue(model.state().picker().commits().year(FIRST).isPresent(), "the old graph stays");
        assertEquals(List.of(), drawn(model, 120, 24), "not ready waits for the next refresh");
    }

    @Test
    void theRateLimitStopsEveryReadUntilTheNextRefresh() {
        AppModel model = listed(60);
        List<Effect.LoadRowCommits> loads = drawn(model, 120, 24);

        model.onRowCommitsLimited(FIRST, loads.getFirst().requestId());

        loads.forEach(load -> assertFalse(model.wantsRowCommits(load.repo(), load.requestId())));
        model.update(Command.END);
        assertEquals(List.of(), drawn(model, 120, 24));
        model.update(Command.REFRESH);
        list(model, listing(60, Map.of(), PUSHED));
        assertFalse(drawn(model, 120, 24).isEmpty());
    }

    @Test
    void theArrowComparesTheLastQuarterWithTheOneBefore() {
        assertEquals("↑", arrow(10, 13));
        assertEquals("→", arrow(12, 15));
        assertEquals("→", arrow(12, 9));
        assertEquals("↓", arrow(12, 8));
        assertEquals("↑", arrow(0, 1));
        assertEquals("↓", arrow(1, 0));
        assertEquals(" ", arrow(0, 0));
        assertEquals(" ", AppView.arrow(new int[0]));
    }

    /** The arrow of a year whose last two quarters have these commits, each in its first week. */
    private static String arrow(int before, int last) {
        int[] weeks = new int[52];
        weeks[25] = 100;
        weeks[26] = before;
        weeks[39] = last;
        return AppView.arrow(weeks);
    }
}
