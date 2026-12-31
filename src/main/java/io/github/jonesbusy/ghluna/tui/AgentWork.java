package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentRun;
import io.github.jonesbusy.ghluna.agent.AgentSubject;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/**
 * Runs the agent effects off the screen's thread: every one of them blocks, finding the agents as much as asking one.
 * The events of a run are grouped, so a fast answer redraws the screen a few times a second rather than once per word,
 * and each group carries the run's id. A stop asked before the agent finished starting stops it as soon as it has.
 *
 * <p>A conversation in a tab of Herdr is watched while its tab is open ({@link TabWatch}): a message goes once its agent
 * takes one, and only once, and the agent's own record is read again every {@link #FAST} or {@link #SLOW}. A record that
 * costs a process each time ({@link AgentKind#exportsRecord}) is read only when Herdr says something happened, or after
 * {@link #BACKSTOP}. Herdr's state says whether the agent waits for the user, never whether a message arrived: the
 * record says that.
 */
final class AgentWork {

    /** How long events wait for others before they reach the screen. */
    static final Duration GROUPED = Duration.ofMillis(100);

    /** How often the screen is drawn again while a run says nothing, so the time it took moves on. */
    static final Duration TICK = Duration.ofSeconds(1);

    /** How often a tab's record is read while its agent answers or a message waits. */
    static final Duration FAST = Duration.ofSeconds(1);

    /** How often otherwise: a message typed in the tab shows within this. */
    static final Duration SLOW = Duration.ofSeconds(3);

    /** The least time between two exports of one conversation's record, from the start of one to the next. */
    static final Duration EXPORT_GAP = Duration.ofSeconds(2);

    /** How long an idle conversation's record goes without an export when Herdr reports nothing new. */
    static final Duration BACKSTOP = Duration.ofSeconds(30);

    /** How long an agent is idle after a message, with nothing new in its record, before its delivery is unknown. */
    static final Duration SETTLED = Duration.ofSeconds(10);

    static final String NONE_INSTALLED = "No coding agent found on the PATH. gh-luna works with Claude Code (claude),"
            + " OpenCode (opencode), pi (pi), Codex (codex), Copilot CLI (copilot) and Hermes (hermes): install one and sign in to it, then ask again";

    /** The parts of the agent package used here: tests give fakes, never a real agent. */
    interface Tools {

        Optional<TerminalBackend> backend();

        boolean installed(AgentKind kind);

        AgentTrust.Inspection inspect(Path folder) throws IOException;

        void trust(AgentTrust.Inspection seen) throws IOException;

        /** Lets git run in the folder, as its configuration was last read. */
        void trustGit(Path folder) throws IOException;

        /**
         * Starts the agent, in the conversation {@code session} when there is one, and returns once it runs;
         * {@code events} gets what it does, the last one ending it.
         */
        Runnable ask(
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                String prompt,
                Consumer<AgentEvent> events)
                throws IOException;

        /** The models the agent offers, empty when it has no way to list them. */
        List<ModelChoice> models(AgentKind kind, Path folder) throws IOException;

        /** What is left of the agent's plan, or why it could not be read: it never fails. */
        Quota quota(AgentKind kind, Path folder);

        /** Opens the conversation in the agent's own interface, and returns once it is there. */
        void open(AgentKind kind, Path folder, String session, String title) throws IOException;

        /** Whether a conversation runs in a tab of Herdr rather than hidden. */
        boolean tabs();

        Agents.Opened openTab(
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                Optional<String> session,
                String title,
                boolean focus,
                Optional<AgentSubject> subject)
                throws IOException;

        Tab.Sent send(Tab tab, Path folder, String text) throws IOException;

        Tab checkThread(Tab tab, Path folder) throws IOException;

        Tab.Look tabState(Tab tab, Path folder) throws IOException;

        void stopTab(AgentKind kind, Tab tab, Path folder) throws IOException;

        boolean focusTab(Tab tab, Path folder) throws IOException;

        boolean closeTab(Tab tab, Path folder) throws IOException;

        /** Removes the worktree of a write task: {@link AgentTasks#remove}. */
        AgentTasks.Removal removeTask(AgentTask task, Optional<Tab> tab, boolean discard) throws IOException;

        /** Whether the worktree of a write task is not there any more. */
        default boolean gone(Path worktree) {
            return Files.notExists(worktree);
        }

        /** The agent's own record of a conversation, which says only what changed since it was read last. */
        Record record(AgentKind kind, Path folder, String session, boolean write) throws IOException;
    }

    /** A record of a conversation, read again and again. */
    @FunctionalInterface
    interface Record {
        Optional<Conversation> changed() throws IOException;
    }

