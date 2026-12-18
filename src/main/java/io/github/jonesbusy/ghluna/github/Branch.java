package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * A branch of a repository on GitHub, and how far it has moved from the default branch.
 *
 * @param gap how far it is ahead of and behind the default branch, empty when GitHub cannot compare them
 */
public record Branch(String name, Optional<Gap> gap) {

    public Branch {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A branch needs a name");
        }
    }

    /**
     * How far a branch has moved from the default branch.
     *
     * @param ahead the commits the branch has that the default branch does not
     * @param behind the commits the default branch has that the branch does not
     */
    public record Gap(int ahead, int behind) {

        public Gap {
            if (ahead < 0 || behind < 0) {
                throw new IllegalArgumentException("A commit count is never negative");
            }
        }
    }
}
