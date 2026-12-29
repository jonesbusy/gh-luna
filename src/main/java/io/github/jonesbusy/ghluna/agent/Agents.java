package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.process.Executables;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.io.File;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Finds the coding agents installed on this machine and asks them questions, read-only. gh-luna holds no key of a
 * model: each agent uses the account the user gave it. GitHub's token is never passed on.
 */
@Singleton
public class Agents {

    private static final Duration ANSWER_TIMEOUT = Duration.ofMinutes(15);
    private static final Duration VERSION_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration EXPORT_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration QUOTA_TIMEOUT = Duration.ofSeconds(8);

    private static final String UNLISTED =
            "Codex did not say which MCP servers it has, so they could not be turned off: update Codex, then ask again";

    /** The longest message sent to a tab, in characters: Herdr takes it as one argument. */
    static final int MAX_MESSAGE = 100_000;

    /** GitHub's tokens: no program started here gets them. */
    private static final Set<String> TOKENS =
            Set.of("GH_TOKEN", "GITHUB_TOKEN", "GH_ENTERPRISE_TOKEN", "GITHUB_ENTERPRISE_TOKEN");

    /**
     * Never passed to an agent either: a variable that would widen OpenCode's permissions, and what tells a Claude Code
     * started from another one that it belongs to it.
     */
    private static final Set<String> WITHHELD =
            Set.of("OPENCODE_PERMISSION", "CLAUDECODE", "CLAUDE_PID", "CLAUDE_CODE_ENTRYPOINT", "CLAUDE_CODE_EXECPATH");

    /**
     * The terminal's own variables too: with them, Herdr's integration in the user's agent would report the state of
     * this run as the state of gh-luna's own pane.
     */
    private static final List<String> WITHHELD_PREFIXES = List.of(
            "HERDR_",
            "HC_",
            "CLAUDE_CODE_SESSION",
            "CLAUDE_CODE_CHILD_",
            "CLAUDE_CODE_MESSAGING_",
            "CLAUDE_CODE_STARTER_");

    /** Fails, with a message for the user, for a folder agents may not run in. */
    @FunctionalInterface
    interface Trust {
        void require(Path folder) throws IOException;
    }

    private final Trust trust;
    private final Function<String, String> environment;
    private final boolean windows;
    private final Duration timeout;

    /** Variables set over the agent's own: tests point an agent at another account with them. */
    private final Map<String, String> extra;

    private final QuotaCache quotas = new QuotaCache(System::nanoTime);

    @Inject
    public Agents(AgentTrust trust) {
        this(trust::require, System::getenv, Executables.windows(), ANSWER_TIMEOUT, Map.of());
    }

    Agents(
            Trust trust,
            Function<String, String> environment,
            boolean windows,
            Duration timeout,
            Map<String, String> extra) {
        this.trust = trust;
        this.environment = environment;
        this.windows = windows;
        this.timeout = timeout;
        this.extra = Map.copyOf(extra);
    }

    /** The terminal backend gh-luna runs in; without one, {@link #ask} starts nothing. */
    public Optional<TerminalBackend> backend() {
        return TerminalBackend.detect(environment);
    }

    /** Where {@code kind} is installed. */
    public Optional<Path> find(AgentKind kind) {
        return Executables.onPath(kind.program(), environment.apply("PATH"), windows);
    }

    /** The first line of the agent's {@code --version}, empty when it does not answer. Blocking. */
    public Optional<String> version(AgentKind kind) {
        return find(kind).flatMap(program -> version(program, environment.apply("PATH")));
    }

    private Optional<String> version(Path program, String path) {
        List<String> lines = new ArrayList<>();
        // Beside the program, not in the current folder: that may be a clone with agent settings of its own
        Path folder = program.getParent();
        try {
            LiveCommand.Ending ending = LiveCommand.start(
                            new LiveCommand.Request(
                                    ofItsOwn(List.of(program.toString(), "--version"), path),
                                    folder,
                                    Map.of("PATH", path),
                                    Agents::withheld,
                                    "",
                                    VERSION_TIMEOUT),
                            lines::add)
                    .await();
            return ending.end() == LiveCommand.End.FINISHED && ending.exitCode() == 0
                    ? lines.stream()
                            .map(String::strip)
                            .filter(line -> !line.isEmpty())
                            .findFirst()
                    : Optional.empty();
        } catch (IOException cannotStart) {
            return Optional.empty();
        }
    }

