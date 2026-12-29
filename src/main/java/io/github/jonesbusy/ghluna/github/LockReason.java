package io.github.jonesbusy.ghluna.github;

import java.util.Arrays;
import java.util.Optional;

/** Why a conversation is locked, as GitHub records it in {@code active_lock_reason}. */
public enum LockReason {
    OFF_TOPIC("off-topic"),
    TOO_HEATED("too heated"),
    RESOLVED("resolved"),
    SPAM("spam");

    private final String apiValue;

    LockReason(String apiValue) {
        this.apiValue = apiValue;
    }

    /** The value GitHub's API takes and returns, which is also how GitHub words it. */
    public String apiValue() {
        return apiValue;
    }

    /** The reason as GraphQL names it, such as {@code TOO_HEATED}. */
    static Optional<LockReason> ofGraphql(String name) {
        return Arrays.stream(values())
                .filter(reason -> reason.name().equals(name))
                .findFirst();
    }

    public static Optional<LockReason> of(String value) {
        for (LockReason reason : values()) {
            if (reason.apiValue.equals(value)) {
                return Optional.of(reason);
            }
        }
        return Optional.empty();
    }
}
