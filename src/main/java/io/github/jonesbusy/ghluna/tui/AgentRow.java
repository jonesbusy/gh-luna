package io.github.jonesbusy.ghluna.tui;

/** A row of the agents screen, wherever the work runs: on this machine, or on GitHub. */
public sealed interface AgentRow permits AgentQuestion, CloudRow {

    /** Given by the model, the same as long as the row is listed. */
    long id();

    AgentQuestion.Status status();

    /** The state in a word or two. */
    String stateWord();

    boolean running();

    boolean needsYou();

    /** Whether {@code Delete} can take it off the list. */
    boolean removable();

    /** {@code owner/name}. */
    String subject();

    /** Who works on it, as the row names it. */
    String agentName();

    /** What it was asked, on one line. */
    String firstLine();

    /** Grows with each newer row. Only rows of the same place compare: one counts runs, the other is a time. */
    long age();
}
