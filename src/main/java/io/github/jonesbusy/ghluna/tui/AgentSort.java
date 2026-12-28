package io.github.jonesbusy.ghluna.tui;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The orders {@code S} offers on the agents screen, the default first. Ties keep the runs of this machine before
 * Copilot's work on GitHub, so its late answer moves none of them, then the newest first.
 */
public enum AgentSort {
    NEEDS_YOU("Needs you, then newest", Comparator.comparing((AgentRow run) -> !run.needsYou())),
    NEWEST("Newest first", (one, other) -> 0),
    OLDEST(
            "Oldest first",
            Comparator.comparing((AgentRow run) -> run instanceof CloudRow).thenComparingLong(AgentRow::age)),
    RUNNING("Running first", Comparator.comparing((AgentRow run) -> !run.running())),
    REPOSITORY("Repository", Comparator.comparing(run -> run.subject().toLowerCase(Locale.ROOT))),
    AGENT("Agent", Comparator.comparing(run -> run.agentName().toLowerCase(Locale.ROOT)));

    private static final Comparator<AgentRow> NEWEST_FIRST =
            Comparator.comparingLong(AgentRow::age).reversed();

    private static final Comparator<AgentRow> HERE_FIRST = Comparator.comparing(run -> run instanceof CloudRow);

    private final String label;
    private final Comparator<AgentRow> order;

    AgentSort(String label, Comparator<AgentRow> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<AgentRow> sorted(List<AgentRow> runs) {
        return runs.stream()
                .sorted(order.thenComparing(HERE_FIRST).thenComparing(NEWEST_FIRST))
                .toList();
    }
}
