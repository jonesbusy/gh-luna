package io.github.jonesbusy.ghluna.github;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The reactions on a description or a comment, as GitHub counts them.
 *
 * @param subjectId the GraphQL id a reaction is added to or removed from
 * @param mine the reactions the signed-in user left
 * @param allowed whether GitHub lets the user react: not on a locked conversation or an archived repository
 */
public record Reactions(String subjectId, Map<Reaction, Integer> counts, Set<Reaction> mine, boolean allowed) {

    public Reactions {
        if (subjectId == null || subjectId.isBlank()) {
            throw new IllegalArgumentException("Reactions need the id of what they are on");
        }
        counts = counts.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(counts));
        mine = mine.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(mine));
    }

    public int count(Reaction reaction) {
        return counts.getOrDefault(reaction, 0);
    }

    /** What the conversation shows of them. */
    public ReactionTally tally() {
        return new ReactionTally(counts, mine);
    }
}
