package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * How hard Copilot looks at a pull request it is asked to review. GitHub accepts only the levels the repository and the
 * user may use, and names them when it refuses one.
 */
public enum CopilotEffort {
    /** Sends no level: GitHub uses the repository's or the organisation's default. */
    DEFAULT(Optional.empty(), "Default effort", "the default effort"),
    LITE(Optional.of("lite"), "Lite: faster, lighter review", "lite effort"),
    BALANCED(Optional.of("balanced"), "Balanced: effort and depth", "balanced effort"),
    MAX(Optional.of("max"), "Max: deepest review", "max effort"),
    /** Copilot picks the level from the size and the risk of the pull request. */
    ADAPTIVE(Optional.of("adaptive"), "Adaptive: Copilot picks the effort", "adaptive effort");

    private final Optional<String> api;
    private final String label;
    private final String words;

    CopilotEffort(Optional<String> api, String label, String words) {
        this.api = api;
        this.label = label;
        this.words = words;
    }

    /** GitHub's {@code review_effort}, or empty to send none. */
    public Optional<String> api() {
        return api;
    }

    /** A row of the Copilot popup. */
    public String label() {
        return label;
    }

    /** The level in a sentence: "with balanced effort". */
    public String words() {
        return words;
    }
}
