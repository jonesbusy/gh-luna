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
 * @param headRepo the repository its code comes from, {@code owner/name}: a fork for a pull request from one, empty
 *     when GitHub did not say
 * @param sha the commit it ran on, empty when GitHub did not say
 * @param path the file of its workflow, empty when GitHub did not say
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
        String url,
        String headRepo,
        String sha,
        String path) {

    public WorkflowRun {
        headRepo = headRepo == null ? "" : headRepo;
        sha = sha == null ? "" : sha;
        path = path == null ? "" : path;
    }

    /** A run whose code comes from the repository itself, or from a repository GitHub did not name. */
    public WorkflowRun(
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
        this(
                id,
                workflowId,
                workflow,
                title,
                number,
                attempt,
                branch,
                event,
                actor,
                outcome,
                state,
                startedAt,
                updatedAt,
                url,
                "",
                "",
                "");
    }

    /**
     * Whether the run waits for a maintainer to approve it, as GitHub holds a run from a fork whose author is new to
     * the repository. It has no job and no check run until then.
     */
    public boolean awaitsApproval() {
        return ACTION_REQUIRED.equals(state);
    }

    /** {@link Check#stateWord} of a run GitHub holds for approval. */
    static final String ACTION_REQUIRED = "action required";

    /** The commit as GitHub abbreviates it. */
    public String shortSha() {
        return sha.substring(0, Math.min(7, sha.length()));
    }

    /** How long it took, once it finished. */
    public Optional<Duration> took() {
        return outcome == Check.Outcome.PENDING ? Optional.empty() : Check.between(startedAt, updatedAt);
    }
}
