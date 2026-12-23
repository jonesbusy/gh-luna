package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ActivityClient;
import java.util.Optional;

/**
 * The commits of the last year on the default branch, week by week, for the overview. They are read once the overview
 * shows, so opening a pull request from the dashboard does not ask GitHub for them.
 *
 * @param requestId id of the read still running, or 0: an answer with another id is dropped
 * @param due whether they must be read the next time the overview shows
 * @param read what GitHub last answered; a new read keeps it until its own answer
 * @param failure why they could not be read
 */
public record YearCommits(long requestId, boolean due, Optional<ActivityClient.Read> read, Optional<String> failure) {

    public static final YearCommits UNREAD = new YearCommits(0, true, Optional.empty(), Optional.empty());

    YearCommits requesting(long id) {
        return new YearCommits(id, false, read, failure);
    }

    /** What is on screen stays, and is read again the next time the overview shows. */
    YearCommits stale() {
        return new YearCommits(0, true, read, failure);
    }

    YearCommits answered(ActivityClient.Read value) {
        return new YearCommits(0, false, Optional.of(value), Optional.empty());
    }

    YearCommits failed(String message) {
        return new YearCommits(0, false, Optional.empty(), Optional.of(message));
    }

    boolean waitsFor(long id) {
        return id != 0 && requestId == id;
    }
}
