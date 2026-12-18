package io.github.jonesbusy.ghluna.github;

/**
 * A pull request to open.
 *
 * @param head the branch with the changes: {@code owner:branch} when it lives in another repository than the base
 * @param base the branch to merge into
 */
public record PullDraft(String title, String body, String head, String base) {

    public PullDraft {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("A pull request needs a title");
        }
        body = body == null ? "" : body;
    }

    /** What GitHub answered: the new pull request. */
    public record Created(int number, String url) {}
}
