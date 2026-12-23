package io.github.jonesbusy.ghluna.tui;

/** The words for a relationship the relationships popup adds or removes: the question, then what was done. Pure. */
final class RelationText {

    private RelationText() {}

    /** "Add #12 as a sub-issue of #7?", naming the parent a new parent replaces. */
    static String question(int number, PullChange.Relate change) {
        String self = "#" + number;
        String other = change.other().reference(change.repo());
        if (change.add()) {
            return switch (change.other().relation()) {
                case SUB_ISSUE -> "Add " + other + " as a sub-issue of " + self + "?";
                case PARENT ->
                    "Make " + other + " the parent of " + self + "?"
                            + change.replacing()
                                    .map(parent -> " It leaves its parent " + parent.reference(change.repo()) + ".")
                                    .orElse("");
                case BLOCKED_BY -> "Mark " + self + " as blocked by " + other + "?";
                case BLOCKING -> "Mark " + self + " as blocking " + other + "?";
                case DUPLICATE_OF -> "Close " + self + " as a duplicate of " + other + "?";
                case CLOSES -> "Link " + other + " to " + self + "? Merging " + self + " closes it.";
                case CLOSED_BY, MENTIONED_IN, MENTIONS -> "Link " + other + " to " + self + "?";
            };
        }
        return switch (change.other().relation()) {
            case SUB_ISSUE -> "Remove " + other + " from the sub-issues of " + self + "? The issue itself stays.";
            case PARENT -> "Remove " + self + " from its parent " + other + "?";
            case BLOCKED_BY -> "Mark " + self + " as no longer blocked by " + other + "?";
            case BLOCKING -> "Mark " + self + " as no longer blocking " + other + "?";
            case DUPLICATE_OF -> "Reopen " + self + " to take back the duplicate of " + other + "?";
            case CLOSES -> "Unlink " + other + " from " + self + "? Merging " + self + " no longer closes it.";
            case CLOSED_BY, MENTIONED_IN, MENTIONS -> "Unlink " + other + " from " + self + "?";
        };
    }

    /** "Added #12 as a sub-issue of #7", once GitHub made the change. */
    static String done(int number, PullChange.Relate change) {
        String self = "#" + number;
        String other = change.other().reference(change.repo());
        if (change.add()) {
            return switch (change.other().relation()) {
                case SUB_ISSUE -> "Added " + other + " as a sub-issue of " + self;
                case PARENT -> "Made " + other + " the parent of " + self;
                case BLOCKED_BY -> "Marked " + self + " as blocked by " + other;
                case BLOCKING -> "Marked " + self + " as blocking " + other;
                case DUPLICATE_OF -> "Closed " + self + " as a duplicate of " + other;
                case CLOSES, CLOSED_BY, MENTIONED_IN, MENTIONS -> "Linked " + other + " to " + self;
            };
        }
        return switch (change.other().relation()) {
            case SUB_ISSUE -> "Removed " + other + " from the sub-issues of " + self;
            case PARENT -> "Removed " + self + " from its parent " + other;
            case BLOCKED_BY -> "Marked " + self + " as no longer blocked by " + other;
            case BLOCKING -> "Marked " + self + " as no longer blocking " + other;
            case DUPLICATE_OF -> "Took back the duplicate of " + other + " on " + self;
            case CLOSES, CLOSED_BY, MENTIONED_IN, MENTIONS -> "Unlinked " + other + " from " + self;
        };
    }
}
