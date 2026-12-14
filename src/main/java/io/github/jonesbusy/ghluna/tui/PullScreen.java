package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.Optional;

/**
 * The pull request open on a repository's pull requests tab, or opened from the dashboard: what GitHub said, the comment
 * under the cursor, and the change proposed or running on it. Empty {@code detail} and {@code failure} mean GitHub has
 * not answered yet. {@code fromDashboard} is where Esc goes back to.
 */
public record PullScreen(
        int number,
        Optional<PullDetail> detail,
        Optional<String> failure,
        int cursor,
        Optional<PullOperation> proposed,
        Optional<PullOperation> running,
        Optional<Note> note,
        boolean fromDashboard) {

    public static PullScreen opening(int number, boolean fromDashboard) {
        return new PullScreen(
                number,
                Optional.empty(),
                Optional.empty(),
                0,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                fromDashboard);
    }

    /** Moves the cursor over the comments, clamped to the list: the same clamping a list gets. */
    public PullScreen moved(int delta) {
        int last = Math.max(0, comments() - 1);
        return withCursor(Math.min(Math.max(clampedCursor() + delta, 0), last));
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, comments() - 1));
    }

    private int comments() {
        return detail.map(value -> value.comments().size()).orElse(0);
    }

    /** Reads clamp the cursor to the new list, so a shorter list after a refresh never points past its end. */
    public PullScreen withDetail(PullDetail value) {
        return new PullScreen(
                number, Optional.of(value), Optional.empty(), cursor, proposed, running, note, fromDashboard);
    }

    public PullScreen withFailure(String message) {
        return new PullScreen(number, detail, Optional.of(message), cursor, proposed, running, note, fromDashboard);
    }

    public PullScreen withCursor(int value) {
        return new PullScreen(number, detail, failure, value, proposed, running, note, fromDashboard);
    }

    public PullScreen withProposed(Optional<PullOperation> value) {
        return new PullScreen(number, detail, failure, cursor, value, running, note, fromDashboard);
    }

    public PullScreen withRunning(Optional<PullOperation> value) {
        return new PullScreen(number, detail, failure, cursor, proposed, value, note, fromDashboard);
    }

    public PullScreen withNote(Optional<Note> value) {
        return new PullScreen(number, detail, failure, cursor, proposed, running, value, fromDashboard);
    }
}
