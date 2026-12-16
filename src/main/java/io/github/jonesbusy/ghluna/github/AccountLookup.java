package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import io.github.jonesbusy.ghluna.auth.TokenSource;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.util.Optional;

/** Finds a token and asks GitHub who it belongs to. Shared by the TUI and the {@code whoami} command. */
@Singleton
public class AccountLookup {

    private final TokenSource tokens;
    private final ViewerClient client;

    @Inject
    public AccountLookup(TokenSource tokens, ViewerClient client) {
        this.tokens = tokens;
        this.client = client;
    }

    public LookupResult lookup() {
        Optional<Token> token = tokens.find();
        if (token.isEmpty()) {
            return new LookupResult.NoToken();
        }
        try {
            return new LookupResult.SignedIn(
                    client.viewer(token.get()), token.get().source());
        } catch (ViewerClient.RejectedTokenException e) {
            // The next lookup asks for a fresh token, as a REST call does after a 401
            tokens.forget();
            return new LookupResult.Rejected(token.get().source());
        } catch (IOException | RuntimeException e) {
            return new LookupResult.Failed(describe(e, token.get()));
        }
    }

    private static String describe(Exception e, Token token) {
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            message = e.getClass().getSimpleName();
        }
        // Defensive: never surface the secret, even if a library put it in a message
        return message.replace(token.value(), "***").lines().findFirst().orElse(message);
    }
}
