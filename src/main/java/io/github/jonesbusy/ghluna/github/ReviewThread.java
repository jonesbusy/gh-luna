package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * A review thread of a pull request: comments on a line, or a range of lines, of its diff, the first one and its
 * replies.
 *
 * @param id GitHub's node id, which a reply, a resolve or an unresolve names
 * @param left whether the thread is on the old side of the diff (GitHub's {@code LEFT}), not the new one
 * @param line the last line of the thread in the pull request's diff as it is now, 0 once outdated
 * @param startLine the first line of a thread on a range, 0 for one line
 * @param originalLine the last line as it was when the thread started
 * @param commit the commit the thread started on
 * @param comments oldest first
 */
public record ReviewThread(
        String id,
        String path,
        boolean resolved,
        boolean outdated,
        boolean left,
        int line,
        int startLine,
        int originalLine,
        Optional<String> commit,
        List<Note> comments) {

    public ReviewThread {
        comments = List.copyOf(comments);
    }

    /** One comment of the thread. */
    public record Note(long id, String author, Instant createdAt, String body) {}
}
