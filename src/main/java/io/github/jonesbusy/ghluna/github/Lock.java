package io.github.jonesbusy.ghluna.github;

import java.util.Optional;

/**
 * Whether the conversation of a pull request or an issue is locked: only collaborators may comment or react then.
 * {@code reason} is empty when it was locked without one.
 */
public record Lock(boolean locked, Optional<LockReason> reason) {

    public static final Lock UNLOCKED = new Lock(false, Optional.empty());

    public Lock {
        reason = locked && reason != null ? reason : Optional.empty();
    }

    /** What the screen says of a locked conversation: "locked as too heated", or "locked". */
    public String words() {
        return reason.map(value -> "locked as " + value.apiValue()).orElse("locked");
    }
}
