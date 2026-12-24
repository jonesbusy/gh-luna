package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * The pull request that fixes a Dependabot alert, or why there is none.
 *
 * @param pull Dependabot's pull request, empty when none was found
 * @param searched whether it was found by a search of Dependabot's pull requests that name the package, a guess, rather
 *     than linked to the alert by GitHub
 * @param error why Dependabot could not open one, as GitHub words it, when it said
 */
public record FixingPull(Optional<Pull> pull, boolean searched, Optional<String> error) {

    /** A pull request of the alert's repository. */
    public record Pull(int number, String title, String state, String url) {}

    public static final FixingPull NONE = new FixingPull(Optional.empty(), false, Optional.empty());

    static FixingPull linked(Pull pull) {
        return new FixingPull(Optional.of(pull), false, Optional.empty());
    }

    static FixingPull found(Pull pull) {
        return new FixingPull(Optional.of(pull), true, Optional.empty());
    }

    static FixingPull failed(String error) {
        return new FixingPull(Optional.empty(), false, Optional.of(error).filter(text -> !text.isBlank()));
    }
}
