package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The coding agents gh-luna asked during the session, kept whatever the screen: the runs, the popup over the screen,
 * the agents screen, and the agent chosen last.
 *
 * @param runs oldest first, each matched by its id; a run stays, its answer with it, until removed on the agents screen
 * @param chosen the agent picked in the popup, used again for the rest of the session while it is installed
 * @param list the agents screen, kept between two visits
 * @param pull the changed files of the pull request the popup was opened on, dropped when it closes
 */
public record AgentState(
        List<AgentQuestion> runs,
        Optional<AgentPopup> popup,
        Optional<AgentKind> chosen,
        AgentList list,
        Optional<PullBrief.Files> pull) {

    /** How many runs may go at once. Past it gh-luna says so, and queues nothing. */
    static final int MAX_RUNNING = 4;

    /**
     * How many runs the session keeps, the ended ones with their whole answer. Past it a new question is refused until
     * one is removed: an answer is never dropped without the user asking.
     */
    static final int MAX_KEPT = 20;

    public static final AgentState NONE =
            new AgentState(List.of(), Optional.empty(), Optional.empty(), AgentList.INITIAL, Optional.empty());

    public AgentState {
        runs = List.copyOf(runs);
        list = list == null ? AgentList.INITIAL : list;
    }

    public Optional<AgentQuestion> run(long id) {
        return runs.stream().filter(run -> run.id() == id).findFirst();
    }

    /** The run whose last question is {@code turn}: one that a follow-up replaced is found no more. */
    Optional<AgentQuestion> asking(long turn) {
        return runs.stream().filter(run -> run.turn() == turn).findFirst();
    }

    /** The last run asked. */
    public Optional<AgentQuestion> latest() {
        return runs.isEmpty() ? Optional.empty() : Optional.of(runs.getLast());
    }

    /** How many runs go: they count against {@link #MAX_RUNNING}. */
    public long running() {
        return runs.stream().filter(AgentQuestion::running).count();
    }

    public long needingYou() {
        return runs.stream().filter(AgentQuestion::needsYou).count();
    }

    /** Why a new run cannot start now: too many go, or the list is full. Empty when one can. */
    public Optional<String> full() {
        Optional<String> busy = busy();
        if (busy.isPresent()) {
            return busy;
        }
        if (runs.size() >= MAX_KEPT) {
            return Optional.of(AppModel.LIST_FULL);
        }
        return Optional.empty();
    }

    /** Why no question can start now, a follow-up included, which takes no new place in the list. */
    Optional<String> busy() {
        return running() >= MAX_RUNNING ? Optional.of(AppModel.TOO_MANY) : Optional.empty();
    }

    /**
     * The run the row above the status bar announces while no popup is open: the newest that ended unseen. A run that
     * still goes is counted in the status bar instead.
     */
    public Optional<AgentQuestion> reported() {
        if (popup.isPresent()) {
            return Optional.empty();
        }
        return runs.stream()
                .filter(run -> !run.running() && !run.seen())
                .max(Comparator.comparingLong(AgentQuestion::id));
    }

    /** How many runs ended unseen: the announced one and the others. */
    public long unseen() {
        return runs.stream().filter(run -> !run.running() && !run.seen()).count();
    }

    /** The runs on the agents screen, filtered and sorted. */
    public List<AgentQuestion> rows() {
        return list.rows(runs);
    }

    /** The run under the agents screen's cursor. */
    public Optional<AgentQuestion> selected() {
        return list.selected(rows());
    }

    /** Whether the keys type the question. */
    public boolean writing() {
        return popup.orElse(null) instanceof AgentPopup.Asking;
    }

    AgentState withPopup(Optional<AgentPopup> value) {
        return new AgentState(runs, value, chosen, list, value.isEmpty() ? Optional.empty() : pull);
    }

    AgentState withPull(PullBrief.Files value) {
        return new AgentState(runs, popup, chosen, list, Optional.of(value));
    }

    AgentState withChosen(AgentKind value) {
        return new AgentState(runs, popup, Optional.of(value), list, pull);
    }

    AgentState withList(AgentList value) {
        return new AgentState(runs, popup, chosen, value, pull);
    }

    /** {@code run} replaces the run of the same id; a run removed meanwhile stays removed. */
    AgentState with(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.replaceAll(each -> each.id() == run.id() ? run : each);
        return new AgentState(kept, popup, chosen, list, pull);
    }

    /** A new run, beside the others: the runs that ended stay, with their answers. */
    AgentState started(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.add(run);
        return new AgentState(kept, popup, chosen, list, pull);
    }

    /** The run of {@code id} off the list, with its answer. */
    AgentState without(long id) {
        return new AgentState(runs.stream().filter(run -> run.id() != id).toList(), popup, chosen, list, pull);
    }

    /** Every run that ended counts as seen: the agents screen shows how each one ended. */
    AgentState allSeen() {
        return new AgentState(
                runs.stream()
                        .map(run -> run.running() || run.seen() ? run : run.withSeen())
                        .toList(),
                popup,
                chosen,
                list,
                pull);
    }
}
