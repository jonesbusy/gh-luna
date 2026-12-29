package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/** Copilot's work on GitHub on the agents screen: no folder, no process and no tab, with a link to the pull request. */
public record CloudRow(long id, CloudRun run) implements AgentRow {

    /** What it runs as, in full: the coding agent and the reviewer are not the same. */
    public String place() {
        if (review()) {
            return "Copilot review";
        }
        return originKnown() ? "Copilot cloud" : "Copilot task";
    }

    /** GitHub lists a synced Copilot CLI session as a task too: only a branch or a pull request shows the coding agent. */
    boolean originKnown() {
        return review() || run.pull().isPresent() || run.branch().isPresent();
    }

    boolean followUp() {
        return !review()
                && run.pull()
                        .filter(pull -> pull.codingAgent()
                                && pull.state().equals("open")
                                && run.repo().filter(pull.ref().repo()::equals).isPresent())
                        .isPresent();
    }

    /** Whether x can stop it: the coding agent's workflow run is found by its branch. */
    boolean stoppable() {
        return !review() && running() && run.repo().isPresent() && run.branch().isPresent();
    }

    /** Whether removing it deletes it on GitHub: a review belongs to its pull request and only leaves the list. */
    boolean deletable() {
        return !review();
    }

    public boolean review() {
        return run.kind() == CloudRun.Kind.REVIEW;
    }

    @Override
    public AgentQuestion.Status status() {
        return status(run.state());
    }

    static AgentQuestion.Status status(CloudRun.State state) {
        return switch (state) {
            case QUEUED -> AgentQuestion.Status.STARTING;
            case IN_PROGRESS -> AgentQuestion.Status.WORKING;
            case WAITING_FOR_USER -> AgentQuestion.Status.NEEDS_YOU;
            case IDLE, COMPLETED -> AgentQuestion.Status.DONE;
            case FAILED, TIMED_OUT -> AgentQuestion.Status.FAILED;
            case CANCELLED, UNKNOWN -> AgentQuestion.Status.STOPPED;
        };
    }

    @Override
    public String stateWord() {
        return word(run.state());
    }

    static String word(CloudRun.State state) {
        return switch (state) {
            case QUEUED -> "queued";
            case IDLE -> "idle";
            case TIMED_OUT -> "timed out";
            case CANCELLED -> "cancelled";
            case UNKNOWN -> "unknown";
            default -> status(state).word();
        };
    }

    @Override
    public boolean running() {
        return run.state() == CloudRun.State.QUEUED || run.state() == CloudRun.State.IN_PROGRESS;
    }

    @Override
    public boolean needsYou() {
        return run.state() == CloudRun.State.WAITING_FOR_USER;
    }

    @Override
    public boolean removable() {
        return !running();
    }

    @Override
    public boolean in(RepoRef wanted) {
        return run.repo().filter(wanted::equals).isPresent();
    }

    @Override
    public String subject() {
        return run.repo().map(RepoRef::fullName).orElse("no repository");
    }

    @Override
    public String agentName() {
        return "✦ Copilot";
    }

    @Override
    public String mode() {
        if (review()) {
            return "review";
        }
        return originKnown() ? "cloud" : "task";
    }

    @Override
    public Optional<ItemRef> about() {
        return run.pull().map(CloudRun.Pull::ref);
    }

    @Override
    public String title() {
        String title = run.title().strip().lines().findFirst().orElse("");
        return title.isEmpty() ? "(no title)" : title;
    }

    /** The title after the number of its pull request. */
    public String firstLine() {
        return about().map(pull -> "#" + pull.number() + " ").orElse("") + title();
    }

    @Override
    public long age() {
        return run.created().toEpochMilli();
    }
}
