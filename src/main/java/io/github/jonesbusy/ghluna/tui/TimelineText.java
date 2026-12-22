package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Where the timeline's events go in a conversation shown newest first: above each comment, those that happened
 * after it and before the comment above it; after the last comment, those older than it. Found by halving, so a long
 * timeline costs nothing per frame.
 */
final class TimelineText {

    private TimelineText() {}

    /** The events drawn above the conversation's row {@code index}: none above the description. */
    static List<TimelineEvent> above(DetailScreen detail, List<Comment> conversation, int index) {
        if (detail.isDescription(index)) {
            return List.of();
        }
        return between(
                detail.events().orElse(List.of()),
                newer(detail, conversation, index),
                Optional.of(conversation.get(index).createdAt()));
    }

    /** The events drawn after the conversation's last row: those older than every comment. */
    static List<TimelineEvent> below(DetailScreen detail, List<Comment> conversation) {
        return between(
                detail.events().orElse(List.of()), newer(detail, conversation, conversation.size()), Optional.empty());
    }

    /** When the row above {@code index} was written, or nothing when it is the description or there is none. */
    private static Optional<Instant> newer(DetailScreen detail, List<Comment> conversation, int index) {
        int above = index - 1;
        return above < 0 || detail.isDescription(above)
                ? Optional.empty()
                : Optional.of(conversation.get(above).createdAt());
    }

    /**
     * The events of {@code events}, newest first, from no later than {@code upTo} to later than {@code after}: an event
     * at the instant of a comment goes under it.
     */
    static List<TimelineEvent> between(List<TimelineEvent> events, Optional<Instant> upTo, Optional<Instant> after) {
        int from = upTo.map(bound -> firstNoLaterThan(events, bound)).orElse(0);
        int to = after.map(bound -> firstNoLaterThan(events, bound)).orElse(events.size());
        return from >= to ? List.of() : events.subList(from, to);
    }

    private static int firstNoLaterThan(List<TimelineEvent> events, Instant bound) {
        int low = 0;
        int high = events.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (events.get(middle).at().isAfter(bound)) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }
}
