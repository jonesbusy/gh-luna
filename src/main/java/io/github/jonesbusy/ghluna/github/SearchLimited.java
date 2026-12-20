package io.github.jonesbusy.ghluna.github;

import java.io.IOException;
import java.time.Instant;

/** GitHub refused a search because the search rate limit is spent, until {@link #resetAt()}. */
public final class SearchLimited extends IOException {

    private final Instant resetAt;

    public SearchLimited(Instant resetAt) {
        super("GitHub's search limit is spent until " + resetAt);
        this.resetAt = resetAt;
    }

    public Instant resetAt() {
        return resetAt;
    }
}
