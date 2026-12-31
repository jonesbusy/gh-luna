package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * A branch of a repository on GitHub, and how far it has moved from the default branch.
 *
 * @param protection the classic rule GitHub reports for this branch, if any
 * @param gap how far it is ahead of and behind the default branch, empty when GitHub cannot compare them
 */
public record Branch(String name, Optional<Gap> gap, Optional<Protection> protection) {
    public Branch(String name, Optional<Gap> gap) {
        this(name, gap, Optional.empty());
    }

    /** Selected settings of the matching classic branch protection rule. */
    public record Protection(
            String pattern,
            int approvals,
            boolean codeOwners,
            boolean checks,
            boolean strict,
            boolean admins,
            boolean forcePushes,
            boolean deletions) {}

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
