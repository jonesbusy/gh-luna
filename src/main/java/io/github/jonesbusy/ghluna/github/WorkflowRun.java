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
 * @param origin whose code it runs, which decides how a held run is approved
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
        String path,
        Origin origin) {

    /** Where the code of a run comes from. */
    public enum Origin {
        /** Another repository, or GitHub did not say. */
        FORK,
        /** A branch of the repository itself. */
        REPOSITORY,
        /** A branch of the repository itself, its head commit written by Copilot cloud agent. */
        COPILOT
    }

    public WorkflowRun {
        headRepo = headRepo == null ? "" : headRepo;
        sha = sha == null ? "" : sha;
        path = path == null ? "" : path;
    }

    /** Whether its code comes from another repository, as far as GitHub said. */
    public boolean fromFork() {
        return origin == Origin.FORK;
    }

    /**
     * Whether the run waits for a maintainer to approve it, as GitHub holds a run from a fork whose author is new to
     * the repository, or one of Copilot cloud agent. It has no job and no check run until then.
     */
    public boolean awaitsApproval() {
        return ACTION_REQUIRED.equals(state);
    }

    /** {@link Check#stateWord} of a run GitHub holds for approval. */
    static final String ACTION_REQUIRED = "action required";

    /**
     * The run as GitHub has it once it accepted a re-run: its next attempt, queued. Shown until the run is read again, so
     * the attempt that finished does not stay on screen meanwhile.
     */
    public WorkflowRun queuedAgain() {
        return new WorkflowRun(
                id,
                workflowId,
                workflow,
                title,
                number,
                attempt + 1,
                branch,
                event,
                actor,
                Check.Outcome.PENDING,
                "queued",
                startedAt,
                updatedAt,
                url,
                headRepo,
                sha,
                path,
                origin);
    }

    /** Whether GitHub can still cancel it: it is queued or runs, and no cancel was asked for yet. */
    public boolean cancellable() {
        return outcome == Check.Outcome.PENDING && !cancelling();
    }

    /** Whether GitHub accepted to cancel it and it has not finished yet: GitHub stops its jobs in a few seconds. */
    public boolean cancelling() {
        return outcome == Check.Outcome.PENDING && CANCELLING.equals(state);
    }

    /** This run, said to be cancelling once GitHub accepted to cancel it. */
    public WorkflowRun asCancelling() {
        return new WorkflowRun(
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
                CANCELLING,
                startedAt,
                updatedAt,
                url,
                headRepo,
                sha,
                path,
                origin);
    }

    /**
     * This run read again over {@code before}: the attempt being cancelled stays so until GitHub says it finished, as
     * GitHub still lists it as running for a few seconds after it accepted. A later attempt, a re-run, shows its own
     * state.
     */
    public WorkflowRun after(WorkflowRun before) {
        return before.id == id && before.attempt == attempt && before.cancelling() && outcome == Check.Outcome.PENDING
                ? asCancelling()
                : this;
    }

    /** The state of a run GitHub accepted to cancel, until it finished: GitHub has no word for it. */
    static final String CANCELLING = "cancelling";

    /** The commit as GitHub abbreviates it. */
    public String shortSha() {
        return Commit.shortSha(sha);
    }

    /** How long it took, once it finished. */
    public Optional<Duration> took() {
        return outcome == Check.Outcome.PENDING ? Optional.empty() : Check.between(startedAt, updatedAt);
    }
}
