package io.github.jonesbusy.ghluna.agent;

/**
 * What an agent does while it answers, the same for every agent. A run ends with exactly one {@link Done} or
 * {@link Failed}, and gives nothing after it. The texts come from a model or a program: clean them before drawing.
 */
public sealed interface AgentEvent {

    /** The agent's own id of the conversation, given once: what it needs to continue it later. */
    record SessionStarted(String id) implements AgentEvent {}

    /** More of the answer, to add to what came before. */
    record TextAdded(String text) implements AgentEvent {}

    /**
     * The agent uses a tool.
     *
     * @param detail the file or the pattern it asks for, or empty
     */
    record ToolUsed(String name, String detail) implements AgentEvent {}

    /** The answer is whole. */
    record Done() implements AgentEvent {}

    /** There is no answer, or only a part of it. {@code message} is one line that says why. */
    record Failed(Reason reason, String message) implements AgentEvent {}

    enum Reason {
        NOT_SIGNED_IN,
        TOO_OLD,
        STOPPED,
        TIMED_OUT,
        OTHER
    }
}
