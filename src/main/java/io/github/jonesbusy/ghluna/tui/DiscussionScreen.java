package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Conversation;
import io.github.jonesbusy.ghluna.github.DiscussionComment;
import io.github.jonesbusy.ghluna.github.DiscussionDetail;
import io.github.jonesbusy.ghluna.github.Subscription;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * One discussion, opened from its tab: its facts, then its conversation.
 *
 * @param requestId id of the latest read: an answer with another id is dropped
 * @param row the discussion as the tab listed it, shown until GitHub answers
 * @param conversation what GitHub answered; empty until it did once
 * @param loading whether more of the read is on its way; what was read before stays on screen meanwhile
 * @param failure why GitHub could not give it, or the rest of it
 * @param signIn whether there is no token to ask with
 * @param note what the last key reported
 */
public record DiscussionScreen(
        long requestId,
        int number,
        Optional<Discussion> row,
        Optional<Conversation> conversation,
        boolean loading,
        Optional<String> failure,
        boolean signIn,
        int cursor,
        Optional<AppState.OpenRepo.Note> note,
        Edit edit,
        Optional<String> focus,
        Map<String, String> labelIds) {
    record Edit(Optional<PullPopup> picker, Optional<DiscussionOperation> proposed, long running) {
        static final Edit NONE = new Edit(Optional.empty(), Optional.empty(), 0);

        boolean active() {
            return picker.isPresent() || proposed.isPresent() || running != 0;
        }
    }

    DiscussionScreen editing(Edit value) {
        return copy(next -> {
            next.edit = value;
            next.note = Optional.empty();
        });
    }

    /** What an entry of the conversation is. */
    enum Kind {
        DESCRIPTION,
        COMMENT,
        REPLY
    }

    /**
     * One entry of the conversation, a stop of the cursor.
     *
     * @param id GitHub's id of it, which the cursor follows over a refresh
     * @param replies the replies read under a comment
     * @param replyCount how many GitHub counts
     */
    record Entry(
            Kind kind,
            String id,
            Comment comment,
            String url,
            int upvotes,
            boolean upvoted,
            boolean answer,
            boolean deleted,
            int replies,
            int replyCount,
            DiscussionDetail.Permissions permissions) {

        private static Entry of(DiscussionComment comment, Kind kind) {
            return new Entry(
                    kind,
                    comment.id(),
                    comment.comment(),
                    comment.url(),
                    comment.upvotes(),
                    comment.upvoted(),
                    comment.answer(),
                    comment.deleted(),
                    comment.replies().size(),
                    comment.replyCount(),
                    comment.permissions());
        }
    }

    static DiscussionScreen linked(long id, int number) {
        return new DiscussionScreen(
                id,
                number,
                Optional.empty(),
                Optional.empty(),
                true,
                Optional.empty(),
                false,
                0,
                Optional.empty(),
                Edit.NONE,
                Optional.empty(),
                Map.of());
    }

    static DiscussionScreen opening(long id, Discussion row) {
        return new DiscussionScreen(
                id,
                row.number(),
                Optional.of(row),
                Optional.empty(),
                true,
                Optional.empty(),
                false,
                0,
                Optional.empty(),
                Edit.NONE,
                Optional.empty(),
                Map.of());
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        long requestId = DiscussionScreen.this.requestId;
        Optional<Conversation> conversation = DiscussionScreen.this.conversation;
        boolean loading = DiscussionScreen.this.loading;
        Optional<String> failure = DiscussionScreen.this.failure;
        boolean signIn = DiscussionScreen.this.signIn;
        Map<String, String> labelIds = DiscussionScreen.this.labelIds;
        Optional<String> focus = DiscussionScreen.this.focus;
        Edit edit = DiscussionScreen.this.edit;
        int cursor = DiscussionScreen.this.cursor;
        Optional<AppState.OpenRepo.Note> note = DiscussionScreen.this.note;
    }

    private DiscussionScreen copy(Consumer<Copy> change) {
        Copy next = new Copy();
        change.accept(next);
        return new DiscussionScreen(
                next.requestId,
                number,
                row,
                next.conversation,
                next.loading,
                next.failure,
                next.signIn,
                next.cursor,
                next.note,
                next.edit,
                next.focus,
                next.labelIds);
    }

    /** The discussion with what GitHub last said of it. */
    Optional<Discussion> discussion() {
        return conversation.map(read -> read.detail().discussion()).or(() -> row);
    }

    /**
     * The description, the thread that holds the answer, then the others, the newest comment first. The replies of a
     * comment follow it, the oldest first, as they answer one another.
     */
    List<Entry> entries() {
        return conversation.map(Entries::of).orElse(List.of());
    }

    /** The last entries worked out, by the identity of the conversation: every frame and every key asks for them. */
    private static final class Entries {

        private static Conversation last;
        private static List<Entry> entries = List.of();

        static synchronized List<Entry> of(Conversation conversation) {
            if (last != conversation) {
                entries = List.copyOf(laidOut(conversation));
                last = conversation;
            }
            return entries;
        }

        private static List<Entry> laidOut(Conversation conversation) {
            DiscussionDetail detail = conversation.detail();
            List<Entry> all = new ArrayList<>();
            all.add(new Entry(
                    Kind.DESCRIPTION,
                    detail.discussion().id(),
                    detail.description(),
                    detail.discussion().url(),
                    0,
                    detail.upvoted(),
                    false,
                    false,
                    0,
                    0,
                    detail.permissions()));
            conversation.comments().stream()
                    .sorted(Comparator.comparing(DiscussionComment::holdsAnswer)
                            .thenComparing(thread -> thread.comment().createdAt())
                            .reversed())
                    .forEach(thread -> {
                        all.add(Entry.of(thread, Kind.COMMENT));
                        thread.replies().forEach(reply -> all.add(Entry.of(reply, Kind.REPLY)));
                    });
            return all;
        }
    }

    int clampedCursor() {
        return Clamp.index(cursor, entries().size());
    }

    Optional<Entry> selected() {
        List<Entry> entries = entries();
        return entries.isEmpty() ? Optional.empty() : Optional.of(entries.get(clampedCursor()));
    }

    /** A move clears the note: it was about the entry the cursor left. */
    DiscussionScreen moved(int delta) {
        int next = Clamp.index(clampedCursor() + delta, entries().size());
        return copy(screen -> {
            screen.cursor = next;
            screen.note = Optional.empty();
        });
    }

    DiscussionScreen withNote(Optional<AppState.OpenRepo.Note> value) {
        return copy(next -> next.note = value);
    }

    /** Read again under {@code id}: what is on screen stays until the answer replaces it. */
    DiscussionScreen requesting(long id) {
        return copy(next -> {
            next.requestId = id;
            next.loading = true;
            next.failure = Optional.empty();
            next.signIn = false;
            next.note = Optional.empty();
        });
    }

    /**
     * One report of the read. While older comments are on their way, those read before stay, so the conversation never
     * shrinks under the cursor, which follows its comment.
     */
    DiscussionScreen answered(Conversation answer) {
        Conversation read = answer.reading()
                ? answer.with(joined(conversation.map(Conversation::comments).orElse(List.of()), answer.comments()))
                : answer;
        Optional<String> before = selected().map(Entry::id);
        DiscussionScreen changed = copy(next -> {
            next.conversation = Optional.of(read);
            next.loading = answer.reading();
            next.failure = Optional.empty();
            next.signIn = false;
        });
        List<String> ids = changed.entries().stream().map(Entry::id).toList();
        var changedEntries = changed.entries();
        int index = focus.or(() -> before)
                .map(target -> {
                    if (target.startsWith("discussioncomment-")) {
                        for (int i = 0; i < ids.size(); i++)
                            if (target.equals("discussioncomment-"
                                    + changedEntries.get(i).comment().id())) return i;
                        return -1;
                    }
                    return ids.indexOf(target);
                })
                .orElse(-1);
        if (focus.isPresent() && (index >= 0 || !answer.reading())) {
            changed = changed.copy(next -> {
                next.focus = Optional.empty();
                if (index < 0)
                    next.note =
                            Optional.of(AppState.OpenRepo.Note.info("Comment not found in the loaded conversation"));
            });
        }
        return index < 0 ? changed : changed.copy(next -> next.cursor = index);
    }

    private static List<DiscussionComment> joined(List<DiscussionComment> before, List<DiscussionComment> read) {
        Set<String> ids = new HashSet<>();
        read.forEach(comment -> ids.add(comment.id()));
        List<DiscussionComment> all = new ArrayList<>(
                before.stream().filter(comment -> !ids.contains(comment.id())).toList());
        all.addAll(read);
        return all;
    }

    DiscussionScreen failed(String message) {
        return copy(next -> {
            next.failure = Optional.of(message);
            next.loading = false;
        });
    }

    DiscussionScreen needingSignIn() {
        return copy(next -> {
            next.signIn = true;
            next.loading = false;
        });
    }

    Optional<Entry> actionable() {
        return loading
                ? Optional.empty()
                : selected().filter(entry -> !entry.deleted() && !entry.id().isBlank());
    }

    Optional<DiscussionOperation.Watch> watch() {
        return conversation
                .filter(read -> !loading
                        && read.detail().canSubscribe()
                        && !read.detail().discussion().id().isBlank())
                .map(read -> new DiscussionOperation.Watch(
                        read.detail().discussion().id(),
                        read.detail().subscription().orElse(Subscription.UNSUBSCRIBED) == Subscription.SUBSCRIBED
                                ? Subscription.UNSUBSCRIBED
                                : Subscription.SUBSCRIBED));
    }

    DiscussionScreen focusing(Optional<String> target) {
        return copy(next -> next.focus = target);
    }

    Optional<PullPopup> popup() {
        return edit.proposed().isEmpty() && edit.running() == 0 ? edit.picker() : Optional.empty();
    }

    Optional<String> parent() {
        return selected()
                .filter(entry -> entry.kind() != Kind.DESCRIPTION)
                .flatMap(entry -> conversation.orElseThrow().comments().stream()
                        .filter(thread -> thread.id().equals(entry.id())
                                || thread.replies().stream()
                                        .anyMatch(reply -> reply.id().equals(entry.id())))
                        .map(DiscussionComment::id)
                        .findFirst());
    }

    Optional<Entry> answerTarget() {
        return actionable()
                .filter(entry -> entry.kind() != Kind.DESCRIPTION
                        && discussion().orElseThrow().category().answerable()
                        && (entry.answer()
                                ? entry.permissions().unmark()
                                : entry.permissions().mark()));
    }

    Optional<PullPopup.Moderate> moderation() {
        return actionable()
                .filter(entry -> entry.kind() != Kind.DESCRIPTION)
                .flatMap(entry -> PullPopup.Moderate.of(entry.comment()));
    }

    Optional<PullPopup.Body> editable() {
        if (actionable().filter(entry -> entry.kind() == Kind.DESCRIPTION).isPresent()
                && manageable().filter(row -> row.access().update()).isPresent())
            return Optional.of(PullPopup.Body.of(selected().get().comment().body()));

        return actionable()
                .filter(entry ->
                        entry.kind() != Kind.DESCRIPTION && entry.permissions().edit())
                .map(entry -> PullPopup.Body.editing(entry.comment()));
    }

    DiscussionScreen withLabels(Map<String, String> ids) {
        return copy(next -> next.labelIds = ids);
    }

    boolean fromTabProposal() {
        return requestId == 0 && conversation.isEmpty();
    }

    Optional<Discussion> manageable() {
        return loading ? Optional.empty() : discussion().filter(row -> !row.id().isBlank());
    }
}
