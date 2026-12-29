package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/** A row of the agents screen, wherever the work runs: on this machine, or on GitHub. */
public sealed interface AgentRow permits AgentQuestion, CloudRow, ResumedRow {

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

    boolean in(RepoRef repo);

    /** Who works on it, as the row names it. */
    String agentName();

    /** How it works, in one short word: {@code read}, {@code write}, {@code cloud}, {@code task}, {@code review} or
     * {@code by you}. */
    String mode();

    /** The issue or the pull request it is about, or the pull request it opened. */
    Optional<ItemRef> about();

    /** What it was asked first, on one line: a follow-up does not rename the row. */
    String title();

    /** Grows with each newer row. Only rows of the same place compare: one counts runs, the other is a time. */
    long age();
}
