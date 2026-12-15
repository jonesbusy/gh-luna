package io.github.jonesbusy.ghluna.tui;

import java.time.Instant;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * A read of a screen in several parts: which parts are still on their way, and when the last read finished. The status
 * bar shows it, and {@code r} waits for it, so a refresh is never asked twice at once.
 *
 * @param pending the parts asked for and not answered yet
 * @param doneAt when the last read finished, if one has
 */
public record Progress<P extends Enum<P>>(Set<P> pending, Optional<Instant> doneAt) {

    public Progress {
        pending = Set.copyOf(pending);
    }

    public static <P extends Enum<P>> Progress<P> idle() {
        return new Progress<P>(Set.<P>of(), Optional.<Instant>empty());
    }

    public boolean busy() {
        return !pending.isEmpty();
    }

    /** A new read of exactly these parts. Parts of an earlier read are dropped: their answers will be ignored. */
    public Progress<P> started(Set<P> parts) {
        return new Progress<>(parts, doneAt);
    }

    /** These parts are asked for again, while the parts already on their way still count. */
    public Progress<P> adding(Set<P> parts) {
        Set<P> all = new HashSet<>(pending);
        all.addAll(parts);
        return new Progress<>(all, doneAt);
    }

    /** The part has answered. The read is done when it was the last one. */
    public Progress<P> done(P part, Instant at) {
        if (!pending.contains(part)) {
            return this;
        }
        Set<P> left = new HashSet<>(pending);
        left.remove(part);
        return new Progress<>(left, left.isEmpty() ? Optional.of(at) : doneAt);
    }
}
