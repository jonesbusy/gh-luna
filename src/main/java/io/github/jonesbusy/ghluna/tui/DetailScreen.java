package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.Lock;
import io.github.jonesbusy.ghluna.github.Subscription;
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

    /** What J may open from here: the issues a pull request closes, or the pull requests that close an issue. */
    Optional<List<Linked>> linked();

    /** The pull request or issue J left for this one, which Esc goes back to. */
    Optional<DetailScreen> back();

    DetailScreen withBack(Optional<DetailScreen> value);
}
