package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.TimelineEvent;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.List;
import java.util.Optional;

/**
 * What the pull request screen and the issue screen share: a conversation the cursor moves over, the editors, the
 * comment composer and the label picker, a proposal waiting for Enter, and a note. Each wither returns the screen's own type.
 */
public sealed interface DetailScreen permits PullScreen, IssueScreen {

    int number();

    Optional<PullOperation> proposed();

    Optional<PullOperation> running();

    Optional<Note> note();

    Optional<PullPopup> popup();

    /** Where Esc goes back to: the dashboard, or the repository tab the item was opened from. */
    boolean fromDashboard();

    /** The description first, once the item has arrived, then the comments, newest first. */
    List<Comment> conversation();

    boolean isDescription(int row);

    /** What happened between the comments, newest first, once GitHub said: drawn between them, never under the cursor. */
    Optional<List<TimelineEvent>> events();

    /** Why the timeline could not be read. */
    Optional<String> eventsFailure();

    int clampedCursor();

    /** The popup the keys go to: an editor waits behind the confirm line while its change is proposed. */
    Optional<PullPopup> shownPopup();

    /** The rename or label change the editor holds: what a confirmed proposal writes. */
    Optional<PullChange> change();

    /** Whether the conversation is locked, once the item has arrived. */
    Optional<Lock> lock();

    /** Whether the user is subscribed, once the item has arrived and GitHub said so. */
    Optional<Subscription> subscription();

    DetailScreen moved(int delta);

    /** The cursor on {@code value}, kept as given: it is clamped when read, so it may wait for a row still on its way. */
    DetailScreen withCursor(int value);

    DetailScreen withProposed(Optional<PullOperation> value);

    DetailScreen withNote(Optional<Note> value);

    DetailScreen withPopup(Optional<PullPopup> value);

    /**
     * What GitHub links to the item: the issues a pull request closes, or an issue's parent, sub-issues, dependencies and
     * the pull requests that close it, then the items that mention it.
     */
    Optional<List<Linked>> linked();

    /** The branches linked to the item: only an issue has some. */
    default List<LinkedBranch> branches() {
        return List.of();
    }

    /** The pull request or issue J left for this one, which Esc goes back to. */
    Optional<DetailScreen> back();

    /**
     * The repository J or a reference left for this item, in another repository, with the screen it showed: Esc goes
     * back to it once {@link #back} has nothing left.
     */
    Optional<AppState.OpenRepo> left();

    /** The pull requests and issues the conversation mentions, once GitHub said what they are. */
    Mentions mentions();

    DetailScreen withMentions(Mentions value);

    /** Whether the item and its conversation are in, none of them on its way: what the mentions are read from. */
    boolean conversationRead();

    /**
     * What J lists: the linked items, then those the conversation mentions. Empty while the linked items are not read,
     * unless the conversation mentions some.
     */
    default Optional<List<Linked>> reachable() {
        List<Linked> mentioned = mentions().items().orElse(List.of());
        return linked().map(items -> Linked.merged(items, mentioned))
                .or(() -> mentioned.isEmpty() ? Optional.empty() : Optional.of(Linked.merged(List.of(), mentioned)))
                .map(Linked::openFirst);
    }
}