    /**
     * The models {@code kind} offers, empty when it has no way to list them. No model is asked anything. Blocking.
     *
     * @param folder the clone on screen: nothing in it runs, nor is read
     * @throws IOException when the agent did not list them
     */
    public List<ModelChoice> models(AgentKind kind, Path folder) throws IOException {
        Optional<ModelListing> found = ModelListing.of(kind);
        if (found.isEmpty()) {
            return List.of();
        }
        ModelListing listing = found.get();
        String path = pathOutside(folder.toRealPath());
        Path program = program(kind, path);
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(listing.arguments());
        Map<String, String> variables = new HashMap<>(kind.environment());
        variables.put("PATH", path);
        variables.putAll(extra);
        StringBuilder output = new StringBuilder();
        // Beside the program, as for its version
        LiveCommand.Ending ending = LiveCommand.start(
                        new LiveCommand.Request(
                                ofItsOwn(command, path),
                                program.getParent(),
                                variables,
                                Agents::withheld,
                                listing.input(),
                                EXPORT_TIMEOUT),
                        line -> output.append(line).append('\n'))
                .await();
        List<ModelChoice> models = ending.end() == LiveCommand.End.FINISHED && ending.exitCode() == 0
                ? listing.parser().apply(output.toString())
                : List.of();
        if (models.isEmpty()) {
            throw new IOException(kind.title() + " did not list its models");
        }
        return models;
    }

    /**
     * What is left of the plan of {@code kind}, as its own command says it: no model is asked anything, and gh-luna
     * reads no credentials. One read a moment ago is given again. Blocking, for a few seconds at most.
     *
     * @param folder the clone on screen, if any: nothing in it runs, nor is read
     * @param fresh whether to ask again even so
     */
    public Quota quota(AgentKind kind, Optional<Path> folder, boolean fresh) {
        return QuotaRequest.of(kind)
                .map(request -> quotas.get(kind, fresh, () -> askQuota(kind, request, folder, QUOTA_TIMEOUT)))
                .orElseGet(Quota.ByProvider::new);
    }

    Quota askQuota(AgentKind kind, QuotaRequest request, Optional<Path> folder, Duration limit) {
        AtomicReference<Quota> answer = new AtomicReference<>();
        CompletableFuture<LiveCommand> running = new CompletableFuture<>();
        LiveCommand.Ending ending;
        try {
            String path = folder.isPresent()
                    ? pathOutside(folder.get().toRealPath())
                    : Optional.ofNullable(environment.apply("PATH")).orElse("");
            Path program = program(kind, path);
            List<String> command = new ArrayList<>(List.of(program.toString()));
            command.addAll(request.arguments());
            Map<String, String> variables = new HashMap<>(kind.environment());
            variables.put("PATH", path);
            variables.putAll(extra);
            // Beside the program, as for its version
            LiveCommand started = LiveCommand.start(
                    new LiveCommand.Request(
                            ofItsOwn(command, path),
                            program.getParent(),
                            variables,
                            Agents::withheld,
                            request.input(),
                            request.held(),
                            limit),
                    line -> request.read(line).ifPresent(read -> {
                        answer.compareAndSet(null, read);
                        running.thenAccept(LiveCommand::endInput);
                    }));
            running.complete(started);
            ending = started.await();
        } catch (IOException cannotStart) {
            return new Quota.Unread("the agent could not be started");
        }
        if (answer.get() != null) {
            return answer.get();
        }
        return ending.end() == LiveCommand.End.TIMED_OUT
                ? new Quota.Unread("no answer in time")
                : QuotaRequest.UNSUPPORTED;
    }

