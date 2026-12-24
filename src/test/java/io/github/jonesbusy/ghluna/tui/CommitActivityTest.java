package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.ActivityClient.Read;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.Activity.Period;
import io.github.jonesbusy.ghluna.repo.Activity.Person;
import io.github.jonesbusy.ghluna.repo.Activity.Week;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The key I on the overview: the commits over time and the top committers. */
class CommitActivityTest {

    private static final AppView VIEW =
            new AppView(Theme.detect(Map.of("NO_COLOR", "1")::get), "1.2.3", TestClock.FIXED);

    /** The week of {@link TestClock#NOW}, a Saturday. */
    private static final LocalDate THIS_WEEK = LocalDate.of(2026, 12, 6);

    private static final List<String> NAMES = List.of(
            "alice", "bob", "carol-with-a-long-login", "dependabot[bot]", "erin", "frank", "grace", "heidi", "ivan");

    /** {@code weeks} weeks up to now, by {@code people} people: the first commits most, the last only long ago. */
    private static Activity history(int weeks, int people, boolean cut) {
        List<Person> all = new ArrayList<>();
        int[] totals = new int[weeks];
        for (int person = 0; person < people; person++) {
            String name = person < NAMES.size() ? NAMES.get(person) : "person" + person;
            List<Week> own = new ArrayList<>();
            for (int week = 0; week < weeks; week++) {
                boolean longAgo = person == people - 1 && people > 3 && week > weeks - 60;
                int commits = longAgo || week % 9 == 4 ? 0 : (week * week + 7 * week) % 23 / (person + 1);
                if (commits > 0) {
                    own.add(new Week(THIS_WEEK.minusWeeks(weeks - 1 - week), commits));
                    totals[week] += commits;
                }
            }
            all.add(new Person(name, Optional.of(name), own));
        }
        List<Week> sums = IntStream.range(0, weeks)
                .mapToObj(week -> new Week(THIS_WEEK.minusWeeks(weeks - 1 - week), totals[week]))
                .toList();
        return new Activity(sums, all, cut);
    }

