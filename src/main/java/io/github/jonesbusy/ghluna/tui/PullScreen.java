package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullDetail.Checks;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.Review;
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
 * The pull request open on a repository's pull requests tab, or opened from the dashboard. Each part GitHub is asked
 * for arrives on its own, so a slow one, often the checks, never holds back the others; an empty part has not
 * arrived yet. {@code loading} holds the request each part waits for: an answer to an older request is dropped, and a
 * reload of one part leaves the others' requests alone. {@code fromDashboard} is where Esc goes back to.
 *
 * @param head the pull request itself: title, state, merge status, assignees and labels
 * @param failures why a part could not be read, by part
 * @param cursor the row under the cursor in the conversation: the description, then the comments
 * @param popup the title editor, the label picker or the diff, over the screen
 * @param updatedAt when the last read of the screen finished: every part it asked for had answered
 * @param linked the issues the pull request closes when it merges
 * @param back the pull request or issue J left for this one: Esc goes back to it
 * @param mentions the pull requests and issues the conversation mentions
 * @param left the repository J left for this one, with its screen: Esc goes back to it
 * @param events what happened between the comments: labels, assignees, references, closes, renames, pushes
 * @param pending the line comments of the user's review, kept here until {@code w} submits them with it
 * @param stack the stack of pull requests it is in, read when {@code S}, {@code [} or {@code ]} first asks for it
 */
