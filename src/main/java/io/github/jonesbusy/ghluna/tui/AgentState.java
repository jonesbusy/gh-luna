package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The coding agents gh-luna asked during the session, kept whatever the screen: the runs, the popup over the screen,
 * and the agent chosen last.
 *
 * @param runs newest last, each matched by its id
 * @param chosen the agent picked in the popup, used again for the rest of the session while it is installed
 */
public record AgentState(List<AgentQuestion> runs, Optional<AgentPopup> popup, Optional<AgentKind> chosen) {

    /** How many runs may answer at once. */
    static final int MAX_RUNNING = 1;

    public static final AgentState NONE = new AgentState(List.of(), Optional.empty(), Optional.empty());

    public AgentState {
        runs = List.copyOf(runs);
    }

    public Optional<AgentQuestion> run(long id) {
        return runs.stream().filter(run -> run.id() == id).findFirst();
    }

    /** The last run asked, which {@code :} opens again. */
    public Optional<AgentQuestion> latest() {
        return runs.isEmpty() ? Optional.empty() : Optional.of(runs.getLast());
    }

    public long running() {
        return runs.stream().filter(AgentQuestion::running).count();
    }

    /** The run the status line reports while the popup is closed: one that runs, or ended unseen. */
    public Optional<AgentQuestion> reported() {
        if (popup.isPresent()) {
            return Optional.empty();
        }
        return latest().filter(run -> run.running() || !run.seen());
    }

    /** Whether the keys type the question. */
    public boolean writing() {
        return popup.orElse(null) instanceof AgentPopup.Asking asking && asking.writing();
    }

    AgentState withPopup(Optional<AgentPopup> value) {
        return new AgentState(runs, value, chosen);
    }

    AgentState withChosen(AgentKind value) {
        return new AgentState(runs, popup, Optional.of(value));
    }

    /** {@code run} replaces the run of the same id. */
    AgentState with(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.replaceAll(each -> each.id() == run.id() ? run : each);
        return new AgentState(kept, popup, chosen);
    }

    /** A new run. One question at a time for now: the runs that ended go, with their answers. */
    AgentState started(AgentQuestion run) {
        List<AgentQuestion> kept =
                new ArrayList<>(runs.stream().filter(AgentQuestion::running).toList());
        kept.add(run);
        return new AgentState(kept, popup, chosen);
    }
}
