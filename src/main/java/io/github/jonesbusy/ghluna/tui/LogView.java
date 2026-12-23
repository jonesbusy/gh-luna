package io.github.jonesbusy.ghluna.tui;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The log of one GitHub Actions job, over the run popup or the checks popup that opened it. Read-only.
 *
 * @param requestId id of the read: an answer with another id is dropped
 * @param title the job's name
 * @param url where GitHub shows the job
 * @param step the step to open the log at, by its place in the job, when one was chosen
 * @param steps the names of the job's steps, once the log is read
 * @param lines empty while GitHub is asked
 * @param dropped the lines GitHub sent before the ones kept, for a very long log
 * @param scroll the first row shown
 */
public record LogView(
        long requestId,
        String title,
        String url,
        OptionalInt step,
        List<String> steps,
        Optional<List<LogText.Line>> lines,
        int dropped,
        Optional<String> failure,
        int scroll) {

    public LogView {
        steps = List.copyOf(steps);
        lines = lines.map(List::copyOf);
    }

    static LogView loading(long requestId, String title, String url, OptionalInt step) {
        return new LogView(requestId, title, url, step, List.of(), Optional.empty(), 0, Optional.empty(), 0);
    }

    /** The log, shown from the first error of the job, or of the chosen step: where a failure is read from. */
    LogView withLines(List<LogText.Line> value, List<String> stepNames, int droppedLines, int width, int visible) {
        LogText.Layout layout = LogText.layout(value, width);
        int start = layout.errors().isEmpty() ? 0 : Math.max(0, layout.errors().getFirst() - 2);
        if (step.isPresent() && step.getAsInt() < layout.stepStarts().size()) {
            int top = layout.stepStarts().get(step.getAsInt());
            start = Math.max(top, layout.errorIn(step.getAsInt()).orElse(top) - 2);
        }
        int last = layout.rows().size() - visible;
        return new LogView(
                requestId,
                title,
                url,
                step,
                stepNames,
                Optional.of(value),
                droppedLines,
                Optional.empty(),
                Math.min(start, Math.max(0, last)));
    }

    LogView withFailure(String message) {
        return new LogView(requestId, title, url, step, steps, lines, dropped, Optional.of(message), scroll);
    }

    LogView scrolledTo(int row, int last) {
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                Math.min(Math.max(row, 0), Math.max(0, last)));
    }

    LogText.Layout layout(int width) {
        return LogText.layout(lines.orElse(List.of()), width);
    }
}
