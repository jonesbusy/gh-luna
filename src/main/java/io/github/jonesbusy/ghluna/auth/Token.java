package io.github.jonesbusy.ghluna.auth;

import java.util.Objects;

/** The value never appears in {@link #toString()}, so a token cannot leak through a log line or an error message. */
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
