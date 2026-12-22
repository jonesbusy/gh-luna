package io.github.jonesbusy.ghluna.github;

/**
 * Where an open pull request's review stands, as GitHub's {@code reviewDecision} says. {@code NONE} is a pull request
 * the repository requires no review of and that has no decision; {@code UNKNOWN} is one not read yet.
 */
public enum ReviewDecision {
    APPROVED,
    CHANGES_REQUESTED,
    REQUIRED,
    NONE,
    UNKNOWN;

    /** GitHub's word, or {@code NONE} for its null. */
    public static ReviewDecision of(String value) {
        return switch (value == null ? "" : value) {
            case "APPROVED" -> APPROVED;
            case "CHANGES_REQUESTED" -> CHANGES_REQUESTED;
            case "REVIEW_REQUIRED" -> REQUIRED;
            default -> NONE;
        };
    }

    /** Whether GitHub gave a decision a row shows. */
    public boolean shown() {
        return this == APPROVED || this == CHANGES_REQUESTED || this == REQUIRED;
    }
}
