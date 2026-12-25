package io.github.jonesbusy.ghluna.tui;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The orders {@code S} offers on the agents screen, the default first. Ties keep the newest run first: a run's id grows
 * with each one started, so it orders them even when two started in the same second.
 */
public enum AgentSort {
    NEEDS_YOU("Needs you, then newest", Comparator.comparing((AgentQuestion run) -> !run.needsYou())),
    NEWEST("Newest first", (one, other) -> 0),
    OLDEST("Oldest first", Comparator.comparingLong(AgentQuestion::id)),
    RUNNING("Running first", Comparator.comparing((AgentQuestion run) -> !run.running())),
    REPOSITORY("Repository", Comparator.comparing(run -> run.subject().toLowerCase(Locale.ROOT))),
    AGENT("Agent", Comparator.comparing(run -> run.kind().title().toLowerCase(Locale.ROOT)));

    private static final Comparator<AgentQuestion> NEWEST_FIRST =
            Comparator.comparingLong(AgentQuestion::id).reversed();

    private final String label;
    private final Comparator<AgentQuestion> order;

    AgentSort(String label, Comparator<AgentQuestion> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<AgentQuestion> sorted(List<AgentQuestion> runs) {
        return runs.stream().sorted(order.thenComparing(NEWEST_FIRST)).toList();
    }
}
