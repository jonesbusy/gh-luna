package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Set;

/** A review on a pull request. {@code state} is GitHub's word: APPROVED, CHANGES_REQUESTED, COMMENTED or DISMISSED. */
public record Review(String author, String state, Instant submittedAt) {

    /** Copilot's reviewer, as REST names it and as GraphQL does. */
    private static final Set<String> COPILOT =
            Set.of("copilot-pull-request-reviewer[bot]", "copilot-pull-request-reviewer");

    /** Whether Copilot wrote the review. */
    public boolean copilot() {
        return COPILOT.contains(author);
    }
}
