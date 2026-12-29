package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

/** Interactive agent tabs. Agents checks trust and prepares the command and environment before launch. */
interface Terminal {
    @FunctionalInterface
    interface Factory {
        Terminal connect(String path, boolean windows, Function<String, String> environment) throws IOException;
    }

    /** A running agent may still be waiting for the user before it accepts a prompt. */
    record Started(Tab tab, boolean ready) {}

    /**
     * Reuse a live tab for the same agent and session, or start one with the supplied arguments. The tab of a write task
     * opens in a workspace of its own, on its worktree.
     *
     * @param resume the thread Codex is asked to show, kept with {@code owner} until it does
     */
    Started start(
            AgentKind kind,
            Path folder,
            String session,
            List<String> arguments,
            String title,
            Map<String, String> environment,
            boolean focus,
            Optional<PaneIdentity> owner,
            Optional<String> resume)
            throws IOException;

    /**
     * Bind the Codex thread once visible. A live startup dialog leaves a focusable tab for the watcher.
     */
    Tab shown(Tab tab, Optional<String> session) throws IOException;

    /** Only agents with a Luna token are candidates for recovery. */
    List<AgentTasks.Recovered> owned() throws IOException;

    /** The panes with an agent gh-luna knows that {@link #owned} leaves out. */
    List<ResumedAgent.Pane> unowned() throws IOException;

    /** Move the focus to a pane that is not gh-luna's; false when it is gone. */
    boolean focus(ResumedAgent.Pane pane) throws IOException;

    /** Submit once. Only the agent's record can confirm delivery. Throw only when nothing was submitted. */
    Tab.Sent prompt(Tab tab, String text) throws IOException;

    Tab.Look look(Tab tab) throws IOException;

    /** Interrupt the answer while keeping the conversation open. */
    void stop(Tab tab, AgentKind kind) throws IOException;

    boolean focus(Tab tab) throws IOException;

    /** Leave a replacement tab alone and return false if the original is gone. */
    boolean close(Tab tab) throws IOException;

    /** What became of a worktree asked to go. */
    enum Removal {
        REMOVED,
        /** No workspace is open on it: nothing was done. */
        NOT_OPEN,
        /** Refused without {@code force}: it holds work that no commit has. Nothing was done. */
        DIRTY
    }

    /**
     * Remove the worktree {@code checkout} with the workspace open on it, and every tab there. Its branch stays. Throw
     * when an agent is active in the workspace, or gh-luna runs there.
     */
    Removal removeWorktree(Path checkout, boolean force) throws IOException;

    /** Close the workspace still open on a worktree that is gone, never the one gh-luna runs in. */
    void closeWorkspace(Path checkout) throws IOException;
}
