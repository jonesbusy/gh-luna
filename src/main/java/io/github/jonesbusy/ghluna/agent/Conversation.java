package io.github.jonesbusy.ghluna.agent;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A conversation as the agent's own record holds it, read again and again while its tab is open: what was asked, in
 * gh-luna or in the tab, and what came back. The texts come from a model or a program: clean them before drawing.
 *
 * @param turns oldest first
 * @param cut whether the record was too long and only its end was read: the first turns are missing
 * @param refusal why gh-luna must send nothing more to this conversation: an agent answered that is not read-only
 */
public record Conversation(List<Turn> turns, boolean cut, Optional<String> refusal) {

    /** How a turn stands. */
    public enum Ending {
        /** The agent is still at it, or the record does not say more yet. */
        ANSWERING,
        DONE,
        /** Interrupted, by gh-luna or in the tab. */
        STOPPED,
        FAILED
    }

    /**
     * One question and what came back.
     *
     * @param question empty when it is in the part of a cut record that was never read
     * @param tool the tool used last while it answers; empty otherwise
     * @param message why it failed, empty otherwise
     * @param asked when it was asked; empty when the record does not say
     * @param finished when it ended; empty while it answers, or when the record does not say
     */
    public record Turn(
            String question,
            String answer,
            Ending ending,
            Optional<AgentEvent.ToolUsed> tool,
            String message,
            Optional<Instant> asked,
            Optional<Instant> finished) {

        public Turn(String question, String answer, Ending ending, Optional<AgentEvent.ToolUsed> tool, String message) {
            this(question, answer, ending, tool, message, Optional.empty(), Optional.empty());
        }
    }

    public static final Conversation EMPTY = new Conversation(List.of(), false, Optional.empty());

    public Conversation {
        turns = List.copyOf(turns);
    }

    /** The last turn, while there is one. */
    public Optional<Turn> last() {
        return turns.isEmpty() ? Optional.empty() : Optional.of(turns.getLast());
    }

    /** Whether the agent is still answering, by its own record. */
    public boolean answering() {
        return last().filter(turn -> turn.ending() == Ending.ANSWERING).isPresent();
    }
}
