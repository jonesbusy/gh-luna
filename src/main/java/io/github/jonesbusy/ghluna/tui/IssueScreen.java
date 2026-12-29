package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The issue open on a repository's issues tab, or opened from the dashboard. The issue and its comments are read side
 * by side and each arrives on its own; {@code reads} holds the request each part waits for, so an answer to an older
 * request is dropped.
 *
 * @param head the issue itself: title, state, description, assignees and labels
 * @param reads why a part could not be read, and the request each part waits for
 * @param cursor the row under the cursor in the conversation: the description, then the comments
 * @param popup the title editor or the label picker, over the screen
 * @param updatedAt when the last read of the screen finished: every part it asked for had answered
 * @param linked the pull requests that close the issue, open, merged or closed
 * @param back the pull request or issue J left for this one: Esc goes back to it
 * @param mentions the pull requests and issues the conversation mentions
 * @param left the repository J left for this one, with its screen: Esc goes back to it
 * @param branches the branches linked to the issue, read with {@code linked}
 * @param events what happened between the comments: labels, assignees, references, closes, renames, pushes
 */
public record IssueScreen(
        int number,
        Optional<Issue> head,
        Optional<List<Comment>> comments,
        PartReads<IssueScreen.Part> reads,
        int cursor,
        OperationState operation,
        Optional<PullPopup> popup,
        boolean fromDashboard,
        Optional<Instant> updatedAt,
        Optional<List<Linked>> linked,
        Optional<DetailScreen> back,
        Mentions mentions,
        Optional<AppState.OpenRepo> left,
        Optional<List<TimelineEvent>> events,
        List<LinkedBranch> branches)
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
        branches = List.copyOf(branches);
    }

    Map<Part, String> failures() {
        return reads.failures();
    }

    Map<Part, Long> loading() {
        return reads.loading();
    }

    @Override
    public Optional<PullOperation> proposed() {
        return operation.proposed();
    }

    @Override
    public Optional<PullOperation> running() {
        return operation.running();
    }

    @Override
    public Optional<Note> note() {
        return operation.note();
    }

    public static IssueScreen opening(int number, boolean fromDashboard) {
        return new IssueScreen(
                number,
                Optional.empty(),
                Optional.empty(),
                PartReads.none(),
                0,
                OperationState.NONE,
                Optional.empty(),
                fromDashboard,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Mentions.NONE,
                Optional.empty(),
                Optional.empty(),
                List.of());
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
        return reads.failure(part);
    }

    /** Whether any part is still on its way: {@code r} waits for it, and the status bar says so. */
    public boolean busy() {
        return reads.busy();
    }

    /** Whether GitHub has been asked for the part and has not answered yet. What was shown before stays meanwhile. */
    public boolean loading(Part part) {
        return reads.loading(part);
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
        return Clamp.index(cursor, conversation().size());
    }

    @Override
    public Optional<PullPopup> shownPopup() {
        return popup.filter(value -> proposed().isEmpty() && running().isEmpty());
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
        return popup.flatMap(PullPopup::change);
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        int number = IssueScreen.this.number;
        Optional<Issue> head = IssueScreen.this.head;
        Optional<List<Comment>> comments = IssueScreen.this.comments;
        PartReads<Part> reads = IssueScreen.this.reads;
        int cursor = IssueScreen.this.cursor;
        OperationState operation = IssueScreen.this.operation;
        Optional<PullPopup> popup = IssueScreen.this.popup;
        boolean fromDashboard = IssueScreen.this.fromDashboard;
        Optional<Instant> updatedAt = IssueScreen.this.updatedAt;
        Optional<List<Linked>> linked = IssueScreen.this.linked;
        Optional<DetailScreen> back = IssueScreen.this.back;
        Mentions mentions = IssueScreen.this.mentions;
        Optional<AppState.OpenRepo> left = IssueScreen.this.left;
        Optional<List<TimelineEvent>> events = IssueScreen.this.events;
        List<LinkedBranch> branches = IssueScreen.this.branches;

        IssueScreen made() {
            return new IssueScreen(
                    number,
                    head,
                    comments,
                    reads,
                    cursor,
                    operation,
                    popup,
                    fromDashboard,
                    updatedAt,
                    linked,
                    back,
                    mentions,
                    left,
                    events,
                    branches);
        }
    }

    private IssueScreen copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    /** Asks for the parts again under {@code requestId}: only that request's answers are taken for them. */
    public IssueScreen requesting(Set<Part> parts, long requestId) {
        return copy(next -> next.reads = reads.requesting(parts, requestId));
    }

    public IssueScreen withHead(long requestId, Issue value) {
        if (!reads.awaits(Part.HEAD, requestId)) {
            return this;
        }
        return copy(next -> {
            next.head = Optional.of(value);
            next.reads = reads.answered(Part.HEAD);
        });
    }

    public IssueScreen withComments(long requestId, List<Comment> value) {
        if (!reads.awaits(Part.COMMENTS, requestId)) {
            return this;
        }
        return copy(next -> {
            next.comments = Optional.of(value);
            next.reads = reads.answered(Part.COMMENTS);
        });
    }

    public IssueScreen withEvents(long requestId, List<TimelineEvent> value) {
        if (!reads.awaits(Part.EVENTS, requestId)) {
            return this;
        }
        return copy(next -> {
            next.reads = reads.answered(Part.EVENTS);
            next.events = Optional.of(value);
        });
    }

    public IssueScreen withLinked(long requestId, List<Linked> value, List<LinkedBranch> found) {
        if (!reads.awaits(Part.LINKED, requestId)) {
            return this;
        }
        return copy(next -> {
            next.reads = reads.answered(Part.LINKED);
            next.linked = Optional.of(value);
            next.branches = found;
        });
    }

    public IssueScreen withBack(Optional<DetailScreen> value) {
        return copy(next -> next.back = value);
    }

    /** A part could not be read. What was shown before stays, with the reason next to it. */
    public IssueScreen withFailure(long requestId, Part part, String message) {
        if (!reads.awaits(part, requestId)) {
            return this;
        }
        return copy(next -> next.reads = reads.failed(part, message));
    }

    public IssueScreen withUpdatedAt(Instant value) {
        return copy(next -> next.updatedAt = Optional.of(value));
    }

    @Override
    public IssueScreen withCursor(int value) {
        return copy(next -> next.cursor = value);
    }

    @Override
    public IssueScreen withProposed(Optional<PullOperation> value) {
        return copy(next -> next.operation = operation.withProposed(value));
    }

    public IssueScreen withRunning(Optional<PullOperation> value) {
        return copy(next -> next.operation = operation.withRunning(value));
    }

    @Override
    public IssueScreen withNote(Optional<Note> value) {
        return copy(next -> next.operation = operation.withNote(value));
    }

    @Override
    public IssueScreen withPopup(Optional<PullPopup> value) {
        return copy(next -> next.popup = value);
    }

    @Override
    public IssueScreen withMentions(Mentions value) {
        return copy(next -> next.mentions = value);
    }

    @Override
    public boolean conversationRead() {
        return head.isPresent() && !reads.loading(Part.HEAD) && !reads.loading(Part.COMMENTS);
    }

    public IssueScreen withLeft(Optional<AppState.OpenRepo> value) {
        return copy(next -> next.left = value);
    }
}
