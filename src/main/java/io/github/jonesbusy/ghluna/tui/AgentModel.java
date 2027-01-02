package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AppModel.FAR;
import static io.github.jonesbusy.ghluna.tui.AppModel.WAIT;
import static io.github.jonesbusy.ghluna.tui.AppModel.browse;
import static io.github.jonesbusy.ghluna.tui.AppModel.edited;
import static io.github.jonesbusy.ghluna.tui.AppModel.inSight;
import static io.github.jonesbusy.ghluna.tui.AppModel.nextLink;
import static io.github.jonesbusy.ghluna.tui.AppModel.scrollStep;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentSubject;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.TaskWork;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.CloudRuns;
import io.github.jonesbusy.ghluna.github.CloudSession;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.ThreadDetail;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AgentPopup.Destination.Place;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The transitions of the coding agents: the runs, their popup, the agents screen, and the removal of several runs at
 * once. {@link AppModel} gives it the keys and the answers, and it reaches the rest of the screen through {@link ModelHost}
 * alone. Not thread safe, as the model is not.
 */
final class AgentModel {

    private final ModelHost host;

    /** The root of every repository opened, as {@link AppModel} has it. */
    private final Path cloneRoot;

    /** Where the worktree of a Write task goes. */
    private final WorktreeFolders worktreeFolders;

    /** How often work that goes on is read again, and how many times: the preview API allows few requests. */
    private static final Duration CLOUD_POLL = Duration.ofMinutes(1);

    /** The wait for what GitHub does within seconds: the task of a new assignment, or the end of a stopped one. */
    private static final Duration CLOUD_SOON = Duration.ofSeconds(10);

    private static final int CLOUD_POLLS = 3;

    private final Clock clock;

    /** The read of Copilot's work on GitHub that counts, or 0 for none. */
    private long cloudRead;

    private int cloudPolls;

    /**
     * The tasks GitHub deleted, by {@link CloudRun#key}: a read under way must not bring them back, but nothing is left
     * to hide the next time gh-luna starts, so they are not saved.
     */
    private final Set<String> deleted = new HashSet<>();

    /** The repository of an issue just assigned to Copilot, until its task shows: GitHub creates it seconds later. */
    private Optional<RepoRef> awaitedTask = Optional.empty();

    private Optional<String> cloudLogin = Optional.empty();

    /** The repository whose agents tab last changed work on GitHub, which is told the outcome; empty for the agents screen. */
    private Optional<RepoRef> cloudChangedOn = Optional.empty();

    /** The write task whose worktree is being made or asked about: Esc then cancels its launch. 0 for none. */
    private long preparing;

    /** Why the trust just given to git counts for this session only, said once a question can be typed. */
    private Optional<String> gitUnsaved = Optional.empty();

    /**
     * The coding agents asked, and their popup: kept whatever the screen, as a run goes on behind it. Written on the
     * screen's thread only; a removal reads it from its own, just before it runs.
     */
    private volatile AgentState agents = AgentState.NONE;

    /** The read of the runs' checkouts git answers now, or 0; one asked meanwhile waits for its end. */
    private long checkoutsRead;

    private boolean checkoutsChanged;

    /**
     * Asynchronous closes from one confirmation can finish in any order.
     *
     * @param repo the repository whose agents tab asked for it, which is told how it went; empty elsewhere
     */
    private record AgentCleanup(
            Optional<RepoRef> repo, Set<Long> waiting, int removed, int skipped, int failed, int kept) {
        Note summary() {
            return summary("", "");
        }

        /** As the pull request says it, where no list shows what was removed. */
        Note onPull() {
            return summary(removed == 1 ? " agent session" : " agent sessions", " (;)");
        }

        private Note summary(String what, String where) {
            String text = "Removed " + removed + what + (waiting.isEmpty() ? "" : " · closing " + waiting.size())
                    + (skipped == 0 ? "" : " · skipped " + skipped);
            if (failed > 0) {
                text += " · could not close " + failed + (failed == 1 ? " tab" : " tabs");
            }
            if (kept > 0) {
                text += " · kept " + kept + (kept == 1 ? " worktree" : " worktrees") + ": Delete on its row" + where
                        + " says why";
            }
            return failed + kept == 0 ? Note.info(text) : Note.refused(text);
        }
    }

    private Optional<AgentCleanup> cleanup = Optional.empty();

    /** How often the agents the user resumed are looked at again while some are listed. */
    static final Duration RESUMED_POLL = Duration.ofSeconds(5);

    /** Said for a key that would act on an agent gh-luna does not control. */
    static final String RESUMED_READ_ONLY = "You resumed this agent yourself: Enter goes to it in Herdr";

    /** The look for the resumed agents that counts: a later one replaces it. */
    private long resumedRead;

    /** Whether the removal under way was asked right after a merge: the pull request then says how it went. */
    private boolean cleanupAfterMerge;

    AgentModel(ModelHost host, Path cloneRoot, WorktreeFolders worktreeFolders, Clock clock) {
        this.host = host;
        this.cloneRoot = cloneRoot;
        this.worktreeFolders = worktreeFolders;
        this.clock = clock;
    }

    AgentState state() {
        return agents;
    }

    /** Asks git which branch each run has checked out: one read at a time, as an agent at work changes its record often. */
    Effect readCheckouts() {
        if (agents.runs().isEmpty()) {
            return Effect.NONE;
        }
        if (checkoutsRead != 0) {
            checkoutsChanged = true;
            return Effect.NONE;
        }
        checkoutsRead = host.nextId();
        checkoutsChanged = false;
        Map<Path, Path> folders = new HashMap<>();
        agents.runs().forEach(run -> folders.put(run.folder(), cloneOf(run)));
        return new Effect.ReadCheckouts(checkoutsRead, folders);
    }

    /** The read of the checkouts under way, or 0. */
    long readsCheckouts() {
        return checkoutsRead;
    }

    /** What git said of the folders of the runs. */
    public Effect onCheckouts(long requestId, Map<Path, AgentState.Checkout> found) {
        if (requestId != checkoutsRead) {
            return Effect.NONE;
        }
        checkoutsRead = 0;
        agents = agents.withCheckouts(found);
        return checkoutsChanged ? readCheckouts() : Effect.NONE;
    }

    /** The run did something: its worktree may have another branch now. A question's clone is read once. */
    private Effect rereadCheckout(long runId) {
        return agents.run(runId)
                .filter(run -> run.hasWorktree() || !agents.checkouts().containsKey(run.folder()))
                .map(_ -> readCheckouts())
                .orElse(Effect.NONE);
    }

    /** The runs of the list on screen; those of the agents screen where there is none. */
    AgentRuns runs() {
        return agents.within(host.state().agentsTab());
    }

    /** That list: each tab has its own, so the agents screen keeps its cursor, filter and marks. */
    AgentList list() {
        return runs().list();
    }

    /** Whether the list on screen shows {@code run}. */
    private boolean listed(AgentQuestion run) {
        return host.state().onAgents() && runs().covers(run);
    }

    /**
     * The agents screen or the agents tab of a repository came on screen: it shows how each of its runs ended, and
     * nothing of what was last said there.
     */
    void shownAgain() {
        agents = agents.allSeen(host.state().agentsTab());
        if (host.state().agentsTab().isPresent()) {
            setAgentList(list().withProposed(Optional.empty()).withNote(Optional.empty()));
        }
    }

    /** The agents tab was chosen: the cursor goes to the run announced, as on the agents screen. */
    void tabChosen() {
        runs().reported().ifPresent(run -> setAgentList(list().withCursor(Optional.of(run.id()))));
    }

    /**
     * Says what became of a run or a change of {@code repo}, or of every repository when empty. The tab of another
     * repository is not told: the agents screen is.
     */
    private void say(Optional<RepoRef> repo, Note note) {
        Optional<RepoRef> shown = host.state().agentsTab();
        Optional<RepoRef> told = shown.equals(repo) ? shown : Optional.empty();
        agents = agents.withList(told, agents.within(told).list().withNote(Optional.of(note)));
    }

    private void sayOf(long runId, Note note) {
        say(agents.run(runId).map(AgentQuestion::repo), note);
    }

    /** The state with the agents, as {@link AppModel#state()} gives it. */
    private AppState shown() {
        return host.state().withAgents(agents);
    }

    private Instant now() {
        return Instant.now(clock);
    }

    /** A cursor move or a key on a run ends typing: the keyword stays. */
    private void stopTyping() {
        ListFilter filter = list().filter();
        if (filter.typing()) {
            setAgentList(list().withFilter(filter.withTyping(false)));
        }
    }

    /** Said where a question would start while {@link AgentState#MAX_RUNNING} runs go. Nothing is queued. */
    static final String TOO_MANY = "4 agents run already, the most at once: wait for one to end, or stop one with x on"
            + " the agents screen (;)";

    /** Said where a question about an issue would go without it. */
    static final String ISSUE_PENDING = "Still reading the issue and its comments: press ctrl+s again in a moment";

    /** Said where a question about a pull request would go without it. */
    static final String PULL_PENDING = "Still reading the pull request and its diff: press ctrl+s again in a moment";

    static final String THREAD_PENDING = "Still reading the review thread: press ctrl+s again in a moment";

    static final String THREAD_UNREAD = "The review thread could not be read: esc, then a on it again";

    /** Said where a conversation cannot go on: the agent ended before it gave its id. */
    static final String NOT_CONTINUABLE = "This conversation cannot be continued: n asks a new question";

    /** Said for a run behind gh-luna, which takes nothing while it works and has no terminal to go to. */
    static final String NOT_STEERABLE = "Cannot steer an agent in the background: wait, or stop it with x";

    /** Over a message offered again. It is never sent again unless the user does. */
    static final String MAY_HAVE_ARRIVED = "This may have arrived: check the tab (t) before you send it";

    static final String NOT_SENT = "This was not sent: ctrl+s sends it";

    static final String STAYS_READ_ONLY = "Stays read-only. For changes, press : on the overview for Write";

    static final String KEEPS_MODEL = "A conversation keeps its model: n on the answer asks a new question";

    /** Said while {@code t} moves the focus to a conversation's tab, or opens the tab again first. */
    static final String GOING_TO_TAB = "Going to its Herdr tab";

    static final String REOPENING_TAB = "Opening its Herdr tab again on this conversation";

    /** Said where a run is asked for while {@code Delete} closes its tab. */
    static final String TAB_CLOSING = "Its Herdr tab is closing";

    /** Said where a question would start while the agents screen holds {@link AgentState#MAX_KEPT} runs. */
    static final String LIST_FULL = "The agents screen keeps 20 runs with their answers: remove one that ended with"
            + " Delete there (;) to ask another";

    /**
     * {@code :} asks a coding agent about what is on screen, as {@link AgentTarget} finds it, and does nothing where
     * there is nothing to ask about. The agents are looked for and the folder checked off the screen's thread before
     * anything is typed.
     */
    Effect openAgent() {
        Optional<Integer> issue = AgentTarget.cloudIssue(host.state(), host.width());
        if (issue.isPresent()) {
            OpenRepo open = host.state().open();
            return open.path().isPresent()
                    ? choose(open.repo(), issue.get(), new Place.Here())
                    : chooseWithoutClone(open.repo(), issue.get());
        }
        return openLocal();
    }

    static final String NO_CLONE = "No clone of this repository or of your fork was found";

    static final String FORKS_UNREAD = "Your forks could not be read: esc, then : again";

    private Effect choose(RepoRef repo, int number, Place place) {
        setAgentPopup(new AgentPopup.Destination(repo, number, place, !(place instanceof Place.Here)));
        return Effect.NONE;
    }

    /** The fork may be cloned when the repository is not. Copilot cloud can be chosen before GitHub names the forks. */
    private Effect chooseWithoutClone(RepoRef repo, int number) {
        if (host.clones().isEmpty() && host.state().picker().scanned()) {
            return choose(repo, number, new Place.Missing(NO_CLONE));
        }
        long id = host.nextId();
        choose(repo, number, new Place.Looking(id, Optional.empty()));
        return new Effect.FindOwnForks(id, repo);
    }