    /** Where the answers go: {@link GhLunaApp} hands each to the model on the screen's thread. */
    interface Answers {

        void found(long requestId, AgentLookup lookup);

        /** The models of an agent, or empty when they could not be read. */
        void models(long requestId, AgentKind kind, Optional<List<ModelChoice>> found);

        /** What is left of an agent's plan. */
        void quota(long requestId, AgentKind kind, Quota quota);

        void trusted(long requestId, Optional<String> unsaved);

        void events(long runId, List<AgentEvent> events);

        void notStarted(long runId, String message);

        /** Nothing ran until the user trusts a folder: {@code again} is what was asked, to run once they do. */
        void untrusted(long runId, TrustNeeded needed, AppModel.Effect again);

        /**
         * As {@link #untrusted}, for a conversation in a tab: {@code message} waited to go, and the focus was asked for
         * with {@code focus}.
         */
        void tabUntrusted(long runId, TrustNeeded needed, Optional<String> message, boolean focus);

        /** The conversation is open in the agent's own interface, or why it is not. */
        void opened(long runId, Optional<String> failure);

        /** Why no agent can start in this session, for the agents screen; empty when one can. */
        void checked(long requestId, Optional<String> refusal);

        /** Nothing new: the screen is drawn again for the time spent. */
        void tick();

        /** A conversation's tab is open, or was found open still, with the agent's id of the conversation. */
        void tabOpened(long runId, Agents.Opened opened);

        /** A conversation's tab, or a message to it, could not go, and why. Nothing more is sent. */
        void tabFailed(long runId, String message);

        /** How Herdr says the agent of a tab stands, when it changed. */
        void tabState(long runId, Tab.State state, boolean working);

        /**
         * The message went, once. The agent may still be working on its previous turn. Unless {@code accepted}, the
         * terminal did not say that it took it: it may have.
         */
        void submitted(long runId, String message, boolean accepted);

        /** The agent has been idle for a while since {@code message}, the last one, and its record says nothing new. */
        void settled(long runId, String message);

        /** The agent's record of a conversation in a tab, when it changed. */
        void recorded(long runId, Conversation conversation);

        /** {@code Delete} closed a conversation's tab, or why it did not. */
        void tabClosed(long runId, Optional<String> failure);

        /** What became of the worktree of a write task that {@code Delete} asked to remove. */
        void taskRemoved(long runId, AgentTasks.Removal removal);

        /** The worktree of a write task stays, and why. */
        void taskKept(long runId, String reason);

        /** The worktree of a write task was removed, by the user in Herdr for example. */
        void worktreeGone(long runId);

        /** The focus went to a conversation's tab, or why it did not. */
        void tabFocused(long runId, Optional<String> failure);
    }

    private final Tools tools;
    private final Answers answers;
    private final Duration grouped;
    private final Duration tick;
    private final Duration fast;
    private final Duration slow;
    private final Duration exportGap;
    private final Duration backstop;
    private final Duration settled;

    /** The runs started and not ended, by id. */
    private final Map<Long, Handle> handles = new ConcurrentHashMap<>();

    private final AtomicBoolean ticking = new AtomicBoolean();

    /** The conversations in tabs, by run id, while their tab is open or opening. */
    private final Map<Long, TabWatch> watches = new ConcurrentHashMap<>();

    /** When each conversation's record was exported last, by run id: it outlives the watch, as an export may. */
    private final Map<Long, Exports> exports = new ConcurrentHashMap<>();

    AgentWork(Tools tools, Answers answers) {
        this(tools, answers, GROUPED, TICK);
    }

    AgentWork(Tools tools, Answers answers, Duration grouped, Duration tick) {
        this(tools, answers, grouped, tick, FAST, SLOW, EXPORT_GAP, BACKSTOP, SETTLED);
    }

    /**
     * @param fast how often a tab is looked at while its agent answers, and {@code slow} otherwise
     * @param exportGap the least time between two exports of a record, and {@code backstop} the most while idle
     * @param settled how long an agent stays idle after a message before {@link Answers#settled} says so
     */
    AgentWork(
            Tools tools,
            Answers answers,
            Duration grouped,
            Duration tick,
            Duration fast,
            Duration slow,
            Duration exportGap,
            Duration backstop,
            Duration settled) {
        this.tools = tools;
        this.answers = answers;
        this.grouped = grouped;
        this.tick = tick;
        this.fast = fast;
        this.slow = slow;
        this.exportGap = exportGap;
        this.backstop = backstop;
        this.settled = settled;
    }

