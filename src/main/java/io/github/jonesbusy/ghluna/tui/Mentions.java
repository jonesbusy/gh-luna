package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import java.util.List;
import java.util.Optional;

/**
 * The pull requests and issues the conversation on screen mentions, which J lists with the linked ones. GitHub is
 * asked about the references once the conversation is in, and again only when they change.
 *
 * @param asked the references GitHub was last asked about, in reading order
 * @param requestId the read whose answer is taken, 0 when none is on its way
 * @param items what GitHub said they are, kept while a new read is on its way; empty until the first answer
 */
public record Mentions(List<ItemRef> asked, long requestId, Optional<List<Linked>> items) {

    /** Nothing asked yet. */
    public static final Mentions NONE = new Mentions(List.of(), 0, Optional.empty());

    public Mentions {
        asked = List.copyOf(asked);
        items = items.map(List::copyOf);
    }

    /** Whether GitHub was asked about these references already, or needs not be. */
    boolean covers(List<ItemRef> references) {
        return asked.equals(references) && (requestId != 0 || items.isPresent());
    }

    /** GitHub's answer to {@code id}: dropped when a newer read replaced it. */
    Mentions answered(long id, List<Linked> value) {
        return id == requestId ? new Mentions(asked, 0, Optional.of(value)) : this;
    }
}
