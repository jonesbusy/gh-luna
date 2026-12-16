package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import java.util.List;
import java.util.Optional;

/**
 * The actions tab: the latest workflow runs of the repository, of every workflow or of the one chosen with {@code w}.
 * The runs are read the first time the tab is shown, not with the repository, so a repository whose actions are never
 * looked at costs no request.
 *
 * @param requestId id of the latest read of the runs: an answer with another id is dropped
 * @param runs the runs, newest first; empty until GitHub answered once
 * @param failure why GitHub could not list them
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the runs read before stay on screen meanwhile
 * @param workflow the workflow the runs are narrowed to, or every workflow
 */
public record ActionsTab(
        long requestId,
        Optional<List<WorkflowRun>> runs,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        int cursor,
        Optional<Workflow> workflow) {

    public ActionsTab {
        runs = runs.map(List::copyOf);
    }

    public static ActionsTab initial() {
        return new ActionsTab(0, Optional.empty(), Optional.empty(), false, false, 0, Optional.empty());
    }

    /** Whether the runs were asked for at least once: the tab reads them when first shown. */
    public boolean asked() {
        return loading || runs.isPresent() || failure.isPresent() || signIn;
    }

    public List<WorkflowRun> rows() {
        return runs.orElse(List.of());
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<WorkflowRun> selected() {
        List<WorkflowRun> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    ActionsTab moved(int delta) {
        return new ActionsTab(requestId, runs, failure, signIn, loading, clampedCursor() + delta, workflow);
    }

    ActionsTab requesting(long id) {
        return new ActionsTab(id, runs, Optional.empty(), false, true, cursor, workflow);
    }

    /** A new choice of workflow starts at the top, and the runs of the last one go: they are not its runs. */
    ActionsTab narrowedTo(Optional<Workflow> value, long id) {
        return new ActionsTab(id, Optional.empty(), Optional.empty(), false, true, 0, value);
    }

    /** New runs keep the cursor on the run it was on, when it is still listed. */
    ActionsTab withRuns(List<WorkflowRun> value) {
        int index = selected().map(run -> indexOf(value, run.id())).orElse(-1);
        return new ActionsTab(
                requestId, Optional.of(value), Optional.empty(), false, false, index < 0 ? cursor : index, workflow);
    }

    ActionsTab withFailure(String message) {
        return new ActionsTab(requestId, runs, Optional.of(message), false, false, cursor, workflow);
    }

    ActionsTab needingSignIn() {
        return new ActionsTab(requestId, runs, Optional.empty(), true, false, cursor, workflow);
    }

    private static int indexOf(List<WorkflowRun> runs, long id) {
        for (int index = 0; index < runs.size(); index++) {
            if (runs.get(index).id() == id) {
                return index;
            }
        }
        return -1;
    }
}
