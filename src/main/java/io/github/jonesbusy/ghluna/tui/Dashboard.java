package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * The start page outside a clone: the signed-in user's pull requests, the pull requests waiting for their review, and
 * the issues assigned to them. Each group is a tile with its own cursor; the selection moves inside the focused tile,
 * and PgUp and PgDn move the focus from tile to tile.
 *
 * @param requestId id of the latest load: results with another id are dropped; 0 before the first load
 * @param focus the tile the selection is in
 * @param cursors the cursor of each group, in {@link Group} order, kept while another tile has the focus
 * @param chosen whether the user moved the focus: until then it follows the results
 * @param bulk the pull requests marked with space, and the bulk change proposed or running on them
 */
public record Dashboard(
        long requestId,
        Items mine,
        Items reviews,
        Items assigned,
        Group focus,
        List<Integer> cursors,
        boolean chosen,
        Bulk bulk) {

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

    /**
     * The marked pull requests, the change proposed on them, and the change running. {@code note} is what the last run
     * reported, or why a key was refused.
     */
    public record Bulk(
            List<WorkItem> marked, Optional<PullOperation> proposed, Optional<Running> running, Optional<Note> note) {

        /** A bulk change in progress: {@code requestId} tells its result apart from any other. */
        public record Running(long requestId, PullOperation operation, int count) {}

        public Bulk {
            marked = List.copyOf(marked);
        }

        public static Bulk none() {
            return new Bulk(List.of(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        public boolean isMarked(WorkItem item) {
            return marked.stream().anyMatch(other -> sameItem(other, item));
        }

        /** Keeps the marks that pass; a proposal with nothing left to act on goes too. */
        public Bulk retaining(Predicate<WorkItem> keep) {
            List<WorkItem> next = marked.stream().filter(keep).toList();
            return new Bulk(next, next.isEmpty() ? Optional.empty() : proposed, running, note);
        }

        /** Adds or removes an item. Changing the marks drops a proposal, since it named the old marks. */
        public Bulk toggled(WorkItem item) {
            List<WorkItem> next = new ArrayList<>(marked);
            if (!next.removeIf(other -> sameItem(other, item))) {
                next.add(item);
            }
            return new Bulk(next, Optional.empty(), running, Optional.empty());
        }

        public Bulk proposing(PullOperation operation) {
            return new Bulk(marked, Optional.of(operation), running, Optional.empty());
        }

        public Bulk withNote(Optional<Note> value) {
            return new Bulk(marked, proposed, running, value);
        }

        public Bulk started(long requestId, PullOperation operation) {
            return new Bulk(
                    marked,
                    Optional.empty(),
                    Optional.of(new Running(requestId, operation, marked.size())),
                    Optional.empty());
        }

        /** After a run: the marks stay, and the note says what happened. */
        public Bulk finished(List<WorkItem> left, Note summary) {
            return new Bulk(left, Optional.empty(), Optional.empty(), Optional.of(summary));
        }

        /** Esc: cancels a proposal first, then drops the marks, then the note. A running change is not cancelled. */
        public Bulk escaped() {
            if (proposed.isPresent()) {
                return new Bulk(marked, Optional.empty(), running, note);
            }
            if (!marked.isEmpty()) {
                return new Bulk(List.of(), Optional.empty(), running, Optional.empty());
            }
            return withNote(Optional.empty());
        }

        public boolean escapable() {
            return proposed.isPresent() || !marked.isEmpty() || note.isPresent();
        }

        /** Two items are the same pull request or issue when their repository and number match. */
        public static boolean sameItem(WorkItem a, WorkItem b) {
            return a.number() == b.number() && a.repo().equals(b.repo());
        }
    }

    public Dashboard {
        cursors = List.copyOf(cursors);
    }

    public static Dashboard initial() {
        return new Dashboard(
                0,
                new Items.Loading(),
                new Items.Loading(),
                new Items.Loading(),
                Group.MINE,
                List.of(0, 0, 0),
                false,
                Bulk.none());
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

    public boolean isMarked(WorkItem item) {
        return bulk.isMarked(item);
    }

    /**
     * Until the user moves the focus, it follows the results: a focused tile with nothing to select, still loading or
     * empty, hands it to the first group that has items.
     */
    public Dashboard withItems(Group group, Items value) {
        Dashboard next = (switch (group) {
                    case MINE -> new Dashboard(requestId, value, reviews, assigned, focus, cursors, chosen, bulk);
                    case REVIEW -> new Dashboard(requestId, mine, value, assigned, focus, cursors, chosen, bulk);
                    case ASSIGNED -> new Dashboard(requestId, mine, reviews, value, focus, cursors, chosen, bulk);
                })
                .pruned();
        if (!chosen && next.rows(focus).isEmpty()) {
            for (Group candidate : Group.values()) {
                if (!next.rows(candidate).isEmpty()) {
                    return next.withFocus(candidate);
                }
            }
        }
        return next;
    }

    /**
     * Drops the items for which {@code gone} holds, from the lists and from the marks: a pull request merged here, or one
     * GitHub no longer lists, must not stay selected.
     */
    public Dashboard withoutItems(Predicate<WorkItem> gone) {
        return new Dashboard(
                requestId,
                without(mine, gone),
                without(reviews, gone),
                without(assigned, gone),
                focus,
                cursors,
                chosen,
                bulk.retaining(item -> !gone.test(item)));
    }

    private static Items without(Items items, Predicate<WorkItem> gone) {
        return items instanceof Items.Ready ready
                ? new Items.Ready(
                        ready.items().stream().filter(item -> !gone.test(item)).toList(), ready.notice())
                : items;
    }

    /** Once every list has an answer, a mark on an item no list shows any more is dropped. */
    private Dashboard pruned() {
        boolean loaded = Arrays.stream(Group.values()).allMatch(group -> items(group) instanceof Items.Ready);
        return loaded ? withBulk(bulk.retaining(this::isListed)) : this;
    }

    private boolean isListed(WorkItem item) {
        return Arrays.stream(Group.values())
                .anyMatch(group -> rows(group).stream().anyMatch(row -> Bulk.sameItem(row, item)));
    }

    public Dashboard withRequest(long id) {
        return new Dashboard(id, mine, reviews, assigned, focus, cursors, chosen, bulk);
    }

    public Dashboard withFocus(Group group) {
        return new Dashboard(requestId, mine, reviews, assigned, group, cursors, chosen, bulk);
    }

    public Dashboard withBulk(Bulk value) {
        return new Dashboard(requestId, mine, reviews, assigned, focus, cursors, chosen, value);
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
        return new Dashboard(requestId, mine, reviews, assigned, focus, next, chosen, bulk);
    }

    /** Focuses the next or previous tile, stopping at the first and the last. Empty tiles take the focus too. */
    public Dashboard movedTile(int delta) {
        Group[] all = Group.values();
        int index = Math.min(Math.max(focus.ordinal() + delta, 0), all.length - 1);
        return new Dashboard(requestId, mine, reviews, assigned, all[index], cursors, true, bulk);
    }

    private static int clamp(long cursor, int size) {
        return (int) Math.min(Math.max(cursor, 0), Math.max(0, size - 1));
    }
}
