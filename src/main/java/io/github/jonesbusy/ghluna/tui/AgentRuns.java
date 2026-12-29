package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The runs one list of agents shows, with its own cursor, filter, order and marks: every repository's on the agents
 * screen, or those of {@code repo} alone on its agents tab. The repository is no part of the keyword, so clearing the
 * filter never shows another one's runs.
 *
 * @param repo the repository of the tab, or empty for the agents screen
 */
public record AgentRuns(AgentState agents, Optional<RepoRef> repo) {

    /** The cursor, the filter, the order and the marks. Why no agent can start is the same for every list. */
    public AgentList list() {
        return repo.map(wanted -> agents.repoLists()
                        .getOrDefault(wanted, AgentList.INITIAL)
                        .withUnavailable(agents.list().unavailable()))
                .orElse(agents.list());
    }

    public boolean covers(AgentRow run) {
        return repo.isEmpty() || run.in(repo.get());
    }

    /** The runs of this machine, before the filter. */
    public List<AgentQuestion> runs() {
        return agents.runs().stream().filter(this::covers).toList();
    }

    /** Copilot's work on GitHub, before the filter. */
    public List<CloudRow> cloud() {
        return agents.cloud().rows().stream().filter(this::covers).toList();
    }

    /** The agents the user resumed in a worktree of gh-luna, before the filter. */
    public List<ResumedRow> resumed() {
        return agents.resumed().stream().filter(this::covers).toList();
    }

    public List<AgentRow> allRows() {
        return Stream.<List<? extends AgentRow>>of(runs(), resumed(), cloud())
                .<AgentRow>flatMap(List::stream)
                .toList();
    }

    /** Filtered and sorted. */
    public List<AgentRow> rows() {
        return list().rows(allRows());
    }

    public Optional<AgentRow> selectedRow() {
        return list().selected(rows());
    }

    /** The run under the cursor; empty on a row gh-luna did not start. */
    public Optional<AgentQuestion> selected() {
        return selectedRow().filter(AgentQuestion.class::isInstance).map(AgentQuestion.class::cast);
    }

    /** How many agents of this machine go, those that wait for the user included, whatever the filter. */
    public long running() {
        return here().filter(AgentRow::running).count();
    }

    public long needingYou() {
        return here().filter(AgentRow::needsYou).count();
    }

    private Stream<AgentRow> here() {
        return Stream.concat(runs().stream(), resumed().stream());
    }

    /** The newest run that ended unseen. */
    Optional<AgentQuestion> reported() {
        return runs().stream()
                .filter(run -> !run.running() && !run.seen())
                .max(Comparator.comparingLong(AgentQuestion::id));
    }
}
