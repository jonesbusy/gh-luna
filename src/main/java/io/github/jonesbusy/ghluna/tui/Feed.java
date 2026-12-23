package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The activity feed: what the people and repositories the user follows did, newest first. It is read the first time it
 * is shown, and again with {@code r}. Nothing on it changes GitHub.
 *
 * @param requestId id of the latest read: an answer with another id is dropped
 * @param groups the rows; empty until GitHub answered once
 * @param events how many events the rows hold
 * @param titles the titles of the pull requests, by {@link FeedEvent#itemKey}, kept through a refresh so that no row
 *     loses its own
 * @param titled whether titles arrived once, or could not be read
 * @param failure why GitHub could not list the events
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the rows read before stay on screen meanwhile
 * @param cursor the row under the cursor
 * @param note why Enter opened nothing, or what a copy reported
 * @param doneAt when the last read finished
 */
public record Feed(
        long requestId,
        Optional<List<FeedGroup>> groups,
        int events,
        Map<String, String> titles,
        boolean titled,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        int cursor,
        Optional<Note> note,
        Optional<Instant> doneAt) {

    public Feed {
        groups = groups.map(List::copyOf);
        titles = Map.copyOf(titles);
    }

    public static Feed initial() {
        return new Feed(
                0,
                Optional.empty(),
                0,
                Map.of(),
                false,
                Optional.empty(),
                false,
                false,
                0,
                Optional.empty(),
                Optional.empty());
    }

    /** Whether the feed was asked for at least once. */
    public boolean asked() {
        return requestId != 0;
    }

    public List<FeedGroup> rows() {
        return groups.orElse(List.of());
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<FeedGroup> selected() {
        return rows().isEmpty() ? Optional.empty() : Optional.of(rows().get(clampedCursor()));
    }

    /**
     * What the event is about in words: the number and title of an issue or a pull request, with its branch when GitHub
     * gave no title. A row with no title yet shows its number alone, so it only ever gains text.
     */
    public String about(FeedEvent event) {
        if (!(event.subject() instanceof Subject.Item item)) {
            return event.title();
        }
        String title = event.title().isEmpty() ? titles.getOrDefault(event.itemKey(), "") : event.title();
        if (title.isEmpty() && titled) {
            title = item.branch();
        }
        return ("#" + item.number() + " " + title).strip();
    }

    Feed withCursor(int value) {
        return new Feed(requestId, groups, events, titles, titled, failure, signIn, loading, value, note, doneAt);
    }

    Feed moved(int delta) {
        return withCursor(clampedCursor() + delta);
    }

    Feed withNote(Optional<Note> value) {
        return new Feed(requestId, groups, events, titles, titled, failure, signIn, loading, cursor, value, doneAt);
    }

    Feed requesting(long id) {
        return new Feed(id, groups, events, titles, titled, Optional.empty(), false, true, cursor, note, doneAt);
    }

    /** New events, newest first: the cursor stays on the row that holds the event it was on. */
    Feed withEvents(List<FeedEvent> value, Instant at) {
        List<FeedGroup> next = FeedGroup.of(value);
        int row = selected()
                .map(group -> indexOf(next, group.newest().id()))
                .filter(index -> index >= 0)
                .orElse(cursor);
        return new Feed(
                requestId,
                Optional.of(next),
                value.size(),
                titles,
                titled,
                Optional.empty(),
                false,
                false,
                row,
                note,
                Optional.of(at));
    }

    Feed withTitles(Map<String, String> value) {
        Map<String, String> next = new HashMap<>(titles);
        next.putAll(value);
        return new Feed(requestId, groups, events, next, true, failure, signIn, loading, cursor, note, doneAt);
    }

    Feed withFailure(String message, Instant at) {
        return new Feed(
                requestId,
                groups,
                events,
                titles,
                titled,
                Optional.of(message),
                false,
                false,
                cursor,
                note,
                Optional.of(at));
    }

    Feed needingSignIn(Instant at) {
        return new Feed(
                requestId,
                groups,
                events,
                titles,
                titled,
                Optional.empty(),
                true,
                false,
                cursor,
                note,
                Optional.of(at));
    }

    private static int indexOf(List<FeedGroup> rows, String event) {
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).holds(event)) {
                return index;
            }
        }
        return -1;
    }
}
