package io.github.jonesbusy.ghluna.git;

import java.util.Optional;

/**
 * Where a pull request is checked out in a clone, and what it is fetched from.
 *
 * @param number the pull request
 * @param remote the remote it is fetched from: the one with its head branch, or the repository it goes into
 * @param branch its head branch on {@code remote}, which the local branch tracks; empty when no remote of the clone has
 *     it, so {@code refs/pull/<number>/head} is fetched into a branch of its own
 */
public record PullCheckout(int number, String remote, Optional<String> branch) {

    /** The local branch it lands on. */
    public String local() {
        return branch.orElse(localBranch(number));
    }

    static String localBranch(int number) {
        return "pr/" + number;
    }
}
