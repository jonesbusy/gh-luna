package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The agents screen: every run gh-luna started in the session, in all repositories, the agents the user
 * resumed in its worktrees, and Copilot's work on GitHub. The cursor is a run's id, not a row
 * number, so it stays on its run while runs arrive, end, go, or are filtered and sorted. A confirmation names the runs
 * it acts on, whatever the cursor is on once confirmed.
 *
 * <p>The keyword typed after {@code /} is a {@link FilterQuery}: plain words must each appear in the first or the last
 * question, the number of the issue or the pull request, the repository, the agent or the state, and these qualifiers narrow on one field: {@code repo:}, {@code agent:} and
 * {@code is:} ({@code working}, {@code needs-you}, {@code done}, {@code failed}, {@code stopped}, {@code running},
 * {@code ended}, {@code question}, {@code write}, {@code local}, {@code cloud}, {@code review}). A leading {@code -} excludes.
 *
 * @param cursor the run under the cursor; the first row when that run is not listed
 * @param marked ids of runs selected for cleanup
 * @param filter the keyword typed after {@code /}; its stale flag and order are not used here
 * @param sort the order of the rows
 * @param proposed the stop or removal waiting for Enter
 * @param note what the last key reported, or why it was refused
 * @param back the screen Esc goes back to
 * @param unavailable why no agent can start in this session, once looked for: outside Herdr and Herdr App, or with no
 *     agent installed
 * @param checkId the latest look for the backend and the agents: an answer with another id is dropped
 */
