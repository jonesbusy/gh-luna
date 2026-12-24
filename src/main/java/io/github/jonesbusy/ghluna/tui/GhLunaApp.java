package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.buffer.Buffer;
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
import dev.tamboui.tui.event.MouseEvent;
import dev.tamboui.tui.event.PasteEvent;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitSetting;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.github.ActionsClient;
import io.github.jonesbusy.ghluna.github.ActivityClient;
import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.CloseReason;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.Diagnosis;
import io.github.jonesbusy.ghluna.github.DoctorClient;
import io.github.jonesbusy.ghluna.github.FeedClient;
import io.github.jonesbusy.ghluna.github.FeedEvent;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.github.HeadBranch;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.Issue;
import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.JobLog;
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
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.ReleasesClient;
import io.github.jonesbusy.ghluna.github.RepoForks;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoInfoClient;
import io.github.jonesbusy.ghluna.github.RepoLister;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.SearchLimited;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SignInRequired;
import io.github.jonesbusy.ghluna.github.Stack;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowBadge;
import io.github.jonesbusy.ghluna.github.WorkflowDispatch;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.process.Editor;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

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
    private final ActionsClient actions;
    private final ReleasesClient releases;
    private final SecurityClient security;
    private final StackClient stacks;
    private final NotificationsClient notifications;
    private final FeedClient feed;
    private final ContentClient contents;
    private final ActivityClient activity;
    private final DoctorClient doctor;
    private final AppView view;
    private final Editor editor = Editor.system();
    private final FeedFilterFile feedFilter = FeedFilterFile.user();

    private static final String JLINE_PROVIDER = "org.jline.terminal.provider";

    /** The file handed to the editor: set before the screen stops, cleared once it is back. */
    private volatile AppModel.Effect.EditFile editing;

    /** The real path of the file handed to the editor, checked to stay inside the clone. */
    private volatile Path editingFile;

    /** Results that came back while the editor had the terminal, run once the screen is back. */
    private final Queue<Runnable> held = new ConcurrentLinkedQueue<>();

    /** The read of the last year's commits, which can wait seconds for GitHub. Only the render thread uses it. */
    private Optional<CommitsRead> commitsRead = Optional.empty();

    private record CommitsRead(long requestId, Thread thread) {}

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
            ActionsClient actions,
            ReleasesClient releases,
            SecurityClient security,
            StackClient stacks,
            NotificationsClient notifications,
            FeedClient feed,
            ContentClient contents,
            ActivityClient activity,
            DoctorClient doctor,
            AppView view) {
        this.model = model;
        this.finder = finder;
        this.lister = lister;
        this.infos = infos;
        this.git = git;
        this.work = work;
        this.pulls = pulls;
        this.actions = actions;
        this.releases = releases;
        this.security = security;
        this.stacks = stacks;
        this.notifications = notifications;
        this.feed = feed;
        this.contents = contents;
        this.activity = activity;
        this.doctor = doctor;
        this.view = view;
    }

    /**
     * TamboUI treats Tab and Shift+Tab as focus moves and stops them there, even with nothing focusable, so they never
     * reach {@link #onEvent}. The screen has no focusable elements: unbinding them hands the keys to {@link KeyMap}.
     */
    static final Bindings BINDINGS = BindingSets.defaults().toBuilder()
            .unbind("focusNext")
            .unbind("focusPrevious")
            .build();

    @Override
    protected TuiConfig configure() {
        return TuiConfig.builder()
                .bindings(BINDINGS)
                .shutdownHook(true)
                // Clicks and the wheel, unless V released the mouse before the editor took the terminal. TamboUI
                // turns the capture off again when the app stops
                .mouseCapture(!model.mouseReleased())
                // A paste arrives as one event, never as keys that a list would run as commands
                .bracketedPaste(true)
                .resizeGracePeriod(Duration.ofMillis(50))
                .build();
    }

    /**
     * Hands a result to the render thread. While the editor has the terminal, it waits for the screen to come back. A
     * call still running when the app quits finds no runner: it is dropped.
     */
    private void post(Runnable action) {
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
        while (true) {
            super.run();
            AppModel.Effect.EditFile edit = editing;
            if (edit == null) {
                return;
            }
            editorFailure = editor.edit(editingFile, edit.checkout());
        }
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
        return view.render(model.state(), size.width(), size.height());
    }

    private EventResult onEvent(Event event) {
        if (event instanceof KeyEvent key) {
            Action action = KeyMap.actionFor(key, modeOf(model.state()));
            if (action != Action.Command.NONE) {
                Size size = runner().tuiRunner().terminal().size();
                run(model.update(action, AppView.pageRows(size.height()), size.width(), size.height()));
                return EventResult.HANDLED;
            }
        }
        if (event instanceof PasteEvent paste) {
            paste(paste.text());
            return EventResult.HANDLED;
        }
        if (event instanceof MouseEvent mouse) {
            Size size = runner().tuiRunner().terminal().size();
            AppState state = model.state();
            Action action = MouseMap.actionFor(mouse, () -> onScreen(state, size), overlay(state));
            if (action != Action.Command.NONE) {
                run(model.update(action, AppView.pageRows(size.height()), size.width(), size.height()));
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
        }
    }

    /**
     * Ctrl+V or the middle button: the first clipboard command that answers gives the text, pasted on the screen's
     * thread. Each runs without a shell, and none sends anything anywhere.
     */
    private void readClipboard(AppModel.Effect.ReadClipboard read) {
        for (List<String> command :
                Clipboard.readCommands(System.getProperty("os.name", ""), System.getenv(), read.selection())) {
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
        post(() -> model.onClipboardUnread(read.selection()));
    }

    /** The frame on screen, drawn again off the terminal so a click can read what lies under it. */
    private Buffer onScreen(AppState state, Size size) {
        return Frames.render(view.render(state, size.width(), size.height()), size.width(), size.height());
    }

    private static boolean overlay(AppState state) {
        return state.overlaid()
                || (state.screen() == AppState.Screen.PICKER
                        && state.picker().context().open());
    }

    private AppState state() {
        return model.state();
    }

    /** Forks into the chosen account: the one place a repository is created on GitHub, after the user confirmed it. */
    private void createFork(AppModel.Effect.CreateFork fork) {
        boolean ok;
        String message;
        try {
            RepoRef created = infos.createFork(fork.repo(), fork.target(), fork.organisation());
            ok = true;
            message = "Forked into " + created.fullName() + ". GitHub may take a moment to fill it.";
        } catch (IOException | RuntimeException failure) {
            ok = false;
            message = "Fork failed: " + messageOf(failure);
        }
        boolean done = ok;
        String text = message;
        post(() -> run(model.onRepoActionDone(fork.requestId(), done, text)));
    }

    /** Asks GitHub for the open pull requests of each fork, a few at a time, each answer shown as it comes. */
    private void checkForks(AppModel.Effect.CheckForks check) {
        throttledAll(check.forks(), REPO_CHANGE_PARALLELISM, fork -> checkFork(check, fork));
    }

    /** Asks for one fork, reports the answer, and says whether there was one. */
    private boolean checkFork(AppModel.Effect.CheckForks check, RepoRef fork) {
        OpenPulls pulls = OpenPulls.of(List.of());
        Optional<String> error = Optional.empty();
        try {
            pulls = infos.openPulls(fork);
        } catch (IOException | RuntimeException failure) {
            error = Optional.of(messageOf(failure));
        }
        OpenPulls found = pulls;
        Optional<String> reason = error;
        post(() -> run(model.onForkChecked(check.requestId(), fork, found, reason)));
        return reason.isEmpty();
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
        boolean ok;
        String message;
        try {
            message = changeRepo(change, target);
            ok = true;
        } catch (IOException | RuntimeException failure) {
            ok = false;
            message = messageOf(failure);
        }
        boolean done = ok;
        String text = message;
        post(() -> run(model.onRepoChangeStep(change.requestId(), target.repo(), done, text)));
        return ok;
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
     * must still answer "not found" and git must fail to reach the clone's remote, so a repository that came back, or
     * that only looked gone, keeps its clone.
     */
    private void deleteClone(AppModel.Effect.DeleteClone delete) {
        boolean ok;
        String message;
        try {
            message = removeClone(delete);
            ok = true;
        } catch (IOException | RuntimeException failure) {
            ok = false;
            message = "Nothing deleted: " + messageOf(failure);
        }
        boolean done = ok;
        String text = message;
        post(() -> run(model.onRepoActionDone(delete.requestId(), done, text)));
    }

    private String removeClone(AppModel.Effect.DeleteClone delete) throws IOException {
        RepoInfo info = safelyInfo(() -> infos.details(delete.repo()));
        if (!(info instanceof RepoInfo.Gone)) {
            throw new IOException("GitHub did not confirm that " + delete.repo().fullName() + " is gone");
        }
        Optional<GitHubRemotes.Match> remote =
                GitHubRemotes.choose(finder.remotes().read(delete.folder()));
        if (remote.isEmpty() || !remote.get().repo().equals(delete.repo())) {
            throw new IOException(
                    delete.folder() + " is not a clone of " + delete.repo().fullName() + " any more");
        }
        List<String> untrusted = git.untrusted(delete.folder());
        if (!untrusted.isEmpty()) {
            throw new IOException(UntrustedFolderException.message(untrusted) + ": open it and trust it first");
        }
        if (git.reachable(delete.folder(), remote.get().remote().name())) {
            throw new IOException(
                    "git can still reach the remote " + remote.get().remote().name());
        }
        new CloneRemover(finder.remotes()).remove(delete.folder(), delete.root(), delete.repo());
        return "Deleted " + delete.folder() + ".";
    }

    private static KeyMap.Mode modeOf(AppState state) {
        // The doctor only reads: no key under it is text while it is open
        if (state.doctor().isPresent()) {
            return KeyMap.Mode.BROWSE;
        }
        // The help covers everything under it: its keyword takes the keys only while it is typed
        if (state.helpVisible()) {
            return state.help().typing() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
        }
        if (state.typingRepoName()) {
            return KeyMap.Mode.CONTEXT;
        }
        if (state.screen() == AppState.Screen.PICKER && state.picker().context().open()) {
            return KeyMap.Mode.CONTEXT;
        }
        if (state.editingText()) {
            return KeyMap.Mode.EDIT;
        }
        return state.filtering() ? KeyMap.Mode.FILTER : KeyMap.Mode.BROWSE;
    }

    private void run(AppModel.Effect effect) {
        stopUnwantedCommits();
        switch (effect) {
            case AppModel.Effect.Quit ignored -> quit();
            case AppModel.Effect.Load load ->
                Thread.ofVirtual().name("gh-luna-load").start(() -> load(load));
            case AppModel.Effect.SearchRepos search ->
                Thread.ofVirtual().name("gh-luna-search-repos").start(() -> searchRepos(search));
            case AppModel.Effect.LoadRepo load ->
                Thread.ofVirtual().name("gh-luna-repo").start(() -> loadRepo(load));
            case AppModel.Effect.Run operation -> {
                // Read on the render thread, which owns the state: the clone takes the protocol of the clones found
                List<String> knownUrls = state().picker().locals().stream()
                        .map(clone -> clone.remote().remote().url())
                        .toList();
                Thread.ofVirtual().name("gh-luna-operation").start(() -> perform(operation, knownUrls));
            }
            case AppModel.Effect.LoadWork load ->
                Thread.ofVirtual().name("gh-luna-work").start(() -> loadWork(load));
            case AppModel.Effect.LoadMoreWork load ->
                Thread.ofVirtual().name("gh-luna-more-work").start(() -> loadMoreWork(load));
            case AppModel.Effect.SearchWork search ->
                Thread.ofVirtual().name("gh-luna-search").start(() -> searchWork(search));
            case AppModel.Effect.LoadDashboard load ->
                Thread.ofVirtual().name("gh-luna-dashboard").start(() -> loadDashboard(load));
            case AppModel.Effect.LoadPull load -> loadPull(load);
            case AppModel.Effect.RunPull run ->
                Thread.ofVirtual().name("gh-luna-pull-change").start(() -> performPull(run));
            case AppModel.Effect.CheckOutPull run ->
                Thread.ofVirtual().name("gh-luna-check-out").start(() -> checkOutPull(run));
            case AppModel.Effect.LoadIssue load -> loadIssue(load);
            case AppModel.Effect.RunIssue run ->
                Thread.ofVirtual().name("gh-luna-issue-change").start(() -> performIssue(run));
            case AppModel.Effect.LoadBranches load ->
                Thread.ofVirtual().name("gh-luna-branches").start(() -> loadBranches(load));
            case AppModel.Effect.LoadBranchPulls load ->
                Thread.ofVirtual().name("gh-luna-branch-pulls").start(() -> loadBranchPulls(load));
            case AppModel.Effect.CountLostCommits count ->
                Thread.ofVirtual().name("gh-luna-lost-commits").start(() -> countLostCommits(count));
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
            case AppModel.Effect.CommitChanges commit ->
                Thread.ofVirtual().name("gh-luna-commit").start(() -> commit(commit));
            case AppModel.Effect.LoadPullForm load ->
                Thread.ofVirtual().name("gh-luna-pull-form").start(() -> loadPullForm(load));
            case AppModel.Effect.CreatePull create ->
                Thread.ofVirtual().name("gh-luna-new-pull").start(() -> createPull(create));
            case AppModel.Effect.LoadLocalDiff load ->
                Thread.ofVirtual().name("gh-luna-local-diff").start(() -> loadLocalDiff(load));
            case AppModel.Effect.ReadFile read ->
                Thread.ofVirtual().name("gh-luna-file").start(() -> readFile(read));
            case AppModel.Effect.SearchFiles search ->
                Thread.ofVirtual().name("gh-luna-search").start(() -> searchFiles(search));
            case AppModel.Effect.LoadRemoteFiles load ->
                Thread.ofVirtual().name("gh-luna-remote-files").start(() -> loadRemoteFiles(load));
            case AppModel.Effect.ReadRemoteFile read ->
                Thread.ofVirtual().name("gh-luna-remote-file").start(() -> readRemoteFile(read));
            case AppModel.Effect.LoadBlame load ->
                Thread.ofVirtual().name("gh-luna-blame").start(() -> loadBlame(load));
            case AppModel.Effect.LoadLocalCommitDiff load ->
                Thread.ofVirtual().name("gh-luna-local-commit").start(() -> loadLocalCommitDiff(load));
            case AppModel.Effect.LoadLabels load ->
                Thread.ofVirtual().name("gh-luna-labels").start(() -> loadLabels(load));
            case AppModel.Effect.LoadStacks load ->
                Thread.ofVirtual().name("gh-luna-stacks").start(() -> loadStacks(load));
            case AppModel.Effect.LoadStack load ->
                Thread.ofVirtual().name("gh-luna-stack").start(() -> loadStack(load));
            case AppModel.Effect.MergeStack merge ->
                Thread.ofVirtual().name("gh-luna-merge-stack").start(() -> mergeStack(merge));
            case AppModel.Effect.PollStackMerge poll ->
                Thread.ofVirtual().name("gh-luna-merge-stack-poll").start(() -> pollStackMerge(poll));
            case AppModel.Effect.CountLabelUses count ->
                Thread.ofVirtual().name("gh-luna-label-uses").start(() -> countLabelUses(count));
            case AppModel.Effect.CreateLabel create ->
                Thread.ofVirtual().name("gh-luna-create-label").start(() -> createLabel(create));
            case AppModel.Effect.DeleteLabel delete ->
                Thread.ofVirtual().name("gh-luna-delete-label").start(() -> deleteLabel(delete));
            case AppModel.Effect.LoadAssignees load ->
                Thread.ofVirtual().name("gh-luna-assignees").start(() -> loadAssignees(load));
            case AppModel.Effect.LoadReviewers load ->
                Thread.ofVirtual().name("gh-luna-reviewers").start(() -> loadReviewers(load));
            case AppModel.Effect.LoadReferences load ->
                Thread.ofVirtual().name("gh-luna-references").start(() -> loadReferences(load));
            case AppModel.Effect.ReadClipboard read ->
                Thread.ofVirtual().name("gh-luna-clipboard").start(() -> readClipboard(read));
            case AppModel.Effect.SearchReferences search ->
                Thread.ofVirtual().name("gh-luna-reference-pause").start(() -> pauseReferenceSearch(search));
            case AppModel.Effect.LoadReactions load ->
                Thread.ofVirtual().name("gh-luna-reactions").start(() -> loadReactions(load));
            case AppModel.Effect.ResolveReference resolve ->
                Thread.ofVirtual().name("gh-luna-reference").start(() -> resolveReference(resolve));
            case AppModel.Effect.ResolveMentions resolve ->
                Thread.ofVirtual().name("gh-luna-mentions").start(() -> resolveMentions(resolve));
            case AppModel.Effect.LoadDiff load -> {
                Thread.ofVirtual().name("gh-luna-diff").start(() -> loadDiff(load));
                AppModel.Effect.LoadReviewThreads threads =
                        new AppModel.Effect.LoadReviewThreads(load.threadsId(), load.repo(), load.number());
                Thread.ofVirtual().name("gh-luna-review-threads").start(() -> loadReviewThreads(threads));
                AppModel.Effect.LoadViewedFiles viewed =
                        new AppModel.Effect.LoadViewedFiles(load.viewedId(), load.repo(), load.number());
                Thread.ofVirtual().name("gh-luna-viewed-files").start(() -> loadViewedFiles(viewed));
            }
            case AppModel.Effect.LoadViewedFiles load ->
                Thread.ofVirtual().name("gh-luna-viewed-files").start(() -> loadViewedFiles(load));
            case AppModel.Effect.MarkFileViewed mark ->
                Thread.ofVirtual().name("gh-luna-mark-viewed").start(() -> markFileViewed(mark));
            case AppModel.Effect.ResolveThread resolve ->
                Thread.ofVirtual().name("gh-luna-resolve-thread").start(() -> resolveThread(resolve));
            case AppModel.Effect.ReplyToReview reply ->
                Thread.ofVirtual().name("gh-luna-review-reply").start(() -> replyToReview(reply));
            case AppModel.Effect.SubmitReview review ->
                Thread.ofVirtual().name("gh-luna-submit-review").start(() -> submitReview(review));
            case AppModel.Effect.LoadReviewThreads load ->
                Thread.ofVirtual().name("gh-luna-review-threads").start(() -> loadReviewThreads(load));
            case AppModel.Effect.EditReviewComment edit ->
                Thread.ofVirtual().name("gh-luna-review-comment-edit").start(() -> editReviewComment(edit));
            case AppModel.Effect.DeleteReviewComment delete ->
                Thread.ofVirtual().name("gh-luna-review-comment-delete").start(() -> deleteReviewComment(delete));
            case AppModel.Effect.CommentOnPullDiff comment ->
                Thread.ofVirtual().name("gh-luna-review-comment").start(() -> commentOnPullDiff(comment));
            case AppModel.Effect.LoadCommits load ->
                Thread.ofVirtual().name("gh-luna-commits").start(() -> loadCommits(load));
            case AppModel.Effect.LoadCommitDiff load ->
                Thread.ofVirtual().name("gh-luna-commit-diff").start(() -> loadCommitDiff(load));
            case AppModel.Effect.LoadCommitComments load ->
                Thread.ofVirtual().name("gh-luna-commit-comments").start(() -> loadCommitComments(load));
            case AppModel.Effect.LoadCommitChecks load ->
                Thread.ofVirtual().name("gh-luna-commit-checks").start(() -> loadCommitChecks(load));
            case AppModel.Effect.EditCommitComment edit ->
                Thread.ofVirtual().name("gh-luna-commit-comment-edit").start(() -> editCommitComment(edit));
            case AppModel.Effect.DeleteCommitComment delete ->
                Thread.ofVirtual().name("gh-luna-commit-comment-delete").start(() -> deleteCommitComment(delete));
            case AppModel.Effect.CommentOnCommit comment ->
                Thread.ofVirtual().name("gh-luna-commit-comment").start(() -> commentOnCommit(comment));
            case AppModel.Effect.LoadHistory load ->
                Thread.ofVirtual().name("gh-luna-history").start(() -> loadHistory(load));
            case AppModel.Effect.LoadStats load ->
                Thread.ofVirtual().name("gh-luna-stats").start(() -> loadStats(load));
            case AppModel.Effect.LoadGitSettings load ->
                Thread.ofVirtual().name("gh-luna-git-settings").start(() -> loadGitSettings(load));
            case AppModel.Effect.LoadCloneGraph load ->
                Thread.ofVirtual().name("gh-luna-clone-graph").start(() -> loadCloneGraph(load));
            case AppModel.Effect.LoadGitHubBranches load ->
                Thread.ofVirtual().name("gh-luna-github-branches").start(() -> loadGitHubBranches(load));
            case AppModel.Effect.LoadCompare load ->
                Thread.ofVirtual().name("gh-luna-compare").start(() -> loadCompare(load));
            case AppModel.Effect.LoadCompareCommits load ->
                Thread.ofVirtual().name("gh-luna-compare-commits").start(() -> loadCompareCommits(load));
            case AppModel.Effect.LoadCheckRollups load ->
                Thread.ofVirtual().name("gh-luna-check-rollups").start(() -> loadCheckRollups(load));
            case AppModel.Effect.LoadTags load ->
                Thread.ofVirtual().name("gh-luna-tags").start(() -> loadTags(load));
            case AppModel.Effect.CreateTag create ->
                Thread.ofVirtual().name("gh-luna-new-tag").start(() -> createTag(create));
            case AppModel.Effect.PushTag push ->
                Thread.ofVirtual().name("gh-luna-push-tag").start(() -> pushTag(push));
            case AppModel.Effect.ReadClone read ->
                Thread.ofVirtual().name("gh-luna-read-clone").start(() -> readClone(read));
            case AppModel.Effect.LoadStashDiff load ->
                Thread.ofVirtual().name("gh-luna-stash-diff").start(() -> loadStashDiff(load));
            case AppModel.Effect.ChangeClone change ->
                Thread.ofVirtual().name("gh-luna-change-clone").start(() -> changeClone(change));
            case AppModel.Effect.CheckGitHubTag check ->
                Thread.ofVirtual().name("gh-luna-check-tag").start(() -> checkGitHubTag(check));
            case AppModel.Effect.CreateGitHubTag create ->
                Thread.ofVirtual().name("gh-luna-github-tag").start(() -> createGitHubTag(create));
            case AppModel.Effect.FindTagReleases find ->
                Thread.ofVirtual().name("gh-luna-tag-releases").start(() -> findTagReleases(find));
            case AppModel.Effect.DeleteTags delete ->
                Thread.ofVirtual().name("gh-luna-delete-tags").start(() -> deleteTags(delete));
            case AppModel.Effect.LoadRuns load ->
                Thread.ofVirtual().name("gh-luna-runs").start(() -> loadRuns(load));
            case AppModel.Effect.LoadWorkflows load ->
                Thread.ofVirtual().name("gh-luna-workflows").start(() -> loadWorkflows(load));
            case AppModel.Effect.LoadSecurityAlerts load ->
                Thread.ofVirtual().name("gh-luna-security").start(() -> loadSecurityAlerts(load));
            case AppModel.Effect.LoadMoreSecurityAlerts load ->
                Thread.ofVirtual().name("gh-luna-security-more").start(() -> loadMoreSecurityAlerts(load));
            case AppModel.Effect.LoadAlertFixes load ->
                Thread.ofVirtual().name("gh-luna-alert-fixes").start(() -> loadAlertFixes(load));
            case AppModel.Effect.LoadSecurityAlert load ->
                Thread.ofVirtual().name("gh-luna-security-alert").start(() -> loadSecurityAlert(load));
            case AppModel.Effect.LoadFixingPull load ->
                Thread.ofVirtual().name("gh-luna-fixing-pull").start(() -> loadFixingPull(load));
            case AppModel.Effect.DismissAlerts dismiss ->
                Thread.ofVirtual().name("gh-luna-dismiss-alerts").start(() -> dismissAlerts(dismiss));
            case AppModel.Effect.ReopenAlert reopen ->
                Thread.ofVirtual().name("gh-luna-reopen-alert").start(() -> reopenAlert(reopen));
            case AppModel.Effect.DismissAlert dismiss ->
                Thread.ofVirtual().name("gh-luna-dismiss-alert").start(() -> dismissAlert(dismiss));
            case AppModel.Effect.LoadJobs load ->
                Thread.ofVirtual().name("gh-luna-jobs").start(() -> loadJobs(load));
            case AppModel.Effect.LoadArtifacts load ->
                Thread.ofVirtual().name("gh-luna-artifacts").start(() -> loadArtifacts(load));
            case AppModel.Effect.LoadRun load ->
                Thread.ofVirtual().name("gh-luna-run").start(() -> loadRun(load));
            case AppModel.Effect.LoadReleases load ->
                Thread.ofVirtual().name("gh-luna-releases").start(() -> loadReleases(load));
            case AppModel.Effect.LoadMoreReleases load ->
                Thread.ofVirtual().name("gh-luna-more-releases").start(() -> loadMoreReleases(load));
            case AppModel.Effect.LoadRelease load ->
                Thread.ofVirtual().name("gh-luna-release").start(() -> loadRelease(load));
            case AppModel.Effect.MouseCapture capture -> captureMouse(capture.captured());
            case AppModel.Effect.Copy copy ->
                Thread.ofVirtual().name("gh-luna-copy").start(() -> copy(copy));
            case AppModel.Effect.Diagnose diagnose ->
                Thread.ofVirtual().name("gh-luna-doctor").start(() -> {
                    Diagnosis diagnosis = doctor.diagnose();
                    post(() -> model.onDiagnosis(diagnose.requestId(), diagnosis));
                });
            case AppModel.Effect.LoadJobLog load ->
                Thread.ofVirtual().name("gh-luna-log").start(() -> loadJobLog(load));
            case AppModel.Effect.ReadJob read ->
                Thread.ofVirtual().name("gh-luna-job").start(() -> readJob(read));
            case AppModel.Effect.WaitJob wait ->
                Thread.ofVirtual().name("gh-luna-job-wait").start(() -> waitJob(wait));
            case AppModel.Effect.LoadDispatch load ->
                Thread.ofVirtual().name("gh-luna-dispatch-form").start(() -> loadDispatch(load));
            case AppModel.Effect.Dispatch dispatch ->
                Thread.ofVirtual().name("gh-luna-dispatch").start(() -> dispatch(dispatch));
            case AppModel.Effect.LoadRunApproval load ->
                Thread.ofVirtual().name("gh-luna-run-approval").start(() -> loadRunApproval(load));
            case AppModel.Effect.ApproveRuns approve ->
                Thread.ofVirtual().name("gh-luna-approve-runs").start(() -> approveRuns(approve));
            case AppModel.Effect.RerunJob rerun ->
                Thread.ofVirtual().name("gh-luna-rerun-job").start(() -> rerunJob(rerun));
            case AppModel.Effect.LoadTopics load ->
                Thread.ofVirtual().name("gh-luna-topics").start(() -> loadTopics(load));
            case AppModel.Effect.ChangeTopic change ->
                Thread.ofVirtual().name("gh-luna-topic").start(() -> changeTopic(change));
            case AppModel.Effect.LoadYearCommits load ->
                commitsRead = Optional.of(new CommitsRead(
                        load.requestId(),
                        Thread.ofVirtual().name("gh-luna-commits").start(() -> loadYearCommits(load))));
            case AppModel.Effect.LoadWatch load ->
                Thread.ofVirtual().name("gh-luna-watching").start(() -> loadWatch(load));
            case AppModel.Effect.Watch watch ->
                Thread.ofVirtual().name("gh-luna-watch").start(() -> watch(watch));
            case AppModel.Effect.FindUpstream find ->
                Thread.ofVirtual().name("gh-luna-upstream").start(() -> findUpstream(find));
            case AppModel.Effect.FindForks find ->
                Thread.ofVirtual().name("gh-luna-forks").start(() -> findForks(find));
            case AppModel.Effect.CreateFork fork ->
                Thread.ofVirtual().name("gh-luna-fork").start(() -> createFork(fork));
            case AppModel.Effect.CheckForks check ->
                Thread.ofVirtual().name("gh-luna-check-forks").start(() -> checkForks(check));
            case AppModel.Effect.ChangeRepos change ->
                Thread.ofVirtual().name("gh-luna-change-repos").start(() -> changeRepos(change));
            case AppModel.Effect.DeleteClone delete ->
                Thread.ofVirtual().name("gh-luna-delete-clone").start(() -> deleteClone(delete));
            case AppModel.Effect.OpenUrl open ->
                Thread.ofVirtual().name("gh-luna-browser").start(() -> openInBrowser(open.url()));
            case AppModel.Effect.LoadIssueTemplates load ->
                Thread.ofVirtual().name("gh-luna-templates").start(() -> loadIssueTemplates(load));
            case AppModel.Effect.CreateIssue create ->
                Thread.ofVirtual().name("gh-luna-new-issue").start(() -> createIssue(create));
            case AppModel.Effect.LoadInbox load ->
                Thread.ofVirtual().name("gh-luna-inbox").start(() -> loadInbox(load));
            case AppModel.Effect.LoadFeed load ->
                Thread.ofVirtual().name("gh-luna-feed").start(() -> loadFeed(load));
            case AppModel.Effect.WaitFeed wait ->
                Thread.ofVirtual().name("gh-luna-feed-wait").start(() -> waitFeed(wait));
            case AppModel.Effect.SaveFeedFilter save ->
                Thread.ofVirtual().name("gh-luna-feed-filter").start(() -> saveFeedFilter(save));
            case AppModel.Effect.RunInbox triage ->
                Thread.ofVirtual().name("gh-luna-inbox-change").start(() -> performInbox(triage));
            case AppModel.Effect.RunBulk bulk ->
                Thread.ofVirtual().name("gh-luna-bulk").start(() -> performBulk(bulk));
            case AppModel.Effect.Batch batch -> batch.effects().forEach(this::run);
            case AppModel.Effect.Nothing ignored -> {}
        }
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
            Thread.ofVirtual().name("gh-luna-owners").start(() -> {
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
     * The clones in scope that GitHub's list left out and that GitHub answers "not found" for. A clone the list holds is
     * never asked about, and any other answer (a network error, a rejected token) keeps a clone off the result.
     */
    private Set<RepoRef> findGone(List<CloneFinder.LocalClone> locals, RepoListing.Listed listed, RepoScope scope) {
        Set<RepoRef> listedRepos = Set.copyOf(listed.repos());
        List<RepoRef> unknown = locals.stream()
                .map(CloneFinder.LocalClone::repo)
                .filter(repo -> !listedRepos.contains(repo))
                .filter(repo -> RepoScope.includes(scope, repo, Optional.of(listed.login())))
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
            pool.execute(() -> showing(
                    report ->
                            work.pullRequests(load.repo(), load.closedPulls(), load.pullPages(), !load.fresh(), report),
                    items -> post(() -> model.onPulls(id, items))));
            pool.execute(() -> showing(
                    report -> work.issues(load.repo(), load.closedIssues(), load.issuePages(), !load.fresh(), report),
                    items -> post(() -> model.onIssues(id, items))));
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
        Items items;
        try {
            items = shown(work.find(search.terms(), search.from(), search.count()));
        } catch (SearchLimited limited) {
            items = new Items.Failed("GitHub's search limit is spent until " + LIMIT_RESET.format(limited.resetAt()));
        } catch (SignInRequired needed) {
            items = new Items.NeedsSignIn();
        } catch (IOException | RuntimeException failure) {
            items = new Items.Failed(messageOf(failure));
        }
        Items answer = items;
        post(() -> model.onSearchWork(search.requestId(), search.pullRequests(), search.from(), answer));
    }

    private void loadDashboard(AppModel.Effect.LoadDashboard load) {
        try {
            work.dashboard(load.refresh(), new WorkClient.DashboardReporter() {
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
            post(() -> model.onRepoInfo(load.requestId(), info));
            if (info instanceof RepoInfo.Details) {
                // After the facts, so a fork shows at once; the topics and the licence read side by side, and their
                // failure only leaves them unread
                pool.submit(() -> {
                    try {
                        List<String> topics = infos.topics(load.repo());
                        post(() -> model.onRepoTopics(load.requestId(), topics));
                    } catch (IOException | RuntimeException ignored) {
                        // The overview keeps saying the topics are unread
                    }
                });
                pool.submit(() -> {
                    try {
                        RepoInfoClient.LicenceAndWatch read = infos.licenceAndWatch(load.repo());
                        post(() -> model.onRepoLicenceAndWatch(load.requestId(), read));
                    } catch (IOException | RuntimeException ignored) {
                        post(() -> model.onRepoLicenceAndWatchFailed(load.requestId()));
                    }
                });
            }
        }
    }

    /** The clone's git status, files and README, after a fetch so ahead and behind count against GitHub now. */
    private void readClone(long requestId, Path path) {
        // Before any fetch or status: those run what the folder's own config names. A failed read is left to the
        // commands below, which refuse to run with the same reason
        try {
            List<String> untrusted = git.untrusted(path);
            if (!untrusted.isEmpty()) {
                String message = UntrustedFolderException.message(untrusted);
                post(() -> model.onUntrusted(requestId, message));
                post(() -> model.onLocalReadmeFailure(requestId, message));
                return;
            }
        } catch (IOException | RuntimeException unread) {
            // Reported by the fetch and the status, which fail for the same reason
        }
        // A failed fetch is shown, and the local state is still read
        try {
            git.fetch(path);
        } catch (IOException | RuntimeException failure) {
            String message = "Could not fetch from GitHub: " + messageOf(failure);
            post(() -> model.onRepoFailure(requestId, message));
        }
        Set<String> deleted = Set.of();
        try {
            GitStatus status =
                    git.status(path).withRemotes(finder.remotes().read(path)).withBlocked(blockedRemotes(path));
            deleted = Set.copyOf(status.deleted());
            post(() -> model.onGitStatus(requestId, status));
        } catch (IOException | RuntimeException failure) {
            String message = "Could not read the clone: " + messageOf(failure);
            post(() -> model.onRepoFailure(requestId, message));
        }
        List<String> files;
        try {
            files = git.files(path);
            List<String> listed = files;
            post(() -> model.onFiles(requestId, listed));
        } catch (IOException | RuntimeException failure) {
            String message = "Could not list the files: " + messageOf(failure);
            post(() -> model.onRepoFailure(requestId, message));
            post(() -> model.onLocalReadmeFailure(requestId, message));
            return;
        }
        Set<String> gone = deleted;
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
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(folder.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            return Optional.empty();
        }
        boolean named = finder.remotes().read(folder).stream()
                .anyMatch(remote ->
                        GitHubRemotes.fromUrl(remote.url()).filter(repo::equals).isPresent());
        return named ? Optional.of(folder) : Optional.empty();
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
     * Clones into the scanned folder. A folder already there that is a clone of the repository is used as it is; any
     * other folder in the way is left alone and named.
     */
    private OperationResult cloneInto(AppModel.Effect.Run operation, List<String> knownUrls) throws IOException {
        Path destination = operation.root().resolve(operation.repo().name());
        if (Files.exists(destination, LinkOption.NOFOLLOW_LINKS)) {
            Optional<Path> found = existingClone(destination, operation.repo());
            if (found.isEmpty()) {
                throw new IOException(destination + " already exists and is not a clone of "
                        + operation.repo().fullName() + ": move it away, then press c again");
            }
            return new OperationResult(
                    operation.requestId(),
                    RepoOperation.CLONE,
                    true,
                    "Already cloned in " + destination + ": using it",
                    found);
        }
        String url = CloneUrls.forRepo(operation.repo(), ghProtocol(), knownUrls);
        try {
            git.clone(url, destination);
        } catch (IOException failure) {
            throw new IOException(CloneUrls.withHint(messageOf(failure)), failure);
        }
        return new OperationResult(
                operation.requestId(),
                RepoOperation.CLONE,
                true,
                "Cloned " + url + " into " + destination,
                Optional.of(destination));
    }

    private void perform(AppModel.Effect.Run operation, List<String> knownUrls) {
        OperationResult result;
        try {
            result = switch (operation.operation()) {
                case CLONE -> cloneInto(operation, knownUrls);
                case UPDATE -> {
                    String last = git.pull(operation.path().orElseThrow());
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.UPDATE, true, last, Optional.empty());
                }
                case SWITCH_AND_UPDATE -> {
                    Path clone = operation.path().orElseThrow();
                    git.switchTo(clone, operation.defaultBranch());
                    String last = git.pull(clone);
                    yield new OperationResult(
                            operation.requestId(),
                            RepoOperation.SWITCH_AND_UPDATE,
                            true,
                            "On " + operation.defaultBranch() + ". " + last,
                            Optional.empty());
                }
                case RESET -> {
                    String last = git.reset(operation.path().orElseThrow());
                    yield new OperationResult(operation.requestId(), RepoOperation.RESET, true, last, Optional.empty());
                }
                case SWITCH_BRANCH -> {
                    Path clone = operation.path().orElseThrow();
                    String branch = operation.branch().orElseThrow();
                    git.switchTo(clone, branch);
                    // A local branch without an upstream has nothing to pull from: the switch alone is the change
                    String message = git.hasUpstream(clone)
                            ? "On " + branch + ". " + git.pull(clone)
                            : "On " + branch + ". It has no upstream to update from.";
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.SWITCH_BRANCH, true, message, Optional.empty());
                }
                case CREATE_BRANCH -> {
                    String message = git.createBranch(
                            operation.path().orElseThrow(), operation.branch().orElseThrow());
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.CREATE_BRANCH, true, message, Optional.empty());
                }
                case PULL -> {
                    String last = git.pull(operation.path().orElseThrow());
                    yield new OperationResult(operation.requestId(), RepoOperation.PULL, true, last, Optional.empty());
                }
                case UPDATE_DEFAULT -> {
                    String message = git.updateBranch(operation.path().orElseThrow(), operation.defaultBranch());
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.UPDATE_DEFAULT, true, message, Optional.empty());
                }
                case DELETE_BRANCH -> {
                    String message = git.deleteBranches(operation.path().orElseThrow(), operation.deletions());
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.DELETE_BRANCH, true, message, Optional.empty());
                }
                case PUSH -> {
                    Path clone = operation.path().orElseThrow();
                    String message = operation.remote().isPresent()
                            ? git.push(clone, operation.remote().get(), true)
                            : git.push(clone, pushRemote(clone, operation.repo()));
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.PUSH, true, message, Optional.empty());
                }
                case SYNC_FORK -> {
                    String message = infos.syncFork(operation.repo(), operation.defaultBranch());
                    yield new OperationResult(
                            operation.requestId(), RepoOperation.SYNC_FORK, true, message, Optional.empty());
                }
                case TRUST -> {
                    Path clone = operation.path().orElseThrow();
                    git.trust(clone);
                    yield new OperationResult(
                            operation.requestId(),
                            RepoOperation.TRUST,
                            true,
                            "Trusted " + clone + ": git runs there until its own config or hooks change",
                            Optional.empty());
                }
                case STAR, UNSTAR -> {
                    boolean starring = operation.operation() == RepoOperation.STAR;
                    infos.star(operation.repo(), starring);
                    String message = (starring ? "Starred " : "Unstarred ")
                            + operation.repo().fullName();
                    yield new OperationResult(
                            operation.requestId(), operation.operation(), true, message, Optional.empty());
                }
            };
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

    /**
     * Each part on its own thread, reported as soon as it arrives: a slow part never holds back the others. The checks
     * need the head commit, so they follow the head when both are asked for.
     */
    private void loadPull(AppModel.Effect.LoadPull load) {
        if (!load.delay().isZero()) {
            Thread.ofVirtual().name("gh-luna-pull").start(() -> {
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
                    () -> {
                        var reviews = pulls.reviews(load.repo(), number);
                        return () -> run(model.onPullReviews(id, number, reviews));
                    },
                    message -> () -> run(model.onPullFailure(id, number, PullScreen.Part.REVIEWS, message)));
        }
        if (parts.contains(PullScreen.Part.COMMENTS)) {
            part(
                    () -> {
                        var comments = pulls.comments(load.repo(), number);
                        return () -> run(model.onPullComments(id, number, comments));
                    },
                    message -> () -> run(model.onPullFailure(id, number, PullScreen.Part.COMMENTS, message)));
        }
        if (parts.contains(PullScreen.Part.EVENTS)) {
            part(
                    () -> {
                        var events = pulls.timeline(load.repo(), number);
                        return () -> model.onPullEvents(id, number, events);
                    },
                    message -> () -> model.onPullFailure(id, number, PullScreen.Part.EVENTS, message));
        }
        if (parts.contains(PullScreen.Part.LINKED)) {
            part(
                    () -> {
                        var linked = pulls.pullLinks(load.repo(), number);
                        return () -> model.onPullLinked(id, number, linked);
                    },
                    message -> () -> model.onPullFailure(id, number, PullScreen.Part.LINKED, message));
        }
        if (parts.contains(PullScreen.Part.HEAD)) {
            Thread.ofVirtual().name("gh-luna-pull").start(() -> {
                PullRequest head;
                try {
                    head = pullWithSettings(load.repo(), number);
                } catch (IOException | RuntimeException failure) {
                    String message = messageOf(failure);
                    post(() -> {
                        model.onPullFailure(id, number, message);
                        if (parts.contains(PullScreen.Part.CHECKS)) {
                            model.onPullFailure(id, number, PullScreen.Part.CHECKS, message);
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
            Thread.ofVirtual()
                    .name("gh-luna-pull")
                    .start(() -> loadChecks(load, load.headSha().orElse(""), load.base()));
        }
    }

    /** The issue, its comments and its timeline, each on its own thread and reported as soon as it arrives. */
    private void loadIssue(AppModel.Effect.LoadIssue load) {
        long id = load.requestId();
        int number = load.number();
        if (load.parts().contains(IssueScreen.Part.HEAD)) {
            part(
                    () -> {
                        Issue issue = issueHead(load.repo(), number);
                        return () -> run(model.onIssueHead(id, issue));
                    },
                    message -> () -> run(model.onIssueFailure(id, number, IssueScreen.Part.HEAD, message)));
        }
        if (load.parts().contains(IssueScreen.Part.LINKED)) {
            part(
                    () -> {
                        var linked = pulls.issueLinks(load.repo(), number);
                        return () -> model.onIssueLinked(id, number, linked);
                    },
                    message -> () -> model.onIssueFailure(id, number, IssueScreen.Part.LINKED, message));
        }
        if (load.parts().contains(IssueScreen.Part.EVENTS)) {
            part(
                    () -> {
                        var events = pulls.timeline(load.repo(), number);
                        return () -> model.onIssueEvents(id, number, events);
                    },
                    message -> () -> model.onIssueFailure(id, number, IssueScreen.Part.EVENTS, message));
        }
        if (load.parts().contains(IssueScreen.Part.COMMENTS)) {
            part(
                    () -> {
                        var comments = pulls.issueComments(load.repo(), number);
                        return () -> run(model.onIssueComments(id, number, comments));
                    },
                    message -> () -> run(model.onIssueFailure(id, number, IssueScreen.Part.COMMENTS, message)));
        }
    }

    /** The one place an issue changes on GitHub: only a change the user confirmed on the screen reaches it. */
    private void performIssue(AppModel.Effect.RunIssue run) {
        PullActionResult done = act(run.requestId(), run.operation(), run.number(), () -> switch (run.operation()) {
            case CLOSE, CLOSE_NOT_PLANNED -> {
                pulls.closeIssue(run.repo(), run.number(), closeReason(run.operation()));
                yield closedMessage(run.operation(), run.number());
            }
            case REOPEN -> {
                pulls.reopenIssue(run.repo(), run.number());
                yield "Reopened #" + run.number();
            }
            case PIN, UNPIN -> {
                pulls.pin(run.repo(), run.number(), run.operation() == PullOperation.PIN);
                yield pinnedMessage(run.operation(), run.number());
            }
            case RELATE -> {
                if (!(run.change().orElse(null) instanceof PullChange.Relate relate)) {
                    throw new IllegalStateException("No relationship chosen on #" + run.number());
                }
                Linked other = relate.other();
                pulls.relate(run.repo(), run.number(), other.relation(), other.repo(), other.number(), relate.add());
                yield RelationText.done(run.number(), relate);
            }
            case APPROVE, WITHDRAW_REVIEW, MERGE, ADMIN_MERGE ->
                throw new IllegalStateException(run.operation().label() + " is for pull requests");
            default -> shared(run.operation(), run.repo(), run.number(), run.change(), true);
        });
        post(() -> run(model.onIssueActionDone(done)));
    }

    private void loadIssueTemplates(AppModel.Effect.LoadIssueTemplates load) {
        try {
            IssueTemplates templates = pulls.issueTemplates(load.repo());
            post(() -> model.onIssueTemplates(load.requestId(), templates));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onIssueTemplatesFailure(load.requestId(), message));
        }
    }

    private void createIssue(AppModel.Effect.CreateIssue create) {
        try {
            IssueDraft.Created created = pulls.createIssue(create.repo(), create.draft());
            Optional<String> unlinked = Optional.empty();
            if (create.parent().isPresent()) {
                try {
                    pulls.addSubIssue(create.repo(), create.parent().get(), created.id());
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
        try {
            List<GitBranch> branches = git.branches(load.checkout());
            post(() -> run(model.onBranches(load.requestId(), branches)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onBranchesFailure(load.requestId(), message));
        }
    }

    private void loadBranchPulls(AppModel.Effect.LoadBranchPulls load) {
        try {
            List<BranchPull> found = pulls.branchPulls(load.repos(), load.branches(), load.owners());
            post(() -> model.onBranchPulls(load.requestId(), load.branches(), found));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onBranchPullsFailure(load.requestId(), message));
        }
    }

    private void countLostCommits(AppModel.Effect.CountLostCommits count) {
        try {
            List<Integer> lost = git.lostByEach(count.checkout(), count.choices());
            post(() -> model.onLostCommits(count.requestId(), lost));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onLostCommitsFailure(count.requestId(), message));
        }
    }

    private void commit(AppModel.Effect.CommitChanges commit) {
        try {
            String id = git.commit(commit.checkout(), commit.message(), commit.paths());
            String files = commit.paths().isEmpty()
                    ? "every change"
                    : commit.paths().size() == 1
                            ? commit.paths().getFirst()
                            : commit.paths().size() + " files";
            String text = "Committed " + files + (id.isEmpty() ? "" : " as " + id) + ".";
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
        try {
            return git.remotes(clone).stream()
                    .filter(GitRemote::blocked)
                    .map(GitRemote::name)
                    .collect(Collectors.toSet());
        } catch (IOException | RuntimeException unreadable) {
            return Set.of();
        }
    }

    /** The remote whose address names the repository on screen, else origin: a new branch is pushed there. */
    private String pushRemote(Path clone, RepoRef repo) {
        return finder.remotes().read(clone).stream()
                .filter(remote ->
                        GitHubRemotes.fromUrl(remote.url()).filter(repo::equals).isPresent())
                .map(GitHubRemotes.Remote::name)
                .findFirst()
                .orElse("origin");
    }

    private void loadLocalDiff(AppModel.Effect.LoadLocalDiff load) {
        try {
            List<FileDiff> files = git.diff(load.checkout());
            post(() -> model.onLocalDiff(load.requestId(), files));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onLocalDiffFailure(load.requestId(), message));
        }
    }

    /** At most {@link #SEARCH_LIMIT} lines: enough to choose from, and git stops there on a text found everywhere. */
    private void searchFiles(AppModel.Effect.SearchFiles search) {
        try {
            GrepMatch.Found found = git.grep(search.checkout(), search.text(), SEARCH_LIMIT);
            post(() -> model.onSearch(search.requestId(), found));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onSearchFailure(search.requestId(), message));
        }
    }

    static final int SEARCH_LIMIT = 1000;

    private void readFile(AppModel.Effect.ReadFile read) {
        try {
            String text = CloneFiles.read(read.checkout(), read.path());
            post(() -> model.onFile(read.requestId(), text));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onFileFailure(read.requestId(), message));
        }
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
        try {
            Blame blame = load.commit().isPresent()
                    ? contents.blame(load.repo(), load.path(), load.commit().get())
                    : git.blame(load.checkout().orElseThrow(), load.path());
            post(() -> model.onBlame(load.requestId(), blame));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onBlameFailure(load.requestId(), message));
        }
    }

    private void loadLocalCommitDiff(AppModel.Effect.LoadLocalCommitDiff load) {
        try {
            List<FileDiff> files = git.show(load.checkout(), load.sha());
            post(() -> model.onDiff(load.requestId(), files));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onDiffFailure(load.requestId(), message));
        }
    }

    private void readRemoteFile(AppModel.Effect.ReadRemoteFile read) {
        try {
            String text = contents.file(read.repo(), read.path(), read.commit());
            post(() -> model.onFile(read.requestId(), text));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onFileFailure(read.requestId(), message));
        }
    }

    private void loadStacks(AppModel.Effect.LoadStacks load) {
        try {
            StackClient.Listed listed = stacks.stacks(load.repo());
            post(() -> model.onStacks(load.requestId(), listed));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onStacksFailure(load.requestId(), message));
        }
    }

    private void loadStack(AppModel.Effect.LoadStack load) {
        try {
            Stack stack = stacks.stack(load.repo(), load.stack());
            post(() -> run(model.onStack(load.requestId(), stack)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onStackFailure(load.requestId(), message));
        }
    }

    private void mergeStack(AppModel.Effect.MergeStack merge) {
        try {
            AsyncMerge answer = pulls.mergeAsync(merge.repo(), merge.number(), merge.headSha(), merge.method());
            post(() -> run(model.onStackMerge(merge.requestId(), answer)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onStackMergeFailure(merge.requestId(), message));
        }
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
            post(() -> model.onStackMergeFailure(poll.requestId(), message));
        }
    }

    private void loadLabels(AppModel.Effect.LoadLabels load) {
        try {
            PullClient.RepoLabels labels = pulls.labels(load.repo());
            post(() -> model.onLabels(load.requestId(), labels.names(), labels.colors()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onLabelsFailure(load.requestId(), message));
        }
    }

    private void countLabelUses(AppModel.Effect.CountLabelUses count) {
        try {
            PullClient.LabelUses uses = pulls.labelUses(count.repo(), count.name());
            post(() -> model.onLabelUses(count.requestId(), uses));
        } catch (IOException | RuntimeException failure) {
            post(() -> model.onLabelUsesFailure(count.requestId()));
        }
    }

    private void createLabel(AppModel.Effect.CreateLabel create) {
        try {
            PullClient.RepoLabels created = pulls.createLabel(create.repo(), create.name());
            post(() -> model.onLabelCreated(create.requestId(), created.names(), created.colors()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onLabelRefused(create.requestId(), message));
        }
    }

    private void deleteLabel(AppModel.Effect.DeleteLabel delete) {
        try {
            pulls.deleteLabel(delete.repo(), delete.name());
            post(() -> run(model.onLabelDeleted(delete.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onLabelRefused(delete.requestId(), message));
        }
    }

    private void loadAssignees(AppModel.Effect.LoadAssignees load) {
        try {
            List<String> logins = pulls.assignable(load.repo());
            post(() -> model.onAssignees(load.requestId(), logins));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onAssigneesFailure(load.requestId(), message));
        }
    }

    private void loadReferences(AppModel.Effect.LoadReferences load) {
        try {
            List<WorkItem> items = work.references(load.repo());
            post(() -> run(model.onReferences(load.requestId(), items)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReferencesFailure(load.requestId(), message));
        }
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
                Thread.ofVirtual().name("gh-luna-reference-search").start(() -> searchReferences(search));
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
        try {
            WorkItem.Kind kind = pulls.kind(resolve.repo(), resolve.number());
            post(() -> run(model.onReference(resolve.requestId(), kind)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReferenceFailure(resolve.requestId(), message));
        }
    }

    private void resolveMentions(AppModel.Effect.ResolveMentions resolve) {
        try {
            var mentioned = pulls.mentioned(resolve.references());
            post(() -> model.onMentions(resolve.requestId(), mentioned));
        } catch (IOException | RuntimeException failure) {
            post(() -> model.onMentionsFailure(resolve.requestId(), failure.getMessage()));
        }
    }

    private void loadReactions(AppModel.Effect.LoadReactions load) {
        try {
            Reactions reactions = pulls.reactions(load.repo(), load.number(), load.commentNodeId());
            post(() -> model.onReactions(load.requestId(), reactions));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReactionsFailure(load.requestId(), message));
        }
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
            MergeConflicts.Report report = MergeConflicts.find(
                    git,
                    (path, sha) -> pulls.fileAt(load.repo(), path, sha),
                    base.mergeBase(),
                    pull.headSha(),
                    base.tip(),
                    files,
                    base.files());
            post(() -> model.onConflicts(load.requestId(), report, base.complete()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onConflictsFailure(load.requestId(), message));
        }
    }

    private void loadCommits(AppModel.Effect.LoadCommits load) {
        try {
            List<Commit> commits = pulls.commits(load.repo(), load.number());
            post(() -> run(model.onCommits(load.requestId(), commits)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitsFailure(load.requestId(), message));
        }
    }

    private void loadCommitDiff(AppModel.Effect.LoadCommitDiff load) {
        try {
            PullClient.CommitRead read = pulls.commit(load.repo(), load.sha());
            post(() -> model.onCommitDiff(load.requestId(), read));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onDiffFailure(load.requestId(), message));
        }
    }

    private void loadCommitChecks(AppModel.Effect.LoadCommitChecks load) {
        try {
            CommitChecks checks = pulls.commitChecks(load.repo(), load.sha());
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
            List<CommitComment> comments = pulls.commitComments(load.repo(), load.sha());
            post(() -> model.onCommitComments(load.requestId(), comments));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitCommentsFailure(load.requestId(), message));
        }
    }

    private void editCommitComment(AppModel.Effect.EditCommitComment edit) {
        try {
            pulls.editCommitComment(edit.repo(), edit.commentId(), edit.text());
            post(() -> run(model.onCommitCommented(edit.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitCommentRefused(edit.requestId(), message));
        }
    }

    private void deleteCommitComment(AppModel.Effect.DeleteCommitComment delete) {
        try {
            pulls.deleteCommitComment(delete.repo(), delete.commentId());
            post(() -> run(model.onCommitCommentDeleted(delete.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitCommentDeleteRefused(delete.requestId(), message));
        }
    }

    private void loadReviewThreads(AppModel.Effect.LoadReviewThreads load) {
        try {
            List<ReviewThread> threads = pulls.reviewThreads(load.repo(), load.number());
            post(() -> model.onReviewThreads(load.requestId(), threads));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewThreadsFailure(load.requestId(), message));
        }
    }

    private void loadViewedFiles(AppModel.Effect.LoadViewedFiles load) {
        try {
            ViewedFiles files = pulls.viewedFiles(load.repo(), load.number());
            post(() -> model.onViewedFiles(load.requestId(), files));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onViewedFilesFailure(load.requestId(), message));
        }
    }

    private void markFileViewed(AppModel.Effect.MarkFileViewed mark) {
        try {
            pulls.markFileViewed(mark.pullId(), mark.path(), mark.viewed());
            post(() -> model.onFileViewed(mark.requestId()));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onFileViewedRefused(mark.requestId(), message));
        }
    }

    private void resolveThread(AppModel.Effect.ResolveThread resolve) {
        try {
            pulls.resolveReviewThread(resolve.threadId(), resolve.resolve());
            post(() -> run(model.onThreadResolved(resolve.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onThreadResolveRefused(resolve.requestId(), message));
        }
    }

    private void replyToReview(AppModel.Effect.ReplyToReview reply) {
        try {
            pulls.replyToReviewComment(reply.repo(), reply.number(), reply.commentId(), reply.text());
            post(() -> run(model.onReviewCommented(reply.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewCommentRefused(reply.requestId(), message));
        }
    }

    private void submitReview(AppModel.Effect.SubmitReview review) {
        try {
            pulls.submitReview(
                    review.repo(),
                    review.number(),
                    review.commitId(),
                    review.event(),
                    review.text(),
                    review.comments());
            post(() -> run(model.onReviewSubmitted(review.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewRefused(review.requestId(), message));
        }
    }

    private void editReviewComment(AppModel.Effect.EditReviewComment edit) {
        try {
            pulls.editReviewComment(edit.repo(), edit.commentId(), edit.text());
            post(() -> run(model.onReviewCommented(edit.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewCommentRefused(edit.requestId(), message));
        }
    }

    private void deleteReviewComment(AppModel.Effect.DeleteReviewComment delete) {
        try {
            pulls.deleteReviewComment(delete.repo(), delete.commentId());
            post(() -> run(model.onReviewCommentDeleted(delete.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewCommentDeleteRefused(delete.requestId(), message));
        }
    }

    private void commentOnPullDiff(AppModel.Effect.CommentOnPullDiff comment) {
        try {
            pulls.reviewComment(comment.repo(), comment.number(), comment.commitId(), comment.at(), comment.text());
            post(() -> run(model.onReviewCommented(comment.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReviewCommentRefused(comment.requestId(), message));
        }
    }

    private void commentOnCommit(AppModel.Effect.CommentOnCommit comment) {
        try {
            pulls.commentOnCommit(comment.repo(), comment.sha(), comment.text(), comment.place());
            post(() -> run(model.onCommitCommented(comment.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCommitCommentRefused(comment.requestId(), message));
        }
    }

    private void loadHistory(AppModel.Effect.LoadHistory load) {
        try {
            PullClient.CommitPage page = pulls.branchCommits(load.repo(), load.branch(), load.page());
            post(() -> run(model.onHistory(load.requestId(), page)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onHistoryFailure(load.requestId(), message));
        }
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
        try {
            List<GitSetting> settings = git.settings(load.checkout());
            post(() -> model.onGitSettings(load.requestId(), settings));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onGitSettingsFailure(load.requestId(), message));
        }
    }

    private void loadCloneGraph(AppModel.Effect.LoadCloneGraph load) {
        try {
            GitLog page = git.log(load.checkout(), load.only(), load.skip());
            post(() -> model.onCloneGraph(load.requestId(), page));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCloneGraphFailure(load.requestId(), message));
        }
    }

    private void loadCompare(AppModel.Effect.LoadCompare load) {
        try {
            Comparison comparison = pulls.compare(load.repo(), load.base(), load.head());
            post(() -> run(model.onComparison(load.requestId(), comparison)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onComparisonFailure(load.requestId(), message));
        }
    }

    private void loadCheckRollups(AppModel.Effect.LoadCheckRollups load) {
        try {
            Map<String, CheckRollup> rollups = pulls.checkRollups(load.repo(), load.shas());
            post(() -> model.onCheckRollups(load.requestId(), rollups));
        } catch (IOException | RuntimeException failure) {
            // A token without access to the checks, or a refused query, leaves the column empty: the list still works
        }
    }

    private void loadCompareCommits(AppModel.Effect.LoadCompareCommits load) {
        try {
            List<Commit> page = pulls.compareCommits(load.repo(), load.baseSha(), load.headSha(), load.page());
            post(() -> run(model.onCompareCommits(load.requestId(), page)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onCompareCommitsFailure(load.requestId(), message));
        }
    }

    private void loadGitHubBranches(AppModel.Effect.LoadGitHubBranches load) {
        try {
            PullClient.BranchPage page = pulls.branches(load.repo(), load.defaultBranch());
            post(() -> model.onGitHubBranches(load.requestId(), page));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onGitHubBranchesFailure(load.requestId(), message));
        }
    }

    private void loadTags(AppModel.Effect.LoadTags load) {
        try {
            if (load.checkout().isPresent()) {
                Path clone = load.checkout().get();
                Tag.Local local = git.tags(clone, pushRemote(clone, load.repo()));
                post(() -> model.onLocalTags(load.requestId(), local));
            } else {
                Tag.Page page = pulls.tags(load.repo());
                post(() -> model.onGitHubTags(load.requestId(), page));
            }
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagsFailure(load.requestId(), message));
        }
    }

    private void createTag(AppModel.Effect.CreateTag create) {
        try {
            String text = git.createTag(create.checkout(), create.name(), create.commit(), create.message());
            post(() -> run(model.onTagCreated(create.requestId(), text)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagRefused(create.requestId(), message));
        }
    }

    private void checkGitHubTag(AppModel.Effect.CheckGitHubTag check) {
        try {
            if (pulls.tagExists(check.repo(), check.name())) {
                post(() -> model.onGitHubTagTaken(check.requestId()));
                return;
            }
            Commit commit =
                    check.target().isPresent() ? check.target().get() : pulls.headCommit(check.repo(), check.branch());
            post(() -> model.onGitHubTagFree(check.requestId(), commit));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagRefused(check.requestId(), message));
        }
    }

    private void createGitHubTag(AppModel.Effect.CreateGitHubTag create) {
        try {
            pulls.createTag(create.repo(), create.name(), create.sha(), create.message());
            String text = "Created the tag " + create.name() + " on "
                    + create.sha().substring(0, Math.min(7, create.sha().length())) + " in "
                    + create.repo().fullName() + ". Draft a release from it: https://github.com/"
                    + create.repo().fullName() + "/releases/new?tag="
                    + URLEncoder.encode(create.name(), StandardCharsets.UTF_8);
            post(() -> run(model.onTagCreated(create.requestId(), text)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagRefused(create.requestId(), "GitHub refused the tag: " + message));
        }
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
        try {
            List<FileDiff> files = git.stashDiff(load.checkout(), load.stash());
            post(() -> model.onStashDiff(load.requestId(), files));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onStashDiffFailure(load.requestId(), message));
        }
    }

    private void changeClone(AppModel.Effect.ChangeClone change) {
        boolean ok;
        String message;
        try {
            message = git.change(
                    change.checkout(),
                    change.change(),
                    (done, total) -> post(() -> model.onCloneProgress(change.requestId(), done, total)));
            ok = true;
        } catch (IOException | RuntimeException failure) {
            message = "Not done: " + messageOf(failure);
            ok = false;
        }
        boolean done = ok;
        String text = message;
        post(() -> run(model.onCloneChanged(change.requestId(), done, text)));
    }

    private void pushTag(AppModel.Effect.PushTag push) {
        try {
            String text = git.pushTag(push.checkout(), push.remote(), push.name());
            post(() -> run(model.onTagPushed(push.requestId(), push.name(), text)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagPushRefused(push.requestId(), message));
        }
    }

    private void findTagReleases(AppModel.Effect.FindTagReleases find) {
        try {
            List<String> released = releases.releasedTags(find.repo(), find.names());
            post(() -> model.onTagReleases(find.requestId(), released));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTagReleasesUnknown(find.requestId(), message));
        }
    }

    private void deleteTags(AppModel.Effect.DeleteTags delete) {
        try {
            String text = git.deleteTags(delete.checkout(), delete.deletions());
            post(() -> run(model.onTagsDeleted(delete.requestId(), text)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> run(model.onTagDeletionRefused(delete.requestId(), message)));
        }
    }

    private void loadRuns(AppModel.Effect.LoadRuns load) {
        try {
            if (!load.delay().isZero()) {
                Thread.sleep(load.delay());
            }
            List<WorkflowRun> runs = actions.runs(load.repo(), load.workflowId());
            post(() -> model.onRuns(load.requestId(), runs));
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

    private void loadRelease(AppModel.Effect.LoadRelease load) {
        try {
            Release found = releases.release(load.repo(), load.id());
            post(() -> model.onRelease(load.requestId(), found));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onReleaseFailure(load.requestId(), message));
        }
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
        Map<String, String> titles;
        try {
            titles = feed.titles(events);
        } catch (IOException | RuntimeException failure) {
            // The rows then name the branch of a pull request instead: no reason to call the feed unread
            titles = Map.of();
        }
        Map<String, String> found = titles;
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

    /** Turns the terminal's mouse reporting on or off. While it is off, the terminal selects text as it does anywhere. */
    private void captureMouse(boolean captured) {
        try {
            Backend backend = runner().tuiRunner().terminal().backend();
            if (captured) {
                backend.enableMouseCapture();
            } else {
                backend.disableMouseCapture();
            }
            backend.flush();
        } catch (IOException unwritable) {
            // The terminal takes no output: the next frame fails the same way, so there is nothing to report here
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
                model.onCopied(AppState.OpenRepo.Note.info("Sent " + copy.what() + " to the terminal's clipboard"));
            } catch (IOException | RuntimeException failure) {
                model.onCopied(
                        new AppState.OpenRepo.Note(false, "Could not copy " + copy.what() + ": " + messageOf(failure)));
            }
        });
    }

    private void loadSecurityAlerts(AppModel.Effect.LoadSecurityAlerts load) {
        try {
            SecurityClient.Listed listed = security.alerts(load.repo(), load.kind(), load.closed());
            post(() -> run(model.onSecurityAlerts(load.requestId(), listed)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onSecurityAlertsFailure(load.requestId(), message));
        }
    }

    private void loadMoreSecurityAlerts(AppModel.Effect.LoadMoreSecurityAlerts load) {
        try {
            SecurityClient.Listed listed = security.more(load.kind(), load.next());
            post(() -> run(model.onMoreSecurityAlerts(load.requestId(), listed)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onMoreSecurityAlertsFailure(load.requestId(), message));
        }
    }

    private void loadAlertFixes(AppModel.Effect.LoadAlertFixes load) {
        try {
            Map<Integer, Boolean> found = security.fixes(load.repo(), load.numbers());
            post(() -> model.onAlertFixes(load.requestId(), found));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onAlertFixesFailure(load.requestId(), message));
        }
    }

    private void loadSecurityAlert(AppModel.Effect.LoadSecurityAlert load) {
        try {
            SecurityAlert alert = security.alert(load.repo(), load.kind(), load.id());
            post(() -> run(model.onSecurityAlert(load.requestId(), alert)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onSecurityAlertFailure(load.requestId(), message));
        }
    }

    private void dismissAlerts(AppModel.Effect.DismissAlerts dismiss) {
        try {
            security.dismissAll(
                    dismiss.repo(),
                    dismiss.alerts(),
                    dismiss.reason(),
                    dismiss.comment(),
                    (alert, result) -> post(() -> model.onAlertDismissStep(dismiss.requestId(), alert, result)));
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        }
        post(() -> run(model.onAlertsDismissed(dismiss.requestId())));
    }

    private void reopenAlert(AppModel.Effect.ReopenAlert reopen) {
        try {
            NumberedAlert reopened = security.reopen(reopen.repo(), reopen.alert());
            post(() -> run(model.onAlertReopened(reopen.requestId(), reopened)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onAlertReopenFailure(reopen.requestId(), message));
        }
    }

    private void dismissAlert(AppModel.Effect.DismissAlert dismiss) {
        try {
            NumberedAlert dismissed =
                    security.dismiss(dismiss.repo(), dismiss.alert(), dismiss.reason(), dismiss.comment());
            post(() -> run(model.onAlertDismissed(dismiss.requestId(), dismissed)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onAlertDismissFailure(dismiss.requestId(), message));
        }
    }

    private void loadFixingPull(AppModel.Effect.LoadFixingPull load) {
        try {
            FixingPull fix = security.fixingPull(load.repo(), load.alert());
            post(() -> model.onFixingPull(load.requestId(), fix));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onFixingPullFailure(load.requestId(), message));
        }
    }

    private void loadWorkflows(AppModel.Effect.LoadWorkflows load) {
        try {
            List<Workflow> workflows = actions.workflows(load.repo());
            post(() -> model.onWorkflows(load.requestId(), workflows));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onWorkflowsFailure(load.requestId(), message));
        }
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
            WorkflowRun run = actions.run(load.repo(), load.runId());
            post(() -> model.onRun(load.requestId(), run));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onJobsFailure(load.requestId(), message));
        }
    }

    private void loadDispatch(AppModel.Effect.LoadDispatch load) {
        try {
            Optional<WorkflowDispatch> form = actions.dispatchForm(load.repo(), load.workflowId());
            post(() -> model.onDispatchForm(load.requestId(), form));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onDispatchFormFailure(load.requestId(), message));
        }
    }

    private void dispatch(AppModel.Effect.Dispatch dispatch) {
        try {
            actions.dispatch(dispatch.repo(), dispatch.workflowId(), dispatch.ref(), dispatch.inputs());
            post(() -> run(model.onDispatched(dispatch.requestId())));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onDispatchRefused(dispatch.requestId(), message));
        }
    }

    private void loadRunApproval(AppModel.Effect.LoadRunApproval load) {
        try {
            RunApproval approval = actions.approval(load.repo(), load.run());
            post(() -> model.onRunApproval(load.requestId(), approval));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onRunApprovalFailure(load.requestId(), message));
        }
    }

    private void approveRuns(AppModel.Effect.ApproveRuns approve) {
        try {
            String message = approveRuns(approve.repo(), approve.approval());
            post(() -> run(model.onRunsApproved(approve.requestId(), message)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onRunsApproveRefused(approve.requestId(), message));
        }
    }

    private void rerunJob(AppModel.Effect.RerunJob rerun) {
        try {
            actions.rerunJob(rerun.repo(), rerun.jobId());
            String message = "Started " + rerun.name() + " again: r shows the new attempt";
            post(() -> run(model.onJobRerun(rerun.requestId(), message)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onJobRerunRefused(rerun.requestId(), message));
        }
    }

    private void loadTopics(AppModel.Effect.LoadTopics load) {
        try {
            List<String> topics = infos.topics(load.repo());
            post(() -> model.onTopics(load.requestId(), topics));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTopicsFailure(load.requestId(), message));
        }
    }

    /** The one place a repository's topics change on GitHub: only a change the user confirmed in the popup reaches it. */
    private void changeTopic(AppModel.Effect.ChangeTopic change) {
        try {
            List<String> topics = infos.changeTopic(change.repo(), change.topic(), change.add());
            String message = (change.add() ? "Added the topic " : "Removed the topic ") + change.topic();
            post(() -> model.onTopicChanged(change.requestId(), topics, message));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onTopicRefused(change.requestId(), message));
        }
    }

    private void loadYearCommits(AppModel.Effect.LoadYearCommits load) {
        try {
            ActivityClient.Read read = activity.lastYear(load.repo());
            post(() -> model.onYearCommits(load.requestId(), read));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onYearCommitsFailure(load.requestId(), message));
        }
    }

    /** Ends the wait for GitHub's count once the user left the repository, or a newer read replaced it. */
    private void stopUnwantedCommits() {
        commitsRead.filter(read -> !model.wantsYearCommits(read.requestId())).ifPresent(read -> {
            read.thread().interrupt();
            commitsRead = Optional.empty();
        });
    }

    private void loadWatch(AppModel.Effect.LoadWatch load) {
        try {
            Optional<Subscription> current = infos.watching(load.repo());
            post(() -> model.onWatching(load.requestId(), current));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onWatchingFailure(load.requestId(), message));
        }
    }

    /** The one place a repository's watch changes on GitHub: only a state the user confirmed in the popup reaches it. */
    private void watch(AppModel.Effect.Watch watch) {
        try {
            infos.watch(watch.repo(), watch.state());
            String message = switch (watch.state()) {
                case SUBSCRIBED -> "Watching all activity in " + watch.repo().fullName();
                case UNSUBSCRIBED -> "Notified only when you take part or are mentioned";
                case IGNORED -> "Ignoring " + watch.repo().fullName();
            };
            post(() -> model.onWatched(watch.requestId(), watch.state(), message));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onWatchRefused(watch.requestId(), message));
        }
    }

    private void loadJobLog(AppModel.Effect.LoadJobLog load) {
        try {
            JobLog log = actions.log(load.repo(), load.jobId(), load.steps());
            post(() -> model.onJobLog(load.requestId(), log));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onJobLogFailure(load.requestId(), message));
        }
    }

    /** Reads a job that runs again, for the log that follows it: the model answers with the next read, or with its log. */
    private void readJob(AppModel.Effect.ReadJob read) {
        try {
            RunJob job = actions.job(read.repo(), read.jobId());
            post(() -> run(model.onJob(read.requestId(), job)));
        } catch (IOException | RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onJobLogFailure(read.requestId(), message));
        }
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
            CompletableFuture<Optional<RunApproval>> approval = CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            return actions.approval(load.repo(), load.number(), headSha);
                        } catch (IOException | RuntimeException unreadable) {
                            // A token that cannot read Actions still sees the checks: only the offer to approve is lost
                            return Optional.<RunApproval>empty();
                        }
                    },
                    Thread::startVirtualThread);
            PullDetail.Checks checks = pulls.checks(load.repo(), headSha, base).withApproval(approval.join());
            post(() -> model.onPullChecks(load.requestId(), load.number(), checks));
        } catch (RuntimeException failure) {
            String message = messageOf(failure);
            post(() -> model.onPullFailure(load.requestId(), load.number(), PullScreen.Part.CHECKS, message));
        }
    }

    /** A read that returns what to apply on the render thread. */
    @FunctionalInterface
    private interface PartRead {
        Runnable read() throws IOException;
    }

    /** Reads one part on its own thread: what it read, or its failure, is applied on the render thread. */
    private void part(PartRead read, Function<String, Runnable> failed) {
        Thread.ofVirtual().name("gh-luna-part").start(() -> {
            Runnable apply;
            try {
                apply = read.read();
            } catch (IOException | RuntimeException failure) {
                apply = failed.apply(messageOf(failure));
            }
            post(apply);
        });
    }

    /**
     * The pull request with what its repository allows when it merges, its reactions and the user's subscription, all
     * read side by side. The settings are only
     * a hint for the merge popup: when they cannot be read, every method is offered and GitHub refuses the others.
     */
    private PullRequest pullWithSettings(RepoRef repo, int number) throws IOException {
        CompletableFuture<MergeSettings> settings = settingsOf(repo);
        CompletableFuture<Optional<ReactionTally>> reactions =
                CompletableFuture.supplyAsync(() -> descriptionReactions(repo, number), Thread::startVirtualThread);
        CompletableFuture<Optional<Subscription>> subscription =
                CompletableFuture.supplyAsync(() -> subscription(repo, number), Thread::startVirtualThread);
        PullRequest pull = withHeadBranch(pulls.pull(repo, number)).withSettings(settings.join());
        PullRequest reacted = reactions.join().map(pull::withReactions).orElse(pull);
        return subscription.join().map(reacted::withSubscription).orElse(reacted);
    }

    /** The merge settings, read beside the pull request: unknown when GitHub does not give them. */
    private CompletableFuture<MergeSettings> settingsOf(RepoRef repo) {
        return CompletableFuture.supplyAsync(
                () -> {
                    try {
                        return pulls.mergeSettings(repo);
                    } catch (IOException | RuntimeException unreadable) {
                        return MergeSettings.UNKNOWN;
                    }
                },
                Thread::startVirtualThread);
    }

    /**
     * A merged pull request with its head branch as GitHub has it now, for b to offer deleting it. Only a hint: when
     * it cannot be read, b says so and nothing is deleted.
     */
    private PullRequest withHeadBranch(PullRequest pull) {
        if (pull.state() != WorkItem.State.MERGED || pull.head().isEmpty()) {
            return pull;
        }
        try {
            return pull.withHeadBranch(pulls.headBranch(pull.repo(), pull.number(), pull.head()));
        } catch (IOException | RuntimeException unreadable) {
            return pull;
        }
    }

    /**
     * The issue, with whether it is pinned, its reactions and the user's subscription, all read beside it: only GraphQL
     * says. When the pin cannot be read, P is not offered.
     */
    private Issue issueHead(RepoRef repo, int number) throws IOException {
        CompletableFuture<Optional<Boolean>> pinned = CompletableFuture.supplyAsync(
                () -> {
                    try {
                        return Optional.of(pulls.pinned(repo, number));
                    } catch (IOException | RuntimeException unreadable) {
                        return Optional.empty();
                    }
                },
                Thread::startVirtualThread);
        // The reactions with the user's own, which REST does not say
        CompletableFuture<Optional<ReactionTally>> reactions =
                CompletableFuture.supplyAsync(() -> descriptionReactions(repo, number), Thread::startVirtualThread);
        CompletableFuture<Optional<Subscription>> subscription =
                CompletableFuture.supplyAsync(() -> subscription(repo, number), Thread::startVirtualThread);
        Issue read = pulls.issue(repo, number);
        Issue reacted = reactions.join().map(read::withReactions).orElse(read);
        Issue issue = pinned.join().map(reacted::withPinned).orElse(reacted);
        return subscription.join().map(issue::withSubscription).orElse(issue);
    }

    /**
     * Whether the user is subscribed to an issue or a pull request. Empty when GitHub cannot say, or does not let them
     * subscribe: W is not offered then.
     */
    private Optional<Subscription> subscription(RepoRef repo, int number) {
        try {
            return pulls.subscription(repo, number);
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** The reactions on a description, with the user's own. Empty when GitHub cannot say: the screen shows none. */
    private Optional<ReactionTally> descriptionReactions(RepoRef repo, int number) {
        try {
            return Optional.of(pulls.reactions(repo, number, Optional.empty()).tally());
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private static MergeMethod method(Optional<PullChange> change) {
        if (change.orElse(null) instanceof PullChange.Merge(MergeMethod method)) {
            return method;
        }
        throw new IllegalStateException("No merge method chosen");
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
                if (!(run.change().orElse(null) instanceof PullChange.UpdateBranch update)) {
                    throw new IllegalStateException("No update method chosen for #" + run.number());
                }
                pulls.updateBranch(run.repo(), run.number(), run.headSha(), update.method());
                yield "Updated #" + run.number() + " with its base branch "
                        + update.method().words();
            }
            case RELATE -> {
                if (!(run.change().orElse(null) instanceof PullChange.Relate relate)) {
                    throw new IllegalStateException("No issue chosen for #" + run.number());
                }
                Linked other = relate.other();
                pulls.relate(run.repo(), run.number(), other.relation(), other.repo(), other.number(), relate.add());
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
                if (!(run.change().orElse(null) instanceof PullChange.CopilotReview review)) {
                    throw new IllegalStateException("No effort chosen for #" + run.number());
                }
                pulls.requestCopilotReview(run.repo(), run.number(), review.effort());
                yield "Asked Copilot to review #" + run.number() + " with "
                        + review.effort().words() + ": press r in a few minutes to see it";
            }
            case APPROVE_RUNS -> {
                if (!(run.change().orElse(null) instanceof PullChange.ApproveRuns runs)) {
                    throw new IllegalStateException("No workflow run chosen on #" + run.number());
                }
                yield approveRuns(run.repo(), runs.approval());
            }
            case RERUN_CHECK -> {
                if (!(run.change().orElse(null) instanceof PullChange.RerunCheck check)) {
                    throw new IllegalStateException("No check chosen on #" + run.number());
                }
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
                actions.approve(repo, held.id());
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
                if (!(change.orElse(null) instanceof PullChange.Comment comment)) {
                    throw new IllegalStateException("Nothing to post on #" + number);
                }
                pulls.comment(repo, number, comment.body());
                yield comment.replyTo().isPresent() ? "Replied on #" + number : "Commented on #" + number;
            }
            case EDIT_COMMENT -> {
                if (!(change.orElse(null) instanceof PullChange.EditComment target)) {
                    throw new IllegalStateException("No comment chosen on #" + number);
                }
                pulls.editComment(repo, target.id(), target.inline(), target.body());
                yield "Edited your comment on #" + number;
            }
            case HIDE_COMMENT, UNHIDE_COMMENT, DELETE_COMMENT -> {
                if (!(change.orElse(null) instanceof PullChange.Moderation target)) {
                    throw new IllegalStateException("No comment chosen on #" + number);
                }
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
                if (!(change.orElse(null) instanceof PullChange.Lock lock)) {
                    throw new IllegalStateException("No lock reason chosen on #" + number);
                }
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
                if (!(change.orElse(null) instanceof PullChange.Reactions reactions)) {
                    throw new IllegalStateException("No reaction chosen on #" + number);
                }
                pulls.react(reactions.subjectId(), reactions.added(), reactions.removed());
                yield "Changed your reactions on " + reactions.target() + " on #" + number;
            }
            case REQUEST_REVIEWS -> {
                if (!(change.orElse(null) instanceof PullChange.Reviewers reviewers)) {
                    throw new IllegalStateException("No reviewer chosen on #" + number);
                }
                pulls.requestReviews(repo, number, reviewers.added(), reviewers.removed());
                yield "Changed who is asked to review #" + number;
            }
            case RENAME, RELABEL, REASSIGN, EDIT_BODY -> {
                PullChange edit =
                        change.orElseThrow(() -> new IllegalStateException("Nothing to change on #" + number));
                yield switch (edit) {
                    case PullChange.Title title -> {
                        if (issue) {
                            pulls.renameIssue(repo, number, title.title());
                        } else {
                            pulls.rename(repo, number, title.title());
                        }
                        yield "Renamed #" + number;
                    }
                    case PullChange.Body body -> {
                        if (issue) {
                            pulls.describeIssue(repo, number, body.body());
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
                    case PullChange.Comment ignored -> throw new IllegalStateException("A comment is not an edit");
                    case PullChange.Moderation ignored ->
                        throw new IllegalStateException("A hidden or deleted comment is not an edit");
                    case PullChange.EditComment ignored ->
                        throw new IllegalStateException("A comment's new text is not a title or description");
                    case PullChange.Reactions ignored -> throw new IllegalStateException("A reaction is not an edit");
                    case PullChange.Merge ignored -> throw new IllegalStateException("A merge is not an edit");
                    case PullChange.CopilotReview ignored ->
                        throw new IllegalStateException("A Copilot review is not an edit");
                    case PullChange.UpdateBranch ignored ->
                        throw new IllegalStateException("A branch update is not an edit");
                    case PullChange.ApproveRuns ignored ->
                        throw new IllegalStateException("Approving workflow runs is not an edit");
                    case PullChange.RerunCheck ignored ->
                        throw new IllegalStateException("Re-running a check is not an edit");
                    case PullChange.Relate ignored -> throw new IllegalStateException("A relationship is not an edit");
                    case PullChange.Lock ignored -> throw new IllegalStateException("A lock is not an edit");
                    case PullChange.Reviewers ignored ->
                        throw new IllegalStateException("A review request is not an edit");
                };
            }
            case APPROVE,
                    WITHDRAW_REVIEW,
                    MERGE,
                    ADMIN_MERGE,
                    AUTO_MERGE,
                    DISABLE_AUTO_MERGE,
                    UPDATE_BRANCH,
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
                    case RELABEL -> relabelOutcome(item, run.labels());
                    case REASSIGN -> reassignOutcome(item, run.labels());
                    default -> bulkOutcome(run.operation(), item);
                });
        BulkResult done =
                new BulkResult(run.requestId(), run.operation(), outcomes, Dashboard.Bulk.noun(run.items()) + "s");
        post(() -> run(model.onBulkDone(done, run.labels())));
    }

    /**
     * Gives the item the chosen labels: adds the ones it lacks and removes the others it has, as the list showed them.
     * A label added on GitHub since the list was read stays.
     */
    private BulkResult.Outcome relabelOutcome(WorkItem item, List<String> labels) {
        try {
            pulls.relabel(item.repo(), item.number(), BulkLabels.added(item, labels), BulkLabels.removed(item, labels));
            return new BulkResult.Outcome(item.repo(), item.number(), true, "Changed the labels of #" + item.number());
        } catch (IOException | RuntimeException failure) {
            return new BulkResult.Outcome(
                    item.repo(),
                    item.number(),
                    false,
                    PullOperation.RELABEL.label() + " failed: " + messageOf(failure));
        }
    }

    /**
     * Gives the item the chosen assignees: adds the logins it lacks and removes the others it has, as the list showed
     * them. An assignee added on GitHub since the list was read stays.
     */
    private BulkResult.Outcome reassignOutcome(WorkItem item, List<String> logins) {
        try {
            pulls.reassign(
                    item.repo(),
                    item.number(),
                    BulkLabels.added(Picking.ASSIGNEES, item, logins),
                    BulkLabels.removed(Picking.ASSIGNEES, item, logins));
            return new BulkResult.Outcome(
                    item.repo(), item.number(), true, "Changed the assignees of #" + item.number());
        } catch (IOException | RuntimeException failure) {
            return new BulkResult.Outcome(
                    item.repo(),
                    item.number(),
                    false,
                    PullOperation.REASSIGN.label() + " failed: " + messageOf(failure));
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
                return new BulkResult.Outcome(item.repo(), item.number(), true, "Assigned #" + item.number());
            }
            if (operation == PullOperation.UNASSIGN) {
                pulls.unassign(item.repo(), item.number());
                return new BulkResult.Outcome(item.repo(), item.number(), true, "Unassigned #" + item.number());
            }
            // An issue closes as completed or as not planned, or reopens; it is read first, as a pull request is, so
            // one
            // already in that state is reported
            if (item.kind() == WorkItem.Kind.ISSUE && operation.pins()) {
                pulls.pin(item.repo(), item.number(), operation == PullOperation.PIN);
                return new BulkResult.Outcome(
                        item.repo(), item.number(), true, pinnedMessage(operation, item.number()));
            }
            if (item.kind() == WorkItem.Kind.ISSUE) {
                if (!operation.closes() && operation != PullOperation.REOPEN) {
                    return new BulkResult.Outcome(
                            item.repo(), item.number(), false, operation.label() + " is for pull requests");
                }
                Issue issue = pulls.issue(item.repo(), item.number());
                if (operation == PullOperation.REOPEN) {
                    if (issue.state() == WorkItem.State.OPEN) {
                        return new BulkResult.Outcome(
                                item.repo(), item.number(), false, "#" + item.number() + " is already open");
                    }
                    pulls.reopenIssue(item.repo(), item.number());
                    return new BulkResult.Outcome(item.repo(), item.number(), true, "Reopened #" + item.number());
                }
                if (issue.state() != WorkItem.State.OPEN) {
                    return new BulkResult.Outcome(
                            item.repo(), item.number(), false, "#" + item.number() + " is already closed");
                }
                pulls.closeIssue(item.repo(), item.number(), closeReason(operation));
                return new BulkResult.Outcome(
                        item.repo(), item.number(), true, closedMessage(operation, item.number()));
            }
            // A pull request has no close reason: marked with issues closed as not planned, it closes without merging
            PullOperation change = operation.closes() ? PullOperation.CLOSE : operation;
            PullRequest pull = pullToChange(item, change);
            PullDetail read = new PullDetail(pull, List.of(), List.of(), PullDetail.Checks.none());
            Optional<String> refusal = PullPlan.refusal(Optional.of(read), change);
            if (refusal.isPresent()) {
                return new BulkResult.Outcome(item.repo(), item.number(), false, refusal.get());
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
                        PIN,
                        UNPIN,
                        LOCK,
                        UNLOCK,
                        SUBSCRIBE,
                        UNSUBSCRIBE -> throw new IllegalStateException("Not a bulk change");
            };
            return new BulkResult.Outcome(item.repo(), item.number(), true, message);
        } catch (IOException | RuntimeException failure) {
            return new BulkResult.Outcome(
                    item.repo(), item.number(), false, operation.label() + " failed: " + messageOf(failure));
        }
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
