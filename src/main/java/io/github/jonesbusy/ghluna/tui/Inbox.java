package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.NotificationsClient;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * The inbox: the signed-in user's GitHub notifications, one list. It is read once at start, so the header can count the
 * unread threads, again with {@code r}, and after a read or a done. A key only proposes a change on the marked threads,
 * or on the one under the cursor; Enter confirms it. Opening a thread changes nothing on GitHub.
 *
 * <p>The keyword typed after {@code /} is a {@link FilterQuery}: plain words must each appear in the title, the
 * repository, the number, the reason or the kind, and these qualifiers narrow on one field: {@code repo:},
 * {@code reason:} and {@code is:} ({@code unread}, {@code read}, {@code pr}, {@code issue}, {@code release},
 * {@code discussion}, {@code commit}, {@code ci}, {@code alert}). A leading {@code -} excludes.
 *
 * @param requestId id of the latest read of the inbox: an answer with another id is dropped
 * @param threads the threads GitHub listed; empty until it answered once
 * @param failure why GitHub could not list them
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the threads read before stay on screen meanwhile
 * @param unreadOnly whether GitHub is asked for unread threads only; read ones are listed too at first, as on GitHub,
 *     and {@code c} switches
 * @param cursor the row under the cursor, among the rows the filter keeps
 * @param filter the keyword typed after {@code /}; its stale flag and order are not used here
 * @param sort the order of the rows
 * @param triage the marks, and the change proposed or running on them
 * @param doneAt when the last read finished
 */
