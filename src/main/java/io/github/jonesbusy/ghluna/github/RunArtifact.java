package io.github.jonesbusy.ghluna.github;

import java.time.Instant;

/**
 * An artifact a workflow run uploaded.
 *
 * @param size the size of its archive, in bytes
 * @param expired whether GitHub deleted its content: the run still lists it
 * @param expiresAt when GitHub deletes its content, or {@link Instant#EPOCH} when it did not say
 */
public record RunArtifact(long id, String name, long size, boolean expired, Instant expiresAt) {

    /** Whether its content is gone at {@code now}, also when it expired since it was read. */
    public boolean expiredAt(Instant now) {
        return expired || !expiresAt.equals(Instant.EPOCH) && !expiresAt.isAfter(now);
    }
}