    void onForks(long requestId, List<RepoRef> forks) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Destination choice
                && choice.place() instanceof Place.Looking looking
                && looking.requestId() == requestId) {
            placeFork(choice, requestId, forks);
        }
    }

    void onForksUnread(long requestId) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Destination choice
                && choice.place() instanceof Place.Looking looking
                && looking.requestId() == requestId) {
            setAgentPopup(choice.in(new Place.Missing(FORKS_UNREAD)));
        }
    }

    /** The cursor stays: the row of the local agent only becomes one to choose. */
    private void placeFork(AgentPopup.Destination choice, long requestId, List<RepoRef> forks) {
        Optional<Place> found = forks.stream()
                .flatMap(fork -> host.localClone(fork).map(folder -> new Place.Fork(fork, folder)).stream())
                .map(Place.class::cast)
                .findFirst();
        setAgentPopup(choice.in(found.orElseGet(() -> host.state().picker().scanned()
                ? new Place.Missing(NO_CLONE)
                : new Place.Looking(requestId, Optional.of(forks)))));
    }

    private Effect openLocal() {
        Optional<AgentTarget> found = AgentTarget.on(host.state(), host.width());
        if (found.isEmpty()) {
            return Effect.NONE;
        }
        AgentTarget target = found.get();
        return ask(target, host.state().open().path().orElseThrow());
    }

    /** A question about {@code target}, an item of the open repository, for an agent in the clone {@code folder}. */
    private Effect ask(AgentTarget target, Path folder) {
        OpenRepo open = host.state().open();
        Effect find = newQuestion(open.repo(), folder, target.context());
        if (find == Effect.NONE) {
            return find;
        }
        if (target.row().isPresent()) {
            int number = target.row().getAsInt();
            return PullBrief.about(target.context())
                    ? Effect.all(find, readPull(open.repo(), number), readFiles(open.repo(), number))
                    : Effect.all(find, readIssue(open.repo(), number));
        }
        return PullBrief.about(target.context()) ? Effect.all(find, readFiles(open)) : find;
    }

    /**
     * {@code a} on a review thread of a diff: a read-only question about that thread alone. It is read again, as the
     * thread and the head may have changed since the diff was.
     */
    Effect openThread() {
        Optional<ReviewThread> found = AgentTarget.thread(host.state(), host.width());
        if (found.isEmpty()) {
            return Effect.NONE;
        }
        OpenRepo open = host.state().open();
        PullRequest pull = open.work().pull().flatMap(PullScreen::head).orElseThrow();
        Effect find = newQuestion(open.repo(), open.path().orElseThrow(), ThreadBrief.label(pull.number()));
        if (find == Effect.NONE) {
            return find;
        }
        long id = host.nextId();
        agents = agents.withThread(ThreadBrief.Read.asking(id, open.repo(), pull.number(), pull.headSha()));
        return Effect.all(find, new Effect.LoadAgentThread(id, found.get().id()));
    }

    public void onAgentThread(long requestId, ThreadDetail detail) {
        updateThread(requestId, read -> read.with(detail));
    }

    public void onAgentThreadFailure(long requestId, String message) {
        updateThread(requestId, read -> read.failed(message));
    }

    private void updateThread(long requestId, UnaryOperator<ThreadBrief.Read> answered) {
        agents.thread()
                .filter(read -> read.requestId() == requestId)
                .ifPresent(read -> agents = agents.withThread(answered.apply(read)));
    }

    /** Page up and page down move the preview of the thread: the question itself is short. */
    private Effect scrollThread(AgentPopup.Asking asking, boolean down) {
        ThreadBrief.of(agents, asking).ifPresent(read -> {
            int visible = AgentView.agentPreviewRows(host.height());
            int total = read.brief()
                    .map(brief -> brief.preview(AgentView.agentPreviewWidth(host.width()))
                            .size())
                    .orElse(0);
            int last = Math.max(0, total - visible);
            int step = Math.max(1, visible - 1);
            int from = Math.min(read.scroll(), last);
            agents = agents.withThread(read.scrolled(Math.clamp(from + (down ? step : -step), 0, last)));
        });
        return Effect.NONE;
    }

    /**
     * {@code n} on the agents screen: the clone to ask about is picked first, on the one of the run under the cursor, or
     * the one of the repository open.
     */
    private Effect pickClone() {
        stopTyping();
        setAgentList(list().withNote(Optional.empty()));
        Optional<String> full = agents.full();
        if (full.isPresent()) {
            setAgentPopup(new AgentPopup.Refused(full.get()));
            return Effect.NONE;
        }
        List<AgentPopup.Picking.Choice> choices = new ArrayList<>(clones());
        Optional<AgentPopup.Picking.Choice> selected = runs().selected()
                .map(run -> new AgentPopup.Picking.Choice(run.repo(), cloneOf(run)))
                .or(() -> Optional.ofNullable(host.state().open())
                        .flatMap(
                                open -> open.path().map(folder -> new AgentPopup.Picking.Choice(open.repo(), folder))));
        // The scan may name the clone by another of its remotes, or miss it: the folder is what counts
        Optional<AgentPopup.Picking.Choice> listed = selected.map(wanted -> choices.stream()
                .filter(choice -> choice.folder().equals(wanted.folder()))
                .findFirst()
                .orElse(wanted));
        listed.ifPresent(choices::add);
        setAgentPopup(
                AgentPopup.Picking.of(choices, listed, host.state().picker().scanned()));
        return Effect.NONE;
    }

    private List<AgentPopup.Picking.Choice> clones() {
        return host.clones().stream()
                .map(clone -> new AgentPopup.Picking.Choice(clone.repo(), clone.path()))
                .toList();
    }

    /** The scan is over: the picker shows what it found, its cursor on the same clone, and a fork's clone is known. */
    void onClones() {
        if (agents.popup().orElse(null) instanceof AgentPopup.Destination choice
                && choice.place() instanceof Place.Looking looking
                && looking.forks().isPresent()) {
            placeFork(choice, looking.requestId(), looking.forks().get());
        }
        if (agents.popup().orElse(null) instanceof AgentPopup.Picking picking) {
            List<AgentPopup.Picking.Choice> choices = new ArrayList<>(clones());
            picking.choices().stream()
                    .filter(known ->
                            choices.stream().noneMatch(choice -> choice.folder().equals(known.folder())))
                    .toList()
                    .forEach(choices::add);
            Optional<AgentPopup.Picking.Choice> selected = picking.selected()
                    .flatMap(known -> choices.stream()
                            .filter(choice -> choice.folder().equals(known.folder()))
                            .findFirst());
            setAgentPopup(AgentPopup.Picking.of(choices, selected, true));
        }
    }

    private Effect pickingCommand(AgentPopup.Picking picking, Command command, int pageRows) {
        switch (command) {
            case MOVE_UP -> setAgentPopup(picking.moved(-1));
            case MOVE_DOWN -> setAgentPopup(picking.moved(1));
            case PAGE_UP -> setAgentPopup(picking.moved(-pageRows));
            case PAGE_DOWN -> setAgentPopup(picking.moved(pageRows));
            case HOME -> setAgentPopup(picking.moved(-FAR));
            case END -> setAgentPopup(picking.moved(FAR));
            case CLOSE_OVERLAY -> closeAgentPopup();
            case OPEN -> {
                if (picking.selected().isPresent()) {
                    AgentPopup.Picking.Choice choice = picking.selected().get();
                    return newQuestion(choice.repo(), choice.folder(), "");
                }
            }
            default -> {}
        }
        return Effect.NONE;
    }

    /** The changed files of the open pull request: those of its diff when it is open, else read now. */
    private Effect readFiles(OpenRepo open) {
        int number = open.work().pull().orElseThrow().number();
        Optional<List<FileDiff>> shown = host.state()
                .detailPopup()
                .filter(PullPopup.Diff.class::isInstance)
                .flatMap(popup -> ((PullPopup.Diff) popup).files());
        if (shown.isEmpty()) {
            return readFiles(open.repo(), number);
        }
        agents = agents.withPull(new PullBrief.Files(host.nextId(), open.repo(), number, shown, false));
        return Effect.NONE;
    }

    private Effect readFiles(RepoRef repo, int number) {
        long id = host.nextId();
        agents = agents.withPull(new PullBrief.Files(id, repo, number, Optional.empty(), false));
        return new Effect.LoadAgentPull(id, repo, number);
    }

    /** A row of the pull requests tab has no description: it is read for the question, which stays on it. */
    private Effect readPull(RepoRef repo, int number) {
        long id = host.nextId();
        agents = agents.withItem(PullScreen.opening(number, false).requesting(EnumSet.of(PullScreen.Part.HEAD), id));
        return new Effect.LoadAgentPullHead(id, repo, number);
    }

    /** As {@link #readPull}, for a row of the issues tab and its comments. */
    private Effect readIssue(RepoRef repo, int number) {
        long id = host.nextId();
        agents = agents.withItem(IssueScreen.opening(number, false)
                .requesting(EnumSet.of(IssueScreen.Part.HEAD, IssueScreen.Part.COMMENTS), id));
        return new Effect.LoadAgentIssue(id, repo, number);
    }

    public void onAgentPullHead(long requestId, PullRequest head) {
        updateItem(PullScreen.class, pull -> pull.withHead(requestId, head));
    }

    public void onAgentPullFailure(long requestId, String message) {
        updateItem(PullScreen.class, pull -> pull.withFailure(requestId, PullScreen.Part.HEAD, message));
    }

    public void onAgentIssueHead(long requestId, Issue head) {
        updateItem(IssueScreen.class, issue -> issue.withHead(requestId, head));
    }

    public void onAgentIssueComments(long requestId, List<Comment> comments) {
        updateItem(IssueScreen.class, issue -> issue.withComments(requestId, comments));
    }

    public void onAgentIssueFailure(long requestId, IssueScreen.Part part, String message) {
        updateItem(IssueScreen.class, issue -> issue.withFailure(requestId, part, message));
    }

    /** The item itself drops an answer to a request it does not wait for. */
    private <T extends DetailScreen> void updateItem(Class<T> kind, UnaryOperator<T> answered) {
        agents.item(kind).ifPresent(item -> agents = agents.withItem(answered.apply(item)));
    }

    /** The changed files a question about a pull request waits for; empty when they could not be read. */
    public void onAgentPullFiles(long requestId, Optional<List<FileDiff>> files) {
        agents.pull()
                .filter(asked -> asked.requestId() == requestId)
                .ifPresent(asked -> agents = agents.withPull(
                        new PullBrief.Files(requestId, asked.repo(), asked.number(), files, files.isEmpty())));
    }

    /**
     * A new question or write task about {@code repo} in its clone {@code folder}, {@code context} naming the item it is
     * about, or empty for the repository, unless {@link AgentState#MAX_RUNNING} runs go or
     * the list is full: then the popup says so, and nothing waits in a queue.
     */
    private Effect newQuestion(RepoRef repo, Path folder, String context) {
        Optional<String> full = agents.full();
        if (full.isPresent()) {
            if (agents.popup().orElse(null) instanceof AgentPopup.Showing) {
                return noteInRun(full.get());
            }
            setAgentPopup(new AgentPopup.Refused(full.get()));
            return Effect.NONE;
        }
        long id = host.nextId();
        gitUnsaved = Optional.empty();
        setAgentPopup(new AgentPopup.Looking(id, repo, folder, Optional.empty(), Optional.of(context)));
        return new Effect.FindAgents(id, folder);
    }

    /**
     * {@code R} on an answer: another question in the same conversation. The agents are looked for and the folder checked
     * again, as for any question: its agent files may have changed since.
     */
    private Effect followUp(AgentQuestion run) {
        Optional<String> busy = replyRefusal(run);
        if (busy.isPresent()) {
            return noteInRun(busy.get());
        }
        long id = host.nextId();
        gitUnsaved = Optional.empty();
        setAgentPopup(new AgentPopup.Looking(id, run.repo(), run.folder(), Optional.of(run.id()), Optional.empty()));
        return new Effect.FindAgents(id, run.folder());
    }

    /** Esc while a question is prepared: a follow-up goes back to its conversation, a new question closes. */
    private Effect leaveQuestion(Optional<Long> follows) {
        if (follows.filter(id -> id == preparing).isPresent()) {
            onTabFailed(preparing, "Launch cancelled. Check the task folder before cleanup.");
            preparing = 0;
        }
        Optional<AgentQuestion> run = follows.flatMap(agents::run);
        return run.isPresent() ? showRun(run.get()) : closeAgentPopup();
    }

    /** What {@code t} said it was doing is over: another note stays. */
    private void clearTabNote(long runId) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing
                && showing.runId() == runId
                && showing.note()
                        .filter(note -> note.equals(GOING_TO_TAB) || note.equals(REOPENING_TAB))
                        .isPresent()) {
            setAgentPopup(showing.withoutNote());
        }
    }

    Effect noteInRun(String text) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing) {
            setAgentPopup(showing.withNote(text));
        }
        return Effect.NONE;
    }

    Effect showRun(AgentQuestion run) {
        if (!run.running()) {
            agents = agents.with(run.withSeen());
        }
        setAgentPopup(AgentPopup.Showing.of(run.id()));
        return Effect.NONE;
    }

    void setAgentPopup(AgentPopup popup) {
        agents = agents.withPopup(Optional.of(popup));
    }

    private Effect closeAgentPopup() {
        agents = agents.withPopup(Optional.empty());
        return Effect.NONE;
    }

    /** The agent popup takes every key while it is open: what each does depends on its step. */
    Effect agentCommand(AgentPopup popup, Command command, int pageRows) {
        if (command == Command.QUIT) {
            return Effect.QUIT;
        }
        return switch (popup) {
            case AgentPopup.Destination destination -> destinationCommand(destination, command);
            case AgentPopup.Checking _ -> command == Command.CLOSE_OVERLAY ? closeAgentPopup() : Effect.NONE;
            case AgentPopup.Assignment assignment -> assignmentCommand(assignment, command);
            case AgentPopup.Assigning _ -> Effect.NONE;
            case AgentPopup.Unassigned failed ->
                switch (command) {
                    case OPEN -> checkCopilot(failed.repo(), failed.number(), failed.instructions());
                    case CLOSE_OVERLAY -> closeAgentPopup();
                    default -> Effect.NONE;
                };
            case AgentPopup.Assigned _ ->
                switch (command) {
                    case OPEN, CLOSE_OVERLAY -> closeAgentPopup();
                    case SHOW_AGENTS -> {
                        closeAgentPopup();
                        yield showAgents(Optional.empty());
                    }
                    default -> Effect.NONE;
                };
            case AgentPopup.Looking looking ->
                command == Command.CLOSE_OVERLAY ? leaveQuestion(looking.follows()) : Effect.NONE;
            case AgentPopup.Refused refused ->
                switch (command) {
                    case CLOSE_OVERLAY, OPEN, AGENT -> leaveQuestion(refused.follows());
                    // A refusal for too many runs names the agents screen: ; goes there
                    case SHOW_AGENTS -> {
                        closeAgentPopup();
                        yield agentsReachable() ? showAgents(refused.follows()) : Effect.NONE;
                    }
                    case OPEN_BROWSER ->
                        linkIn(refused.message())
                                .<Effect>map(Effect.OpenUrl::new)
                                .orElse(Effect.NONE);
                    default -> Effect.NONE;
                };
            case AgentPopup.Picking picking -> pickingCommand(picking, command, pageRows);
            case AgentPopup.Cloud cloud -> cloudPopupCommand(cloud, command);
            case AgentPopup.CloudLog log -> cloudLogCommand(log, command);
            case AgentPopup.Trusting trusting -> trustCommand(trusting, command);
            case AgentPopup.TrustingGit trusting -> trustGitCommand(trusting, command);
            case AgentPopup.Choosing choosing -> choosingCommand(choosing, command);
            case AgentPopup.Asking asking -> askingCommand(asking, command);
            case AgentPopup.Models picking -> modelsCommand(picking, command, pageRows);
            case AgentPopup.Showing showing -> showingCommand(showing, command, pageRows);
            case AgentPopup.Work work -> workCommand(work, command, pageRows);
        };
    }

    private boolean currentIssue(RepoRef repo, int number) {
        return AgentTarget.cloudIssue(host.state(), host.width())
                .filter(n -> n == number && repo.equals(host.state().open().repo()))
                .isPresent();
    }

    private Effect destinationCommand(AgentPopup.Destination choice, Command command) {
        if (command == Command.CLOSE_OVERLAY) {
            return closeAgentPopup();
        }
        if (choice.local() && (command == Command.MOVE_DOWN || command == Command.MOVE_UP)) {
            setAgentPopup(choice.toggled());
        }
        if (command != Command.OPEN) {
            return Effect.NONE;
        }
        closeAgentPopup();
        if (!currentIssue(choice.repo(), choice.number())) {
            return Effect.NONE;
        }
        if (!choice.cloud()) {
            return choice.place() instanceof Place.Fork fork
                    ? ask(AgentTarget.issue(host.state().open(), choice.number()), fork.folder())
                    : openLocal();
        }
        return checkCopilot(choice.repo(), choice.number(), "");
    }

    private Effect checkCopilot(RepoRef repo, int number, String instructions) {
        long id = host.nextId();
        setAgentPopup(new AgentPopup.Checking(repo, number, instructions, id));
        return new Effect.CheckCopilot(id, repo, number);
    }

    void onCopilotTarget(long id, CopilotTarget target) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Checking check && check.requestId() == id) {
            if (target.assigned()) {
                setAgentPopup(
                        new AgentPopup.Assigned("Already assigned to Copilot. Press ; to check GitHub sessions."));
            } else {
                setAgentPopup(new AgentPopup.Assignment(
                        check.repo(), check.number(), target, TextEdit.of(check.instructions()), false));
            }
        }
    }

    void onCopilotUnavailable(long id, String message) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Checking check && check.requestId() == id) {
            setAgentPopup(
                    check.instructions().isEmpty()
                            ? new AgentPopup.Refused(message)
                            : new AgentPopup.Unassigned(check.repo(), check.number(), check.instructions(), message));
        }
    }

    private Effect assignmentCommand(AgentPopup.Assignment draft, Command command) {
        if (command == Command.CLOSE_OVERLAY) {
            if (!draft.proposed()) {
                return closeAgentPopup();
            }
            setAgentPopup(draft.editing(draft.edit()));
        } else if (draft.proposed()) {
            if (command == Command.OPEN) {
                closeAgentPopup();
                if (!currentIssue(draft.repo(), draft.number())) {
                    setAgentPopup(new AgentPopup.Refused("Issue changed. Choose the issue again."));
                    return Effect.NONE;
                }
                long id = host.nextId();
                setAgentPopup(new AgentPopup.Assigning(
                        draft.repo(), draft.number(), draft.edit().text(), id));
                return new Effect.AssignCopilot(
                        id,
                        draft.repo(),
                        draft.number(),
                        draft.target(),
                        draft.edit().text());
            }
        } else if (command == Command.SAVE) {
            setAgentPopup(new AgentPopup.Assignment(draft.repo(), draft.number(), draft.target(), draft.edit(), true));
        } else {
            TextEdit edit = edited(
                    draft.edit(), command, AgentView.agentTextWidth(host.width()), Math.max(1, host.height() - 11));
            if (edit != null) {
                setAgentPopup(draft.editing(edit));
            }
        }
        return Effect.NONE;
    }

    Effect onCopilotAssigned(long id, Optional<String> failure) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Assigning sending) || sending.requestId() != id) {
            return Effect.NONE;
        }
        if (failure.isEmpty()) {
            awaitedTask = Optional.of(sending.repo());
        }
        setAgentPopup(failure.<AgentPopup>map(
                        why -> new AgentPopup.Unassigned(sending.repo(), sending.number(), sending.instructions(), why))
                .orElseGet(() ->
                        new AgentPopup.Assigned("Assigned to Copilot. A session or pull request may appear later.")));
        return host.refreshAssignment();
    }

    private static final Pattern LINK = Pattern.compile("https://\\S+");

    private static Optional<String> linkIn(String text) {
        Matcher matcher = LINK.matcher(text);
        return matcher.find() ? Optional.of(matcher.group()) : Optional.empty();
    }

    /** Enter trusts the folder as shown, Esc starts nothing. */
    private Effect trustCommand(AgentPopup.Trusting trusting, Command command) {
        return switch (command) {
            case OPEN -> {
                if (trusting.saving()) {
                    yield Effect.NONE;
                }
                setAgentPopup(trusting.asSaving());
                yield new Effect.TrustAgentFolder(trusting.requestId(), trusting.seen());
            }
            case CLOSE_OVERLAY ->
                trusting.resume()
                        .map(resume -> refused(trusting.follows(), resume))
                        .orElseGet(() -> leaveQuestion(trusting.follows()));
            default -> Effect.NONE;
        };
    }

    private Effect trustGitCommand(AgentPopup.TrustingGit trusting, Command command) {
        return switch (command) {
            case OPEN -> {
                if (trusting.saving()) {
                    yield Effect.NONE;
                }
                setAgentPopup(trusting.asSaving());
                yield new Effect.TrustGitFolder(trusting.requestId(), trusting.folder());
            }
            case CLOSE_OVERLAY -> refused(trusting.follows(), trusting.resume());
            default -> Effect.NONE;
        };
    }

    /**
     * An agent did not start until a folder is trusted: asked now, over the run it is about, or on the agents screen with
     * nothing over it. Elsewhere the user is at something else, where Enter means something else: the run says why.
     *
     * @param id the id {@code again} runs under
     */
    public Effect onUntrusted(long id, TrustNeeded needed, Effect again) {
        Optional<AgentQuestion> found = again instanceof Effect.AskAgent ? agents.asking(id) : agents.run(id);
        if (found.isEmpty()) {
            return Effect.NONE;
        }
        AgentQuestion run = found.get();
        // One stopped meanwhile has nothing to start, unless a key asked to go to its conversation
        boolean wanted = run.running()
                || again instanceof Effect.OpenAgent
                || again instanceof Effect.TabAgent talk
                        && (talk.focus() || talk.message().isPresent());
        if (!wanted || !asksAbout(run)) {
            return failed(again, needed.message());
        }
        AgentPopup.Resume resume = new AgentPopup.Resume(agents.popup(), again, needed.message());
        long request = host.nextId();
        setAgentPopup(
                needed.seen().isPresent()
                        ? new AgentPopup.Trusting(
                                request,
                                run.repo(),
                                needed.seen().get(),
                                List.of(run.kind()),
                                Optional.of(run.id()),
                                false,
                                run.tabbed(),
                                Optional.empty(),
                                Optional.of(resume))
                        : new AgentPopup.TrustingGit(
                                request, needed.folder(), needed.message(), Optional.of(run.id()), false, resume));
        return Effect.NONE;
    }

    /** As {@link #onUntrusted}, for a conversation in a tab, as it stands now. */
    public Effect onTabUntrusted(long runId, TrustNeeded needed, Optional<String> message, boolean focus) {
        return tabbed(runId)
                .map(run -> onUntrusted(runId, needed, talk(run, message, focus)))
                .orElse(Effect.NONE);
    }

    private boolean asksAbout(AgentQuestion run) {
        return switch (agents.popup().orElse(null)) {
            case AgentPopup.Showing showing ->
                showing.runId() == run.id()
                        && showing.removal().isEmpty()
                        && showing.links().list().isEmpty();
            case AgentPopup.Looking looking -> looking.requestId() == preparing && preparing == run.id();
            case null ->
                listed(run) && !host.state().overlaid() && list().proposed().isEmpty() && !list().typing();
            default -> false;
        };
    }

    /** Esc on a folder to trust: what waited for it does not run, and its run says why. */
    private Effect refused(Optional<Long> follows, AgentPopup.Resume resume) {
        if (resume.again() instanceof Effect.FindAgents
                || follows.filter(id -> id == preparing).isPresent()) {
            return leaveQuestion(follows);
        }
        agents = agents.withPopup(resume.back());
        if (resume.again() instanceof Effect.OpenAgent
                && agents.popup().orElse(null) instanceof AgentPopup.Showing showing) {
            setAgentPopup(showing.withOpening(AgentPopup.Showing.Opening.NO));
            return Effect.NONE;
        }
        return failed(resume.again(), resume.refusal());
    }

    private Effect failed(Effect again, String reason) {
        return switch (again) {
            case Effect.AskAgent ask -> onAgentNotStarted(ask.runId(), reason);
            case Effect.OpenAgent open -> onAgentOpened(open.runId(), Optional.of(reason));
            case Effect.TabAgent talk -> onTabFailed(talk.runId(), reason);
            case Effect.PrepareTask prepare -> taskFailed(prepare.id(), reason);
            case Effect.LaunchTask launch -> taskFailed(launch.id(), reason);
            default -> Effect.NONE;
        };
    }

    /** The folder is trusted: what was refused runs, with the popup it came from. */
    private Effect resumed(AgentPopup.Resume resume, Optional<String> note) {
        agents = agents.withPopup(resume.back());
        note.ifPresent(this::noteInRun);
        return resume.again();
    }

    /** Enter goes on to the question with the agent under the cursor, kept for the session. Esc starts nothing. */
    private Effect choosingCommand(AgentPopup.Choosing choosing, Command command) {
        switch (command) {
            case MOVE_UP -> setAgentPopup(choosing.moved(-1));
            case MOVE_DOWN -> setAgentPopup(choosing.moved(1));
            case HOME -> setAgentPopup(choosing.moved(-FAR));
            case END -> setAgentPopup(choosing.moved(FAR));
            case OPEN -> {
                AgentPopup.Asking chosen = choosing.chosen();
                agents = agents.withChosen(chosen.kind());
                setAgentPopup(chosen);
            }
            case CLOSE_OVERLAY -> {
                if (choosing.editor().edit().text().isBlank() || choosing.discarding()) {
                    return leaveQuestion(choosing.editor().follows());
                }
                setAgentPopup(choosing.askingToDiscard());
            }
            default -> {}
        }
        return Effect.NONE;
    }

    /** Ctrl+O on a new question: the models of its agent, read once in the session, or again after a failure. */
    private Effect openModels(AgentPopup.Asking asking) {
        if (asking.follows().isPresent()) {
            setAgentPopup(asking.withNote(KEEPS_MODEL));
            return Effect.NONE;
        }
        AgentKind kind = asking.kind();
        setAgentPopup(AgentPopup.Models.of(asking.settled(), agents.models()));
        if (agents.models().listing(kind).filter(listing -> !listing.failed()).isPresent()) {
            return Effect.NONE;
        }
        long id = host.nextId();
        agents = agents.withModels(agents.models().asking(kind, id));
        return new Effect.ListModels(id, kind, asking.folder());
    }

    /** The models of an agent, empty when they could not be read: kept even if their popup closed meanwhile. */
    public void onAgentModels(long requestId, AgentKind kind, Optional<List<ModelChoice>> found) {
        agents = agents.withModels(agents.models().answered(kind, requestId, found));
    }

    /** Enter chooses the model for the next questions to its agent, Esc drops the filter, then goes back. */
    private Effect modelsCommand(AgentPopup.Models picking, Command command, int pageRows) {
        AgentModels models = agents.models();
        switch (command) {
            case MOVE_UP -> setAgentPopup(picking.moved(-1, models));
            case MOVE_DOWN -> setAgentPopup(picking.moved(1, models));
            case PAGE_UP -> setAgentPopup(picking.moved(-pageRows, models));
            case PAGE_DOWN -> setAgentPopup(picking.moved(pageRows, models));
            case HOME -> setAgentPopup(picking.moved(-FAR, models));
            case END -> setAgentPopup(picking.moved(FAR, models));
            case BACKSPACE -> setAgentPopup(picking.withFilter(host.erasedFrom(picking.filter())));
            case OPEN -> {
                List<Optional<ModelChoice>> rows = picking.rows(models);
                if (!rows.isEmpty()) {
                    agents = agents.withModels(models.choosing(picking.editor().kind(), rows.get(picking.cursor())));
                    setAgentPopup(picking.editor());
                }
            }
            case CLOSE_OVERLAY -> setAgentPopup(picking.filter().isEmpty() ? picking.editor() : picking.withFilter(""));
            default -> {}
        }
        return Effect.NONE;
    }

    /** The question's editor: Ctrl+S sends it, Tab switches the mode, Esc goes back to the agents or closes. */
    private Effect askingCommand(AgentPopup.Asking asking, Command command) {
        if (command == Command.NEXT_TAB || command == Command.PREVIOUS_TAB) {
            if (asking.switchable()) {
                setAgentPopup(asking.toggleMode());
            } else if (asking.follows().isPresent() && !asking.write()) {
                setAgentPopup(asking.withNote(STAYS_READ_ONLY));
            }
            return Effect.NONE;
        }
        if (command == Command.AGENT_MODEL) {
            return openModels(asking);
        }
        if (asking.onThread() && (command == Command.PAGE_UP || command == Command.PAGE_DOWN)) {
            return scrollThread(asking, command == Command.PAGE_DOWN);
        }
        int room = AgentView.agentTextWidth(host.width());
        TextEdit edit =
                edited(asking.edit(), command, room, Math.max(1, AgentView.agentEditorRows(asking, host.height()) - 1));
        if (edit != null) {
            setAgentPopup(asking.with(edit));
            return Effect.NONE;
        }
        return switch (command) {
            case SAVE -> {
                if (asking.onThread()) {
                    Optional<ThreadBrief.Read> read = ThreadBrief.of(agents, asking);
                    Optional<ThreadBrief> thread = read.flatMap(ThreadBrief.Read::brief);
                    if (thread.isEmpty()) {
                        boolean pending = read.filter(ThreadBrief.Read::pending).isPresent();
                        setAgentPopup(asking.withNote(pending ? THREAD_PENDING : THREAD_UNREAD));
                        yield Effect.NONE;
                    }
                    yield startAgent(asking, thread.map(ThreadBrief::text));
                }
                Optional<IssueScreen> issue = IssueBrief.screen(shown(), asking);
                if (issue.filter(IssueBrief::pending).isPresent()) {
                    setAgentPopup(asking.withNote(ISSUE_PENDING));
                    yield Effect.NONE;
                }
                if (PullBrief.pending(shown(), asking)) {
                    setAgentPopup(asking.withNote(PULL_PENDING));
                    yield Effect.NONE;
                }
                Optional<String> brief = issue.flatMap(IssueBrief::of)
                        .map(IssueBrief::text)
                        .or(() -> JobBrief.of(host.state(), asking).map(JobBrief::text))
                        .or(() -> PullBrief.of(shown(), asking).map(PullBrief::text));
                if (asking.edit().text().isBlank() && brief.isEmpty()) {
                    setAgentPopup(asking.withNote(
                            asking.onIssue()
                                    ? "The issue could not be read: type what to do"
                                    : asking.sumsUp()
                                            ? "The pull request could not be read: type a question"
                                            : "Type a question first"));
                    yield Effect.NONE;
                }
                yield startAgent(asking, brief);
            }
            case CLOSE_OVERLAY -> {
                if (asking.several()) {
                    setAgentPopup(AgentPopup.Choosing.of(asking.settled()));
                    yield readQuotas();
                }
                if (!asking.edit().text().isBlank() && !asking.discarding()) {
                    setAgentPopup(asking.askingToDiscard());
                    yield Effect.NONE;
                }
                yield leaveQuestion(asking.follows());
            }
            default -> Effect.NONE;
        };
    }

    /** Text typed or pasted while the question or the filter of the models is written; dropped at any other step. */
    Effect typeQuestion(String text) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Assignment draft && !draft.proposed()) {
            setAgentPopup(draft.editing(draft.edit().typed(text)));
            return Effect.NONE;
        }
        if (agents.popup().orElse(null) instanceof AgentPopup.Asking asking) {
            setAgentPopup(asking.with(asking.edit().typed(text)));
        } else if (agents.popup().orElse(null) instanceof AgentPopup.Models picking) {
            setAgentPopup(picking.withFilter(
                    host.typedInto(picking.filter(), TerminalText.clean(text).replaceAll("\\s+", " "))));
        }
        return Effect.NONE;
    }

    /**
     * Ctrl+S on the question: the run starts with its own id, and the popup follows it. The limit is checked again: runs
     * may have started from another popup while this one waited. The issue, the failed job or the pull request of {@code brief} goes after the
     * question, which may be empty then.
     */
    private Effect startAgent(AgentPopup.Asking asking, Optional<String> brief) {
        Optional<String> full = refused(asking);
        if (full.isPresent()) {
            setAgentPopup(asking.withNote(full.get()));
            return Effect.NONE;
        }
        long id = host.nextId();
        String question = asking.edit().text().strip();
        if (asking.follows().isPresent()) {
            AgentQuestion before = agents.run(asking.follows().get()).orElseThrow();
            if (before.tabbed()) {
                AgentQuestion next = before.sendingInTab(question, now());
                agents = agents.with(next);
                if (host.state().onAgents() && before.steerable()) {
                    closeAgentPopup();
                } else {
                    setAgentPopup(AgentPopup.Showing.of(next.id()));
                }
                return talk(next, Optional.of(question), false);
            }
            AgentQuestion next = before.followedUp(id, question, now());
            agents = agents.with(next);
            setAgentPopup(AgentPopup.Showing.of(next.id()));
            return new Effect.AskAgent(id, next.kind(), next.model(), next.folder(), next.session(), question + "\n");
        }
        if (question.isEmpty()) {
            question = asking.unwritten();
        }
        Optional<ModelChoice> model = agents.models().chosen(asking.kind());
        String added = brief.map(value -> "\n\n" + value).orElse("");
        String context = asking.delegation().map(AgentPopup.Delegation::context).orElse("");
        if (asking.delegation().isPresent()) {
            AgentPopup.Delegation plan = asking.delegation().get();
            if (!plan.context().isEmpty()) {
                String subject = asking.sumsUp()
                        ? PullBrief.named(asking.repo(), plan.context())
                        : asking.repo().fullName() + " " + plan.context()
                                + ThreadBrief.of(agents, asking)
                                        .flatMap(ThreadBrief.Read::brief)
                                        .map(thread -> " on " + thread.place())
                                        .orElse("");
                question = subject + "\n" + question;
            }
            if (asking.write()) {
                AgentTask task =
                        AgentTask.plan(asking.repo(), asking.folder(), asking.kind(), plan.context(), worktreeFolders);
                AgentQuestion run = AgentQuestion.task(id, task, question, question + added, now())
                        .using(model);
                agents = agents.started(run).withChosen(asking.kind());
                preparing = id;
                setAgentPopup(
                        new AgentPopup.Looking(id, task.repo(), task.folder(), Optional.of(id), Optional.empty()));
                return new Effect.PrepareTask(id, task);
            }
        }
        if (asking.inTab()) {
            String sent = prompt(asking.repo(), question + added);
            AgentQuestion run = AgentQuestion.inTab(
                            id, asking.repo(), asking.folder(), asking.kind(), question, sent, now())
                    .about(context)
                    .using(model);
            agents = agents.started(run).withChosen(asking.kind());
            setAgentPopup(AgentPopup.Showing.of(id));
            return talk(run, Optional.of(sent), false);
        }
        AgentQuestion run = AgentQuestion.asked(id, asking.repo(), asking.folder(), asking.kind(), question, now())
                .about(context)
                .using(model);
        agents = agents.started(run).withChosen(asking.kind());
        setAgentPopup(AgentPopup.Showing.of(id));
        String sent = asking.kind() == AgentKind.HERMES
                ? AgentQuestion.PROMPT_START + asking.repo().fullName()
                        + ". Use only the supplied text. Answer in Markdown.\n\nQuestion:\n" + question + added + "\n"
                : prompt(asking.repo(), question + added);
        return new Effect.AskAgent(id, asking.kind(), model, asking.folder(), Optional.empty(), sent);
    }

    /** Why the question typed cannot start now. A follow-up needs no new place in the list, but its conversation. */
    private Optional<String> refused(AgentPopup.Asking asking) {
        if (asking.follows().isEmpty()) {
            return agents.full();
        }
        return agents.run(asking.follows().get()).map(this::replyRefusal).orElse(Optional.of(NOT_CONTINUABLE));
    }

    private Optional<String> replyRefusal(AgentQuestion run) {
        if (run.steerable()) {
            return Optional.empty();
        }
        if (run.refusal().isPresent()) {
            return run.refusal();
        }
        if (run.needsYou()) {
            return Optional.of("The agent needs you. Press t to go to its tab");
        }
        if (run.tabbed() && run.running()) {
            return Optional.of("Wait for the tab to accept your message, or press t to go there");
        }
        if (!run.continuable()) {
            return Optional.of(run.running() ? NOT_STEERABLE : NOT_CONTINUABLE);
        }
        return agents.busy();
    }

    private static String notContinuable(AgentQuestion run) {
        return run.running() ? "Wait for the answer, or stop it with x" : NOT_CONTINUABLE;
    }

    /** The effect that takes a conversation to its tab: a message, the focus, or only its tab opened again. */
    private static Effect talk(AgentQuestion run, Optional<String> message, boolean focus) {
        return new Effect.TabAgent(
                new AgentSubject(run.repo(), run.runKind().context()),
                run.id(),
                run.kind(),
                run.model(),
                run.folder(),
                run.session(),
                run.inTab().flatMap(AgentQuestion.InTab::tab),
                message,
                tabTitle(run),
                focus);
    }

    /** The label of a conversation's tab in Herdr. */
    private static String tabTitle(AgentQuestion run) {
        return run.repo().name() + " " + run.kind().title();
    }

    /** What the agent gets on its standard input: the question, and the repository it is about. */
    static String prompt(RepoRef repo, String question) {
        return AgentQuestion.PROMPT_START + repo.fullName()
                + ", whose clone is the current folder. Read the files you need, and change nothing."
                + " Answer in Markdown.\n\nQuestion:\n" + question + "\n";
    }

    /**
     * A run: it scrolls, ] and [ choose a link and J lists them, x stops it, y copies the answer, R asks more in the same conversation, t opens it in the agent's
     * own interface once Enter confirmed, n asks another question about the same repository, ; shows it on the agents
     * screen, and Esc leaves it running.
     */
    private Effect showingCommand(AgentPopup.Showing showing, Command command, int pageRows) {
        Optional<AgentQuestion> shown = agents.run(showing.runId());
        if (shown.isEmpty()) {
            return closeAgentPopup();
        }
        AgentQuestion run = shown.get();
        if (showing.removal().isPresent()) {
            List<AgentQuestion> removal = List.of(showing.removal().get());
            if (command == Command.MARK && WorktreeChoice.offered(removal, showing.worktree())) {
                setAgentPopup(showing.withRemoval(
                        showing.removal(), showing.worktree().toggled()));
            }
            if (command == Command.CLOSE_OVERLAY || command == Command.OPEN) {
                setAgentPopup(showing.withRemoval(Optional.empty()));
                if (command == Command.OPEN) {
                    return removeAgents(removal, showing.worktree());
                }
            }
            return Effect.NONE;
        }
        if (showing.opening() == AgentPopup.Showing.Opening.PROPOSED) {
            return switch (command) {
                case OPEN -> {
                    setAgentPopup(showing.withOpening(AgentPopup.Showing.Opening.WAITING));
                    yield new Effect.OpenAgent(
                            run.id(), run.kind(), run.folder(), run.session().orElseThrow(), tabTitle(run));
                }
                case CLOSE_OVERLAY -> {
                    setAgentPopup(showing.withOpening(AgentPopup.Showing.Opening.NO));
                    yield Effect.NONE;
                }
                default -> Effect.NONE;
            };
        }
        if (showing.links().list().isPresent()) {
            return host.textLinksCommand(showing.links().list().get(), command, pageRows);
        }
        int visible = AgentView.agentVisibleRows(run, host.width(), host.height());
        OptionalInt step = scrollStep(command, Math.max(1, visible - 1));
        if (step.isPresent()) {
            int total = AgentAnswerText.rows(run, AgentView.agentTextWidth(host.width()))
                    .size();
            int last = Math.max(0, total - visible);
            int start = showing.following() ? last : Math.min(showing.scroll(), last);
            int next = Math.min(Math.max(start + step.getAsInt(), 0), last);
            setAgentPopup(showing.scrolled(next, next >= last));
            return Effect.NONE;
        }
        Optional<Effect> linked = conversationLinkCommand(showing, run, command, visible);
        if (linked.isPresent()) {
            return linked.get();
        }
        return switch (command) {
            case CLOSE_OVERLAY -> closeAgentPopup();
            case DELETE -> {
                if (showing.opening() == AgentPopup.Showing.Opening.WAITING) {
                    yield Effect.NONE;
                }
                Optional<Note> refusal = removalRefusal(run);
                if (refusal.isPresent()) {
                    yield noteInRun(refusal.get().text());
                }
                setAgentPopup(showing.left().withRemoval(Optional.of(run)));
                yield Effect.NONE;
            }
            case CLOSE -> {
                yield run.running() ? stopRun(run) : Effect.NONE;
            }
            // Two questions at once would split the conversation: while it opens in Herdr, it is not asked more here
            case REPLY, REFRESH ->
                showing.opening() == AgentPopup.Showing.Opening.WAITING ? Effect.NONE : followUp(run);
            case DRAFT -> {
                if (run.tabbed()) {
                    yield goToTab(run, showing);
                }
                if (showing.opening() == AgentPopup.Showing.Opening.WAITING) {
                    yield Effect.NONE;
                }
                if (!run.continuable()) {
                    yield noteInRun(notContinuable(run));
                }
                setAgentPopup(showing.left().withOpening(AgentPopup.Showing.Opening.PROPOSED));
                yield Effect.NONE;
            }
            case COPY_SHA -> {
                if (run.copied().isEmpty()) {
                    setAgentPopup(showing.withNote("Nothing to copy yet"));
                    yield Effect.NONE;
                }
                yield new Effect.Copy(run.copied(), "the answer");
            }
            case FORK -> newQuestion(run.repo(), cloneOf(run), "");
            case VIEW_DIFF, HISTORY -> {
                if (showing.opening() == AgentPopup.Showing.Opening.WAITING) {
                    yield Effect.NONE;
                }
                Optional<String> refusal = noWork(run);
                yield refusal.isPresent()
                        ? noteInRun(refusal.get())
                        : openWork(Optional.of(showing.left()), workTitle(run), run.folder(), command);
            }
            case SHOW_AGENTS -> {
                closeAgentPopup();
                yield agentsReachable() ? showAgents(Optional.of(run.id())) : Effect.NONE;
            }
            default -> Effect.NONE;
        };
    }

    /** Why {@code run} has no work to show, or nothing when it has. */
    private static Optional<String> noWork(AgentQuestion run) {
        if (run.task().isEmpty()) {
            return Optional.of("Read-only: this agent has no worktree and changes no file");
        }
        return run.hasWorktree() ? Optional.empty() : Optional.of("The worktree of this task is gone");
    }

    private static String workTitle(AgentQuestion run) {
        return run.task().orElseThrow().label() + " · " + run.repo().fullName();
    }

    /** v and l: the diff of a worktree, or its commits. Both come from one read, so Tab goes between them at once. */
    private Effect openWork(Optional<AgentPopup.Showing> back, String title, Path folder, Command command) {
        long id = host.nextId();
        setAgentPopup(AgentPopup.Work.loading(id, back, title, folder, command == Command.HISTORY));
        return new Effect.LoadTaskWork(id, folder);
    }

    /** v and l on a row of a list of agents: Esc comes back to it. */
    private Effect openRowWork(Command command) {
        stopTyping();
        AgentRow row = runs().selectedRow().orElse(null);
        Optional<String> refusal = switch (row) {
            case AgentQuestion run -> run.closing() ? Optional.of(TAB_CLOSING) : noWork(run);
            case ResumedRow _ -> Optional.empty();
            case CloudRow _ -> Optional.of("Copilot works on GitHub: it has no worktree here");
            case null -> Optional.empty();
        };
        if (row == null) {
            return Effect.NONE;
        }
        setAgentList(list().withCursor(Optional.of(row.id())).withNote(Optional.empty()));
        if (refusal.isPresent()) {
            return noted(refusal.get());
        }
        return switch (row) {
            case AgentQuestion run -> openWork(Optional.empty(), workTitle(run), run.folder(), command);
            case ResumedRow resumed ->
                openWork(
                        Optional.empty(),
                        resumed.place() + " · " + resumed.subject(),
                        resumed.agent().worktree(),
                        command);
            case CloudRow _ -> Effect.NONE;
        };
    }

    private Effect workCommand(AgentPopup.Work work, Command command, int pageRows) {
        PullPopup.Commits commits = work.commits();
        if (work.onCommits() && commits.diff().isPresent()) {
            return host.readDiff(
                    commits.diff().get(),
                    command,
                    diff -> setWork(work.with(commits.withDiff(Optional.of(diff)))),
                    () -> setWork(work.with(commits.withDiff(Optional.empty()))));
        }
        switch (command) {
            case NEXT_TAB, PREVIOUS_TAB -> {
                return setWork(work.showing(!work.onCommits()));
            }
            case HISTORY -> {
                return setWork(work.showing(true));
            }
            case VIEW_DIFF -> {
                return setWork(work.showing(false));
            }
            case REFRESH -> {
                long id = host.nextId();
                setWork(work.rereading(id));
                return new Effect.LoadTaskWork(id, work.folder());
            }
            default -> {}
        }
        if (!work.onCommits()) {
            return host.readDiff(work.diff(), command, diff -> setWork(work.with(diff)), () -> closeWork(work));
        }
        OptionalInt step = scrollStep(command, pageRows);
        if (step.isPresent()) {
            return setWork(work.with(commits.moved(step.getAsInt())));
        }
        return switch (command) {
            case OPEN ->
                commits.chosen()
                        .<Effect>map(commit -> {
                            long id = host.nextId();
                            setWork(work.with(commits.withDiff(Optional.of(PullPopup.Diff.loading(id, commit)))));
                            return new Effect.LoadLocalCommitDiff(id, work.folder(), commit.sha());
                        })
                        .orElse(Effect.NONE);
            case COPY_SHA -> AppModel.copySha(commits.chosen());
            case CLOSE_OVERLAY -> closeWork(work);
            default -> Effect.NONE;
        };
    }

    Effect setWork(AgentPopup.Work work) {
        setAgentPopup(work);
        return Effect.NONE;
    }

    /** Back to the conversation, where a run that ended meanwhile is seen now, or to the list. */
    private Effect closeWork(AgentPopup.Work work) {
        if (work.back().isEmpty()) {
            return closeAgentPopup();
        }
        agents.run(work.back().get().runId())
                .filter(run -> !run.running())
                .ifPresent(run -> agents = agents.with(run.withSeen()));
        setAgentPopup(work.back().get());
        return Effect.NONE;
    }

    /** What the task did, for the read that asked for it: read again, the cursors stay where they were. */
    public void onTaskWork(long requestId, TaskWork read) {
        updateWork(requestId, work -> {
            if (work.diff().files().isEmpty()) {
                return work.answered(read, work.diff().withFiles(read.files()));
            }
            int rows = DiffText.layout(read.files(), AppView.readerTextWidth(host.width()), false)
                    .rows()
                    .size();
            return work.answered(
                    read, work.diff().rereadAs(read.files(), AppView.diffRows(host.height(), work.diff()), rows));
        });
    }

    public void onTaskWorkFailure(long requestId, String message) {
        updateWork(requestId, work -> work.failed(message));
    }

    private void updateWork(long requestId, UnaryOperator<AgentPopup.Work> change) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Work work
                && work.diff().requestId() == requestId) {
            setAgentPopup(change.apply(work));
        }
    }

    /** Changes the diff of the commit open in the work of a task, when {@code which} picks it. */
    void updateCommitDiff(Predicate<PullPopup.Diff> which, UnaryOperator<PullPopup.Diff> change) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Work work) {
            setAgentPopup(work.with(AppModel.changed(work.commits(), which, change)));
        }
    }

    /**
     * The keys of the links of a conversation, as {@link #linkCommand} has them for the texts of a repository. Choosing
     * one stops the view from following the answer.
     */
    private Optional<Effect> conversationLinkCommand(
            AgentPopup.Showing showing, AgentQuestion run, Command command, int visible) {
        List<CommentText.Row> rows = AgentAnswerText.rows(run, AgentView.agentTextWidth(host.width()));
        List<CommentText.Link> links = CommentText.links(rows);
        Optional<CommentText.Link> chosen = showing.links().link(links);
        return switch (command) {
            case NEXT_LINK, PREVIOUS_LINK -> {
                if (!links.isEmpty()) {
                    int next = nextLink(command, showing.links().index(links), links.size());
                    int last = Math.max(0, rows.size() - visible);
                    int start = showing.following() ? last : Math.min(showing.scroll(), last);
                    setAgentPopup(showing.withLinks(showing.links().choosing(links, next))
                            .scrolled(inSight(links.get(next).row(), start, visible), false));
                }
                yield Optional.of(Effect.NONE);
            }
            case OPEN ->
                chosen.map(link -> TextLinks.Destination.parse(link.target())
                        .filter(target -> target.discussion() > 0)
                        .map(this::openDiscussionFromConversation)
                        .orElseGet(() -> conversationReference(run, link.target())
                                .map(this::askInConversation)
                                .orElse(Effect.NONE)));
            case OPEN_BROWSER -> chosen.map(link -> browse(link.target()));
            case CLOSE_OVERLAY ->
                chosen.map(link -> {
                    setAgentPopup(showing.withLinks(ConversationLinks.NONE));
                    return Effect.NONE;
                });
            case LINKED ->
                Optional.of(host.openTextLinks(
                        ConversationLinks.listed(run, agents, host.state().open(), host.width()), run.repo()));
            default -> Optional.empty();
        };
    }

    /** Whether {@code target} is what the conversation or the task is over: closing it shows it, and leaves Esc nothing to undo. */
    private boolean underConversation(ItemRef target) {
        return host.state().screen() == Screen.REPOSITORY
                && host.state().open() != null
                && host.state()
                        .open()
                        .repo()
                        .fullName()
                        .equalsIgnoreCase(target.repo().fullName())
                && host.state()
                        .open()
                        .work()
                        .detail()
                        .filter(detail -> detail.number() == target.number())
                        .isPresent();
    }

    private static Optional<ItemRef> conversationReference(AgentQuestion run, String url) {
        return CommentText.numbered(url)
                .flatMap(numbered -> RepoRef.parse(numbered.repo())
                        .map(repo -> new ItemRef(
                                repo.fullName().equalsIgnoreCase(run.repo().fullName()) ? run.repo() : repo,
                                numbered.number())));
    }

    /** Whether nothing asked over the conversation waits: a removal, or the way to the agent's own interface. */
    private static boolean linksTakeKeys(AgentPopup.Showing showing) {
        return showing.removal().isEmpty() && showing.opening() == AgentPopup.Showing.Opening.NO;
    }

    /** Asks GitHub whether {@code target} is an issue or a pull request: {@link #onReference} then opens it. */
    Effect askInConversation(ItemRef target) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Showing showing) || !linksTakeKeys(showing)) {
            return Effect.NONE;
        }
        if (showing.links()
                .asked()
                .filter(asked -> asked.target().equals(target))
                .isPresent()) {
            return Effect.NONE;
        }
        if (underConversation(target)) {
            return closeAgentPopup();
        }
        if (host.changeRunsInOpenRepo()) {
            return noteInRun(WAIT);
        }
        long id = host.nextId();
        setAgentPopup(showing.withLinks(showing.links().withAsked(Optional.of(new ConversationLinks.Asked(id, target))))
                .withNote("Opening " + conversationName(target)));
        return new Effect.ResolveReference(id, target.repo(), target.number());
    }

    /** The item the conversation on screen asked about as {@code requestId}, which it waits for no more. */
    Optional<ItemRef> answeredInConversation(long requestId) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Showing showing)) {
            return Optional.empty();
        }
        Optional<ItemRef> target = showing.links()
                .asked()
                .filter(asked -> asked.requestId() == requestId)
                .map(ConversationLinks.Asked::target);
        if (target.isPresent()) {
            setAgentPopup(showing.withLinks(showing.links().withAsked(Optional.empty())));
        }
        return target;
    }

    boolean updatedConversationList(long requestId, UnaryOperator<TextLinks> change) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Showing showing)) {
            return false;
        }
        Optional<TextLinks> list = showing.links().list().filter(shown -> shown.requestId() == requestId);
        list.ifPresent(
                shown -> setAgentPopup(showing.withLinks(showing.links().withList(Optional.of(change.apply(shown))))));
        return list.isPresent();
    }

    /** {@code #12} for an item of the run's repository, {@code owner/name#12} for another. */
    String conversationName(ItemRef target) {
        boolean own = agents.popup().orElse(null) instanceof AgentPopup.Showing showing
                && agents.run(showing.runId())
                        .filter(run -> run.repo().equals(target.repo()))
                        .isPresent();
        return (own ? "" : target.repo().fullName()) + "#" + target.number();
    }

    Effect openDiscussionFromConversation(TextLinks.Destination target) {
        return openFromConversation(
                new ItemRef(target.repo(), target.discussion()), WorkItem.Kind.DISCUSSION, target.focus());
    }

    /**
     * Opens an item the conversation links to, whatever the screen under the popup. That screen, the repository open and
     * the popup are kept with the item, and Esc brings them back.
     */
    Effect openFromConversation(ItemRef target, WorkItem.Kind kind) {
        return openFromConversation(target, kind, Optional.empty());
    }

    private Effect openFromConversation(ItemRef target, WorkItem.Kind kind, Optional<String> focus) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Showing showing) || !linksTakeKeys(showing)) {
            return Effect.NONE;
        }
        if (underConversation(target)) {
            return closeAgentPopup();
        }
        // Another repository would drop the answer of the change that runs
        if (host.changeRunsInOpenRepo()) {
            return noteInRun(WAIT);
        }
        Optional<OpenRepo> left = Optional.ofNullable(host.state().open());
        Optional<OpenRepo> same = left.filter(
                open -> open.repo().fullName().equalsIgnoreCase(target.repo().fullName()));
        OpenRepo open = same.map(AgentModel::cleared)
                .orElseGet(() -> OpenRepo.of(target.repo(), clone(target, showing), cloneRoot));
        RepoWork work = switch (kind) {
            case PULL_REQUEST ->
                open.work()
                        .withSection(Section.PULLS)
                        .withPull(Optional.of(PullScreen.opening(target.number(), false)));
            case ISSUE ->
                open.work()
                        .withSection(Section.ISSUES)
                        .withIssue(Optional.of(IssueScreen.opening(target.number(), false)));
            case DISCUSSION ->
                open.work()
                        .withSection(Section.DISCUSSIONS)
                        .withDiscussion(Optional.of(DiscussionScreen.linked(host.nextId(), target.number())
                                .focusing(focus)));
        };
        work = work.withConversation(new ConversationBack(
                host.state().screen(), host.state().home(), left, agents.list().back(), showing.left()));
        host.showScreen(
                Screen.REPOSITORY,
                host.state().screen() == Screen.REPOSITORY
                        ? host.state().home()
                        : host.state().screen(),
                open.withWork(work));
        closeAgentPopup();
        if (same.isEmpty()) {
            // It also asks GitHub for the item, since the work now holds it
            return host.reloadRepo();
        }
        if (work.discussion().isPresent()) {
            return new Effect.LoadDiscussion(work.discussion().get().requestId(), open.repo(), target.number());
        }
        return host.loadItem();
    }

    /** The repository with nothing over its lists: what was there waits with the conversation. */
    private static OpenRepo cleared(OpenRepo open) {
        RepoWork work = open.work();
        return open.withProposed(Optional.empty())
                .withNote(Optional.empty())
                .withWork(work.withPopup(Optional.empty())
                        .withPull(Optional.empty())
                        .withIssue(Optional.empty())
                        .withReadme(work.readme().withFocus(false))
                        .withBulk(
                                work.bulk().proposed().isPresent() ? work.bulk().escaped() : work.bulk()));
    }

    /** The clone of the item's repository: for the run's own, the folder it was asked in when the scan missed it. */
    private Optional<Path> clone(ItemRef target, AgentPopup.Showing showing) {
        return host.localClone(target.repo())
                .or(() -> agents.run(showing.runId())
                        .filter(run -> run.repo().equals(target.repo()))
                        .map(AgentModel::cloneOf));
    }

    /** Esc on the item: the screen the conversation was over comes back, and the conversation as it was left. */
    Effect backToConversation(ConversationBack back) {
        host.showScreen(back.screen(), back.home(), back.open().orElse(null));
        setScreenList(agents.list().withBack(back.list()));
        agents.run(back.showing().runId()).filter(run -> !run.closing()).ifPresent(run -> {
            showRun(run);
            setAgentPopup(back.showing());
        });
        // Its answers were dropped meanwhile. Under the agents screen it is read too, since Esc there shows it
        boolean shown = back.open().isPresent()
                && (back.screen() == Screen.REPOSITORY
                        || back.screen() == Screen.AGENTS
                                && back.list().target(back.open().map(OpenRepo::repo)) == Screen.REPOSITORY);
        if (!shown) {
            return Effect.NONE;
        }
        Effect reload = host.reloadRepo();
        return Effect.all(reload, host.backTo(host.state().open().work().popup()));
    }

    /**
     * {@code t} on a conversation in a tab: the focus goes to its tab, gh-luna stays as it is. A tab the user closed
     * opens again on the conversation first, read-only as before.
     */
    private Effect goToTab(AgentQuestion run, AgentPopup.Showing showing) {
        if (run.task().isPresent() && !run.tabOpen()) {
            return noteInRun("No verified task tab");
        }
        if (run.closing()) {
            return noteInRun(TAB_CLOSING);
        }
        if (run.inTab().orElseThrow().opening()) {
            return noteInRun("Its Herdr tab is opening: t goes there once it is open");
        }
        // Its tab never opened: there is no conversation to go to
        if (!run.tabOpen() && run.session().isEmpty()) {
            return noteInRun(NOT_CONTINUABLE);
        }
        setAgentPopup(showing.withNote(run.tabOpen() ? GOING_TO_TAB : REOPENING_TAB));
        if (!run.tabOpen()) {
            agents = agents.with(run.reopening(now()));
        }
        return talk(run, Optional.empty(), true);
    }

    /** What the popup that asked needs: a question can be typed, or the folder must be trusted first. */
    public Effect onAgentsFound(long requestId, AgentLookup lookup) {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Looking looking) || looking.requestId() != requestId) {
            return Effect.NONE;
        }
        if (lookup.git().isPresent()) {
            TrustNeeded git = lookup.git().get();
            setAgentPopup(new AgentPopup.TrustingGit(
                    requestId,
                    git.folder(),
                    git.message(),
                    looking.follows(),
                    false,
                    new AgentPopup.Resume(
                            Optional.of(looking), new Effect.FindAgents(requestId, looking.folder()), git.message())));
            return Effect.NONE;
        }
        if (lookup.refusal().isPresent()
                || lookup.inspection().isEmpty()
                || lookup.installed().isEmpty()) {
            setAgentPopup(new AgentPopup.Refused(lookup.refusal().orElse("No coding agent found"), looking.follows()));
            return Effect.NONE;
        }
        // Those that say what is left of their plan come first, in their usual order
        List<AgentKind> installed = lookup.installed().stream()
                .sorted(Comparator.comparing(kind -> !kind.hasQuota()))
                .toList();
        if (looking.follows().isPresent()) {
            Optional<AgentQuestion> run = agents.run(looking.follows().get());
            if (run.isEmpty() || !installed.contains(run.get().kind())) {
                setAgentPopup(new AgentPopup.Refused(
                        run.map(gone -> gone.kind().title() + " is not installed any more")
                                .orElse(NOT_CONTINUABLE),
                        run.map(AgentQuestion::id)));
                return Effect.NONE;
            }
            installed = List.of(run.get().kind());
        }
        // A conversation stays where it began: in its tab, or hidden
        boolean tabs = looking.follows()
                .flatMap(agents::run)
                .map(AgentQuestion::tabbed)
                .orElse(lookup.tabs());
        AgentTrust.Inspection seen = lookup.inspection().get();
        AgentPopup.Trusting trusting = new AgentPopup.Trusting(
                requestId,
                looking.repo(),
                seen,
                installed,
                looking.follows(),
                false,
                tabs,
                looking.context(),
                Optional.empty());
        setAgentPopup(seen.trusted() ? asking(trusting, gitUnsaved) : trusting);
        return readQuotas();
    }

    /** The folder is trusted: an answer that could not be kept still counts for this session, and the popup says so. */
    public Effect onAgentFolderTrusted(long requestId, Optional<String> unsaved) {
        Optional<String> note = unsaved.map(why -> "Trusted for this session only, not saved: "
                + TerminalText.clean(why).strip());
        if (agents.popup().orElse(null) instanceof AgentPopup.TrustingGit git && git.requestId() == requestId) {
            gitUnsaved = note;
            return resumed(git.resume(), note);
        }
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Trusting trusting)
                || trusting.requestId() != requestId) {
            return Effect.NONE;
        }
        if (trusting.resume().isPresent()) {
            return resumed(trusting.resume().get(), note);
        }
        if (requestId == preparing) {
            return launchTask(agents.run(requestId).orElseThrow());
        }
        setAgentPopup(asking(trusting, note.or(() -> gitUnsaved)));
        return readQuotas();
    }

    /** Reads what is left of the plans of the agents listed, once their list is open; nothing on another popup. */
    private Effect readQuotas() {
        if (!(agents.popup().orElse(null) instanceof AgentPopup.Choosing choosing)) {
            return Effect.NONE;
        }
        List<AgentKind> kinds =
                choosing.choices().stream().filter(AgentKind::hasQuota).toList();
        if (kinds.isEmpty()) {
            return Effect.NONE;
        }
        long id = host.nextId();
        agents = agents.withQuotas(agents.quotas().asking(id));
        return new Effect.ReadQuotas(id, kinds, choosing.editor().folder());
    }

    /** What is left of an agent's plan: kept even if the list closed meanwhile. */
    public void onAgentQuota(long requestId, AgentKind kind, Quota quota) {
        agents = agents.withQuotas(agents.quotas().answered(requestId, kind, quota));
    }

    /**
     * The question, or first the choice of the agent when several are installed: on the one chosen earlier in the
     * session when it is still installed, else on the first one found.
     */
    private AgentPopup asking(AgentPopup.Trusting trusted, Optional<String> note) {
        List<AgentKind> installed = trusted.installed();
        AgentKind kind = agents.chosen().filter(installed::contains).orElse(installed.getFirst());
        AgentPopup.Asking question = AgentPopup.Asking.of(
                trusted.repo(), trusted.seen().folder(), installed, kind, trusted.follows(), note, trusted.tabs());
        AgentPopup.Asking editor = trusted.context()
                .map(context -> question.delegate(AgentPopup.Delegation.of(context, trusted.tabs())))
                .orElse(question);
        if (editor.several()) {
            return AgentPopup.Choosing.of(editor);
        }
        Optional<AgentQuestion> run = trusted.follows().flatMap(agents::run);
        AgentPopup.Asking reply = run.flatMap(AgentQuestion::task)
                .map(task -> editor.delegate(new AgentPopup.Delegation(true, task.context())))
                .orElse(editor);
        return run.filter(before -> !before.draft().isEmpty())
                .map(before -> reply.with(TextEdit.of("").typed(before.draft()))
                        .withNote(note.orElse(before.draftMayHaveArrived() ? MAY_HAVE_ARRIVED : NOT_SENT)))
                .orElse(reply);
    }

    /**
     * The conversation is open in Herdr, whose tab has the focus, or it is not and the reason shows: over the answer, or
     * on the agents screen when the popup was closed meanwhile.
     */
    public Effect onAgentOpened(long runId, Optional<String> failure) {
        String said = failure.map(why -> TerminalText.clean(why).strip()).orElse("");
        if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing
                && showing.runId() == runId
                && showing.opening() == AgentPopup.Showing.Opening.WAITING) {
            setAgentPopup(
                    failure.isPresent()
                            ? new AgentPopup.Refused(said, Optional.of(runId))
                            : showing.withOpening(AgentPopup.Showing.Opening.NO)
                                    .withNote("Open in Herdr: what is said there does not show here · t goes to it"));
        } else if (failure.isPresent()) {
            sayOf(runId, Note.refused(said));
        }
        return Effect.NONE;
    }

    /**
     * Events of a question, grouped. Matched by its turn alone: the run may be behind the popup, or the user on another
     * screen. A question that ended, by itself or stopped, or that a follow-up replaced, takes nothing more.
     */
    public Effect onAgentEvents(long runId, List<AgentEvent> events) {
        agents.asking(runId).ifPresent(run -> updateRun(run.with(events, now())));
        return rereadCheckout(agents.asking(runId).map(AgentQuestion::id).orElse(0L));
    }

    /** Nothing ran: the reason shows where the answer would have. */
    public Effect onAgentNotStarted(long runId, String message) {
        agents.asking(runId).ifPresent(run -> updateRun(run.notStarted(message, now())));
        return Effect.NONE;
    }

    /** The conversation's tab: matched by run id, since a conversation in a tab is one whatever its turns. */
    private Optional<AgentQuestion> tabbed(long runId) {
        return agents.run(runId).filter(AgentQuestion::tabbed);
    }

    /** The worktree of a write task is there: it launches, unless its agent files must be asked about first. */
    public Effect onPrepared(long id, AgentTrust.Inspection seen) {
        if (id != preparing
                || !(agents.popup().orElse(null) instanceof AgentPopup.Looking looking)
                || looking.requestId() != id) {
            return Effect.NONE;
        }
        AgentQuestion run = agents.run(id).orElseThrow();
        if (!seen.folder().equals(run.folder())) {
            return taskFailed(id, "Task folder changed");
        }
        // The clone's trust came with it: only agent files the user has not seen there are asked about
        if (seen.trusted()) {
            return launchTask(run);
        }
        setAgentPopup(new AgentPopup.Trusting(
                id,
                run.repo(),
                seen,
                List.of(run.kind()),
                Optional.of(id),
                false,
                true,
                Optional.empty(),
                Optional.empty()));
        return Effect.NONE;
    }

    private Effect launchTask(AgentQuestion run) {
        preparing = 0;
        setAgentPopup(AgentPopup.Showing.of(run.id()));
        return new Effect.LaunchTask(run.id(), run.task().orElseThrow(), run.model());
    }

    /** A write task whose worktree could not be made, or whose agent did not start. */
    public Effect taskFailed(long id, String reason) {
        if (preparing == id) {
            preparing = 0;
            setAgentPopup(AgentPopup.Showing.of(id));
        }
        return onTabFailed(id, reason + " · Check branch and folder on the agents screen before cleanup");
    }

    /** The agent of a write task runs in its tab: its first message goes, unless {@code x} dropped it meanwhile. */
    public Effect onLaunched(long id, Agents.Opened opened) {
        tabbed(id).ifPresent(run -> updateRun(run.tabOpened(opened.tab(), opened.session(), opened.ready(), now())));
        AgentQuestion run = agents.run(id).orElseThrow();
        return Effect.all(
                talk(run, run.inTab().orElseThrow().waiting().map(AgentQuestion.Pending::text), false),
                readCheckouts());
    }

    /** Take up newly discovered tabs once, even when two instances have them open. */
    public Effect recovered(long requestId, List<AgentTasks.Recovered> saved) {
        if (agents.list().checkId() != requestId) {
            return Effect.NONE;
        }
        List<Effect> watches = new ArrayList<>();
        for (AgentTasks.Recovered item : saved) {
            // Herdr can list a new question before its opening watch has given us the pane id.
            if (!item.write()
                    && agents.runs().stream()
                            .anyMatch(run -> run.kind() == item.task().kind()
                                    && run.folder().equals(item.task().source())
                                    && run.inTab()
                                            .filter(AgentQuestion.InTab::opening)
                                            .isPresent())) continue;
            Optional<AgentQuestion> existing = agents.runs().stream()
                    .filter(run -> item.write()
                            ? run.task().equals(Optional.of(item.task()))
                            : run.inTab()
                                    .flatMap(AgentQuestion.InTab::tab)
                                    .filter(tab -> alreadyWatching(tab, item.tab()))
                                    .isPresent())
                    .findFirst();
            if (existing.isPresent()
                    && (existing.get().tabOpen() || !existing.get().removable())) continue;
            long id = existing.map(AgentQuestion::id).orElseGet(host::nextId);
            AgentQuestion run = AgentQuestion.recovered(id, item, now());
            agents = existing.isPresent() ? agents.with(run) : agents.started(run);
            watches.add(talk(run, Optional.empty(), false));
        }
        watches.add(readCheckouts());
        return Effect.all(watches);
    }

    /**
     * The agents the user resumed in the worktrees of Write tasks, looked at again while there are any. A row keeps its id
     * while its pane is there.
     *
     * @param found empty when Herdr did not answer: the rows stay
     */
    public Effect onResumed(long requestId, Optional<List<ResumedAgent>> found) {
        if (requestId != resumedRead) {
            return Effect.NONE;
        }
        if (found.isPresent()) {
            List<ResumedRow> rows = found.get().stream()
                    .filter(agent -> !watched(agent.pane()))
                    .map(agent -> new ResumedRow(
                            agents.resumed().stream()
                                    .filter(row -> row.agent().pane().same(agent.pane()))
                                    .map(ResumedRow::id)
                                    .findFirst()
                                    .orElseGet(host::nextId),
                            agent))
                    .toList();
            pinCursors();
            Set<Long> gone =
                    agents.resumed().stream().map(ResumedRow::id).collect(Collectors.toCollection(HashSet::new));
            rows.forEach(row -> gone.remove(row.id()));
            if (!gone.isEmpty()) {
                leaving(gone);
            }
            agents = agents.withResumed(rows);
        }
        return agents.resumed().isEmpty() ? Effect.NONE : new Effect.ReadResumed(requestId, RESUMED_POLL);
    }

    /** Whether {@code pane} is the tab of a run listed already, whose identity could not be read this time. */
    private boolean watched(ResumedAgent.Pane pane) {
        return agents.runs().stream()
                .filter(AgentQuestion::tabOpen)
                .flatMap(run -> run.inTab().flatMap(AgentQuestion.InTab::tab).stream())
                .anyMatch(tab -> tab.pane().equals(pane.id()) && tab.terminal().equals(pane.terminal()));
    }

    /** The focus is on the agent the user resumed, or why it is not. */
    public Effect onResumedFocused(long rowId, Optional<String> failure) {
        if (failure.isPresent()
                && agents.resumed().stream().anyMatch(row -> row.id() == rowId)
                && host.state().onAgents()) {
            return noted("Could not go to this agent: "
                    + TerminalText.clean(failure.get()).strip());
        }
        return Effect.NONE;
    }

    /** Enter goes to the agent. The keys that act on a run say why they do not here. */
    private Optional<Effect> resumedCommand(ResumedRow row, Command command) {
        return switch (command) {
            case OPEN -> Optional.of(openAnswer());
            case DELETE -> list().marked().isEmpty() ? Optional.of(refused(row)) : Optional.empty();
            case CLOSE, REPLY, MARK, LINKED, COPY_SHA -> Optional.of(refused(row));
            default -> Optional.empty();
        };
    }

    private Effect refused(ResumedRow row) {
        stopTyping();
        setAgentList(list().withCursor(Optional.of(row.id())));
        return noted(RESUMED_READ_ONLY);
    }

    /**
     * A refresh can see the new thread and owner before the watch reports them, or answer late with the pending tab.
     * Only the watch adopts them.
     */
    private static boolean alreadyWatching(Tab watched, Tab found) {
        return watched.equals(found)
                || (watched.awaitingThread() || found.awaitingThread())
                        && watched.pane().equals(found.pane())
                        && watched.terminal().equals(found.terminal())
                        && watched.name().equals(found.name());
    }

    /** Finish removing a task from this instance. */
    public Effect onCleaned(long id, Optional<String> error) {
        agents.run(id).filter(AgentQuestion::closing).ifPresent(run -> {
            if (error.isPresent()) {
                agents = agents.with(run.closingTab(false));
                agentFailure(id, error.get());
            } else {
                dropRecovery();
                removeRun(
                        run,
                        "Removed task." + (run.tabOpen() ? " Check Herdr tab." : "")
                                + (run.hasWorktree() ? " Worktree kept in Y" : " Its worktree was gone already"));
            }
            countCleanup(id, error.isEmpty());
        });
        return Effect.NONE;
    }

    /** The worktree of a task went with its tab, or it holds uncommitted work, which is asked about once more. */
    public Effect onTaskRemoved(long id, AgentTasks.Removal removal) {
        Optional<AgentQuestion> named = agents.run(id).filter(AgentQuestion::closing);
        if (named.isEmpty()) {
            return Effect.NONE;
        }
        AgentQuestion run = named.get();
        switch (removal) {
            case AgentTasks.Removal.Removed _ -> {
                dropRecovery();
                removeRun(
                        run,
                        "Removed task and its worktree. Branch "
                                + run.task().orElseThrow().branch() + " stays");
                countCleanup(id, true);
            }
            case AgentTasks.Removal.Uncommitted work -> {
                if (cleanup.filter(batch -> batch.waiting().contains(id)).isPresent()) {
                    return keepTask(run, "");
                }
                AgentQuestion kept = run.closingTab(false);
                agents = agents.with(kept);
                WorktreeChoice choice = WorktreeChoice.discarding(work.files());
                if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing && showing.runId() == id) {
                    setAgentPopup(showing.withNote("Its worktree holds uncommitted work")
                            .withRemoval(Optional.of(kept), choice));
                } else if (listed(run)
                        && agents.popup().isEmpty()
                        && list().proposed().isEmpty()
                        && !list().typing()) {
                    setAgentList(list().withNote(Optional.empty())
                            .withProposed(Optional.of(
                                    new AgentList.Proposal(AgentList.Change.REMOVE, id, List.of(kept), choice))));
                } else {
                    agentFailure(id, "The worktree holds uncommitted work, so the task stays: Delete asks again");
                }
            }
        }
        return Effect.NONE;
    }

    /** The worktree of a task stays, and its row with it. */
    public Effect onTaskKept(long id, String reason) {
        return agents.run(id)
                .filter(AgentQuestion::closing)
                .map(run -> keepTask(run, TerminalText.clean(reason).strip()))
                .orElse(Effect.NONE);
    }

    private Effect keepTask(AgentQuestion run, String reason) {
        agents = agents.with(run.closingTab(false));
        Optional<AgentCleanup> batch =
                cleanup.filter(progress -> progress.waiting().contains(run.id()));
        if (batch.isEmpty()) {
            agentFailure(run.id(), "Worktree not removed: " + reason);
            return Effect.NONE;
        }
        AgentCleanup progress = batch.get();
        Set<Long> left = new HashSet<>(progress.waiting());
        left.remove(run.id());
        reportCleanup(new AgentCleanup(
                progress.repo(), left, progress.removed(), progress.skipped(), progress.failed(), progress.kept() + 1));
        return Effect.NONE;
    }

    /** The worktree of a task was removed outside its row, which stays and says so. */
    public Effect onWorktreeGone(long id) {
        agents.run(id).filter(AgentQuestion::hasWorktree).ifPresent(run -> updateRun(run.withWorktreeGone()));
        return Effect.NONE;
    }

    /** Its tab is open, beside gh-luna, with the agent's id of the conversation. */
    public Effect onTabOpened(long runId, Agents.Opened opened) {
        tabbed(runId).ifPresent(run -> updateRun(run.tabOpened(opened.tab(), opened.session(), opened.ready(), now())));
        return rereadCheckout(runId);
    }

    /** Its tab did not open, or a message could not go: the reason shows, and nothing more is sent. */
    public Effect onTabFailed(long runId, String message) {
        clearTabNote(runId);
        tabbed(runId).ifPresent(run -> updateRun(run.tabFailed(TerminalText.clean(message), now())));
        return Effect.NONE;
    }

    /** Herdr says the agent waits for the user, or not, or that its tab is gone. */
    public Effect onTabState(long runId, Tab.State state, boolean working) {
        if (state == Tab.State.GONE) {
            clearTabNote(runId);
        }
        tabbed(runId).ifPresent(run -> updateRun(run.tabState(state, working, now())));
        return rereadCheckout(runId);
    }

    /** A message went, and Herdr {@code accepted} it or did not say. One already in the record changes nothing. */
    public Effect onTabSubmitted(long runId, String message, boolean accepted) {
        tabbed(runId).ifPresent(run -> updateRun(run.submitted(message, accepted, now())));
        return Effect.NONE;
    }

    /** The agent is idle since {@code message} went: unless its record showed it, nobody knows whether it arrived. */
    public Effect onTabSettled(long runId, String message) {
        tabbed(runId).filter(run -> run.awaits(message)).ifPresent(run -> updateRun(run.unrecorded(now())));
        return Effect.NONE;
    }

    /** The agent's own record changed: the conversation shows as it holds it, the messages typed in the tab included. */
    public Effect onAgentRecorded(long runId, Conversation conversation) {
        tabbed(runId).ifPresent(run -> updateRun(run.recorded(conversation, now())));
        return rereadCheckout(runId);
    }

    /** {@code t}: the focus is in the tab, or why it is not. */
    public Effect onTabFocused(long runId, Optional<String> failure) {
        if (failure.isEmpty()) {
            clearTabNote(runId);
            return Effect.NONE;
        }
        agentFailure(runId, TerminalText.clean(failure.get()).strip());
        return Effect.NONE;
    }

    private void agentFailure(long runId, String said) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing && showing.runId() == runId) {
            setAgentPopup(showing.withNote(said));
        } else {
            sayOf(runId, Note.refused(said));
        }
    }

    /** Failed tasks may be forgotten even when their pane could not be verified. */
    public Effect onTabClosed(long runId, Optional<String> failure) {
        Optional<AgentQuestion> named = agents.run(runId).filter(AgentQuestion::closing);
        if (named.isEmpty()) {
            return Effect.NONE;
        }
        AgentQuestion run = named.get();
        if (run.task().isPresent() && (failure.isEmpty() || run.status() == AgentQuestion.Status.FAILED)) {
            if (failure.isEmpty()) {
                agents = agents.with(run.tabState(Tab.State.GONE, false, now()));
            }
            return new Effect.CleanTask(run.id(), run.task().get());
        }
        if (failure.isPresent()) {
            agents = agents.with(run.closingTab(false));
            String reason = TerminalText.clean(failure.get()).strip();
            sayOf(runId, Note.refused("Its Herdr tab did not close, so the run stays: " + reason));
            if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing && showing.runId() == runId) {
                setAgentPopup(showing.withNote("Tab stayed open: " + reason));
            }
        } else {
            dropRecovery();
            removeRun(run, "Removed the conversation about " + run.subject() + " and closed its Herdr tab");
        }
        countCleanup(runId, failure.isEmpty());
        return Effect.NONE;
    }

    /** One run of the removal under way is settled: gone, or left with its row. */
    private void countCleanup(long runId, boolean removed) {
        cleanup.filter(batch -> batch.waiting().contains(runId)).ifPresent(batch -> {
            Set<Long> left = new HashSet<>(batch.waiting());
            left.remove(runId);
            reportCleanup(new AgentCleanup(
                    batch.repo(),
                    Set.copyOf(left),
                    batch.removed() + (removed ? 1 : 0),
                    batch.skipped(),
                    batch.failed() + (removed ? 0 : 1),
                    batch.kept()));
        });
    }

    private void reportCleanup(AgentCleanup progress) {
        cleanup = progress.waiting().isEmpty() ? Optional.empty() : Optional.of(progress);
        say(progress.repo(), progress.summary());
        if (cleanupAfterMerge && cleanup.isEmpty()) {
            cleanupAfterMerge = false;
            host.sessionsCleanedUp(progress.onPull());
        }
    }

    /**
     * The sessions of a merged pull request that {@code Delete} would remove now: those asked about it, and the Write
     * task whose branch it is. One about an issue it closes is not its own, so it is left out.
     */
    List<AgentQuestion> removableSessions(RepoRef repo, PullRequest pull) {
        return cleanup.isPresent()
                ? List.of()
                : agents
                        .sessions(new ItemRef(repo, pull.number()), Optional.of(AgentState.Head.of(pull)), List.of())
                        .stream()
                        .filter(AgentQuestion::removable)
                        .toList();
    }

    /** Removes {@code sessions} as the agents screen does, once confirmed right after a merge. */
    Effect removeAfterMerge(List<AgentQuestion> sessions, boolean worktrees) {
        if (cleanup.isPresent()) {
            host.sessionsCleanedUp(Note.refused("Other agent sessions are being removed: try again from ;"));
            return Effect.NONE;
        }
        cleanupAfterMerge = true;
        return removeAgents(sessions, worktrees ? WorktreeChoice.KEEP.toggled() : WorktreeChoice.KEEP);
    }

    /**
     * A run that ends in the popup, or while the agents screen lists it, was seen: the row above the status bar does not
     * announce it. A stop waiting for Enter on a run that ended meanwhile goes, and the screen says it ended first.
     */
    private void updateRun(AgentQuestion run) {
        Optional<AgentPopup.Showing> answer = agents.popup()
                .filter(AgentPopup.Showing.class::isInstance)
                .map(AgentPopup.Showing.class::cast)
                .filter(showing -> showing.runId() == run.id());
        // Why a key was refused holds while the run stands as it did: x stops it first, or the agent needs you
        if (answer.filter(showing -> showing.note().isPresent()
                                && showing.links().asked().isEmpty())
                        .isPresent()
                && agents.run(run.id())
                        .filter(before -> before.running() != run.running() || before.needsYou() != run.needsYou())
                        .isPresent()) {
            setAgentPopup(answer.get().withoutNote());
        }
        // The answer alone becomes a conversation: what is read, and the match the search is on, stay where they are
        if (answer.isPresent()
                && !run.earlier().isEmpty()
                && agents.run(run.id())
                        .filter(before -> before.earlier().isEmpty())
                        .isPresent()) {
            AgentPopup.Showing showing = (AgentPopup.Showing) agents.popup().orElseThrow();
            List<CommentText.Row> question = AgentAnswerText.question(
                    run.earlier().getFirst().question(), AgentView.agentTextWidth(host.width()));
            setAgentPopup(showing.pushedDown(
                    question.size(),
                    TextSearch.matches(question, showing.search().keyword()).size()));
        }
        boolean shown = listed(run) || answer.isPresent();
        agents = agents.with(shown && !run.running() ? run.withSeen() : run);
        AgentList list = list();
        if (!run.running()
                && list.proposed()
                        .filter(proposal -> proposal.change() == AgentList.Change.STOP && proposal.runId() == run.id())
                        .isPresent()) {
            setAgentList(list.withProposed(Optional.empty()).withNote(Optional.of(endedFirst(run))));
        }
    }

    private static Note endedFirst(AgentQuestion run) {
        return Note.info(run.kind().title() + " ended before it was stopped: nothing to stop");
    }

    // Agents screen

    void setAgentList(AgentList list) {
        agents = agents.withList(host.state().agentsTab(), list);
    }

    private void setScreenList(AgentList list) {
        agents = agents.withList(list);
    }

    /** Changes the agents screen's list and that of every tab. */
    private void eachList(Function<AgentRuns, AgentList> change) {
        for (AgentRuns each : agents.lists()) {
            agents = agents.withList(each.repo(), change.apply(agents.within(each.repo())));
        }
    }

    /**
     * Whether {@code ;} may leave the screen on view: not under the help, a dialog or a question that waits, which
     * would be drawn over the agents screen or lost. Nor under a popup that can hold what the user chose or typed and
     * did not send: one over a pull request or an issue, a form or a picker of the repository, the bulk labels. {@code g}
     * from the agents screen could open another repository and drop it. A popup of the repository that only reads stays
     * with it, for Esc to come back to.
     */
    boolean agentsReachable() {
        return host.state().screen() != Screen.AGENTS
                && (host.state().agentsTab().isEmpty() || list().proposed().isEmpty())
                && host.state().detailPopup().isEmpty()
                && host.state().repoPopup().filter(popup -> !popup.readOnly()).isEmpty()
                && host.state().bulkLabels().isEmpty()
                && !host.state().helpVisible()
                && host.state().doctor().isEmpty()
                && !host.state().quitAsked()
                && host.state().repoAction().isEmpty()
                && host.state().upstream().isEmpty()
                && host.state().sortMenu().isEmpty()
                && host.state().reader().isEmpty()
                && !(host.state().screen() == Screen.FEED
                        && host.state().feed().choosing().isPresent())
                && !host.state().choosingContext()
                && !(host.state().screen() == Screen.PICKER
                        && host.state().picker().context().open());
    }

    /**
     * {@code ;}, or Tab: the agents screen over the screen on view, which Esc goes back to. The
     * cursor goes to {@code runId}, or to the run the row above the status bar announced; every run that ended then
     * counts as seen. The backend and the agents are looked for again, so the screen can say why none can start.
     */
    Effect showAgents(Optional<Long> runId) {
        AgentList list = agents.list();
        // Back from a run's repository, the agents screen is already the way back: Esc must not loop between the two
        Screen home = host.state().home() == Screen.AGENTS
                ? list.back().home()
                : host.state().home();
        AgentList.Back back = new AgentList.Back(
                host.state().screen(),
                home,
                Optional.ofNullable(host.state().open()).map(OpenRepo::repo));
        Optional<Long> cursor = runId.or(() -> agents.reported().map(AgentQuestion::id));
        long id = host.nextId();
        list = list.withBack(back)
                .withProposed(Optional.empty())
                .withNote(Optional.empty())
                .checking(id);
        if (cursor.isPresent()) {
            list = list.withCursor(cursor);
        }
        setScreenList(list);
        host.showScreen(Screen.AGENTS, home, host.state().open());
        return checkAgents(id);
    }

    Effect checkAgents(long id) {
        Map<Long, Path> worktrees = new HashMap<>();
        agents.runs().stream()
                .filter(run -> run.hasWorktree() && !run.running() && !run.tabOpen())
                .forEach(run -> worktrees.put(run.id(), run.folder()));
        beginCloud(id);
        cloudPolls = CLOUD_POLLS;
        resumedRead = id;
        return new Effect.CheckAgents(id, worktrees, agents.cloud().repos());
    }

    /** Why no agent can start in this session, or nothing: the agents screen says it above the runs. */
    public Effect onAgentsChecked(long requestId, Optional<String> refusal) {
        AgentList list = agents.list();
        if (list.checkId() == requestId) {
            setScreenList(list.withUnavailable(
                    refusal.map(why -> TerminalText.clean(why).strip())));
        }
        return Effect.NONE;
    }

    /**
     * The keys of the agents screen and of the agents tab of a repository, once no popup or dialog over them took them.
     * Empty for those {@link AppModel} answers on every screen, such as the tabs, the help and the filter.
     */
    Optional<Effect> agentsCommand(Command command, int pageRows) {
        // The question g or J asked about comments not sent holds for the next key only, when that key is the same
        // again
        for (Command going : List.of(Command.COPILOT, Command.LINKED)) {
            Optional<String> drops = droppedComments(going);
            if (command != going
                    && drops.isPresent()
                    && list().note().map(Note::text).equals(drops)) {
                setAgentList(list().withNote(Optional.empty()));
            }
        }
        AgentList list = list();
        if (list.proposed().isPresent()) {
            return switch (command) {
                case QUIT, TOGGLE_HELP -> Optional.empty();
                case OPEN -> Optional.of(confirmAgents(list.proposed().get()));
                case MARK -> {
                    AgentList.Proposal proposal = list.proposed().get();
                    if (WorktreeChoice.offered(proposal.removals(), proposal.worktree())) {
                        setAgentList(list.withProposed(Optional.of(proposal.toggled())));
                    }
                    yield Optional.of(Effect.NONE);
                }
                case CLOSE_OVERLAY -> {
                    setAgentList(list.withProposed(Optional.empty()));
                    yield Optional.of(Effect.NONE);
                }
                default -> Optional.of(Effect.NONE);
            };
        }
        if (runs().selectedRow().orElse(null) instanceof CloudRow row) {
            Optional<Effect> taken = cloudCommand(row, command);
            if (taken.isPresent()) {
                return taken;
            }
        }
        if (runs().selectedRow().orElse(null) instanceof ResumedRow row) {
            Optional<Effect> taken = resumedCommand(row, command);
            if (taken.isPresent()) {
                return taken;
            }
        }
        return switch (command) {
            case CLOSE_OVERLAY -> closeAgentsOverlay();
            case MOVE_UP -> Optional.of(moveAgents(-1));
            case MOVE_DOWN -> Optional.of(moveAgents(1));
            case PAGE_UP -> Optional.of(moveAgents(-pageRows));
            case PAGE_DOWN -> Optional.of(moveAgents(pageRows));
            case HOME -> Optional.of(moveAgents(-FAR));
            case END -> Optional.of(moveAgents(FAR));
            case OPEN -> Optional.of(openAnswer());
            // g goes to what the run works on: its repository, and Esc comes back here
            case COPILOT -> Optional.of(goToRun());
            case LINKED -> Optional.of(openRunLinks());
            case FORK -> Optional.of(pickClone());
            case CLOSE -> Optional.of(proposeAgents(AgentList.Change.STOP));
            case MARK, MARK_ALL -> Optional.of(markAgents(command == Command.MARK_ALL));
            case DELETE -> Optional.of(proposeAgents(AgentList.Change.REMOVE));
            case COPY_SHA -> Optional.of(copyAnswer());
            case VIEW_DIFF, HISTORY -> Optional.of(openRowWork(command));
            case REFRESH -> Optional.of(checkAgents());
            case REPLY -> {
                Optional<AgentQuestion> selected = runs().selected();
                if (selected.isEmpty()) {
                    yield Optional.of(Effect.NONE);
                }
                openAnswer();
                yield Optional.of(agents.popup().isPresent() ? followUp(selected.get()) : Effect.NONE);
            }
            default -> Optional.empty();
        };
    }

    Effect checkAgents() {
        long id = host.nextId();
        setScreenList(agents.list().checking(id));
        return checkAgents(id);
    }

    Effect moveAgents(int delta) {
        stopTyping();
        setAgentList(list().moved(runs().rows(), delta).withNote(Optional.empty()));
        return Effect.NONE;
    }

    /**
     * Esc: the note goes first, then the keyword, then the screen, back to the one it was opened from. The repository
     * leaves its own tab, so nothing is answered there.
     */
    private Optional<Effect> closeAgentsOverlay() {
        AgentList list = list();
        if (!list.marked().isEmpty()) {
            setAgentList(list.withMarked(Set.of()).withNote(Optional.empty()));
            return Optional.of(Effect.NONE);
        }
        if (list.note().isPresent()) {
            setAgentList(list.withNote(Optional.empty()));
            return Optional.of(Effect.NONE);
        }
        if (list.filter().active()) {
            setAgentList(list.withFilter(list.filter().withKeyword("", false)));
            return Optional.of(Effect.NONE);
        }
        return host.state().agentsTab().isPresent() ? Optional.empty() : Optional.of(leaveAgents());
    }

    /**
     * Back to the screen the agents screen was opened over. A repository screen comes back only while that repository is
     * still open; else its home does.
     */
    private Effect leaveAgents() {
        AgentList.Back back = agents.list().back();
        Screen screen = back.target(Optional.ofNullable(host.state().open()).map(OpenRepo::repo));
        host.showScreen(screen, back.landing(), host.state().open());
        return screen == Screen.DASHBOARD && !host.state().dashboard().loaded() ? host.loadDashboard() : Effect.NONE;
    }

    /** Enter: the answer of the run under the cursor in the popup, also while it is written. Esc comes back here. */
    Effect openAnswer() {
        stopTyping();
        if (runs().selectedRow().orElse(null) instanceof CloudRow row) {
            setAgentList(list().withCursor(Optional.of(row.id())).withNote(Optional.empty()));
            return showCloud(row, Optional.empty());
        }
        if (runs().selectedRow().orElse(null) instanceof ResumedRow row) {
            setAgentList(list().withCursor(Optional.of(row.id())).withNote(Optional.empty()));
            return new Effect.FocusResumed(row.id(), row.agent().pane());
        }
        Optional<AgentQuestion> run = runs().selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        if (run.get().closing()) {
            setAgentList(list().withNote(Optional.of(Note.refused(TAB_CLOSING))));
            return Effect.NONE;
        }
        setAgentList(list().withCursor(Optional.of(run.get().id())).withNote(Optional.empty()));
        return showRun(run.get());
    }

    /** J: what the run under the cursor is about, or a list over its answer when there are several. */
    private Effect openRunLinks() {
        Optional<AgentQuestion> run = runs().selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        TextLinks links =
                ConversationLinks.listed(run.get(), agents, host.state().open(), host.width());
        if (links.rows().isEmpty()) {
            setAgentList(list().withNote(
                            Optional.of(Note.info("This session is about no issue or pull request, and names none"))));
            return Effect.NONE;
        }
        openAnswer();
        return agents.popup().isPresent() ? host.openTextLinks(links, run.get().repo()) : Effect.NONE;
    }

    private Effect copyAnswer() {
        Optional<AgentQuestion> run = runs().selected();
        if (run.isEmpty()) {
            return Effect.NONE;
        }
        if (run.get().copied().isEmpty()) {
            setAgentList(list().withNote(Optional.of(Note.refused("Nothing to copy yet"))));
            return Effect.NONE;
        }
        return new Effect.Copy(run.get().copied(), "the answer");
    }

    /**
     * {@code g}: the repository of the run under the cursor, with the agents screen as its home, so Esc comes back here
     * with the cursor on the run. The repository open already stays as it is, and its own tab is there already.
     */
    private Effect goToRun() {
        if (host.state().agentsTab().isPresent()) {
            return Effect.NONE;
        }
        stopTyping();
        return switch (runs().selectedRow().orElse(null)) {
            case null -> Effect.NONE;
            case AgentQuestion run -> goTo(run.id(), run.repo(), Optional.of(cloneOf(run)), OptionalInt.empty());
            case ResumedRow row ->
                goTo(row.id(), row.agent().repo(), row.agent().source(), OptionalInt.empty());
            case CloudRow row ->
                row.run()
                        .repo()
                        .map(repo -> goTo(row.id(), repo, Optional.empty(), OptionalInt.empty()))
                        .orElseGet(() -> noted("This session is about no repository"));
        };
    }

    private Effect noted(String refusal) {
        setAgentList(list().withNote(Optional.of(Note.refused(refusal))));
        return Effect.NONE;
    }

    /**
     * The repository of a row, or a pull request of it, with the agents screen as its home.
     *
     * @param known its clone, for one the scan missed
     */
    private Effect goTo(long rowId, RepoRef repo, Optional<Path> known, OptionalInt pull) {
        // Going drops the open pull request: its review's comments not sent yet are asked about once, as Esc does there
        Optional<String> drops = droppedComments(pull.isPresent() ? Command.LINKED : Command.COPILOT);
        if (drops.isPresent() && !list().note().map(Note::text).equals(drops)) {
            setAgentList(list().withCursor(Optional.of(rowId)).withNote(Optional.of(Note.refused(drops.get()))));
            return Effect.NONE;
        }
        setAgentList(list().withCursor(Optional.of(rowId)).withNote(Optional.empty()));
        if (host.state().open() != null && host.state().open().repo().equals(repo)) {
            // Closing the item would drop the result of its change, as Esc there says
            if (host.state()
                    .open()
                    .work()
                    .detail()
                    .flatMap(DetailScreen::running)
                    .isPresent()) {
                setAgentList(list().withNote(Optional.of(Note.refused(WAIT))));
                return Effect.NONE;
            }
            if (pull.isPresent()) {
                host.showScreen(
                        Screen.REPOSITORY,
                        Screen.AGENTS,
                        withPull(cleared(host.state().open()), pull.getAsInt()));
                return host.loadItem();
            }
            RepoWork work = host.state().open().work();
            host.showScreen(
                    Screen.REPOSITORY,
                    Screen.AGENTS,
                    host.state().open().withWork(work.withPull(Optional.empty()).withIssue(Optional.empty())));
            return Effect.NONE;
        }
        if (host.changeRunsInOpenRepo()) {
            setAgentList(list().withNote(Optional.of(Note.refused(WAIT))));
            return Effect.NONE;
        }
        OpenRepo open = OpenRepo.of(repo, host.localClone(repo).or(() -> known), cloneRoot);
        host.showScreen(Screen.REPOSITORY, Screen.AGENTS, pull.isPresent() ? withPull(open, pull.getAsInt()) : open);
        return host.reloadRepo();
    }

    /** {@code open} on a pull request, whose Esc goes straight back to the agents screen. */
    private static OpenRepo withPull(OpenRepo open, int number) {
        return open.withWork(
                open.work().withSection(Section.PULLS).withPull(Optional.of(PullScreen.opening(number, true))));
    }

    /** Said for work on GitHub that gh-luna only shows. */
    static final String CLOUD_READ_ONLY =
            "This action is unavailable for this GitHub session. Press o to open it there.";

    /** The keys that do something else on Copilot's work on GitHub than on a run of this machine. */
    private Optional<Effect> cloudCommand(CloudRow row, Command command) {
        return switch (command) {
            case LINKED -> Optional.of(openCloudPull(row));
            case COPY_SHA -> Optional.of(new Effect.Copy(row.run().url(), "the link"));
            case REPLY -> Optional.of(followUp(row));
            case CLOSE -> Optional.of(proposeCloudStop(row));
            default -> Optional.empty();
        };
    }

    private Effect proposeCloudStop(CloudRow row) {
        stopTyping();
        if (!row.stoppable()) {
            return noted(
                    row.review()
                            ? CLOUD_READ_ONLY
                            : row.running()
                                    ? "GitHub names no branch for this task yet: r checks again"
                                    : "It does not run: there is nothing to stop");
        }
        setAgentList(list().withCursor(Optional.of(row.id()))
                .withNote(Optional.empty())
                .withProposed(
                        Optional.of(new AgentList.Proposal(AgentList.Change.STOP, row.id(), List.of(), List.of(row)))));
        return Effect.NONE;
    }

    /** GitHub ends the run a few seconds after it accepts, so the row is read again shortly after. */
    Effect onCloudStopped(Optional<String> failure) {
        if (failure.isPresent()) {
            say(cloudChangedOn, Note.refused("Copilot was not stopped: " + failure.get()));
            return Effect.NONE;
        }
        say(cloudChangedOn, Note.info("GitHub is stopping Copilot"));
        cloudPolls = CLOUD_POLLS;
        return new Effect.WaitCloud(cloudRead, CLOUD_SOON);
    }

    private Effect followUp(CloudRow row) {
        if (!row.followUp()) {
            return noted(CLOUD_READ_ONLY);
        }
        Effect read = openCloudPull(row);
        if (host.state().pullOpen()) {
            host.composeFollowUp();
        }
        return read;
    }

    private Effect openCloudPull(CloudRow row) {
        stopTyping();
        Optional<CloudRun.Pull> pull = row.run().pull();
        if (pull.isEmpty()) {
            return noted("This session has no pull request");
        }
        if (host.state().agentsTab().isPresent()) {
            if (host.changeRunsInOpenRepo()) {
                return noted(WAIT);
            }
            setAgentList(list().withCursor(Optional.of(row.id())).withNote(Optional.empty()));
            return host.openLinkedPull(pull.get().ref());
        }
        return goTo(
                row.id(),
                pull.get().ref().repo(),
                Optional.empty(),
                OptionalInt.of(pull.get().ref().number()));
    }

    /** The details of a task over the item or the list it was reached from with J: Esc goes back there. */
    Effect showCloud(CloudRow row) {
        return showCloud(row, Optional.empty());
    }

    /** The pull request of a task, from its details over an item or a list. It may be the one already on screen. */
    private Effect openPullOver(CloudRow row, boolean compose) {
        ItemRef pull = row.run().pull().orElseThrow().ref();
        closeAgentPopup();
        Effect read = underConversation(pull) ? Effect.NONE : host.openLinkedPull(pull);
        if (compose && underConversation(pull)) {
            host.composeFollowUp();
        }
        return read;
    }

    /** The row in full; a task's sessions are read for it. {@code shown} stays until the new answer. */
    private Effect showCloud(CloudRow row, Optional<List<CloudSession>> shown) {
        return showCloud(row, shown, Optional.empty());
    }

    private Effect showCloud(CloudRow row, Optional<List<CloudSession>> shown, Optional<String> chosen) {
        if (row.review()) {
            setAgentPopup(
                    new AgentPopup.Cloud(row.id(), 0, Optional.of(List.of()), Optional.empty(), Optional.empty()));
            return Effect.NONE;
        }
        long id = host.nextId();
        setAgentPopup(new AgentPopup.Cloud(row.id(), id, shown, Optional.empty(), chosen));
        return new Effect.LoadCloudSessions(id, row.run().id());
    }

    private Effect cloudPopupCommand(AgentPopup.Cloud popup, Command command) {
        Optional<CloudRow> found = agents.cloud().row(popup.rowId());
        if (found.isEmpty() || command == Command.CLOSE_OVERLAY) {
            return closeAgentPopup();
        }
        CloudRow row = found.get();
        if (!host.state().onAgents()) {
            switch (command) {
                case LINKED -> {
                    return row.run().pull().isPresent() ? openPullOver(row, false) : Effect.NONE;
                }
                case REPLY -> {
                    return row.followUp() ? openPullOver(row, true) : Effect.NONE;
                }
                case SHOW_AGENTS -> {
                    closeAgentPopup();
                    return agentsReachable() ? showAgents(Optional.of(row.id())) : Effect.NONE;
                }
                // They answer on the agents screen, which is not on view
                case COPILOT, DELETE, CLOSE -> {
                    return Effect.NONE;
                }
                default -> {}
            }
        }
        return switch (command) {
            case MOVE_UP -> setCloudPopup(popup.moved(-1));
            case MOVE_DOWN -> setCloudPopup(popup.moved(1));
            case HOME -> setCloudPopup(popup.moved(-FAR));
            case END -> setCloudPopup(popup.moved(FAR));
            case OPEN -> followLog(row, popup);
            case OPEN_BROWSER -> browse(row.run().url());
            case COPY_SHA -> new Effect.Copy(row.run().url(), "the link");
            case REFRESH -> Effect.all(checkAgents(), showCloud(row, popup.sessions(), popup.chosen()));
            case REPLY -> {
                if (!row.followUp()) {
                    yield Effect.NONE;
                }
                closeAgentPopup();
                yield followUp(row);
            }
            case CLOSE -> {
                closeAgentPopup();
                yield proposeCloudStop(row);
            }
            // These leave the popup: a refusal is a note of the list under it
            case LINKED -> {
                closeAgentPopup();
                yield openCloudPull(row);
            }
            case COPILOT -> {
                closeAgentPopup();
                yield goToRun();
            }
            case DELETE -> {
                closeAgentPopup();
                yield proposeHiding(row);
            }
            default -> Effect.NONE;
        };
    }

    private Effect setCloudPopup(AgentPopup.Cloud popup) {
        setAgentPopup(popup);
        return Effect.NONE;
    }

    /** Enter in the details: what the session under the cursor writes. */
    private Effect followLog(CloudRow row, AgentPopup.Cloud popup) {
        Optional<CloudSession> session = popup.selected();
        if (!AgentView.logReadable(row, popup)) {
            return Effect.NONE;
        }
        long id = host.nextId();
        setAgentPopup(AgentPopup.CloudLog.of(popup, session.orElseThrow(), id));
        String login = cloudLogin.or(() -> host.state().picker().login()).orElse("");
        return new Effect.FollowCloudLog(
                id,
                row.run().repo().orElseThrow(),
                row.run().id(),
                session.orElseThrow().id(),
                login);
    }

    private Effect cloudLogCommand(AgentPopup.CloudLog log, Command command) {
        int visible = AgentView.cloudLogRows(host.height());
        int last = Math.max(
                0,
                LogText.layout(log.lines(), AgentView.agentTextWidth(host.width()))
                                .rows()
                                .size()
                        - visible);
        int from = log.following() ? last : Math.min(log.scroll(), last);
        return switch (command) {
            case CLOSE_OVERLAY -> setCloudPopup(log.details());
            case MOVE_UP -> scrollLog(log, from - 1, last);
            case MOVE_DOWN -> scrollLog(log, from + 1, last);
            case PAGE_UP -> scrollLog(log, from - Math.max(1, visible - 1), last);
            case PAGE_DOWN -> scrollLog(log, from + Math.max(1, visible - 1), last);
            case HOME -> scrollLog(log, 0, last);
            case END -> scrollLog(log, last, last);
            case OPEN_BROWSER ->
                agents.cloud()
                        .row(log.details().rowId())
                        .map(row -> browse(row.run().url()))
                        .orElse(Effect.NONE);
            default -> Effect.NONE;
        };
    }

    /** On the last row, the log follows what is written again. */
    private Effect scrollLog(AgentPopup.CloudLog log, int row, int last) {
        setAgentPopup(log.scrolled(row, row >= last));
        return Effect.NONE;
    }

    /** The follower whose lines the screen shows, or 0: any other must stop. */
    long followedLog() {
        return agents.popup().orElse(null) instanceof AgentPopup.CloudLog log && log.running() ? log.requestId() : 0;
    }

    void onCloudLog(long requestId, List<String> lines) {
        updateLog(requestId, log -> log.received(lines));
    }

    void onCloudLogEnded(long requestId, Optional<String> failure) {
        updateLog(requestId, log -> log.ended(failure));
    }

    private void updateLog(long requestId, UnaryOperator<AgentPopup.CloudLog> change) {
        if (agents.popup().orElse(null) instanceof AgentPopup.CloudLog log && log.requestId() == requestId) {
            setAgentPopup(change.apply(log));
        }
    }

    void restoreHidden(Map<String, Instant> hidden) {
        agents = agents.withCloud(agents.cloud().withHidden(hidden));
    }

    /** Copilot's work on GitHub, for the look of the agents screen that still counts. */
    public Effect onCloudRuns(long requestId, CloudRuns found) {
        if (!currentCloud(requestId) || !agents.cloud().loading()) {
            return Effect.NONE;
        }
        // The first row is under the cursor until a key moves it: a row that comes before must not take its place
        pinCursors();
        agents = agents.withCloud(agents.cloud().found(found, host::nextId));
        eachList(runs -> {
            Set<Long> marks = new HashSet<>(runs.list().marked());
            marks.retainAll(runs.allRows().stream().map(AgentRow::id).toList());
            return runs.list().withMarked(marks);
        });
        boolean listed = awaitedTask.isPresent()
                && agents.cloud().all().stream()
                        .anyMatch(row -> !row.review()
                                && row.running()
                                && row.run().repo().equals(awaitedTask));
        // One that never shows is looked for until the reads run out, not each time the screen opens
        if (listed || cloudPolls == 0) {
            awaitedTask = Optional.empty();
        }
        return canPollCloud()
                ? new Effect.WaitCloud(requestId, awaitedTask.isPresent() ? CLOUD_SOON : CLOUD_POLL)
                : Effect.NONE;
    }

    private void pinCursors() {
        eachList(runs -> runs.list()
                .withCursor(runs.list().cursor().or(() -> runs.selectedRow().map(AgentRow::id))));
    }

    private void beginCloud(long id) {
        cloudRead = id;
        agents = agents.withCloud(
                agents.cloud().asking(Optional.ofNullable(host.state().open()).map(OpenRepo::repo)));
    }

    private boolean currentCloud(long id) {
        return id != 0 && id == cloudRead;
    }

    void onCloudProgress(long id, CloudRuns page) {
        if (currentCloud(id) && agents.cloud().loading()) {
            pinCursors();
            agents = agents.withCloud(agents.cloud().progress(page, host::nextId));
        }
    }

    private boolean canPollCloud() {
        return cloudPolls > 0
                && host.state().onAgents()
                && agents.cloud().failure().isEmpty()
                && (awaitedTask.isPresent()
                        || runs().rows().stream().anyMatch(row -> row instanceof CloudRow cloud && cloud.running()));
    }

    Effect onCloudPoll(long id) {
        if (!currentCloud(id) || !canPollCloud() || agents.cloud().loading()) {
            return Effect.NONE;
        }
        // The rows must not change under a question about them: look again later
        if (list().proposed().isPresent()) {
            return new Effect.WaitCloud(id, CLOUD_POLL);
        }
        cloudPolls--;
        beginCloud(host.nextId());
        return new Effect.ReadCloud(cloudRead, agents.cloud().repos());
    }

    void cloudAccount(Optional<String> login) {
        if (login.isEmpty() || cloudLogin.isPresent() && !cloudLogin.equals(login)) {
            cloudRead = 0;
            awaitedTask = Optional.empty();
            agents = agents.withCloud(AgentCloud.NONE.withHidden(agents.cloud().hidden()));
            if (agents.popup()
                    .filter(popup -> popup instanceof AgentPopup.Cloud || popup instanceof AgentPopup.CloudLog)
                    .isPresent()) {
                closeAgentPopup();
            }
            eachList(runs -> {
                AgentList list = runs.list();
                Set<Long> marks = new HashSet<>(list.marked());
                marks.retainAll(agents.runs().stream().map(AgentQuestion::id).toList());
                list = list.withMarked(marks)
                        .withCursor(list.cursor()
                                .filter(id -> agents.cloud().row(id).isEmpty()
                                        && runs.allRows().stream().anyMatch(row -> row.id() == id)));
                return list.proposed()
                                .filter(change -> !change.hidden().isEmpty())
                                .isPresent()
                        ? list.withProposed(Optional.empty())
                        : list;
            });
        }
        cloudLogin = login;
    }

    void onCloudSignOut(long id, String message) {
        if (currentCloud(id)) {
            cloudAccount(Optional.empty());
            agents = agents.withCloud(agents.cloud().failed(message));
        }
    }

    public void onCloudFailure(long requestId, String message) {
        if (currentCloud(requestId) && agents.cloud().loading()) {
            agents = agents.withCloud(agents.cloud().failed(message));
        }
    }

    public void onCloudSessions(long requestId, List<CloudSession> sessions) {
        updateCloudPopup(requestId, Optional.of(sessions), Optional.empty());
    }

    public void onCloudSessionsFailure(long requestId, String message) {
        updateCloudPopup(requestId, Optional.empty(), Optional.of(message));
    }

    private void updateCloudPopup(long requestId, Optional<List<CloudSession>> sessions, Optional<String> failure) {
        if (agents.popup().orElse(null) instanceof AgentPopup.Cloud popup && popup.requestId() == requestId) {
            setAgentPopup(new AgentPopup.Cloud(
                    popup.rowId(), requestId, sessions.or(popup::sessions), failure, popup.chosen()));
        }
    }

    /** The rows stay hidden for this session. */
    public void onHiddenUnsaved(String message) {
        say(cloudChangedOn, Note.refused("Removed for this session only, as it could not be saved: " + message));
    }

    private Effect proposeHiding(CloudRow row) {
        if (!row.removable()) {
            return noted("It still runs on GitHub: it can be removed from the list once it ended");
        }
        setAgentList(list().withCursor(Optional.of(row.id()))
                .withNote(Optional.empty())
                .withProposed(Optional.of(
                        new AgentList.Proposal(AgentList.Change.REMOVE, row.id(), List.of(), List.of(row)))));
        return Effect.NONE;
    }

    private Effect hide(List<CloudRow> rows) {
        Set<Long> gone = new HashSet<>();
        rows.forEach(row -> gone.add(row.id()));
        leaving(gone);
        agents = agents.withCloud(agents.cloud().hiding(rows));
        List<String> tasks = rows.stream()
                .filter(CloudRow::deletable)
                .map(row -> row.run().id())
                .toList();
        String said = tasks.isEmpty()
                ? "Removed " + sessions(rows.size()) + " from the list · kept on GitHub"
                : "Deleting " + tasks(tasks.size()) + " on GitHub";
        setAgentList(list().withNote(Optional.of(Note.info(said))));
        // What becomes of a task is saved once GitHub answered
        return Effect.all(
                tasks.size() == rows.size() ? Effect.NONE : saveHidden(),
                tasks.isEmpty() ? Effect.NONE : new Effect.DeleteCloud(tasks));
    }

    private static String sessions(int count) {
        return count == 1 ? "1 session" : count + " sessions";
    }

    private static String tasks(int count) {
        return count == 1 ? "1 task" : count + " tasks";
    }

    /** @param refused why GitHub did not delete a task, by its id: that one only stays off the list, on this machine */
    Effect onCloudDeleted(List<String> taskIds, Map<String, String> refused) {
        taskIds.stream()
                .filter(id -> !refused.containsKey(id))
                .map(id -> CloudRun.Kind.TASK.name() + ":" + id)
                .forEach(deleted::add);
        if (refused.isEmpty()) {
            say(cloudChangedOn, Note.info("Deleted " + tasks(taskIds.size()) + " on GitHub"));
        } else {
            say(
                    cloudChangedOn,
                    Note.refused("Removed from the list only, as GitHub did not delete " + tasks(refused.size()) + ": "
                            + refused.values().iterator().next()));
        }
        return saveHidden();
    }

    private Effect saveHidden() {
        Map<String, Instant> kept = new HashMap<>(agents.cloud().hidden());
        kept.keySet().removeAll(deleted);
        return new Effect.SaveHiddenSessions(kept);
    }

    /** The cursor once the rows {@code gone} leave: on its row, else on the next one left, or the last. */
    private static Optional<Long> cursorWithout(AgentRuns runs, Set<Long> gone) {
        List<AgentRow> rows = runs.rows();
        Optional<Long> at = runs.list().cursor();
        Optional<AgentRow> selected = runs.selectedRow();
        if (selected.filter(row -> gone.contains(row.id())).isEmpty()) {
            return at;
        }
        List<AgentRow> left =
                rows.stream().filter(row -> !gone.contains(row.id())).toList();
        int before = (int) rows.subList(0, rows.indexOf(selected.get())).stream()
                .filter(row -> !gone.contains(row.id()))
                .count();
        return left.isEmpty()
                ? Optional.empty()
                : Optional.of(left.get(Math.min(before, left.size() - 1)).id());
    }

    /** The clone a run is about: the worktree of a write task is not the clone, and may be gone. */
    private static Path cloneOf(AgentQuestion run) {
        return run.task().map(AgentTask::source).orElse(run.folder());
    }

    /**
     * What {@code g} or {@code J} warns of before it goes: the comments of the open pull request's review not sent yet, which going
     * drops. Empty when there are none.
     */
    private Optional<String> droppedComments(Command key) {
        Optional<PullScreen> pull = Optional.ofNullable(host.state().open())
                .flatMap(open -> open.work().pull());
        if (pull.isEmpty() || pull.get().pending().isEmpty()) {
            return Optional.empty();
        }
        int count = pull.get().pending().size();
        // Short enough for 60 columns: what each key does must not be cut
        return Optional.of(
                (key == Command.LINKED ? "J" : "g") + " again drops " + (count == 1 ? "1 comment" : count + " comments")
                        + " not sent on #" + pull.get().number() + ", Esc keeps " + (count == 1 ? "it" : "them"));
    }

    private Effect markAgents(boolean all) {
        stopTyping();
        AgentList list = list().withNote(Optional.empty());
        Set<Long> marks = new HashSet<>(list.marked());
        if (all) {
            Set<Long> ended = new HashSet<>();
            runs().rows().stream().filter(AgentRow::removable).forEach(run -> ended.add(run.id()));
            marks = marks.equals(ended) ? Set.of() : ended;
        } else if (runs().selectedRow().isPresent()) {
            AgentRow run = runs().selectedRow().get();
            if (!marks.remove(run.id())) {
                if (!run.removable()) {
                    setAgentList(list.withNote(Optional.of(Note.refused("Only finished runs can be marked"))));
                    return Effect.NONE;
                }
                marks.add(run.id());
            }
        }
        setAgentList(list.withMarked(marks));
        return Effect.NONE;
    }

    private Optional<Note> removalRefusal(AgentQuestion run) {
        if (cleanup.isPresent()) {
            return Optional.of(cleanup.get().summary());
        }
        if (run.running()) {
            return Optional.of(Note.refused("It still runs: x stops it first"));
        }
        if (!run.removable()) {
            return Optional.of(Note.refused(run.closing() ? TAB_CLOSING : "Its Herdr tab is opening"));
        }
        return Optional.empty();
    }

    /**
     * {@code x} on a run that goes, {@code Delete} on one that ended: a confirmation that names the run, by its id. A key
     * that would do nothing says why instead.
     */
    private Effect proposeAgents(AgentList.Change change) {
        stopTyping();
        Optional<AgentRow> selected = runs().selectedRow();
        if (selected.isEmpty()) {
            return Effect.NONE;
        }
        AgentList list = list().withCursor(Optional.of(selected.get().id()));
        if (change == AgentList.Change.REMOVE && cleanup.isPresent()) {
            setAgentList(list.withNote(Optional.of(cleanup.get().summary())));
            return Effect.NONE;
        }
        if (change == AgentList.Change.REMOVE && !list.marked().isEmpty()) {
            List<AgentRow> marked = runs().rows().stream()
                    .filter(each -> list.marked().contains(each.id()) && each.removable())
                    .toList();
            List<AgentQuestion> targets = marked.stream()
                    .filter(AgentQuestion.class::isInstance)
                    .map(AgentQuestion.class::cast)
                    .toList();
            List<CloudRow> hidden = marked.stream()
                    .filter(CloudRow.class::isInstance)
                    .map(CloudRow.class::cast)
                    .toList();
            if (marked.isEmpty()) {
                setAgentList(
                        list.withMarked(Set.of()).withNote(Optional.of(Note.refused("No marked run can be removed"))));
                return Effect.NONE;
            }
            setAgentList(list.withNote(Optional.empty())
                    .withProposed(Optional.of(
                            new AgentList.Proposal(change, marked.getFirst().id(), targets, hidden))));
            return Effect.NONE;
        }
        if (selected.get() instanceof CloudRow row) {
            return proposeHiding(row);
        }
        AgentQuestion run = (AgentQuestion) selected.get();
        if (change == AgentList.Change.STOP && !run.running()) {
            setAgentList(list.withNote(Optional.of(Note.refused("It ended already: Delete removes it from the list"))));
            return Effect.NONE;
        }
        if (change == AgentList.Change.REMOVE) {
            Optional<Note> refusal = removalRefusal(run);
            if (refusal.isPresent()) {
                setAgentList(list.withNote(refusal));
                return Effect.NONE;
            }
        }
        setAgentList(list.withNote(Optional.empty())
                .withProposed(Optional.of(new AgentList.Proposal(
                        change, run.id(), change == AgentList.Change.REMOVE ? List.of(run) : List.of()))));
        return Effect.NONE;
    }

    /**
     * Enter on the confirmation: it acts on the run it named, whatever is under the cursor now. A run gone meanwhile is
     * left alone; a run that ended meanwhile has nothing to stop.
     */
    private Effect confirmAgents(AgentList.Proposal proposal) {
        AgentList list = list().withProposed(Optional.empty());
        setAgentList(list);
        if (!proposal.hidden().isEmpty()) {
            cloudChangedOn = host.state().agentsTab();
        }
        if (proposal.change() == AgentList.Change.REMOVE) {
            setAgentList(list.withMarked(Set.of()));
            Effect hiding = proposal.hidden().isEmpty() ? Effect.NONE : hide(proposal.hidden());
            return proposal.removals().isEmpty()
                    ? hiding
                    : Effect.all(hiding, removeAgents(proposal.removals(), proposal.worktree()));
        }
        if (!proposal.hidden().isEmpty()) {
            CloudRun task = proposal.hidden().getFirst().run();
            setAgentList(list.withNote(Optional.of(Note.info("Asking GitHub to stop Copilot"))));
            return new Effect.StopCloud(task.repo().orElseThrow(), task.branch().orElseThrow());
        }
        Optional<AgentQuestion> named = agents.run(proposal.runId());
        if (named.isEmpty()) {
            return Effect.NONE;
        }
        AgentQuestion run = named.get();
        if (!run.running()) {
            setAgentList(list.withNote(Optional.of(endedFirst(run))));
            return Effect.NONE;
        }
        setAgentList(list.withNote(Optional.of(Note.info(run.kind().title() + " was stopped"))));
        return stopRun(run);
    }

    /** What came so far stays, and a conversation in a tab keeps its tab. */
    private Effect stopRun(AgentQuestion run) {
        if (run.tabbed()) {
            agents = agents.with(run.stoppedInTab(now()).withSeen());
            return new Effect.StopTab(run.id());
        }
        agents = agents.with(run.stopped(now()).withSeen());
        return new Effect.StopAgent(run.turn());
    }

    /** Recheck each confirmed snapshot: another turn may have started in the tab while the dialog was open. */
    private Effect removeAgents(List<AgentQuestion> targets, WorktreeChoice worktree) {
        List<Effect> closes = new ArrayList<>();
        Set<Long> waiting = new HashSet<>();
        int removed = 0;
        for (AgentQuestion run : targets) {
            if (!run.removable() || agents.run(run.id()).filter(run::equals).isEmpty()) {
                continue;
            }
            if (worktree.mode() != WorktreeChoice.Mode.KEEP && run.hasWorktree()) {
                agents = agents.with(run.closingTab(true));
                waiting.add(run.id());
                closes.add(new Effect.RemoveTask(
                        run.id(),
                        run.task().get(),
                        run.inTab().flatMap(AgentQuestion.InTab::tab),
                        // Asked about one task at a time, whatever a proposal says
                        worktree.mode() == WorktreeChoice.Mode.DISCARD && targets.size() == 1));
            } else if (run.tabOpen()) {
                agents = agents.with(run.closingTab(true));
                waiting.add(run.id());
                closes.add(new Effect.CloseTab(
                        run.id(),
                        run.kind(),
                        run.folder(),
                        run.session(),
                        run.inTab().flatMap(AgentQuestion.InTab::tab),
                        tabTitle(run)));
            } else if (run.task().isPresent()) {
                agents = agents.with(run.closingTab(true));
                waiting.add(run.id());
                closes.add(new Effect.CleanTask(run.id(), run.task().get()));
            } else {
                removeRun(run, "Removed the answer about " + run.subject());
                removed++;
            }
        }
        int skipped = targets.size() - removed - closes.size();
        if (targets.size() > 1 || skipped > 0 || cleanupAfterMerge) {
            reportCleanup(new AgentCleanup(host.state().agentsTab(), Set.copyOf(waiting), removed, skipped, 0, 0));
            if (skipped > 0) {
                noteInRun("The conversation changed, so it was kept");
            }
        } else if (closes.stream().anyMatch(Effect.RemoveTask.class::isInstance)) {
            setAgentList(list().withNote(Optional.of(Note.info("Removing its worktree"))));
            noteInRun("Removing its worktree");
        } else if (targets.stream().anyMatch(AgentQuestion::tabOpen)) {
            setAgentList(list().withNote(Optional.of(Note.info("Closing its Herdr tab"))));
            noteInRun("Closing its Herdr tab");
        }
        return Effect.all(closes);
    }

    /** A recovery started before a deletion may still contain its tab. */
    private void dropRecovery() {
        setScreenList(agents.list().checking(0));
    }

    /** The run off every list; the cursor on it goes to the next run, or to the one before the last. */
    private void removeRun(AgentQuestion run, String said) {
        leaving(Set.of(run.id()));
        if (agents.popup().orElse(null) instanceof AgentPopup.Showing showing && showing.runId() == run.id()) {
            closeAgentPopup();
        }
        agents = agents.without(run.id());
        say(Optional.of(run.repo()), Note.info(said));
    }

    /** Takes the cursor and the marks of every list off the rows {@code gone}, just before these go. */
    private void leaving(Set<Long> gone) {
        eachList(runs -> {
            Set<Long> marks = new HashSet<>(runs.list().marked());
            marks.removeAll(gone);
            return runs.list().withCursor(cursorWithout(runs, gone)).withMarked(marks);
        });
    }
}