    /**
     * Asks {@code kind} a question about {@code folder}, which the user must have {@linkplain AgentTrust trusted}, and
     * returns once it started. {@code events} gets what it does,
     * on another thread and in order; the last one is {@link AgentEvent.Done} or {@link AgentEvent.Failed}.
     *
     * @param prompt the question with its context, passed on standard input: arguments show in the process list
     * @throws IOException when nothing was started, with a message for the user
     */
    public AgentRun ask(AgentKind kind, Path folder, String prompt, Consumer<AgentEvent> events) throws IOException {
        return ask(kind, Optional.empty(), folder, Optional.empty(), prompt, events);
    }

    /**
     * As {@link #ask(AgentKind, Path, String, Consumer)}, in the conversation {@code session} when there is one, which
     * started in the same folder. The read-only arguments are passed again: a conversation does not keep them.
     *
     * @param model the model to use, empty for the agent's own default
     */
    public AgentRun ask(
            AgentKind kind,
            Optional<ModelChoice> model,
            Path folder,
            Optional<String> session,
            String prompt,
            Consumer<AgentEvent> events)
            throws IOException {
        if (backend().isEmpty()) {
            throw new IOException(TerminalBackend.NEEDED);
        }
        if (prompt.isBlank()) {
            throw new IOException("There is no question to ask");
        }
        Path real = folder.toRealPath();
        trust.require(real);
        if (kind == AgentKind.COPILOT) {
            CopilotTrust.requireNothingToRun(real, RecordReader.copilotHome(environment));
        }
        String path = pathOutside(real);
        Path program = program(kind, path);
        List<String> command = new ArrayList<>();
        command.add(program.toString());
        command.addAll(kind.arguments());
        if (kind == AgentKind.HERMES) {
            if (model.isEmpty()) {
                String id = environment.apply("GH_LUNA_HERMES_MODEL");
                if (id != null && !id.isBlank()) {
                    model = ModelChoice.of(id, "");
                    if (model.isEmpty()) {
                        throw new IOException("Invalid model ID in GH_LUNA_HERMES_MODEL");
                    }
                }
            }
            String provider = environment.apply("GH_LUNA_HERMES_PROVIDER");
            if (provider != null && !provider.isBlank()) {
                command.add("--provider=" + provider);
            }
        }
        command.addAll(kind.choosing(model));
        if (session.isPresent()) {
            command.addAll(kind.resuming(session.get()));
        }
        Map<String, String> variables = new HashMap<>(kind.environment());
        variables.put("PATH", path);
        variables.putAll(extra);

        Transcript transcript = kind.transcript(session);
        CompletableFuture<AgentEvent> last = new CompletableFuture<>();
        // Keep Hermes away from clone-local settings while it loads the user's profile.
        Path workingDirectory = kind == AgentKind.HERMES ? program.getParent() : real;
        LiveCommand started;
        try {
            started = LiveCommand.start(
                    new LiveCommand.Request(
                            ofItsOwn(command, path), workingDirectory, variables, Agents::withheld, prompt, timeout),
                    line -> transcript.read(line, events));
        } catch (IOException cannotStart) {
            // The system's message holds the whole command
            throw new IOException(kind.title() + " could not be started", cannotStart);
        }
        Thread.startVirtualThread(() -> {
            AgentEvent end = transcript.end(kind, started.await());
            try {
                events.accept(end);
            } finally {
                last.complete(end);
            }
        });
        return new AgentRun(kind, started, last);
    }

    /**
     * In Herdr App, which has no tabs for gh-luna yet, and for an agent that reads hidden: the command that continues the conversation {@code session} in
     * the agent's own interface, which the user runs. Nothing starts.
     *
     * @throws IOException always, with the command in its message, or why there is none
     */
    public void open(AgentKind kind, Path folder, String session, String title) throws IOException {
        backend().orElseThrow(() -> new IOException(TerminalBackend.NEEDED));
        List<String> resuming = kind.resuming(session);
        String why = kind.readsInTab()
                ? "gh-luna opens a conversation in Herdr only for now"
                : "gh-luna opens no tab on a question to " + kind.title();
        throw new IOException(
                why + ". In a terminal in " + folder + ", run: " + kind.program() + " " + String.join(" ", resuming));
    }

