package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import java.io.IOException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AccountLookupTest {

    private static final Token TOKEN = new Token("fake-test-token", "gh auth token");

    private static TokenSource tokens(Optional<Token> token) {
        return new TokenSource() {
            @Override
            public Optional<Token> find() {
                return token;
            }
        };
    }

    @Test
    void noTokenSkipsTheApi() {
        ViewerClient client = token -> {
            throw new AssertionError("the API must not be called without a token");
        };
        assertInstanceOf(LookupResult.NoToken.class, new AccountLookup(tokens(Optional.empty()), client).lookup());
    }

    @Test
    void signedIn() {
        LookupResult result =
                new AccountLookup(tokens(Optional.of(TOKEN)), token -> new Viewer("octocat", null)).lookup();
        assertEquals(new LookupResult.SignedIn(new Viewer("octocat", null), "gh auth token"), result);
    }

    @Test
    void rejectedToken() {
        ViewerClient client = token -> {
            throw new ViewerClient.RejectedTokenException("401");
        };
        assertEquals(
                new LookupResult.Rejected("gh auth token"),
                new AccountLookup(tokens(Optional.of(TOKEN)), client).lookup());
    }

    @Test
    void failureMessageNeverContainsTheToken() {
        ViewerClient client = token -> {
            throw new IOException("failed with fake-test-token\nsecond line");
        };
        LookupResult result = new AccountLookup(tokens(Optional.of(TOKEN)), client).lookup();
        LookupResult.Failed failed = assertInstanceOf(LookupResult.Failed.class, result);
        assertFalse(failed.message().contains("fake-test-token"));
        assertEquals("failed with ***", failed.message());
    }

    @Test
    void unexpectedRuntimeErrorsBecomeFailures() {
        ViewerClient client = token -> {
            throw new IllegalStateException();
        };
        LookupResult result = new AccountLookup(tokens(Optional.of(TOKEN)), client).lookup();
        assertEquals(new LookupResult.Failed("IllegalStateException"), result);
    }
}
