package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The coding agents gh-luna asked during the session, kept whatever the screen: the runs, the popup over the screen,
 * the agents screen, and the agent chosen last.
 *
 * @param runs oldest first, each matched by its id; a run stays, its answer with it, until removed on the agents screen
 * @param chosen the agent picked in the popup, used again for the rest of the session while it is installed
 * @param list the agents screen, kept between two visits
 * @param pull the changed files of the pull request the popup was opened on, dropped when it closes
 * @param item the pull request or the issue of the row the popup was opened on, read for the question; empty when it was
 *     opened on the item's own screen. Dropped with the popup
 */
public record AgentState(
        List<AgentQuestion> runs,
        Optional<AgentPopup> popup,
        Optional<AgentKind> chosen,
        AgentList list,
        Optional<PullBrief.Files> pull,
        Optional<DetailScreen> item) {

    /** How many runs may go at once. Past it gh-luna says so, and queues nothing. */
    static final int MAX_RUNNING = 4;

    /**
     * How many runs the session keeps, the ended ones with their whole answer. Past it a new question is refused until
     * one is removed: an answer is never dropped without the user asking.
     */
    static final int MAX_KEPT = 20;

    public static final AgentState NONE = new AgentState(
            List.of(), Optional.empty(), Optional.empty(), AgentList.INITIAL, Optional.empty(), Optional.empty());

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
            return Optional.of(AgentModel.LIST_FULL);
        }
        return Optional.empty();
    }

    /** Why no question can start now, a follow-up included, which takes no new place in the list. */
    Optional<String> busy() {
        return running() >= MAX_RUNNING ? Optional.of(AgentModel.TOO_MANY) : Optional.empty();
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

    /**
     * The runs that work on an issue or a pull request, or did, newest first: those asked about it, then the task whose
     * branch it is, then those about an item it closes or is closed by.
     *
     * @param branch the head branch of a pull request
     * @param linked what GitHub links to the item
     */
    List<AgentQuestion> sessions(ItemRef item, Optional<String> branch, List<Linked> linked) {
        Map<Long, AgentQuestion> found = new LinkedHashMap<>();
        on(item).forEach(run -> found.put(run.id(), run));
        branch.ifPresent(name -> matching(run ->
                        run.task().filter(task -> task.branch().equals(name)).isPresent() && sameRepo(run, item))
                .forEach(run -> found.putIfAbsent(run.id(), run)));
        linked.stream()
                .filter(each ->
                        each.relation() == Linked.Relation.CLOSES || each.relation() == Linked.Relation.CLOSED_BY)
                .flatMap(each -> on(new ItemRef(each.repo(), each.number())).stream())
                .forEach(run -> found.putIfAbsent(run.id(), run));
        return List.copyOf(found.values());
    }

    /** {@link #sessions(ItemRef, Optional, List)} of the pull request or the issue on screen. */
    List<AgentQuestion> sessions(RepoRef repo, DetailScreen detail) {
        return sessions(
                new ItemRef(repo, detail.number()),
                detail instanceof PullScreen pull ? pull.head().map(PullRequest::head) : Optional.empty(),
                detail.linked().orElse(List.of()));
    }

    /** The Write tasks whose answers name {@code item}, such as the pull request one opened. It reads whole answers. */
    List<AgentQuestion> naming(ItemRef item) {
        String number = String.valueOf(item.number());
        return matching(run -> run.task().isPresent()
                        && run.answers()
                                .filter(text -> text.contains(number))
                                .flatMap(text ->
                                        CommentText.mentions(
                                                text,
                                                CommentText.Links.ofAgent(
                                                        run.repo().fullName()))
                                                .stream())
                                .anyMatch(named -> named.number() == item.number()
                                        && named.repo()
                                                .equalsIgnoreCase(item.repo().fullName())))
                .toList();
    }

    /** The run that works on {@code item} now, one that needs the user first. */
    Optional<AgentQuestion> working(ItemRef item, Optional<String> branch) {
        return sessions(item, branch, List.of()).stream()
                .filter(AgentQuestion::running)
                .max(Comparator.comparing(AgentQuestion::needsYou));
    }

    private List<AgentQuestion> on(ItemRef item) {
        return matching(run -> run.item()
                        .filter(about -> about.number() == item.number() && sameRepo(run, item))
                        .isPresent())
                .toList();
    }

    private Stream<AgentQuestion> matching(Predicate<AgentQuestion> wanted) {
        return runs.reversed().stream().filter(run -> !run.closing()).filter(wanted);
    }

    private static boolean sameRepo(AgentQuestion run, ItemRef item) {
        return run.repo().fullName().equalsIgnoreCase(item.repo().fullName());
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
        return new AgentState(
                runs,
                value,
                chosen,
                list,
                value.isEmpty() ? Optional.empty() : pull,
                value.isEmpty() ? Optional.empty() : item);
    }

    AgentState withPull(PullBrief.Files value) {
        return new AgentState(runs, popup, chosen, list, Optional.of(value), item);
    }

    AgentState withItem(DetailScreen value) {
        return new AgentState(runs, popup, chosen, list, pull, Optional.of(value));
    }

    <T extends DetailScreen> Optional<T> item(Class<T> kind) {
        return item.filter(kind::isInstance).map(kind::cast);
    }

    AgentState withChosen(AgentKind value) {
        return new AgentState(runs, popup, Optional.of(value), list, pull, item);
    }

    AgentState withList(AgentList value) {
        return new AgentState(runs, popup, chosen, value, pull, item);
    }

    /** {@code run} replaces the run of the same id; a run removed meanwhile stays removed. */
    AgentState with(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.replaceAll(each -> each.id() == run.id() ? run : each);
        return new AgentState(kept, popup, chosen, list, pull, item);
    }

    /** A new run, beside the others: the runs that ended stay, with their answers. */
    AgentState started(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.add(run);
        return new AgentState(kept, popup, chosen, list, pull, item);
    }

    /** The run of {@code id} off the list, with its answer. */
    AgentState without(long id) {
        return new AgentState(runs.stream().filter(run -> run.id() != id).toList(), popup, chosen, list, pull, item);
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
                pull,
                item);
    }
}
