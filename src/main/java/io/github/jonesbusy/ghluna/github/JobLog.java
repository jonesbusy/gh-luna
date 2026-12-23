package io.github.jonesbusy.ghluna.github;

import java.util.List;

/**
 * The log of one job, as GitHub keeps it: the raw lines, with their timestamps.
 *
 * @param steps the steps of the job, empty when GitHub did not say
 * @param dropped the lines left out at the start of a very long log, which keeps its end
 */
public record JobLog(List<String> lines, int dropped, List<RunJob.Step> steps) {

    public JobLog {
        lines = List.copyOf(lines);
        steps = List.copyOf(steps);
    }
}
