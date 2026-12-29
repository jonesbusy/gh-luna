package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;

/**
 * What GitHub's search found for the keyword of the discussions tab, as {@link Found} is for the pull requests and the
 * issues: shown beside the discussions the tab holds while its keyword is the one searched.
 *
 * @param keyword the keyword searched, as typed; empty when nothing was searched
 * @param total how many GitHub found in all
 * @param next the cursor of the page after the ones read, empty at the end
 * @param pages the pages they come from: a refresh reads as many
 * @param searching the search under way, whose answer replaces them
 * @param growing the read of the page after them, while it runs
 */
public record FoundDiscussions(
        String keyword,
        List<Discussion> discussions,
        int total,
        Optional<String> next,
        int pages,
        OptionalLong searching,
        OptionalLong growing,
        Optional<String> failure) {

    /** The most GitHub's search lists, however many it found. */
    static final int LIMIT = 1000;

    static final FoundDiscussions NONE = new FoundDiscussions(
            "", List.of(), 0, Optional.empty(), 0, OptionalLong.empty(), OptionalLong.empty(), Optional.empty());

    public FoundDiscussions {
        discussions = List.copyOf(discussions);
    }

    /** Whether this answers {@code value}: the same terms, whatever the spaces between them. */
    boolean answers(String value) {
        return !keyword.isBlank() && FilterQuery.parse(keyword).equals(FilterQuery.parse(value));
    }

    /** Whether GitHub answered {@code value}: what it found shows, and grows in place of the list. */
    boolean shownFor(String value) {
        return answers(value) && searching.isEmpty() && failure.isEmpty();
    }

    /** {@code value} searched under {@code id}. The same search again keeps what it found until the answer. */
    FoundDiscussions searching(String value, long id) {
        FoundDiscussions kept = answers(value) ? this : NONE;
        return new FoundDiscussions(
                value,
                kept.discussions,
                kept.total,
                kept.next,
                kept.pages,
                OptionalLong.of(id),
                OptionalLong.empty(),
                Optional.empty());
    }

    boolean waitsFor(long id) {
        return searching.isPresent() && searching.getAsLong() == id;
    }

    FoundDiscussions answered(DiscussionClient.Listed answer, int read) {
        return new FoundDiscussions(
                keyword,
                answer.discussions(),
                answer.total(),
                answer.next(),
                read,
                OptionalLong.empty(),
                OptionalLong.empty(),
                Optional.empty());
    }

    FoundDiscussions failed(String message) {
        return new FoundDiscussions(
                keyword,
                discussions,
                total,
                next,
                pages,
                OptionalLong.empty(),
                OptionalLong.empty(),
                Optional.of(message));
    }

    boolean canGrow() {
        return growing.isEmpty() && next.isPresent() && discussions.size() < LIMIT;
    }

    FoundDiscussions withGrowing(OptionalLong id) {
        return new FoundDiscussions(keyword, discussions, total, next, pages, searching, id, failure);
    }

    boolean waitsForMore(long id) {
        return growing.isPresent() && growing.getAsLong() == id;
    }

    FoundDiscussions grown(DiscussionClient.Listed answer) {
        return new FoundDiscussions(
                keyword,
                DiscussionsTab.joined(discussions, answer.discussions()),
                answer.total(),
                answer.next(),
                pages + 1,
                searching,
                OptionalLong.empty(),
                failure);
    }
}
