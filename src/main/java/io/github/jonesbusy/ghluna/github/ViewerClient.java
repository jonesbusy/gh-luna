package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.auth.Token;
import java.io.IOException;

/** Reads the signed-in user. Read-only by design: there is no write method in this interface. */
public interface ViewerClient {

    /**
     * Returns the user the token belongs to.
     *
     * @throws RejectedTokenException when GitHub answers 401
     * @throws IOException on any other failure
     */
    Viewer viewer(Token token) throws IOException;

    /** GitHub rejected the token (HTTP 401). */
    final class RejectedTokenException extends IOException {
        public RejectedTokenException(String message) {
            super(message);
        }

        public RejectedTokenException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
