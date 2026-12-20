package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * What GitHub's search found for the keyword of a list that holds only the newest part of GitHub's list. The list shows
 * these items beside the ones it holds while its keyword is the one searched.
 *
 * @param keyword the keyword searched, as typed; empty when nothing was searched
 * @param items what GitHub found, the most recently updated first
 * @param total how many items GitHub found in all, more than {@code items} holds when it found many
 * @param searching the search under way, while it runs
 * @param failure why GitHub could not search, when it could not
 */
public record Found(String keyword, List<WorkItem> items, int total, OptionalLong searching, Optional<String> failure) {

    public static final Found NONE = new Found("", List.of(), 0, OptionalLong.empty(), Optional.empty());

    public Found {
        items = List.copyOf(items);
    }

    /** Whether this answers {@code value}: the same terms, whatever the spaces between them. */
    public boolean answers(String value) {
        return !keyword.isBlank() && FilterQuery.parse(keyword).equals(FilterQuery.parse(value));
    }

    /** The items to show beside the list's own for {@code value}: none for another keyword. */
    public List<WorkItem> itemsFor(String value) {
        return items.isEmpty() || !answers(value) ? List.of() : items;
    }

    /**
     * {@code value} searched under {@code requestId}. A search of the same keyword again keeps what it found until the
     * answer replaces it.
     */
    public Found searching(String value, long requestId) {
        boolean same = answers(value);
        return new Found(
                value, same ? items : List.of(), same ? total : 0, OptionalLong.of(requestId), Optional.empty());
    }

    public boolean isSearching() {
        return searching.isPresent();
    }

    /** The answer to the search {@code requestId}; an answer to an earlier search changes nothing. */
    public Found answered(long requestId, Items answer) {
        if (searching.isEmpty() || searching.getAsLong() != requestId) {
            return this;
        }
        return switch (answer) {
            case Items.Ready ready ->
                new Found(
                        keyword,
                        ready.items(),
                        ready.total().orElse(ready.items().size()),
                        OptionalLong.empty(),
                        Optional.empty());
            case Items.Failed failed ->
                new Found(keyword, items, total, OptionalLong.empty(), Optional.of(failed.message()));
            case Items.NeedsSignIn ignored ->
                new Found(keyword, items, total, OptionalLong.empty(), Optional.of("sign in to GitHub"));
            case Items.Loading ignored -> this;
        };
    }

    /**
     * The same items with {@code change} applied, as the list's own get after a change made here: GitHub's search lags
     * behind it.
     */
    public Found mapped(UnaryOperator<WorkItem> change) {
        return items.isEmpty()
                ? this
                : new Found(keyword, items.stream().map(change).toList(), total, searching, failure);
    }

    /** The items for which {@code keep} holds, as the list's own after a change that takes items out of it. */
    public Found filtered(Predicate<WorkItem> keep) {
        if (items.isEmpty()) {
            return this;
        }
        List<WorkItem> kept = items.stream().filter(keep).toList();
        return new Found(
                keyword, kept, Math.max(kept.size(), total - (items.size() - kept.size())), searching, failure);
    }
}
