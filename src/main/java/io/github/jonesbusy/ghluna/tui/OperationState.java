package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.Optional;

/**
 * An operation on the item of a screen, from its proposal to what it said.
 *
 * @param proposed the operation waiting for Enter
 * @param running the operation GitHub has not answered yet
 */
record OperationState(Optional<PullOperation> proposed, Optional<PullOperation> running, Optional<Note> note) {

    static final OperationState NONE = new OperationState(Optional.empty(), Optional.empty(), Optional.empty());

    OperationState withProposed(Optional<PullOperation> value) {
        return new OperationState(value, running, note);
    }

    OperationState withRunning(Optional<PullOperation> value) {
        return new OperationState(proposed, value, note);
    }

    OperationState withNote(Optional<Note> value) {
        return new OperationState(proposed, running, value);
    }
}
