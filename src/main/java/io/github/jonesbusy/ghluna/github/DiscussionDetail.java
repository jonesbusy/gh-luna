package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * A discussion as its own page shows it.
 *
 * @param description its first text, with its reactions
 * @param closedAs why it was closed, such as {@code resolved}; empty while open, or without a reason
 * @param upvoted whether the signed-in user is among those who upvoted it
 */
public record DiscussionDetail(
        Discussion discussion,
        Comment description,
        Optional<String> closedAs,
        Lock lock,
        boolean upvoted,
        Optional<Poll> poll,
        Permissions permissions,
        boolean canSubscribe,
        Optional<Subscription> subscription) {
    public record Permissions(boolean react, boolean upvote, boolean mark, boolean unmark, boolean edit) {
        public Permissions(boolean react, boolean upvote) {
            this(react, upvote, false, false, false);
        }

        public static final Permissions NONE = new Permissions(false, false);
    }

    public DiscussionDetail(
            Discussion discussion,
            Comment description,
            Optional<String> closedAs,
            Lock lock,
            boolean upvoted,
            Optional<Poll> poll) {
        this(discussion, description, closedAs, lock, upvoted, poll, Permissions.NONE, false, Optional.empty());
    }

    /** The poll of a discussion, in the order its author gave the options. */
    public record Poll(String question, int votes, List<Option> options) {

        /** @param mine whether the signed-in user voted for it */
        public record Option(String text, int votes, boolean mine) {}

        public Poll {
            options = List.copyOf(options);
        }
    }
}
