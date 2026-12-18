package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/** The reactions GitHub offers on a description or a comment, in the order its picker shows them. */
public enum Reaction {
    THUMBS_UP("👍", "thumbs up", "+1"),
    THUMBS_DOWN("👎", "thumbs down", "-1"),
    LAUGH("😄", "laugh", "laugh"),
    HOORAY("🎉", "hooray", "hooray"),
    CONFUSED("😕", "confused", "confused"),
    // Without the emoji variation selector: terminals disagree on its width
    HEART("❤", "heart", "heart"),
    ROCKET("🚀", "rocket", "rocket"),
    EYES("👀", "eyes", "eyes");

    private final String emoji;
    private final String words;
    private final String rest;

    Reaction(String emoji, String words, String rest) {
        this.emoji = emoji;
        this.words = words;
        this.rest = rest;
    }

    /** The key of its count in the {@code reactions} summary of a REST answer. */
    public String rest() {
        return rest;
    }

    public String emoji() {
        return emoji;
    }

    public String words() {
        return words;
    }

    /** The {@code ReactionContent} GraphQL takes and answers. */
    public String graphql() {
        return name();
    }

    public static Optional<Reaction> of(String content) {
        for (Reaction value : values()) {
            if (value.name().equals(content)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