    /** The real agents: {@link Agents} is the only way one starts, and it checks the trust again just before. */
    static Tools of(Agents agents, AgentTrust trust, AgentTasks tasks) {
        return new Tools() {
            @Override
            public Optional<TerminalBackend> backend() {
                return agents.backend();
            }

            @Override
            public boolean installed(AgentKind kind) {
                return agents.find(kind).isPresent();
            }

            @Override
            public AgentTrust.Inspection inspect(Path folder) throws IOException {
                return trust.inspect(folder);
            }

            @Override
            public void trust(AgentTrust.Inspection seen) throws IOException {
                trust.trust(seen);
            }

            @Override
            public void trustGit(Path folder) throws IOException {
                tasks.trustGit(folder);
            }

            @Override
            public Runnable ask(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String prompt,
                    Consumer<AgentEvent> events)
                    throws IOException {
                AgentRun run = agents.ask(kind, model, folder, session, prompt, events);
                return run::stop;
            }

            @Override
            public List<ModelChoice> models(AgentKind kind, Path folder) throws IOException {
                return agents.models(kind, folder);
            }

            @Override
            public Quota quota(AgentKind kind, Path folder) {
                return agents.quota(kind, Optional.of(folder), false);
            }

            @Override
            public void open(AgentKind kind, Path folder, String session, String title) throws IOException {
                agents.open(kind, folder, session, title);
            }

            @Override
            public boolean tabs() {
                return agents.tabs();
            }

            @Override
            public Agents.Opened openTab(
                    AgentKind kind,
                    Optional<ModelChoice> model,
                    Path folder,
                    Optional<String> session,
                    String title,
                    boolean focus,
                    Optional<AgentSubject> subject)
                    throws IOException {
                return agents.openTab(kind, model, folder, session, title, focus, subject);
            }

            @Override
            public Tab.Sent send(Tab tab, Path folder, String text) throws IOException {
                return tasks.send(tab, folder, text);
            }

            @Override
            public Tab checkThread(Tab tab, Path folder) throws IOException {
                return agents.checkThread(tab, folder);
            }

            @Override
            public Tab.Look tabState(Tab tab, Path folder) throws IOException {
                return agents.tabState(tab, folder);
            }

            @Override
            public void stopTab(AgentKind kind, Tab tab, Path folder) throws IOException {
                agents.stopTab(kind, tab, folder);
            }

            @Override
            public boolean focusTab(Tab tab, Path folder) throws IOException {
                return agents.focusTab(tab, folder);
            }

            @Override
            public boolean closeTab(Tab tab, Path folder) throws IOException {
                boolean closed = agents.closeTab(tab, folder);
                if (tab.owner().isPresent() && !closed) throw new IOException("Could not verify task pane");
                return closed;
            }

            @Override
            public AgentTasks.Removal removeTask(AgentTask task, Optional<Tab> tab, boolean discard)
                    throws IOException {
                return tasks.remove(task, tab, discard);
            }

            @Override
            public Record record(AgentKind kind, Path folder, String session, boolean write) throws IOException {
                return agents.record(kind, folder, session, write)::changed;
            }
        };
    }

    void find(long requestId, Path folder) {
        background("gh-luna-agents", () -> answers.found(requestId, lookup(folder)));
    }

    void models(long requestId, AgentKind kind, Path folder) {
        background("gh-luna-agent-models", () -> {
            Optional<List<ModelChoice>> found = Optional.empty();
            try {
                found = Optional.of(tools.models(kind, folder));
            } catch (IOException | RuntimeException unread) {
                // The popup says so, and the default model stays
            }
            answers.models(requestId, kind, found);
        });
    }

    /** Side by side, each answering as soon as it can. */
    void quotas(long requestId, List<AgentKind> kinds, Path folder) {
        for (AgentKind kind : kinds) {
            background("gh-luna-agent-quota", () -> answers.quota(requestId, kind, tools.quota(kind, folder)));
        }
    }

    /** Says whether an agent can start. Blocking, so that what is looked for next answers after it. */
    void check(long requestId) {
        answers.checked(requestId, availability());
    }

    /** Why no agent can start at all: outside a backend, or with none installed. Nothing about a folder. */
    Optional<String> availability() {
        if (tools.backend().isEmpty()) {
            return Optional.of(TerminalBackend.NEEDED);
        }
        boolean any = Arrays.stream(AgentKind.values()).anyMatch(tools::installed);
        return any ? Optional.empty() : Optional.of(NONE_INSTALLED);
    }

