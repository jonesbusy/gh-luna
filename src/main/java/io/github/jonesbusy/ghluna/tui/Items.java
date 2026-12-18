package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** What a list shows: nothing loaded yet, the items, or why GitHub could not give them. */
public sealed interface Items permits Items.Loading, Items.Ready, Items.NeedsSignIn, Items.Failed {

    record Loading() implements Items {}

    /**
     * The items, with a notice when they are a saved copy GitHub could not replace. {@code more} says GitHub has items
     * the list leaves out.
     */
    record Ready(List<WorkItem> items, Optional<String> notice, boolean more) implements Items {

        public Ready {
            items = List.copyOf(items);
        }

        public Ready(List<WorkItem> items, Optional<String> notice) {
            this(items, notice, false);
        }

        public Ready(List<WorkItem> items) {
            this(items, Optional.empty());
        }
    }

    /** No token at all: the list cannot be read until the user signs in. */
    record NeedsSignIn() implements Items {}

    record Failed(String message) implements Items {}

    /** The items with {@code change} applied to each; a list not loaded is left as it is. */
    static Items mapped(Items items, UnaryOperator<WorkItem> change) {
        return items instanceof Ready ready
                ? new Ready(ready.items().stream().map(change).toList(), ready.notice(), ready.more())
                : items;
    }

    /** The items for which {@code keep} holds; a list not loaded is left as it is. */
    static Items filtered(Items items, Predicate<WorkItem> keep) {
        return items instanceof Ready ready
                ? new Ready(ready.items().stream().filter(keep).toList(), ready.notice(), ready.more())
                : items;
    }
}
