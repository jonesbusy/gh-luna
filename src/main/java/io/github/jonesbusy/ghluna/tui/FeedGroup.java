package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One row of the feed: an event, or the same thing done again within {@link #TOGETHER}, such as a run of pushes to a
 * branch, the comments of a review, or the stars a repository got. Never empty, the newest event first.
 */
public record FeedGroup(List<FeedEvent> events) {

    /** The longest gap between two events of a group. */
    static final Duration TOGETHER = Duration.ofHours(1);

    public FeedGroup {
        events = List.copyOf(events);
        if (events.isEmpty()) {
            throw new IllegalArgumentException("A group holds at least one event");
        }
    }

    /** The groups of {@code events}, which are newest first: each group stands where its newest event does. */
    static List<FeedGroup> of(List<FeedEvent> events) {
        List<List<FeedEvent>> groups = new ArrayList<>();
        Map<List<Object>, List<FeedEvent>> open = new HashMap<>();
        for (FeedEvent event : events) {
            List<Object> key = key(event);
            List<FeedEvent> group = open.get(key);
            if (group == null || group.getLast().at().isAfter(event.at().plus(TOGETHER))) {
                group = new ArrayList<>();
                groups.add(group);
                open.put(key, group);
            }
            group.add(event);
        }
        return groups.stream().map(FeedGroup::new).toList();
    }

    /** What makes two events the same row. A star or a fork is told by its repository, whoever gave it. */
    private static List<Object> key(FeedEvent event) {
        return switch (event.verb()) {
            case "starred", "forked" -> List.of(event.verb(), event.repo());
            // Each push ends on another commit: the branch, in the title, is what they share
            case "pushed" -> List.of(event.verb(), event.repo(), event.actor(), event.title());
            // A review names the head branch of its pull request, a comment on the conversation does not
            default ->
                List.of(
                        event.verb(),
                        event.repo(),
                        event.actor(),
                        event.subject() instanceof Subject.Item item ? item.number() : event.title());
        };
    }

    public FeedEvent newest() {
        return events.getFirst();
    }

    public Instant oldest() {
        return events.getLast().at();
    }

    public int size() {
        return events.size();
    }

    /** The people behind the group, the latest first. */
    public List<String> actors() {
        return events.stream().map(FeedEvent::actor).distinct().toList();
    }

    boolean holds(String id) {
        return events.stream().anyMatch(event -> event.id().equals(id));
    }
}
