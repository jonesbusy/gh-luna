package io.github.jonesbusy.ghluna.github;

import java.util.List;

/**
 * The log of one job, as GitHub keeps it: the raw lines, with their timestamps.
 *
 * @param dropped the lines left out at the start of a very long log, which keeps its end
 */
public record JobLog(List<String> lines, int dropped) {

    public JobLog {
        lines = List.copyOf(lines);
    }
}
