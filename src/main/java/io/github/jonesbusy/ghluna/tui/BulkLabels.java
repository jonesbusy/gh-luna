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
 * The label picker for the marked items of one repository. The ticked labels are what every item ends with: each gets
 * the ticked labels it lacks and loses the unticked ones it has. A label on only some of the items starts unticked, and
 * the picker counts the items that have it.
 *
 * @param requestId id of the label read: an answer with another id is dropped
 * @param items the items the change is for, as the list shows them
 * @param available every label to choose from, empty while GitHub is asked
 * @param chosen the labels ticked now
 */
public record BulkLabels(
        long requestId,
        RepoRef repo,
        List<WorkItem> items,
        Optional<List<String>> available,
        Set<String> chosen,
        int cursor,
        Optional<String> failure,
        Map<String, Integer> colors) {

    public BulkLabels {
        items = List.copyOf(items);
        available = available.map(List::copyOf);
        chosen = Set.copyOf(chosen);
        colors = Map.copyOf(colors);
    }

    /** Opens on the labels every item already has, while the repository's are read. */
    static BulkLabels loading(long requestId, RepoRef repo, List<WorkItem> items) {
        Set<String> shared = new LinkedHashSet<>(items.getFirst().labels());
        items.forEach(item -> shared.retainAll(item.labels()));
        Map<String, Integer> colors = new HashMap<>();
        items.forEach(item -> colors.putAll(item.labelColors()));
        return new BulkLabels(requestId, repo, items, Optional.empty(), shared, 0, Optional.empty(), colors);
    }

    /** The repository's labels with GitHub's colour of each, and the items' own when the first page left them out. */
    BulkLabels withAvailable(List<String> repository, Map<String, Integer> value) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
        names.addAll(repository);
        items.forEach(item -> names.addAll(item.labels()));
        Map<String, Integer> merged = new HashMap<>(colors);
        merged.putAll(value);
        return new BulkLabels(
                requestId, repo, items, Optional.of(new ArrayList<>(names)), chosen, 0, Optional.empty(), merged);
    }

    BulkLabels withFailure(String message) {
        return new BulkLabels(requestId, repo, items, available, chosen, cursor, Optional.of(message), colors);
    }

    BulkLabels moved(int delta) {
        int last = Math.max(0, available.map(List::size).orElse(0) - 1);
        return new BulkLabels(
                requestId,
                repo,
                items,
                available,
                chosen,
                Math.min(Math.max(cursor + delta, 0), last),
                failure,
                colors);
    }

    BulkLabels toggled() {
        if (available.isEmpty() || available.get().isEmpty()) {
            return this;
        }
        String label = available.get().get(Math.min(cursor, available.get().size() - 1));
        Set<String> next = new LinkedHashSet<>(chosen);
        if (!next.remove(label)) {
            next.add(label);
        }
        return new BulkLabels(requestId, repo, items, available, next, cursor, failure, colors);
    }

    /** How many of the items have the label now. */
    int count(String label) {
        return (int)
                items.stream().filter(item -> item.labels().contains(label)).count();
    }

    /** The ticked labels in the picker's order: what each item ends with. */
    List<String> target() {
        return available.orElse(List.of()).stream().filter(chosen::contains).toList();
    }

    /** The items whose labels the choice changes. Empty when every item already has exactly the ticked labels. */
    List<WorkItem> changed() {
        List<String> target = target();
        return items.stream()
                .filter(item ->
                        !added(item, target).isEmpty() || !removed(item, target).isEmpty())
                .toList();
    }

    /** The labels {@code item} lacks of {@code target}. */
    static List<String> added(WorkItem item, List<String> target) {
        return target.stream().filter(name -> !item.labels().contains(name)).toList();
    }

    /** The labels {@code item} has that {@code target} leaves out. */
    static List<String> removed(WorkItem item, List<String> target) {
        return item.labels().stream().filter(name -> !target.contains(name)).toList();
    }

    /**
     * What the confirmation names: each label added or removed, with how many of {@code items} it changes. "add bug to
     * 3, remove wontfix from 2".
     */
    static String summary(List<WorkItem> items, List<String> target) {
        List<String> parts = new ArrayList<>();
        for (String name : target) {
            long lacking =
                    items.stream().filter(item -> !item.labels().contains(name)).count();
            if (lacking > 0) {
                parts.add("add " + name + " to " + lacking);
            }
        }
        Set<String> gone = new LinkedHashSet<>();
        items.forEach(item -> gone.addAll(removed(item, target)));
        for (String name : gone) {
            long having =
                    items.stream().filter(item -> item.labels().contains(name)).count();
            parts.add("remove " + name + " from " + having);
        }
        return String.join(", ", parts);
    }
}
