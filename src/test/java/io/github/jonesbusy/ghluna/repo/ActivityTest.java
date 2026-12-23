package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.jonesbusy.ghluna.repo.Activity.Period;
import io.github.jonesbusy.ghluna.repo.Activity.Person;
import io.github.jonesbusy.ghluna.repo.Activity.Week;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ActivityTest {

    /** A Wednesday, so the weeks around it start on Sundays. */
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private static final LocalDate SUNDAY = LocalDate.of(2026, 12, 20);

    private static Week week(LocalDate start, int commits) {
        return new Week(start, commits);
    }

    private static Activity sample() {
        List<Week> weeks = List.of(
                week(SUNDAY.minusWeeks(60), 50),
                week(SUNDAY.minusWeeks(20), 9),
                week(SUNDAY.minusWeeks(5), 0),
                week(SUNDAY.minusWeeks(3), 4),
                week(SUNDAY.minusWeeks(2), 4),
                week(SUNDAY.minusWeeks(1), 2),
                week(SUNDAY, 3));
        Person alice =
                new Person("alice", Optional.of("alice"), List.of(week(SUNDAY.minusWeeks(20), 5), week(SUNDAY, 3)));
        Person bob = new Person(
                "bob",
                Optional.empty(),
                List.of(week(SUNDAY.minusWeeks(60), 50), week(SUNDAY.minusWeeks(3), 4), week(SUNDAY.minusWeeks(2), 4)));
        Person carol = new Person("carol", Optional.of("carol"), List.of(week(SUNDAY.minusWeeks(20), 4)));
        return new Activity(weeks, List.of(alice, bob, carol), false);
    }

    @Test
    void totalsCountTheWeeksStartingInEachPeriod() {
        Activity activity = sample();

        assertEquals(3, activity.commits(Period.LAST_WEEK, TODAY));
        assertEquals(13, activity.commits(Period.LAST_MONTH, TODAY));
        assertEquals(22, activity.commits(Period.LAST_YEAR, TODAY));
        assertEquals(72, activity.commits(Period.ALL, TODAY));
    }

    @Test
    void aPeriodWithNoWeekIsZero() {
        assertEquals(0, Activity.EMPTY.commits(Period.ALL, TODAY));
        assertEquals(
                0,
                new Activity(List.of(week(SUNDAY.minusWeeks(60), 50)), List.of(), false)
                        .commits(Period.LAST_YEAR, TODAY));
    }

    @Test
    void theBusiestWeekIsTheOneWithTheMostCommits() {
        Activity activity = sample();

        assertEquals(Optional.of(week(SUNDAY.minusWeeks(60), 50)), activity.busiest(Period.ALL, TODAY));
        assertEquals(Optional.of(week(SUNDAY.minusWeeks(3), 4)), activity.busiest(Period.LAST_MONTH, TODAY));
        assertEquals(Optional.of(week(SUNDAY, 3)), activity.busiest(Period.LAST_WEEK, TODAY));
    }

    @Test
    void aTieGoesToTheOldestWeek() {
        Activity activity = sample();

        assertEquals(Optional.of(week(SUNDAY.minusWeeks(3), 4)), activity.busiest(Period.LAST_MONTH, TODAY));
    }

    @Test
    void noBusiestWeekWithoutACommit() {
        Activity quiet = new Activity(List.of(week(SUNDAY, 0)), List.of(), false);

        assertEquals(Optional.empty(), quiet.busiest(Period.ALL, TODAY));
        assertEquals(Optional.empty(), Activity.EMPTY.busiest(Period.ALL, TODAY));
    }

    @Test
    void peopleAreRankedByCommitsInThePeriod() {
        List<Activity.Ranked> ranking = sample().ranking(Period.ALL, TODAY);

        assertEquals(
                List.of("bob", "alice", "carol"),
                ranking.stream().map(ranked -> ranked.person().name()).toList());
        assertEquals(58, ranking.getFirst().commits());
    }

    @Test
    void theRankingOfAPeriodLeavesOutThoseWithNoCommit() {
        List<Activity.Ranked> ranking = sample().ranking(Period.LAST_MONTH, TODAY);

        assertEquals(
                List.of("bob", "alice"),
                ranking.stream().map(ranked -> ranked.person().name()).toList());
        assertEquals(8, ranking.getFirst().commits());
        assertEquals(3, ranking.getLast().commits());
    }

    @Test
    void equalCommitsAreRankedByName() {
        Activity tied = new Activity(
                List.of(),
                List.of(
                        new Person("zed", Optional.empty(), List.of(week(SUNDAY, 2))),
                        new Person("amy", Optional.empty(), List.of(week(SUNDAY, 2)))),
                false);

        assertEquals(
                List.of("amy", "zed"),
                tied.ranking(Period.ALL, TODAY).stream()
                        .map(ranked -> ranked.person().name())
                        .toList());
    }

    @Test
    void aPersonWithoutLoginKeepsTheirName() {
        Person author = new Person("Ada Lovelace", Optional.empty(), List.of(week(SUNDAY, 1)));

        assertFalse(author.login().isPresent());
        assertEquals(1, author.commits(Period.ALL, TODAY));
        assertFalse(sample().contributorsCut());
    }
}
