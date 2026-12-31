package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.Activity;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Who committed the most to the default branch in the last year, for the overview. Read when {@link YearCommits} are.
 *
 * @param requestId id of the read still running, or 0: an answer with another id is dropped
 * @param due whether they must be read the next time the overview shows
 * @param figures what GitHub last counted; a new read keeps it until its own answer
 * @param counting whether GitHub was still counting when it was last asked
 * @param failure why they could not be read
 */
public record TopCommitters(
        long requestId, boolean due, Optional<Figures> figures, boolean counting, Optional<String> failure) {

    /** The most people the overview names, on a terminal wide enough for them. */
    static final int NAMED = 5;

    public static final TopCommitters UNREAD = new TopCommitters(0, true, Optional.empty(), false, Optional.empty());

    /**
     * What the overview shows, worked out once and not on every frame.
     *
     * @param top the first {@link #NAMED} people, the most commits first
     * @param everyone how many people have a commit in the year
     * @param cut whether GitHub left contributors out, so there may be more than {@code everyone}
     */
    record Figures(List<Activity.Ranked> top, int everyone, boolean cut) {

        static Figures of(Activity history, LocalDate today) {
            List<Activity.Ranked> people = history.ranking(Activity.Period.LAST_YEAR, today);
            return new Figures(
                    List.copyOf(people.subList(0, Math.min(NAMED, people.size()))),
                    people.size(),
                    history.contributorsCut());
        }
    }

    TopCommitters requesting(long id) {
        return new TopCommitters(id, false, figures, counting, failure);
    }

    /** What is on screen stays, and is read again the next time the overview shows. */
    TopCommitters stale() {
        return new TopCommitters(0, true, figures, counting, failure);
    }

    TopCommitters answered(Activity history, LocalDate today) {
        return new TopCommitters(0, false, Optional.of(Figures.of(history, today)), false, Optional.empty());
    }

    TopCommitters stillCounting() {
        return new TopCommitters(0, false, Optional.empty(), true, Optional.empty());
    }

    TopCommitters failed(String message) {
        return new TopCommitters(0, false, Optional.empty(), false, Optional.of(message));
    }

    boolean waitsFor(long id) {
        return id != 0 && requestId == id;
    }
}
