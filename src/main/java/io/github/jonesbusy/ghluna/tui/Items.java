package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** What a list shows: nothing loaded yet, the items, or why GitHub could not give them. */
public sealed interface Items permits Items.Loading, Items.Ready, Items.NeedsSignIn, Items.Failed {

    record Loading() implements Items {}

    /**
     * The items, with a notice when they are a saved copy GitHub could not replace. {@code more} says GitHub has items
     * the list leaves out.
     *
     * @param pages the pages of GitHub's list the items come from: reading more starts after them
     * @param reading whether more of the same read is on its way: the list is still growing
     * @param total how many items GitHub counts in the whole list, when it said
     */
    record Ready(
            List<WorkItem> items, Optional<String> notice, boolean more, int pages, boolean reading, OptionalInt total)
            implements Items {

        public Ready {
            items = List.copyOf(items);
        }

        public Ready(List<WorkItem> items, Optional<String> notice, boolean more) {
            this(items, notice, more, 1, false, OptionalInt.empty());
        }

        public Ready(List<WorkItem> items, Optional<String> notice) {
            this(items, notice, false);
        }

        public Ready(List<WorkItem> items) {
            this(items, Optional.empty());
        }

        Ready withItems(List<WorkItem> value) {
            return new Ready(value, notice, more, pages, reading, total);
        }

        /**
         * The items of later pages added at the end, each once: an item updated since the first pages were read can be
         * on both. {@code next} holds those pages' items, and says whether GitHub has more after them.
         */
        Ready extendedBy(Ready next) {
            Set<ItemRef> listed = new HashSet<>();
            items.forEach(item -> listed.add(ItemRef.of(item)));
            List<WorkItem> all = new ArrayList<>(items);
            next.items().stream().filter(item -> listed.add(ItemRef.of(item))).forEach(all::add);
            return new Ready(all, notice, next.more(), next.pages(), reading, total);
        }

        /** Whether GitHub has items this list leaves out and can still list them. */
        boolean canGrow() {
            return more && !reading && pages < WorkClient.LAST_PAGE;
        }
    }

    /** No token at all: the list cannot be read until the user signs in. */
    record NeedsSignIn() implements Items {}

    record Failed(String message) implements Items {}

    /** The items with {@code change} applied to each; a list not loaded is left as it is. */
    static Items mapped(Items items, UnaryOperator<WorkItem> change) {
        return items instanceof Ready ready
                ? ready.withItems(ready.items().stream().map(change).toList())
                : items;
    }

    /**
     * The items for which {@code keep} holds; a list not loaded is left as it is. GitHub's count drops by the items left
     * out, so the tab does not count an issue closed here until the next read.
     */
    static Items filtered(Items items, Predicate<WorkItem> keep) {
        if (!(items instanceof Ready ready)) {
            return items;
        }
        List<WorkItem> kept = ready.items().stream().filter(keep).toList();
        int gone = ready.items().size() - kept.size();
        OptionalInt total = ready.total().isPresent()
                ? OptionalInt.of(Math.max(kept.size(), ready.total().getAsInt() - gone))
                : ready.total();
        return new Ready(kept, ready.notice(), ready.more(), ready.pages(), ready.reading(), total);
    }
}
