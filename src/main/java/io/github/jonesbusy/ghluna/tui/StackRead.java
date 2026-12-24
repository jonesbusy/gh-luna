package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Stack;
import java.util.Optional;

/**
 * The stack of the pull request on screen, read on demand: the stack popup shows it, and {@code [} and {@code ]} move
 * along it. A read keeps the last stack on screen until its answer replaces it.
 *
 * @param requestId the read the answer must carry; {@link #NONE} has never been asked
 * @param stack the stack, once GitHub answered
 * @param failure why the last read failed
 * @param move where {@code [} or {@code ]} goes once the stack arrives
 */
public record StackRead(long requestId, Optional<Stack> stack, Optional<String> failure, Optional<Move> move) {

    /** Toward the base (below) or away from it (above). */
    public enum Move {
        BELOW,
        ABOVE
    }

    public static final StackRead NONE = new StackRead(0, Optional.empty(), Optional.empty(), Optional.empty());

    /** Whether the stack was ever asked for. */
    public boolean asked() {
        return requestId != NONE.requestId;
    }

    /** Whether an answer is awaited. */
    public boolean reading() {
        return asked() && stack.isEmpty() && failure.isEmpty();
    }

    /** Asked again under {@code id}, the stack already read kept on screen. */
    public StackRead requesting(long id, Optional<Move> then) {
        return new StackRead(id, stack, Optional.empty(), then);
    }

    public StackRead answered(Stack value) {
        return new StackRead(requestId, Optional.of(value), Optional.empty(), Optional.empty());
    }

    public StackRead failed(String message) {
        return new StackRead(requestId, stack, Optional.of(message), Optional.empty());
    }
}
