package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * The start page outside a clone: the signed-in user's pull requests, the pull requests waiting for their review, the
 * issues assigned to them, and the open pull requests they already reviewed. Each group is a tile with its own cursor; the selection moves inside the focused tile,
 * and PgUp and PgDn move the focus from tile to tile.
 *
 * @param requestId id of the latest load: results with another id are dropped; 0 before the first load
 * @param lists what each group's search answered, in {@link Group} order
 * @param focus the tile the selection is in
 * @param cursors the cursor of each group, in {@link Group} order, kept while another tile has the focus
 * @param chosen whether the user moved the focus: until then it follows the results
 * @param bulk the pull requests marked with space, and the bulk change proposed or running on them
 * @param filters the filter of each group, in {@link Group} order: its keyword, whether stale items are hidden, and
 *     its order
 * @param progress the searches of the latest load still running, and when the last load finished
 * @param context whose repositories every tile lists, whatever the filter of each
 */
public record Dashboard(
        long requestId,
        List<Items> lists,
        Group focus,
        List<Integer> cursors,
        boolean chosen,
        Bulk bulk,
        List<ListFilter> filters,
        Progress<Group> progress,
        DashboardContext context) {

    public enum Group {
        MINE("Your pull requests"),
        REVIEW("Review requested"),
        ASSIGNED("Assigned to you"),
        REVIEWED("Reviewed by you");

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
     * The marked items, the change proposed, and the change running. {@code note} is what the last run reported, or why a
     * key was refused.
     */
    public record Bulk(
            List<WorkItem> marked,
            Optional<Proposal> proposed,
            Optional<Running> running,
            Optional<Note> note,
            Optional<BulkLabels> labels) {

        /**
         * A change waiting for Enter, and the items it names: the marked ones, or the one under the cursor. For a label
         * or an assignee change, {@code names} is what the items gain and lose.
         */
        public record Proposal(PullOperation operation, List<WorkItem> items, BulkLabels.Change names) {

            public Proposal {
                items = List.copyOf(items);
            }

            public Proposal(PullOperation operation, List<WorkItem> items) {
                this(operation, items, BulkLabels.Change.NONE);
            }
        }

        /**
         * A bulk change in progress: {@code requestId} tells its result apart from any other. {@code noun} names one of
         * the items: pull request, issue, or item when they are mixed.
         */
        public record Running(long requestId, PullOperation operation, int count, String noun) {}

        /** What one of the items is called: pull request, issue, or item when they are mixed. */
        public static String noun(List<WorkItem> items) {
            boolean pulls = items.stream().allMatch(item -> item.kind() == WorkItem.Kind.PULL_REQUEST);
            boolean issues = items.stream().allMatch(item -> item.kind() == WorkItem.Kind.ISSUE);
            return pulls ? "pull request" : issues ? "issue" : "item";
        }

        public Bulk {
            marked = List.copyOf(marked);
        }

        public Bulk(
                List<WorkItem> marked, Optional<Proposal> proposed, Optional<Running> running, Optional<Note> note) {
            this(marked, proposed, running, note, Optional.empty());
        }

        public static Bulk none() {
            return new Bulk(List.of(), Optional.empty(), Optional.empty(), Optional.empty());
        }

        public boolean isMarked(WorkItem item) {
            return marked.stream().anyMatch(other -> sameItem(other, item));
        }

        /** The label picker while it takes the keys: a label change it proposed hides it until Esc goes back to it. */
        public Optional<BulkLabels> shownLabels() {
            return proposed.isPresent() ? Optional.empty() : labels;
        }

        /** Keeps the marks and proposed items that pass; a proposal with nothing left to act on goes too. */
        public Bulk retaining(Predicate<WorkItem> keep) {
            List<WorkItem> next = marked.stream().filter(keep).toList();
            Optional<Proposal> left = proposed.map(proposal -> new Proposal(
                            proposal.operation(),
                            proposal.items().stream().filter(keep).toList(),
                            proposal.names()))
                    .filter(proposal -> !proposal.items().isEmpty());
            return new Bulk(
                    next, left, running, note, left.isPresent() || proposed.isEmpty() ? labels : Optional.empty());
        }

        /** Adds or removes an item. Changing the marks drops a proposal and the label picker, since they named the old marks. */
        public Bulk toggled(WorkItem item) {
            List<WorkItem> next = new ArrayList<>(marked);
            if (!next.removeIf(other -> sameItem(other, item))) {
                next.add(item);
            }
            return new Bulk(next, Optional.empty(), running, Optional.empty(), Optional.empty());
        }

        /** Marks every item {@code shown}, or unmarks them when all are marked; the marks on other items stay. */
        Bulk toggledAll(List<WorkItem> shown) {
            List<WorkItem> missing =
                    shown.stream().filter(item -> !isMarked(item)).toList();
            List<WorkItem> next = new ArrayList<>(marked);
            if (missing.isEmpty()) {
                Set<ItemRef> refs = shown.stream().map(ItemRef::of).collect(Collectors.toSet());
                next.removeIf(item -> refs.contains(ItemRef.of(item)));
            } else {
                next.addAll(missing);
            }
            return new Bulk(next, Optional.empty(), running, Optional.empty(), Optional.empty());
        }

        /** No marks and nothing proposed, for a list that starts over. A change still running reports all the same. */
        Bulk dropped() {
            return new Bulk(List.of(), Optional.empty(), running, Optional.empty());
        }

        public Bulk proposing(PullOperation operation, List<WorkItem> items) {
            return new Bulk(
                    marked, Optional.of(new Proposal(operation, items)), running, Optional.empty(), Optional.empty());
        }

        /** A label or assignee change chosen in its picker, which waits behind the confirmation as above. */
        public Bulk proposingLabels(Picking picking, List<WorkItem> items, BulkLabels.Change change) {
            return new Bulk(
                    marked,
                    Optional.of(new Proposal(picking.operation(), items, change)),
                    running,
                    Optional.empty(),
                    labels);
        }

        /** Opens, updates or (with empty) closes the label picker. */
        public Bulk withLabels(Optional<BulkLabels> value) {
            return new Bulk(marked, proposed, running, value.isPresent() ? Optional.empty() : note, value);
        }

        public Bulk withNote(Optional<Note> value) {
            return new Bulk(marked, proposed, running, value, labels);
        }

        public Bulk started(long requestId, Proposal proposal) {
            return new Bulk(
                    marked,
                    Optional.empty(),
                    Optional.of(new Running(
                            requestId, proposal.operation(), proposal.items().size(), noun(proposal.items()))),
                    Optional.empty(),
                    Optional.empty());
        }

        /**
         * After a run: the items it changed are unmarked, a failed one stays marked to try again, and so does one marked
         * while it ran. The note says what happened.
         */
        public Bulk finished(BulkResult result) {
            return new Bulk(
                    marked.stream()
                            .filter(item -> !result.succeeded(item.repo(), item.number()))
                            .toList(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(new Note(result.allOk(), result.summary())));
        }

        /**
         * Esc: cancels a proposal first (back to the label picker when it came from there), then drops the marks, then
         * the note. A running change is not cancelled.
         */
        public Bulk escaped() {
            if (proposed.isPresent()) {
                return new Bulk(marked, Optional.empty(), running, note, labels);
            }
            if (!marked.isEmpty()) {
                return new Bulk(List.of(), Optional.empty(), running, Optional.empty());
            }
            return withNote(Optional.empty());
        }

        public boolean escapable() {
            return proposed.isPresent() || !marked.isEmpty() || note.isPresent();
        }

        /**
         * Whether Esc on a repository tab acts here before it goes back. A summary with no failure does not hold it:
         * leaving the tab drops it.
         */
        public boolean holdsEscape() {
            return proposed.isPresent()
                    || !marked.isEmpty()
                    || note.filter(value -> !value.ok()).isPresent();
        }

        /** The marked items with the labels a run gave them, so the marks show what GitHub now has. */
        public Bulk relabelled(UnaryOperator<WorkItem> change) {
            return new Bulk(marked.stream().map(change).toList(), proposed, running, note, labels);
        }

        /** Two items are the same pull request or issue when their repository and number match. */
        public static boolean sameItem(WorkItem a, WorkItem b) {
            return a.number() == b.number() && a.repo().equals(b.repo());
        }
    }

    public Dashboard {
        lists = List.copyOf(lists);
        cursors = List.copyOf(cursors);
        filters = List.copyOf(filters);
    }

    public static Dashboard initial() {
        int groups = Group.values().length;
        return new Dashboard(
                0,
                Collections.nCopies(groups, new Items.Loading()),
                Group.MINE,
                Collections.nCopies(groups, 0),
                false,
                Bulk.none(),
                Collections.nCopies(groups, ListFilter.initial()),
                Progress.idle(),
                DashboardContext.everything());
    }

    public boolean loaded() {
        return requestId != 0;
    }

    public Items items(Group group) {
        return lists.get(group.ordinal());
    }

    /** Every item GitHub listed for the group. Marks and pruning read this. */
    public List<WorkItem> allRows(Group group) {
        return items(group) instanceof Items.Ready ready ? ready.items() : List.of();
    }

    /**
     * The rows a tile lists: what its filter keeps, of the items no earlier tile shows. An item shows in one tile only:
     * your own pull requests first, then what is assigned to you, then the review requests, so assigning a review
     * request to yourself moves it out of the review tile. A pull request you reviewed shows only once no other tile
     * lists it: the review tile again when the author asks for another review.
     */
    public List<WorkItem> rows(Group group) {
        return filter(group).apply(unfiltered(group));
    }

    /** The items a tile would list before its filter. */
    private List<WorkItem> unfiltered(Group group) {
        return switch (group) {
            case MINE -> allRows(Group.MINE);
            case ASSIGNED -> without(allRows(Group.ASSIGNED), List.of(Group.MINE));
            case REVIEW -> without(allRows(Group.REVIEW), List.of(Group.MINE, Group.ASSIGNED));
            case REVIEWED -> without(allRows(Group.REVIEWED), List.of(Group.MINE, Group.ASSIGNED, Group.REVIEW));
        };
    }

    public ListFilter filter(Group group) {
        return filters.get(group.ordinal());
    }

    /** How many items the tile leaves out only because they are stale. */
    public int staleHidden(Group group) {
        return filter(group).staleHidden(unfiltered(group));
    }

    /** Whether the focused tile takes typed text: the keys go to its keyword. */
    public boolean typing() {
        return filter(focus).typing();
    }

    public Dashboard withFilter(Group group, ListFilter value) {
        List<Integer> next = new ArrayList<>(cursors);
        List<ListFilter> nextFilters = new ArrayList<>(filters);
        nextFilters.set(group.ordinal(), value);
        // A new keyword starts at the top of the tile; toggling stale keeps the place, and a new order keeps the item
        if (!value.keyword().equals(filter(group).keyword())) {
            next.set(group.ordinal(), 0);
        } else if (value.sort() != filter(group).sort() && !rows(group).isEmpty()) {
            WorkItem current = rows(group).get(cursor(group));
            int index = Pane.indexOf(value.apply(unfiltered(group)), current);
            if (index >= 0) {
                next.set(group.ordinal(), index);
            }
        }
        // Filtering a tile is a choice: the focus stays where the user put it, even when the tile empties
        return new Dashboard(requestId, lists, focus, next, true, bulk, nextFilters, progress, context);
    }

    private List<WorkItem> without(List<WorkItem> items, List<Group> earlier) {
        return items.stream()
                .filter(item -> earlier.stream().noneMatch(group -> contains(group, item)))
                .toList();
    }

    /** Whether GitHub listed the item in the group. */
    public boolean contains(Group group, WorkItem item) {
        return allRows(group).stream().anyMatch(row -> Bulk.sameItem(row, item));
    }

    /**
     * After an assignment: the item joins or leaves the assigned list now, not when GitHub's search catches up. A list
     * still loading is left alone; its answer will say.
     */
    public Dashboard withAssigned(WorkItem item, boolean assigned) {
        return new Dashboard(
                        requestId,
                        replaced(lists, Group.ASSIGNED, placed(items(Group.ASSIGNED), item, assigned)),
                        focus,
                        cursors,
                        chosen,
                        bulk,
                        filters,
                        progress,
                        context)
                .anchoredTo(this)
                .edited();
    }

    /** A pull request the user just opened joins their tile now, not when GitHub's search catches up. */
    public Dashboard withOpened(WorkItem pull) {
        return new Dashboard(
                        requestId,
                        replaced(lists, Group.MINE, placed(items(Group.MINE), pull, true)),
                        focus,
                        cursors,
                        chosen,
                        bulk,
                        filters,
                        progress,
                        context)
                .anchoredTo(this)
                .edited();
    }

    /**
     * After an approval, the pull request leaves the review tile for the reviewed one; after a withdrawn approval, it
     * goes back. Both happen now, not when GitHub's search catches up. Lists still loading are left alone; their answer
     * will say.
     */
    public Dashboard withReviewed(WorkItem item, boolean reviewed) {
        List<Items> next = new ArrayList<>(lists);
        next.set(Group.REVIEW.ordinal(), placed(items(Group.REVIEW), item, !reviewed));
        next.set(Group.REVIEWED.ordinal(), placed(items(Group.REVIEWED), item, reviewed));
        return new Dashboard(requestId, next, focus, cursors, chosen, bulk, filters, progress, context)
                .anchoredTo(this)
                .edited();
    }

    /** A pull request the user was just asked to review joins the review tile, and leaves it once no longer asked. */
    public Dashboard withRequested(WorkItem item, boolean requested) {
        return new Dashboard(
                        requestId,
                        replaced(lists, Group.REVIEW, placed(items(Group.REVIEW), item, requested)),
                        focus,
                        cursors,
                        chosen,
                        bulk,
                        filters,
                        progress,
                        context)
                .anchoredTo(this)
                .edited();
    }

    /**
     * The list with the item first, or without it, as is one of another owner than the context's. A list still loading is
     * left alone.
     */
    private Items placed(Items items, WorkItem item, boolean listed) {
        if (!(items instanceof Items.Ready ready)) {
            return items;
        }
        List<WorkItem> rows = new ArrayList<>(ready.items());
        rows.removeIf(row -> Bulk.sameItem(row, item));
        if (listed && context.holds(item.repo())) {
            rows.add(0, item);
        }
        return new Items.Ready(rows, ready.notice(), ready.more());
    }

    public boolean isMarked(WorkItem item) {
        return bulk.isMarked(item);
    }

    /**
     * Until the user moves the focus, it follows the results: a focused tile with nothing to select, still loading or
     * empty, hands it to the first group that has items. {@code readAt} is when the list was read.
     */
    public Dashboard withItems(Group group, Items value, Instant readAt) {
        List<ListFilter> nextFilters = new ArrayList<>(filters);
        nextFilters.set(group.ordinal(), filter(group).readAt(readAt));
        Dashboard next = new Dashboard(
                        requestId,
                        replaced(lists, group, value),
                        focus,
                        cursors,
                        chosen,
                        bulk,
                        nextFilters,
                        progress,
                        context)
                .pruned()
                .anchoredTo(this);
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
                        lists.stream()
                                .map(items -> Items.filtered(items, gone.negate()))
                                .toList(),
                        focus,
                        cursors,
                        chosen,
                        bulk.retaining(item -> !gone.test(item)),
                        filters,
                        progress,
                        context)
                .anchoredTo(this)
                .edited();
    }

    /**
     * After a label change: each item shows its new labels now, in the lists and in the marks, not when GitHub's search
     * catches up.
     */
    public Dashboard withRelabelled(UnaryOperator<WorkItem> change) {
        return mapped(change).anchoredTo(this).edited();
    }

    private Dashboard mapped(UnaryOperator<WorkItem> change) {
        return new Dashboard(
                requestId,
                lists.stream().map(items -> Items.mapped(items, change)).toList(),
                focus,
                cursors,
                chosen,
                bulk.relabelled(change),
                filters,
                progress,
                context);
    }

    /**
     * The rows and the marks with the review decisions and the checks {@code read} has. One not read leaves its row as
     * it is, and the cursors stay on their items when a filter on the review lets rows in or out.
     */
    public Dashboard withDecisions(List<WorkItem> read) {
        return mapped(decided(read)).anchoredTo(this);
    }

    /** Gives a row the review decision and the checks {@code read} has for it. */
    static UnaryOperator<WorkItem> decided(List<WorkItem> read) {
        record Key(RepoRef repo, int number) {}
        Map<Key, WorkItem> decided = new HashMap<>();
        read.forEach(item -> decided.put(new Key(item.repo(), item.number()), item));
        return item -> {
            WorkItem known = decided.get(new Key(item.repo(), item.number()));
            if (known == null) {
                return item;
            }
            WorkItem reviewed = known.review() == ReviewDecision.UNKNOWN ? item : item.withReview(known.review());
            return known.checks().map(reviewed::withChecks).orElse(reviewed);
        };
    }

    private static List<Items> replaced(List<Items> lists, Group group, Items value) {
        List<Items> next = new ArrayList<>(lists);
        next.set(group.ordinal(), value);
        return next;
    }

    /** Once every list has an answer, a mark on an item no list shows any more is dropped. */
    private Dashboard pruned() {
        boolean loaded = Arrays.stream(Group.values()).allMatch(group -> items(group) instanceof Items.Ready);
        return loaded ? withBulk(bulk.retaining(this::isListed)) : this;
    }

    private boolean isListed(WorkItem item) {
        return Arrays.stream(Group.values()).anyMatch(group -> contains(group, item));
    }

    /** A new load: the searches start again, and the answers of any earlier load will be dropped. */
    public Dashboard withRequest(long id) {
        return new Dashboard(
                id,
                lists,
                focus,
                cursors,
                chosen,
                bulk,
                filters,
                progress.started(EnumSet.allOf(Group.class)),
                context);
    }

    /** Opens, updates or (with empty) closes the context popup. */
    public Dashboard withChooser(Optional<DashboardContext.Chooser> value) {
        return withContext(context.withChooser(value));
    }

    /**
     * Lists the repositories of another owner, or of all of them. The rows of the old context go at once with their
     * marks and any change proposed on them, so no key acts on an item the tiles no longer show. Each tile keeps its
     * filter, its order and whether it hides stale items.
     */
    public Dashboard withOwner(Optional<String> owner) {
        int groups = Group.values().length;
        return new Dashboard(
                requestId,
                Collections.nCopies(groups, new Items.Loading()),
                focus,
                Collections.nCopies(groups, 0),
                chosen,
                bulk.dropped(),
                filters,
                progress,
                context.withOwner(owner));
    }

    private Dashboard edited() {
        return withContext(context.withEdited());
    }

    private Dashboard withContext(DashboardContext value) {
        return new Dashboard(requestId, lists, focus, cursors, chosen, bulk, filters, progress, value);
    }

    /** The search of the group has given its last answer. */
    public Dashboard withDone(Group group, Instant at) {
        return new Dashboard(
                requestId, lists, focus, cursors, chosen, bulk, filters, progress.done(group, at), context);
    }

    public Dashboard withFocus(Group group) {
        return new Dashboard(requestId, lists, group, cursors, chosen, bulk, filters, progress, context);
    }

    public Dashboard withBulk(Bulk value) {
        return new Dashboard(requestId, lists, focus, cursors, chosen, value, filters, progress, context);
    }

    /** Each tile's cursor stays on the item it was on before, wherever the new results put it. */
    private Dashboard anchoredTo(Dashboard before) {
        List<Integer> next = new ArrayList<>(cursors);
        for (Group group : Group.values()) {
            List<WorkItem> old = before.rows(group);
            if (!old.isEmpty()) {
                int index = Pane.indexOf(rows(group), old.get(before.cursor(group)));
                if (index >= 0) {
                    next.set(group.ordinal(), index);
                }
            }
        }
        return new Dashboard(requestId, lists, focus, next, chosen, bulk, filters, progress, context);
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
        return new Dashboard(requestId, lists, focus, next, chosen, bulk, filters, progress, context);
    }

    /** Focuses the next or previous tile, stopping at the first and the last. Empty tiles take the focus too. */
    public Dashboard movedTile(int delta) {
        Group[] all = Group.values();
        int index = Math.min(Math.max(focus.ordinal() + delta, 0), all.length - 1);
        Dashboard stopped = stoppedTyping();
        return new Dashboard(requestId, lists, all[index], cursors, true, bulk, stopped.filters, progress, context);
    }

    /** No tile takes typed text any more; the keywords stay. A tile left while typing must not capture keys later. */
    public Dashboard stoppedTyping() {
        List<ListFilter> next =
                filters.stream().map(filter -> filter.withTyping(false)).toList();
        return new Dashboard(requestId, lists, focus, cursors, chosen, bulk, next, progress, context);
    }

    private static int clamp(long cursor, int size) {
        return (int) Math.min(Math.max(cursor, 0), Math.max(0, size - 1));
    }
}