    /**
     * Whether a conversation runs in a tab, in the agent's own interface: in Herdr. In Herdr App it runs hidden, and so
     * does a question to an agent that does not {@linkplain AgentKind#readsInTab read in a tab}.
     */
    public boolean tabs() {
        return backend().flatMap(TerminalBackend::tabs).isPresent();
    }

    /**
     * A conversation's tab: the agent's own interface in Herdr, read-only, beside gh-luna.
     *
     * @param session the conversation id, or the launch id while waiting for Codex
     * @param ready whether the agent takes a message now; otherwise it asks the user something first, in its tab
     */
    public record Opened(Tab tab, String session, boolean ready) {}

    /**
     * Opens a tab in Herdr with {@code kind}'s own interface on a conversation, read-only: a new one, or {@code session}
     * again, as the agent's resume option does. The folder must be {@linkplain AgentTrust trusted}. Blocking, for as long
     * as the agent starts.
     *
     * @param focus whether the tab takes the focus; otherwise the user stays in gh-luna
     * @throws IOException when it did not open, with a message for the user
     */
    public Opened openTab(AgentKind kind, Path folder, Optional<String> session, String title, boolean focus)
            throws IOException {
        return openTab(kind, Optional.empty(), folder, session, title, focus, Optional.empty());
    }

    /** As {@link #openTab(AgentKind, Path, Optional, String, boolean)}, with {@code model} rather than the default. */
    public Opened openTab(
            AgentKind kind,
            Optional<ModelChoice> model,
            Path folder,
            Optional<String> session,
            String title,
            boolean focus,
            Optional<AgentSubject> subject)
            throws IOException {
        Path real = folder.toRealPath();
        String path = pathOutside(real);
        trust.require(real);
        Terminal terminal = terminal(path);
        Path program = program(kind, path);
        if (kind.namesItsSessions()) {
            return openCodex(terminal, program, model, real, path, session, title, focus, subject);
        }
        String id = session.orElseGet(kind::newSession);
        List<String> arguments = new ArrayList<>(kind.interactive(id, session.isPresent()));
        arguments.addAll(kind.choosingInTab(model));
        Terminal.Started started = terminal.start(
                kind,
                real,
                id,
                arguments,
                title,
                tabEnvironment(kind, model, false, path),
                focus,
                subject.map(about -> PaneIdentity.question(about, real, kind, id)),
                Optional.empty());
        return new Opened(started.tab(), id, started.ready());
    }

    /** As {@link #openTab}, for Codex: the tab is named before its thread is known, so each one has a name of its own. */
    private Opened openCodex(
            Terminal terminal,
            Path program,
            Optional<ModelChoice> model,
            Path folder,
            String path,
            Optional<String> session,
            String title,
            boolean focus,
            Optional<AgentSubject> subject)
            throws IOException {
        if (session.isPresent()) {
            AgentKind.CODEX.resuming(session.get());
        }
        List<String> arguments =
                new ArrayList<>(CodexTab.arguments(folder, codexHome(), codexServers(program, folder, path), session));
        arguments.addAll(AgentKind.CODEX.choosingInTab(model));
        Map<String, String> variables = tabEnvironment(AgentKind.CODEX, model, false, path);
        String id = AgentKind.CODEX.newSession();
        var identity = subject.map(about -> PaneIdentity.question(about, folder, AgentKind.CODEX, id));
        Terminal.Started started =
                terminal.start(AgentKind.CODEX, folder, id, arguments, title, variables, focus, identity, session);
        Tab tab = terminal.shown(started.tab(), session);
        return new Opened(tab, tab.thread().orElse(id), !tab.awaitingThread());
    }

    private Path codexHome() {
        Path home = RecordReader.codexHome(environment);
        try {
            return home.toRealPath();
        } catch (IOException missing) {
            return home;
        }
    }