public record PullScreen(
        int number,
        Optional<PullRequest> head,
        Optional<List<Review>> reviews,
        Optional<List<Comment>> comments,
        Optional<Checks> checks,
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
        List<PendingComment> pending,
        Mentions mentions,
        Optional<AppState.OpenRepo> left,
        Optional<List<TimelineEvent>> events,
        StackRead stack)
        implements DetailScreen {

    /** What the screen asks GitHub for, each on its own. The checks need the head commit, so they follow the head. */
    public enum Part {
        HEAD,
        REVIEWS,
        COMMENTS,
        CHECKS,
        LINKED,
        EVENTS;

        public static Set<Part> all() {
            return EnumSet.allOf(Part.class);
        }
    }

    public PullScreen {
        reviews = reviews.map(List::copyOf);
        comments = comments.map(List::copyOf);
        events = events.map(List::copyOf);
        linked = linked.map(Linked::openFirst);
        pending = List.copyOf(pending);
        failures = Map.copyOf(failures);
        loading = Map.copyOf(loading);
        stack = stack == null ? StackRead.NONE : stack;
    }

    public static PullScreen opening(int number, boolean fromDashboard) {
        return new PullScreen(
                number,
                Optional.empty(),
                Optional.empty(),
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
                List.of(),
                Mentions.NONE,
                Optional.empty(),
                Optional.empty(),
                StackRead.NONE);
    }

    /**
     * The pull request with whatever else has arrived: what the proposals and the merge status read. Empty until the
     * head arrives; the parts still missing read as empty.
     */
    public Optional<PullDetail> detail() {
        return head.map(pull -> new PullDetail(
                pull, reviews.orElse(List.of()), comments.orElse(List.of()), checks.orElse(Checks.none())));
    }

    /** Why the pull request itself could not be read: the screen has nothing to show then. */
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

    public PullScreen withUpdatedAt(Instant value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withPending(List<PendingComment> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                mentions,
                left,
                events,
                stack);
    }

    /** Whether GitHub has been asked for the part and has not answered yet. What was shown before stays meanwhile. */
    public boolean loading(Part part) {
        return loading.containsKey(part);
    }

    /** Moves the cursor over the conversation, clamped to it: the same clamping a list gets. */
    public PullScreen moved(int delta) {
        int last = Math.max(0, rowCount() - 1);
        return withCursor(Math.min(Math.max(clampedCursor() + delta, 0), last));
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rowCount() - 1));
    }

    private int rowCount() {
        return (head.isPresent() ? 1 : 0)
                + comments.map(List::size).orElse(0)
                + reviews.map(list -> (int) list.stream()
                                .filter(review -> review.text().isPresent())
                                .count())
                        .orElse(0);
    }

    /** Asks for the parts again under {@code requestId}: only that request's answers are taken for them. */
    public PullScreen requesting(Set<Part> parts, long requestId) {
        Map<Part, Long> next = new HashMap<>(loading);
        parts.forEach(part -> next.put(part, requestId));
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    private boolean awaits(Part part, long requestId) {
        Long awaited = loading.get(part);
        return awaited != null && awaited == requestId;
    }

    /** The part is answered: it no longer loads. */
    private Map<Part, Long> done(Part part, Map<Part, Long> from) {
        Map<Part, Long> next = new HashMap<>(from);
        next.remove(part);
        return next;
    }

    private Map<Part, String> cleared(Part part) {
        Map<Part, String> next = new HashMap<>(failures);
        next.remove(part);
        return next;
    }

    public PullScreen withHead(long requestId, PullRequest value) {
        if (!awaits(Part.HEAD, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                Optional.of(value),
                reviews,
                comments,
                checks,
                cleared(Part.HEAD),
                done(Part.HEAD, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withReviews(long requestId, List<Review> value) {
        if (!awaits(Part.REVIEWS, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                head,
                Optional.of(value),
                comments,
                checks,
                cleared(Part.REVIEWS),
                done(Part.REVIEWS, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    /** Reads clamp the cursor to the new list, so a shorter list after a refresh never points past its end. */
    public PullScreen withComments(long requestId, List<Comment> value) {
        if (!awaits(Part.COMMENTS, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                head,
                reviews,
                Optional.of(value),
                checks,
                cleared(Part.COMMENTS),
                done(Part.COMMENTS, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withEvents(long requestId, List<TimelineEvent> value) {
        if (!awaits(Part.EVENTS, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
                cleared(Part.EVENTS),
                done(Part.EVENTS, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                Optional.of(value),
                stack);
    }

    public PullScreen withChecks(long requestId, Checks value) {
        if (!awaits(Part.CHECKS, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                Optional.of(value),
                cleared(Part.CHECKS),
                done(Part.CHECKS, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    /** Every part at once, as one answer to {@code requestId}. A detail carries no link: it closes no issue. */
    public PullScreen withDetail(long requestId, PullDetail value) {
        return withHead(requestId, value.pull())
                .withReviews(requestId, value.reviews())
                .withComments(requestId, value.comments())
                .withChecks(requestId, value.checks())
                .withLinked(requestId, List.of())
                .withEvents(requestId, List.of());
    }

    /** A part could not be read. What was shown before stays, with the reason next to it. */
    public PullScreen withLinked(long requestId, List<Linked> value) {
        if (!awaits(Part.LINKED, requestId)) {
            return this;
        }
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
                cleared(Part.LINKED),
                done(Part.LINKED, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                Optional.of(value),
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    @Override
    public PullScreen withBack(Optional<DetailScreen> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withFailure(long requestId, Part part, String message) {
        if (!awaits(part, requestId)) {
            return this;
        }
        Map<Part, String> next = new HashMap<>(failures);
        next.put(part, message);
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
                next,
                done(part, loading),
                cursor,
                proposed,
                running,
                note,
                popup,
                fromDashboard,
                updatedAt,
                linked,
                back,
                pending,
                mentions,
                left,
                events,
                stack);
    }

    @Override
    public PullScreen withCursor(int value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withProposed(Optional<PullOperation> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withRunning(Optional<PullOperation> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withNote(Optional<Note> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    public PullScreen withPopup(Optional<PullPopup> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                stack);
    }

    /**
     * The popup the keys go to: the diff, the commits or the checks, or an editor that has not been turned into a
     * proposal yet. While a rename or a label change waits for Enter, its editor stays behind the confirm line, and Esc
     * brings it back. A comment's composer also waits while the comment is posted, so a refused comment comes back with
     * its text, and so does the relations list while it changes. A popup opened while another change runs shows.
     */
    public Optional<PullPopup> shownPopup() {
        return popup.filter(value -> value instanceof PullPopup.Diff
                || value instanceof PullPopup.Commits
                || value instanceof PullPopup.Checks
                || (proposed.isEmpty()
                        && (running.isEmpty()
                                || !(value instanceof PullPopup.Compose || value instanceof PullPopup.Relations))));
    }

    @Override
    public Optional<Lock> lock() {
        return head.map(PullRequest::lock);
    }

    @Override
    public Optional<Subscription> subscription() {
        return head.flatMap(PullRequest::subscription);
    }

    /** The rename or label change the editor holds: what a confirmed proposal writes. */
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
            case PullPopup.Checks checks -> checks.change();
            case PullPopup.Merge ignored -> Optional.<PullChange>empty();
            case PullPopup.Moderate moderate -> moderate.change();
            case PullPopup.React react -> react.change();
            case PullPopup.Copilot copilot -> copilot.change();
            case PullPopup.Update update -> update.change();
            case PullPopup.Lock lock -> lock.change();
            case PullPopup.Relations relations -> relations.change();
        });
    }

    /**
     * The rows of the comments tile: the description first, once the pull request has arrived, then the comments and
     * the texts of the reviews, newest first. The description reads as a comment by the author, and a review's text as
     * a comment by its reviewer.
     */
    public List<Comment> conversation() {
        List<Comment> rows = new ArrayList<>();
        head.ifPresent(pull -> rows.add(
                new Comment(pull.author(), Instant.EPOCH, pull.body(), false).withReactions(pull.reactions())));
        List<Comment> said = comments.orElse(List.of());
        List<Comment> reviewed = reviewTexts();
        // Both are newest first: merged in one pass, a comment before a review's text written at the same instant
        int left = 0;
        int right = 0;
        while (left < said.size() || right < reviewed.size()) {
            boolean comment = right == reviewed.size()
                    || (left < said.size()
                            && !said.get(left)
                                    .createdAt()
                                    .isBefore(reviewed.get(right).createdAt()));
            rows.add(comment ? said.get(left++) : reviewed.get(right++));
        }
        return rows;
    }

    /** The texts of the reviews, newest first: GitHub lists reviews oldest first. */
    private List<Comment> reviewTexts() {
        List<Comment> texts = new ArrayList<>();
        reviews.orElse(List.of()).forEach(review -> review.text().ifPresent(texts::add));
        return texts.reversed();
    }

    /** Whether the row is the description rather than a comment. */
    public boolean isDescription(int row) {
        return row == 0 && head.isPresent();
    }

    @Override
    public PullScreen withMentions(Mentions value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                value,
                left,
                events,
                stack);
    }

    @Override
    public boolean conversationRead() {
        return head.isPresent()
                && !loading.containsKey(Part.HEAD)
                && !loading.containsKey(Part.COMMENTS)
                && !loading.containsKey(Part.REVIEWS);
    }

    @Override
    public PullScreen withLeft(Optional<AppState.OpenRepo> value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                value,
                events,
                stack);
    }

    /** The same screen with its stack read, or asked for. */
    public PullScreen withStack(StackRead value) {
        return new PullScreen(
                number,
                head,
                reviews,
                comments,
                checks,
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
                pending,
                mentions,
                left,
                events,
                value);
    }
}
