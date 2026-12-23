package io.github.jonesbusy.ghluna.repo;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The commits of a repository by week, and by person, whatever read them: GitHub's statistics today, a clone later. A
 * week is the Sunday it starts on, in UTC, as GitHub counts them.
 *
 * <p>{@code stats/contributors} leaves out merge commits, while {@code stats/participation} counts them, so the totals
 * of the whole history can differ from the totals of the last year. A person may have no GitHub login (a git author
 * from a clone): {@link Person#login()} is then empty.
 *
 * <p>The periods are counted back from a day the caller gives, so the same activity answers the same way for that day.
 *
 * @param weeks the commits of each week, oldest first; empty when none was read
 * @param people the contributors and their commits by week; empty when only the weeks were read
 * @param contributorsCut whether GitHub returned the maximum of {@link #CONTRIBUTOR_LIMIT} contributors, so some are
 *     left out
 */
public record Activity(List<Week> weeks, List<Person> people, boolean contributorsCut) {

    /** The most contributors GitHub returns in {@code stats/contributors}. */
    public static final int CONTRIBUTOR_LIMIT = 100;

    /** The activity of a repository with no commit yet. */
    public static final Activity EMPTY = new Activity(List.of(), List.of(), false);

    public Activity {
        weeks = List.copyOf(weeks);
        people = List.copyOf(people);
    }

    /** A period counted back from the day given. {@link #ALL} takes every week read. */
    public enum Period {
        LAST_WEEK,
        LAST_MONTH,
        LAST_YEAR,
        ALL;

        /** The first day a week must start on to count, or empty for every week. */
        Optional<LocalDate> since(LocalDate today) {
            return switch (this) {
                case LAST_WEEK -> Optional.of(today.minusWeeks(1));
                case LAST_MONTH -> Optional.of(today.minusMonths(1));
                case LAST_YEAR -> Optional.of(today.minusYears(1));
                case ALL -> Optional.empty();
            };
        }
    }

    /**
     * The commits of one week.
     *
     * @param start the Sunday the week starts on, in UTC
     * @param commits the commits authored that week
     */
    public record Week(LocalDate start, int commits) {}

    /**
     * A contributor and their commits by week, only the weeks with commits.
     *
     * @param name what the contributor is shown as: the login, or a git author's name
     * @param login the GitHub login, empty for a git author with none
     * @param weeks the weeks with commits, oldest first
     */
    public record Person(String name, Optional<String> login, List<Week> weeks) {

        public Person {
            weeks = List.copyOf(weeks);
        }

        /** The commits this person made in the period. */
        public int commits(Period period, LocalDate today) {
            return inPeriod(weeks, period, today).stream()
                    .mapToInt(Week::commits)
                    .sum();
        }
    }

    /**
     * A contributor with their commits in a period.
     *
     * @param person the contributor
     * @param commits their commits in the period
     */
    public record Ranked(Person person, int commits) {}

    /** The commits of the period: every week of it, zero weeks included. */
    public int commits(Period period, LocalDate today) {
        return inPeriod(weeks, period, today).stream().mapToInt(Week::commits).sum();
    }

    /**
     * The week with the most commits in the period. When several tie, the oldest one; empty when no week has a commit.
     */
    public Optional<Week> busiest(Period period, LocalDate today) {
        Week best = null;
        for (Week week : inPeriod(weeks, period, today)) {
            if (week.commits() > 0 && (best == null || week.commits() > best.commits())) {
                best = week;
            }
        }
        return Optional.ofNullable(best);
    }

    /**
     * The contributors who committed in the period, the most commits first, ties by name. Those with none are left out.
     */
    public List<Ranked> ranking(Period period, LocalDate today) {
        return people.stream()
                .map(person -> new Ranked(person, person.commits(period, today)))
                .filter(ranked -> ranked.commits() > 0)
                .sorted(Comparator.comparingInt(Ranked::commits)
                        .reversed()
                        .thenComparing(ranked -> ranked.person().name()))
                .toList();
    }

    private static List<Week> inPeriod(List<Week> weeks, Period period, LocalDate today) {
        Optional<LocalDate> since = period.since(today);
        return weeks.stream()
                .filter(week -> since.map(day -> !week.start().isBefore(day)).orElse(true))
                .toList();
    }
}
