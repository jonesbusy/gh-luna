package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import java.util.List;
import java.util.Optional;

/**
 * The links of an agent's conversation: the one {@code ]} or {@code [} chose, the list J opened over it, and the item
 * being opened. They live with the popup, since the conversation is not tied to the repository on screen.
 *
 * @param chosen the link chosen, if any
 * @param list the issues and pull requests of the conversation, while J shows them
 * @param asked the item GitHub is asked the kind of, to open it
 */
record ConversationLinks(Optional<Chosen> chosen, Optional<TextLinks> list, Optional<Asked> asked) {

    static final ConversationLinks NONE = new ConversationLinks(Optional.empty(), Optional.empty(), Optional.empty());

    /**
     * A chosen link, known by what it leads to rather than by its rank alone: the rows are laid out again while the
     * agent answers.
     *
     * @param index its rank among the links when it was chosen
     * @param occurrence how many links before it lead to the same place
     */
    record Chosen(String target, int index, int occurrence) {}

    record Asked(long requestId, ItemRef target) {}

    /** The rank of the chosen link in {@code links}, or -1 when none is chosen or it is gone. */
    int index(List<CommentText.Link> links) {
        if (chosen.isEmpty()) {
            return -1;
        }
        Chosen link = chosen.get();
        // A reference may still be on its way when it is chosen: #1 becomes #12
        if (link.index() < links.size() && links.get(link.index()).target().startsWith(link.target())) {
            return link.index();
        }
        int left = link.occurrence();
        for (int at = 0; at < links.size(); at++) {
            if (links.get(at).target().equals(link.target()) && left-- == 0) {
                return at;
            }
        }
        return -1;
    }

    Optional<CommentText.Link> link(List<CommentText.Link> links) {
        int at = index(links);
        return at < 0 ? Optional.empty() : Optional.of(links.get(at));
    }

    /** Another link chosen: an item still being asked about is not opened any more. */
    ConversationLinks choosing(List<CommentText.Link> links, int at) {
        String target = links.get(at).target();
        int before = (int) links.subList(0, at).stream()
                .filter(link -> link.target().equals(target))
                .count();
        return new ConversationLinks(Optional.of(new Chosen(target, at, before)), list, Optional.empty());
    }

    ConversationLinks withList(Optional<TextLinks> value) {
        return new ConversationLinks(chosen, value, asked);
    }

    ConversationLinks withAsked(Optional<Asked> value) {
        return new ConversationLinks(chosen, list, value);
    }
}
