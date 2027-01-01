package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FeedEvent.Kind;
import io.github.jonesbusy.ghluna.github.FeedEvent.Subject;
import io.github.jonesbusy.ghluna.github.FeedSource;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The activity feed: what the people and repositories the user follows did, newest first. It is read the first time it
 * is shown, again with {@code r}, and again each {@code interval} while it stays on screen. Nothing on it changes GitHub.
 *
 * <p>The keyword typed after {@code /} is a {@link FilterQuery}: plain words must each appear in the actor, the verb,
 * the subject, the repository or the kind of the event, and these qualifiers narrow on one field: {@code type:} (the
 * words of {@link Kind}), {@code repo:} and {@code actor:}. A leading {@code -} excludes. GitHub's Events API takes no
 * filter, so the keyword only narrows the events already read: 300 at most.
 *
 * @param requestId id of the latest read: an answer with another id is dropped
 * @param groups every group read, before the keyword; empty until GitHub answered once
 * @param events how many events GitHub listed
 * @param titles the titles of the pull requests, by {@link FeedEvent#itemKey}, kept through a refresh so that no row
 *     loses its own
 * @param titled whether titles arrived once, or could not be read
 * @param failure why GitHub could not list the events
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the rows read before stay on screen meanwhile
 * @param cursor the row under the cursor
 * @param note why Enter opened nothing, or what a copy reported
 * @param doneAt when the last read finished
 * @param fresh the ids of the events a read found beyond the rows, marked until the user leaves the feed
 * @param waitId id of the wait before the next read: a wait with another id is over; 0 when none runs
 * @param interval how long GitHub asks to wait between two reads
 * @param filter the keyword typed after {@code /}, kept between runs; its stale flag and order are not used here
 * @param source whose activity the rows are
 * @param choosing the row under the cursor of the source popup opened with {@code c}, empty while it is closed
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
        Optional<Instant> doneAt,
        Set<String> fresh,
        long waitId,
        Duration interval,
        ListFilter filter,
        FeedSource source,
        Optional<Integer> choosing) {

    /** How long to wait between two reads until GitHub names its own interval. */
    static final Duration POLL_INTERVAL = Duration.ofSeconds(60);

    /** The qualifiers the keyword knows, suggested while it is typed. */
    public static final List<String> QUALIFIERS = qualifiers();

    /** Under this many events kept by the keyword, the feed says that it cannot look past what GitHub listed. */
    public static final int FEW = 20;

    public Feed {
        groups = groups.map(List::copyOf);
        titles = Map.copyOf(titles);
        fresh = Set.copyOf(fresh);
        filter = filter == null ? ListFilter.initial() : filter;
    }

    private static List<String> qualifiers() {
        List<String> all = new ArrayList<>(List.of("repo:", "actor:"));
        Arrays.stream(Kind.values()).forEach(kind -> all.add("type:" + kind.word()));
        return List.copyOf(all);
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
                Optional.empty(),
                Set.of(),
                0,
                POLL_INTERVAL,
                ListFilter.initial(),
                FeedSource.RECEIVED,
                Optional.empty());
    }

    /** Whether the feed was asked for at least once. */
    public boolean asked() {
        return requestId != 0;
    }

    /** The groups the keyword keeps, each with the events it keeps. */
    public List<FeedGroup> rows() {
        return kept(groups.orElse(List.of()));
    }

    /** How many events the keyword keeps. */
    public int kept() {
        return rows().stream().mapToInt(FeedGroup::size).sum();
    }

    /** Whether the keyword hides any event. */
    public boolean filtered() {
        return kept() < events;
    }

    /** Whether the keyword keeps so few events that what GitHub could not list may be missed. */
    public boolean few() {
        return filtered() && kept() < FEW;
    }

    public boolean typing() {
        return filter.typing();
    }

    private List<FeedGroup> kept(List<FeedGroup> all) {
        FilterQuery query = FilterQuery.parse(filter.keyword());
        if (query.isEmpty()) {
            return all;
        }
        List<FeedGroup> rows = new ArrayList<>();
        for (FeedGroup group : all) {
            List<FeedEvent> events = group.events().stream()
                    .filter(event -> query.matches(event, this::matchesText, Feed::matchesQualifier))
                    .toList();
            if (events.size() == group.size()) {
                rows.add(group);
            } else if (!events.isEmpty()) {
                rows.add(new FeedGroup(events));
            }
        }
        return rows;
    }

    private boolean matchesText(FeedEvent event, FilterQuery.Term term) {
        String needle = term.text();
        return contains(event.actor(), needle)
                || contains(event.verb(), needle)
                || contains(about(event), needle)
                || contains(event.repo().fullName(), needle)
                || contains(event.kind().word(), needle);
    }

    /** A qualified term, or empty when the key is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(FeedEvent event, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "type" -> Optional.of(event.kind().word().equals(value));
            case "repo" -> Optional.of(contains(event.repo().fullName(), value));
            case "actor" -> Optional.of(contains(event.actor(), value));
            default -> Optional.empty();
        };
    }

    public int clampedCursor() {
        return Clamp.index(cursor, rows().size());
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

    /**
     * The feed of another source, empty until it is read: rows of the source before would say the wrong thing. The
     * titles stay, since they are named by repository and number.
     */
    Feed from(FeedSource value) {
        return new Feed(
                requestId,
                Optional.empty(),
                0,
                titles,
                titled,
                Optional.empty(),
                false,
                false,
                0,
                Optional.empty(),
                Optional.empty(),
                Set.of(),
                0,
                interval,
                filter,
                value,
                Optional.empty());
    }

    /**
     * The sources the popup of {@code c} lists, in the order {@code c} cycles them: what you follow, your own activity,
     * the repository shown when it is not one of the organisations, then each of your organisations.
     */
    public static List<FeedSource> choices(FeedSource shown, List<String> organisations) {
        List<FeedSource> sources = new ArrayList<>(List.of(FeedSource.RECEIVED, FeedSource.MINE));
        if (shown instanceof FeedSource.Repository) {
            sources.add(shown);
        }
        organisations.forEach(org -> sources.add(new FeedSource.Organisation(org)));
        return List.copyOf(sources);
    }

    /** The source popup opened with its cursor on {@code row}, or closed with empty. */
    Feed withChooser(Optional<Integer> value) {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, cursor, note, doneAt, fresh,
                waitId, interval, filter, source, value);
    }

    Feed withCursor(int value) {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, value, note, doneAt, fresh, waitId,
                interval, filter, source, choosing);
    }

    /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
    Feed withFilter(ListFilter value) {
        int next = value.keyword().equals(filter.keyword()) ? cursor : 0;
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, next, note, doneAt, fresh, waitId,
                interval, value, source, choosing);
    }

    Feed moved(int delta) {
        return withCursor(clampedCursor() + delta);
    }

    Feed withNote(Optional<Note> value) {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, cursor, value, doneAt, fresh,
                waitId, interval, filter, source, choosing);
    }

    Feed requesting(long id) {
        return new Feed(
                id,
                groups,
                events,
                titles,
                titled,
                Optional.empty(),
                false,
                true,
                cursor,
                note,
                doneAt,
                fresh,
                waitId,
                interval,
                filter,
                source,
                choosing);
    }

    /** How many of the events the keyword keeps are marked new. */
    public int freshKept() {
        return fresh.isEmpty()
                ? 0
                : (int) rows().stream()
                        .flatMap(group -> group.events().stream())
                        .filter(event -> fresh.contains(event.id()))
                        .count();
    }

    /** Whether the row holds an event marked new: see {@code fresh}. */
    public boolean isNew(FeedGroup group) {
        return !fresh.isEmpty() && group.events().stream().anyMatch(event -> fresh.contains(event.id()));
    }

    /**
     * New events, newest first: the cursor stays on the row that holds the event it was on. An event no group read held,
     * filtered or not, is marked new, unless this is the first read, where every event would be. GitHub lists some events late, so
     * an event is new by its id, not by its time.
     */
    Feed withEvents(List<FeedEvent> value, Instant at) {
        List<FeedGroup> next = FeedGroup.of(value);
        List<FeedGroup> shown = kept(next);
        int row = selected()
                .map(group -> indexOf(shown, group.newest().id()))
                .filter(index -> index >= 0)
                .orElse(cursor);
        Set<String> known = groups.orElse(List.of()).stream()
                .flatMap(group -> group.events().stream())
                .map(FeedEvent::id)
                .collect(Collectors.toSet());
        Set<String> marked = new HashSet<>();
        if (groups.isPresent()) {
            value.stream()
                    .map(FeedEvent::id)
                    .filter(id -> fresh.contains(id) || !known.contains(id))
                    .forEach(marked::add);
        }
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
                Optional.of(at),
                marked,
                waitId,
                interval,
                filter,
                source,
                choosing);
    }

    /** GitHub answered that no event arrived since the last read: the rows stay as they are. */
    Feed unchanged(Instant at) {
        return new Feed(
                requestId,
                groups,
                events,
                titles,
                titled,
                Optional.empty(),
                false,
                false,
                cursor,
                note,
                Optional.of(at),
                fresh,
                waitId,
                interval,
                filter,
                source,
                choosing);
    }

    /** A wait of {@code value} before the next read has started, under {@code id}. */
    Feed waiting(long id, Duration value) {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, cursor, note, doneAt, fresh, id,
                value, filter, source, choosing);
    }

    /** The wait is over, or was dropped: the next read is due. */
    Feed due() {
        return waiting(0, interval);
    }

    /** The feed put back after another source took its place: its read and its wait were dropped, so the next is due. */
    Feed interrupted() {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, false, cursor, note, doneAt, fresh, 0,
                interval, filter, source, choosing);
    }

    /** The user has seen the new events: none is marked any more. */
    Feed seen() {
        return new Feed(
                requestId, groups, events, titles, titled, failure, signIn, loading, cursor, note, doneAt, Set.of(),
                waitId, interval, filter, source, choosing);
    }

    /** With the titles of the rows on screen, or as many as could be read. */
    Feed withTitles(Map<String, String> value) {
        Map<String, String> next = new HashMap<>(titles);
        next.putAll(value);
        return withTitles(next, true);
    }

    /** With the titles an older read asked for, which never replace a newer one. */
    Feed withOlderTitles(Map<String, String> value) {
        Map<String, String> next = new HashMap<>(value);
        next.putAll(titles);
        return withTitles(next, titled);
    }

    private Feed withTitles(Map<String, String> all, boolean read) {
        return new Feed(
                requestId, groups, events, all, read, failure, signIn, loading, cursor, note, doneAt, fresh, waitId,
                interval, filter, source, choosing);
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
                Optional.of(at),
                fresh,
                waitId,
                interval,
                filter,
                source,
                choosing);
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
                Optional.of(at),
                fresh,
                waitId,
                interval,
                filter,
                source,
                choosing);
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
