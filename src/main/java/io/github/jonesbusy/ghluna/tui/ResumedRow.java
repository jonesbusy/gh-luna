package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/**
 * An agent the user resumed in the worktree of a Write task, on the agents screen. gh-luna has no conversation of it to
 * show: Enter goes to its pane, and nothing here acts on it.
 */
public record ResumedRow(long id, ResumedAgent agent) implements AgentRow {

    @Override
    public AgentQuestion.Status status() {
        return AgentQuestion.Status.of(agent.pane().look());
    }

    @Override
    public String stateWord() {
        return status().word();
    }

    @Override
    public boolean running() {
        return agent.pane().look().busy();
    }

    @Override
    public boolean needsYou() {
        return status() == AgentQuestion.Status.NEEDS_YOU;
    }

    @Override
    public boolean removable() {
        return false;
    }

    @Override
    public String subject() {
        return agent.repo().fullName();
    }

    @Override
    public boolean in(RepoRef repo) {
        return agent.repo().equals(repo);
    }

    @Override
    public String agentName() {
        return agent.pane().kind().title();
    }

    @Override
    public String mode() {
        return "by you";
    }

    @Override
    public Optional<ItemRef> about() {
        return Optional.empty();
    }

    @Override
    public String title() {
        String title = agent.pane().title().strip();
        return title.isEmpty() ? place() : title;
    }

    /** The branch it works on, or the name of its worktree when git gives none. */
    String place() {
        return agent.branch().orElseGet(() -> agent.worktree().getFileName().toString());
    }

    @Override
    public long age() {
        return id;
    }
}
