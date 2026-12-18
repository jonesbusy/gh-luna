package io.github.jonesbusy.ghluna.github;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * The reactions shown under a description or a comment, as GitHub shows them: each reaction someone left, with its
 * count, and the user's own. {@code mine} is empty when GitHub did not say which are the user's.
 */
public record ReactionTally(Map<Reaction, Integer> counts, Set<Reaction> mine) {

    public static final ReactionTally NONE = new ReactionTally(Map.of(), Set.of());

    public ReactionTally {
        EnumMap<Reaction, Integer> left = new EnumMap<>(Reaction.class);
        counts.forEach((reaction, count) -> {
            if (count > 0) {
                left.put(reaction, count);
            }
        });
        counts = left.isEmpty() ? Map.of() : Map.copyOf(left);
        mine = mine.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(mine));
    }

    public boolean isEmpty() {
        return counts.isEmpty();
    }

    public int count(Reaction reaction) {
        return counts.getOrDefault(reaction, 0);
    }
}
