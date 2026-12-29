package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Work of Copilot on GitHub's side, as GitHub lists it: gh-luna started no process for it and has no folder of it.
 *
 * @param id the task's id, or the pull request of a review: its last request is the one listed
 * @param repo empty for a task about no repository, or one whose name the token cannot read
 * @param branch the branch it works on, when GitHub names one of its own
 * @param pull the pull request it opened or reviews, when GitHub says which
 * @param url its page on GitHub: the pull request for a review not given
 */
public record CloudRun(
        Kind kind,
        String id,
        Optional<RepoRef> repo,
        String title,
        State state,
        Instant created,
        Instant updated,
        Optional<String> branch,
        Optional<Pull> pull,
        String url) {

    /** The coding agent and the reviewer are distinct: GitHub lists the first as tasks, the second on pull requests. */
    public enum Kind {
        TASK,
        REVIEW
    }

    public enum State {
        QUEUED,
        IN_PROGRESS,
        WAITING_FOR_USER,
        IDLE,
        COMPLETED,
        FAILED,
        TIMED_OUT,
        CANCELLED,
        /** A state GitHub added since. */
        UNKNOWN;

        static State of(String name) {
            for (State state : values()) {
                if (state.name().equalsIgnoreCase(name)) {
                    return state;
                }
            }
            return UNKNOWN;
        }
    }

    /**
     * Its review is apart from the state of the task: a task that is done can leave a draft nobody is asked to review.
     *
     * @param state as GitHub writes it, in lower case: {@code open}, {@code closed} or {@code merged}
     * @param review {@code UNKNOWN} when the read that found it does not give the decision
     */
    public record Pull(
            ItemRef ref, String title, String state, boolean draft, ReviewDecision review, boolean codingAgent) {}

    public CloudRun {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(state, "state");
    }

    /** What tells it from any other, a task and a review included. */
    public String key() {
        return kind.name() + ":" + id;
    }
}
