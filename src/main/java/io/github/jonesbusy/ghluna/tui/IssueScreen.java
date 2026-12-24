package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The issue open on a repository's issues tab, or opened from the dashboard. The issue and its comments are read side
 * by side and each arrives on its own; {@code loading} holds the request each part waits for, so an answer to an older
 * request is dropped.
 *
 * @param head the issue itself: title, state, description, assignees and labels
 * @param failures why a part could not be read, by part
 * @param cursor the row under the cursor in the conversation: the description, then the comments
 * @param popup the title editor or the label picker, over the screen
 * @param updatedAt when the last read of the screen finished: every part it asked for had answered
 * @param linked the pull requests that close the issue, open, merged or closed
 * @param back the pull request or issue J left for this one: Esc goes back to it
 * @param mentions the pull requests and issues the conversation mentions
 * @param left the repository J left for this one, with its screen: Esc goes back to it
 * @param events what happened between the comments: labels, assignees, references, closes, renames, pushes
 */
public record IssueScreen(
        int number,
        Optional<Issue> head,
        Optional<List<Comment>> comments,
        Map<Part, String> failures,
        Map<Part, Long> loading,
        int cursor,
        Optional<PullOperation> proposed,
        Optional<PullOperation> running,
        Optional<Note> note,
        Optional<PullPopup> popup,
        boolean fromDashboard,
        Optional<Instant> updatedAt,
        Optional<List<Linked>> linked,
        Optional<DetailScreen> back,
        Mentions mentions,
        Optional<AppState.OpenRepo> left,
        Optional<List<TimelineEvent>> events)
        implements DetailScreen {

    /** What the screen asks GitHub for, each on its own. */
    public enum Part {
        HEAD,
        COMMENTS,
        LINKED,
        EVENTS;

        public static Set<Part> all() {
            return EnumSet.allOf(Part.class);
        }
    }

    public IssueScreen {
        comments = comments.map(List::copyOf);
        events = events.map(List::copyOf);
        linked = linked.map(Linked::openFirst);
        failures = Map.copyOf(failures);
        loading = Map.copyOf(loading);
    }

    public static IssueScreen opening(int number, boolean fromDashboard) {
        return new IssueScreen(
                number,
                Optional.empty(),
                Optional.empty(),
                Map.of(),
                Map.of(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                fromDashboard,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Mentions.NONE,
                Optional.empty(),
                Optional.empty());
    }

    /** Why the issue itself could not be read: the screen has nothing to show then. */
    public Optional<String> failure() {
        return failure(Part.HEAD);
    }

    @Override
    public Optional<String> eventsFailure() {
        return failure(Part.EVENTS);
    }

    public Optional<String> failure(Part part) {
        return Optional.ofNullable(failures.get(part));
    }

    /** Whether any part is still on its way: {@code r} waits for it, and the status bar says so. */
    public boolean busy() {
        return !loading.isEmpty();
    }

    /** Whether GitHub has been asked for the part and has not answered yet. What was shown before stays meanwhile. */
    public boolean loading(Part part) {
        return loading.containsKey(part);
    }

    @Override
    public List<Comment> conversation() {
        List<Comment> rows = new ArrayList<>();
        head.ifPresent(issue -> rows.add(
                new Comment(issue.author(), issue.createdAt(), issue.body(), false).withReactions(issue.reactions())));
        comments.ifPresent(rows::addAll);
        return rows;
    }

    @Override
    public boolean isDescription(int row) {
        return row == 0 && head.isPresent();
    }

    @Override
    public IssueScreen moved(int delta) {
        int last = Math.max(0, conversation().size() - 1);
        return withCursor(Math.min(Math.max(clampedCursor() + delta, 0), last));
    }

    @Override
    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, conversation().size() - 1));
    }

    @Override
    public Optional<PullPopup> shownPopup() {
        return popup.filter(value -> proposed.isEmpty() && running.isEmpty());
    }

    @Override
    public Optional<Lock> lock() {
        return head.map(Issue::lock);
    }

    @Override
    public Optional<Subscription> subscription() {
        return head.flatMap(Issue::subscription);
    }

    @Override
    public Optional<PullChange> change() {
        return popup.flatMap(value -> switch (value) {
            case PullPopup.Title title -> title.change();
            case PullPopup.Labels labels -> labels.change();
            case PullPopup.Body body -> body.change();
            case PullPopup.Compose compose -> compose.change();
            case PullPopup.Diff ignored -> Optional.<PullChange>empty();
            case PullPopup.ReviewCompose ignored -> Optional.<PullChange>empty();
            case PullPopup.Review ignored -> Optional.<PullChange>empty();
            case PullPopup.Commits ignored -> Optional.<PullChange>empty();
            case PullPopup.Links ignored -> Optional.<PullChange>empty();
            case PullPopup.Stack ignored -> Optional.<PullChange>empty();
            case PullPopup.StackMerge ignored -> Optional.<PullChange>empty();
            case PullPopup.Merge ignored -> Optional.<PullChange>empty();
            case PullPopup.Moderate moderate -> moderate.change();
            case PullPopup.React react -> react.change();
            case PullPopup.Copilot ignored -> Optional.<PullChange>empty();
            case PullPopup.Update ignored -> Optional.<PullChange>empty();
            case PullPopup.Lock lock -> lock.change();
            case PullPopup.Checks ignored -> Optional.<PullChange>empty();
            case PullPopup.Relations relations -> relations.change();
        });
    }

    /** Asks for the parts again under {@code requestId}: only that request's answers are taken for them. */
    public IssueScreen requesting(Set<Part> parts, long requestId) {
        Map<Part, Long> next = new HashMap<>(loading);
        parts.forEach(part -> next.put(part, requestId));
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                next,
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    private boolean awaits(Part part, long requestId) {
        Long awaited = loading.get(part);
        return awaited != null && awaited == requestId;
    }

    private Map<Part, Long> done(Part part) {
        Map<Part, Long> next = new HashMap<>(loading);
        next.remove(part);
        return next;
    }

    private Map<Part, String> cleared(Part part) {
        Map<Part, String> next = new HashMap<>(failures);
        next.remove(part);
        return next;
    }

    public IssueScreen withHead(long requestId, Issue value) {
        if (!awaits(Part.HEAD, requestId)) {
            return this;
        }
        return new IssueScreen(
                number,
                Optional.of(value),
                comments,
                cleared(Part.HEAD),
                done(Part.HEAD),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    public IssueScreen withComments(long requestId, List<Comment> value) {
        if (!awaits(Part.COMMENTS, requestId)) {
            return this;
        }
        return new IssueScreen(
                number,
                head,
                Optional.of(value),
                cleared(Part.COMMENTS),
                done(Part.COMMENTS),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    public IssueScreen withEvents(long requestId, List<TimelineEvent> value) {
        if (!awaits(Part.EVENTS, requestId)) {
            return this;
        }
        return new IssueScreen(
                number,
                head,
                comments,
                cleared(Part.EVENTS),
                done(Part.EVENTS),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                Optional.of(value));
    }

    public IssueScreen withLinked(long requestId, List<Linked> value) {
        if (!awaits(Part.LINKED, requestId)) {
            return this;
        }
        return new IssueScreen(
                number,
                head,
                comments,
                cleared(Part.LINKED),
                done(Part.LINKED),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                Optional.of(value),
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withBack(Optional<DetailScreen> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                value,
                mentions,
                left,
                events);
    }

    /** A part could not be read. What was shown before stays, with the reason next to it. */
    public IssueScreen withFailure(long requestId, Part part, String message) {
        if (!awaits(part, requestId)) {
            return this;
        }
        Map<Part, String> next = new HashMap<>(failures);
        next.put(part, message);
        return new IssueScreen(
                number,
                head,
                comments,
                next,
                done(part),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    public IssueScreen withUpdatedAt(Instant value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                Optional.of(value),
                linked,
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withCursor(int value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                value,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withProposed(Optional<PullOperation> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                value,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    public IssueScreen withRunning(Optional<PullOperation> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                value,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withNote(Optional<Note> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                value,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withPopup(Optional<PullPopup> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                note,
                value,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                left,
                events);
    }

    @Override
    public IssueScreen withMentions(Mentions value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                value,
                left,
                events);
    }

    @Override
    public boolean conversationRead() {
        return head.isPresent() && !loading.containsKey(Part.HEAD) && !loading.containsKey(Part.COMMENTS);
    }

    @Override
    public IssueScreen withLeft(Optional<AppState.OpenRepo> value) {
        return new IssueScreen(
                number,
                head,
                comments,
                failures,
                loading,
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                mentions,
                value,
                events);
    }
}
