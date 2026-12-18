package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/** The reactions GitHub offers on a description or a comment, in the order its picker shows them. */
public enum Reaction {
    THUMBS_UP("👍", "thumbs up"),
    THUMBS_DOWN("👎", "thumbs down"),
    LAUGH("😄", "laugh"),
    HOORAY("🎉", "hooray"),
    CONFUSED("😕", "confused"),
    // Without the emoji variation selector: terminals disagree on its width
    HEART("❤", "heart"),
    ROCKET("🚀", "rocket"),
    EYES("👀", "eyes");

    private final String emoji;
    private final String words;

    Reaction(String emoji, String words) {
        this.emoji = emoji;
        this.words = words;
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
