package io.github.jonesbusy.ghluna.github;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * One check on a commit: a check run or a commit status, reduced to what the screen shows. The constants are in the
 * order the screen lists them: what needs attention first.
 *
 * @param state GitHub's word for where it stands: {@code success}, {@code failure}, {@code in progress}, …
 * @param url where GitHub shows it, empty when it gave none
 * @param jobId the GitHub Actions job behind a check run, whose log gh-luna can read and which it re-runs; empty for
 *     other apps and for commit statuses
 * @param checkRunId the check run, which GitHub can ask its app to run again; empty for a commit status
 * @param took how long it ran, once it finished
 */
public record Check(
        String name,
        Outcome outcome,
        String state,
        String url,
        Optional<Long> jobId,
        Optional<Long> checkRunId,
        Optional<Duration> took) {

    public Check {
        state = state == null ? "" : state;
        url = url == null ? "" : url;
    }

    public Check(String name, Outcome outcome) {
        this(name, outcome, "", "", Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** GitHub's words for a required check that has not reported on the commit yet. */
    public static final String EXPECTED = "expected: waiting for status to be reported";

    /**
     * A check the base branch requires that no check run or status has reported yet: GitHub shows it as "Expected",
     * pending until something reports under its name.
     */
    public static Check expected(String name) {
        return new Check(name, Outcome.PENDING, EXPECTED, "", Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** Whether GitHub can run it again: a check run that finished. A commit status belongs to the service that set it. */
    public boolean rerunnable() {
        return checkRunId.isPresent() && outcome != Outcome.PENDING;
    }

    public enum Outcome {
        FAILING,
        PENDING,
        PASSING,
        NEUTRAL;

        /**
         * Whether the check counts as passed in {@code n/m}: it finished without failing. A neutral, skipped or stale
         * check is no failure, so GitHub's mark stays a tick with it, and the count says the same.
         */
        public boolean passed() {
            return this == PASSING || this == NEUTRAL;
        }

        /**
         * The outcome of a check run, a workflow run, a job or a step: pending until it completes, then what its
         * conclusion says.
         */
        public static Outcome of(String status, String conclusion) {
            if (!"completed".equals(status)) {
                return PENDING;
            }
            return switch (conclusion == null ? "" : conclusion) {
                case "success" -> PASSING;
                case "failure", "timed_out", "cancelled", "action_required", "startup_failure" -> FAILING;
                case "neutral", "skipped", "stale" -> NEUTRAL;
                default -> PENDING;
            };
        }
    }

    /** GitHub's status or conclusion in words: the conclusion once it completed, otherwise the status. */
    public static String stateWord(String status, String conclusion) {
        String word = "completed".equals(status) && conclusion != null && !conclusion.isBlank() ? conclusion : status;
        return word == null ? "" : word.replace('_', ' ');
    }

    /** The time between two moments GitHub reported, when both are known and in order. */
    public static Optional<Duration> between(Instant start, Instant end) {
        if (start == null || end == null || Instant.EPOCH.equals(start) || Instant.EPOCH.equals(end)) {
            return Optional.empty();
        }
        return end.isBefore(start) ? Optional.empty() : Optional.of(Duration.between(start, end));
    }
}
