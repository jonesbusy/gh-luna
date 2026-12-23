package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.RunJob;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Where each step of a job starts in its log. GitHub's log does not name the steps, so a step is found by its start
 * time, which GitHub rounds down to the second, and within that time by the line the runner writes when a step begins.
 * A step that writes no such line, in the same second as the one before, can start a few lines late.
 */
final class LogSteps {

    /** The first line of a step: a command or an action, an action that runs a container, an action's clean-up. */
    private static final Pattern BEGINS =
            Pattern.compile("##\\[group]Run .*|##\\[command]/usr/bin/docker run .*|Post job cleanup\\.");

    private static final String LAST_STEP_BEGINS = "Cleaning up orphan processes";

    /** {@code 2026-12-23T11:40:16}: times to the second, which compare as text. */
    private static final Pattern SECOND = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");

    private static final int SECOND_LENGTH = 19;
    private static final String NEVER = "9999";

    private final String[] seconds;
    private final String[] texts;

    private LogSteps(List<String> raw) {
        seconds = new String[raw.size()];
        texts = new String[raw.size()];
        String before = "";
        for (int index = 0; index < seconds.length; index++) {
            String line = raw.get(index).replace("\uFEFF", "");
            if (SECOND.matcher(line).find()) {
                before = line.substring(0, SECOND_LENGTH);
                line = line.substring(line.indexOf(' ') + 1);
            }
            seconds[index] = before;
            texts[index] = line;
        }
    }

    /**
     * The line of {@code raw} each step starts at, in the order of {@code steps}. A step with no line of its own, such
     * as a skipped one, starts where the next one does.
     *
     * @param truncated whether the start of the log was left out
     */
    static int[] starts(List<String> raw, List<RunJob.Step> steps, boolean truncated) {
        return new LogSteps(raw).starts(steps, truncated);
    }

    private int[] starts(List<RunJob.Step> steps, boolean truncated) {
        int[] starts = new int[steps.size()];
        Arrays.fill(starts, -1);
        int from = 0;
        for (int index = 0; index < starts.length; index++) {
            RunJob.Step step = steps.get(index);
            if (step.skipped() || Instant.EPOCH.equals(step.startedAt())) {
                continue;
            }
            int found = index == 0 && !truncated ? 0 : find(step, from, truncated, index == starts.length - 1);
            if (found >= 0) {
                starts[index] = found;
                from = found + 1;
            }
        }
        int next = texts.length;
        for (int index = starts.length - 1; index >= 0; index--) {
            if (starts[index] < 0) {
                starts[index] = next;
            }
            next = starts[index];
        }
        return starts;
    }

    private int find(RunJob.Step step, int from, boolean truncated, boolean last) {
        String start = second(step.startedAt());
        String end = Instant.EPOCH.equals(step.completedAt()) ? NEVER : second(step.completedAt());
        if (truncated && from == 0 && texts.length > 0 && start.compareTo(seconds[0]) < 0) {
            // Its first lines are gone: what is left of the log starts in it, or after it
            return end.compareTo(seconds[0]) >= 0 ? 0 : -1;
        }
        int begins = -1;
        int later = -1;
        for (int index = from; index < texts.length && seconds[index].compareTo(end) <= 0; index++) {
            if (seconds[index].compareTo(start) < 0) {
                continue;
            }
            if (begins >= 0 && !seconds[index].equals(seconds[begins])) {
                break;
            }
            // The step before can write a nested "Run" in the same second: the one with the step's name is the step
            if (texts[index].equals("##[group]" + step.name())) {
                return index;
            }
            if (begins < 0
                    && (BEGINS.matcher(texts[index]).matches() || last && texts[index].equals(LAST_STEP_BEGINS))) {
                begins = index;
            }
            if (later < 0 && seconds[index].compareTo(start) > 0 && seconds[index].compareTo(end) < 0) {
                later = index;
            }
        }
        return begins >= 0 ? begins : later;
    }

    private static String second(Instant time) {
        return time.toString().substring(0, SECOND_LENGTH);
    }
}
