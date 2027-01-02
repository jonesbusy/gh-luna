package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.layout.Size;
import dev.tamboui.terminal.Backend;
import dev.tamboui.toolkit.app.ToolkitApp;
import dev.tamboui.toolkit.app.ToolkitRunner;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.event.EventResult;
import dev.tamboui.tui.TuiConfig;
import dev.tamboui.tui.bindings.BindingSets;
import dev.tamboui.tui.bindings.Bindings;
import dev.tamboui.tui.event.Event;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.git.PullCheckout;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.github.ActionsClient;
import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.CloseReason;
import io.github.jonesbusy.ghluna.github.CloudAgentClient;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.Diagnosis;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import io.github.jonesbusy.ghluna.github.DoctorClient;
import io.github.jonesbusy.ghluna.github.FeedClient;
import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.HeadBranch;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.IssueClient;
import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.LabelClient;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.MergeSettings;
import io.github.jonesbusy.ghluna.github.Notification;
import io.github.jonesbusy.ghluna.github.NotificationsClient;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.OpenPulls;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullDraft;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.ReactionTally;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.ReleasesClient;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoLister;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.SearchLimited;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SignInRequired;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.ViewerClient.RejectedTokenException;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.github.WorkflowBadge;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.process.Editor;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import io.github.jonesbusy.ghluna.process.Processes;
import io.github.jonesbusy.ghluna.repo.CloneFiles;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.CloneRemover;
import io.github.jonesbusy.ghluna.repo.CloneUrls;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import io.github.jonesbusy.ghluna.repo.PullTemplate;
import io.github.jonesbusy.ghluna.repo.Readmes;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Glue between TamboUI and the screen: keys go through {@link KeyMap} to the {@link AppModel}, effects run here, and
 * {@link AppView} draws the state. TamboUI restores the terminal when {@link #run()} returns or throws, and its
 * shutdown hook does the same on Ctrl+C or SIGTERM.
 */
public final class GhLunaApp extends ToolkitApp {

    private static final DateTimeFormatter LIMIT_RESET =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter SAVED_AT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    private final AppModel model;
    private final CloneFinder finder;
    private final RepoLister lister;
    private final RepoInfoClient infos;
    private final Git git;
    private final WorkClient work;
    private final PullClient pulls;
    private final LabelClient labels;
    private final IssueClient issues;
    private final BranchClient branches;
    private final io.github.jonesbusy.ghluna.github.ProfileClient profiles;
    private final CommitClient commits;
    private final ActionsClient actions;
    private final ReleasesClient releases;
    private final SecurityClient security;
    private final DiscussionClient discussions;
    private final StackClient stacks;
    private final NotificationsClient notifications;
    private final FeedClient feed;
    private final ContentClient contents;
    private final ActivityClient activity;
    private final DoctorClient doctor;
    private final CloudAgentClient cloud;
    private final AppView view;
    private final Editor editor = Editor.system();
    private final FeedFilterFile feedFilter = FeedFilterFile.user();
    private final HiddenSessionsFile hiddenSessions = HiddenSessionsFile.user();
    private final AgentWork agents;
    private final AgentTasks tasks;
    private final AgentCheckouts checkouts;

    private static final String JLINE_PROVIDER = "org.jline.terminal.provider";

    /** The file handed to the editor: set before the screen stops, cleared once it is back. */
    private volatile AppModel.Effect.EditFile editing;

    /** The real path of the file handed to the editor, checked to stay inside the clone. */
    private volatile Path editingFile;

    /** Results that came back while the editor had the terminal, run once the screen is back. */
    private final Queue<Runnable> held = new ConcurrentLinkedQueue<>();

    /** The counts of commits asked for, each of which can wait seconds for GitHub. Only the render thread uses it. */
    private final List<CountRead> countReads = new ArrayList<>();

    private record CountRead(long requestId, Thread thread) {}

    private Optional<String> editorFailure = Optional.empty();
    private boolean started;

    public GhLunaApp(
            AppModel model,
            CloneFinder finder,
            RepoLister lister,
            RepoInfoClient infos,
            Git git,
            WorkClient work,
            PullClient pulls,
            LabelClient labels,
            IssueClient issues,
            BranchClient branches,
            io.github.jonesbusy.ghluna.github.ProfileClient profiles,
            CommitClient commits,
            ActionsClient actions,
            ReleasesClient releases,
            SecurityClient security,
            DiscussionClient discussions,
            StackClient stacks,
            NotificationsClient notifications,
            FeedClient feed,
            ContentClient contents,
            ActivityClient activity,
            DoctorClient doctor,
            CloudAgentClient cloud,
            Agents agents,
            AgentTrust trust,
            AppView view) {
        tasks = new AgentTasks(git, trust, agents);
        this.agents = new AgentWork(AgentWork.of(agents, trust, tasks), new AgentAnswers());
        this.model = model;
        checkouts = new AgentCheckouts(
                git,
                () -> model.agents().state(),
                run -> tasks.busy(run.inTab().flatMap(AgentQuestion.InTab::tab).orElseThrow(), run.folder()),
                tasks::busyIn);
        this.finder = finder;
        this.lister = lister;
        this.infos = infos;
        this.git = git;
        this.work = work;
        this.pulls = pulls;
        this.labels = labels;
        this.issues = issues;
        this.branches = branches;
        this.profiles = profiles;
        this.commits = commits;
        this.actions = actions;
        this.releases = releases;
        this.security = security;
        this.discussions = discussions;
        this.stacks = stacks;
        this.notifications = notifications;
        this.feed = feed;
        this.contents = contents;
        this.activity = activity;
        this.doctor = doctor;
        this.cloud = cloud;
        this.view = view;
    }

    /**
     * TamboUI treats Tab and Shift+Tab as focus moves and stops them there, even with nowhere to move, so they never
     * reach {@link #onEvent}. The {@linkplain PasteTarget whole screen} is the only element with the focus: unbinding them
     * hands the keys to {@link KeyMap}.
     */
    static final Bindings BINDINGS = BindingSets.defaults().toBuilder()
            .unbind("focusNext")
            .unbind("focusPrevious")
            .build();

    @Override
    protected TuiConfig configure() {
        return terminalConfig();
    }

    static TuiConfig terminalConfig() {
        return TuiConfig.builder()
                .bindings(BINDINGS)
                .shutdownHook(true)
                // A paste arrives as one event, never as keys that a list would run as commands
                .bracketedPaste(true)
                .resizeGracePeriod(Duration.ofMillis(50))
                .build();
    }

    /**
     * Hands a result to the render thread. While the editor has the terminal, it waits for the screen to come back. A
     * call still running when the app quits finds no runner: it is dropped. An answer can put another item under the
     * cursor, so its author is followed.
     */
    private void post(Runnable answer) {
        Runnable action = () -> {
            answer.run();
            run(model.followAuthor());
        };
        if (editing != null) {
            held.add(action);
            // The screen may have come back, and run what was held, between the check and the add
            if (editing == null) {
                runHeld();
            }
            return;
        }
        ToolkitRunner ui = runner();
        if (ui != null) {
            ui.runOnRenderThread(action);
        }
    }

    /**
     * Runs the screen. TamboUI cannot lend its terminal to another program while it reads the keys, so the screen stops
     * for the editor and starts again on the same model once the editor exits.
     */
    @Override
    public void run() throws Exception {
        // On the JVM, JLine's default terminal reads the keys on a thread that outlives it and takes the editor's first
        // key. The native image has no other terminal than exec, which polls: the JVM uses it too, as Windows cannot
        if (!System.getProperty("os.name", "").startsWith("Windows")) {
            System.getProperties().putIfAbsent(JLINE_PROVIDER, "exec");
        }
        try {
            while (true) {
                super.run();
                AppModel.Effect.EditFile edit = editing;
                if (edit == null) {
                    return;
                }
                editorFailure = editor.edit(editingFile, edit.checkout());
            }
        } finally {
            LiveCommand.stopAll();
        }
    }

    /** The answers of the agent work, each handed to the model on the screen's thread. */
    private final class AgentAnswers implements AgentWork.Answers {

        @Override
        public void found(long requestId, AgentLookup lookup) {
            post(() -> run(model.agents().onAgentsFound(requestId, lookup)));
        }

        @Override
        public void models(long requestId, AgentKind kind, Optional<List<ModelChoice>> found) {
            post(() -> model.agents().onAgentModels(requestId, kind, found));
        }

        @Override
        public void quota(long requestId, AgentKind kind, Quota quota) {
            post(() -> model.agents().onAgentQuota(requestId, kind, quota));
        }

        @Override
        public void trusted(long requestId, Optional<String> unsaved) {
            post(() -> run(model.agents().onAgentFolderTrusted(requestId, unsaved)));
        }

        @Override
        public void tabOpened(long runId, Agents.Opened opened) {
            post(() -> run(model.agents().onTabOpened(runId, opened)));
        }

        @Override
        public void tabFailed(long runId, String message) {
            post(() -> run(model.agents().onTabFailed(runId, message)));
        }

        @Override
        public void tabState(long runId, Tab.State state, boolean working) {
            post(() -> run(model.agents().onTabState(runId, state, working)));
        }

        @Override
        public void submitted(long runId, String message, boolean accepted) {
            post(() -> run(model.agents().onTabSubmitted(runId, message, accepted)));
        }

        @Override
        public void settled(long runId, String message) {
            post(() -> run(model.agents().onTabSettled(runId, message)));
        }

        @Override
        public void recorded(long runId, Conversation conversation) {
            post(() -> run(model.agents().onAgentRecorded(runId, conversation)));
        }

        @Override
        public void tabClosed(long runId, Optional<String> failure) {
            post(() -> run(model.agents().onTabClosed(runId, failure)));
        }

        @Override
        public void taskRemoved(long runId, AgentTasks.Removal removal) {
            post(() -> run(model.agents().onTaskRemoved(runId, removal)));
        }

        @Override
        public void taskKept(long runId, String reason) {
            post(() -> run(model.agents().onTaskKept(runId, reason)));
        }

        @Override
        public void worktreeGone(long runId) {
            post(() -> run(model.agents().onWorktreeGone(runId)));
        }

        @Override
        public void tabFocused(long runId, Optional<String> failure) {
            post(() -> run(model.agents().onTabFocused(runId, failure)));
        }

        @Override
        public void events(long runId, List<AgentEvent> events) {
            post(() -> run(model.agents().onAgentEvents(runId, events)));
        }

        @Override
        public void notStarted(long runId, String message) {
            post(() -> run(model.agents().onAgentNotStarted(runId, message)));
        }

        @Override
        public void untrusted(long runId, TrustNeeded needed, AppModel.Effect again) {
            post(() -> run(model.agents().onUntrusted(runId, needed, again)));
        }

        @Override
        public void tabUntrusted(long runId, TrustNeeded needed, Optional<String> message, boolean focus) {
            post(() -> run(model.agents().onTabUntrusted(runId, needed, message, focus)));
        }

        @Override
        public void opened(long runId, Optional<String> failure) {
            post(() -> run(model.agents().onAgentOpened(runId, failure)));
        }

        @Override
        public void checked(long requestId, Optional<String> refusal) {
            post(() -> run(model.agents().onAgentsChecked(requestId, refusal)));
        }

        @Override
        public void tick() {
            post(() -> {});
        }
    }

    /** A write task that did not start: a folder to trust is asked about, then {@code again} runs. */
    private void taskFailed(long id, Exception error, AppModel.Effect again) {
        Optional<TrustNeeded> needed = TrustNeeded.of(error);
        post(() -> run(
                needed.isPresent()
                        ? model.agents().onUntrusted(id, needed.get(), again)
                        : model.agents().taskFailed(id, messageOf(error))));
    }

    private void runHeld() {
        for (Runnable action = held.poll(); action != null; action = held.poll()) {
            runner().runOnRenderThread(action);
        }
    }

    @Override
    protected void onStart() {
        setWindowTitle("gh-luna");
        runner().eventRouter().addGlobalHandler(this::onEvent);
        if (!started) {
            started = true;
            run(model.start());
            return;
        }
        AppModel.Effect.EditFile edit = editing;
        editing = null;
        runHeld();
        run(model.onEdited(edit.checkout(), edit.path(), editorFailure));
    }

    @Override
    protected Element render() {
        Size size = runner().tuiRunner().terminal().size();
        return PasteTarget.focused(
                view.render(model.state(), size.width(), size.height()), runner().focusManager(), this::paste);
    }

    private EventResult onEvent(Event event) {
        if (event instanceof KeyEvent key) {
            Action action = KeyMap.actionFor(key, modeOf(model.state()));
            if (action != Action.Command.NONE) {
                Size size = runner().tuiRunner().terminal().size();
                run(model.update(action, AppView.pageRows(size.height()), size.width(), size.height()));
                run(model.followAuthor());
                return EventResult.HANDLED;
            }
        }
        return EventResult.UNHANDLED;
    }

    /** Pasted text, from the terminal or the clipboard. Outside an editor, a filter or the scope it is dropped. */
    private void paste(String text) {
        if (modeOf(model.state()) != KeyMap.Mode.BROWSE) {
            Size size = runner().tuiRunner().terminal().size();
            run(model.update(new Action.Paste(text), AppView.pageRows(size.height()), size.width(), size.height()));
            run(model.followAuthor());
        }
    }

    /**
     * Ctrl+V: the first clipboard command that answers gives the text, pasted on the screen's
     * thread. Each runs without a shell, and none sends anything anywhere.
     */
    private void readClipboard() {
        for (List<String> command : Clipboard.readCommands(System.getProperty("os.name", ""), System.getenv())) {
            try {
                Processes.Result result = Processes.run(command, Optional.empty(), Map.of(), false, CLIPBOARD_TIMEOUT);
                if (result.ok()) {
                    boolean powershell =
                            command.getFirst().toLowerCase(Locale.ROOT).contains("powershell");
                    String text = Clipboard.pasted(result.output(), powershell);
                    post(() -> paste(text));
                    return;
                }
            } catch (IOException unavailable) {
                // Not installed, or no display to reach: the next command may still read it
            }
        }
        post(model::onClipboardUnread);
    }

    private AppState state() {
        return model.state();
    }

    /** Forks into the chosen account: the one place a repository is created on GitHub, after the user confirmed it. */
    private void createFork(AppModel.Effect.CreateFork fork) {
        read(
                () -> infos.createFork(fork.repo(), fork.target(), fork.organisation()),
                created -> run(model.onRepoActionDone(
                        fork.requestId(),
                        true,
                        "Forked into " + created.fullName() + ". GitHub may take a moment to fill it.")),
                message -> run(model.onRepoActionDone(fork.requestId(), false, "Fork failed: " + message)));
    }

    /** Asks GitHub for the open pull requests of each fork, a few at a time, each answer shown as it comes. */
    private void checkForks(AppModel.Effect.CheckForks check) {
        throttledAll(check.forks(), REPO_CHANGE_PARALLELISM, fork -> checkFork(check, fork));
    }

    /** Asks for one fork, reports the answer, and says whether there was one. */
    private boolean checkFork(AppModel.Effect.CheckForks check, RepoRef fork) {
        return read(
                () -> infos.openPulls(fork),
                found -> run(model.onForkChecked(check.requestId(), fork, found, Optional.empty())),
                reason -> run(
                        model.onForkChecked(check.requestId(), fork, OpenPulls.of(List.of()), Optional.of(reason))));
    }

    /**
     * Runs a confirmed change on the repositories, a few at a time: one that fails is reported and the others still run.
     * Every deletion checks its target again first, as a single one does.
     */
    private void changeRepos(AppModel.Effect.ChangeRepos change) {
        // Each repository waits on GitHub or on git, so a few at a time finish well before one after another
        List<Boolean> outcomes =
                throttledAll(change.targets(), REPO_CHANGE_PARALLELISM, target -> changeStep(change, target));
        int changed = (int) outcomes.stream().filter(ok -> ok).count();
        int total = change.targets().size();
        boolean all = changed == total;
        String summary = all
                ? (total == 1 ? "Done." : "All " + total + " done.")
                : changed + " of " + total + " done: each failure says why.";
        post(() -> run(model.onRepoActionDone(change.requestId(), all, summary)));
    }

    /** Runs one target of a change, reports its result as it ends, and says whether it succeeded. */
    private boolean changeStep(AppModel.Effect.ChangeRepos change, RepoAction.Target target) {
        return read(
                () -> changeRepo(change, target),
                message -> run(model.onRepoChangeStep(change.requestId(), target.repo(), true, message)),
                message -> run(model.onRepoChangeStep(change.requestId(), target.repo(), false, message)));
    }

    private String changeRepo(AppModel.Effect.ChangeRepos change, RepoAction.Target target) throws IOException {
        RepoRef repo = target.repo();
        return switch (change.change()) {
            case SYNC_FORKS -> {
                RepoInfo info = safelyInfo(() -> infos.details(repo));
                if (!(info instanceof RepoInfo.Details details) || !details.fork()) {
                    throw new IOException("GitHub does not describe " + repo.fullName() + " as a fork");
                }
                yield infos.syncFork(repo, details.defaultBranch());
            }
            case DELETE_FORKS -> {
                // Asked again just before: a pull request opened since the popup showed must not close unseen
                if (!change.force()) {
                    OpenPulls pulls = infos.openPulls(repo);
                    if (!pulls.isEmpty()) {
                        throw new IOException("Kept: open pull requests " + String.join(", ", pulls.names())
                                + (pulls.unnamed() > 0 ? " and " + pulls.unnamed() + " more" : ""));
                    }
                }
                infos.deleteFork(repo, change.login());
                yield "Deleted on GitHub.";
            }
            case DELETE_CLONES ->
                removeClone(new AppModel.Effect.DeleteClone(
                        change.requestId(), repo, target.folder().orElseThrow(), change.root()));
            case ARCHIVE -> {
                infos.setArchived(repo, true);
                yield "Archived.";
            }
            case UNARCHIVE -> {
                infos.setArchived(repo, false);
                yield "Unarchived.";
            }
            case MAKE_PUBLIC -> {
                infos.setVisibility(repo, false);
                yield "Public now.";
            }
            case MAKE_PRIVATE -> {
                infos.setVisibility(repo, true);
                yield "Private now.";
            }
            case STAR -> {
                infos.star(repo, true);
                yield "Starred.";
            }
            case UNSTAR -> {
                infos.star(repo, false);
                yield "Unstarred.";
            }
        };
    }

    /**
     * Deletes a local clone: the one place files are removed from the disk, after its name was typed. Just before, GitHub
     * must still answer "not found" for every repository the clone's remotes name, and git must fail to reach each of
     * those remotes, so a repository that came back, that only looked gone, or a fork's parent keeps the clone.
     */
    private void deleteClone(AppModel.Effect.DeleteClone delete) {
        read(
                () -> removeClone(delete),
                message -> run(model.onRepoActionDone(delete.requestId(), true, message)),
                message -> run(model.onRepoActionDone(delete.requestId(), false, "Nothing deleted: " + message)));
    }

    private String removeClone(AppModel.Effect.DeleteClone delete) throws IOException {
        CloneRemover remover = new CloneRemover(finder.remotes());
        Set<RepoRef> gone = remover.confirmGone(
                delete.folder(), delete.repo(), repo -> safelyInfo(() -> infos.details(repo)) instanceof RepoInfo.Gone);
        List<String> untrusted = git.untrusted(delete.folder());
        if (!untrusted.isEmpty()) {
            throw new IOException(UntrustedFolderException.message(untrusted) + ": open it and trust it first");
        }
        for (GitHubRemotes.Match remote : GitHubRemotes.all(finder.remotes().read(delete.folder()))) {
            if (git.reachable(delete.folder(), remote.remote().name())) {
                throw new IOException(
                        "git can still reach the remote " + remote.remote().name());
            }
        }
        remover.remove(delete.folder(), delete.root(), delete.repo(), gone);
        return "Deleted " + delete.folder() + ".";
    }

    static KeyMap.Mode modeOf(AppState state) {
        // A file or a commit opened from a link or the search covers every screen: only its search takes text
        if (state.jump().isPresent()) {
            return TextSearch.shown(state).filter(TextSearch::typing).isPresent()
                    ? KeyMap.Mode.FILTER
                    : KeyMap.Mode.BROWSE;
        }
        // A profile has no text to type, but the help over it has its keyword
        if (state.profile() != null && !state.helpVisible()) return KeyMap.Mode.BROWSE;
        // The doctor only reads: no key under it is text while it is open
        if (state.doctor().isPresent()) {
            return KeyMap.Mode.BROWSE;
        }
        // The agent popup covers every screen: its question is the only text the keys can be
        if (state.agents().popup().isPresent()) {
            return state.agents().writing()
                    ? KeyMap.Mode.AGENT_EDIT
                    : state.agents().filtering() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
        }
        // The help covers everything under it: its keyword takes the keys only while it is typed
        if (state.helpVisible()) {
            return state.help().typing() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
        }
        if (state.typingRepoName()) {
            return KeyMap.Mode.CONTEXT;
        }
        if (state.choosingContext()
                || (state.screen() == AppState.Screen.PICKER
                        && state.picker().context().open())) {
            return KeyMap.Mode.CONTEXT;
        }
        if (state.editingText()) {
            return KeyMap.Mode.EDIT;
        }
        return state.filtering() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
    }

    /** Runs {@code work}, which blocks, on a thread of its own, off the render thread. */
    private static Thread background(String name, Runnable work) {
        return Thread.ofVirtual().name(name).start(work);
    }

    private void run(AppModel.Effect effect) {
        stopUnwantedCounts();
        stopUnwantedLog();
        switch (effect) {
            case AppModel.Effect.Quit _ -> quit();
            case AppModel.Effect.Load load -> background("gh-luna-load", () -> load(load));
            case AppModel.Effect.SearchRepos search -> background("gh-luna-search-repos", () -> searchRepos(search));
            case AppModel.Effect.LoadRepo load -> background("gh-luna-repo", () -> loadRepo(load));
            case AppModel.Effect.LoadClone load -> background("gh-luna-clone", () -> loadClone(load));
            case AppModel.Effect.Run operation -> {
                // Read on the render thread, which owns the state: the clone takes the protocol of the clones found
                List<String> knownUrls = state().picker().locals().stream()
                        .map(clone -> clone.remote().remote().url())
                        .toList();
                background("gh-luna-operation", () -> perform(operation, knownUrls));
            }
            case AppModel.Effect.LoadWork load -> background("gh-luna-work", () -> loadWork(load));
            case AppModel.Effect.LoadMoreWork load -> background("gh-luna-more-work", () -> loadMoreWork(load));
            case AppModel.Effect.GlobalQuery query ->
                background("gh-luna-search", () -> {
                    Items answer = findWork(query.terms(), query.page(), query.pages());
                    post(() -> model.onGlobalSearch(query.requestId(), answer));
                });
            case AppModel.Effect.SearchWork search -> background("gh-luna-search", () -> searchWork(search));
            case AppModel.Effect.LoadDashboard load -> background("gh-luna-dashboard", () -> loadDashboard(load));
            case AppModel.Effect.LoadPull load -> loadPull(load);
            case AppModel.Effect.RunPull run -> background("gh-luna-pull-change", () -> performPull(run));
            case AppModel.Effect.CheckOutPull run -> background("gh-luna-check-out", () -> checkOutPull(run));
            case AppModel.Effect.LoadIssue load -> loadIssue(load);
            case AppModel.Effect.LoadTransferTargets load ->
                background(
                        "gh-luna-transfer-targets",
                        () -> read(
                                () -> issues.transferTargets(load.repo(), load.number()),
                                targets -> model.onTransferTargets(load.requestId(), targets, Optional.empty()),
                                message -> model.onTransferTargets(load.requestId(), List.of(), Optional.of(message))));
            case AppModel.Effect.LoadBranchSource load ->
                background(
                        "gh-luna-branch-source",
                        () -> read(
                                () -> issues.branchSource(load.repo(), load.number()),
                                source -> model.onBranchSource(load.requestId(), source),
                                message -> model.onBranchSourceFailure(load.requestId(), message)));
            case AppModel.Effect.LinkBranch run -> background("gh-luna-link-branch", () -> linkBranch(run));
            case AppModel.Effect.SwitchBranch run ->
                background("gh-luna-switch-branch", () -> {
                    PullActionResult done = act(
                            run.requestId(),
                            PullOperation.SWITCH_BRANCH,
                            run.checkout().number(),
                            () -> git.checkOut(run.path(), run.checkout()));
                    post(() -> run(model.onIssueActionDone(done)));
                });
            case AppModel.Effect.RunIssue run -> background("gh-luna-issue-change", () -> performIssue(run));
            case AppModel.Effect.LoadPackages load ->
                background(
                        "gh-luna-packages",
                        () -> read(
                                () -> profiles.packages(load.owner()),
                                result -> model.profiles.listed(load.requestId(), result, ""),
                                failure -> model.profiles.listed(load.requestId(), List.of(), failure)));
            case AppModel.Effect.LoadVersions load ->
                background(
                        "gh-luna-versions",
                        () -> read(
                                () -> profiles.versions(load.owner(), load.entry()),
                                result -> model.profiles.versioned(load.requestId(), result, ""),
                                failure -> model.profiles.versioned(load.requestId(), List.of(), failure)));
            case AppModel.Effect.LoadProfile load -> {
                background(
                        "gh-luna-profile",
                        () -> read(
                                () -> profiles.profile(load.login()),
                                result -> model.profiles.answer(load.requestId(), result, ""),
                                failure -> model.profiles.answer(load.requestId(), Optional.empty(), failure)));
                if (load.contributions()) {
                    background(
                            "gh-luna-contributions",
                            () -> read(
                                    () -> profiles.contributions(load.login()),
                                    year -> model.profiles.year(load.requestId(), year),
                                    ignored -> {}));
                }
            }
            case AppModel.Effect.LoadBranches load -> background("gh-luna-branches", () -> loadBranches(load));
            case AppModel.Effect.LoadBranchPulls load ->
                background("gh-luna-branch-pulls", () -> loadBranchPulls(load));
            case AppModel.Effect.CountLostCommits count ->
                background("gh-luna-lost-commits", () -> countLostCommits(count));
            case AppModel.Effect.EditFile edit -> {
                try {
                    // A link committed in the repository could point the editor at the user's own files
                    editingFile = CloneFiles.editable(edit.checkout(), edit.path());
                } catch (IOException | RuntimeException refused) {
                    String message = messageOf(refused);
                    post(() -> run(model.onEdited(edit.checkout(), edit.path(), Optional.of(message))));
                    return;
                }
                editing = edit;
                quit();
            }
            case AppModel.Effect.CheckLease check ->
                background("gh-luna-check-lease", () -> {
                    try {
                        Git.Lease lease = git.lease(check.checkout(), check.branch(), check.remote());
                        post(() -> model.onLease(check.requestId(), lease));
                    } catch (IOException | RuntimeException failure) {
                        post(() -> run(model.onRewriteDone(
                                check.requestId(), AppState.OpenRepo.Note.refused(messageOf(failure)))));
                    }
                });
            case AppModel.Effect.ForcePush push ->
                background("gh-luna-push-lease", () -> {
                    try {
                        git.pushWithLease(push.checkout(), push.lease());
                        post(() -> run(model.onRewriteDone(
                                push.requestId(), new AppState.OpenRepo.Note(true, "Pushed with lease"))));
                    } catch (IOException | RuntimeException failure) {
                        post(() -> run(model.onRewriteDone(
                                push.requestId(), AppState.OpenRepo.Note.refused(messageOf(failure)))));
                    }
                });
            case AppModel.Effect.LoadHead load ->
                background("gh-luna-head", () -> {
                    try {
                        Git.Head head = git.amendHead(load.checkout());
                        post(() -> model.onAmendHead(load.requestId(), head));
                    } catch (IOException | RuntimeException failure) {
                        post(() -> model.onCommitRefused(load.requestId(), messageOf(failure)));
                    }
                });
            case AppModel.Effect.Discard discard ->
                background("gh-luna-discard", () -> {
                    try {
                        git.discard(
                                discard.checkout(),
                                discard.plan().status(),
                                discard.plan().paths());
                        post(() -> run(model.onDiscarded(
                                discard.requestId(), new AppState.OpenRepo.Note(true, "Changes discarded"))));
                    } catch (IOException | RuntimeException failure) {
                        String message = "Discard failed: " + messageOf(failure);
                        post(() ->
                                run(model.onDiscarded(discard.requestId(), AppState.OpenRepo.Note.refused(message))));
                    }
                });
            case AppModel.Effect.CommitChanges commit -> background("gh-luna-commit", () -> commit(commit));
            case AppModel.Effect.LoadRemotePullForm load ->
                background(
                        "gh-luna-pull-form",
                        () -> read(
                                () -> pulls.pullForm(load.repo(), load.head()),
                                form -> model.onPullForm(
                                        load.requestId(),
                                        List.of(new RepoPopup.NewPull.Target(load.repo(), load.base())),
                                        form.template(),
                                        Optional.of(form.message())),
                                message -> model.onPullFormFailure(load.requestId(), message)));
            case AppModel.Effect.LoadPullForm load -> background("gh-luna-pull-form", () -> loadPullForm(load));
            case AppModel.Effect.CreatePull create -> background("gh-luna-new-pull", () -> createPull(create));
            case AppModel.Effect.LoadTaskWork load -> background("gh-luna-task-work", () -> loadTaskWork(load));
            case AppModel.Effect.LoadLocalDiff load -> background("gh-luna-local-diff", () -> loadLocalDiff(load));
            case AppModel.Effect.ReadFile read -> background("gh-luna-file", () -> readFile(read));
            case AppModel.Effect.SearchFiles search -> background("gh-luna-search", () -> searchFiles(search));
            case AppModel.Effect.LoadRemoteFiles load ->
                background("gh-luna-remote-files", () -> loadRemoteFiles(load));
            case AppModel.Effect.ReadBlob blob ->
                background(
                        "gh-luna-blob",
                        () -> read(
                                () -> contents.blob(blob.repo(), blob.target()),
                                value -> model.onBlob(blob.requestId(), value),
                                message -> model.onDiffFailure(blob.requestId(), message)));
            case AppModel.Effect.SearchCode search -> background("gh-luna-search", () -> searchCode(search));
            case AppModel.Effect.ReadFound found ->
                background(
                        "gh-luna-found",
                        () -> read(
                                () -> new ContentClient.Blob(
                                        found.path(),
                                        found.commit(),
                                        contents.file(found.repo(), found.path(), found.commit())),
                                value -> model.onBlob(found.requestId(), value),
                                message -> model.onDiffFailure(found.requestId(), message)));
            case AppModel.Effect.ReadRemoteFile read -> background("gh-luna-remote-file", () -> readRemoteFile(read));
            case AppModel.Effect.LoadBlame load -> background("gh-luna-blame", () -> loadBlame(load));
            case AppModel.Effect.LoadLocalCommitDiff load ->
                background("gh-luna-local-commit", () -> loadLocalCommitDiff(load));
            case AppModel.Effect.LoadLabels load -> background("gh-luna-labels", () -> loadLabels(load));
            case AppModel.Effect.LoadCommonLabels load -> background("gh-luna-labels", () -> loadCommonLabels(load));
            case AppModel.Effect.LoadStacks load -> background("gh-luna-stacks", () -> loadStacks(load));
            case AppModel.Effect.LoadStack load -> background("gh-luna-stack", () -> loadStack(load));
            case AppModel.Effect.MergeStack merge -> background("gh-luna-merge-stack", () -> mergeStack(merge));
            case AppModel.Effect.PollStackMerge poll ->
                background("gh-luna-merge-stack-poll", () -> pollStackMerge(poll));
            case AppModel.Effect.CountLabelUses count -> background("gh-luna-label-uses", () -> countLabelUses(count));
            case AppModel.Effect.CreateLabel create -> background("gh-luna-create-label", () -> createLabel(create));
            case AppModel.Effect.DeleteLabel delete -> background("gh-luna-delete-label", () -> deleteLabel(delete));
            case AppModel.Effect.LoadAssignees load -> background("gh-luna-assignees", () -> loadAssignees(load));
            case AppModel.Effect.LookupLogin lookup -> background("gh-luna-login", () -> lookupLogin(lookup));
            case AppModel.Effect.LoadReviewers load -> background("gh-luna-reviewers", () -> loadReviewers(load));
            case AppModel.Effect.LoadSavedReplies load ->
                background("gh-luna-saved-replies", () -> loadSavedReplies(load));
            case AppModel.Effect.LoadReferences load -> background("gh-luna-references", () -> loadReferences(load));
            case AppModel.Effect.ReadClipboard _ -> background("gh-luna-clipboard", this::readClipboard);
            case AppModel.Effect.SearchReferences search ->
                background("gh-luna-reference-pause", () -> pauseReferenceSearch(search));
            case AppModel.Effect.LoadReactions load -> background("gh-luna-reactions", () -> loadReactions(load));
            case AppModel.Effect.ResolveReference resolve ->
                background("gh-luna-reference", () -> resolveReference(resolve));
            case AppModel.Effect.ResolveMentions resolve ->
                background("gh-luna-mentions", () -> resolveMentions(resolve));
            case AppModel.Effect.LoadDiff load -> {
                background("gh-luna-diff", () -> loadDiff(load));
                AppModel.Effect.LoadReviewThreads threads =
                        new AppModel.Effect.LoadReviewThreads(load.threadsId(), load.repo(), load.number());
                background("gh-luna-review-threads", () -> loadReviewThreads(threads));
                AppModel.Effect.LoadViewedFiles viewed =
                        new AppModel.Effect.LoadViewedFiles(load.viewedId(), load.repo(), load.number());
                background("gh-luna-viewed-files", () -> loadViewedFiles(viewed));
            }
            case AppModel.Effect.LoadViewedFiles load ->
                background("gh-luna-viewed-files", () -> loadViewedFiles(load));
            case AppModel.Effect.MarkFileViewed mark -> background("gh-luna-mark-viewed", () -> markFileViewed(mark));
            case AppModel.Effect.ResolveThread resolve ->
                background("gh-luna-resolve-thread", () -> resolveThread(resolve));
            case AppModel.Effect.ReplyToReview reply -> background("gh-luna-review-reply", () -> replyToReview(reply));
            case AppModel.Effect.SubmitReview review -> background("gh-luna-submit-review", () -> submitReview(review));
            case AppModel.Effect.LoadReviewThreads load ->
                background("gh-luna-review-threads", () -> loadReviewThreads(load));
            case AppModel.Effect.EditReviewComment edit ->
                background("gh-luna-review-comment-edit", () -> editReviewComment(edit));
            case AppModel.Effect.DeleteReviewComment delete ->
                background("gh-luna-review-comment-delete", () -> deleteReviewComment(delete));
            case AppModel.Effect.CommentOnPullDiff comment ->
                background("gh-luna-review-comment", () -> commentOnPullDiff(comment));
            case AppModel.Effect.LoadCommits load -> background("gh-luna-commits", () -> loadCommits(load));
            case AppModel.Effect.LoadCommitDiff load -> background("gh-luna-commit-diff", () -> loadCommitDiff(load));
            case AppModel.Effect.LoadCommitComments load ->
                background("gh-luna-commit-comments", () -> loadCommitComments(load));
            case AppModel.Effect.LoadCommitChecks load ->
                background("gh-luna-commit-checks", () -> loadCommitChecks(load));
            case AppModel.Effect.EditCommitComment edit ->
                background("gh-luna-commit-comment-edit", () -> editCommitComment(edit));
            case AppModel.Effect.DeleteCommitComment delete ->
                background("gh-luna-commit-comment-delete", () -> deleteCommitComment(delete));
            case AppModel.Effect.CommentOnCommit comment ->
                background("gh-luna-commit-comment", () -> commentOnCommit(comment));
            case AppModel.Effect.LoadHistory load -> background("gh-luna-history", () -> loadHistory(load));
            case AppModel.Effect.LoadStats load -> background("gh-luna-stats", () -> loadStats(load));
            case AppModel.Effect.LoadGitSettings load ->
                background("gh-luna-git-settings", () -> loadGitSettings(load));
            case AppModel.Effect.LoadHistoryTags load ->
                background("gh-luna-history-tags", () -> loadHistoryTags(load));
            case AppModel.Effect.SearchCommits search ->
                background("gh-luna-commit-search", () -> searchCommits(search));
            case AppModel.Effect.LoadTaggedCommits load ->
                background("gh-luna-tagged-commits", () -> loadTaggedCommits(load));
            case AppModel.Effect.LoadCloneGraph load -> background("gh-luna-clone-graph", () -> loadCloneGraph(load));
            case AppModel.Effect.LoadGitHubBranches load ->
                background("gh-luna-github-branches", () -> loadGitHubBranches(load));
            case AppModel.Effect.LoadCompare load -> background("gh-luna-compare", () -> loadCompare(load));
            case AppModel.Effect.LoadCompareCommits load ->
                background("gh-luna-compare-commits", () -> loadCompareCommits(load));
            case AppModel.Effect.LoadCheckRollups load ->
                background("gh-luna-check-rollups", () -> loadCheckRollups(load));
            case AppModel.Effect.LoadTags load -> background("gh-luna-tags", () -> loadTags(load));
            case AppModel.Effect.CreateTag create -> background("gh-luna-new-tag", () -> createTag(create));
            case AppModel.Effect.PushTag push -> background("gh-luna-push-tag", () -> pushTag(push));
            case AppModel.Effect.ReadClone read -> background("gh-luna-read-clone", () -> readClone(read));
            case AppModel.Effect.LoadStashDiff load -> background("gh-luna-stash-diff", () -> loadStashDiff(load));
            case AppModel.Effect.ChangeClone change -> background("gh-luna-change-clone", () -> changeClone(change));
            case AppModel.Effect.CheckGitHubTag check -> background("gh-luna-check-tag", () -> checkGitHubTag(check));
            case AppModel.Effect.CreateGitHubTag create ->
                background("gh-luna-github-tag", () -> createGitHubTag(create));
            case AppModel.Effect.FindTagReleases find ->
                background("gh-luna-tag-releases", () -> findTagReleases(find));
            case AppModel.Effect.DeleteTags delete -> background("gh-luna-delete-tags", () -> deleteTags(delete));
            case AppModel.Effect.LoadRuns load -> background("gh-luna-runs", () -> loadRuns(load));
            case AppModel.Effect.LoadWorkflows load -> background("gh-luna-workflows", () -> loadWorkflows(load));
            case AppModel.Effect.LoadSecurityAlerts load ->
                background("gh-luna-security", () -> loadSecurityAlerts(load));
            case AppModel.Effect.LoadMoreSecurityAlerts load ->
                background("gh-luna-security-more", () -> loadMoreSecurityAlerts(load));
            case AppModel.Effect.LoadAlertFixes load -> background("gh-luna-alert-fixes", () -> loadAlertFixes(load));
            case AppModel.Effect.LoadSecurityAlert load ->
                background("gh-luna-security-alert", () -> loadSecurityAlert(load));
            case AppModel.Effect.LoadFixingPull load -> background("gh-luna-fixing-pull", () -> loadFixingPull(load));
            case AppModel.Effect.DismissAlerts dismiss ->
                background("gh-luna-dismiss-alerts", () -> dismissAlerts(dismiss));
            case AppModel.Effect.ReopenAlert reopen -> background("gh-luna-reopen-alert", () -> reopenAlert(reopen));
            case AppModel.Effect.DismissAlert dismiss ->
                background("gh-luna-dismiss-alert", () -> dismissAlert(dismiss));
            case AppModel.Effect.LoadJobs load -> background("gh-luna-jobs", () -> loadJobs(load));
            case AppModel.Effect.LoadArtifacts load -> background("gh-luna-artifacts", () -> loadArtifacts(load));
            case AppModel.Effect.LoadRun load -> background("gh-luna-run", () -> loadRun(load));
            case AppModel.Effect.LoadReleases load -> background("gh-luna-releases", () -> loadReleases(load));
            case AppModel.Effect.LoadMoreReleases load ->
                background("gh-luna-more-releases", () -> loadMoreReleases(load));
            case AppModel.Effect.LoadDiscussions load -> background("gh-luna-discussions", () -> loadDiscussions(load));
            case AppModel.Effect.DiscussionDestinations load ->
                background(
                        "gh-luna-discussion-destinations",
                        () -> read(
                                () -> discussions.destinations(load.repo()),
                                result -> model.discussions().destinations(load.requestId(), result),
                                error -> model.discussions().destinationFailure(load.requestId(), error)));
            case AppModel.Effect.DiscussionForm load ->
                background(
                        "gh-luna-discussion-form",
                        () -> read(
                                () -> discussions.form(load.repo(), load.category()),
                                result -> model.discussions().form(load.requestId(), result, Optional.empty()),
                                error -> model.discussions()
                                        .form(load.requestId(), load.category().template("", ""), Optional.of(error))));
            case AppModel.Effect.CreateDiscussion create ->
                background(
                        "gh-luna-create-discussion",
                        () -> read(
                                () -> discussions.create(
                                        create.repositoryId(), create.categoryId(), create.title(), create.body()),
                                result -> run(model.discussions().created(create.requestId(), result)),
                                error -> model.discussions().creationFailed(create.requestId(), error)));
            case AppModel.Effect.DiscussionLabels load ->
                background(
                        "gh-luna-discussion-labels",
                        () -> read(
                                () -> discussions.labels(load.repo()),
                                labels -> model.discussions().labels(load.requestId(), labels),
                                message -> model.discussions().labelsFailed(load.requestId(), message)));
            case AppModel.Effect.RunDiscussion change ->
                background(
                        "gh-luna-discussion-change",
                        () -> read(
                                () -> changeDiscussion(change),
                                result -> {
                                    if (result instanceof DiscussionOperation.Refresh refresh)
                                        run(model.discussions().refreshAfter(change.requestId(), refresh));
                                    else model.discussions().changed(change.requestId(), result);
                                },
                                message -> model.discussions().failed(change.requestId(), message)));
            case AppModel.Effect.FindDiscussion find ->
                background(
                        "gh-luna-find-discussion",
                        () -> read(
                                () -> discussions.byTitle(find.repo(), find.title()),
                                found -> run(model.discussions().foundTitle(find.requestId(), find.title(), found)),
                                error -> model.discussions().onFoundFailure(find.requestId(), error)));
            case AppModel.Effect.LoadDiscussion load -> background("gh-luna-discussion", () -> loadDiscussion(load));
            case AppModel.Effect.LoadMoreDiscussions load ->
                background("gh-luna-more-discussions", () -> loadMoreDiscussions(load));
            case AppModel.Effect.SearchDiscussions search ->
                background(
                        "gh-luna-discussion-search",
                        () -> read(
                                () -> discussions.search(search.terms(), search.after(), search.pages()),
                                found -> model.discussions().onFound(search.requestId(), found, search.pages()),
                                message -> model.discussions().onFoundFailure(search.requestId(), message)));
            case AppModel.Effect.LoadDiscussionCategories load ->
                background(
                        "gh-luna-discussion-categories",
                        () -> read(
                                () -> discussions.categories(load.repo()),
                                found -> model.discussions().onCategories(load.requestId(), found),
                                message -> model.discussions().onCategoriesFailure(load.requestId(), message)));
            case AppModel.Effect.LoadRelease load -> background("gh-luna-release", () -> loadRelease(load));
            case AppModel.Effect.Copy copy -> background("gh-luna-copy", () -> copy(copy));
            case AppModel.Effect.FindAgents find -> agents.find(find.requestId(), find.folder());
            case AppModel.Effect.ListModels list -> agents.models(list.requestId(), list.kind(), list.folder());
            case AppModel.Effect.ReadQuotas read -> agents.quotas(read.requestId(), read.kinds(), read.folder());
            case AppModel.Effect.LoadAgentPull load ->
                background(
                        "gh-luna-agent-pull",
                        () -> read(
                                () -> pulls.files(load.repo(), load.number()),
                                files -> model.agents().onAgentPullFiles(load.requestId(), Optional.of(files)),
                                _ -> model.agents().onAgentPullFiles(load.requestId(), Optional.empty())));
            case AppModel.Effect.LoadAgentPullHead load ->
                part(
                        () -> pulls.pullAlone(load.repo(), load.number()),
                        head -> model.agents().onAgentPullHead(load.requestId(), head),
                        message -> model.agents().onAgentPullFailure(load.requestId(), message));
            case AppModel.Effect.LoadAgentThread load ->
                part(
                        () -> pulls.threadDetail(load.threadId()),
                        detail -> model.agents().onAgentThread(load.requestId(), detail),
                        message -> model.agents().onAgentThreadFailure(load.requestId(), message));
            case AppModel.Effect.FindOwnForks find ->
                part(
                        () -> infos.ownForks(find.repo()),
                        forks -> model.agents().onForks(find.requestId(), forks),
                        _ -> model.agents().onForksUnread(find.requestId()));
            case AppModel.Effect.CheckCopilot check ->
                part(
                        () -> issues.copilotTarget(check.repo(), check.number()),
                        target -> model.agents().onCopilotTarget(check.requestId(), target),
                        message -> model.agents().onCopilotUnavailable(check.requestId(), message));
            case AppModel.Effect.AssignCopilot assign ->
                part(
                        () -> {
                            issues.assignCopilot(
                                    assign.repo(), assign.number(), assign.target(), assign.instructions());
                            return true;
                        },
                        _ -> run(model.agents().onCopilotAssigned(assign.requestId(), Optional.empty())),
                        message -> run(model.agents().onCopilotAssigned(assign.requestId(), Optional.of(message))));
            case AppModel.Effect.LoadAgentIssue load -> {
                part(
                        () -> issues.issue(load.repo(), load.number()),
                        head -> model.agents().onAgentIssueHead(load.requestId(), head),
                        message ->
                                model.agents().onAgentIssueFailure(load.requestId(), IssueScreen.Part.HEAD, message));
                part(
                        () -> pulls.issueComments(load.repo(), load.number()),
                        comments -> model.agents().onAgentIssueComments(load.requestId(), comments),
                        message -> model.agents()
                                .onAgentIssueFailure(load.requestId(), IssueScreen.Part.COMMENTS, message));
            }
            case AppModel.Effect.TrustAgentFolder trust -> agents.trust(trust.requestId(), trust.seen());
            case AppModel.Effect.TrustGitFolder trust -> agents.trustGit(trust.requestId(), trust.folder());
            case AppModel.Effect.AskAgent ask ->
                agents.ask(ask.runId(), ask.kind(), ask.model(), ask.folder(), ask.session(), ask.prompt());
            case AppModel.Effect.OpenAgent open ->
                agents.open(open.runId(), open.kind(), open.folder(), open.session(), open.title());
            case AppModel.Effect.StopAgent stop -> agents.stop(stop.runId());
            case AppModel.Effect.TabAgent talk ->
                agents.talk(
                        talk.runId(),
                        talk.kind(),
                        talk.model(),
                        talk.folder(),
                        talk.session(),
                        talk.tab(),
                        talk.message(),
                        talk.title(),
                        talk.focus(),
                        Optional.of(talk.subject()));
            case AppModel.Effect.StopTab stop -> agents.stopTab(stop.runId());
            case AppModel.Effect.CloseTab close ->
                agents.closeTab(
                        close.runId(), close.kind(), close.folder(), close.session(), close.tab(), close.title());
            case AppModel.Effect.PrepareTask prepare ->
                background("gh-luna-prepare", () -> {
                    try {
                        var seen = tasks.prepare(prepare.task(), "HEAD");
                        post(() -> run(model.agents().onPrepared(prepare.id(), seen)));
                    } catch (IOException | RuntimeException error) {
                        taskFailed(prepare.id(), error, prepare);
                    }
                });
            case AppModel.Effect.LaunchTask launch ->
                background("gh-luna-launch", () -> {
                    try {
                        var opened = tasks.launch(launch.task(), launch.model());
                        post(() -> run(model.agents().onLaunched(launch.id(), opened)));
                    } catch (IOException | RuntimeException error) {
                        taskFailed(launch.id(), error, launch);
                    }
                });
            case AppModel.Effect.CleanTask clean -> {
                agents.forget(clean.id());
                run(model.agents().onCleaned(clean.id(), Optional.empty()));
            }
            case AppModel.Effect.RemoveTask remove ->
                agents.removeTask(remove.id(), remove.task(), remove.tab(), remove.discard());
            case AppModel.Effect.ReadCheckouts read ->
                background("gh-luna-checkouts", () -> {
                    Map<Path, AgentState.Checkout> found = checkouts.read(read.folders());
                    post(() -> run(model.agents().onCheckouts(read.requestId(), found)));
                });
            case AppModel.Effect.LoadCloudSessions load ->
                part(
                        () -> cloud.sessions(load.taskId()),
                        sessions -> model.agents().onCloudSessions(load.requestId(), sessions),
                        message -> model.agents().onCloudSessionsFailure(load.requestId(), message));
            case AppModel.Effect.StopCloud stop ->
                part(
                        () -> {
                            cloud.stop(stop.repo(), stop.branch());
                            return true;
                        },
                        _ -> run(model.agents().onCloudStopped(Optional.empty())),
                        message -> run(model.agents().onCloudStopped(Optional.of(message))));
            case AppModel.Effect.DeleteCloud delete ->
                background("gh-luna-cloud-delete", () -> {
                    Map<String, String> refused = new LinkedHashMap<>();
                    for (String id : delete.taskIds()) {
                        try {
                            cloud.delete(id);
                        } catch (IOException | RuntimeException failure) {
                            refused.put(id, messageOf(failure));
                        }
                    }
                    post(() -> run(model.agents().onCloudDeleted(delete.taskIds(), refused)));
                });
            case AppModel.Effect.SaveHiddenSessions save ->
                background("gh-luna-hidden-sessions", () -> {
                    try {
                        hiddenSessions.write(save.hidden());
                    } catch (IOException | RuntimeException failure) {
                        post(() -> model.agents().onHiddenUnsaved(messageOf(failure)));
                    }
                });
            case AppModel.Effect.FollowCloudLog follow -> followLog(follow);
            case AppModel.Effect.WaitCloud wait ->
                background("gh-luna-cloud-wait", () -> {
                    try {
                        Thread.sleep(wait.delay());
                        post(() -> run(model.agents().onCloudPoll(wait.requestId())));
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            case AppModel.Effect.ReadCloud read -> readCloud(read.requestId(), read.repos());
            case AppModel.Effect.CheckAgents check -> {
                readCloud(check.requestId(), check.repos());
                background("gh-luna-agents-check", () -> {
                    agents.check(check.requestId());
                    agents.checkWorktrees(check.worktrees());
                    try {
                        var saved = tasks.recover();
                        post(() -> run(model.agents().recovered(check.requestId(), saved)));
                        readResumed(check.requestId());
                    } catch (IOException | RuntimeException error) {
                        post(() ->
                                run(model.agents().onAgentsChecked(check.requestId(), Optional.of(messageOf(error)))));
                    }
                });
            }
            case AppModel.Effect.ReadResumed read ->
                background("gh-luna-agents-resumed", () -> {
                    try {
                        Thread.sleep(read.delay());
                        readResumed(read.requestId());
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                });
            case AppModel.Effect.FocusResumed focus ->
                background("gh-luna-agent-focus", () -> {
                    Optional<String> failure;
                    try {
                        failure = tasks.focus(focus.pane()) ? Optional.empty() : Optional.of("it is gone");
                    } catch (IOException | RuntimeException error) {
                        failure = Optional.of(messageOf(error));
                    }
                    Optional<String> refusal = failure;
                    post(() -> run(model.agents().onResumedFocused(focus.rowId(), refusal)));
                });
            case AppModel.Effect.Diagnose diagnose ->
                background("gh-luna-doctor", () -> {
                    Diagnosis diagnosis = doctor.diagnose(diagnose.fresh());
                    post(() -> model.onDiagnosis(diagnose.requestId(), diagnosis));
                });
            case AppModel.Effect.LoadJobLog load -> background("gh-luna-log", () -> loadJobLog(load));
            case AppModel.Effect.ReadJob read -> background("gh-luna-job", () -> readJob(read));
            case AppModel.Effect.LoadAuthorCount load ->
                background("gh-luna-author-count", () -> loadAuthorCount(load));
            case AppModel.Effect.WaitJob wait -> background("gh-luna-job-wait", () -> waitJob(wait));
            case AppModel.Effect.LoadDispatch load -> background("gh-luna-dispatch-form", () -> loadDispatch(load));
            case AppModel.Effect.Dispatch dispatch -> background("gh-luna-dispatch", () -> dispatch(dispatch));
            case AppModel.Effect.LoadRunApproval load ->
                background("gh-luna-run-approval", () -> loadRunApproval(load));
            case AppModel.Effect.ApproveRuns approve -> background("gh-luna-approve-runs", () -> approveRuns(approve));
            case AppModel.Effect.RerunJob rerun -> background("gh-luna-rerun-job", () -> rerunJob(rerun));
            case AppModel.Effect.RerunRun rerun -> background("gh-luna-rerun-run", () -> rerunRun(rerun));
            case AppModel.Effect.CancelRun cancel -> background("gh-luna-cancel-run", () -> cancelRun(cancel));
            case AppModel.Effect.LoadTopics load -> background("gh-luna-topics", () -> loadTopics(load));
            case AppModel.Effect.LoadSettings load -> background("gh-luna-settings", () -> loadSettings(load));
            case AppModel.Effect.ChangeSettings change ->
                background("gh-luna-settings-change", () -> changeSettings(change));
            case AppModel.Effect.ChangeTopic change -> background("gh-luna-topic", () -> changeTopic(change));
            case AppModel.Effect.LoadYearCommits load ->
                countReads.add(
                        new CountRead(load.requestId(), background("gh-luna-commits", () -> loadYearCommits(load))));
            case AppModel.Effect.LoadCommitActivity load ->
                countReads.add(new CountRead(
                        load.requestId(), background("gh-luna-activity", () -> loadCommitActivity(load))));
            case AppModel.Effect.LoadWatch load -> background("gh-luna-watching", () -> loadWatch(load));
            case AppModel.Effect.Watch watch -> background("gh-luna-watch", () -> watch(watch));
            case AppModel.Effect.FindUpstream find -> background("gh-luna-upstream", () -> findUpstream(find));
            case AppModel.Effect.FindForks find -> background("gh-luna-forks", () -> findForks(find));
            case AppModel.Effect.CreateFork fork -> background("gh-luna-fork", () -> createFork(fork));
            case AppModel.Effect.CheckForks check -> background("gh-luna-check-forks", () -> checkForks(check));
            case AppModel.Effect.ChangeRepos change -> background("gh-luna-change-repos", () -> changeRepos(change));
            case AppModel.Effect.DeleteClone delete -> background("gh-luna-delete-clone", () -> deleteClone(delete));
            case AppModel.Effect.OpenUrl open -> background("gh-luna-browser", () -> openInBrowser(open.url()));
            case AppModel.Effect.LoadIssueTemplates load ->
                background("gh-luna-templates", () -> loadIssueTemplates(load));
            case AppModel.Effect.CreateIssue create -> background("gh-luna-new-issue", () -> createIssue(create));
            case AppModel.Effect.LoadInbox load -> background("gh-luna-inbox", () -> loadInbox(load));
            case AppModel.Effect.LoadFeed load -> background("gh-luna-feed", () -> loadFeed(load));
            case AppModel.Effect.WaitFeed wait -> background("gh-luna-feed-wait", () -> waitFeed(wait));
            case AppModel.Effect.SaveFeedFilter save -> background("gh-luna-feed-filter", () -> saveFeedFilter(save));
            case AppModel.Effect.RunInbox triage -> background("gh-luna-inbox-change", () -> performInbox(triage));
            case AppModel.Effect.RunBulk bulk -> background("gh-luna-bulk", () -> performBulk(bulk));
            case AppModel.Effect.Batch batch -> batch.effects().forEach(this::run);
            case AppModel.Effect.Nothing _ -> {}
        }
    }

    /** Blocking. When Herdr does not answer, the rows stay as they were. */
    private void readResumed(long requestId) {
        Optional<List<ResumedAgent>> found = Optional.empty();
        try {
            found = Optional.of(
                    tasks.resumed(worktree -> finder.enclosing(worktree).map(CloneFinder.LocalClone::repo)));
        } catch (IOException | RuntimeException unread) {
            // Looked for again while some are listed
        }
        Optional<List<ResumedAgent>> answer = found;
        post(() -> run(model.agents().onResumed(requestId, answer)));
    }

    /** Runs off the render thread. Results are handed back to the render thread, one call per step. */
    private void load(AppModel.Effect.Load load) {
        // Local scan first: it is fast and shows something while GitHub answers
        List<CloneFinder.LocalClone> locals;
        try {
            locals = finder.scan(load.root(), CloneFinder.DEFAULT_DEPTH);
        } catch (RuntimeException unreadable) {
            // A folder that cannot be read must not stop GitHub's list from loading
            locals = List.of();
        }
        List<CloneFinder.LocalClone> found = locals;
        post(() -> model.onLocals(load.requestId(), found));

        // The organisation list is asked beside the scope's repositories, which then show their saved copy at once. A
        // local scope asks GitHub for nothing.
        if (!(load.scope() instanceof RepoScope.Local)) {
            background("gh-luna-owners", () -> {
                RepoListing owners = safely(lister::owners);
                post(() -> model.onOwners(load.requestId(), owners));
            });
        }

        RepoListing listing = safely(() ->
                lister.list(load.scope(), partial -> post(() -> model.onRemote(load.requestId(), partial))));
        post(() -> model.onRemote(load.requestId(), listing));
        if (listing instanceof RepoListing.Listed listed) {
            Set<RepoRef> gone = findGone(locals, listed, load.scope());
            post(() -> model.onGone(load.requestId(), gone));
        }
    }

    /** Clones checked at once against GitHub: quick for a folder of clones, polite to the rate limit. */
    static final int GONE_PARALLELISM = 8;

    /** Repositories changed at once in a bulk change: each one asks GitHub or git, so a few overlap without flooding either. */
    static final int REPO_CHANGE_PARALLELISM = 8;

    /**
     * The repositories of the clones in scope that GitHub's list left out and that GitHub answers "not found" for. A
     * clone is in scope when one repository its remotes name is, and then every one of them is asked about (a fork's
     * parent too), so a clone can be found wholly gone. A repository the list holds is never asked about, and any other
     * answer (a network error, a rejected token) keeps a repository off the result.
     */
    private Set<RepoRef> findGone(List<CloneFinder.LocalClone> locals, RepoListing.Listed listed, RepoScope scope) {
        Set<RepoRef> listedRepos = Set.copyOf(listed.repos());
        List<RepoRef> unknown = locals.stream()
                .filter(clone -> clone.repos().stream()
                        .anyMatch(repo -> RepoScope.includes(scope, repo, Optional.of(listed.login()))))
                .flatMap(clone -> clone.repos().stream())
                .filter(repo -> !listedRepos.contains(repo))
                .distinct()
                .toList();
        if (unknown.isEmpty()) {
            return Set.of();
        }
        return throttledAll(
                        unknown,
                        GONE_PARALLELISM,
                        repo -> safelyInfo(() -> infos.details(repo)) instanceof RepoInfo.Gone
                                ? Optional.of(repo)
                                : Optional.<RepoRef>empty())
                .stream()
                .flatMap(Optional::stream)
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Runs {@code work} on each item, {@code parallelism} at a time. The results keep the order of the items. */
    private static <T, R> List<R> throttledAll(List<T> items, int parallelism, Function<T, R> work) {
        Semaphore slots = new Semaphore(parallelism);
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<CompletableFuture<R>> pending = items.stream()
                    .map(item -> CompletableFuture.supplyAsync(
                            () -> {
                                slots.acquireUninterruptibly();
                                try {
                                    return work.apply(item);
                                } finally {
                                    slots.release();
                                }
                            },
                            pool))
                    .toList();
            return pending.stream().map(CompletableFuture::join).toList();
        }
    }

    /** Each list is read and reported on its own, so a failed or slow one does not hide the other. */
    private void loadWork(AppModel.Effect.LoadWork load) {
        long id = load.requestId();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            if (load.pullPages() > 0) {
                pool.execute(() -> showing(
                        report -> work.pullRequests(
                                load.repo(), load.closedPulls(), load.pullPages(), !load.fresh(), report),
                        items -> post(() -> model.onPulls(id, items))));
            }
            if (load.issuePages() > 0) {
                pool.execute(() -> showing(
                        report ->
                                work.issues(load.repo(), load.closedIssues(), load.issuePages(), !load.fresh(), report),
                        items -> post(() -> model.onIssues(id, items))));
            }
        } finally {
            post(() -> model.onWorkDone(id));
        }
    }

    /** The next pages of one list, added to its end; a failure leaves the list as it is and says why. */
    private void loadMoreWork(AppModel.Effect.LoadMoreWork load) {
        Items items;
        try {
            items = shown(work.morePages(load.repo(), load.pullRequests(), load.closed(), load.after()));
        } catch (SignInRequired needed) {
            items = new Items.NeedsSignIn();
        } catch (IOException | RuntimeException failure) {
            items = new Items.Failed(messageOf(failure));
        }
        Items answer = items;
        post(() -> model.onMoreWork(load.requestId(), load.listsId(), load.pullRequests(), answer));
    }

    /** GitHub's repository search for the filter of the repository list; a spent search limit says when it searches again. */
    private void searchRepos(AppModel.Effect.SearchRepos search) {
        try {
            FoundRepos found = lister.search(search.terms());
            post(() -> model.onRepoSearch(search.requestId(), found));
        } catch (SearchLimited limited) {
            String message = "GitHub's search limit is spent until " + LIMIT_RESET.format(limited.resetAt());
            post(() -> model.onRepoSearchFailed(search.requestId(), message));
        } catch (SignInRequired needed) {
            post(() -> model.onRepoSearchFailed(search.requestId(), "sign in to GitHub"));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onRepoSearchFailed(search.requestId(), message));
        }
    }

    /** GitHub's search for the keyword of a tab; a spent search limit says when GitHub searches again. */
    private void searchWork(AppModel.Effect.SearchWork search) {
        Items answer = findWork(search.terms(), search.from(), search.count());
        post(() -> model.onSearchWork(search.requestId(), search.pullRequests(), search.from(), answer));
    }

    private void searchCode(AppModel.Effect.SearchCode search) {
        read(
                () -> {
                    try {
                        return contents.searchCode(search.terms(), search.page());
                    } catch (SearchLimited limited) {
                        throw new IOException(
                                "GitHub allows 10 code searches a minute: search again after "
                                        + LIMIT_RESET.format(limited.resetAt()),
                                limited);
                    }
                },
                found -> model.onCodeSearch(search.requestId(), found),
                message -> model.onCodeSearchFailure(search.requestId(), message));
    }

    private Items findWork(String terms, int from, int count) {
        Items items;
        try {
            items = shown(work.find(terms, from, count));
        } catch (SearchLimited limited) {
            items = new Items.Failed("GitHub's search limit is spent until " + LIMIT_RESET.format(limited.resetAt()));
        } catch (SignInRequired needed) {
            items = new Items.NeedsSignIn();
        } catch (IOException | RuntimeException failure) {
            items = new Items.Failed(messageOf(failure));
        }
        return items;
    }

    private void loadDashboard(AppModel.Effect.LoadDashboard load) {
        try {
            work.dashboard(load.owner(), load.refresh(), new WorkClient.DashboardReporter() {
                @Override
                public void listed(WorkClient.Query query, WorkClient.Listed listed) {
                    show(query, shown(listed));
                }

                @Override
                public void failed(WorkClient.Query query, Exception failure) {
                    show(query, unread(failure));
                }

                @Override
                public void decided(List<WorkItem> pulls) {
                    post(() -> model.onDashboardDecisions(load.requestId(), pulls));
                }

                private void show(WorkClient.Query query, Items items) {
                    post(() -> model.onDashboard(load.requestId(), groupOf(query), items));
                }
            });
        } finally {
            // After the last answer, the review decisions: the status bar stops saying it is refreshing
            for (Dashboard.Group group : Dashboard.Group.values()) {
                post(() -> model.onDashboardDone(load.requestId(), group));
            }
        }
    }

    private static Dashboard.Group groupOf(WorkClient.Query query) {
        return switch (query) {
            case MINE -> Dashboard.Group.MINE;
            case REVIEW -> Dashboard.Group.REVIEW;
            case ASSIGNED -> Dashboard.Group.ASSIGNED;
            case REVIEWED -> Dashboard.Group.REVIEWED;
        };
    }

    /**
     * Passes each answer to {@code show} as it arrives: a saved copy first, then GitHub's answer. A failure with no saved
     * copy becomes the state the views show.
     */
    private static void showing(Lister lister, Consumer<Items> show) {
        try {
            lister.list(listed -> show.accept(shown(listed)));
        } catch (IOException | RuntimeException failure) {
            show.accept(unread(failure));
        }
    }

    /** What a list with nothing to show says: how to sign in, or why GitHub could not answer. */
    private static Items unread(Exception failure) {
        return failure instanceof SignInRequired ? new Items.NeedsSignIn() : new Items.Failed(messageOf(failure));
    }

    /**
     * A saved copy that GitHub could not replace says so, with the time it was saved and why; so does a list GitHub
     * stopped giving partway.
     */
    private static Items shown(WorkClient.Listed listed) {
        Optional<String> notice = listed.failure()
                .map(reason -> listed.savedAt()
                        .map(savedAt -> "Saved copy from " + SAVED_AT.format(savedAt) + ": " + reason)
                        .orElse("GitHub stopped after " + listed.items().size() + ": " + reason));
        return new Items.Ready(listed.items(), notice, listed.more(), listed.pages(), listed.reading(), listed.total());
    }

    @FunctionalInterface
    private interface Lister {
        void list(Consumer<WorkClient.Listed> reporter) throws IOException;
    }

    private void findUpstream(AppModel.Effect.FindUpstream find) {
        RepoInfo info = safelyInfo(() -> infos.details(find.fork()));
        post(() -> run(model.onUpstream(find.requestId(), info)));
    }

    private void findForks(AppModel.Effect.FindForks find) {
        RepoForks found;
        try {
            found = infos.forks(find.repo(), find.login());
        } catch (RuntimeException failure) {
            found = RepoForks.failed(messageOf(failure));
        }
        RepoForks result = found;
        post(() -> run(model.onForks(find.requestId(), result)));
    }

    private void loadRepo(AppModel.Effect.LoadRepo load) {
        try {
            readRepo(load);
        } finally {
            post(() -> model.onRepoDone(load.requestId()));
        }
    }

    private void loadClone(AppModel.Effect.LoadClone load) {
        try {
            if (trusted(load.requestId(), load.path())) {
                readFiles(
                        load.requestId(),
                        load.path(),
                        beside(() -> readStatus(load.requestId(), load.path()).orElse(List.of())));
            }
        } finally {
            post(() -> model.onRepoDone(load.requestId()));
        }
    }

    private void readRepo(AppModel.Effect.LoadRepo load) {
        if (load.path().isEmpty()) {
            // A clone the scan missed (made outside gh-luna, or by an earlier run) is used rather than offered again
            Optional<Path> found = existingClone(load.root().resolve(load.repo().name()), load.repo());
            if (found.isPresent()) {
                post(() -> run(model.onFoundClone(load.requestId(), found.get())));
                return;
            }
        }
        // The clone is read beside GitHub's facts: its answers do not depend on them
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            load.path().ifPresent(path -> pool.submit(() -> readClone(load.requestId(), path)));
            RepoInfo info = safelyInfo(() -> infos.details(load.repo()));
            post(() -> run(model.onRepoInfo(load.requestId(), info)));
            if (info instanceof RepoInfo.Details) {
                // After the facts, so a fork shows at once
                try {
                    RepoInfoClient.LicenceAndWatch read = infos.licenceAndWatch(load.repo());
                    post(() -> model.onRepoLicenceAndWatch(load.requestId(), read));
                } catch (IOException | RuntimeException unread) {
                    post(() -> model.onRepoLicenceAndWatchFailed(load.requestId()));
                }
            }
        }
    }

    /**
     * The clone's git status, after a fetch so ahead and behind count against GitHub now, and beside it the files and the
     * README, which no fetch changes: on a slow network they do not wait for it.
     */
    private void readClone(long requestId, Path path) {
        if (!trusted(requestId, path)) {
            return;
        }
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            pool.submit(() -> {
                // A failed fetch is shown, and the local state is still read
                try {
                    git.fetch(path);
                } catch (IOException | RuntimeException failure) {
                    String message = "Could not fetch from GitHub: " + messageOf(failure);
                    post(() -> model.onRepoFailure(requestId, message));
                }
                readStatus(requestId, path);
            });
            readFiles(requestId, path, beside(() -> {
                try {
                    return git.status(path).deleted();
                } catch (IOException | RuntimeException unread) {
                    // Reported by the status read after the fetch
                    return List.of();
                }
            }));
        }
    }

    /**
     * Whether git may run in the clone, checked before any command that runs what the folder's own config names. A failed
     * check is left to the commands after it, which refuse to run with the same reason.
     */
    private boolean trusted(long requestId, Path path) {
        try {
            List<String> untrusted = git.untrusted(path);
            if (!untrusted.isEmpty()) {
                String message = UntrustedFolderException.message(untrusted);
                post(() -> model.onUntrusted(requestId, message));
                post(() -> model.onLocalReadmeFailure(requestId, message));
                return false;
            }
        } catch (IOException | RuntimeException unread) {
            // Reported by the commands that follow
        }
        return true;
    }

    /** The clone's git status, and the files it says are deleted; empty when git could not tell. */
    private Optional<List<String>> readStatus(long requestId, Path path) {
        try {
            GitStatus status = git.status(path)
                    .withRemotes(finder.remotes().read(path))
                    .withBlocked(blockedRemotes(path))
                    .withUntracking(hint(() -> git.untracking(path), Set.of()));
            post(() -> model.onGitStatus(requestId, status));
            return Optional.of(status.deleted());
        } catch (IOException | RuntimeException failure) {
            String message = "Could not read the clone: " + messageOf(failure);
            post(() -> model.onRepoFailure(requestId, message));
            return Optional.empty();
        }
    }

    /** The files git lists in the clone, with the {@code deleted} ones, then the README among those still there. */
    private void readFiles(long requestId, Path path, CompletableFuture<List<String>> deletions) {
        List<String> files;
        try {
            files = git.files(path);
        } catch (IOException | RuntimeException failure) {
            deletions.join();
            String message = "Could not list the files: " + messageOf(failure);
            post(() -> model.onRepoFailure(requestId, message));
            post(() -> model.onLocalReadmeFailure(requestId, message));
            return;
        }
        List<String> deleted = deletions.join();
        List<String> all = deleted.isEmpty()
                ? files
                : Stream.concat(files.stream(), deleted.stream()).toList();
        FileTree.Node root = FileTree.of(all).root();
        post(() -> model.onFiles(requestId, root));
        if (deleted.isEmpty()) {
            readLocalReadme(requestId, path, files);
            return;
        }
        Set<String> gone = Set.copyOf(deleted);
        readLocalReadme(
                requestId,
                path,
                files.stream().filter(file -> !gone.contains(file)).toList());
    }

    /**
     * What the GitHub Actions badges of a Markdown README say, read from GitHub after the README itself. A badge that
     * cannot be read stays a chip with its label only.
     */
    private void readBadges(long requestId, ContentClient.Readme readme) {
        if (!Readmes.markdown(readme.path())) {
            return;
        }
        Map<String, WorkflowBadge> found = new LinkedHashMap<>();
        for (String image : CommentText.workflowBadges(readme.text())) {
            WorkflowBadge.parse(image).ifPresent(badge -> found.put(image, badge));
        }
        List<String> images = List.copyOf(found.keySet());
        List<Optional<String>> read = actions.badges(List.copyOf(found.values()));
        Map<String, String> said = new LinkedHashMap<>();
        // A badge that could not be read is left out: its chip shows its label alone
        for (int index = 0; index < images.size(); index++) {
            String image = images.get(index);
            read.get(index).ifPresent(text -> said.put(image, text));
        }
        if (!said.isEmpty()) {
            Map<String, String> badges = Map.copyOf(said);
            post(() -> model.onBadges(requestId, badges));
        }
    }

    /** The clone's README as it is on disk, chosen among its files as GitHub chooses it. */
    private void readLocalReadme(long requestId, Path clone, List<String> files) {
        Optional<String> chosen = Readmes.choose(files);
        if (chosen.isEmpty()) {
            post(() -> model.onLocalReadme(requestId, Optional.empty()));
            return;
        }
        try {
            ContentClient.Readme readme = new ContentClient.Readme(chosen.get(), CloneFiles.read(clone, chosen.get()));
            post(() -> model.onLocalReadme(requestId, Optional.of(readme)));
            readBadges(requestId, readme);
        } catch (IOException | RuntimeException failure) {
            String message = chosen.get() + ": " + messageOf(failure);
            post(() -> model.onLocalReadmeFailure(requestId, message));
        }
    }

    /**
     * The clone of {@code repo} at {@code folder}, when the folder is one: a real folder with a {@code .git} folder and
     * a remote that names the repository. Reads only.
     */
    private Optional<Path> existingClone(Path folder, RepoRef repo) {
        return matchingRemote(finder, folder, repo).map(_ -> folder);
    }

    static Optional<String> matchingRemote(CloneFinder finder, Path folder, RepoRef repo) {
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        return finder.remotes().read(folder).stream()
                .map(GitHubRemotes.Remote::url)
                .filter(url -> GitHubRemotes.fromUrl(url).filter(repo::equals).isPresent())
                .findFirst();
    }

    /** gh's {@code git_protocol} for github.com, when gh is installed and has one. */
    private static Optional<String> ghProtocol() {
        try {
            Processes.Result result = Processes.run(
                    List.of("gh", "config", "get", "git_protocol", "-h", "github.com"),
                    Optional.empty(),
                    Map.of(),
                    false,
                    Duration.ofSeconds(5));
            return result.ok() && !result.output().isBlank()
                    ? Optional.of(result.output().strip())
                    : Optional.empty();
        } catch (IOException noGh) {
            return Optional.empty();
        }
    }

    /**
     * Clones into the scanned folder. A folder already there that is a clone of the repository is used as it is. An
     * upstream match returns empty while a separate confirmation waits to add the fork remote.
     */
    private Optional<OperationResult> cloneInto(AppModel.Effect.Run operation, List<String> knownUrls)
            throws IOException {
        Path destination = operation.root().resolve(operation.repo().name());
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            Optional<Path> found = existingClone(destination, operation.repo());
            if (found.isEmpty()) {
                Optional<String> upstream =
                        operation.forkParent().flatMap(parent -> matchingRemote(finder, destination, parent));
                if (upstream.isEmpty()) {
                    throw new IOException(
                            "No matching remote for " + operation.repo().fullName() + " in " + destination);
                }
                if (operation.operation() == RepoOperation.CLONE) {
                    post(() -> model.onUpstreamClone(
                            operation.requestId(), operation.forkParent().orElseThrow()));
                    return Optional.empty();
                }
                String url = CloneUrls.forRepo(operation.repo(), Optional.empty(), List.of(upstream.get()));
                String message = git.change(
                        destination, new CloneChange.AddRemote(operation.repo().owner(), url));
                return Optional.of(new OperationResult(
                        operation.requestId(), operation.operation(), true, message, Optional.of(destination)));
            }
            return Optional.of(new OperationResult(
                    operation.requestId(),
                    operation.operation(),
                    true,
                    "Already cloned in " + destination + ": using it",
                    found));
        }
        if (operation.operation() == RepoOperation.ADD_FORK_REMOTE) {
            throw new IOException("The upstream clone is no longer there");
        }
        String url = CloneUrls.forRepo(operation.repo(), ghProtocol(), knownUrls);
        try {
            git.clone(url, destination);
        } catch (IOException failure) {
            throw new IOException(CloneUrls.withHint(messageOf(failure)), failure);
        }
        return Optional.of(new OperationResult(
                operation.requestId(),
                operation.operation(),
                true,
                "Cloned " + url + " into " + destination,
                Optional.of(destination)));
    }

    private void perform(AppModel.Effect.Run operation, List<String> knownUrls) {
        OperationResult result;
        try {
            if (operation.operation() == RepoOperation.CLONE
                    || operation.operation() == RepoOperation.ADD_FORK_REMOTE) {
                Optional<OperationResult> cloned = cloneInto(operation, knownUrls);
                if (cloned.isEmpty()) {
                    return;
                }
                result = cloned.get();
            } else {
                result = new OperationResult(
                        operation.requestId(), operation.operation(), true, apply(operation), Optional.empty());
            }
        } catch (IOException | RuntimeException failure) {
            result = new OperationResult(
                    operation.requestId(),
                    operation.operation(),
                    false,
                    operation.operation().label() + " failed: " + messageOf(failure),
                    Optional.empty());
        }
        OperationResult done = result;
        post(() -> run(model.onOperationDone(done)));
    }

    /** Blocking. Runs an operation on the clone, or on the repository on GitHub, and says what it did. */
    private String apply(AppModel.Effect.Run operation) throws IOException {
        return switch (operation.operation()) {
            case CLONE, ADD_FORK_REMOTE -> throw new IllegalStateException("A clone answers with its folder");
            case UPDATE, PULL -> git.pull(clone(operation));
            case SWITCH_AND_UPDATE -> {
                git.switchTo(clone(operation), operation.defaultBranch(), operation.remote());
                yield "On " + operation.defaultBranch() + ". " + git.pull(clone(operation));
            }
            case RESET -> git.reset(clone(operation), operation.confirmed());
            case SWITCH_BRANCH -> {
                String branch = operation.branch().orElseThrow();
                git.switchTo(clone(operation), branch, operation.remote());
                // A local branch without an upstream has nothing to pull from: the switch alone is the change
                yield "On " + branch + ". "
                        + (git.hasUpstream(clone(operation))
                                ? git.pull(clone(operation))
                                : "It has no upstream to update from.");
            }
            case CREATE_BRANCH ->
                git.createBranch(clone(operation), operation.branch().orElseThrow());
            case TRACK_DEFAULT ->
                git.track(clone(operation), operation.remote().orElseThrow(), operation.defaultBranch());
            case UPDATE_DEFAULT -> git.updateBranch(clone(operation), operation.defaultBranch());
            case DELETE_BRANCH ->
                git.deleteBranches(
                        clone(operation),
                        operation.deletions(),
                        operation.kept(),
                        deletion -> checkouts.keepsBranch(clone(operation), deletion.branch()));
            case PUSH ->
                operation.remote().isPresent()
                        ? git.push(clone(operation), operation.remote().get(), true)
                        : git.push(clone(operation), pushRemote(clone(operation), operation.repo()));
            case SYNC_FORK -> infos.syncFork(operation.repo(), operation.defaultBranch());
            case TRUST -> {
                git.trust(clone(operation));
                yield "Trusted " + clone(operation) + ": git runs there until its own config or hooks change";
            }
            case STAR, UNSTAR -> {
                boolean starring = operation.operation() == RepoOperation.STAR;
                infos.star(operation.repo(), starring);
                yield (starring ? "Starred " : "Unstarred ") + operation.repo().fullName();
            }
        };
    }

    private static Path clone(AppModel.Effect.Run operation) {
        return operation.path().orElseThrow();
    }

    /**
     * Each part on its own thread, reported as soon as it arrives: a slow part never holds back the others. The checks
     * need the head commit, so they follow the head when both are asked for.
     */
    private void loadPull(AppModel.Effect.LoadPull load) {
        if (!load.delay().isZero()) {
            background("gh-luna-pull", () -> {
                try {
                    Thread.sleep(load.delay());
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                loadPull(load.now());
            });
            return;
        }
        long id = load.requestId();
        int number = load.number();
        Set<PullScreen.Part> parts = load.parts();
        if (parts.contains(PullScreen.Part.REVIEWS)) {
            part(
                    () -> pulls.reviews(load.repo(), number),
                    reviews -> run(model.onPullReviews(id, number, reviews)),
                    message -> run(model.onPullFailure(id, number, PullScreen.Part.REVIEWS, message)));
        }
        if (parts.contains(PullScreen.Part.COMMENTS)) {
            part(
                    () -> pulls.comments(load.repo(), number),
                    comments -> run(model.onPullComments(id, number, comments)),
                    message -> run(model.onPullFailure(id, number, PullScreen.Part.COMMENTS, message)));
        }
        if (parts.contains(PullScreen.Part.EVENTS)) {
            part(
                    () -> pulls.timeline(load.repo(), number),
                    events -> model.onPullEvents(id, number, events),
                    message -> run(model.onPullFailure(id, number, PullScreen.Part.EVENTS, message)));
        }
        if (parts.contains(PullScreen.Part.LINKED)) {
            part(
                    () -> issues.pullLinks(load.repo(), number),
                    linked -> model.onPullLinked(id, number, linked),
                    message -> run(model.onPullFailure(id, number, PullScreen.Part.LINKED, message)));
        }
        if (parts.contains(PullScreen.Part.HEAD)) {
            background("gh-luna-pull", () -> {
                PullRequest head;
                try {
                    head = pullWithSettings(load.repo(), number);
                } catch (IOException | RuntimeException failure) {
                    String message = messageOf(failure);
                    post(() -> {
                        run(model.onPullFailure(id, number, message));
                        if (parts.contains(PullScreen.Part.CHECKS)) {
                            run(model.onPullFailure(id, number, PullScreen.Part.CHECKS, message));
                        }
                    });
                    return;
                }
                post(() -> run(model.onPullHead(id, head)));
                if (parts.contains(PullScreen.Part.CHECKS)) {
                    loadChecks(load, head.headSha(), Optional.of(head.base()));
                }
            });
        } else if (parts.contains(PullScreen.Part.CHECKS)) {
            background("gh-luna-pull", () -> loadChecks(load, load.headSha().orElse(""), load.base()));
        }
    }

    /** The follower of the session log on screen, or the last one. */
    private long followedLog;

    private CloudLogs cloudLogs = new CloudLogs();

    private void followLog(AppModel.Effect.FollowCloudLog follow) {
        CloudLogs logs = new CloudLogs();
        cloudLogs = logs;
        long id = follow.requestId();
        followedLog = id;
        background("gh-luna-cloud-log", () -> {
            try {
                logs.follow(
                        follow.repo(),
                        follow.taskId(),
                        follow.sessionId(),
                        follow.login(),
                        lines -> post(() -> {
                            model.agents().onCloudLog(id, lines);
                            stopUnwantedLog();
                        }));
                post(() -> model.agents().onCloudLogEnded(id, Optional.empty()));
            } catch (IOException | RuntimeException failure) {
                post(() -> model.agents().onCloudLogEnded(id, Optional.of(messageOf(failure))));
            }
        });
    }

    /** Leaving the log, whichever way, ends the reading of it on this machine. */
    private void stopUnwantedLog() {
        if (followedLog != 0 && model.agents().followedLog() != followedLog) {
            followedLog = 0;
            cloudLogs.stop();
        }
    }

    private void readCloud(long id, List<RepoRef> repos) {
        background("gh-luna-cloud", () -> {
            try {
                var found = cloud.runs(repos, page -> post(() -> model.agents().onCloudProgress(id, page)));
                post(() -> run(model.agents().onCloudRuns(id, found)));
            } catch (SignInRequired | RejectedTokenException missing) {
                post(() -> model.agents().onCloudSignOut(id, messageOf(missing)));
            } catch (IOException | RuntimeException failure) {
                post(() -> model.agents().onCloudFailure(id, messageOf(failure)));
            }
        });
    }

    /** The issue, its comments and its timeline, each on its own thread and reported as soon as it arrives. */
    private void loadIssue(AppModel.Effect.LoadIssue load) {
        long id = load.requestId();
        int number = load.number();
        if (load.parts().contains(IssueScreen.Part.HEAD)) {
            part(
                    () -> issueHead(load.repo(), number),
                    issue -> run(model.onIssueHead(id, issue)),
                    message -> run(model.onIssueFailure(id, number, IssueScreen.Part.HEAD, message)));
        }
        if (load.parts().contains(IssueScreen.Part.LINKED)) {
            part(
                    () -> issues.development(load.repo(), number),
                    linked -> model.onIssueLinked(id, number, linked.items(), linked.branches()),
                    message -> run(model.onIssueFailure(id, number, IssueScreen.Part.LINKED, message)));
        }
        if (load.parts().contains(IssueScreen.Part.EVENTS)) {
            part(
                    () -> pulls.timeline(load.repo(), number),
                    events -> model.onIssueEvents(id, number, events),
                    message -> run(model.onIssueFailure(id, number, IssueScreen.Part.EVENTS, message)));
        }
        if (load.parts().contains(IssueScreen.Part.COMMENTS)) {
            part(
                    () -> pulls.issueComments(load.repo(), number),
                    comments -> run(model.onIssueComments(id, number, comments)),
                    message -> run(model.onIssueFailure(id, number, IssueScreen.Part.COMMENTS, message)));
        }
    }

    /** The one place an issue changes on GitHub: only a change the user confirmed on the screen reaches it. */
    private void performIssue(AppModel.Effect.RunIssue run) {
        PullActionResult done = act(run.requestId(), run.operation(), run.number(), () -> switch (run.operation()) {
            case CLOSE, CLOSE_NOT_PLANNED -> {
                issues.closeIssue(run.repo(), run.number(), closeReason(run.operation()));
                yield closedMessage(run.operation(), run.number());
            }
            case REOPEN -> {
                issues.reopenIssue(run.repo(), run.number());
                yield "Reopened #" + run.number();
            }
            case TRANSFER -> {
                var target = chosen(run.change(), PullChange.Transfer.class, "No destination chosen")
                        .target();
                int number = issues.transfer(target);
                yield "Transferred #" + run.number() + " to " + target.repo() + "#" + number;
            }
            case PIN, UNPIN -> {
                issues.pin(run.repo(), run.number(), run.operation() == PullOperation.PIN);
                yield pinnedMessage(run.operation(), run.number());
            }
            case RELATE -> {
                PullChange.Relate relate =
                        chosen(run.change(), PullChange.Relate.class, "No relationship chosen on #" + run.number());
                Linked other = relate.other();
                issues.relate(run.repo(), run.number(), other.relation(), other.repo(), other.number(), relate.add());
                yield RelationText.done(run.number(), relate);
            }
            case APPROVE, WITHDRAW_REVIEW, MERGE, ADMIN_MERGE ->
                throw new IllegalStateException(run.operation().label() + " is for pull requests");
            default -> shared(run.operation(), run.repo(), run.number(), run.change(), true);
        });
        post(() -> run(model.onIssueActionDone(done)));
    }

    /** How long to wait between two looks at a new fork, which GitHub fills after it answered. */
    private static final Duration FORK_PAUSE = Duration.ofSeconds(2);

    /**
     * Creates a branch for an issue, in a fork made first when the user confirmed one, then switches the clone to it.
     * Each step that fails after another worked says what was done.
     */
    private void linkBranch(AppModel.Effect.LinkBranch run) {
        PullActionResult done = act(run.requestId(), PullOperation.LINK_BRANCH, run.number(), () -> {
            PullChange.LinkBranch change = run.change();
            RepoRef target = change.target();
            String forked = "";
            IssueClient.CreatedBranch created;
            if (change.source().needsFork()) {
                target =
                        infos.createFork(change.source().repo(), change.source().login(), false);
                forked = "Forked into " + target.fullName() + ". ";
            }
            try {
                if (!forked.isEmpty()) {
                    issues.awaitFork(target, FORK_PAUSE);
                }
                created = issues.createBranch(change.source(), target, change.base(), change.name());
            } catch (IOException | RuntimeException failure) {
                if (forked.isEmpty()) {
                    throw failure;
                }
                throw new IOException(forked + "The branch was not created: " + messageOf(failure), failure);
            }
            String message = forked + "Created " + change.name() + " in " + target.fullName()
                    + (created.linked()
                            ? ", linked to #" + run.number() + ". "
                            : ", not linked to #" + run.number() + " (" + created.reason() + "). ");
            return message + switched(run);
        });
        post(() -> run(model.onIssueActionDone(done)));
    }

    /** The branch is on GitHub by now: a clone that cannot switch to it does not make its creation a failure. */
    private String switched(AppModel.Effect.LinkBranch run) {
        if (run.checkout().isEmpty()) {
            return "The clone did not switch: " + run.stays().orElse("no remote has the branch");
        }
        try {
            return git.checkOut(
                    run.checkout().get(),
                    new PullCheckout(
                            run.number(),
                            run.remote().orElseThrow(),
                            Optional.of(run.change().name())));
        } catch (IOException | RuntimeException failure) {
            return "The clone did not switch: " + messageOf(failure);
        }
    }

    private void loadIssueTemplates(AppModel.Effect.LoadIssueTemplates load) {
        read(
                () -> issues.issueTemplates(load.repo()),
                templates -> model.onIssueTemplates(load.requestId(), templates),
                message -> model.onIssueTemplatesFailure(load.requestId(), message));
    }

    private void createIssue(AppModel.Effect.CreateIssue create) {
        try {
            IssueDraft.Created created = issues.createIssue(create.repo(), create.draft());
            Optional<String> unlinked = Optional.empty();
            if (create.parent().isPresent()) {
                try {
                    issues.addSubIssue(create.repo(), create.parent().get(), created.id());
                } catch (IOException | RuntimeException failure) {
                    unlinked = Optional.of(messageOf(failure));
                }
            }
            Optional<String> reason = unlinked;
            post(() -> run(model.onIssueCreated(create.requestId(), created, reason)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onIssueRefused(create.requestId(), message));
        }
    }

    private void loadBranches(AppModel.Effect.LoadBranches load) {
        read(
                () -> git.branches(load.checkout()),
                branches -> run(model.onBranches(load.requestId(), branches)),
                message -> model.onBranchesFailure(load.requestId(), message));
    }

    private void loadBranchPulls(AppModel.Effect.LoadBranchPulls load) {
        read(
                () -> branches.branchPulls(load.repos(), load.branches(), load.owners()),
                found -> model.onBranchPulls(load.requestId(), load.branches(), found),
                message -> model.onBranchPullsFailure(load.requestId(), message));
    }

    private void countLostCommits(AppModel.Effect.CountLostCommits count) {
        read(
                () -> git.lostByEach(count.checkout(), count.choices()),
                lost -> model.onLostCommits(count.requestId(), lost),
                message -> model.onLostCommitsFailure(count.requestId(), message));
    }

    private void commit(AppModel.Effect.CommitChanges commit) {
        try {
            String id = git.commit(commit.checkout(), commit.message(), commit.paths(), commit.amend());
            String files = commit.paths().isEmpty()
                    ? "every change"
                    : commit.paths().size() == 1
                            ? commit.paths().getFirst()
                            : commit.paths().size() + " files";
            String text = (commit.amend().isPresent() ? "Amended the last commit" : "Committed " + files)
                    + (id.isEmpty() ? "" : " as " + id) + ".";
            post(() -> run(model.onCommitted(commit.requestId(), text)));
        } catch (IOException | RuntimeException failure) {
            String message = "Commit failed: " + messageOf(failure);
            post(() -> model.onCommitRefused(commit.requestId(), message));
        }
    }

    /** The parent's default branch from GitHub, the template and the last commit from the clone. */
    private void loadPullForm(AppModel.Effect.LoadPullForm load) {
        try {
            List<RepoPopup.NewPull.Target> targets = new ArrayList<>();
            if (load.parent().isPresent()) {
                RepoRef parent = load.parent().get();
                String branch = infos.details(parent) instanceof RepoInfo.Details details
                        ? details.defaultBranch()
                        : load.defaultBranch();
                targets.add(new RepoPopup.NewPull.Target(parent, branch));
            }
            targets.add(new RepoPopup.NewPull.Target(load.repo(), load.defaultBranch()));
            Optional<String> template = PullTemplate.read(load.checkout());
            Optional<String> last = git.lastMessage(load.checkout());
            post(() -> model.onPullForm(load.requestId(), targets, template, last));
        } catch (RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onPullFormFailure(load.requestId(), message));
        }
    }

    private void createPull(AppModel.Effect.CreatePull create) {
        try {
            PullDraft.Created created = pulls.createPull(create.repo(), create.draft());
            post(() -> run(model.onPullCreated(create.requestId(), create.repo(), created)));
        } catch (IOException | RuntimeException failure) {
            String message = "GitHub did not open the pull request: " + messageOf(failure);
            post(() -> model.onPullRefused(create.requestId(), message));
        }
    }

    /** The remotes gh-luna blocked against pushes: none when the configuration cannot be read. */
    private Set<String> blockedRemotes(Path clone) {
        return hint(
                () -> git.remotes(clone).stream()
                        .filter(GitRemote::blocked)
                        .map(GitRemote::name)
                        .collect(Collectors.toSet()),
                Set.of());
    }

    /** The remote whose address names the repository on screen, else origin: a new branch is pushed there. */
    private String pushRemote(Path clone, RepoRef repo) {
        return GitHubRemotes.remoteFor(finder.remotes().read(clone), repo).orElse("origin");
    }

    private void loadTaskWork(AppModel.Effect.LoadTaskWork load) {
        read(
                () -> git.work(load.worktree()),
                work -> model.agents().onTaskWork(load.requestId(), work),
                message -> model.agents().onTaskWorkFailure(load.requestId(), message));
    }

    private void loadLocalDiff(AppModel.Effect.LoadLocalDiff load) {
        read(
                () -> git.diff(load.checkout()),
                files -> model.onLocalDiff(load.requestId(), files),
                message -> model.onLocalDiffFailure(load.requestId(), message));
    }

    /** At most {@link #SEARCH_LIMIT} lines: enough to choose from, and git stops there on a text found everywhere. */
    private void searchFiles(AppModel.Effect.SearchFiles search) {
        read(
                () -> git.grep(search.checkout(), search.text(), SEARCH_LIMIT),
                found -> model.onSearch(search.requestId(), found),
                message -> model.onSearchFailure(search.requestId(), message));
    }

    static final int SEARCH_LIMIT = 1000;

    private void readFile(AppModel.Effect.ReadFile read) {
        read(
                () -> CloneFiles.read(read.checkout(), read.path()),
                text -> model.onFile(read.requestId(), text),
                message -> model.onFileFailure(read.requestId(), message));
    }

    private void loadRemoteFiles(AppModel.Effect.LoadRemoteFiles load) {
        long id = load.requestId();
        contents.read(load.repo(), load.branch(), load.known(), load.blank(), new ContentClient.Answers() {
            @Override
            public void tree(ContentClient.Tree tree) {
                post(() -> model.onRemoteTree(id, tree));
            }

            @Override
            public void treeFailure(Exception failure) {
                String message = messageOf(failure);
                post(() -> model.onRemoteTreeFailure(id, message));
            }

            @Override
            public void readme(Optional<ContentClient.Readme> readme) {
                post(() -> model.onReadme(id, readme));
                readme.ifPresent(found -> readBadges(id, found));
            }

            @Override
            public void readmeFailure(Exception failure) {
                String message = messageOf(failure);
                post(() -> model.onReadmeFailure(id, message));
            }
        });
    }

    /** From GitHub for a file read there, from git for a clone's file. */
    private void loadBlame(AppModel.Effect.LoadBlame load) {
        read(
                () -> load.commit().isPresent()
                        ? contents.blame(load.repo(), load.path(), load.commit().get())
                        : git.blame(load.checkout().orElseThrow(), load.path()),
                blame -> model.onBlame(load.requestId(), blame),
                message -> model.onBlameFailure(load.requestId(), message));
    }

    private void loadLocalCommitDiff(AppModel.Effect.LoadLocalCommitDiff load) {
        read(
                () -> git.show(load.checkout(), load.sha()),
                files -> model.onDiff(load.requestId(), files),
                message -> model.onDiffFailure(load.requestId(), message));
    }

    private void readRemoteFile(AppModel.Effect.ReadRemoteFile read) {
        read(
                () -> contents.file(read.repo(), read.path(), read.commit()),
                text -> model.onFile(read.requestId(), text),
                message -> model.onFileFailure(read.requestId(), message));
    }

    private void loadStacks(AppModel.Effect.LoadStacks load) {
        read(
                () -> stacks.stacks(load.repo()),
                listed -> model.onStacks(load.requestId(), listed),
                message -> model.onStacksFailure(load.requestId(), message));
    }

    private void loadStack(AppModel.Effect.LoadStack load) {
        read(
                () -> stacks.stack(load.repo(), load.stack()),
                stack -> run(model.onStack(load.requestId(), stack)),
                message -> model.onStackFailure(load.requestId(), message));
    }

    private void mergeStack(AppModel.Effect.MergeStack merge) {
        read(
                () -> pulls.mergeAsync(merge.repo(), merge.number(), merge.headSha(), merge.method()),
                answer -> run(model.onStackMerge(merge.requestId(), answer)),
                message -> run(model.onStackMergeFailure(merge.requestId(), message)));
    }

    /** Waits off the UI thread, then asks GitHub where the merge stands: the screen goes on meanwhile. */
    private void pollStackMerge(AppModel.Effect.PollStackMerge poll) {
        try {
            Thread.sleep(poll.delay());
            AsyncMerge answer = pulls.asyncMergeResult(poll.repo(), poll.number(), poll.uuid());
            post(() -> run(model.onStackMerge(poll.requestId(), answer)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> run(model.onStackPollFailure(poll, message)));
        }
    }

    private void loadLabels(AppModel.Effect.LoadLabels load) {
        read(
                () -> labels.labels(load.repo()),
                labels -> model.onLabels(load.requestId(), labels.names(), labels.colors()),
                message -> model.onLabelsFailure(load.requestId(), message));
    }

    /** The labels every repository has. One that cannot be read fails them all: what it has in common is unknown. */
    private void loadCommonLabels(AppModel.Effect.LoadCommonLabels load) {
        record Read(Optional<LabelClient.RepoLabels> labels, String failure) {}
        List<Read> reads = throttledAll(load.repos(), BULK_PARALLELISM, repo -> {
            try {
                return new Read(Optional.of(labels.labels(repo)), "");
            } catch (IOException | RuntimeException failure) {
                return new Read(Optional.empty(), repo.fullName() + ": " + messageOf(failure));
            }
        });
        Optional<Read> failed =
                reads.stream().filter(read -> read.labels().isEmpty()).findFirst();
        if (failed.isPresent()) {
            post(() -> model.onLabelsFailure(load.requestId(), failed.get().failure()));
            return;
        }
        List<LabelClient.RepoLabels> all =
                reads.stream().map(read -> read.labels().orElseThrow()).toList();
        List<String> common = BulkLabels.common(
                all.stream().map(LabelClient.RepoLabels::names).toList());
        post(() -> model.onLabels(load.requestId(), common, all.getFirst().colors()));
    }

    private void countLabelUses(AppModel.Effect.CountLabelUses count) {
        read(
                () -> labels.labelUses(count.repo(), count.name()),
                uses -> model.onLabelUses(count.requestId(), uses),
                _ -> model.onLabelUsesFailure(count.requestId()));
    }

    private void createLabel(AppModel.Effect.CreateLabel create) {
        read(
                () -> labels.createLabel(create.repo(), create.name()),
                created -> model.onLabelCreated(create.requestId(), created.names(), created.colors()),
                message -> model.onLabelRefused(create.requestId(), message));
    }

    private void deleteLabel(AppModel.Effect.DeleteLabel delete) {
        change(
                () -> labels.deleteLabel(delete.repo(), delete.name()),
                () -> run(model.onLabelDeleted(delete.requestId())),
                message -> model.onLabelRefused(delete.requestId(), message));
    }

    private void lookupLogin(AppModel.Effect.LookupLogin lookup) {
        long id = lookup.requestId();
        if (lookup.exact()) {
            read(
                    () -> pulls.userLogin(lookup.name()),
                    login -> model.onLogin(id, login),
                    ignored -> model.onLoginFailure(id, "Cannot verify this GitHub login"));
            return;
        }
        try {
            Thread.sleep(300);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        post(() -> {
            if (model.awaitingLogin(id)) {
                background(
                        "gh-luna-user-search",
                        () -> read(
                                () -> pulls.searchUsers(lookup.name()),
                                users -> model.onLoginSuggestions(id, users),
                                ignored -> model.onLoginFailure(
                                        id, "GitHub search failed. Type a full login to check it.")));
            }
        });
    }

    private void loadAssignees(AppModel.Effect.LoadAssignees load) {
        read(
                () -> pulls.assignable(load.repo()),
                logins -> model.onAssignees(load.requestId(), logins),
                message -> model.onAssigneesFailure(load.requestId(), message));
    }

    private void loadSavedReplies(AppModel.Effect.LoadSavedReplies load) {
        read(
                profiles::savedReplies,
                replies -> model.onSavedReplies(load.requestId(), replies),
                message -> model.onSavedRepliesFailure(load.requestId(), message));
    }

    private void loadReferences(AppModel.Effect.LoadReferences load) {
        read(
                () -> work.references(load.repo()),
                items -> run(model.onReferences(load.requestId(), items)),
                message -> model.onReferencesFailure(load.requestId(), message));
    }

    /**
     * Waits for the pause in the typing, then asks the model, on its thread, whether the lookup still goes: only the
     * last word typed is sent to GitHub.
     */
    private void pauseReferenceSearch(AppModel.Effect.SearchReferences search) {
        try {
            Thread.sleep(search.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        post(() -> {
            if (model.startReferenceSearch(search.requestId())) {
                background("gh-luna-reference-search", () -> searchReferences(search));
            }
        });
    }

    private void searchReferences(AppModel.Effect.SearchReferences search) {
        try {
            List<WorkItem> items = work.references(search.repo(), search.query());
            post(() -> model.onReferenceSearch(search.requestId(), items));
        } catch (SearchLimited limited) {
            String message = "GitHub's search limit is spent until " + LIMIT_RESET.format(limited.resetAt());
            post(() -> model.onReferenceSearchFailure(search.requestId(), message));
        } catch (IOException | RuntimeException failure) {
            String message = "Cannot search the issues and pull requests: " + messageOf(failure);
            post(() -> model.onReferenceSearchFailure(search.requestId(), message));
        }
    }

    /** The users who can be assigned, then the repository's teams, read side by side. */
    private void loadReviewers(AppModel.Effect.LoadReviewers load) {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<String>> users = pool.submit(() -> pulls.assignable(load.repo()));
            Future<List<String>> teams = pool.submit(() -> pulls.reviewerTeams(load.repo()));
            List<String> names = new ArrayList<>(users.get());
            names.addAll(teams.get());
            post(() -> model.onReviewers(load.requestId(), load.author(), names));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | RuntimeException failure) {
            String message = messageOf(failure instanceof ExecutionException wrapped ? wrapped.getCause() : failure);
            post(() -> model.onReviewersFailure(load.requestId(), message));
        }
    }

    private void resolveReference(AppModel.Effect.ResolveReference resolve) {
        read(
                () -> pulls.kind(resolve.repo(), resolve.number()),
                kind -> run(model.onReference(resolve.requestId(), kind)),
                message -> model.onReferenceFailure(resolve.requestId(), message));
    }

    private void resolveMentions(AppModel.Effect.ResolveMentions resolve) {
        read(
                () -> issues.mentioned(resolve.references()),
                mentioned -> model.onMentions(resolve.requestId(), mentioned),
                message -> model.onMentionsFailure(resolve.requestId(), message));
    }

    private void loadReactions(AppModel.Effect.LoadReactions load) {
        read(
                () -> pulls.reactions(load.repo(), load.number(), load.commentNodeId()),
                reactions -> model.onReactions(load.requestId(), reactions),
                message -> model.onReactionsFailure(load.requestId(), message));
    }

    private void loadDiff(AppModel.Effect.LoadDiff load) {
        List<FileDiff> files;
        try {
            files = pulls.files(load.repo(), load.number());
            post(() -> model.onDiff(load.requestId(), files));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onDiffFailure(load.requestId(), message));
            return;
        }
        load.conflicting().ifPresent(pull -> loadConflicts(load, pull, files));
    }

    /** The files both sides changed, merged as git would: GitHub says that the pull request conflicts, not where. */
    private void loadConflicts(AppModel.Effect.LoadDiff load, PullRequest pull, List<FileDiff> files) {
        try {
            PullClient.BaseChanges base = pulls.baseChanges(load.repo(), pull.base(), pull.headSha());
            // The diff shows the first files only, but any of them may conflict
            List<FileDiff> changed =
                    files.size() < PullClient.PAGE_LIMIT ? files : pulls.everyFile(load.repo(), load.number());
            MergeConflicts.Report report = MergeConflicts.find(
                    git,
                    (path, sha) -> pulls.fileAt(load.repo(), path, sha),
                    base.mergeBase(),
                    pull.headSha(),
                    base.tip(),
                    changed,
                    base.files());
            post(() -> model.onConflicts(load.requestId(), report, base.complete()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onConflictsFailure(load.requestId(), message));
        }
    }

    private void loadCommits(AppModel.Effect.LoadCommits load) {
        read(
                () -> pulls.commits(load.repo(), load.number()),
                commits -> run(model.onCommits(load.requestId(), commits)),
                message -> model.onCommitsFailure(load.requestId(), message));
    }

    private void loadCommitDiff(AppModel.Effect.LoadCommitDiff load) {
        read(
                () -> commits.commit(load.repo(), load.sha()),
                read -> model.onCommitDiff(load.requestId(), read),
                message -> model.onDiffFailure(load.requestId(), message));
    }

    private void loadCommitChecks(AppModel.Effect.LoadCommitChecks load) {
        try {
            CommitChecks checks = commits.commitChecks(load.repo(), load.sha());
            post(() -> model.onCommitChecks(load.requestId(), checks));
        } catch (RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitChecks(
                    load.requestId(),
                    new CommitChecks(
                            new PullDetail.Checks(List.of(), Optional.of(message)), List.of(), Optional.of(message))));
        }
    }

    private void loadCommitComments(AppModel.Effect.LoadCommitComments load) {
        try {
            List<CommitComment> comments = commits.commitComments(load.repo(), load.sha());
            post(() -> model.onCommitComments(load.requestId(), comments));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitCommentsFailure(load.requestId(), message));
        }
    }

    private void editCommitComment(AppModel.Effect.EditCommitComment edit) {
        change(
                () -> commits.editCommitComment(edit.repo(), edit.commentId(), edit.text()),
                () -> run(model.onCommitCommented(edit.requestId())),
                message -> model.onCommitCommentRefused(edit.requestId(), message));
    }

    private void deleteCommitComment(AppModel.Effect.DeleteCommitComment delete) {
        change(
                () -> commits.deleteCommitComment(delete.repo(), delete.commentId()),
                () -> run(model.onCommitCommentDeleted(delete.requestId())),
                message -> model.onCommitCommentDeleteRefused(delete.requestId(), message));
    }

    private void loadReviewThreads(AppModel.Effect.LoadReviewThreads load) {
        read(
                () -> pulls.reviewThreads(load.repo(), load.number()),
                threads -> model.onReviewThreads(load.requestId(), threads),
                message -> model.onReviewThreadsFailure(load.requestId(), message));
    }

    private void loadViewedFiles(AppModel.Effect.LoadViewedFiles load) {
        read(
                () -> pulls.viewedFiles(load.repo(), load.number()),
                files -> model.onViewedFiles(load.requestId(), files),
                message -> model.onViewedFilesFailure(load.requestId(), message));
    }

    private void markFileViewed(AppModel.Effect.MarkFileViewed mark) {
        change(
                () -> pulls.markFileViewed(mark.pullId(), mark.path(), mark.viewed()),
                () -> model.onFileViewed(mark.requestId()),
                message -> model.onFileViewedRefused(mark.requestId(), message));
    }

    private void resolveThread(AppModel.Effect.ResolveThread resolve) {
        change(
                () -> pulls.resolveReviewThread(resolve.threadId(), resolve.resolve()),
                () -> run(model.onThreadResolved(resolve.requestId())),
                message -> model.onThreadResolveRefused(resolve.requestId(), message));
    }

    private void replyToReview(AppModel.Effect.ReplyToReview reply) {
        change(
                () -> pulls.replyToReviewComment(reply.repo(), reply.number(), reply.commentId(), reply.text()),
                () -> run(model.onReviewCommented(reply.requestId())),
                message -> model.onReviewCommentRefused(reply.requestId(), message));
    }

    private void submitReview(AppModel.Effect.SubmitReview review) {
        change(
                () -> pulls.submitReview(
                        review.repo(),
                        review.number(),
                        review.commitId(),
                        review.event(),
                        review.text(),
                        review.comments()),
                () -> run(model.onReviewSubmitted(review.requestId())),
                message -> model.onReviewRefused(review.requestId(), message));
    }

    private void editReviewComment(AppModel.Effect.EditReviewComment edit) {
        change(
                () -> pulls.editReviewComment(edit.repo(), edit.commentId(), edit.text()),
                () -> run(model.onReviewCommented(edit.requestId())),
                message -> model.onReviewCommentRefused(edit.requestId(), message));
    }

    private void deleteReviewComment(AppModel.Effect.DeleteReviewComment delete) {
        change(
                () -> pulls.deleteReviewComment(delete.repo(), delete.commentId()),
                () -> run(model.onReviewCommentDeleted(delete.requestId())),
                message -> model.onReviewCommentDeleteRefused(delete.requestId(), message));
    }

    private void commentOnPullDiff(AppModel.Effect.CommentOnPullDiff comment) {
        change(
                () -> pulls.reviewComment(
                        comment.repo(), comment.number(), comment.commitId(), comment.at(), comment.text()),
                () -> run(model.onReviewCommented(comment.requestId())),
                message -> model.onReviewCommentRefused(comment.requestId(), message));
    }

    private void commentOnCommit(AppModel.Effect.CommentOnCommit comment) {
        change(
                () -> commits.commentOnCommit(comment.repo(), comment.sha(), comment.text(), comment.place()),
                () -> run(model.onCommitCommented(comment.requestId())),
                message -> model.onCommitCommentRefused(comment.requestId(), message));
    }

    private void loadHistory(AppModel.Effect.LoadHistory load) {
        read(
                () -> commits.branchCommits(load.repo(), load.branch(), load.page()),
                page -> run(model.onHistory(load.requestId(), page)),
                message -> model.onHistoryFailure(load.requestId(), message));
    }

    private void loadHistoryTags(AppModel.Effect.LoadHistoryTags load) {
        read(
                () -> branches.tags(load.repo(), load.after()),
                page -> run(model.onHistoryTags(load.requestId(), page)),
                // The history works without its tags
                message -> model.onHistoryTagsFailure(load.requestId()));
    }

    private void searchCommits(AppModel.Effect.SearchCommits search) {
        read(
                () -> {
                    if (search.checkout().isPresent()) {
                        return git.search(
                                search.checkout().get(),
                                search.only(),
                                search.text(),
                                (search.page() - 1) * GitLog.PAGE);
                    }
                    CommitClient.CommitPage page = commits.searchCommits(search.repo(), search.text(), search.page());
                    return new GitLog(page.commits(), Map.of(), page.more(), Set.of(), List.of());
                },
                found -> run(model.onCommitsFound(search.requestId(), found)),
                message -> model.onCommitSearchFailure(search.requestId(), message));
    }

    private void loadTaggedCommits(AppModel.Effect.LoadTaggedCommits load) {
        read(
                () -> load.checkout().isPresent()
                        ? git.pointedTo(load.checkout().get(), load.tags())
                        : new GitLog(
                                commits.commitsBySha(load.repo(), load.shas()), Map.of(), false, Set.of(), List.of()),
                found -> run(model.onCommitsFound(load.requestId(), found)),
                message -> model.onCommitSearchFailure(load.requestId(), message));
    }

    private void loadStats(AppModel.Effect.LoadStats load) {
        try {
            RepoStats stats = load.checkout().isPresent()
                    ? cloneStats(load)
                    : infos.stats(load.repo(), load.branch(), part -> showStats(load, part, false));
            showStats(load, stats, true);
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onStatsFailure(load.requestId(), message));
        }
    }

    /** The clone's figures; GitHub counts the history a shallow clone does not have. */
    private RepoStats cloneStats(AppModel.Effect.LoadStats load) throws IOException {
        RepoStats clone = git.stats(load.checkout().orElseThrow(), part -> showStats(load, part, false));
        if (!clone.shallow()) {
            return clone;
        }
        showStats(load, clone, false);
        try {
            return clone.withHistoryOf(
                    infos.stats(load.repo(), load.branch(), part -> showStats(load, clone.withHistoryOf(part), false)));
        } catch (IOException | RuntimeException offline) {
            // The popup says the clone is shallow, which is why these figures are missing
            return clone;
        }
    }

    private void showStats(AppModel.Effect.LoadStats load, RepoStats stats, boolean last) {
        post(() -> model.onStats(load.requestId(), stats, last));
    }

    private void loadGitSettings(AppModel.Effect.LoadGitSettings load) {
        read(
                () -> git.settings(load.checkout()),
                settings -> model.onGitSettings(load.requestId(), settings),
                message -> model.onGitSettingsFailure(load.requestId(), message));
    }

    private void loadCloneGraph(AppModel.Effect.LoadCloneGraph load) {
        read(
                () -> git.log(load.checkout(), load.only(), load.skip()),
                page -> model.onCloneGraph(load.requestId(), page),
                message -> model.onCloneGraphFailure(load.requestId(), message));
    }

    private void loadCompare(AppModel.Effect.LoadCompare load) {
        read(
                () -> commits.compare(load.repo(), load.base(), load.head()),
                comparison -> run(model.onComparison(load.requestId(), comparison)),
                message -> model.onComparisonFailure(load.requestId(), message));
    }

    private void loadCheckRollups(AppModel.Effect.LoadCheckRollups load) {
        try {
            Map<String, CheckRollup> rollups = commits.checkRollups(load.repo(), load.shas());
            post(() -> model.onCheckRollups(load.requestId(), rollups));
        } catch (IOException | RuntimeException failure) {
            // A token without access to the checks, or a refused query, leaves the column empty: the list still works
        }
    }

    private void loadCompareCommits(AppModel.Effect.LoadCompareCommits load) {
        read(
                () -> commits.compareCommits(load.repo(), load.baseSha(), load.headSha(), load.page()),
                page -> run(model.onCompareCommits(load.requestId(), page)),
                message -> model.onCompareCommitsFailure(load.requestId(), message));
    }

    private void loadGitHubBranches(AppModel.Effect.LoadGitHubBranches load) {
        read(
                () -> branches.branches(load.repo(), load.defaultBranch()),
                page -> model.onGitHubBranches(load.requestId(), page),
                message -> model.onGitHubBranchesFailure(load.requestId(), message));
    }

    private void loadTags(AppModel.Effect.LoadTags load) {
        try {
            if (load.checkout().isPresent()) {
                Path clone = load.checkout().get();
                Tag.Local local = git.tags(clone, pushRemote(clone, load.repo()));
                post(() -> model.onLocalTags(load.requestId(), local));
            } else {
                Tag.Page page = branches.tags(load.repo());
                post(() -> model.onGitHubTags(load.requestId(), page));
            }
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagsFailure(load.requestId(), message));
        }
    }

    private void createTag(AppModel.Effect.CreateTag create) {
        read(
                () -> git.createTag(create.checkout(), create.name(), create.commit(), create.message()),
                text -> run(model.onTagCreated(create.requestId(), text)),
                message -> model.onTagRefused(create.requestId(), message));
    }

    private void checkGitHubTag(AppModel.Effect.CheckGitHubTag check) {
        try {
            if (branches.tagExists(check.repo(), check.name())) {
                post(() -> model.onGitHubTagTaken(check.requestId()));
                return;
            }
            Commit commit = check.target().isPresent()
                    ? check.target().get()
                    : branches.headCommit(check.repo(), check.branch());
            post(() -> model.onGitHubTagFree(check.requestId(), commit));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagRefused(check.requestId(), message));
        }
    }

    private void createGitHubTag(AppModel.Effect.CreateGitHubTag create) {
        Supplier<String> text = () -> "Created the tag " + create.name() + " on "
                + Commit.shortSha(create.sha()) + " in "
                + create.repo().fullName() + ". Draft a release from it: https://github.com/"
                + create.repo().fullName() + "/releases/new?tag="
                + URLEncoder.encode(create.name(), StandardCharsets.UTF_8);
        change(
                () -> branches.createTag(create.repo(), create.name(), create.sha(), create.message()),
                () -> run(model.onTagCreated(create.requestId(), text.get())),
                message -> model.onTagRefused(create.requestId(), "GitHub refused the tag: " + message));
    }

    private void readClone(AppModel.Effect.ReadClone read) {
        try {
            switch (read.list()) {
                case STASHES -> {
                    List<GitStash> stashes = git.stashes(read.checkout());
                    post(() -> model.onStashes(read.requestId(), stashes));
                }
                case REMOTES -> {
                    List<GitRemote> remotes = git.remotes(read.checkout());
                    post(() -> model.onRemotes(read.requestId(), remotes));
                }
                case WORKTREES -> {
                    List<GitWorktree> worktrees = git.worktrees(read.checkout());
                    List<String> branches = git.branches(read.checkout()).stream()
                            .map(GitBranch::name)
                            .toList();
                    post(() -> model.onWorktrees(read.requestId(), worktrees, branches));
                }
            }
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCloneReadFailure(read.requestId(), message));
        }
    }

    private void loadStashDiff(AppModel.Effect.LoadStashDiff load) {
        read(
                () -> git.stashDiff(load.checkout(), load.stash()),
                files -> model.onStashDiff(load.requestId(), files),
                message -> model.onStashDiffFailure(load.requestId(), message));
    }

    private void changeClone(AppModel.Effect.ChangeClone change) {
        read(
                () -> {
                    try {
                        return git.change(
                                change.checkout(),
                                change.change(),
                                (done, total) -> post(() -> model.onCloneProgress(change.requestId(), done, total)),
                                worktree -> checkouts.keepsWorktree(worktree.path()));
                    } finally {
                        // Some may have gone even when git refused others
                        if (change.change() instanceof CloneChange.RemoveWorktrees remove) {
                            tasks.closeRemoved(remove.worktrees().stream()
                                    .map(GitWorktree::path)
                                    .toList());
                        }
                    }
                },
                message -> run(model.onCloneChanged(change.requestId(), true, message)),
                message -> run(model.onCloneChanged(change.requestId(), false, "Not done: " + message)));
    }

    private void pushTag(AppModel.Effect.PushTag push) {
        read(
                () -> git.pushTag(push.checkout(), push.remote(), push.name()),
                text -> run(model.onTagPushed(push.requestId(), push.name(), text)),
                message -> model.onTagPushRefused(push.requestId(), message));
    }

    private void findTagReleases(AppModel.Effect.FindTagReleases find) {
        read(
                () -> releases.releasedTags(find.repo(), find.names()),
                released -> model.onTagReleases(find.requestId(), released),
                message -> model.onTagReleasesUnknown(find.requestId(), message));
    }

    private void deleteTags(AppModel.Effect.DeleteTags delete) {
        read(
                () -> git.deleteTags(delete.checkout(), delete.deletions()),
                text -> run(model.onTagsDeleted(delete.requestId(), text)),
                message -> run(model.onTagDeletionRefused(delete.requestId(), message)));
    }

    private void loadRuns(AppModel.Effect.LoadRuns load) {
        try {
            if (!load.delay().isZero()) {
                Thread.sleep(load.delay());
            }
            List<WorkflowRun> runs = actions.runs(load.repo(), load.workflowId());
            post(() -> run(model.onRuns(load.requestId(), runs)));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (SignInRequired needed) {
            post(() -> model.onRunsSignIn(load.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onRunsFailure(load.requestId(), message));
        }
    }

    /** The releases, reported as their pages arrive: each report replaces the list the tab shows. */
    private void loadReleases(AppModel.Effect.LoadReleases load) {
        try {
            releases.releases(load.repo(), load.pages(), listed -> {
                Optional<String> saved = listed.failure()
                        .map(reason -> listed.savedAt()
                                .map(savedAt -> "Saved copy from " + SAVED_AT.format(savedAt) + ": " + reason)
                                .orElse("GitHub stopped after "
                                        + listed.releases().size() + ": " + reason));
                ReleasesTab.Paging paging = new ReleasesTab.Paging(
                        listed.pages(), listed.more(), listed.reading(), listed.total(), OptionalLong.empty());
                post(() -> run(model.onReleases(load.requestId(), listed.releases(), saved, paging)));
            });
        } catch (SignInRequired needed) {
            post(() -> model.onReleasesSignIn(load.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReleasesFailure(load.requestId(), message));
        }
    }

    /** The next pages of releases, added to the end of the tab; a failure leaves the tab as it is and says why. */
    private void loadMoreReleases(AppModel.Effect.LoadMoreReleases load) {
        Optional<List<Release>> found = Optional.empty();
        ReleasesTab.Paging after = ReleasesTab.Paging.NONE;
        Optional<String> failure = Optional.empty();
        try {
            ReleasesClient.Listed listed = releases.moreReleases(load.repo(), load.after(), load.latest());
            found = Optional.of(listed.releases());
            after = new ReleasesTab.Paging(listed.pages(), listed.more(), false, listed.total(), OptionalLong.empty());
        } catch (IOException | RuntimeException problem) {
            failure = Optional.of(messageOf(problem));
        }
        Optional<List<Release>> answer = found;
        ReleasesTab.Paging paging = after;
        Optional<String> reason = failure;
        post(() -> model.onMoreReleases(load.requestId(), load.listsId(), answer, paging, reason));
    }

    /** The discussions, reported as their pages arrive, one after another. */
    private void loadDiscussions(AppModel.Effect.LoadDiscussions load) {
        AtomicInteger pages = new AtomicInteger();
        try {
            discussions.discussions(load.repo(), load.scope(), load.pages(), listed -> {
                int read = pages.incrementAndGet();
                post(() -> model.discussions().onDiscussions(load.requestId(), listed, read));
            });
        } catch (SignInRequired needed) {
            post(() -> model.discussions().onDiscussionsSignIn(load.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.discussions().onDiscussionsFailure(load.requestId(), message));
        }
    }

    /** A discussion, reported as its comments arrive. */
    private DiscussionOperation.Result changeDiscussion(AppModel.Effect.RunDiscussion change) throws IOException {
        return switch (change.operation()) {
            case DiscussionOperation.CommentChange comment -> {
                discussions.changeComment(comment.id(), comment.action(), comment.body());
                yield new DiscussionOperation.Refresh(Optional.empty());
            }
            case DiscussionOperation.Moderate moderate -> {
                if (moderate.choice().reason().isPresent())
                    pulls.hideComment(moderate.id(), moderate.choice().reason().get());
                else pulls.unhideComment(moderate.id());
                yield new DiscussionOperation.Refresh(Optional.empty());
            }
            case DiscussionOperation.Manage manage ->
                new DiscussionOperation.Managed(discussions.manage(manage.id(), manage.change()));
            case DiscussionOperation.Post post ->
                new DiscussionOperation.Refresh(
                        Optional.of(discussions.comment(post.discussionId(), post.body(), post.parent())));
            case DiscussionOperation.React react -> {
                var diff = react.change();
                pulls.react(diff.subjectId(), diff.added(), diff.removed());
                yield new DiscussionOperation.Reacted(
                        pulls.reactions(change.repo(), change.number(), Optional.of(diff.subjectId())));
            }
            case DiscussionOperation.Vote vote ->
                new DiscussionOperation.Voted(vote.id(), discussions.upvote(vote.id(), vote.add()));
            case DiscussionOperation.Watch watch -> {
                pulls.subscribe(watch.id(), watch.state());
                yield new DiscussionOperation.Watching(watch.state());
            }
        };
    }

    private void loadDiscussion(AppModel.Effect.LoadDiscussion load) {
        try {
            discussions.discussion(
                    load.repo(),
                    load.number(),
                    read -> post(() -> model.discussions().onDiscussion(load.requestId(), read)));
        } catch (SignInRequired needed) {
            post(() -> model.discussions().onDiscussionSignIn(load.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.discussions().onDiscussionFailure(load.requestId(), message));
        }
    }

    private void loadMoreDiscussions(AppModel.Effect.LoadMoreDiscussions load) {
        read(
                () -> discussions.more(load.repo(), load.scope(), load.after()),
                found -> model.discussions().onMoreDiscussions(load.requestId(), found),
                message -> model.discussions().onMoreDiscussionsFailure(load.requestId(), message));
    }

    private void loadRelease(AppModel.Effect.LoadRelease load) {
        read(
                () -> releases.release(load.repo(), load.id()),
                found -> model.onRelease(load.requestId(), found),
                message -> model.onReleaseFailure(load.requestId(), message));
    }

    private void loadInbox(AppModel.Effect.LoadInbox load) {
        try {
            List<Notification> found = notifications.list(!load.unreadOnly());
            post(() -> model.onInbox(load.requestId(), found));
        } catch (SignInRequired needed) {
            post(() -> model.onInboxSignIn(load.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onInboxFailure(load.requestId(), message));
        }
    }

    private void loadFeed(AppModel.Effect.LoadFeed load) {
        FeedClient.Polled polled;
        try {
            polled = feed.poll(load.source());
        } catch (SignInRequired needed) {
            post(() -> model.onFeedSignIn(load.requestId()));
            return;
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> run(model.onFeedFailure(load.requestId(), message)));
            return;
        }
        if (!polled.changed()) {
            // The titles read with these events are still on the rows
            post(() -> run(model.onFeedUnchanged(load.requestId(), polled.events(), polled.interval())));
            return;
        }
        List<FeedEvent> events = polled.events();
        post(() -> run(model.onFeed(load.requestId(), events, polled.interval())));
        Map<String, String> found = feed.titles(events);
        post(() -> model.onFeedTitles(load.requestId(), found));
    }

    /** Waits before the next read of the feed: the model decides then whether it is still wanted. */
    private void waitFeed(AppModel.Effect.WaitFeed wait) {
        try {
            Thread.sleep(wait.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        post(() -> run(model.onFeedDue(wait.waitId())));
    }

    private void saveFeedFilter(AppModel.Effect.SaveFeedFilter save) {
        try {
            feedFilter.write(save.keyword());
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onFeedFilterUnsaved(message));
        }
    }

    /**
     * Runs a confirmed change on inbox threads, {@link #BULK_PARALLELISM} at a time. Outcomes keep the order the
     * threads were named in.
     */
    private void performInbox(AppModel.Effect.RunInbox run) {
        List<InboxResult.Outcome> outcomes =
                throttledAll(run.threads(), BULK_PARALLELISM, thread -> inboxOutcome(run.operation(), thread));
        InboxResult done = new InboxResult(run.requestId(), run.operation(), outcomes);
        post(() -> run(model.onInboxDone(done)));
    }

    private InboxResult.Outcome inboxOutcome(InboxOperation operation, Notification thread) {
        try {
            switch (operation) {
                case READ -> notifications.markRead(thread.id());
                case DONE -> notifications.markDone(thread.id());
                case UNSUBSCRIBE -> notifications.unsubscribe(thread.id());
            }
            return new InboxResult.Outcome(thread.id(), thread.title(), true, "");
        } catch (IOException | RuntimeException failure) {
            return new InboxResult.Outcome(thread.id(), thread.title(), false, messageOf(failure));
        }
    }

    /** How long a clipboard command may take: it only reads one line. */
    private static final Duration CLIPBOARD_TIMEOUT = Duration.ofSeconds(3);

    /**
     * Tries the system's clipboard commands off the render thread. Without one that works, the text goes to the
     * terminal as OSC 52, on the render thread so it never lands in the middle of a frame. Whether the terminal copied
     * it cannot be known, so that note is plain information rather than a success.
     */
    private void copy(AppModel.Effect.Copy copy) {
        Map<String, String> env = System.getenv();
        for (List<String> command : Clipboard.commands(System.getProperty("os.name", ""), env)) {
            try {
                if (Processes.feed(command, copy.text(), CLIPBOARD_TIMEOUT) == 0) {
                    post(() -> model.onCopied(new AppState.OpenRepo.Note(true, "Copied " + copy.what())));
                    return;
                }
            } catch (IOException unavailable) {
                // Not installed, or no display to reach: the next command, or the terminal, may still copy it
            }
        }
        post(() -> {
            try {
                Backend backend = runner().tuiRunner().terminal().backend();
                backend.writeRaw(Clipboard.osc52(copy.text(), env));
                backend.flush();
                model.onCopied(AppState.OpenRepo.Note.info(Clipboard.sent(copy.what(), copy.text())));
            } catch (IOException | RuntimeException failure) {
                model.onCopied(
                        AppState.OpenRepo.Note.refused("Could not copy " + copy.what() + ": " + messageOf(failure)));
            }
        });
    }

    private void loadSecurityAlerts(AppModel.Effect.LoadSecurityAlerts load) {
        read(
                () -> security.alerts(load.repo(), load.kind(), load.closed()),
                listed -> run(model.security().onSecurityAlerts(load.requestId(), listed)),
                message -> model.security().onSecurityAlertsFailure(load.requestId(), message));
    }

    private void loadMoreSecurityAlerts(AppModel.Effect.LoadMoreSecurityAlerts load) {
        read(
                () -> security.more(load.kind(), load.next()),
                listed -> run(model.security().onMoreSecurityAlerts(load.requestId(), listed)),
                message -> model.security().onMoreSecurityAlertsFailure(load.requestId(), message));
    }

    private void loadAlertFixes(AppModel.Effect.LoadAlertFixes load) {
        read(
                () -> security.fixes(load.repo(), load.numbers()),
                found -> model.security().onAlertFixes(load.requestId(), found),
                message -> model.security().onAlertFixesFailure(load.requestId(), message));
    }

    private void loadSecurityAlert(AppModel.Effect.LoadSecurityAlert load) {
        read(
                () -> security.alert(load.repo(), load.kind(), load.id()),
                alert -> run(model.security().onSecurityAlert(load.requestId(), alert)),
                message -> model.security().onSecurityAlertFailure(load.requestId(), message));
    }

    private void dismissAlerts(AppModel.Effect.DismissAlerts dismiss) {
        try {
            security.dismissAll(
                    dismiss.repo(),
                    dismiss.alerts(),
                    dismiss.reason(),
                    dismiss.comment(),
                    (alert, result) ->
                            post(() -> model.security().onAlertDismissStep(dismiss.requestId(), alert, result)));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        post(() -> run(model.security().onAlertsDismissed(dismiss.requestId())));
    }

    private void reopenAlert(AppModel.Effect.ReopenAlert reopen) {
        try {
            NumberedAlert reopened = security.reopen(reopen.repo(), reopen.alert());
            post(() -> run(model.security().onAlertReopened(reopen.requestId(), reopened)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.security().onAlertReopenFailure(reopen.requestId(), message));
        }
    }

    private void dismissAlert(AppModel.Effect.DismissAlert dismiss) {
        read(
                () -> security.dismiss(dismiss.repo(), dismiss.alert(), dismiss.reason(), dismiss.comment()),
                dismissed -> run(model.security().onAlertDismissed(dismiss.requestId(), dismissed)),
                message -> model.security().onAlertDismissFailure(dismiss.requestId(), message));
    }

    private void loadFixingPull(AppModel.Effect.LoadFixingPull load) {
        read(
                () -> security.fixingPull(load.repo(), load.alert()),
                fix -> model.security().onFixingPull(load.requestId(), fix),
                message -> model.security().onFixingPullFailure(load.requestId(), message));
    }

    private void loadWorkflows(AppModel.Effect.LoadWorkflows load) {
        read(
                () -> actions.workflows(load.repo()),
                workflows -> model.onWorkflows(load.requestId(), workflows),
                message -> model.onWorkflowsFailure(load.requestId(), message));
    }

    private void loadJobs(AppModel.Effect.LoadJobs load) {
        try {
            if (!load.delay().isZero()) {
                Thread.sleep(load.delay());
            }
            List<RunJob> jobs = actions.jobs(load.repo(), load.runId());
            post(() -> model.onJobs(load.requestId(), jobs));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onJobsFailure(load.requestId(), message));
        }
    }

    private void loadArtifacts(AppModel.Effect.LoadArtifacts load) {
        try {
            if (!load.delay().isZero()) {
                Thread.sleep(load.delay());
            }
            List<RunArtifact> artifacts = actions.artifacts(load.repo(), load.runId());
            post(() -> model.onArtifacts(load.requestId(), artifacts));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onArtifactsFailure(load.requestId(), message));
        }
    }

    private void loadRun(AppModel.Effect.LoadRun load) {
        try {
            if (!load.delay().isZero()) {
                Thread.sleep(load.delay());
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        read(
                () -> actions.run(load.repo(), load.runId()),
                run -> run(model.onRun(load.requestId(), run)),
                message -> model.onJobsFailure(load.requestId(), message));
    }

    private void loadDispatch(AppModel.Effect.LoadDispatch load) {
        read(
                () -> actions.dispatchForm(load.repo(), load.workflowId()),
                form -> model.onDispatchForm(load.requestId(), form),
                message -> model.onDispatchFormFailure(load.requestId(), message));
    }

    private void dispatch(AppModel.Effect.Dispatch dispatch) {
        change(
                () -> actions.dispatch(dispatch.repo(), dispatch.workflowId(), dispatch.ref(), dispatch.inputs()),
                () -> run(model.onDispatched(dispatch.requestId())),
                message -> model.onDispatchRefused(dispatch.requestId(), message));
    }

    private void loadRunApproval(AppModel.Effect.LoadRunApproval load) {
        read(
                () -> actions.approval(load.repo(), load.run()),
                approval -> model.onRunApproval(load.requestId(), approval),
                message -> model.onRunApprovalFailure(load.requestId(), message));
    }

    private void approveRuns(AppModel.Effect.ApproveRuns approve) {
        read(
                () -> approveRuns(approve.repo(), approve.approval()),
                message -> run(model.onRunsApproved(approve.requestId(), message)),
                message -> model.onRunsApproveRefused(approve.requestId(), message));
    }

    private void rerunJob(AppModel.Effect.RerunJob rerun) {
        change(
                () -> actions.rerunJob(rerun.repo(), rerun.jobId()),
                () -> run(model.onRerun(
                        rerun.requestId(), "Started " + rerun.name() + " again: its new attempt shows in a moment")),
                message -> model.onRerunRefused(rerun.requestId(), message));
    }

    private void rerunRun(AppModel.Effect.RerunRun rerun) {
        change(
                () -> {
                    if (rerun.failedOnly()) {
                        actions.rerunFailedJobs(rerun.repo(), rerun.runId());
                    } else {
                        actions.rerunRun(rerun.repo(), rerun.runId());
                    }
                },
                () -> run(model.onRerun(
                        rerun.requestId(), "Started " + rerun.what() + " again: its new attempt shows in a moment")),
                message -> model.onRerunRefused(rerun.requestId(), message));
    }

    /** The one place gh-luna cancels a run: only a cancel the user confirmed reaches it. */
    private void cancelRun(AppModel.Effect.CancelRun cancel) {
        WorkflowRun run = cancel.run();
        change(
                () -> actions.cancelRun(cancel.repo(), run.id()),
                () -> run(model.onRunCancelled(
                        cancel.requestId(),
                        "Cancelling " + run.workflow() + " #" + run.number()
                                + ": GitHub stops its jobs in a few seconds")),
                message -> model.onRunCancelRefused(cancel.requestId(), message));
    }

    private void loadTopics(AppModel.Effect.LoadTopics load) {
        read(
                () -> infos.topics(load.repo()),
                topics -> model.onTopics(load.requestId(), topics),
                message -> model.onTopicsFailure(load.requestId(), message));
    }

    /** The one place a repository's topics change on GitHub: only a change the user confirmed in the popup reaches it. */
    private void changeTopic(AppModel.Effect.ChangeTopic change) {
        read(
                () -> infos.changeTopic(change.repo(), change.topic(), change.add()),
                topics -> model.onTopicChanged(
                        change.requestId(),
                        topics,
                        (change.add() ? "Added the topic " : "Removed the topic ") + change.topic()),
                message -> model.onTopicRefused(change.requestId(), message));
    }

    private void loadSettings(AppModel.Effect.LoadSettings load) {
        read(
                () -> infos.settings(load.repo()),
                settings -> model.onSettings(load.requestId(), settings),
                message -> model.onSettingsFailure(load.requestId(), message));
    }

    /** The one place a repository's settings change on GitHub: only changes the user confirmed in the popup reach it. */
    private void changeSettings(AppModel.Effect.ChangeSettings change) {
        read(
                () -> infos.changeSettings(change.repo(), change.changes()),
                settings -> model.onSettingsChanged(change.requestId(), settings),
                message -> model.onSettingsRefused(change.requestId(), message));
    }

    private void loadYearCommits(AppModel.Effect.LoadYearCommits load) {
        read(
                () -> activity.lastYear(load.repo()),
                read -> model.onYearCommits(load.requestId(), read),
                message -> model.onYearCommitsFailure(load.requestId(), message));
    }

    private void loadCommitActivity(AppModel.Effect.LoadCommitActivity load) {
        read(
                () -> activity.history(load.repo()),
                read -> model.onCommitActivity(load.requestId(), read),
                message -> model.onCommitActivityFailure(load.requestId(), message));
    }

    /** Ends each wait for GitHub's count once the user left what shows it, or a newer read replaced it. */
    private void stopUnwantedCounts() {
        countReads.removeIf(read -> {
            boolean unwanted = !model.wantsCount(read.requestId());
            if (unwanted) {
                read.thread().interrupt();
            }
            return unwanted;
        });
    }

    private void loadWatch(AppModel.Effect.LoadWatch load) {
        read(
                () -> infos.watching(load.repo()),
                current -> model.onWatching(load.requestId(), current),
                message -> model.onWatchingFailure(load.requestId(), message));
    }

    /** The one place a repository's watch changes on GitHub: only a state the user confirmed in the popup reaches it. */
    private void watch(AppModel.Effect.Watch watch) {
        String done = switch (watch.state()) {
            case SUBSCRIBED -> "Watching all activity in " + watch.repo().fullName();
            case UNSUBSCRIBED -> "Notified only when you take part or are mentioned";
            case IGNORED -> "Ignoring " + watch.repo().fullName();
        };
        change(
                () -> infos.watch(watch.repo(), watch.state()),
                () -> model.onWatched(watch.requestId(), watch.state(), done),
                message -> model.onWatchRefused(watch.requestId(), message));
    }

    private void loadJobLog(AppModel.Effect.LoadJobLog load) {
        read(
                () -> LogText.clean(actions.log(load.repo(), load.jobId(), load.steps())),
                log -> model.onJobLog(load.requestId(), log),
                message -> model.onJobLogFailure(load.requestId(), message));
    }

    /** Reads a job that runs again, for the log that follows it: the model answers with the next read, or with its log. */
    private void readJob(AppModel.Effect.ReadJob read) {
        read(
                () -> actions.job(read.repo(), read.jobId()),
                job -> run(model.onJob(read.requestId(), job)),
                message -> model.onJobLogFailure(read.requestId(), message));
    }

    /** Waits for the cursor to rest, then counts: nothing is asked for an item only passed over. */
    private void loadAuthorCount(AppModel.Effect.LoadAuthorCount load) {
        try {
            Thread.sleep(load.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        post(() -> {
            if (model.wantsAuthorCount(load.requestId())) {
                part(
                        () -> work.openBy(load.repo(), load.login()),
                        count -> model.onAuthorCount(load.requestId(), Optional.of(count)),
                        _ -> model.onAuthorCount(load.requestId(), Optional.empty()));
            }
        });
    }

    /** Waits before the next read of a followed job: the model decides then whether its log is still open. */
    private void waitJob(AppModel.Effect.WaitJob wait) {
        try {
            Thread.sleep(wait.delay());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        }
        post(() -> run(model.onJobDue(wait.requestId(), wait.jobId())));
    }

    private void loadChecks(AppModel.Effect.LoadPull load, String headSha, Optional<String> base) {
        try {
            // A token that cannot read Actions still sees the checks: only the offer to approve is lost
            CompletableFuture<Optional<RunApproval>> approval =
                    beside(() -> hint(() -> actions.approval(load.repo(), load.number(), headSha), Optional.empty()));
            PullDetail.Checks checks = pulls.checks(load.repo(), headSha, base).withApproval(approval.join());
            post(() -> model.onPullChecks(load.requestId(), load.number(), checks));
        } catch (RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> run(model.onPullFailure(load.requestId(), load.number(), PullScreen.Part.CHECKS, message)));
        }
    }

    /** A blocking read or change that answers with a value, or fails. */
    @FunctionalInterface
    private interface Read<T> {
        T get() throws IOException;
    }

    /** A blocking change with nothing to answer but that it was done. */
    @FunctionalInterface
    private interface Write {
        void run() throws IOException;
    }

    /**
     * Blocking. Makes the call, then hands its answer, or why it failed, to the model on the render thread. Says whether
     * it answered.
     */
    private <T> boolean read(Read<T> call, Consumer<T> answered, Consumer<String> failed) {
        try {
            T answer = call.get();
            post(() -> answered.accept(answer));
            return true;
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> failed.accept(message));
            return false;
        }
    }

    /** Blocking. As {@link #read}, for a call that answers nothing. */
    private void change(Write call, Runnable done, Consumer<String> failed) {
        read(
                () -> {
                    call.run();
                    return null;
                },
                _ -> done.run(),
                failed);
    }

    /** Reads one part on its own thread, as {@link #read} does. */
    private <T> void part(Read<T> call, Consumer<T> answered, Consumer<String> failed) {
        background("gh-luna-part", () -> read(call, answered, failed));
    }

    /** Starts a read that others run beside. */
    private static <T> CompletableFuture<T> beside(Supplier<T> call) {
        return CompletableFuture.supplyAsync(call, Thread::startVirtualThread);
    }

    /** Blocking. What the call answers, or {@code otherwise} when it cannot be read: only for a hint the screens do without. */
    private static <T> T hint(Read<T> call, T otherwise) {
        try {
            return call.get();
        } catch (IOException | RuntimeException unreadable) {
            return otherwise;
        }
    }

    /**
     * The pull request with what its repository allows when it merges, its reactions and the user's subscription, all
     * read side by side. The settings are only
     * a hint for the merge popup: when they cannot be read, every method is offered and GitHub refuses the others.
     */
    private PullRequest pullWithSettings(RepoRef repo, int number) throws IOException {
        CompletableFuture<MergeSettings> settings = settingsOf(repo);
        CompletableFuture<Optional<ReactionTally>> reactions = beside(() -> descriptionReactions(repo, number));
        CompletableFuture<Optional<Subscription>> subscription = beside(() -> subscription(repo, number));
        PullRequest pull = withHeadBranch(pulls.pull(repo, number)).withSettings(settings.join());
        PullRequest reacted = reactions.join().map(pull::withReactions).orElse(pull);
        return subscription.join().map(reacted::withSubscription).orElse(reacted);
    }

    /** The merge settings, read beside the pull request: unknown when GitHub does not give them. */
    private CompletableFuture<MergeSettings> settingsOf(RepoRef repo) {
        return beside(() -> hint(() -> pulls.mergeSettings(repo), MergeSettings.UNKNOWN));
    }

    /**
     * A merged pull request with its head branch as GitHub has it now, for b to offer deleting it. Only a hint: when
     * it cannot be read, b says so and nothing is deleted.
     */
    private PullRequest withHeadBranch(PullRequest pull) {
        if (pull.state() != WorkItem.State.MERGED || pull.head().isEmpty()) {
            return pull;
        }
        return hint(() -> pull.withHeadBranch(pulls.headBranch(pull.repo(), pull.number(), pull.head())), pull);
    }

    /**
     * The issue, with whether it is pinned, its reactions and the user's subscription, all read beside it: only GraphQL
     * says. When the pin cannot be read, P is not offered.
     */
    private Issue issueHead(RepoRef repo, int number) throws IOException {
        CompletableFuture<Optional<Boolean>> pinned =
                beside(() -> hint(() -> Optional.of(issues.pinned(repo, number)), Optional.empty()));
        // The reactions with the user's own, which REST does not say
        CompletableFuture<Optional<ReactionTally>> reactions = beside(() -> descriptionReactions(repo, number));
        CompletableFuture<Optional<Subscription>> subscription = beside(() -> subscription(repo, number));
        Issue read = issues.issue(repo, number);
        Issue reacted = reactions.join().map(read::withReactions).orElse(read);
        Issue issue = pinned.join().map(reacted::withPinned).orElse(reacted);
        return subscription.join().map(issue::withSubscription).orElse(issue);
    }

    /**
     * Whether the user is subscribed to an issue or a pull request. Empty when GitHub cannot say, or does not let them
     * subscribe: W is not offered then.
     */
    private Optional<Subscription> subscription(RepoRef repo, int number) {
        return hint(() -> pulls.subscription(repo, number), Optional.empty());
    }

    /** The reactions on a description, with the user's own. Empty when GitHub cannot say: the screen shows none. */
    private Optional<ReactionTally> descriptionReactions(RepoRef repo, int number) {
        return hint(
                () -> Optional.of(
                        pulls.reactions(repo, number, Optional.empty()).tally()),
                Optional.empty());
    }

    /** The change of kind {@code type} the user chose: the screen never sends one without it. */
    private static <C extends PullChange> C chosen(Optional<PullChange> change, Class<C> type, String missing) {
        return change.filter(type::isInstance).map(type::cast).orElseThrow(() -> new IllegalStateException(missing));
    }

    private static MergeMethod method(Optional<PullChange> change) {
        return chosen(change, PullChange.Merge.class, "No merge method chosen").method();
    }

    /** The one place a pull request changes on GitHub: only a change the user confirmed on the screen reaches it. */
    private void performPull(AppModel.Effect.RunPull run) {
        AtomicReference<PullClient.Reverted> reverted = new AtomicReference<>();
        PullActionResult acted = act(run.requestId(), run.operation(), run.number(), () -> switch (run.operation()) {
            case APPROVE -> {
                pulls.approve(run.repo(), run.number());
                yield "Approved #" + run.number();
            }
            case WITHDRAW_REVIEW ->
                pulls.withdrawReview(run.repo(), run.number())
                        ? "Withdrew your approval of #" + run.number() + ": your review is requested again"
                        : "Withdrew your change request on #" + run.number();
            case MERGE, ADMIN_MERGE -> pulls.merge(run.repo(), run.number(), run.headSha(), method(run.change()));
            case AUTO_MERGE -> {
                MergeMethod method = method(run.change());
                pulls.enableAutoMerge(run.repo(), run.number(), run.headSha(), method);
                yield "#" + run.number() + " will merge (" + method.label().toLowerCase(Locale.ROOT)
                        + ") once the required reviews and checks pass";
            }
            case DISABLE_AUTO_MERGE -> {
                pulls.disableAutoMerge(run.repo(), run.number());
                yield "Turned off auto-merge for #" + run.number();
            }
            case UPDATE_BRANCH -> {
                PullChange.UpdateBranch update = chosen(
                        run.change(), PullChange.UpdateBranch.class, "No update method chosen for #" + run.number());
                pulls.updateBranch(run.repo(), run.number(), run.headSha(), update.method());
                yield "Updated #" + run.number() + " with its base branch "
                        + update.method().words();
            }
            case CHANGE_BASE -> {
                PullChange.Base base =
                        chosen(run.change(), PullChange.Base.class, "No base branch chosen for #" + run.number());
                pulls.changeBase(run.repo(), run.number(), base.to());
                yield "Moved #" + run.number() + " from " + base.from() + " onto " + base.to();
            }
            case RELATE -> {
                PullChange.Relate relate =
                        chosen(run.change(), PullChange.Relate.class, "No issue chosen for #" + run.number());
                Linked other = relate.other();
                issues.relate(run.repo(), run.number(), other.relation(), other.repo(), other.number(), relate.add());
                yield RelationText.done(run.number(), relate);
            }
            case DELETE_BRANCH -> {
                HeadBranch.Present deleted = pulls.deleteHeadBranch(run.repo(), run.number(), run.headSha());
                yield "Deleted the branch " + deleted.name()
                        + (deleted.repo().equals(run.repo())
                                ? ""
                                : " of " + deleted.repo().fullName());
            }
            case REVERT -> {
                PullClient.Reverted created = pulls.revert(run.repo(), run.number());
                reverted.set(created);
                yield "Opened #" + created.number() + " to revert #" + run.number();
            }
            case MARK_READY -> {
                pulls.markReady(run.repo(), run.number());
                yield "Marked #" + run.number() + " ready for review";
            }
            case CONVERT_TO_DRAFT -> {
                pulls.convertToDraft(run.repo(), run.number());
                yield "Converted #" + run.number() + " to a draft";
            }
            case CLOSE -> {
                pulls.close(run.repo(), run.number());
                yield "Closed #" + run.number();
            }
            case CLOSE_NOT_PLANNED -> throw new IllegalStateException("A pull request has no close reason");
            case REOPEN -> {
                pulls.reopen(run.repo(), run.number());
                yield "Reopened #" + run.number();
            }
            case COPILOT_REVIEW -> {
                PullChange.CopilotReview review =
                        chosen(run.change(), PullChange.CopilotReview.class, "No effort chosen for #" + run.number());
                pulls.requestCopilotReview(run.repo(), run.number(), review.effort());
                yield "Asked Copilot to review #" + run.number() + " with "
                        + review.effort().words() + ": press r in a few minutes to see it";
            }
            case APPROVE_RUNS -> {
                PullChange.ApproveRuns runs = chosen(
                        run.change(), PullChange.ApproveRuns.class, "No workflow run chosen on #" + run.number());
                yield approveRuns(run.repo(), runs.approval());
            }
            case RERUN_CHECK -> {
                PullChange.RerunCheck check =
                        chosen(run.change(), PullChange.RerunCheck.class, "No check chosen on #" + run.number());
                // GitHub Actions re-runs its own jobs; any other app is asked to run its check again
                if (check.jobId().isPresent()) {
                    actions.rerunJob(run.repo(), check.jobId().get());
                } else {
                    pulls.rerequestCheck(run.repo(), check.checkRunId());
                }
                yield "Asked GitHub to run " + check.name() + " again on #" + run.number();
            }
            default -> shared(run.operation(), run.repo(), run.number(), run.change(), false);
        });
        PullActionResult done = acted.ok() && reverted.get() != null ? acted.withReverted(reverted.get()) : acted;
        post(() -> run(model.onPullActionDone(done)));
    }

    /** Only the clone changes: git fetches the pull request, and nothing is written on GitHub. */
    private void checkOutPull(AppModel.Effect.CheckOutPull run) {
        PullActionResult done = act(
                run.requestId(),
                PullOperation.CHECK_OUT,
                run.checkout().number(),
                () -> git.checkOut(run.path(), run.checkout()));
        post(() -> run(model.onPullActionDone(done)));
    }

    /**
     * The one place a workflow run held for a maintainer is approved, from the pull request screen or the actions tab,
     * once the user confirmed the runs the warning named, a few at a time. A refused run does not stop the others, and the
     * failure says how many were approved.
     */
    private String approveRuns(RepoRef repo, RunApproval approval) throws IOException {
        List<WorkflowRun> runs = approval.runs();
        List<Optional<Exception>> refusals = throttledAll(runs, BULK_PARALLELISM, held -> {
            try {
                actions.approve(repo, held);
                return Optional.<Exception>empty();
            } catch (IOException | RuntimeException refused) {
                return Optional.of(refused);
            }
        });
        int approved = (int) refusals.stream().filter(Optional::isEmpty).count();
        for (int index = 0; index < runs.size(); index++) {
            if (refusals.get(index).isPresent()) {
                String reason = messageOf(refusals.get(index).get());
                throw new IOException(
                        approved == 0
                                ? reason
                                : "approved " + approved + " of " + runs.size() + " runs, GitHub refused "
                                        + runs.get(index).workflow() + ": " + reason);
            }
        }
        String which = runs.size() == 1 ? runs.getFirst().workflow() : runs.size() + " workflow runs";
        String where = approval.pull().map(number -> " on #" + number).orElse("");
        return "Approved " + which + where + ": " + (runs.size() == 1 ? "it starts" : "they start")
                + " in a few seconds";
    }

    /** A change that reads its message from GitHub's call, or the reason it failed. */
    @FunctionalInterface
    private interface Change {
        String apply() throws IOException;
    }

    private static PullActionResult act(long requestId, PullOperation operation, int number, Change change) {
        try {
            return new PullActionResult(requestId, operation, number, true, change.apply());
        } catch (IOException | RuntimeException failure) {
            return new PullActionResult(
                    requestId, operation, number, false, operation.label() + " failed: " + messageOf(failure));
        }
    }

    /**
     * What a pull request and an issue change alike: the assignees, the labels, the title, the description and the
     * conversation.
     */
    private String shared(PullOperation operation, RepoRef repo, int number, Optional<PullChange> change, boolean issue)
            throws IOException {
        return switch (operation) {
            case ASSIGN -> {
                pulls.assign(repo, number);
                yield "Assigned #" + number + " to you";
            }
            case UNASSIGN -> {
                pulls.unassign(repo, number);
                yield "Removed you from the assignees of #" + number;
            }
            case COMMENT -> {
                PullChange.Comment comment = chosen(change, PullChange.Comment.class, "Nothing to post on #" + number);
                if (comment.followUp()) {
                    pulls.copilotFollowUp(repo, number, comment.body());
                    yield "Posted on #" + number + ". Check Agents for Copilot activity.";
                }
                pulls.comment(repo, number, comment.body());
                yield comment.replyTo().isPresent() ? "Replied on #" + number : "Commented on #" + number;
            }
            case EDIT_COMMENT -> {
                PullChange.EditComment target =
                        chosen(change, PullChange.EditComment.class, "No comment chosen on #" + number);
                pulls.editComment(repo, target.id(), target.inline(), target.body());
                yield "Edited your comment on #" + number;
            }
            case HIDE_COMMENT, UNHIDE_COMMENT, DELETE_COMMENT -> {
                PullChange.Moderation target =
                        chosen(change, PullChange.Moderation.class, "No comment chosen on #" + number);
                yield switch (operation) {
                    case HIDE_COMMENT -> {
                        HideReason reason = target.reason().orElseThrow();
                        pulls.hideComment(target.nodeId(), reason);
                        yield "Hid " + target.author() + "'s comment on #" + number + " as " + reason.words();
                    }
                    case UNHIDE_COMMENT -> {
                        pulls.unhideComment(target.nodeId());
                        yield "Unhid " + target.author() + "'s comment on #" + number;
                    }
                    default -> {
                        pulls.deleteComment(repo, target.id(), target.inline());
                        yield "Deleted " + target.author() + "'s comment on #" + number;
                    }
                };
            }
            case LOCK -> {
                PullChange.Lock lock = chosen(change, PullChange.Lock.class, "No lock reason chosen on #" + number);
                pulls.lock(repo, number, lock.reason());
                yield "Locked the conversation of #" + number
                        + lock.reason()
                                .map(reason -> " as " + reason.apiValue())
                                .orElse("");
            }
            case UNLOCK -> {
                pulls.unlock(repo, number);
                yield "Unlocked the conversation of #" + number;
            }
            case SUBSCRIBE -> {
                pulls.subscribe(repo, number, Subscription.SUBSCRIBED);
                yield "Subscribed to #" + number;
            }
            case UNSUBSCRIBE -> {
                pulls.subscribe(repo, number, Subscription.UNSUBSCRIBED);
                yield "Unsubscribed from #" + number + ": GitHub notifies you only when you take part or are mentioned";
            }
            case REACT -> {
                PullChange.Reactions reactions =
                        chosen(change, PullChange.Reactions.class, "No reaction chosen on #" + number);
                pulls.react(reactions.subjectId(), reactions.added(), reactions.removed());
                yield "Changed your reactions on " + reactions.target() + " on #" + number;
            }
            case REQUEST_REVIEWS -> {
                PullChange.Reviewers reviewers =
                        chosen(change, PullChange.Reviewers.class, "No reviewer chosen on #" + number);
                pulls.requestReviews(repo, number, reviewers.added(), reviewers.removed());
                yield "Changed who is asked to review #" + number;
            }
            case RENAME, RELABEL, REASSIGN, EDIT_BODY -> {
                PullChange edit =
                        change.orElseThrow(() -> new IllegalStateException("Nothing to change on #" + number));
                yield switch (edit) {
                    case PullChange.Title title -> {
                        if (issue) {
                            issues.renameIssue(repo, number, title.title());
                        } else {
                            pulls.rename(repo, number, title.title());
                        }
                        yield "Renamed #" + number;
                    }
                    case PullChange.Body body -> {
                        if (issue) {
                            issues.describeIssue(repo, number, body.body());
                        } else {
                            pulls.describe(repo, number, body.body());
                        }
                        yield "Changed the description of #" + number;
                    }
                    case PullChange.Labels labels -> {
                        pulls.relabel(repo, number, labels.added(), labels.removed());
                        yield "Changed the labels of #" + number;
                    }
                    case PullChange.Assignees assignees -> {
                        pulls.reassign(repo, number, assignees.added(), assignees.removed());
                        yield "Changed the assignees of #" + number;
                    }
                    case PullChange.Comment _ -> throw new IllegalStateException("A comment is not an edit");
                    case PullChange.Moderation _ ->
                        throw new IllegalStateException("A hidden or deleted comment is not an edit");
                    case PullChange.EditComment _ ->
                        throw new IllegalStateException("A comment's new text is not a title or description");
                    case PullChange.Reactions _ -> throw new IllegalStateException("A reaction is not an edit");
                    case PullChange.Merge _ -> throw new IllegalStateException("A merge is not an edit");
                    case PullChange.CopilotReview _ ->
                        throw new IllegalStateException("A Copilot review is not an edit");
                    case PullChange.UpdateBranch _ -> throw new IllegalStateException("A branch update is not an edit");
                    case PullChange.LinkBranch _ -> throw new IllegalStateException("A new branch is not an edit");
                    case PullChange.SwitchBranch _ -> throw new IllegalStateException("A checkout is not an edit");
                    case PullChange.Transfer _ -> throw new IllegalStateException("Only issues can be transferred");
                    case PullChange.Base _ -> throw new IllegalStateException("A new base is not an edit");
                    case PullChange.ApproveRuns _ ->
                        throw new IllegalStateException("Approving workflow runs is not an edit");
                    case PullChange.RerunCheck _ ->
                        throw new IllegalStateException("Re-running a check is not an edit");
                    case PullChange.Relate _ -> throw new IllegalStateException("A relationship is not an edit");
                    case PullChange.Lock _ -> throw new IllegalStateException("A lock is not an edit");
                    case PullChange.Reviewers _ -> throw new IllegalStateException("A review request is not an edit");
                };
            }
            case APPROVE,
                    WITHDRAW_REVIEW,
                    MERGE,
                    ADMIN_MERGE,
                    AUTO_MERGE,
                    DISABLE_AUTO_MERGE,
                    UPDATE_BRANCH,
                    CHANGE_BASE,
                    CHECK_OUT,
                    DELETE_BRANCH,
                    REVERT,
                    MARK_READY,
                    CONVERT_TO_DRAFT,
                    CLOSE,
                    CLOSE_NOT_PLANNED,
                    REOPEN,
                    COPILOT_REVIEW,
                    APPROVE_RUNS,
                    RERUN_CHECK,
                    RELATE,
                    LINK_BRANCH,
                    SWITCH_BRANCH,
                    TRANSFER,
                    PIN,
                    UNPIN -> throw new IllegalStateException("Not a shared change");
        };
    }

    private static CloseReason closeReason(PullOperation operation) {
        return operation == PullOperation.CLOSE_NOT_PLANNED ? CloseReason.NOT_PLANNED : CloseReason.COMPLETED;
    }

    private static String closedMessage(PullOperation operation, int number) {
        return operation == PullOperation.CLOSE_NOT_PLANNED
                ? "Closed #" + number + " as not planned"
                : "Closed #" + number + " as completed";
    }

    /** Starts the browser off the render thread. If it cannot start, the screen says so and shows the link. */
    private void openInBrowser(String url) {
        try {
            Browser.open(url);
        } catch (IOException | RuntimeException failure) {
            String message = "Could not start a browser. Open this link yourself: " + url;
            post(() -> model.onBrowserFailure(message));
        }
    }

    /**
     * Runs a confirmed change on the marked items, {@link #BULK_PARALLELISM} at a time. Before an approve, merge or close,
     * each pull request is read again and checked as the pull request screen checks it, so a change GitHub would refuse
     * is reported instead. A bulk merge never bypasses branch protection: that needs the pull request screen. Outcomes
     * keep the order they were marked in.
     */
    private void performBulk(AppModel.Effect.RunBulk run) {
        // GitHub lists pinned issues in the order they were pinned, so they go one after the other, as marked
        List<BulkResult.Outcome> outcomes = run.operation().pins()
                ? run.items().stream()
                        .map(item -> bulkOutcome(run.operation(), item))
                        .toList()
                : throttledAll(run.items(), BULK_PARALLELISM, item -> switch (run.operation()) {
                    case RELABEL -> relabelOutcome(item, run.names());
                    case REASSIGN -> reassignOutcome(item, run.names());
                    default -> bulkOutcome(run.operation(), item);
                });
        BulkResult done =
                new BulkResult(run.requestId(), run.operation(), outcomes, Dashboard.Bulk.noun(run.items()) + "s");
        post(() -> run(model.onBulkDone(done, run.names())));
    }

    /**
     * Adds the labels chosen that the item lacks and removes those taken off that it has, as the list showed them. Any
     * other label stays.
     */
    private BulkResult.Outcome relabelOutcome(WorkItem item, BulkLabels.Change names) {
        try {
            pulls.relabel(
                    item.repo(), item.number(), names.added(Picking.LABELS, item), names.removed(Picking.LABELS, item));
            return done(item, "Changed the labels of #" + item.number());
        } catch (IOException | RuntimeException failure) {
            return refused(item, PullOperation.RELABEL.label() + " failed: " + messageOf(failure));
        }
    }

    /**
     * Adds the logins chosen that the item lacks and removes those taken off that it has, as the list showed them. Any
     * other assignee stays.
     */
    private BulkResult.Outcome reassignOutcome(WorkItem item, BulkLabels.Change names) {
        try {
            pulls.reassign(
                    item.repo(),
                    item.number(),
                    names.added(Picking.ASSIGNEES, item),
                    names.removed(Picking.ASSIGNEES, item));
            return done(item, "Changed the assignees of #" + item.number());
        } catch (IOException | RuntimeException failure) {
            return refused(item, PullOperation.REASSIGN.label() + " failed: " + messageOf(failure));
        }
    }

    /**
     * The pull request as a bulk change checks it: only a merge past branch protection needs to know whether the user
     * may bypass it, and only a merge needs the repository's merge settings.
     */
    private PullRequest pullToChange(WorkItem item, PullOperation change) throws IOException {
        if (change == PullOperation.ADMIN_MERGE) {
            return pulls.pull(item.repo(), item.number());
        }
        if (change != PullOperation.MERGE) {
            return pulls.pullAlone(item.repo(), item.number());
        }
        CompletableFuture<MergeSettings> settings = settingsOf(item.repo());
        return pulls.pullAlone(item.repo(), item.number()).withSettings(settings.join());
    }

    private BulkResult.Outcome bulkOutcome(PullOperation operation, WorkItem item) {
        try {
            // Assignment works on issues too, and on a closed item: there is nothing to check first
            if (operation == PullOperation.ASSIGN) {
                pulls.assign(item.repo(), item.number());
                return done(item, "Assigned #" + item.number());
            }
            if (operation == PullOperation.UNASSIGN) {
                pulls.unassign(item.repo(), item.number());
                return done(item, "Unassigned #" + item.number());
            }
            // An issue closes as completed or as not planned, or reopens; it is read first, as a pull request is, so
            // one already in that state is reported
            if (item.kind() == WorkItem.Kind.ISSUE && operation.pins()) {
                issues.pin(item.repo(), item.number(), operation == PullOperation.PIN);
                return done(item, pinnedMessage(operation, item.number()));
            }
            if (item.kind() == WorkItem.Kind.ISSUE) {
                if (!operation.closes() && operation != PullOperation.REOPEN) {
                    return refused(item, operation.label() + " is for pull requests");
                }
                Issue issue = issues.issue(item.repo(), item.number());
                if (operation == PullOperation.REOPEN) {
                    if (issue.state() == WorkItem.State.OPEN) {
                        return refused(item, "#" + item.number() + " is already open");
                    }
                    issues.reopenIssue(item.repo(), item.number());
                    return done(item, "Reopened #" + item.number());
                }
                if (issue.state() != WorkItem.State.OPEN) {
                    return refused(item, "#" + item.number() + " is already closed");
                }
                issues.closeIssue(item.repo(), item.number(), closeReason(operation));
                return done(item, closedMessage(operation, item.number()));
            }
            // A pull request has no close reason: marked with issues closed as not planned, it closes without merging
            PullOperation change = operation.closes() ? PullOperation.CLOSE : operation;
            PullRequest pull = pullToChange(item, change);
            PullDetail read = new PullDetail(pull, List.of(), List.of(), PullDetail.Checks.none());
            Optional<String> refusal = PullPlan.refusal(Optional.of(read), change);
            if (refusal.isPresent()) {
                return refused(item, refusal.get());
            }
            if (change == PullOperation.WITHDRAW_REVIEW) {
                boolean requested = pulls.withdrawReview(item.repo(), item.number());
                return new BulkResult.Outcome(
                        item.repo(),
                        item.number(),
                        true,
                        requested
                                ? "Withdrew your approval of #" + item.number()
                                : "Withdrew your change request on #" + item.number(),
                        requested);
            }
            String message = switch (change) {
                case APPROVE -> {
                    pulls.approve(item.repo(), item.number());
                    yield "Approved #" + item.number();
                }
                // Each repository merges its own way: a merge commit where allowed, else squash or rebase
                case MERGE, ADMIN_MERGE ->
                    pulls.merge(
                            item.repo(),
                            item.number(),
                            pull.headSha(),
                            pull.settings().preferred());
                case CLOSE -> {
                    pulls.close(item.repo(), item.number());
                    yield "Closed #" + item.number();
                }
                case REOPEN -> {
                    pulls.reopen(item.repo(), item.number());
                    yield "Reopened #" + item.number();
                }
                case MARK_READY -> {
                    pulls.markReady(item.repo(), item.number());
                    yield "Marked #" + item.number() + " ready for review";
                }
                case CONVERT_TO_DRAFT -> {
                    pulls.convertToDraft(item.repo(), item.number());
                    yield "Converted #" + item.number() + " to a draft";
                }
                case WITHDRAW_REVIEW,
                        CLOSE_NOT_PLANNED,
                        AUTO_MERGE,
                        DISABLE_AUTO_MERGE,
                        UPDATE_BRANCH,
                        CHANGE_BASE,
                        CHECK_OUT,
                        DELETE_BRANCH,
                        REVERT,
                        ASSIGN,
                        UNASSIGN,
                        REASSIGN,
                        REQUEST_REVIEWS,
                        RENAME,
                        RELABEL,
                        EDIT_BODY,
                        EDIT_COMMENT,
                        COMMENT,
                        HIDE_COMMENT,
                        UNHIDE_COMMENT,
                        DELETE_COMMENT,
                        REACT,
                        COPILOT_REVIEW,
                        APPROVE_RUNS,
                        RERUN_CHECK,
                        RELATE,
                        LINK_BRANCH,
                        SWITCH_BRANCH,
                        TRANSFER,
                        PIN,
                        UNPIN,
                        LOCK,
                        UNLOCK,
                        SUBSCRIBE,
                        UNSUBSCRIBE -> throw new IllegalStateException("Not a bulk change");
            };
            return done(item, message);
        } catch (IOException | RuntimeException failure) {
            return refused(item, operation.label() + " failed: " + messageOf(failure));
        }
    }

    private static BulkResult.Outcome done(WorkItem item, String message) {
        return new BulkResult.Outcome(item.repo(), item.number(), true, message);
    }

    private static BulkResult.Outcome refused(WorkItem item, String reason) {
        return new BulkResult.Outcome(item.repo(), item.number(), false, reason);
    }

    private static String pinnedMessage(PullOperation operation, int number) {
        return (operation == PullOperation.PIN ? "Pinned #" : "Unpinned #") + number;
    }

    /** Pull requests changed at once in a bulk run: enough to finish a batch quickly, few enough to stay polite to GitHub. */
    static final int BULK_PARALLELISM = 5;

    private static RepoInfo safelyInfo(Supplier<RepoInfo> call) {
        try {
            return call.get();
        } catch (RuntimeException failure) {
            return new RepoInfo.Unavailable(messageOf(failure));
        }
    }

    private static String messageOf(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? failure.getClass().getSimpleName() : message;
    }

    /** Anything that escapes would leave the picker on "loading" forever, so it becomes a visible state. */
    private static RepoListing safely(Supplier<RepoListing> call) {
        try {
            return call.get();
        } catch (RuntimeException failure) {
            return new RepoListing.Failed(messageOf(failure));
        }
    }
}