    private static AppModel opened() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertInstanceOf(Effect.LoadCommitActivity.class, press(model, Command.ASSIGNEES));
        return model;
    }

    private static AppModel answered(Activity history) {
        AppModel model = opened();
        model.onCommitActivity(popup(model).requestId(), new Read.Ready(history));
        return model;
    }

    private static Effect press(AppModel model, Command command) {
        return model.update(command, 10, 80, 24);
    }

    private static RepoPopup.CommitActivity popup(AppModel model) {
        return assertInstanceOf(
                RepoPopup.CommitActivity.class,
                model.state().open().work().popup().orElseThrow());
    }

    private static String frame(AppModel model, int width, int height) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), width, height), width, height));
    }

    @Test
    void frames() throws IOException {
        AppModel model = answered(history(120, 22, false));
        ScreensGoldenTest.assertGolden("activity-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("activity-120x40.txt", model, 120, 40);
        ScreensGoldenTest.assertGolden("activity-60x24.txt", model, 60, 24);
        ScreensGoldenTest.assertGolden("activity-60x16.txt", model, 60, 16);
        press(model, Command.END);
        ScreensGoldenTest.assertGolden("activity-scrolled-80x24.txt", model, 80, 24);
        press(model, Command.NEXT_TAB);
        ScreensGoldenTest.assertGolden("activity-all-80x24.txt", model, 80, 24);
        press(model, Command.NEXT_TAB);
        ScreensGoldenTest.assertGolden("activity-week-80x24.txt", model, 80, 24);
        press(model, Command.NEXT_TAB);
        ScreensGoldenTest.assertGolden("activity-month-80x24.txt", model, 80, 24);
    }

    @Test
    void framesOfAFewPeopleAndOfGitHubsLimit() throws IOException {
        ScreensGoldenTest.assertGolden("activity-few-80x24.txt", answered(history(3, 2, false)), 80, 24);
        AppModel cut = answered(history(120, Activity.CONTRIBUTOR_LIMIT, true));
        ScreensGoldenTest.assertGolden("activity-cut-80x24.txt", cut, 80, 24);
        ScreensGoldenTest.assertGolden("activity-cut-60x16.txt", cut, 60, 16);
    }

    @Test
    void framesWithoutFigures() throws IOException {
        AppModel model = opened();
        ScreensGoldenTest.assertGolden("activity-loading-80x24.txt", model, 80, 24);
        model.onCommitActivity(popup(model).requestId(), new Read.NotReady());
        ScreensGoldenTest.assertGolden("activity-not-ready-80x24.txt", model, 80, 24);
        press(model, Command.REFRESH);
        model.onCommitActivityFailure(popup(model).requestId(), "GitHub answered 500");
        ScreensGoldenTest.assertGolden("activity-failed-80x24.txt", model, 80, 24);
        ScreensGoldenTest.assertGolden("activity-empty-80x24.txt", answered(Activity.EMPTY), 80, 24);
    }

    @Test
    void aPeriodWithoutACommitSaysSo() {
        Person alice = new Person("alice", Optional.empty(), List.of(new Week(THIS_WEEK.minusWeeks(70), 5)));
        AppModel model = answered(new Activity(alice.weeks(), List.of(alice), false));

        assertTrue(frame(model, 80, 24).contains("No commit in the last year"), frame(model, 80, 24));
        press(model, Command.NEXT_TAB);
        assertTrue(frame(model, 80, 24).contains("5 commits in all, credited to 1 person"), frame(model, 80, 24));
    }

    @Test
    void anotherPeriodAsksGitHubForNothingAndStartsFromTheFirstPerson() {
        AppModel model = answered(history(120, 22, false));
        press(model, Command.MOVE_DOWN);
        assertEquals(1, popup(model).scroll());

        assertEquals(Effect.NONE, press(model, Command.NEXT_TAB));

        assertEquals(Period.ALL, popup(model).period());
        assertEquals(0, popup(model).scroll());
        press(model, Command.PREVIOUS_TAB);
        press(model, Command.PREVIOUS_TAB);
        assertEquals(Period.LAST_MONTH, popup(model).period());
    }

    @Test
    void thePopupKeepsItsHeightFromOnePeriodToTheNext() {
        for (int people : List.of(2, 22)) {
            AppModel model = answered(history(120, people, false));
            for (int height : List.of(16, 24, 40)) {
                List<Long> bottoms = new ArrayList<>();
                for (Period _ : Period.values()) {
                    press(model, Command.NEXT_TAB);
                    bottoms.add(frame(model, 80, height)
                            .lines()
                            .takeWhile(row -> !row.contains("tab period"))
                            .count());
                }
                assertEquals(
                        1, bottoms.stream().distinct().count(), people + " people, " + height + " rows: " + bottoms);
            }
        }
    }

    @Test
    void theArrowsStopAtTheLastPerson() {
        AppModel model = answered(history(120, 22, false));
        press(model, Command.END);
        int last = popup(model).scroll();
        press(model, Command.MOVE_DOWN);
        assertEquals(last, popup(model).scroll());
        press(model, Command.MOVE_UP);
        assertEquals(last - 1, popup(model).scroll());
        press(model, Command.HOME);
        press(model, Command.MOVE_UP);
        assertEquals(0, popup(model).scroll());
    }

    @Test
    void aRefreshKeepsTheFiguresUntilTheAnswerAndThroughAFailure() {
        AppModel model = answered(history(120, 3, false));
        Optional<RepoPopup.CommitActivity.Figures> before = popup(model).figures();

        Effect.LoadCommitActivity again =
                assertInstanceOf(Effect.LoadCommitActivity.class, press(model, Command.REFRESH));
        assertEquals(before, popup(model).figures());
        assertEquals(Effect.NONE, press(model, Command.REFRESH), "one read at a time");

        model.onCommitActivityFailure(again.requestId(), "GitHub answered 500");
        assertEquals(before, popup(model).figures());
        assertTrue(frame(model, 80, 24).contains("GitHub answered 500"));

        press(model, Command.REFRESH);
        model.onCommitActivity(popup(model).requestId(), new Read.NotReady());
        assertEquals(before, popup(model).figures());
        assertTrue(frame(model, 80, 24).contains("not ready yet"));
    }

    @Test
    void closingThePopupStopsTheWaitAndDropsALateAnswer() {
        AppModel model = opened();
        long id = popup(model).requestId();
        assertTrue(model.wantsCount(id));

        press(model, Command.CLOSE_OVERLAY);

        assertFalse(model.wantsCount(id));
        assertTrue(model.state().open().work().popup().isEmpty());
        press(model, Command.ASSIGNEES);
        model.onCommitActivity(id, new Read.Ready(history(3, 2, false)));
        assertTrue(popup(model).figures().isEmpty());
        press(model, Command.ASSIGNEES);
        assertTrue(model.state().open().work().popup().isEmpty(), "I closes it as well");
    }

    @Test
    void iOnTheOtherTabsOpensNothing() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        press(model, Command.TAB_ACTIONS);

        press(model, Command.ASSIGNEES);

        assertTrue(model.state().open().work().popup().isEmpty());
    }

    @Test
    void theHintsNameTheKeys() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("I", "activity")));

        press(model, Command.ASSIGNEES);

        assertEquals(KeyMap.COMMIT_ACTIVITY_HINTS, AppView.hintsFor(model.state()));
    }

    @Test
    void oneCommitIsNeverDrawnAsNone() {
        assertEquals("▏", AppView.bar(1, 100_000, 20));
        assertEquals("██████████", AppView.bar(50, 100, 20));
        assertEquals("▌", AppView.bar(1, 2, 1));
    }

    @Test
    void theDatesUnderTheBarsStayApart() {
        LocalDate start = LocalDate.of(2026, 1, 4);
        List<LocalDate> year = IntStream.range(0, 52).mapToObj(start::plusWeeks).toList();

        assertEquals("2026-01          2026-05           2026-09", AppView.barDates(year, 1));
        assertEquals("01-04     01-11     01-18", AppView.barDates(year.subList(0, 3), 10));
    }
}
