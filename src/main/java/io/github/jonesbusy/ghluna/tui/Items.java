package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;

/** What a list shows: nothing loaded yet, the items, or why GitHub could not give them. */
public sealed interface Items permits Items.Loading, Items.Ready, Items.NeedsSignIn, Items.Failed {

    record Loading() implements Items {}

    /** The items, with a notice when they are a saved copy GitHub could not replace. */
    record Ready(List<WorkItem> items, Optional<String> notice) implements Items {

        public Ready {
            items = List.copyOf(items);
        }

        public Ready(List<WorkItem> items) {
            this(items, Optional.empty());
        }
    }

    /** No token at all: the list cannot be read until the user signs in. */
    record NeedsSignIn() implements Items {}

    record Failed(String message) implements Items {}
}
