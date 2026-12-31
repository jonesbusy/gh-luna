package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.ActivityClient.Read;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.Activity.Person;
import io.github.jonesbusy.ghluna.repo.Activity.Week;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Who committed the most in the last year, on the overview. */
class TopCommittersTest {

    private static final AppView VIEW =
            new AppView(Theme.detect(Map.of("NO_COLOR", "1")::get), "1.2.3", TestClock.FIXED);

    /** The week of {@link TestClock#NOW}. */
    private static final LocalDate THIS_WEEK = LocalDate.of(2026, 12, 6);

    private static Person person(String name, int weeksAgo, int commits) {
        return new Person(name, Optional.of(name), List.of(new Week(THIS_WEEK.minusWeeks(weeksAgo), commits)));
    }

    private static Read ready(boolean cut, Person... people) {
        return new Read.Ready(new Activity(
                Stream.of(people).flatMap(one -> one.weeks().stream()).toList(), List.of(people), cut));
    }

    private static final Read PEOPLE = ready(
            false,
            person("retired", 80, 9000),
            person("bob", 3, 250),
            person("alice", 2, 1528),
            person("carol-with-a-long-login", 1, 161),
            person("dependabot[bot]", 1, 116),
            person("erin", 1, 86),
            person("frank", 1, 71));

    private static AppModel opened() {
        return CloneFixtures.insideAClone(CloneFixtures.clean());
    }

    private static AppModel answered(Read read) {
        AppModel model = opened();
        model.onYearCommits(
                model.state().open().work().commits().requestId(),
                new Read.Ready(new Activity(
                        IntStream.range(0, 52)
                                .mapToObj(week -> new Week(THIS_WEEK.minusWeeks(51 - week), week % 9))
                                .toList(),
                        List.of(),
                        false)));
        model.onCommitActivity(committers(model).requestId(), read);
        return model;
    }

    private static TopCommitters committers(AppModel model) {
        return model.state().open().work().committers();
    }

    private static List<Effect.LoadCommitActivity> loads(Effect effect) {
        return effect instanceof Effect.Batch batch
                ? batch.effects().stream().flatMap(each -> loads(each).stream()).toList()
                : effect instanceof Effect.LoadCommitActivity load ? List.of(load) : List.of();
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height));
    }

    /** The line of the frame that names the people, without its borders. */
    private static String top(AppModel model, int width) {
        return frame(model, width, 24)
                .lines()
                .filter(row -> row.startsWith("│ Top "))
                .map(row -> row.substring(1, row.indexOf('│', 1)).strip())
                .findFirst()
                .orElse("");
    }

    @Test
    void frames() throws IOException {
        AppModel model = answered(PEOPLE);
        ScreensGoldenTest.assertGolden("overview-committers-120x24.txt", model, 120, 24);
        ScreensGoldenTest.assertGolden("overview-committers-100x24.txt", model, 100, 24);
        ScreensGoldenTest.assertGolden("overview-committers-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("overview-committers-60x24.txt", model, 60, 24);
        ScreensGoldenTest.assertGolden("overview-committers-60x16.txt", model, 60, 16);
    }

    @Test
    void onlyThoseWhoFitAreNamedAndTheOthersCounted() {
        AppModel model = answered(PEOPLE);

        assertEquals("Top       alice 1,528, bob 250, carol-with-a-long-login 161, 3 more", top(model, 80));
        assertEquals("Top       alice 1,528, bob 250, 4 more", top(model, 60));
    }

    @Test
    void atMostFiveAreNamed() {
        AppModel model = answered(ready(
                false,
                IntStream.range(0, 7).mapToObj(i -> person("p" + i, 1, 10 - i)).toArray(Person[]::new)));

        assertEquals("Top       p0 10, p1 9, p2 8, p3 7, p4 6, 2 more", top(model, 80));
    }

    @Test
    void theOthersAreAtLeastSoManyWhenGitHubCutTheList() {
        AppModel model = answered(ready(
                true,
                IntStream.range(0, 100)
                        .mapToObj(i -> person("p" + i, 1, 200 - i))
                        .toArray(Person[]::new)));

        assertTrue(top(model, 80).endsWith(", 95+ more"), top(model, 80));
    }

    @Test
    void whatStandsForThePeopleWithoutFigures() {
        assertEquals("Top       asking GitHub", top(opened(), 80));
        assertEquals("Top       not ready yet", top(answered(new Read.NotReady()), 80));
        assertEquals("Top       nobody in the last year", top(answered(ready(false, person("old", 80, 5))), 120));

        AppModel failed = opened();
        failed.onCommitActivityFailure(committers(failed).requestId(), "GitHub answered 500");
        assertEquals("Top       ✗ GitHub answered 500", top(failed, 80));

        AppModel gone = CloneFixtures.insideAClone(CloneFixtures.clean(), new RepoInfo.Gone(PullFixtures.GH_LUNA));
        gone.onCommitActivityFailure(committers(gone).requestId(), "Not Found");
        assertEquals("Top       not available", top(gone, 80));
    }

    @Test
    void theAnswerMovesNothingOnScreen() {
        for (int width : List.of(60, 80, 100, 120)) {
            List<String> before = frame(opened(), width, 24).lines().toList();
            List<String> after = frame(answered(PEOPLE), width, 24).lines().toList();
            for (int row = 0; row < before.size(); row++) {
                assertEquals(before.get(row).startsWith("╭"), after.get(row).startsWith("╭"), width + ", row " + row);
            }
        }
    }

    @Test
    void aLowTerminalLosesThePeopleBeforeTheCommits() {
        AppModel model = answered(PEOPLE);
        boolean commitsAlone = false;
        for (int height = 14; height <= 24; height++) {
            String frame = frame(model, 80, height);
            boolean people = frame.contains("│ Top ");
            boolean commits = frame.contains("│ Commits ");
            assertTrue(commits || !people, frame);
            commitsAlone |= commits && !people;
        }
        assertTrue(commitsAlone);
    }

    @Test
    void aRefreshKeepsThePeopleUntilTheAnswer() {
        AppModel model = answered(PEOPLE);
        String before = top(model, 80);

        List<Effect.LoadCommitActivity> loads = loads(model.update(Command.REFRESH));

        assertEquals(1, loads.size());
        assertEquals(before, top(model, 80));
        model.onCommitActivity(loads.getFirst().requestId(), ready(false, person("zoe", 1, 3)));
        assertEquals("Top       zoe 3", top(model, 80));
    }

    @Test
    void anotherTabReadsThemOnlyOnceTheOverviewShows() {
        AppModel model = answered(PEOPLE);
        model.update(Command.TAB_ISSUES);

        assertEquals(List.of(), loads(model.update(Command.REFRESH)));
        assertEquals(1, loads(model.update(Command.TAB_OVERVIEW)).size());
    }

    @Test
    void leavingTheRepositoryStopsTheWaitAndComingBackAsksAgain() {
        AppModel model = opened();
        long id = committers(model).requestId();
        assertTrue(model.wantsCount(id));

        model.update(Command.SHOW_DASHBOARD);

        assertFalse(model.wantsCount(id));
        assertTrue(committers(model).due());
    }

    @Test
    void thePopupAndTheOverviewEachTakeTheirOwnAnswer() {
        AppModel model = opened();
        long overview = committers(model).requestId();
        long popup = loads(model.update(Command.ASSIGNEES)).getFirst().requestId();

        model.onCommitActivity(popup, PEOPLE);
        assertTrue(committers(model).figures().isEmpty());

        model.onCommitActivity(overview, PEOPLE);
        assertEquals(6, committers(model).figures().orElseThrow().everyone());
    }
}
