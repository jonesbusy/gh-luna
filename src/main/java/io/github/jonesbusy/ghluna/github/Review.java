package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * A review on a pull request. {@code state} is GitHub's word: APPROVED, CHANGES_REQUESTED, COMMENTED or DISMISSED.
 *
 * @param text what the reviewer wrote with the review, such as Copilot's overview, read as a conversation comment; empty
 *     when they wrote nothing
 */
public record Review(String author, String state, Instant submittedAt, Optional<Comment> text) {

    /** Copilot's reviewer, as REST names it and as GraphQL does. */
    private static final Set<String> COPILOT =
            Set.of("copilot-pull-request-reviewer[bot]", "copilot-pull-request-reviewer");

    public Review(String author, String state, Instant submittedAt) {
        this(author, state, submittedAt, Optional.empty());
    }

    /** Whether Copilot wrote the review. */
    public boolean copilot() {
        return copilot(author);
    }

    static boolean copilot(String login) {
        return COPILOT.contains(login);
    }

    Review withText(Comment value) {
        return new Review(author, state, submittedAt, Optional.of(value));
    }
}
