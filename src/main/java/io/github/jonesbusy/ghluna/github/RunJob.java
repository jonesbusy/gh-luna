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

    /** One step of a job. */
    public record Step(int number, String name, Check.Outcome outcome, String state, Optional<Duration> took) {}

    /** How long it ran, once it finished. */
    public Optional<Duration> took() {
        return outcome == Check.Outcome.PENDING ? Optional.empty() : Check.between(startedAt, completedAt);
    }
}
