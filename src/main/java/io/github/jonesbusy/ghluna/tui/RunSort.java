package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkflowRun;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The orders {@code S} offers on the actions tab, the default first. Ties keep the newest run first. */
public enum RunSort {
    NEWEST("Newest first", Comparator.comparing(WorkflowRun::startedAt).reversed()),
    OLDEST("Oldest first", Comparator.comparing(WorkflowRun::startedAt)),
    OUTCOME("Failing first", Comparator.comparing(WorkflowRun::outcome)),
    WORKFLOW("Workflow", Comparator.comparing(run -> run.workflow().toLowerCase(Locale.ROOT))),
    BRANCH("Branch", Comparator.comparing(run -> run.branch().toLowerCase(Locale.ROOT))),
    LONGEST(
            "Longest first",
            Comparator.comparing((WorkflowRun run) -> run.took().orElse(Duration.ZERO))
                    .reversed());

    private final String label;
    private final Comparator<WorkflowRun> order;

    RunSort(String label, Comparator<WorkflowRun> order) {
        this.label = label;
        this.order = order;
    }

    public String label() {
        return label;
    }

    List<WorkflowRun> sorted(List<WorkflowRun> runs) {
        Comparator<WorkflowRun> newest =
                Comparator.comparing(WorkflowRun::startedAt).reversed();
        return runs.stream().sorted(order.thenComparing(newest)).toList();
    }
}
