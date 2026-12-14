package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The start page outside a clone: the signed-in user's pull requests, the pull requests waiting for their review, and
 * the issues assigned to them. One cursor moves through all three groups, in that order.
 *
 * @param requestId id of the latest load: results with another id are dropped; 0 before the first load
 */
public record Dashboard(long requestId, Items mine, Items reviews, Items assigned, int cursor) {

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

    public static Dashboard initial() {
        return new Dashboard(0, new Items.Loading(), new Items.Loading(), new Items.Loading(), 0);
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

    public Dashboard withItems(Group group, Items value) {
        return switch (group) {
            case MINE -> new Dashboard(requestId, value, reviews, assigned, cursor);
            case REVIEW -> new Dashboard(requestId, mine, value, assigned, cursor);
            case ASSIGNED -> new Dashboard(requestId, mine, reviews, value, cursor);
        };
    }

    public Dashboard withRequest(long id) {
        return new Dashboard(id, mine, reviews, assigned, cursor);
    }

    /** Every row in display order, across the three groups. */
    public List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (Group group : Group.values()) {
            if (items(group) instanceof Items.Ready ready) {
                ready.items().forEach(item -> rows.add(new Row(group, item)));
            }
        }
        return rows;
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<Row> selected() {
        List<Row> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    public Dashboard moved(int delta) {
        return new Dashboard(requestId, mine, reviews, assigned, clampedCursor() + delta);
    }
}
