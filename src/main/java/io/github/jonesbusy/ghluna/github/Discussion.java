package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * A discussion of a repository, as its list shows it.
 *
 * @param id GitHub's GraphQL id, which every change to it takes
 * @param author the login of who started it, {@code ghost} for a deleted account
 * @param answered whether a comment is marked as the answer; never in a category that takes none
 * @param pinned whether the repository pins it above the others
 * @param comments the comments GitHub counts, without their replies
 * @param labelColors the colour of each label, by name
 */
public record Discussion(
        String id,
        int number,
        String title,
        String url,
        String author,
        DiscussionCategory category,
        boolean closed,
        boolean answered,
        boolean locked,
        boolean pinned,
        int comments,
        int upvotes,
        List<String> labels,
        Map<String, Integer> labelColors,
        Instant createdAt,
        Instant updatedAt,
        Access access) {
    public record Access(boolean close, boolean reopen, boolean update, boolean label) {}

    public Discussion(
            String id,
            int number,
            String title,
            String url,
            String author,
            DiscussionCategory category,
            boolean closed,
            boolean answered,
            boolean locked,
            boolean pinned,
            int comments,
            int upvotes,
            List<String> labels,
            Map<String, Integer> labelColors,
            Instant createdAt,
            Instant updatedAt) {
        this(
                id,
                number,
                title,
                url,
                author,
                category,
                closed,
                answered,
                locked,
                pinned,
                comments,
                upvotes,
                labels,
                labelColors,
                createdAt,
                updatedAt,
                new Access(false, false, false, false));
    }

    public boolean canToggle() {
        return closed ? access.reopen() : access.close();
    }

    public Discussion {
        answered = answered && category.answerable();
        labels = List.copyOf(labels);
        labelColors = Map.copyOf(labelColors);
    }

    /** Whether it waits for an answer: a category that takes none leaves it neither answered nor unanswered. */
    public boolean unanswered() {
        return category.answerable() && !answered;
    }

    public Discussion withUpvotes(int count) {
        return withCounts(pinned, count);
    }

    public Discussion withPinned(boolean value) {
        return withCounts(value, upvotes);
    }

    private Discussion withCounts(boolean value, int count) {
        return new Discussion(
                id,
                number,
                title,
                url,
                author,
                category,
                closed,
                answered,
                locked,
                value,
                comments,
                count,
                labels,
                labelColors,
                createdAt,
                updatedAt,
                access);
    }
}
