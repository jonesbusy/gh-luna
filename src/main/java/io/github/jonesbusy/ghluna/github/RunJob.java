package io.github.jonesbusy.ghluna.github;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One job of a workflow run, with its steps.
 *
 * @param state GitHub's status or conclusion in words
 */
public record RunJob(
        long id,
        String name,
        Check.Outcome outcome,
        String state,
        Instant startedAt,
        Instant completedAt,
        String url,
        List<Step> steps) {

    public RunJob {
        steps = List.copyOf(steps);
    }

    /**
     * One step of a job.
     *
     * @param startedAt to the second, or {@link Instant#EPOCH} when it has not started
     * @param completedAt to the second, or {@link Instant#EPOCH} when it has not finished
     */
    public record Step(
            int number, String name, Check.Outcome outcome, String state, Instant startedAt, Instant completedAt) {

        /** GitHub gives a skipped step a start and an end too. */
        public boolean skipped() {
            return SKIPPED.equals(state);
        }

        /** How long it ran, once it finished. */
        public Optional<Duration> took() {
            return RunJob.took(outcome, state, startedAt, completedAt);
        }
    }

    private static final String SKIPPED = "skipped";

    /** How long it ran, once it finished. */
    public Optional<Duration> took() {
        return took(outcome, state, startedAt, completedAt);
    }

    private static Optional<Duration> took(Check.Outcome outcome, String state, Instant start, Instant end) {
        return outcome == Check.Outcome.PENDING || SKIPPED.equals(state) ? Optional.empty() : Check.between(start, end);
    }
}
