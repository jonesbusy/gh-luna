package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/**
 * The label picker, or the assignee picker, for the marked items. Every item gets the ticked names, and loses those
 * unticked here. A name only some of the items have starts neither ticked nor taken off: it stays where it is until the
 * user chooses. Labels of several repositories are those all of them have.
 *
 * @param picking what is ticked: labels or assignees
 * @param requestId id of the read: an answer with another id is dropped
 * @param items the items the change is for, as the list shows them
 * @param available every name to choose from, empty while GitHub is asked
 * @param chosen the names ticked now
 * @param dropped the names to take off every item that has them
 */
public record BulkLabels(
        Picking picking,
        long requestId,
        List<WorkItem> items,
        Optional<List<String>> available,
        Set<String> chosen,
        Set<String> dropped,
        int cursor,
        Optional<String> failure,
        Map<String, Integer> colors) {

    /** The names a confirmed choice gives each item that lacks them, and takes off each item that has them. */
    public record Change(List<String> add, List<String> remove) {
        static final Change NONE = new Change(List.of(), List.of());

        public Change {
            add = List.copyOf(add);
            remove = List.copyOf(remove);
        }

        /** The names {@code item} gains. */
        List<String> added(Picking picking, WorkItem item) {
            List<String> has = picking.of(item);
            return add.stream().filter(name -> !has.contains(name)).toList();
        }

        /** The names {@code item} loses. */
        List<String> removed(Picking picking, WorkItem item) {
            return picking.of(item).stream().filter(remove::contains).toList();
        }

        /** What {@code item} has once the change is made. */
        List<String> applied(Picking picking, WorkItem item) {
            List<String> names = new ArrayList<>(picking.of(item));
            names.removeAll(remove);
            names.addAll(added(picking, item));
            return names;
        }

        boolean changes(Picking picking, WorkItem item) {
            return !added(picking, item).isEmpty() || !removed(picking, item).isEmpty();
        }

        /** What the confirmation names: "add bug to 3, remove wontfix from 2". */
        String summary(Picking picking, List<WorkItem> items) {
            List<String> parts = new ArrayList<>();
            for (String name : add) {
                long lacking = items.stream()
                        .filter(item -> !picking.of(item).contains(name))
                        .count();
                if (lacking > 0) {
                    parts.add("add " + name + " to " + lacking);
                }
            }
            for (String name : remove) {
                long having = items.stream()
                        .filter(item -> picking.of(item).contains(name))
                        .count();
                if (having > 0) {
                    parts.add("remove " + name + " from " + having);
                }
            }
            return String.join(", ", parts);
        }
    }

    public BulkLabels {
        items = List.copyOf(items);
        available = available.map(List::copyOf);
        chosen = Set.copyOf(chosen);
        dropped = Set.copyOf(dropped);
        colors = Map.copyOf(colors);
    }

    /** Opens on the names every item already has, while those to choose from are read. */
    static BulkLabels loading(Picking picking, long requestId, List<WorkItem> items) {
        Set<String> shared = new LinkedHashSet<>(picking.of(items.getFirst()));
        items.forEach(item -> shared.retainAll(picking.of(item)));
        Map<String, Integer> colors = new HashMap<>();
        if (picking == Picking.LABELS) {
            items.forEach(item -> colors.putAll(item.labelColors()));
        }
        return new BulkLabels(
                picking, requestId, items, Optional.empty(), shared, Set.of(), 0, Optional.empty(), colors);
    }

    /** The repositories of {@code items}, each once, in their order. */
    static List<RepoRef> repos(List<WorkItem> items) {
        return items.stream().map(WorkItem::repo).distinct().toList();
    }

    List<RepoRef> repos() {
        return repos(items);
    }

    /** The names in every one of {@code lists}, in the order of the first. */
    static List<String> common(List<List<String>> lists) {
        Set<String> names = new LinkedHashSet<>(lists.getFirst());
        lists.forEach(names::retainAll);
        return List.copyOf(names);
    }

    /**
     * The names read, with GitHub's colour of each label. Those of one repository are joined by the items' own, when
     * the read left them out; over several, a name of one item may be unknown to the other repositories.
     */
    BulkLabels withAvailable(List<String> read, Map<String, Integer> value) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
        names.addAll(read);
        if (repos().size() == 1) {
            items.forEach(item -> names.addAll(picking.of(item)));
        }
        names.removeIf(name -> !picking.editable(name));
        Map<String, Integer> merged = new HashMap<>(colors);
        merged.putAll(value);
        return new BulkLabels(
                picking,
                requestId,
                items,
                Optional.of(new ArrayList<>(names)),
                chosen,
                dropped,
                0,
                Optional.empty(),
                merged);
    }

    BulkLabels withFailure(String message) {
        return new BulkLabels(
                picking, requestId, items, available, chosen, dropped, cursor, Optional.of(message), colors);
    }

    BulkLabels moved(int delta) {
        int last = Math.max(0, available.map(List::size).orElse(0) - 1);
        return new BulkLabels(
                picking,
                requestId,
                items,
                available,
                chosen,
                dropped,
                Math.min(Math.max(cursor + delta, 0), last),
                failure,
                colors);
    }

    /**
     * Space on a name: ticked, then taken off the items that have it. One only some have then goes back to being left
     * as it is.
     */
    BulkLabels toggled() {
        if (available.isEmpty() || available.get().isEmpty()) {
            return this;
        }
        String name = available.get().get(Math.min(cursor, available.get().size() - 1));
        int count = count(name);
        Set<String> ticked = new LinkedHashSet<>(chosen);
        Set<String> off = new LinkedHashSet<>(dropped);
        if (ticked.remove(name)) {
            if (count > 0) {
                off.add(name);
            }
        } else if (!off.remove(name) || count == items.size()) {
            ticked.add(name);
        }
        return new BulkLabels(picking, requestId, items, available, ticked, off, cursor, failure, colors);
    }

    /** How many of the items have the name now. */
    int count(String name) {
        return (int)
                items.stream().filter(item -> picking.of(item).contains(name)).count();
    }

    /** What the choice changes, in the picker's order. */
    Change change() {
        List<String> names = available.orElse(List.of());
        return new Change(
                names.stream()
                        .filter(name -> chosen.contains(name) && count(name) < items.size())
                        .toList(),
                names.stream().filter(dropped::contains).toList());
    }

    /** The items the choice changes. */
    List<WorkItem> changed() {
        Change change = change();
        return items.stream().filter(item -> change.changes(picking, item)).toList();
    }
}
