package io.github.jonesbusy.ghluna.github;

import java.util.List;

/**
 * A comment of a discussion, or a reply to one.
 *
 * @param comment who wrote what and when, its reactions, and whether it is hidden
 * @param url its own address on GitHub
 * @param upvoted whether the signed-in user is among those who upvoted it
 * @param answer whether it is marked as the answer: a reply can be, as well as a comment
 * @param deleted whether its author deleted it: GitHub keeps it, without a text, for the replies under it
 * @param replies the replies read, the oldest first; a reply has none
 * @param replyCount how many replies GitHub counts, more than {@code replies} holds when it has very many
 */
public record DiscussionComment(
        Comment comment,
        String url,
        int upvotes,
        boolean upvoted,
        boolean answer,
        boolean deleted,
        List<DiscussionComment> replies,
        int replyCount,
        DiscussionDetail.Permissions permissions) {
    public DiscussionComment(
            Comment comment,
            String url,
            int upvotes,
            boolean upvoted,
            boolean answer,
            boolean deleted,
            List<DiscussionComment> replies,
            int replyCount) {
        this(comment, url, upvotes, upvoted, answer, deleted, replies, replyCount, DiscussionDetail.Permissions.NONE);
    }

    public DiscussionComment {
        replies = List.copyOf(replies);
    }

    /** GitHub's GraphQL id. */
    public String id() {
        return comment.nodeId();
    }

    /** Whether it is the answer, or one of its replies is: GitHub shows the whole thread first. */
    public boolean holdsAnswer() {
        return answer || replies.stream().anyMatch(DiscussionComment::answer);
    }

    DiscussionComment withReplies(List<DiscussionComment> value) {
        return new DiscussionComment(comment, url, upvotes, upvoted, answer, deleted, value, replyCount, permissions);
    }
}
