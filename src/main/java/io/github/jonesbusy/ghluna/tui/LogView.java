package io.github.jonesbusy.ghluna.tui;

import java.util.List;
import java.util.Optional;

/**
 * The log of one GitHub Actions job, over the run popup or the checks popup that opened it. Read-only.
 *
 * @param requestId id of the read: an answer with another id is dropped
 * @param title the job's name
 * @param url where GitHub shows the job
 * @param lines empty while GitHub is asked
 * @param dropped the lines GitHub sent before the ones kept, for a very long log
 * @param scroll the first row shown
 */
public record LogView(
        long requestId,
        String title,
        String url,
        Optional<List<LogText.Line>> lines,
        int dropped,
        Optional<String> failure,
        int scroll) {

    public LogView {
        lines = lines.map(List::copyOf);
    }

    static LogView loading(long requestId, String title, String url) {
        return new LogView(requestId, title, url, Optional.empty(), 0, Optional.empty(), 0);
    }

    /** The log, shown from its first error when it has one: where a failed job is read from. */
    LogView withLines(List<LogText.Line> value, int droppedLines, int width, int visible) {
        LogText.Layout layout = LogText.layout(value, width);
        List<Integer> errors = layout.errors();
        int start = errors.isEmpty() ? 0 : Math.max(0, errors.getFirst() - 2);
        int last = layout.rows().size() - visible;
        return new LogView(
                requestId,
                title,
                url,
                Optional.of(value),
                droppedLines,
                Optional.empty(),
                Math.min(start, Math.max(0, last)));
    }

    LogView withFailure(String message) {
        return new LogView(requestId, title, url, lines, dropped, Optional.of(message), scroll);
    }

    LogView scrolledTo(int row, int last) {
        return new LogView(
                requestId, title, url, lines, dropped, failure, Math.min(Math.max(row, 0), Math.max(0, last)));
    }

    LogText.Layout layout(int width) {
        return LogText.layout(lines.orElse(List.of()), width);
    }
}
