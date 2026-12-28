package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.repo.RepoRef;

/** Copilot's work on GitHub on the agents screen: no folder, no process and no tab, so gh-luna only shows it. */
public record CloudRow(long id, CloudRun run) implements AgentRow {

    /** What it runs as, in full: the coding agent and the reviewer are not the same. */
    public String place() {
        return review() ? "Copilot review" : "Copilot cloud";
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
    public String subject() {
        return run.repo().map(RepoRef::fullName).orElse("no repository");
    }

    @Override
    public String agentName() {
        return review() ? "✦ review" : "✦ cloud";
    }

    @Override
    public String firstLine() {
        String number = run.pull().map(pull -> "#" + pull.ref().number() + " ").orElse("");
        String title = run.title().strip().lines().findFirst().orElse("");
        return number + (title.isEmpty() ? "(no title)" : title);
    }

    @Override
    public long age() {
        return run.created().toEpochMilli();
    }
}
