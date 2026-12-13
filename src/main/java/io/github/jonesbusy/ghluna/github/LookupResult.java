package io.github.jonesbusy.ghluna.github;

/** Outcome of looking up the signed-in account. */
public sealed interface LookupResult {

    /** The token works and belongs to {@code viewer}. */
    record SignedIn(Viewer viewer, String tokenSource) implements LookupResult {}

    /** No token was found. */
    record NoToken() implements LookupResult {}

    /** GitHub rejected the token. */
    record Rejected(String tokenSource) implements LookupResult {}

    /** Network or API failure. {@code message} never contains the token. */
    record Failed(String message) implements LookupResult {}
}
