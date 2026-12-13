package io.github.jonesbusy.ghluna.auth;

import java.util.Objects;

/**
 * A GitHub token and where it came from. The value never appears in {@link #toString()}, so a token cannot leak
 * through a log line or an error message.
 */
public final class Token {

    private final String value;
    private final String source;

    public Token(String value, String source) {
        this.value = Objects.requireNonNull(value, "value");
        this.source = Objects.requireNonNull(source, "source");
        if (value.isBlank()) {
            throw new IllegalArgumentException("Empty token");
        }
    }

    /** The secret value. Pass it to the GitHub client only. */
    public String value() {
        return value;
    }

    /** Where the token came from, for display, for example {@code GH_TOKEN} or {@code gh auth token}. */
    public String source() {
        return source;
    }

    @Override
    public String toString() {
        return "Token[source=" + source + ", value=***]";
    }
}
