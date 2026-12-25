package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.process.LiveCommand;
import java.util.concurrent.CompletableFuture;

/** An agent at work. Its events went to the consumer it was started with. */
public final class AgentRun {

    private final AgentKind kind;
    private final LiveCommand command;
    private final CompletableFuture<AgentEvent> last;

    AgentRun(AgentKind kind, LiveCommand command, CompletableFuture<AgentEvent> last) {
        this.kind = kind;
        this.command = command;
        this.last = last;
    }

    public AgentKind kind() {
        return kind;
    }

    /** Stops this run and its child processes, and no other. Returns at once: the last event says it stopped. */
    public void stop() {
        command.stop();
    }

    /** Waits for the last event: {@link AgentEvent.Done} or {@link AgentEvent.Failed}. */
    public AgentEvent await() {
        return last.join();
    }
}
