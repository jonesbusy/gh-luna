package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import java.util.List;
import java.util.Optional;

/**
 * The actions tab: the latest workflow runs of the repository, of every workflow or of the one chosen with {@code w}.
 * The runs are read the first time the tab is shown, not with the repository, so a repository whose actions are never
 * looked at costs no request.
 *
 * <p>The keyword typed after {@code /} is a {@link FilterQuery}: plain words must each appear in the title, workflow,
 * branch, event, actor, run number or state, and these qualifiers narrow on one field: {@code workflow:}, {@code
 * branch:}, {@code event:}, {@code actor:} and {@code is:} ({@code failing}, {@code pending}, {@code passing}, {@code
 * neutral}). A leading {@code -} excludes.
 *
 * @param requestId id of the latest read of the runs: an answer with another id is dropped
 * @param runs the runs, newest first; empty until GitHub answered once
 * @param failure why GitHub could not list them
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the runs read before stay on screen meanwhile
 * @param cursor the row under the cursor, among the rows the filter keeps
 * @param workflow the workflow the runs are narrowed to, or every workflow
 * @param filter the keyword typed after {@code /}; its stale flag and order are not used here
 * @param sort the order of the rows
 * @param notice what the last workflow started with {@code t}, or the last job re-run, reported
 */
public record ActionsTab(
        long requestId,
        Optional<List<WorkflowRun>> runs,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        int cursor,
        Optional<Workflow> workflow,
        ListFilter filter,
        RunSort sort,
        Optional<String> notice) {

    /** The qualifiers the keyword knows, suggested while it is typed. */
    public static final List<String> QUALIFIERS =
            List.of("workflow:", "branch:", "event:", "actor:", "is:failing", "is:pending", "is:passing", "is:neutral");

    public ActionsTab {
        runs = runs.map(List::copyOf);
        filter = filter == null ? ListFilter.initial() : filter;
        sort = sort == null ? RunSort.NEWEST : sort;
    }

    public static ActionsTab initial() {
        return new ActionsTab(
                0,
                Optional.empty(),
                Optional.empty(),
                false,
                false,
                0,
                Optional.empty(),
                ListFilter.initial(),
                RunSort.NEWEST,
                Optional.empty());
    }

    /** Whether the runs were asked for at least once: the tab reads them when first shown. */
    public boolean asked() {
        return loading || runs.isPresent() || failure.isPresent() || signIn;
    }

    /** Every run GitHub listed, before the keyword. */
    public List<WorkflowRun> allRows() {
        return runs.orElse(List.of());
    }

    /** The runs the keyword keeps, in the chosen order. */
    public List<WorkflowRun> rows() {
        FilterQuery query = FilterQuery.parse(filter.keyword());
        return sort.sorted(allRows().stream()
                .filter(run -> query.matches(run, ActionsTab::matchesText, ActionsTab::matchesQualifier))
                .toList());
    }

    public int clampedCursor() {
        return Clamp.index(cursor, rows().size());
    }

    public Optional<WorkflowRun> selected() {
        List<WorkflowRun> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    ActionsTab moved(int delta) {
        return withCursor(clampedCursor() + delta);
    }

    private ActionsTab withCursor(int value) {
        return new ActionsTab(requestId, runs, failure, signIn, loading, value, workflow, filter, sort, notice);
    }

    ActionsTab requesting(long id) {
        return new ActionsTab(id, runs, Optional.empty(), false, true, cursor, workflow, filter, sort, notice);
    }

    /** A new choice of workflow starts at the top, and the runs of the last one go: they are not its runs. */
    ActionsTab narrowedTo(Optional<Workflow> value, long id) {
        return new ActionsTab(id, Optional.empty(), Optional.empty(), false, true, 0, value, filter, sort, notice);
    }

    /** New runs keep the cursor on the run it was on, when it is still listed. */
    ActionsTab withRuns(List<WorkflowRun> value) {
        Optional<WorkflowRun> before = selected();
        List<WorkflowRun> kept = value.stream().map(this::after).toList();
        ActionsTab next = new ActionsTab(
                requestId, Optional.of(kept), Optional.empty(), false, false, cursor, workflow, filter, sort, notice);
        int index = before.map(run -> indexOf(next.rows(), run.id())).orElse(-1);
        return index < 0 ? next : next.withCursor(index);
    }

    /** One run read again takes the place of the one listed, if it is. */
    ActionsTab withRun(WorkflowRun value) {
        return new ActionsTab(
                requestId,
                runs.map(list -> list.stream()
                        .map(run -> run.id() == value.id() ? value.after(run) : run)
                        .toList()),
                failure,
                signIn,
                loading,
                cursor,
                workflow,
                filter,
                sort,
                notice);
    }

    /** A run read again, still cancelling if it was and GitHub has not finished it yet. */
    private WorkflowRun after(WorkflowRun run) {
        return allRows().stream()
                .filter(listed -> listed.id() == run.id())
                .findFirst()
                .map(run::after)
                .orElse(run);
    }

    /** Whether a run listed is being cancelled: the runs are read again until GitHub has finished it. */
    boolean cancelling() {
        return allRows().stream().anyMatch(WorkflowRun::cancelling);
    }

    ActionsTab withFailure(String message) {
        return new ActionsTab(
                requestId, runs, Optional.of(message), false, false, cursor, workflow, filter, sort, notice);
    }

    ActionsTab needingSignIn() {
        return new ActionsTab(requestId, runs, Optional.empty(), true, false, cursor, workflow, filter, sort, notice);
    }

    /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
    ActionsTab withFilter(ListFilter value) {
        int next = value.keyword().equals(filter.keyword()) ? cursor : 0;
        return new ActionsTab(requestId, runs, failure, signIn, loading, next, workflow, value, sort, notice);
    }

    /** A new order keeps the cursor on the run it was on. */
    ActionsTab withSort(RunSort value) {
        Optional<WorkflowRun> before = selected();
        ActionsTab next =
                new ActionsTab(requestId, runs, failure, signIn, loading, cursor, workflow, filter, value, notice);
        int index = before.map(run -> indexOf(next.rows(), run.id())).orElse(-1);
        return index < 0 ? next : next.withCursor(index);
    }

    ActionsTab withNotice(Optional<String> value) {
        return new ActionsTab(requestId, runs, failure, signIn, loading, cursor, workflow, filter, sort, value);
    }

    private static int indexOf(List<WorkflowRun> runs, long id) {
        for (int index = 0; index < runs.size(); index++) {
            if (runs.get(index).id() == id) {
                return index;
            }
        }
        return -1;
    }

    private static boolean matchesText(WorkflowRun run, FilterQuery.Term term) {
        String needle = term.text();
        return contains(run.title(), needle)
                || contains(run.workflow(), needle)
                || contains(run.branch(), needle)
                || contains(run.event(), needle)
                || contains(run.actor(), needle)
                || contains(run.state(), needle)
                || contains("#" + run.number(), needle);
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(WorkflowRun run, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "workflow" -> Optional.of(contains(run.workflow(), value));
            case "branch" -> Optional.of(contains(run.branch(), value));
            case "event" -> Optional.of(contains(run.event(), value));
            case "actor", "author" -> Optional.of(contains(run.actor(), value));
            case "is" ->
                switch (value) {
                    case "failing", "failed", "failure" -> Optional.of(run.outcome() == Check.Outcome.FAILING);
                    case "pending", "running" -> Optional.of(run.outcome() == Check.Outcome.PENDING);
                    case "passing", "passed", "success" -> Optional.of(run.outcome() == Check.Outcome.PASSING);
                    case "neutral", "skipped" -> Optional.of(run.outcome() == Check.Outcome.NEUTRAL);
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }
}
