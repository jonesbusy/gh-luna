package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DiscussionClient.CommentAction;
import io.github.jonesbusy.ghluna.github.DiscussionComment;
import io.github.jonesbusy.ghluna.github.DiscussionDetail;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.Subscription;
import java.util.Optional;

/** A change confirmed on a discussion, addressed by the node selected before the confirmation. */
sealed interface DiscussionOperation {
    record CommentChange(String id, CommentAction action, String body, String prompt) implements DiscussionOperation {}

    record Moderate(String id, PullPopup.Moderate.Choice choice) implements DiscussionOperation {}

    record Manage(String id, DiscussionClient.Change change, String prompt) implements DiscussionOperation {}

    record Post(String discussionId, String body, Optional<String> parent, Optional<String> author)
            implements DiscussionOperation {}

    record React(PullChange.Reactions change) implements DiscussionOperation {}

    record Vote(String id, boolean add, String target) implements DiscussionOperation {}

    record Watch(String id, Subscription state) implements DiscussionOperation {}

    default String question(int number) {
        return switch (this) {
            case CommentChange comment -> comment.prompt() + " on #" + number + "?";
            case Moderate moderate -> moderate.choice().label() + " this comment on #" + number + "?";
            case Manage manage -> manage.prompt() + " on #" + number + "?";
            case Post post ->
                post.author()
                        .map(author -> "Reply to @" + author + " in discussion #" + number + "?")
                        .orElse("Comment on discussion #" + number + "?");
            case React react -> PullPlan.reactionQuestion(number, react.change());
            case Vote vote ->
                (vote.add() ? "Upvote " : "Remove your upvote from ") + vote.target() + " on #" + number + "?";
            case Watch watch ->
                (watch.state() == Subscription.SUBSCRIBED ? "Subscribe to" : "Unsubscribe from") + " discussion #"
                        + number + "?";
        };
    }

    sealed interface Result permits Managed, Reacted, Voted, Watching, Refresh {}

    record Refresh(Optional<String> focus) implements Result {}

    record Managed(DiscussionDetail detail) implements Result {}

    record Reacted(Reactions reactions) implements Result {}

    record Voted(String id, DiscussionClient.Vote vote) implements Result {}

    record Watching(Subscription state) implements Result {}

    static DiscussionClient.Conversation updated(DiscussionClient.Conversation read, Result result) {
        if (result instanceof Managed managed) {
            var head = managed.detail();
            var detail = new DiscussionDetail(
                    head.discussion(),
                    head.description(),
                    head.closedAs(),
                    head.lock(),
                    head.upvoted(),
                    read.detail().poll(),
                    head.permissions(),
                    head.canSubscribe(),
                    head.subscription());
            return new DiscussionClient.Conversation(detail, read.comments(), read.total(), false);
        }
        DiscussionDetail detail = read.detail();
        Discussion head = detail.discussion();
        Comment body = detail.description();
        boolean mine = detail.upvoted();
        var permissions = detail.permissions();
        var subscription = detail.subscription();
        var comments = read.comments();
        if (result instanceof Watching watching) subscription = Optional.of(watching.state());
        else if (result instanceof Reacted reacted
                && reacted.reactions().subjectId().equals(head.id())) {
            body = body.withReactions(reacted.reactions().tally());
            permissions = new DiscussionDetail.Permissions(
                    reacted.reactions().allowed(),
                    permissions.upvote(),
                    permissions.mark(),
                    permissions.unmark(),
                    permissions.edit());
        } else if (result instanceof Voted voted && voted.id().equals(head.id())) {
            head = head.withUpvotes(voted.vote().count());
            mine = voted.vote().mine();
            permissions = new DiscussionDetail.Permissions(
                    permissions.react(),
                    voted.vote().canUpvote(),
                    permissions.mark(),
                    permissions.unmark(),
                    permissions.edit());
        } else {
            comments =
                    comments.stream().map(comment -> updated(comment, result)).toList();
        }
        return new DiscussionClient.Conversation(
                new DiscussionDetail(
                        head,
                        body,
                        detail.closedAs(),
                        detail.lock(),
                        mine,
                        detail.poll(),
                        permissions,
                        detail.canSubscribe(),
                        subscription),
                comments,
                read.total(),
                false);
    }

    private static DiscussionComment updated(DiscussionComment row, Result result) {
        var comment = row.comment();
        var permissions = row.permissions();
        int count = row.upvotes();
        boolean mine = row.upvoted();
        if (result instanceof Reacted reacted && reacted.reactions().subjectId().equals(row.id())) {
            comment = comment.withReactions(reacted.reactions().tally());
            permissions = new DiscussionDetail.Permissions(
                    reacted.reactions().allowed(),
                    permissions.upvote(),
                    permissions.mark(),
                    permissions.unmark(),
                    permissions.edit());
        } else if (result instanceof Voted voted && voted.id().equals(row.id())) {
            count = voted.vote().count();
            mine = voted.vote().mine();
            permissions = new DiscussionDetail.Permissions(
                    permissions.react(),
                    voted.vote().canUpvote(),
                    permissions.mark(),
                    permissions.unmark(),
                    permissions.edit());
        } else if (row.replies().isEmpty()) return row;
        return new DiscussionComment(
                comment,
                row.url(),
                count,
                mine,
                row.answer(),
                row.deleted(),
                row.replies().stream().map(reply -> updated(reply, result)).toList(),
                row.replyCount(),
                permissions);
    }
}