    /** The MCP servers Codex would start. Without the list, one could not be turned off, and no tab opens. */
    private List<String> codexServers(Path program, Path folder, String path) throws IOException {
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(CodexTab.listing(folder));
        Map<String, String> variables = new HashMap<>(extra);
        variables.put("PATH", path);
        StringBuilder answer = new StringBuilder();
        try {
            LiveCommand.Ending ending = LiveCommand.start(
                            new LiveCommand.Request(
                                    ofItsOwn(command, path), folder, variables, Agents::withheld, "", EXPORT_TIMEOUT),
                            line -> answer.append(line).append('\n'))
                    .await();
            if (ending.end() == LiveCommand.End.FINISHED && ending.exitCode() == 0) {
                return CodexTab.servers(answer.toString());
            }
        } catch (IOException unlisted) {
            throw new IOException(UNLISTED, unlisted);
        }
        throw new IOException(UNLISTED);
    }

    /**
     * Opens the tab of a write task in the workspace of its worktree, with the agent's normal tools: none of the
     * read-only restrictions, and GitHub's tokens blanked all the same.
     */
    Opened delegate(AgentTask task, Optional<ModelChoice> model) throws IOException {
        Path real = task.folder().toRealPath();
        if (!real.equals(task.folder())) {
            throw new IOException("Task folder changed");
        }
        trust.require(real);
        String path = pathOutside(real);
        AgentKind kind = task.kind();
        // Herdr starts it by its name: said here, a missing one opens no tab
        program(kind, path);
        Map<String, String> variables = tabEnvironment(kind, model, true, path);
        variables.remove("OPENCODE_PERMISSION");
        List<String> arguments = new ArrayList<>(kind.writable(task.session()));
        arguments.addAll(kind.choosingInTab(model));
        Terminal terminal = terminal(path);
        var identity = Optional.of(PaneIdentity.writable(task));
        Terminal.Started started = terminal.start(
                kind, real, task.session(), arguments, kind.title(), variables, false, identity, Optional.empty());
        if (kind.namesItsSessions()) {
            Tab tab = terminal.shown(started.tab(), Optional.empty());
            return new Opened(tab, tab.thread().orElse(task.session()), !tab.awaitingThread());
        }
        return new Opened(started.tab(), task.session(), started.ready());
    }

    /** The live conversations in this terminal session. */
    List<AgentTasks.Recovered> owned() throws IOException {
        return terminalBeside(Path.of("")).owned();
    }

    /** The live agents in this terminal session that are not gh-luna's. */
    List<ResumedAgent.Pane> unowned() throws IOException {
        return terminalBeside(Path.of("")).unowned();
    }

    /** Moves the focus to an agent that is not gh-luna's; false when it is gone. */
    boolean focus(ResumedAgent.Pane pane) throws IOException {
        return terminalBeside(Path.of("")).focus(pane);
    }

    /**
     * Sends {@code text} to the agent of {@code tab}, once, as {@linkplain TabMessage#plain text its interface takes for
     * no command}. The folder's trust is checked again first. Whether it arrived is for the agent's record to say.
     *
     * @throws IOException when it was not sent, with a message for the user
     */
    public Tab.Sent send(Tab tab, Path folder, String text) throws IOException {
        String message = TabMessage.plain(text);
        if (message.isEmpty()) {
            throw new IOException("There is no question to ask");
        }
        if (message.length() > MAX_MESSAGE) {
            throw new IOException("The question is too long to send: keep it under " + MAX_MESSAGE + " characters");
        }
        Path real = folder.toRealPath();
        if (tab.owner().isPresent()
                && !real.equals(PaneIdentity.decode(tab).identity().folder()))
            throw new IOException("Task folder changed");
        trust.require(real);
        return terminal(pathOutside(real)).prompt(tab, message);
    }

    // Following a tab, stopping its agent and closing it need no trust, and no folder: a pull that changed the agent
    // files, or a clone deleted since, must not leave an agent that cannot be stopped

    /** Check a pending Codex tab without blocking the watch while the user answers. */
    public Tab checkThread(Tab tab, Path folder) throws IOException {
        return terminalBeside(folder).shown(tab, tab.thread());
    }

    /** How the agent of {@code tab} stands, by Herdr. Not proof of a message's arrival nor of an answer's end. */
    public Tab.Look tabState(Tab tab, Path folder) throws IOException {
        return terminalBeside(folder).look(tab);
    }

