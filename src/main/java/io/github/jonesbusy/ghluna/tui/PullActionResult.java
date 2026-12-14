package io.github.jonesbusy.ghluna.tui;

/**
 * The outcome of an approval or a merge: GitHub's message, or the reason it was refused. {@code number} tells the model
 * which pull request the change was for, since the user may have opened another one meanwhile.
 */
public record PullActionResult(long requestId, PullOperation operation, int number, boolean ok, String message) {}
