package io.github.jonesbusy.ghluna.git;

import java.util.Optional;

/**
 * What one deletion of a tag removes: the clone's tag, the remote's, or both.
 *
 * @param tag the tag's name
 * @param local whether the clone's tag goes
 * @param remote the remote the tag is deleted on, if any
 */
public record TagDeletion(String tag, boolean local, Optional<String> remote) {

    public TagDeletion {
        // A name git could read as an option is never passed on
        if (tag == null || tag.isBlank() || tag.startsWith("-") || tag.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Not a tag name: " + tag);
        }
        if (remote.filter(name -> name.isBlank() || name.startsWith("-")).isPresent()) {
            throw new IllegalArgumentException("Not a remote: " + remote.get());
        }
        if (!local && remote.isEmpty()) {
            throw new IllegalArgumentException("A deletion removes the local tag, the remote one, or both");
        }
    }

    /** In words, for a choice or a question: "locally", "on origin" or "locally and on origin". */
    public String where() {
        if (remote.isEmpty()) {
            return "locally";
        }
        return (local ? "locally and on " : "on ") + remote.get();
    }
}
