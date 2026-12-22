package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Diagnosis;
import java.util.Optional;

/**
 * The doctor popup: the account, its token's scopes, the rate limits, the local tools and the environment, to find why
 * gh-luna misbehaves. It covers every screen and reads only.
 *
 * @param requestId id of the reading on its way: an answer with another id is dropped
 * @param diagnosis the last answer, kept on screen while it is read again; empty until the first one
 * @param reading whether an answer is on its way
 * @param scroll the first row shown
 */
public record Doctor(long requestId, Optional<Diagnosis> diagnosis, boolean reading, int scroll) {

    public Doctor {
        scroll = Math.max(0, scroll);
    }

    static Doctor opening(long requestId) {
        return new Doctor(requestId, Optional.empty(), true, 0);
    }

    /** Read again: the last answer stays until the new one replaces it. */
    Doctor rereading(long id) {
        return new Doctor(id, diagnosis, true, scroll);
    }

    Doctor answered(Diagnosis value) {
        return new Doctor(requestId, Optional.of(value), false, scroll);
    }

    Doctor scrolled(int value) {
        return new Doctor(requestId, diagnosis, reading, value);
    }
}
