package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.RunJob;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * The log of one GitHub Actions job, over the run popup or the checks popup that opened it. Read-only. A job that still
 * runs has no log yet: the view shows its steps as they are, read again on a timer, and the log opens once it finishes.
 *
 * @param requestId id of the read: an answer with another id is dropped
 * @param title the job's name
 * @param url where GitHub shows the job
 * @param step the step to open the log at, by its place in the job, when one was chosen
 * @param steps the names of the job's steps, once the log is read
 * @param lines empty while GitHub is asked
 * @param dropped the lines GitHub sent before the ones kept, for a very long log
 * @param scroll the first row shown
 * @param live the job as it was read last, while it runs; empty before the first read and once its log is asked
 * @param tracking whether the steps follow the step that runs: on from the first read, off once the user scrolls, back
 *     on with End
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
        int scroll,
        Optional<RunJob> live,
        boolean tracking,
        Optional<TextSelection> selection,
        Optional<AppState.OpenRepo.Note> note) {

    public LogView {
        steps = List.copyOf(steps);
        lines = lines.map(List::copyOf);
    }

    static LogView loading(long requestId, String title, String url, OptionalInt step) {
        return new LogView(
                requestId,
                title,
                url,
                step,
                List.of(),
                Optional.empty(),
                0,
                Optional.empty(),
                0,
                Optional.empty(),
                false,
                Optional.empty(),
                Optional.empty());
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
                Math.min(start, Math.max(0, last)),
                Optional.empty(),
                false,
                Optional.empty(),
                Optional.empty());
    }

    LogView withFailure(String message) {
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                Optional.of(message),
                scroll,
                live,
                tracking,
                selection,
                note);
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
                Clamp.to(row, last),
                live,
                false,
                selection,
                Optional.empty());
    }

    LogView selecting(Optional<TextSelection> value, int row, int last) {
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                Clamp.to(row, last),
                live,
                false,
                value,
                Optional.empty());
    }

    LogView withNote(AppState.OpenRepo.Note value) {
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                scroll,
                live,
                tracking,
                selection,
                Optional.of(value));
    }

    /** The job as read while it runs: its steps are shown, and the cursor follows the step that runs when tracking. */
    LogView following(RunJob job, int visible) {
        boolean follow = tracking || live.isEmpty();
        LogView view = new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                scroll,
                Optional.of(job),
                follow,
                selection,
                note);
        return follow ? view.followed(visible) : view;
    }

    /** Back on the step that runs, as End asks. */
    LogView resumed(int visible) {
        return live.isEmpty()
                ? this
                : new LogView(
                                requestId, title, url, step, steps, lines, dropped, failure, scroll, live, true,
                                selection, note)
                        .followed(visible);
    }

    /** The job's log is asked: the steps are no longer shown as live. */
    LogView asking() {
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                0,
                Optional.empty(),
                false,
                Optional.empty(),
                note);
    }

    /** The first row of the steps that keeps the step that runs in view, one row above it. */
    private LogView followed(int visible) {
        if (live.isEmpty()) {
            return this;
        }
        List<RunJob.Step> all = live.get().steps();
        int last = Math.max(0, all.size() - visible);
        int row = 0;
        for (int index = 0; index < all.size(); index++) {
            if (all.get(index).outcome() == Check.Outcome.PENDING) {
                row = index;
                break;
            }
            row = index;
        }
        return new LogView(
                requestId,
                title,
                url,
                step,
                steps,
                lines,
                dropped,
                failure,
                Math.min(Math.max(row - 1, 0), last),
                live,
                tracking,
                selection,
                note);
    }

    LogText.Layout layout(int width) {
        return LogText.layout(lines.orElse(List.of()), width);
    }
}