public record AgentList(
        Optional<Long> cursor,
        Set<Long> marked,
        ListFilter filter,
        AgentSort sort,
        Optional<Proposal> proposed,
        Optional<Note> note,
        Back back,
        Optional<String> unavailable,
        long checkId) {

    /** The qualifiers the keyword knows, suggested while it is typed. */
    public static final List<String> QUALIFIERS = List.of(
            "repo:",
            "agent:",
            "is:working",
            "is:needs-you",
            "is:done",
            "is:failed",
            "is:stopped",
            "is:running",
            "is:ended",
            "is:question",
            "is:write",
            "is:local",
            "is:cloud",
            "is:review");

    /** What a confirmation does to a run. */
    public enum Change {
        /** Stops a run that is still going: what came so far stays. */
        STOP,
        /** Takes a run that ended off the list, with its answer. */
        REMOVE
    }

    /**
     * A stop names a run. A removal keeps snapshots of the runs the user is about to confirm, and what becomes of the
     * worktrees of the Write tasks among them.
     *
     * @param hidden Copilot's sessions on GitHub that leave the list with them, its tasks deleted there, or the task to stop
     */
    public record Proposal(
            Change change, long runId, List<AgentQuestion> removals, WorktreeChoice worktree, List<CloudRow> hidden) {
        Proposal(Change change, long runId) {
            this(change, runId, List.of());
        }

        Proposal(Change change, long runId, List<AgentQuestion> removals) {
            this(change, runId, removals, List.of());
        }

        Proposal(Change change, long runId, List<AgentQuestion> removals, List<CloudRow> hidden) {
            this(change, runId, removals, WorktreeChoice.KEEP, hidden);
        }

        Proposal toggled() {
            return new Proposal(change, runId, removals, worktree.toggled(), hidden);
        }

        Proposal(Change change, long runId, List<AgentQuestion> removals, WorktreeChoice worktree) {
            this(change, runId, removals, worktree, List.of());
        }

        public Proposal {
            removals = List.copyOf(removals);
            hidden = List.copyOf(hidden);
        }
    }

    /**
     * Where Esc goes: the screen the agents screen was opened from. A repository screen comes back only when that
     * repository is still the one open: going to a run's repository replaces it, and Esc then goes to {@code home}.
     */
    public record Back(Screen screen, Screen home, Optional<RepoRef> repo) {

        public Back {
            Objects.requireNonNull(screen, "screen");
            Objects.requireNonNull(home, "home");
        }

        /** The home Esc ends on: never the agents screen itself. */
        Screen landing() {
            return home == Screen.AGENTS ? Screen.DASHBOARD : home;
        }

        /** The screen Esc goes to, with {@code open} the repository open now. */
        Screen target(Optional<RepoRef> open) {
            // The feed of a repository is over it as well
            boolean overRepository = screen == Screen.REPOSITORY || screen == Screen.FEED && landing() != Screen.FEED;
            boolean sameRepository = open.isPresent() && repo.equals(open);
            return screen == Screen.AGENTS || overRepository && !sameRepository ? landing() : screen;
        }
    }

    public static final AgentList INITIAL = new AgentList(
            Optional.empty(),
            Set.of(),
            ListFilter.initial(),
            AgentSort.NEEDS_YOU,
            Optional.empty(),
            Optional.empty(),
            new Back(Screen.DASHBOARD, Screen.DASHBOARD, Optional.empty()),
            Optional.empty(),
            0);

    public AgentList {
        marked = Set.copyOf(marked);
        filter = filter == null ? ListFilter.initial() : filter;
        sort = sort == null ? AgentSort.NEEDS_YOU : sort;
    }

    /** The runs the keyword keeps, in the chosen order. */
    public List<AgentRow> rows(List<AgentRow> runs) {
        FilterQuery query = FilterQuery.parse(filter.keyword());
        return sort.sorted(runs.stream()
                .filter(run -> query.matches(run, AgentList::matchesText, AgentList::matchesQualifier))
                .toList());
    }

    /** The run under the cursor among {@code rows}: the one of its id, else the first. */
    public Optional<AgentRow> selected(List<AgentRow> rows) {
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        return cursor.flatMap(id -> rows.stream().filter(run -> run.id() == id).findFirst())
                .or(() -> Optional.of(rows.getFirst()));
    }

    /** The row of the cursor in {@code rows}, zero when its run is not listed. */
    public int index(List<AgentRow> rows) {
        return selected(rows).map(rows::indexOf).orElse(0);
    }

    public boolean typing() {
        return filter.typing();
    }

    /** Whether Esc has something to drop before it leaves: a confirmation, a note, then the keyword. */
    public boolean escapable() {
        return proposed.isPresent() || !marked.isEmpty() || note.isPresent() || filter.active();
    }

    /** The cursor {@code delta} rows away among {@code rows}, kept inside the list. */
    AgentList moved(List<AgentRow> rows, int delta) {
        if (rows.isEmpty()) {
            return this;
        }
        int at = Clamp.index(index(rows) + delta, rows.size());
        return withCursor(Optional.of(rows.get(at).id()));
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        Optional<Long> cursor = AgentList.this.cursor;
        Set<Long> marked = AgentList.this.marked;
        ListFilter filter = AgentList.this.filter;
        AgentSort sort = AgentList.this.sort;
        Optional<Proposal> proposed = AgentList.this.proposed;
        Optional<Note> note = AgentList.this.note;
        Back back = AgentList.this.back;
        Optional<String> unavailable = AgentList.this.unavailable;
        long checkId = AgentList.this.checkId;

        AgentList made() {
            return new AgentList(cursor, marked, filter, sort, proposed, note, back, unavailable, checkId);
        }
    }

    private AgentList copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    AgentList withCursor(Optional<Long> value) {
        return copy(next -> next.cursor = value);
    }

    AgentList withMarked(Set<Long> ids) {
        return copy(next -> next.marked = ids);
    }

    AgentList withFilter(ListFilter value) {
        return copy(next -> {
            next.marked = filter.keyword().equals(value.keyword()) ? marked : Set.of();
            next.filter = value;
        });
    }

    AgentList withSort(AgentSort value) {
        return copy(next -> next.sort = value);
    }

    AgentList withProposed(Optional<Proposal> value) {
        return copy(next -> next.proposed = value);
    }

    AgentList withNote(Optional<Note> value) {
        return copy(next -> next.note = value);
    }

    AgentList withBack(Back value) {
        return copy(next -> next.back = value);
    }

    AgentList checking(long id) {
        return copy(next -> next.checkId = id);
    }

    AgentList withUnavailable(Optional<String> value) {
        return copy(next -> next.unavailable = value);
    }

    private static boolean matchesText(AgentRow run, FilterQuery.Term term) {
        String needle = term.text();
        return contains(run.title(), needle)
                || run instanceof AgentQuestion asked
                        && (contains(asked.first(), needle) || contains(asked.question(), needle))
                || run.about()
                        .filter(item -> contains("#" + item.number(), needle))
                        .isPresent()
                || contains(run.subject(), needle)
                || contains(agent(run), needle)
                || run instanceof ResumedRow row && contains(row.place(), needle)
                || contains(run.stateWord(), needle);
    }

    /** The names an agent goes by, one per line. */
    private static String agent(AgentRow run) {
        return switch (run) {
            case AgentQuestion asked ->
                asked.kind().title() + "\n" + asked.kind().name().toLowerCase(Locale.ROOT);
            case ResumedRow row ->
                row.agentName() + "\n" + row.agent().pane().kind().name().toLowerCase(Locale.ROOT);
            case CloudRow row -> row.place();
        };
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(AgentRow run, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "repo" -> Optional.of(contains(run.subject(), value));
            case "agent" -> Optional.of(contains(agent(run), value));
            case "is" ->
                switch (value) {
                    case "working" ->
                        Optional.of(run.status() == AgentQuestion.Status.WORKING
                                || run.status() == AgentQuestion.Status.STARTING);
                    case "needs-you" -> Optional.of(run.needsYou());
                    case "done" -> Optional.of(run.status() == AgentQuestion.Status.DONE);
                    case "failed" -> Optional.of(run.status() == AgentQuestion.Status.FAILED);
                    case "stopped" -> Optional.of(run.status() == AgentQuestion.Status.STOPPED);
                    case "running" -> Optional.of(run.running());
                    case "ended" -> Optional.of(!run.running());
                    case "question" ->
                        Optional.of(run instanceof AgentQuestion asked
                                && asked.task().isEmpty());
                    case "write" ->
                        Optional.of(run instanceof ResumedRow
                                || run instanceof AgentQuestion asked
                                        && asked.task().isPresent());
                    case "local" -> Optional.of(!(run instanceof CloudRow));
                    case "cloud" -> Optional.of(run instanceof CloudRow);
                    case "review" -> Optional.of(run instanceof CloudRow row && row.review());
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }
}