    /** Stops the answer of the agent of {@code tab}, as Escape does in its interface. The conversation goes on. */
    public void stopTab(AgentKind kind, Tab tab, Path folder) throws IOException {
        terminalBeside(folder).stop(tab, kind);
    }

    /** Moves the focus to {@code tab}; false when it is gone. */
    public boolean focusTab(Tab tab, Path folder) throws IOException {
        return terminalBeside(folder).focus(tab);
    }

    /**
     * Closes {@code tab} and its agent, when it is still the pane gh-luna opened. The agent's own record stays. False
     * when it was gone already.
     */
    public boolean closeTab(Tab tab, Path folder) throws IOException {
        return terminalBeside(folder).close(tab);
    }

    /** Removes a worktree with its workspace in Herdr: {@link Terminal#removeWorktree}. */
    Terminal.Removal removeWorktree(Path checkout, boolean force) throws IOException {
        return terminalBeside(checkout).removeWorktree(checkout, force);
    }

    /** Closes the workspace Herdr still has open on a worktree that is gone. Nothing outside Herdr. */
    public void closeWorkspace(Path checkout) throws IOException {
        if (tabs()) {
            terminalBeside(checkout).closeWorkspace(checkout);
        }
    }

    /** The reader of the agent's own record of the conversation {@code session} in {@code folder}. */
    public RecordReader record(AgentKind kind, Path folder, String session) throws IOException {
        return record(kind, folder, session, false);
    }

    public RecordReader record(AgentKind kind, Path folder, String session, boolean write) throws IOException {
        Path real = folder.toRealPath();
        kind.resuming(session);
        return new RecordReader(kind, real, session, environment, () -> exportRecord(kind, real, session), write);
    }

    /**
     * OpenCode's record, from its own command, run as the agent is: in the folder, without the repository's own
     * configuration nor GitHub's token. Empty while OpenCode has none. The folder's trust is not read again for it: it
     * runs every few seconds, and only reads.
     */
    private Optional<String> exportRecord(AgentKind kind, Path folder, String session) throws IOException {
        String path = pathOutside(folder);
        Path program = program(kind, path);
        List<String> command = List.of(
                program.toString(),
                "session",
                "export",
                "--standalone",
                kind.resuming(session).getLast());
        Map<String, String> variables = new HashMap<>(kind.environment());
        variables.put("PATH", path);
        variables.putAll(extra);
        StringBuilder text = new StringBuilder();
        LiveCommand.Ending ending;
        try {
            LiveCommand started = LiveCommand.start(
                    new LiveCommand.Request(
                            ofItsOwn(command, path), folder, variables, Agents::withheld, "", EXPORT_TIMEOUT),
                    line -> {
                        if (text.length() + line.length() > RecordReader.MAX_BYTES * 2L) {
                            throw new IllegalStateException("too long");
                        }
                        text.append(line).append('\n');
                    });
            ending = started.await();
        } catch (IOException cannotStart) {
            throw new IOException(kind.title() + "'s record could not be read", cannotStart);
        }
        return switch (ending.end()) {
            case FINISHED -> ending.exitCode() == 0 ? Optional.of(text.toString()) : Optional.empty();
            case BROKEN -> throw new IOException(kind.title() + "'s record is too long to read");
            case STOPPED, TIMED_OUT -> throw new IOException(kind.title() + "'s record could not be read in time");
        };
    }

    /**
     * The variables of a tab's shell, over those of Herdr's server, which gh-luna does not choose: GitHub's tokens and
     * what would widen OpenCode's permissions are blanked, and the agent's own restrictions set unless it may write.
     */
    private Map<String, String> tabEnvironment(
            AgentKind kind, Optional<ModelChoice> model, boolean write, String path) {
        Map<String, String> variables = new HashMap<>();
        TOKENS.forEach(token -> variables.put(token, ""));
        variables.put("OPENCODE_PERMISSION", "");
        variables.put("CLAUDECODE", "");
        if (kind == AgentKind.CODEX) {
            // Its record is read from there: Herdr's server may have another one, or none
            variables.put(
                    "CODEX_HOME",
                    Optional.ofNullable(environment.apply("CODEX_HOME")).orElse(""));
        }
        if (kind == AgentKind.COPILOT) {
            // As for Codex
            variables.put("COPILOT_HOME", RecordReader.copilotHome(environment).toString());
        }
        variables.putAll(kind.environment(model, write));
        variables.put("PATH", path);
        variables.putAll(extra);
        return variables;
    }

