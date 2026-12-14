package io.github.jonesbusy.ghluna.auth;

import java.util.Objects;

/**
 * A GitHub token and where it came from. The value never appears in {@link #toString()}, so a token cannot leak
 * through a log line or an error message.
 *
 * @param value the secret, to hand to the GitHub client only
 * @param source where the token came from, for display, for example {@code GH_TOKEN} or {@code gh auth token}
 */
public record Token(String value, String source) {

    public Token {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(source, "source");
        if (value.isBlank()) {
            throw new IllegalArgumentException("Empty token");
        }
    }

    @Override
    public String toString() {
        return "Token[source=" + source + ", value=***]";
    }
}
