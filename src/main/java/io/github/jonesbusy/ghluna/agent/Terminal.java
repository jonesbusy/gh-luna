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

    /** Reuse a live tab for the same agent and session, or start one with the supplied arguments. */
    Started start(
            AgentKind kind,
            Path folder,
            String session,
            List<String> arguments,
            String title,
            Map<String, String> environment,
            boolean focus,
            Optional<String> owner)
            throws IOException;

    /**
     * Wait for an agent that names its own conversations to show one: {@code session}, or a new one. The answer keeps it
     * in {@link Tab#thread}. Close the tab when none shows.
     */
    Tab shown(Tab tab, Optional<String> session) throws IOException;

    /** Only agents with a Luna token are candidates for recovery. */
    Map<Tab, Tab.Look> owned() throws IOException;

    /** Refuse cleanup while a pane still refers to the task. */
    void requireAbsent(String owner, Path folder) throws IOException;

    /** Submit once. Only the agent's record can confirm delivery. */
    Tab.Sent prompt(Tab tab, String text) throws IOException;

    Tab.Look look(Tab tab) throws IOException;

    /** Interrupt the answer while keeping the conversation open. */
    void stop(Tab tab, AgentKind kind) throws IOException;

    boolean focus(Tab tab) throws IOException;

    /** Leave a replacement tab alone and return false if the original is gone. */
    boolean close(Tab tab) throws IOException;
}