    /** The backend first: outside one, gh-luna looks no further. */
    AgentLookup lookup(Path folder) {
        if (tools.backend().isEmpty()) {
            return AgentLookup.refused(TerminalBackend.NEEDED);
        }
        List<AgentKind> installed =
                Arrays.stream(AgentKind.values()).filter(tools::installed).toList();
        if (installed.isEmpty()) {
            return AgentLookup.refused(NONE_INSTALLED);
        }
        try {
            return AgentLookup.found(installed, tools.inspect(folder), tools.tabs());
        } catch (UntrustedFolderException refused) {
            return AgentLookup.untrusted(TrustNeeded.of(refused).orElseThrow());
        } catch (NoSuchFileException gone) {
            // The system's message is the path alone
            return AgentLookup.refused("This folder is gone, so no agent can run in it: " + folder);
        } catch (IOException | RuntimeException unchecked) {
            return AgentLookup.refused(messageOf(unchecked, "This folder could not be checked for agents"));
        }
    }

    /** A trust that cannot be written still counts for this session: {@link AgentTrust} keeps it in memory first. */
    void trust(long requestId, AgentTrust.Inspection seen) {
        trust(requestId, () -> tools.trust(seen));
    }

    /** The same for git, whose list {@link io.github.jonesbusy.ghluna.git.TrustedFolders} keeps in memory first too. */
    void trustGit(long requestId, Path folder) {
        trust(requestId, () -> tools.trustGit(folder));
    }

    @FunctionalInterface
    private interface Trusting {
        void run() throws IOException;
    }

    private void trust(long requestId, Trusting trusting) {
        background("gh-luna-agent-trust", () -> {
            Optional<String> unsaved = Optional.empty();
            try {
                trusting.run();
            } catch (IOException | RuntimeException failed) {
                unsaved = Optional.of(messageOf(failed, "the file could not be written"));
            }
            answers.trusted(requestId, unsaved);
        });
    }

    void open(long runId, AgentKind kind, Path folder, String session, String title) {
        background("gh-luna-agent-open", () -> {
            Optional<String> failure = Optional.empty();
            try {
                tools.open(kind, folder, session, title);
            } catch (IOException | RuntimeException failed) {
                Optional<TrustNeeded> needed = TrustNeeded.of(failed);
                if (needed.isPresent()) {
                    answers.untrusted(
                            runId, needed.get(), new AppModel.Effect.OpenAgent(runId, kind, folder, session, title));
                    return;
                }
                failure = Optional.of(messageOf(failed, kind.title() + " could not be opened"));
            }
            answers.opened(runId, failure);
        });
    }

    void ask(
            long runId,
            AgentKind kind,
            Optional<ModelChoice> model,
            Path folder,
            Optional<String> session,
            String prompt) {
        Handle handle = new Handle();
        handles.put(runId, handle);
        startTicking();
        background("gh-luna-agent", () -> {
            if (handle.stopped()) {
                handles.remove(runId);
                return;
            }
            Group group = new Group(runId);
            try {
                handle.started(tools.ask(kind, model, folder, session, prompt, group::add));
            } catch (IOException | RuntimeException failed) {
                handles.remove(runId);
                TrustNeeded.of(failed)
                        .ifPresentOrElse(
                                needed -> answers.untrusted(
                                        runId,
                                        needed,
                                        new AppModel.Effect.AskAgent(runId, kind, model, folder, session, prompt)),
                                () -> answers.notStarted(
                                        runId, messageOf(failed, kind.title() + " could not be started")));
            }
        });
    }

    void stop(long runId) {
        Handle handle = handles.remove(runId);
        if (handle != null) {
            handle.stop();
        }
    }

    /** Whether a run of {@code runId} was started and has not ended. */
    boolean running(long runId) {
        return handles.containsKey(runId);
    }

    /**
     * A conversation in a tab: its tab opens when none is open for it, again on {@code session} with the agent's resume
     * option once it was closed; {@code message} goes once its agent takes one; {@code focus} moves the focus there.
     */
    void talk(
            long runId,
            AgentKind kind,
            Path folder,
            Optional<String> session,
            Optional<Tab> tab,
            Optional<String> message,
            String title,
            boolean focus) {
        talk(runId, kind, Optional.empty(), folder, session, tab, message, title, focus, Optional.empty());
    }

    void talk(
            long runId,
            AgentKind kind,
            Optional<ModelChoice> model,
            Path folder,
            Optional<String> session,
            Optional<Tab> tab,
            Optional<String> message,
            String title,
            boolean focus,
            Optional<AgentSubject> subject) {
        // A watch that is ending takes nothing more: a new one opens the tab again
        watches.compute(runId, (id, running) -> {
            boolean start = running == null || !running.alive;
            TabWatch watch = start ? new TabWatch(id, kind, model, folder, title, session, tab, subject) : running;
            message.ifPresent(watch.outbox::add);
            if (focus) {
                watch.focus = true;
            }
            if (start) {
                Thread.ofVirtual().name("gh-luna-agent-tab").start(watch::run);
            } else {
                watch.wake();
            }
            return watch;
        });
        startTicking();
    }

