package io.github.jonesbusy.ghluna.github;

import java.util.Locale;
import java.util.Optional;

/** Why a comment is hidden: GitHub's classifiers for a minimized comment. */
public enum HideReason {
    SPAM("spam"),
    ABUSE("abuse"),
    OFF_TOPIC("off-topic"),
    OUTDATED("outdated"),
    DUPLICATE("duplicate"),
    RESOLVED("resolved");

    private final String words;

    HideReason(String words) {
        this.words = words;
    }

    /** The reason as GitHub shows it on a hidden comment. */
    public String words() {
        return words;
    }

    /** The classifier {@code minimizeComment} takes. */
    public String graphql() {
        return name();
    }

    /** GitHub answers {@code minimizedReason} in another case and spelling than the classifier it was given. */
    public static Optional<HideReason> of(String reason) {
        String key = reason.strip().toUpperCase(Locale.ROOT).replace('-', '_');
        for (HideReason value : values()) {
            if (value.name().equals(key)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
