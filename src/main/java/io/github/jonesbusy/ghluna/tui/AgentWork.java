package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentRun;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Runs the agent effects off the screen's thread: every one of them blocks, finding the agents as much as asking one.
 * The events of a run are grouped, so a fast answer redraws the screen a few times a second rather than once per word,
 * and each group carries the run's id. A stop asked before the agent finished starting stops it as soon as it has.
 */
final class AgentWork {

    /** How long events wait for others before they reach the screen. */
    static final Duration GROUPED = Duration.ofMillis(100);

    /** How often the screen is drawn again while a run says nothing, so the time it took moves on. */
    static final Duration TICK = Duration.ofSeconds(1);

    static final String NONE_INSTALLED = "No coding agent found on the PATH. gh-luna works with Claude Code (claude),"
            + " OpenCode (opencode) and pi (pi): install one and sign in to it, then press : again";

    /** The parts of the agent package used here: tests give fakes, never a real agent. */
    interface Tools {

        Optional<TerminalBackend> backend();

        boolean installed(AgentKind kind);

        AgentTrust.Inspection inspect(Path folder) throws IOException;

        void trust(AgentTrust.Inspection seen) throws IOException;

        /**
         * Starts the agent, in the conversation {@code session} when there is one, and returns once it runs;
         * {@code events} gets what it does, the last one ending it.
         */
        Runnable ask(AgentKind kind, Path folder, Optional<String> session, String prompt, Consumer<AgentEvent> events)
                throws IOException;

        /** Opens the conversation in the agent's own interface, and returns once it is there. */
        void open(AgentKind kind, Path folder, String session, String title) throws IOException;
    }

    /** Where the answers go: {@link GhLunaApp} hands each to the model on the screen's thread. */
    interface Answers {

        void found(long requestId, AgentLookup lookup);

        void trusted(long requestId, Optional<String> unsaved);

        void events(long runId, List<AgentEvent> events);

        void notStarted(long runId, String message);

        /** The conversation is open in the agent's own interface, or why it is not. */
        void opened(long runId, Optional<String> failure);

        /** Why no agent can start in this session, for the agents screen; empty when one can. */
        void checked(long requestId, Optional<String> refusal);

        /** Nothing new: the screen is drawn again for the time spent. */
        void tick();
    }

    private final Tools tools;
    private final Answers answers;
    private final Duration grouped;
    private final Duration tick;

    /** The runs started and not ended, by id. */
    private final Map<Long, Handle> handles = new ConcurrentHashMap<>();

    private final AtomicBoolean ticking = new AtomicBoolean();

    AgentWork(Tools tools, Answers answers) {
        this(tools, answers, GROUPED, TICK);
    }

    AgentWork(Tools tools, Answers answers, Duration grouped, Duration tick) {
        this.tools = tools;
        this.answers = answers;
        this.grouped = grouped;
        this.tick = tick;
    }

    /** The real agents: {@link Agents} is the only way one starts, and it checks the trust again just before. */
    static Tools of(Agents agents, AgentTrust trust) {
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
            public Runnable ask(
                    AgentKind kind, Path folder, Optional<String> session, String prompt, Consumer<AgentEvent> events)
                    throws IOException {
                AgentRun run = agents.ask(kind, folder, session, prompt, events);
                return run::stop;
            }

            @Override
            public void open(AgentKind kind, Path folder, String session, String title) throws IOException {
                agents.open(kind, folder, session, title);
            }
        };
    }

    void find(long requestId, Path folder) {
        background("gh-luna-agents", () -> answers.found(requestId, lookup(folder)));
    }

    void check(long requestId) {
        background("gh-luna-agents-check", () -> answers.checked(requestId, availability()));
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
            return AgentLookup.found(installed, tools.inspect(folder));
        } catch (UntrustedFolderException refused) {
            return AgentLookup.refused(refused.getMessage()
                    + ". No agent runs where git may not: trust the folder for git first (r on the overview asks)");
        } catch (IOException | RuntimeException unchecked) {
            return AgentLookup.refused(messageOf(unchecked, "This folder could not be checked for agents"));
        }
    }

    /** A trust that cannot be written still counts for this session: {@link AgentTrust} keeps it in memory first. */
    void trust(long requestId, AgentTrust.Inspection seen) {
        background("gh-luna-agent-trust", () -> {
            Optional<String> unsaved = Optional.empty();
            try {
                tools.trust(seen);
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
                failure = Optional.of(messageOf(failed, kind.title() + " could not be opened"));
            }
            answers.opened(runId, failure);
        });
    }

    void ask(long runId, AgentKind kind, Path folder, Optional<String> session, String prompt) {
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
                handle.started(tools.ask(kind, folder, session, prompt, group::add));
            } catch (IOException | RuntimeException failed) {
                handles.remove(runId);
                answers.notStarted(runId, messageOf(failed, kind.title() + " could not be started"));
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

    private void startTicking() {
        if (!ticking.compareAndSet(false, true)) {
            return;
        }
        background("gh-luna-agent-tick", () -> {
            try {
                while (!handles.isEmpty()) {
                    Thread.sleep(tick);
                    answers.tick();
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } finally {
                ticking.set(false);
                // A run started between the last look and the end of this loop needs the ticks too
                if (!handles.isEmpty()) {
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
}