    /** {@code x} on a conversation in a tab: a message that waits never goes, and an answer under way stops. */
    void stopTab(long runId) {
        TabWatch watch = watches.get(runId);
        if (watch != null) {
            watch.outbox.clear();
            watch.stop = true;
            watch.wake();
        }
    }

    /**
     * {@code Delete}: the tab closes, the one gh-luna opened only, and nothing is watched any more. When it does not
     * close, it is watched again, as the row stays.
     */
    void closeTab(
            long runId, AgentKind kind, Path folder, Optional<String> session, Optional<Tab> known, String title) {
        TabWatch watch = watches.remove(runId);
        Optional<Tab> tab = known;
        if (watch != null) {
            watch.end();
            if (known.isEmpty()) {
                tab = Optional.ofNullable(watch.tab);
            }
        }
        Optional<Tab> closing = tab;
        background("gh-luna-agent-close", () -> {
            Optional<String> failure = Optional.empty();
            try {
                if (closing.isPresent()) {
                    Tab.Look look = tools.tabState(closing.get(), folder);
                    if (look.busy()) {
                        throw new IOException(AgentTasks.BUSY);
                    }
                    if (look.state() != Tab.State.GONE) {
                        tools.closeTab(closing.get(), folder);
                    }
                }
                exports.remove(runId);
            } catch (IOException | RuntimeException failed) {
                failure = Optional.of(messageOf(failed, "Herdr did not close the tab"));
                if (session.isPresent() || closing.filter(Tab::awaitingThread).isPresent()) {
                    talk(runId, kind, folder, session, closing, Optional.empty(), title, false);
                }
            }
            answers.tabClosed(runId, failure);
        });
    }

    /**
     * {@code Delete} on a write task, its worktree included. Its tab stays watched until the worktree went: a refusal
     * changes nothing.
     */
    void removeTask(long runId, AgentTask task, Optional<Tab> tab, boolean discard) {
        background("gh-luna-agent-worktree", () -> {
            AgentTasks.Removal removal;
            try {
                removal = tools.removeTask(task, tab, discard);
            } catch (IOException | RuntimeException failed) {
                answers.taskKept(runId, messageOf(failed, "The worktree could not be removed"));
                return;
            }
            if (removal instanceof AgentTasks.Removal.Removed) {
                forget(runId);
            }
            answers.taskRemoved(runId, removal);
        });
    }

    /** Says which of {@code worktrees}, by run id, are gone. Blocking. */
    void checkWorktrees(Map<Long, Path> worktrees) {
        worktrees.forEach((runId, folder) -> {
            if (tools.gone(folder)) {
                answers.worktreeGone(runId);
            }
        });
    }

    void forget(long runId) {
        TabWatch watch = watches.remove(runId);
        if (watch != null) {
            watch.end();
        }
        exports.remove(runId);
    }

    /** Whether a conversation of {@code runId} has its tab watched. */
    boolean watching(long runId) {
        return watches.containsKey(runId);
    }

