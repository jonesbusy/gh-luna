package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;

/**
 * An agent in the worktree of a Write task whose pane does not carry gh-luna's identity, such as one the user resumed
 * after a crash. A folder is no proof of who started it, so gh-luna shows it and moves the focus to it, and never
 * writes to it, stops it nor closes it.
 *
 * @param source the clone the worktree belongs to, when git says
 * @param branch the branch checked out in the worktree now, empty on a detached commit or unread
 */
public record ResumedAgent(Pane pane, Path worktree, RepoRef repo, Optional<Path> source, Optional<String> branch) {

    /**
     * A pane of the terminal with an agent and without gh-luna's identity.
     *
     * @param terminal the id of the terminal in it, which is never given again as the pane's id is
     * @param folder where the agent works
     * @param title what the agent calls its conversation, may be empty
     */
    public record Pane(AgentKind kind, String id, String terminal, Path folder, String title, Tab.Look look) {

        public Pane {
            Tab.id(id);
            Tab.id(terminal);
        }

        /** Whether {@code other} is the same pane, however its agent stands now. */
        public boolean same(Pane other) {
            return id.equals(other.id) && terminal.equals(other.terminal);
        }
    }
}
