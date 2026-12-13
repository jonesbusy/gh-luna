package io.github.jonesbusy.ghluna.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class TokenTest {

    @Test
    void toStringNeverShowsTheValue() {
        Token token = new Token("not-a-real-token-value", "GH_TOKEN");
        assertFalse(token.toString().contains("not-a-real-token-value"));
        assertEquals("Token[source=GH_TOKEN, value=***]", token.toString());
    }

    @Test
    void rejectsBlankValues() {
        assertThrows(IllegalArgumentException.class, () -> new Token("  ", "GH_TOKEN"));
    }
}
