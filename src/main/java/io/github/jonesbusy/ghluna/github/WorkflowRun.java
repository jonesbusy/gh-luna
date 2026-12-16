package io.github.jonesbusy.ghluna.github;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * One run of a GitHub Actions workflow, as the actions tab lists it.
 *
 * @param workflow the name of the workflow it ran
 * @param title what GitHub shows as the run's title: the commit message or the pull request's title
 * @param number the run number, counted per workflow
 * @param attempt the attempt shown, above 1 once it was re-run
 * @param event what started it: {@code push}, {@code pull_request}, {@code schedule}, …
 * @param state GitHub's status or conclusion in words
 * @param startedAt when the attempt shown started
 * @param updatedAt when GitHub last changed it: its end, once it finished
 */
public record WorkflowRun(
        long id,
        long workflowId,
        String workflow,
        String title,
        int number,
        int attempt,
        String branch,
        String event,
        String actor,
        Check.Outcome outcome,
        String state,
        Instant startedAt,
        Instant updatedAt,
        String url) {

    /** How long it took, once it finished. */
    public Optional<Duration> took() {
        return outcome == Check.Outcome.PENDING ? Optional.empty() : Check.between(startedAt, updatedAt);
    }
}