public record Inbox(
        long requestId,
        Optional<List<Notification>> threads,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        boolean unreadOnly,
        int cursor,
        ListFilter filter,
        InboxSort sort,
        Triage triage,
        Optional<Instant> doneAt) {

    /** The qualifiers the keyword knows, suggested while it is typed. */
    public static final List<String> QUALIFIERS = List.of(
            "repo:",
            "reason:",
            "is:unread",
            "is:read",
            "is:pr",
            "is:issue",
            "is:release",
            "is:discussion",
            "is:commit",
            "is:ci",
            "is:alert");

    /**
     * The marked threads, the change proposed on them, and the change running. {@code note} is what the last run
     * reported, or why a key was refused.
     */
    public record Triage(
            List<Notification> marked, Optional<Proposal> proposed, Optional<Running> running, Optional<Note> note) {

        /** A change waiting for Enter, and the threads it names: the marked ones, or the one under the cursor. */
        public record Proposal(InboxOperation operation, List<Notification> threads) {

            public Proposal {
                threads = List.copyOf(threads);
            }
        }

        /** A change in progress: {@code requestId} tells its result apart from any other. */
        public record Running(long requestId, InboxOperation operation, int count) {}

        public Triage {
            marked = List.copyOf(marked);
        }

        public static Triage none() {
            return new Triage(List.of(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        public boolean isMarked(Notification thread) {
            return marked.stream().anyMatch(other -> other.id().equals(thread.id()));
        }

        /** Changing the marks drops a proposal: it named the old marks. */
        Triage toggled(Notification thread) {
            List<Notification> next = new ArrayList<>(marked);
            if (!next.removeIf(other -> other.id().equals(thread.id()))) {
                next.add(thread);
            }
            return new Triage(next, Optional.empty(), running, Optional.empty());
        }

        /** Marks every thread shown, or unmarks them when all are marked; the marks on other threads stay. */
        Triage toggledAll(List<Notification> shown) {
            List<Notification> missing =
                    shown.stream().filter(thread -> !isMarked(thread)).toList();
            List<Notification> next = new ArrayList<>(marked);
            if (missing.isEmpty()) {
                Set<String> ids = shown.stream().map(Notification::id).collect(Collectors.toSet());
                next.removeIf(thread -> ids.contains(thread.id()));
            } else {
                next.addAll(missing);
            }
            return new Triage(next, Optional.empty(), running, Optional.empty());
        }

        Triage proposing(InboxOperation operation, List<Notification> threads) {
            return new Triage(marked, Optional.of(new Proposal(operation, threads)), running, Optional.empty());
        }

        Triage started(long requestId, Proposal proposal) {
            return new Triage(
                    marked,
                    Optional.empty(),
                    Optional.of(new Running(
                            requestId, proposal.operation(), proposal.threads().size())),
                    Optional.empty());
        }

        Triage finished(Note summary) {
            return new Triage(marked, Optional.empty(), Optional.empty(), Optional.of(summary));
        }

        Triage withNote(Optional<Note> value) {
            return new Triage(marked, proposed, running, value);
        }

        /** Keeps the marks and proposed threads that pass; a proposal with nothing left goes too. */
        Triage retaining(Predicate<Notification> keep) {
            Optional<Proposal> left = proposed.map(proposal -> new Proposal(
                            proposal.operation(),
                            proposal.threads().stream().filter(keep).toList()))
                    .filter(proposal -> !proposal.threads().isEmpty());
            return new Triage(marked.stream().filter(keep).toList(), left, running, note);
        }

        /** Esc: cancels a proposal first, then drops the marks, then the note. A running change is not cancelled. */
        Triage escaped() {
            if (proposed.isPresent()) {
                return new Triage(marked, Optional.empty(), running, note);
            }
            if (!marked.isEmpty()) {
                return new Triage(List.of(), Optional.empty(), running, Optional.empty());
            }
            return withNote(Optional.empty());
        }

        boolean escapable() {
            return proposed.isPresent() || !marked.isEmpty() || note.isPresent();
        }
    }

    public Inbox {
        threads = threads.map(List::copyOf);
        filter = filter == null ? ListFilter.initial() : filter;
        sort = sort == null ? InboxSort.NEWEST : sort;
        triage = triage == null ? Triage.none() : triage;
    }

    public static Inbox initial() {
        return new Inbox(
                0,
                Optional.empty(),
                Optional.empty(),
                false,
                false,
                false,
                0,
                ListFilter.initial(),
                InboxSort.NEWEST,
                Triage.none(),
                Optional.empty());
    }

    /** Whether the inbox was asked for at least once. */
    public boolean asked() {
        return requestId != 0;
    }

    /** Every thread GitHub listed, before the keyword. */
    public List<Notification> allRows() {
        return threads.orElse(List.of());
    }

    /** The threads the keyword keeps, in the chosen order. */
    public List<Notification> rows() {
        FilterQuery query = FilterQuery.parse(filter.keyword());
        return sort.sorted(allRows().stream()
                .filter(thread -> query.matches(thread, Inbox::matchesText, Inbox::matchesQualifier))
                .toList());
    }

    /** How many of the listed threads are unread: the header shows it. */
    public long unread() {
        return allRows().stream().filter(Notification::unread).count();
    }

    /** Whether GitHub may have more than the page it was asked for. */
    public boolean more() {
        return allRows().size() >= NotificationsClient.LIMIT;
    }

    public int clampedCursor() {
        return Clamp.index(cursor, rows().size());
    }

    public Optional<Notification> selected() {
        List<Notification> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public boolean typing() {
        return filter.typing();
    }

    public boolean isMarked(Notification thread) {
        return triage.isMarked(thread);
    }

    /** The threads a change acts on: the marked ones, or the one under the cursor. */
    public List<Notification> targets() {
        if (!triage.marked().isEmpty()) {
            return triage.marked();
        }
        return selected().map(List::of).orElse(List.of());
    }

    Inbox moved(int delta) {
        return withCursor(clampedCursor() + delta);
    }

    Inbox withCursor(int value) {
        return new Inbox(requestId, threads, failure, signIn, loading, unreadOnly, value, filter, sort, triage, doneAt);
    }

    Inbox requesting(long id) {
        return new Inbox(id, threads, Optional.empty(), false, true, unreadOnly, cursor, filter, sort, triage, doneAt);
    }

    /** New threads keep the cursor on the thread it was on, when it is still listed; marks on gone threads go. */
    Inbox withThreads(List<Notification> value, Instant at) {
        Optional<Notification> before = selected();
        List<String> ids = value.stream().map(Notification::id).toList();
        Inbox next = new Inbox(
                requestId,
                Optional.of(value),
                Optional.empty(),
                false,
                false,
                unreadOnly,
                cursor,
                filter,
                sort,
                triage.running().isPresent() ? triage : triage.retaining(thread -> ids.contains(thread.id())),
                Optional.of(at));
        return next.anchored(before);
    }

    Inbox withFailure(String message, Instant at) {
        return new Inbox(
                requestId,
                threads,
                Optional.of(message),
                false,
                false,
                unreadOnly,
                cursor,
                filter,
                sort,
                triage,
                Optional.of(at));
    }

    Inbox needingSignIn(Instant at) {
        return new Inbox(
                requestId,
                threads,
                Optional.empty(),
                true,
                false,
                unreadOnly,
                cursor,
                filter,
                sort,
                triage,
                Optional.of(at));
    }

    /** {@code c}: unread threads only, or read ones too. The marks go: they named threads of the other list. */
    Inbox toggledUnreadOnly() {
        return new Inbox(
                requestId, threads, failure, signIn, loading, !unreadOnly, 0, filter, sort, Triage.none(), doneAt);
    }

    /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
    Inbox withFilter(ListFilter value) {
        int next = value.keyword().equals(filter.keyword()) ? cursor : 0;
        return new Inbox(requestId, threads, failure, signIn, loading, unreadOnly, next, value, sort, triage, doneAt);
    }

    /** A new order keeps the cursor on the thread it was on. */
    Inbox withSort(InboxSort value) {
        Optional<Notification> before = selected();
        return new Inbox(
                        requestId, threads, failure, signIn, loading, unreadOnly, cursor, filter, value, triage, doneAt)
                .anchored(before);
    }

    Inbox withTriage(Triage value) {
        return new Inbox(requestId, threads, failure, signIn, loading, unreadOnly, cursor, filter, sort, value, doneAt);
    }

    /**
     * After a run: threads marked done leave the list, and so do threads marked read when only unread ones are listed;
     * otherwise they show as read. The threads it changed are unmarked and a failed one stays marked to try again. The
     * summary goes in the note.
     */
    Inbox applied(InboxResult result, Note summary) {
        Optional<Notification> before = selected();
        Function<Notification, Optional<Notification>> after = thread -> {
            if (!result.succeeded(thread.id())) {
                return Optional.of(thread);
            }
            return switch (result.operation()) {
                case DONE -> Optional.empty();
                case READ -> unreadOnly ? Optional.empty() : Optional.of(thread.read());
                case UNSUBSCRIBE -> Optional.of(thread);
            };
        };
        List<Notification> next =
                allRows().stream().map(after).flatMap(Optional::stream).toList();
        List<Notification> marks = triage.marked().stream()
                .filter(thread -> !result.succeeded(thread.id()))
                .toList();
        Inbox changed = new Inbox(
                requestId,
                threads.map(_ -> next),
                failure,
                signIn,
                loading,
                unreadOnly,
                cursor,
                filter,
                sort,
                new Triage(marks, Optional.empty(), Optional.empty(), Optional.of(summary)),
                doneAt);
        // A thread that left is gone: the cursor stays where it was, on the next one
        return before.filter(thread -> changed.indexOf(thread.id()) >= 0).isPresent()
                ? changed.anchored(before)
                : changed;
    }

    private Inbox anchored(Optional<Notification> before) {
        int index = before.map(thread -> indexOf(thread.id())).orElse(-1);
        return index < 0 ? this : withCursor(index);
    }

    private int indexOf(String id) {
        List<Notification> rows = rows();
        for (int index = 0; index < rows.size(); index++) {
            if (rows.get(index).id().equals(id)) {
                return index;
            }
        }
        return -1;
    }

    private static boolean matchesText(Notification thread, FilterQuery.Term term) {
        String needle = term.text();
        return contains(thread.title(), needle)
                || contains(thread.repo().fullName(), needle)
                || contains(thread.reasonWord(), needle)
                || contains(thread.subject().tag(), needle)
                || thread.number().stream().anyMatch(number -> contains("#" + number, needle));
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(Notification thread, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "repo" -> Optional.of(contains(thread.repo().fullName(), value));
            case "reason" ->
                Optional.of(contains(thread.reason(), value.replace('-', '_')) || contains(thread.reasonWord(), value));
            case "is" ->
                switch (value) {
                    case "unread" -> Optional.of(thread.unread());
                    case "read" -> Optional.of(!thread.unread());
                    case "pr" -> Optional.of(thread.subject() == Notification.Subject.PULL_REQUEST);
                    case "issue" -> Optional.of(thread.subject() == Notification.Subject.ISSUE);
                    case "release" -> Optional.of(thread.subject() == Notification.Subject.RELEASE);
                    case "discussion" -> Optional.of(thread.subject() == Notification.Subject.DISCUSSION);
                    case "commit" -> Optional.of(thread.subject() == Notification.Subject.COMMIT);
                    case "ci" -> Optional.of(thread.subject() == Notification.Subject.CHECK_SUITE);
                    case "alert" -> Optional.of(thread.subject() == Notification.Subject.ALERT);
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }
}
