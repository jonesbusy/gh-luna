package io.github.jonesbusy.ghluna.github;

import java.io.IOException;

/** Thrown before any request when there is no token: the screens show how to sign in instead of an error. */
public final class SignInRequired extends IOException {

    public SignInRequired() {
        super("No GitHub token");
    }
}