    private void startTicking() {
        if (!ticking.compareAndSet(false, true)) {
            return;
        }
        background("gh-luna-agent-tick", () -> {
            try {
                while (!handles.isEmpty() || watches.values().stream().anyMatch(TabWatch::busy)) {
                    Thread.sleep(tick);
                    answers.tick();
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                ticking.set(false);
                // A run started between the last look and the end of this loop needs the ticks too
                if (!handles.isEmpty() || watches.values().stream().anyMatch(TabWatch::busy)) {
                    startTicking();
                }
            }
        });
    }

    private static String messageOf(Throwable failure, String otherwise) {
        String message = failure.getMessage();
        return message == null || message.isBlank() ? otherwise : message;
    }

    private static void background(String name, Runnable work) {
        Thread.ofVirtual().name(name).start(work);
    }

    /** A run being started or running: a stop asked before it started waits for it. */
    private static final class Handle {

        private boolean stopped;
        private Runnable stop;

        synchronized boolean stopped() {
            return stopped;
        }

        synchronized void started(Runnable value) {
            stop = value;
            if (stopped) {
                value.run();
            }
        }

        synchronized void stop() {
            stopped = true;
            if (stop != null) {
                stop.run();
            }
        }
    }

    /** The events of one run not yet handed on, sent together once {@link #grouped} passed or the run ended. */
    private final class Group {

        private final long runId;
        private final List<AgentEvent> waiting = new ArrayList<>();
        private boolean due;

        Group(long runId) {
            this.runId = runId;
        }

        synchronized void add(AgentEvent event) {
            waiting.add(event);
            if (event instanceof AgentEvent.Done || event instanceof AgentEvent.Failed) {
                handles.remove(runId);
                send();
                return;
            }
            if (!due) {
                due = true;
                background("gh-luna-agent-events", () -> {
                    try {
                        Thread.sleep(grouped);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    flush();
                });
            }
        }

        private synchronized void flush() {
            send();
        }

        /** Under the lock: the groups reach the screen in the order the agent gave them. */
        private void send() {
            due = false;
            if (waiting.isEmpty()) {
                return;
            }
            List<AgentEvent> sent = List.copyOf(waiting);
            waiting.clear();
            answers.events(runId, sent);
        }
    }

    /** The exports of one conversation's record: one at a time, whichever watch asks. */
    private static final class Exports {

        final ReentrantLock running = new ReentrantLock();
        private volatile long started;
        private volatile boolean any;

        void start() {
            started = System.nanoTime();
            any = true;
        }

        /** Whether the last one started {@code time} ago or more, or there was none. */
        boolean past(Duration time) {
            return left(time) <= 0;
        }

        /** How many nanoseconds remain until {@code time} has passed since the last one started. */
        long left(Duration time) {
            return any ? time.toNanos() - (System.nanoTime() - started) : 0;
        }
    }

    /**
     * One conversation in a tab, on a thread of its own while the tab is open: it opens the tab, sends what waits once
     * the agent takes a message, and reads the record. A message is sent once: Herdr may call one stalled that arrived,
     * so no state of Herdr's makes it go again. A tab gone with a message still waiting opens again on the conversation.
     */
    private final class TabWatch {

        private final long runId;
        private final AgentKind kind;
        private final Optional<ModelChoice> model;
        private final Path folder;
        private final Optional<AgentSubject> subject;
        private final String title;
        private volatile Optional<String> session;
        private volatile Tab tab;
        final ConcurrentLinkedQueue<String> outbox = new ConcurrentLinkedQueue<>();
        volatile boolean focus;
        volatile boolean stop;
        private volatile boolean ended;
        volatile boolean alive = true;

        /** Whether the agent answers, by its record, or was just sent a message the record does not show yet. */
        private volatile boolean answering;

        /** Whether it answers by its record alone. */
        private boolean recordAnswers;

        private Optional<String> refusal = Optional.empty();
        private Tab.State state;
        private volatile boolean working;

        /** What the screen was last told of {@link #working}: a look that failed tells it nothing. */
        private boolean shownWorking;

        private Record record;

        /** Whether the screen was told that the pane of a write task could not be verified, and nothing else since. */
        private boolean lost;

        /** Whether a message was dropped then: why it did not go stays on screen. */
        private boolean dropped;

        /** Herdr's counter at the last look, and at the last export. */
        private long changes;

        private long exportedAt = -1;

        /** When the conversation last showed something new, by {@link System#nanoTime}. */
        private long news = System.nanoTime();

        /** The message sent last, until the agent settled after it. */
        private Optional<String> unsettled = Optional.empty();

        /** When the agent was last seen at work or waiting for the user, or its record changed. */
        private long active = System.nanoTime();

        private final Object nap = new Object();

        TabWatch(
                long runId,
                AgentKind kind,
                Optional<ModelChoice> model,
                Path folder,
                String title,
                Optional<String> session,
                Optional<Tab> tab,
                Optional<AgentSubject> subject) {
            this.subject = subject;
            this.runId = runId;
            this.kind = kind;
            this.model = model;
            this.folder = folder;
            this.title = title;
            this.session = session;
            this.tab = tab.orElse(null);
        }

        /** Whether the screen needs its ticks: the tab opens, a message waits, or the agent answers or works. */
        boolean busy() {
            return tab == null || !outbox.isEmpty() || answering || working;
        }

        void wake() {
            synchronized (nap) {
                nap.notifyAll();
            }
        }

        void end() {
            ended = true;
            wake();
        }

        private void run() {
            try {
                while (!ended) {
                    if (tab == null && !open()) {
                        return;
                    }
                    if (!step()) {
                        return;
                    }
                    synchronized (nap) {
                        if (!ended && !focus && !stop) {
                            nap.wait((busy() ? fast : slow).toMillis());
                        }
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } finally {
                alive = false;
                watches.remove(runId, this);
                // A message given while it ended still goes, in a new watch
                if (!ended
                        && (tab == null || tab.owner().isEmpty())
                        && (!outbox.isEmpty() || focus)
                        && session.isPresent()) {
                    talk(
                            runId,
                            kind,
                            model,
                            folder,
                            session,
                            Optional.empty(),
                            Optional.ofNullable(outbox.poll()),
                            title,
                            focus,
                            subject);
                }
            }
        }

        /** Opens the tab; false when it did not open, and the screen was told why. */
        private boolean open() {
            boolean focused = focus;
            focus = false;
            try {
                Agents.Opened opened = tools.openTab(kind, model, folder, session, title, focused, subject);
                session = Optional.of(opened.session());
                tab = opened.tab();
                record = null;
                exportedAt = -1;
                state = opened.ready() ? Tab.State.READY : Tab.State.BLOCKED;
                opened(opened);
                if (focused) {
                    answers.tabFocused(runId, Optional.empty());
                }
                return true;
            } catch (IOException | RuntimeException failed) {
                failed(failed, kind.title() + " could not be opened in Herdr", focused);
                return false;
            }
        }

        /** Tells the screen that the tab is open, which it takes as not working until told so. */
        private void opened(Agents.Opened opened) {
            shownWorking = false;
            answers.tabOpened(runId, opened);
        }

        /** One look at the tab; false once it is gone for good or was closed. */
        private boolean step() throws InterruptedException {
            Tab.State now;
            try {
                Tab.Look look = tools.tabState(tab, folder);
                if (tab.awaitingThread() && look.state() != Tab.State.GONE) {
                    Tab checked = tools.checkThread(tab, folder);
                    if (!checked.awaitingThread()) {
                        tab = checked;
                        session = checked.thread();
                        record = null;
                        // Herdr already changed the pane metadata. Keep it even if the next lookup fails.
                        state = Tab.State.BLOCKED;
                        opened(new Agents.Opened(tab, session.orElseThrow(), false));
                        look = tools.tabState(tab, folder);
                    }
                }
                // A launch still pending after Herdr returned needs the same focus hint as a blocked dialog.
                now = look.state() == Tab.State.STARTING && !outbox.isEmpty() ? Tab.State.BLOCKED : look.state();
                working = look.working();
                if (look.changes() != changes) {
                    changes = look.changes();
                    news = System.nanoTime();
                }
            } catch (IOException | RuntimeException unknown) {
                working = false;
                if (tab.owner().isPresent() && (!lost || !outbox.isEmpty())) {
                    lost = true;
                    dropped |= !outbox.isEmpty();
                    outbox.clear();
                    answers.tabFailed(runId, messageOf(unknown, "Unknown task state"));
                }
                // A stale READY must never authorize input to a pane we could not identify.
                if (focus) {
                    focus = false;
                    answers.tabFocused(runId, Optional.of(messageOf(unknown, "Could not verify the tab")));
                }
                if (stop) {
                    stop = false;
                    answers.tabFailed(runId, messageOf(unknown, "Could not verify the tab to stop it"));
                }
                if (!ended) {
                    read(false);
                }
                return !ended;
            }
            if (ended) {
                return false;
            }
            if (now == Tab.State.GONE) {
                if (outbox.isEmpty() && !focus) {
                    awaitExport();
                }
                read(true);
                if (tab.owner().isPresent() || tab.awaitingThread()) {
                    if (tab.writable() && tools.gone(folder)) {
                        answers.worktreeGone(runId);
                    }
                    exports.remove(runId);
                    outbox.clear();
                    focus = false;
                    answers.tabState(runId, Tab.State.GONE, false);
                    return false;
                }
                tab = null;
                state = null;
                if (!outbox.isEmpty() || focus) {
                    // Opened again on the conversation, for the message the user asked to send or the focus
                    return true;
                }
                if (!ended) {
                    exports.remove(runId);
                }
                answers.tabState(runId, Tab.State.GONE, false);
                return false;
            }
            if (lost) {
                lost = false;
                if (!dropped && session.isPresent()) {
                    opened(new Agents.Opened(tab, session.orElseThrow(), now != Tab.State.BLOCKED));
                }
                dropped = false;
            }
            if (now != state || shownWorking != working) {
                state = now;
                shownWorking = working;
                answers.tabState(runId, now, working);
            }
            if (focus) {
                focus = false;
                try {
                    if (!tools.focusTab(tab, folder)) {
                        focus = true;
                        return true;
                    }
                    answers.tabFocused(runId, Optional.empty());
                } catch (IOException | RuntimeException failed) {
                    answers.tabFocused(runId, Optional.of(messageOf(failed, "Herdr did not move the focus")));
                }
            }
            if (stop) {
                stop = false;
                // An agent that asks the user something is left to the user: Escape would answer it
                if ((answering || working) && state != Tab.State.BLOCKED) {
                    try {
                        tools.stopTab(kind, tab, folder);
                    } catch (IOException | RuntimeException failed) {
                        answers.tabFailed(runId, messageOf(failed, kind.title() + " could not be stopped"));
                    }
                }
            }
            send();
            read(false);
            settle();
            return true;
        }

        /** Says once that the agent is idle since the last message: whether the record showed it is the model's to know. */
        private void settle() {
            if (working || state != Tab.State.READY || !outbox.isEmpty()) {
                active = System.nanoTime();
            } else if (unsettled.isPresent() && System.nanoTime() - active >= settled.toNanos()) {
                answers.settled(runId, unsettled.get());
                unsettled = Optional.empty();
                answering = recordAnswers;
            }
        }

        /** The message that waits, once the agent takes one: not while it starts or asks the user something. */
        private void send() {
            String message = outbox.peek();
            if (message == null || state != Tab.State.READY) {
                return;
            }
            if (refusal.isPresent()) {
                outbox.clear();
                answers.tabFailed(runId, refusal.get());
                return;
            }
            try {
                Tab.Sent sent = tools.send(tab, folder, message);
                if (sent == Tab.Sent.SENT || sent == Tab.Sent.UNCERTAIN) {
                    // This very message: x may have emptied the outbox meanwhile, and another one been typed since
                    outbox.removeIf(waiting -> waiting == message);
                    answers.submitted(runId, message, sent == Tab.Sent.SENT);
                    answering = true;
                    news = System.nanoTime();
                    active = news;
                    unsettled = Optional.of(message);
                } else if (sent == Tab.Sent.BLOCKED) {
                    state = Tab.State.BLOCKED;
                    shownWorking = working;
                    answers.tabState(runId, state, working);
                }
            } catch (IOException | RuntimeException failed) {
                failed(failed, "The message could not be sent to " + kind.title(), false);
            }
        }

        /** What waited does not go: a folder to trust first is asked about, with it to go once it is. */
        private void failed(Exception failure, String otherwise, boolean focused) {
            Optional<TrustNeeded> needed = TrustNeeded.of(failure);
            Optional<String> waiting =
                    outbox.isEmpty() ? Optional.empty() : Optional.of(String.join("\n\n", List.copyOf(outbox)));
            outbox.clear();
            if (needed.isPresent()) {
                answers.tabUntrusted(runId, needed.get(), waiting, focused);
            } else {
                answers.tabFailed(runId, messageOf(failure, otherwise));
            }
        }

        /** The record of a tab that is gone is read once more, past the gap, for the end of its last answer. */
        private void awaitExport() throws InterruptedException {
            Exports done = exports.get(runId);
            if (!kind.exportsRecord() || done == null) {
                return;
            }
            synchronized (nap) {
                for (long left = done.left(exportGap); left > 0 && !ended; left = done.left(exportGap)) {
                    nap.wait(left / 1_000_000 + 1);
                }
            }
        }

        /** Reads the record, unless reading it costs an export that is not due; {@code last} asks for one all the same. */
        private void read(boolean last) {
            if (tab.awaitingThread()) return;
            if (!kind.exportsRecord()) {
                readNow();
                return;
            }
            Exports done = exports.computeIfAbsent(runId, _ -> new Exports());
            if (!done.running.tryLock()) {
                return;
            }
            try {
                if (done.past(exportGap) && (last || due(done))) {
                    exportedAt = changes;
                    done.start();
                    readNow();
                }
            } finally {
                done.running.unlock();
            }
        }

        /**
         * Whether an export may show something new: Herdr's counter moved since the last one, or the agent answers. A
         * record that says so for {@link #backstop} with nothing new, and Herdr not, was left by an agent that died.
         */
        private boolean due(Exports done) {
            boolean recent = System.nanoTime() - news < backstop.toNanos();
            return changes != exportedAt || working || answering && recent || done.past(backstop);
        }

        private void readNow() {
            try {
                if (record == null) {
                    if (session.isEmpty()) {
                        return;
                    }
                    record = tools.record(kind, folder, session.get(), tab.writable());
                }
                Optional<Conversation> changed = record.changed();
                if (changed.isPresent()) {
                    news = System.nanoTime();
                    active = news;
                    recordAnswers = changed.get().answering();
                    answering = recordAnswers;
                    refusal = changed.get().refusal();
                    answers.recorded(runId, changed.get());
                }
            } catch (IOException | RuntimeException unreadable) {
                // Read again at a later look: the agent may be writing it
            }
        }
    }
}
