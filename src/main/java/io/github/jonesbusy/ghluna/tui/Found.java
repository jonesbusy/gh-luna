package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/**
 * What GitHub's search found for the keyword of a list that holds only the newest part of GitHub's list. The list shows
 * these items beside the ones it holds while its keyword is the one searched, and reads more of them as the cursor
 * nears their end, as it reads older pages of its own.
 *
 * @param keyword the keyword searched, as typed; empty when nothing was searched
 * @param items what GitHub found, the most recently updated first
 * @param total how many items GitHub found in all, more than {@code items} holds when it found many
 * @param pages the pages of GitHub's answer the items come from: reading more starts after them
 * @param searching the search under way, while it runs: it replaces the items when it answers
 * @param growing the read of the pages after {@code pages}, while it runs: its items are added at the end
 * @param failure why GitHub could not search, when it could not
 */
public record Found(
        String keyword,
        List<WorkItem> items,
        int total,
        int pages,
        OptionalLong searching,
        OptionalLong growing,
        Optional<String> failure) {

    public static final Found NONE =
            new Found("", List.of(), 0, 0, OptionalLong.empty(), OptionalLong.empty(), Optional.empty());

    public Found {
        items = List.copyOf(items);
    }

    /** Whether this answers {@code value}: the same terms, whatever the spaces between them. */
    public boolean answers(String value) {
        return !keyword.isBlank() && FilterQuery.parse(keyword).equals(FilterQuery.parse(value));
    }

    /** Whether GitHub answered {@code value}: its items show beside the list's own, and grow in its place. */
    public boolean shownFor(String value) {
        return answers(value) && searching.isEmpty() && failure.isEmpty();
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
                value,
                same ? items : List.of(),
                same ? total : 0,
                same ? pages : 0,
                OptionalLong.of(requestId),
                OptionalLong.empty(),
                Optional.empty());
    }

    public boolean isSearching() {
        return searching.isPresent();
    }

    /** Whether GitHub found items not read yet, and its search can still list them. */
    public boolean canGrow() {
        return growing.isEmpty() && items.size() < total && pages < WorkClient.LAST_FOUND_PAGE;
    }

    /** The pages after the ones read are being read under {@code requestId}. */
    public Found growing(long requestId) {
        return new Found(keyword, items, total, pages, searching, OptionalLong.of(requestId), failure);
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
                        ready.pages(),
                        OptionalLong.empty(),
                        OptionalLong.empty(),
                        Optional.empty());
            case Items.Failed failed ->
                new Found(
                        keyword,
                        items,
                        total,
                        pages,
                        OptionalLong.empty(),
                        OptionalLong.empty(),
                        Optional.of(failed.message()));
            case Items.NeedsSignIn ignored ->
                new Found(
                        keyword,
                        items,
                        total,
                        pages,
                        OptionalLong.empty(),
                        OptionalLong.empty(),
                        Optional.of("sign in to GitHub"));
            case Items.Loading ignored -> this;
        };
    }

    /**
     * The answer to the read {@code requestId} of the pages after the ones read: its items added at the end, each once.
     * A failure only ends the wait: what was found stays, and the next move near the end asks again.
     */
    public Found grown(long requestId, Items answer) {
        if (growing.isEmpty() || growing.getAsLong() != requestId) {
            return this;
        }
        if (!(answer instanceof Items.Ready ready)) {
            return new Found(keyword, items, total, pages, searching, OptionalLong.empty(), failure);
        }
        Set<Integer> listed = new HashSet<>();
        items.forEach(item -> listed.add(item.number()));
        List<WorkItem> all = new ArrayList<>(items);
        ready.items().stream().filter(item -> listed.add(item.number())).forEach(all::add);
        return new Found(
                keyword, all, ready.total().orElse(total), ready.pages(), searching, OptionalLong.empty(), failure);
    }

    /**
     * The same items with {@code change} applied, as the list's own get after a change made here: GitHub's search lags
     * behind it.
     */
    public Found mapped(UnaryOperator<WorkItem> change) {
        return items.isEmpty()
                ? this
                : new Found(keyword, items.stream().map(change).toList(), total, pages, searching, growing, failure);
    }

    /** The items for which {@code keep} holds, as the list's own after a change that takes items out of it. */
    public Found filtered(Predicate<WorkItem> keep) {
        if (items.isEmpty()) {
            return this;
        }
        List<WorkItem> kept = items.stream().filter(keep).toList();
        return new Found(
                keyword,
                kept,
                Math.max(kept.size(), total - (items.size() - kept.size())),
                pages,
                searching,
                growing,
                failure);
    }
}
