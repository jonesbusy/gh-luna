package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * The author's relationship with a repository, as GitHub records it in {@code author_association}. {@code label} is
 * GitHub's badge for it, empty for {@link #NONE} and {@link #MANNEQUIN}, which say nothing worth showing.
 */
public enum Association {
    FIRST_TIME_CONTRIBUTOR("First-time contributor"),
    FIRST_TIMER("First-time GitHub contributor"),
    CONTRIBUTOR("Contributor"),
    COLLABORATOR("Collaborator"),
    MEMBER("Member"),
    OWNER("Owner"),
    MANNEQUIN(""),
    NONE("");

    private final String label;

    Association(String label) {
        this.label = label;
    }

    /** GitHub's badge for the association, empty when there is nothing to show. */
    public Optional<String> label() {
        return label.isEmpty() ? Optional.empty() : Optional.of(label);
    }

    /** Whether the author has never had a contribution merged here: a reviewer takes more care with them. */
    public boolean firstTime() {
        return this == FIRST_TIME_CONTRIBUTOR || this == FIRST_TIMER;
    }

    /** The association GitHub names, {@link #NONE} for a value it is not known by. */
    public static Association of(String value) {
        for (Association association : values()) {
            if (association.name().equals(value)) {
                return association;
            }
        }
        return NONE;
    }
}
