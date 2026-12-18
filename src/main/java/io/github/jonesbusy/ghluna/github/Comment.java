package io.github.jonesbusy.ghluna.github;

import java.time.Instant;
import java.util.Optional;

/**
 * A comment in the conversation ({@code inline} false) or on a line of the diff ({@code inline} true).
 *
 * @param id GitHub's REST id, which a delete takes; 0 when not known
 * @param nodeId GitHub's GraphQL id, which hide and unhide take; empty when not known
 * @param reactions the reactions shown under it
 */
public record Comment(
        String author,
        Instant createdAt,
        String body,
        boolean inline,
        long id,
        String nodeId,
        Moderation moderation,
        ReactionTally reactions) {

    public Comment {
        reactions = reactions == null ? ReactionTally.NONE : reactions;
    }

    public Comment(
            String author,
            Instant createdAt,
            String body,
            boolean inline,
            long id,
            String nodeId,
            Moderation moderation) {
        this(author, createdAt, body, inline, id, nodeId, moderation, ReactionTally.NONE);
    }

    public Comment(String author, Instant createdAt, String body, boolean inline) {
        this(author, createdAt, body, inline, 0, "", Moderation.UNKNOWN);
    }

    Comment withModeration(Moderation value) {
        return new Comment(author, createdAt, body, inline, id, nodeId, value, reactions);
    }

    public Comment withReactions(ReactionTally value) {
        return new Comment(author, createdAt, body, inline, id, nodeId, moderation, value);
    }

    /** Whether GitHub knows this comment by its ids, so it can be hidden or deleted. */
    public boolean identified() {
        return id > 0 && !nodeId.isBlank();
    }

    /**
     * Whether the comment is hidden and why, and what the signed-in user may do with it. When GitHub could not be asked,
     * everything is offered and GitHub refuses what the user may not do.
     *
     * @param reason empty for a shown comment, or a hidden one whose reason GitHub did not give
     */
    public record Moderation(boolean hidden, Optional<HideReason> reason, boolean canHide, boolean canDelete) {

        public static final Moderation UNKNOWN = new Moderation(false, Optional.empty(), true, true);

        /** "hidden as outdated", or "hidden" without a reason. */
        public String hiddenWords() {
            return reason.map(value -> "hidden as " + value.words()).orElse("hidden");
        }
    }
}
