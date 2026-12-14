package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The start page outside a clone: the signed-in user's pull requests, the pull requests waiting for their review, and
 * the issues assigned to them. Each group is a tile with its own cursor; the selection moves inside the focused tile,
 * and PgUp and PgDn move the focus from tile to tile.
 *
 * @param requestId id of the latest load: results with another id are dropped; 0 before the first load
 * @param focus the tile the selection is in
 * @param cursors the cursor of each group, in {@link Group} order, kept while another tile has the focus
 * @param chosen whether the user moved the focus: until then it follows the results
 */
public record Dashboard(
        long requestId, Items mine, Items reviews, Items assigned, Group focus, List<Integer> cursors, boolean chosen) {

    public enum Group {
        MINE("Your pull requests"),
        REVIEW("Review requested"),
        ASSIGNED("Assigned issues");

        private final String label;

        Group(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public record Row(Group group, WorkItem item) {}

    public Dashboard {
        cursors = List.copyOf(cursors);
    }

    public static Dashboard initial() {
        return new Dashboard(
                0, new Items.Loading(), new Items.Loading(), new Items.Loading(), Group.MINE, List.of(0, 0, 0), false);
    }

    public boolean loaded() {
        return requestId != 0;
    }

    public Items items(Group group) {
        return switch (group) {
            case MINE -> mine;
            case REVIEW -> reviews;
            case ASSIGNED -> assigned;
        };
    }

    public List<WorkItem> rows(Group group) {
        return items(group) instanceof Items.Ready ready ? ready.items() : List.of();
    }

    /**
     * Until the user moves the focus, it follows the results: a focused tile with nothing to select, still loading or
     * empty, hands it to the first group that has items.
     */
    public Dashboard withItems(Group group, Items value) {
        Dashboard next = switch (group) {
            case MINE -> new Dashboard(requestId, value, reviews, assigned, focus, cursors, chosen);
            case REVIEW -> new Dashboard(requestId, mine, value, assigned, focus, cursors, chosen);
            case ASSIGNED -> new Dashboard(requestId, mine, reviews, value, focus, cursors, chosen);
        };
        if (!chosen && next.rows(focus).isEmpty()) {
            for (Group candidate : Group.values()) {
                if (!next.rows(candidate).isEmpty()) {
                    return next.withFocus(candidate);
                }
            }
        }
        return next;
    }

    public Dashboard withRequest(long id) {
        return new Dashboard(id, mine, reviews, assigned, focus, cursors, chosen);
    }

    public Dashboard withFocus(Group group) {
        return new Dashboard(requestId, mine, reviews, assigned, group, cursors, chosen);
    }

    /** The cursor of the focused tile, inside its list. */
    public int clampedCursor() {
        return clamp(cursors.get(focus.ordinal()), rows(focus).size());
    }

    /** The cursor a tile shows when it gets the focus back. */
    public int cursor(Group group) {
        return clamp(cursors.get(group.ordinal()), rows(group).size());
    }

    public Optional<Row> selected() {
        List<WorkItem> rows = rows(focus);
        return rows.isEmpty() ? Optional.empty() : Optional.of(new Row(focus, rows.get(clampedCursor())));
    }

    /** Moves inside the focused tile and stops at its ends: the selection never leaves the tile. */
    public Dashboard moved(int delta) {
        List<Integer> next = new ArrayList<>(cursors);
        next.set(
                focus.ordinal(),
                clamp((long) clampedCursor() + delta, rows(focus).size()));
        return new Dashboard(requestId, mine, reviews, assigned, focus, next, chosen);
    }

    /** Focuses the next or previous tile, stopping at the first and the last. Empty tiles take the focus too. */
    public Dashboard movedTile(int delta) {
        Group[] all = Group.values();
        int index = Math.min(Math.max(focus.ordinal() + delta, 0), all.length - 1);
        return new Dashboard(requestId, mine, reviews, assigned, all[index], cursors, true);
    }

    private static int clamp(long cursor, int size) {
        return (int) Math.min(Math.max(cursor, 0), Math.max(0, size - 1));
    }
}
