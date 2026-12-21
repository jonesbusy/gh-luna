package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;

/**
 * A comment on a commit, as its page on GitHub shows it: on the whole commit, or on one line of its diff.
 *
 * @param place the line it is on, empty for a comment on the whole commit
 */
public record CommitComment(long id, String author, Instant createdAt, String body, Optional<Place> place) {

    /**
     * The line of a file a comment is on.
     *
     * @param position the line's place in the file's patch, counted from its first {@code @@} header; 0 when GitHub
     *     does not give one
     * @param line the line's number in the file, 0 when GitHub does not give one
     */
    public record Place(String path, int position, int line) {}
}
