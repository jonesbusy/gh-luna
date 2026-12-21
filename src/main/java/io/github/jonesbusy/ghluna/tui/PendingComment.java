package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.PullClient;

/**
 * A line comment of the user's review, not on GitHub yet: {@code w} sends it with the review, as GitHub's "Start a
 * review" does. It lives on the pull request's screen until then.
 *
 * @param key tells it from the others while it is edited or dropped
 * @param commitId the commit whose diff shows its lines: the head of the pull request when it was written
 * @param lines the lines it goes on
 */
public record PendingComment(long key, String commitId, DiffText.Lines lines, String body) {

    /** The lines as GitHub takes them: the last line and its side, and for a range the first one. */
    public PullClient.DiffLines at() {
        DiffText.Anchor end = lines.end();
        DiffText.Anchor start = lines.start();
        return new PullClient.DiffLines(
                end.path(),
                end.side() == DiffText.Side.LEFT,
                end.line(),
                start.side() == DiffText.Side.LEFT,
                lines.single() ? 0 : start.line());
    }

    PendingComment withBody(String value) {
        return new PendingComment(key, commitId, lines, value);
    }
}