    private Terminal terminal(String path) throws IOException {
        TerminalBackend backend = backend().orElseThrow(() -> new IOException(TerminalBackend.NEEDED));
        return backend.tabs()
                .orElseThrow(() -> new IOException("gh-luna opens a conversation in a tab in Herdr only for now"))
                .connect(path, windows, environment);
    }

    /** Resolve the terminal outside the clone even if the clone has since disappeared. */
    private Terminal terminalBeside(Path folder) throws IOException {
        Path known;
        try {
            known = folder.toRealPath();
        } catch (IOException gone) {
            known = folder.toAbsolutePath().normalize();
        }
        return terminal(pathOutside(known));
    }

    /**
     * {@code command} in a terminal session of its own, by {@code setsid}, or by perl where there is none (macOS). Herdr
     * names a pane after the agent it finds in the foreground process group: an agent started in gh-luna's group would
     * turn gh-luna's own pane into that agent's, and it stays so once the agent ended. Both replace themselves with the
     * command, so its process is the one to stop. Without either, and on Windows, the command is left as it is.
     */
    private List<String> ofItsOwn(List<String> command, String path) {
        if (windows) {
            return command;
        }
        List<String> own = new ArrayList<>();
        Optional<Path> setsid = Executables.onPath("setsid", path, false);
        Optional<Path> perl = Executables.onPath("perl", path, false);
        if (setsid.isPresent()) {
            own.add(setsid.get().toString());
        } else if (perl.isPresent()) {
            own.addAll(List.of(
                    perl.get().toString(), "-MPOSIX", "-e", "POSIX::setsid(); exec { $ARGV[0] } @ARGV or exit 127"));
        }
        own.addAll(command);
        return own;
    }

    /** The program of {@code kind} on {@code path}, which holds nothing of the repository. */
    private Path program(AgentKind kind, String path) throws IOException {
        Path program = Executables.onPath(kind.program(), path, windows)
                .orElseThrow(() -> new IOException(
                        find(kind).isPresent()
                                ? kind.title() + " was found only inside this repository, where gh-luna runs nothing"
                                : kind.title() + " is not installed: no " + kind.program() + (windows ? ".exe" : "")
                                        + " on the PATH"));
        AgentVersion.require(kind, version(program, path));
        return program;
    }

    /** Whether {@code variable} may hold a token of GitHub. */
    static boolean token(String variable) {
        return TOKENS.contains(variable.toUpperCase(Locale.ROOT));
    }

    static boolean withheld(String variable) {
        String name = variable.toUpperCase(Locale.ROOT);
        return token(name)
                || WITHHELD.contains(name)
                || WITHHELD_PREFIXES.stream().anyMatch(name::startsWith);
    }

    /**
     * The {@code PATH} without its relative folders and those inside {@code folder}: neither the agent nor the programs
     * it starts, such as git, may come from the repository it reads.
     */
    String pathOutside(Path folder) {
        String separator = windows ? ";" : File.pathSeparator;
        return Arrays.stream(Optional.ofNullable(environment.apply("PATH"))
                        .orElse("")
                        .split(separator))
                .filter(entry -> outside(entry.strip(), folder))
                .collect(Collectors.joining(separator));
    }

    private static boolean outside(String entry, Path folder) {
        try {
            Path path = Path.of(entry.replace("\"", ""));
            if (entry.isEmpty() || !path.isAbsolute() || path.normalize().startsWith(folder)) {
                return false;
            }
            return !path.toRealPath().startsWith(folder);
        } catch (InvalidPathException unusable) {
            return false;
        } catch (IOException missing) {
            // Not there now, and not inside the folder by its name
            return true;
        }
    }
}
