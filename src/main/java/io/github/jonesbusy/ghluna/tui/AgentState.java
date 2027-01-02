package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BinaryOperator;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The coding agents gh-luna asked during the session, kept whatever the screen: the runs, the popup over the screen,
 * the agents screen, and the agent chosen last.
 *
 * @param runs oldest first, each matched by its id; a run stays, its answer with it, until removed on the agents screen
 * @param chosen the agent picked in the popup, used again for the rest of the session while it is installed
 * @param list the agents screen, kept between two visits
 * @param repoLists the list of the agents tab of each repository, kept between two visits as well
 * @param pull the changed files of the pull request the popup was opened on, dropped when it closes
 * @param item the pull request or the issue of the row the popup was opened on, read for the question; empty when it was
 *     opened on the item's own screen. Dropped with the popup
 * @param thread the review thread read for a question about it. Dropped with the popup
 * @param resumed the agents the user resumed in a worktree of gh-luna, which count against no limit either
 * @param cloud Copilot's work on GitHub, which counts against no limit of the runs here
 * @param models the models of each agent, and the one chosen for it
 * @param quotas what is left of the plan of each agent
 * @param checkouts what git said of the folder of each run, by that folder: read off the screen's thread
 */
public record AgentState(
        List<AgentQuestion> runs,
        Optional<AgentPopup> popup,
        Optional<AgentKind> chosen,
        AgentList list,
        Map<RepoRef, AgentList> repoLists,
        Optional<PullBrief.Files> pull,
        Optional<DetailScreen> item,
        Optional<ThreadBrief.Read> thread,
        AgentModels models,
        AgentQuotas quotas,
        Map<Path, Checkout> checkouts,
        List<ResumedRow> resumed,
        AgentCloud cloud) {

    /** How many runs may go at once. Past it gh-luna says so, and queues nothing. */
    static final int MAX_RUNNING = 4;

    /**
     * How many runs the session keeps, the ended ones with their whole answer. Past it a new question is refused until
     * one is removed: an answer is never dropped without the user asking.
     */
    static final int MAX_KEPT = 20;

    public static final AgentState NONE = new AgentState(
            List.of(),
            Optional.empty(),
            Optional.empty(),
            AgentList.INITIAL,
            Map.of(),
            Optional.empty(),
            Optional.empty(),
            Optional.empty(),
            AgentModels.NONE,
            AgentQuotas.NONE,
            Map.of(),
            List.of(),
            AgentCloud.NONE);

    public AgentState {
        runs = List.copyOf(runs);
        resumed = List.copyOf(resumed);
        list = list == null ? AgentList.INITIAL : list;
        repoLists = Map.copyOf(repoLists);
        checkouts = Map.copyOf(checkouts);
    }

    /** The runs of {@code repo} alone, with the list of its agents tab; those of the agents screen when empty. */
    public AgentRuns within(Optional<RepoRef> repo) {
        return new AgentRuns(this, repo);
    }

    private AgentRuns everywhere() {
        return within(Optional.empty());
    }

    /** The agents screen's list, then each repository's. */
    List<AgentRuns> lists() {
        return Stream.concat(
                        Stream.of(everywhere()), repoLists.keySet().stream().map(repo -> within(Optional.of(repo))))
                .toList();
    }

    /**
     * Where a run works, as git last said.
     *
     * @param folder its real folder
     * @param source the real folder of the clone it was started from
     * @param branch the branch checked out there now, whatever the task's own; empty on a detached commit or unread
     */
    public record Checkout(Path folder, Path source, Optional<String> branch) {}

    /**
     * The head branch of a pull request.
     *
     * @param fork whether it is in another repository than the pull request
     */
    record Head(String branch, boolean fork) {

        static Optional<Head> of(WorkItem item) {
            return item.branch().map(name -> new Head(name, item.fork()));
        }

        static Head of(PullRequest pull) {
            boolean own = pull.headRepo()
                    .filter(repo -> repo.fullName().equalsIgnoreCase(pull.repo().fullName()))
                    .isPresent();
            return new Head(pull.head(), !own);
        }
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
        return everywhere().reported();
    }

    /** How many runs ended unseen: the announced one and the others. */
    public long unseen() {
        return runs.stream().filter(run -> !run.running() && !run.seen()).count();
    }

    /** The rows of the agents screen, Copilot's work on GitHub included, filtered and sorted. */
    public List<AgentRow> rows() {
        return everywhere().rows();
    }

    /**
     * The runs that work on an issue or a pull request, or did, newest first: those asked about it, then the task whose
     * branch it is, then those about an item it closes or is closed by.
     *
     * @param head the head branch of a pull request
     * @param linked what GitHub links to the item
     */
    List<AgentQuestion> sessions(ItemRef item, Optional<Head> head, List<Linked> linked) {
        Map<Long, AgentQuestion> found = new LinkedHashMap<>();
        on(item).forEach(run -> found.put(run.id(), run));
        head.ifPresent(at -> matching(run -> worksOn(run, at) && sameRepo(run, item))
                .forEach(run -> found.putIfAbsent(run.id(), run)));
        closing(linked).flatMap(each -> on(each).stream()).forEach(run -> found.putIfAbsent(run.id(), run));
        return List.copyOf(found.values());
    }

    /** The items a closing link ties to the one on screen. */
    private static Stream<ItemRef> closing(List<Linked> linked) {
        return linked.stream()
                .filter(each ->
                        each.relation() == Linked.Relation.CLOSES || each.relation() == Linked.Relation.CLOSED_BY)
                .map(each -> new ItemRef(each.repo(), each.number()));
    }

    /** Copilot's tasks on GitHub whose pull request is {@code item}, or closes it. */
    List<CloudRow> cloudTasks(ItemRef item, List<Linked> linked) {
        return cloud.tasksOn(Stream.concat(Stream.of(item), closing(linked)).collect(Collectors.toSet()));
    }

    /** The runs that work on a listed item: the list does not know what is linked to it. */
    List<AgentQuestion> sessions(WorkItem item) {
        return sessions(new ItemRef(item.repo(), item.number()), Head.of(item), List.of());
    }

    /**
     * Whether {@code run} is a Write task on the branch {@code head}: the one it was given, a name no other work has
     * even in a fork, or the one its worktree has checked out.
     */
    boolean worksOn(AgentQuestion run, Head head) {
        return run.task()
                .filter(task -> task.branch().equals(head.branch())
                        || !head.fork() && branch(run).equals(Optional.of(head.branch())))
                .isPresent();
    }

    private Optional<String> branch(AgentQuestion run) {
        return Optional.ofNullable(checkouts.get(run.folder())).flatMap(Checkout::branch);
    }

    /** {@link #sessions(ItemRef, Optional, List)} of the pull request or the issue on screen. */
    List<AgentQuestion> sessions(RepoRef repo, DetailScreen detail) {
        return sessions(
                new ItemRef(repo, detail.number()),
                detail instanceof PullScreen pull ? pull.head().map(Head::of) : Optional.empty(),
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
    Optional<AgentQuestion> working(WorkItem item) {
        return sessions(item).stream()
                .filter(AgentQuestion::running)
                .max(Comparator.comparing(AgentQuestion::needsYou));
    }

    /** Of several runs in one place, the one that shows: needs you first, then working, then the newest that ended. */
    private static final Comparator<AgentQuestion> TELLING = Comparator.comparing(AgentQuestion::needsYou)
            .thenComparing(AgentQuestion::running)
            .thenComparing(run -> run.ended().or(run::started).orElse(Instant.MIN))
            .thenComparing(AgentQuestion::id);

    /** The runs in {@code folder}, a real folder, the one that shows first. */
    List<AgentQuestion> in(Path folder) {
        return present()
                .filter(run -> folder(run).equals(folder))
                .sorted(TELLING.reversed())
                .toList();
    }

    /**
     * The run that shows on each branch of a clone, by the worktree that has it checked out.
     *
     * @param folders the real folder of the worktree each branch was checked out in when the branches were listed: it
     *     says which runs are in this clone, and stands for a branch git did not give
     */
    Map<String, AgentQuestion> onBranches(Map<String, Path> folders) {
        Map<String, AgentQuestion> found = new HashMap<>();
        present().forEach(run -> {
            Checkout checkout = checkouts.get(run.folder());
            if (checkout == null || checkout.branch().isEmpty()) {
                Path folder = folder(run);
                folders.forEach((branch, at) -> {
                    if (at.equals(folder)) {
                        found.merge(branch, run, BinaryOperator.maxBy(TELLING));
                    }
                });
            } else if (folders.containsValue(checkout.folder()) || folders.containsValue(checkout.source())) {
                checkout.branch().ifPresent(branch -> found.merge(branch, run, BinaryOperator.maxBy(TELLING)));
            }
        });
        return found;
    }

    /** The runs whose folder is still there, as far as gh-luna knows. */
    private Stream<AgentQuestion> present() {
        return matching(run -> run.task().isEmpty() || run.hasWorktree());
    }

    private Path folder(AgentQuestion run) {
        Checkout checkout = checkouts.get(run.folder());
        return checkout == null ? run.folder().toAbsolutePath().normalize() : checkout.folder();
    }

    /** Why the worktree and the branch that {@code run} works in stay, or nothing once it ended. */
    static Optional<String> keeps(AgentQuestion run) {
        return run.running() ? Optional.of(keeps(run, run.status())) : Optional.empty();
    }

    static String keeps(AgentQuestion run, AgentQuestion.Status status) {
        return keeps(run.kind(), status, run.runKind().context());
    }

    static String keeps(AgentKind kind, AgentQuestion.Status status, String context) {
        return kind.title()
                + switch (status) {
                    case NEEDS_YOU -> " needs you there";
                    case STARTING -> " is starting there";
                    default -> " is working there";
                }
                + (context.isEmpty() ? "" : " (" + context + ")") + ". Esc, then ; shows it";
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

    /** The row under the agents screen's cursor. */
    public Optional<AgentRow> selectedRow() {
        return everywhere().selectedRow();
    }

    /** The run under the agents screen's cursor; empty on a row gh-luna did not start. */
    public Optional<AgentQuestion> selected() {
        return everywhere().selected();
    }

    /** Whether the keys type the question. */
    public boolean writing() {
        return popup.orElse(null) instanceof AgentPopup.Asking
                || popup.orElse(null) instanceof AgentPopup.Assignment assignment && !assignment.proposed();
    }

    /** Whether the keys type a model filter, or a search in a conversation or a worktree diff. */
    public boolean filtering() {
        return popup.orElse(null) instanceof AgentPopup.Models
                || popup.orElse(null) instanceof AgentPopup.Showing showing
                        && showing.search().typing()
                || popup.orElse(null) instanceof AgentPopup.Work work
                        && work.search().typing()
                        && work.shownDiff()
                                .map(TextSearch::diffPlace)
                                .filter(work.search().place()::equals)
                                .isPresent();
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        List<AgentQuestion> runs = AgentState.this.runs;
        Optional<AgentPopup> popup = AgentState.this.popup;
        Optional<AgentKind> chosen = AgentState.this.chosen;
        AgentList list = AgentState.this.list;
        Map<RepoRef, AgentList> repoLists = AgentState.this.repoLists;
        Optional<PullBrief.Files> pull = AgentState.this.pull;
        Optional<DetailScreen> item = AgentState.this.item;
        Optional<ThreadBrief.Read> thread = AgentState.this.thread;
        AgentModels models = AgentState.this.models;
        AgentQuotas quotas = AgentState.this.quotas;
        Map<Path, Checkout> checkouts = AgentState.this.checkouts;
        List<ResumedRow> resumed = AgentState.this.resumed;
        AgentCloud cloud = AgentState.this.cloud;

        AgentState made() {
            return new AgentState(
                    runs, popup, chosen, list, repoLists, pull, item, thread, models, quotas, checkouts, resumed,
                    cloud);
        }
    }

    private AgentState copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    AgentState withPopup(Optional<AgentPopup> value) {
        return copy(next -> {
            next.popup = value;
            if (value.isEmpty()) {
                next.pull = Optional.empty();
                next.item = Optional.empty();
                next.thread = Optional.empty();
            }
        });
    }

    AgentState withPull(PullBrief.Files value) {
        return copy(next -> next.pull = Optional.of(value));
    }

    AgentState withItem(DetailScreen value) {
        return copy(next -> next.item = Optional.of(value));
    }

    AgentState withThread(ThreadBrief.Read value) {
        return copy(next -> next.thread = Optional.of(value));
    }

    <T extends DetailScreen> Optional<T> item(Class<T> kind) {
        return item.filter(kind::isInstance).map(kind::cast);
    }

    AgentState withChosen(AgentKind value) {
        return copy(next -> next.chosen = Optional.of(value));
    }

    AgentState withModels(AgentModels value) {
        return copy(next -> next.models = value);
    }

    AgentState withQuotas(AgentQuotas value) {
        return copy(next -> next.quotas = value);
    }

    /** {@code found} replaces what git said before of the same folders; those of runs off the list are dropped. */
    AgentState withCheckouts(Map<Path, Checkout> found) {
        Map<Path, Checkout> merged = new HashMap<>(checkouts);
        merged.putAll(found);
        merged.keySet().retainAll(runs.stream().map(AgentQuestion::folder).toList());
        return copy(next -> next.checkouts = merged);
    }

    /** The agents screen's list. */
    AgentState withList(AgentList value) {
        return copy(next -> next.list = value);
    }

    /** The list of the agents tab of {@code repo}, or the agents screen's when empty. */
    AgentState withList(Optional<RepoRef> repo, AgentList value) {
        if (repo.isEmpty()) {
            return withList(value);
        }
        Map<RepoRef, AgentList> changed = new HashMap<>(repoLists);
        changed.put(repo.get(), value);
        return copy(next -> next.repoLists = changed);
    }

    AgentState withResumed(List<ResumedRow> value) {
        return copy(next -> next.resumed = value);
    }

    AgentState withCloud(AgentCloud value) {
        return copy(next -> next.cloud = value);
    }

    /** {@code run} replaces the run of the same id; a run removed meanwhile stays removed. */
    AgentState with(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.replaceAll(each -> each.id() == run.id() ? run : each);
        return copy(next -> next.runs = kept);
    }

    /** A new run, beside the others: the runs that ended stay, with their answers. */
    AgentState started(AgentQuestion run) {
        List<AgentQuestion> kept = new ArrayList<>(runs);
        kept.add(run);
        return copy(next -> next.runs = kept);
    }

    /** The run of {@code id} off the list, with its answer. */
    AgentState without(long id) {
        return copy(
                next -> next.runs = runs.stream().filter(run -> run.id() != id).toList());
    }

    /** Every run that ended counts as seen where a list shows how it did: all of them, or those of {@code repo} alone. */
    AgentState allSeen(Optional<RepoRef> repo) {
        AgentRuns shown = within(repo);
        return copy(next -> next.runs = runs.stream()
                .map(run -> run.running() || run.seen() || !shown.covers(run) ? run : run.withSeen())
                .toList());
    }
}
