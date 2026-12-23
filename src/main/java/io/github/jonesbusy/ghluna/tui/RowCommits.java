package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The commits of the last year of the repositories in the list, one read per repository, for the trend on the rows on screen only.
 * What was read is kept as long as gh-luna runs, so a row that comes back on screen shows its trend at once.
 *
 * @param answers what GitHub answered, by repository
 * @param reading the reads still running
 * @param limited GitHub's rate limit is spent or nearly: nothing more is read until the list is refreshed
 */
public record RowCommits(Map<RepoRef, Answer> answers, Map<RepoRef, Reading> reading, boolean limited) {

    public static final RowCommits NONE = new RowCommits(Map.of(), Map.of(), false);

    /** GitHub's 52 weeks, and one more as it counts them from a Sunday. */
    static final Duration YEAR = Duration.ofDays(53 * 7);

    /**
     * One answer.
     *
     * @param year the commits, or empty when GitHub gave none: it was still counting them, or refused
     * @param pushed the repository's last push when it was asked: another one means other commits
     * @param stale the list was refreshed since: it is asked again, and shows meanwhile
     */
    public record Answer(Optional<Activity> year, Optional<Instant> pushed, boolean stale) {}

    /** A read under way, for the repository as it was last {@code pushed}. */
    public record Reading(long requestId, Optional<Instant> pushed) {}

    public RowCommits {
        answers = Map.copyOf(answers);
        reading = Map.copyOf(reading);
    }

    Optional<Activity> year(RepoRef repo) {
        return Optional.ofNullable(answers.get(repo)).flatMap(Answer::year);
    }

    /** Whether {@code repo} must be asked for: never answered, pushed to since, or refreshed. */
    boolean due(RepoRef repo, Optional<Instant> pushed) {
        if (limited || reading.containsKey(repo)) {
            return false;
        }
        Answer answer = answers.get(repo);
        return answer == null || answer.stale() || !answer.pushed().equals(pushed);
    }

    RowCommits stale() {
        Map<RepoRef, Answer> next = new HashMap<>();
        answers.forEach((repo, answer) -> next.put(repo, new Answer(answer.year(), answer.pushed(), true)));
        return new RowCommits(next, reading, false);
    }

    /** Without the reads of the repositories that left the screen. */
    RowCommits onlyReading(Set<RepoRef> shown) {
        if (shown.containsAll(reading.keySet())) {
            return this;
        }
        Map<RepoRef, Reading> next = new HashMap<>(reading);
        next.keySet().retainAll(shown);
        return new RowCommits(answers, next, limited);
    }

    RowCommits requesting(Map<RepoRef, Reading> more) {
        Map<RepoRef, Reading> next = new HashMap<>(reading);
        next.putAll(more);
        return new RowCommits(answers, next, limited);
    }

    boolean waitsFor(RepoRef repo, long requestId) {
        Reading read = reading.get(repo);
        return read != null && read.requestId() == requestId;
    }

    RowCommits answered(RepoRef repo, ActivityClient.Read read) {
        return ended(
                repo,
                read instanceof ActivityClient.Read.Ready ready ? Optional.of(ready.activity()) : Optional.empty());
    }

    RowCommits failed(RepoRef repo) {
        return ended(repo, Optional.empty());
    }

    /** The end of the read of {@code repo}: without commits, the trend it had stays. */
    private RowCommits ended(RepoRef repo, Optional<Activity> year) {
        Map<RepoRef, Reading> left = new HashMap<>(reading);
        Reading read = left.remove(repo);
        Map<RepoRef, Answer> next = new HashMap<>(answers);
        next.put(repo, new Answer(year.or(() -> year(repo)), read.pushed(), false));
        return new RowCommits(next, left, limited);
    }

    /** GitHub answers no more of these: the reads under way are dropped too. */
    RowCommits stopped() {
        return new RowCommits(answers, Map.of(), true);
    }
}
