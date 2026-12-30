package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.agent.Tab.Sent;
import io.github.jonesbusy.ghluna.agent.Tab.State;
import io.github.jonesbusy.ghluna.process.Executables;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * The tabs of conversations in the Herdr gh-luna runs in, through Herdr's own command: open one beside gh-luna, send it
 * a message, ask how its agent stands, move the focus to it, close it. A write task gets a workspace of its own, on its
 * worktree. A tab is known by what Herdr answered when it was
 * opened ({@link Tab}), never by its place or its label.
 */
final class Herdr implements Terminal {
    static Herdr connect(String path, boolean windows, Function<String, String> environment) throws IOException {
        Path program = Executables.onPath("herdr", path, windows)
                .orElseThrow(() -> new IOException("Herdr's command was not found: no herdr on the PATH"));
        return new Herdr(program, Optional.ofNullable(environment.apply("HERDR_WORKSPACE_ID")), ANSWER, READY);
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration ANSWER = Duration.ofSeconds(10);

    /** How long Herdr itself waits for the agent, and a little more for its answer. */
    private static final Duration READY = Duration.ofSeconds(30);

    /** How long a new tab's shell may take to start, and how often it is tried meanwhile. */
    private static final Duration SHELL = Duration.ofSeconds(15);

    private static final Duration SHELL_LOOK = Duration.ofMillis(200);

    /** How long Herdr may take to open or remove a worktree: git reads or deletes all of its files. */
    private static final Duration WORKTREE = Duration.ofMinutes(2);

    /** The name of a tab without an agent, only used here. */
    private static final String FIRST_TAB = "luna-first";

    private static final Set<String> ACTIVE = Set.of("working", "blocked");

    private static final Set<String> STATUSES = Set.of("working", "idle", "blocked", "done");

    private static final Tab.Look GONE = new Tab.Look(State.GONE, false, 0);

    private final Path program;
    private final Optional<String> workspace;
    private final Duration answer;
    private final Duration ready;

    /**
     * @param workspace the workspace of gh-luna's own pane, where the tabs open
     * @param answer how long Herdr may take to answer
     * @param ready how long Herdr waits for a new agent
     */
    Herdr(Path program, Optional<String> workspace, Duration answer, Duration ready) {
        this.program = program;
        this.workspace = workspace.filter(id -> !id.isBlank());
        this.answer = answer;
        this.ready = ready;
    }

    /** The refusals of a message that do not say whether it was typed. */
    private static final Set<String> UNCERTAIN =
            Set.of("unknown", "timeout", "agent_prompt_stalled", "internal_error", "invalid_response");

    /** The command started, and gave no answer: what it was asked may have been done. */
    private static final class Unanswered extends IOException {
        private static final long serialVersionUID = 1L;

        Unanswered() {
            super("Herdr did not answer in time");
        }
    }

    /** What Herdr answered: its result, or the code and the message of its refusal. */
    private record Answer(JsonNode result, String code, String message) {

        boolean ok() {
            return code.isEmpty();
        }
    }

    /**
     * Opens a tab in {@code folder} and starts the agent in it, for {@code session}, with {@code arguments}. When an agent
     * of that session runs already, that one is the conversation's tab and nothing new opens.
     *
     * @param environment variables of the tab's shell, set over those of Herdr's server
     * @param focus whether the tab takes the focus; otherwise the user stays in gh-luna
     * @param resume the thread Codex is asked to show, kept with {@code owner} until it does
     */
    @Override
    public Started start(
            AgentKind kind,
            Path folder,
            String session,
            List<String> arguments,
            String title,
            Map<String, String> environment,
            boolean focus,
            Optional<PaneIdentity> owner,
            Optional<String> resume)
            throws IOException {
        String name = name(kind, session);
        Optional<Started> running = running(name);
        if (running.isPresent()) {
            if (owner.isPresent()) throw new IOException("An agent already uses this name");
            if (focus) {
                focus(running.get().tab());
            }
            return running.get();
        }

        Optional<Checkout> checkout = Optional.empty();
        if (owner.filter(PaneIdentity::write).isPresent()) {
            checkout = Optional.of(openWorktree(owner.get().task()));
        }
        Tab tab;
        try {
            tab = openTab(
                    checkout.map(Checkout::workspace).or(() -> workspace), folder, name, title, environment, focus);
            if (owner.isPresent()) {
                // Only the token says it is pending: shown() waits for a tab that is not flagged itself
                tab = mark(kind.namesItsSessions() ? tab.awaiting(resume) : tab, owner.get());
                verifyPane(tab, folder);
            }
        } finally {
            // Its shell may have GitHub's tokens, so no agent starts there. The last tab closes its workspace
            checkout.flatMap(Checkout::first).ifPresent(this::closeQuietly);
        }
        try {
            return startIn(tab, kind, folder, arguments);
        } catch (IOException failed) {
            // The pane of a write task stays for the user to inspect
            if (owner.isEmpty()) {
                closeQuietly(tab);
            }
            throw failed;
        }
    }

    private Tab openTab(
            Optional<String> in, Path folder, String name, String title, Map<String, String> environment, boolean focus)
            throws IOException {
        List<String> create = new ArrayList<>(List.of("tab", "create"));
        in.ifPresent(id -> create.addAll(List.of("--workspace", id)));
        create.addAll(List.of("--cwd", folder.toString(), "--label", title, focus ? "--focus" : "--no-focus"));
        environment.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(variable -> create.addAll(List.of("--env", variable.getKey() + "=" + variable.getValue())));
        Answer created = run(answer, folder, create);
        if (!created.ok()) {
            throw refused(created);
        }
        try {
            return rootPane(created, name);
        } catch (IllegalArgumentException unnamed) {
            throw new IOException("Herdr opened a tab but did not name its pane: update Herdr");
        }
    }

    private static Tab rootPane(Answer opened, String name) {
        JsonNode root = opened.result().path("root_pane");
        return new Tab(root.path("pane_id").asText(""), root.path("terminal_id").asText(""), name);
    }

    /**
     * The workspace of a task's worktree.
     *
     * @param first the tab Herdr opened with it, which cannot be given variables; empty when the workspace was open
     *     already, and its tabs are the user's
     */
    private record Checkout(String workspace, Optional<Tab> first) {}

    /**
     * Opens the worktree of {@code task} as a workspace of its repository, named after the task, without the focus. When
     * the clone has no workspace, Herdr opens one for it too: it is the user's from then on.
     */
    private Checkout openWorktree(AgentTask task) throws IOException {
        Answer opened = run(
                WORKTREE,
                anywhere(),
                List.of(
                        "worktree",
                        "open",
                        "--cwd",
                        task.source().toString(),
                        "--path",
                        task.folder().toString(),
                        "--label",
                        task.repo().name() + " " + task.label(),
                        "--no-focus"));
        if (!opened.ok()) {
            throw refused(opened);
        }
        JsonNode space = opened.result().path("workspace");
        Optional<Tab> first = Optional.empty();
        try {
            if (!opened.result().path("already_open").asBoolean(true)) {
                first = Optional.of(rootPane(opened, FIRST_TAB));
            }
            if (isOn(space, task.folder())) {
                return new Checkout(Tab.id(space.path("workspace_id").asText("")), first);
            }
        } catch (IllegalArgumentException unnamed) {
            // Said below, as for another folder
        }
        first.ifPresent(this::closeQuietly);
        throw new IOException("Herdr did not open a workspace on " + task.folder() + ": check its version with !");
    }

    /** Whether {@code space} is the workspace of the linked worktree {@code checkout}: ids are given again, so by folder. */
    private static boolean isOn(JsonNode space, Path checkout) {
        JsonNode worktree = space.path("worktree");
        return worktree.path("is_linked_worktree").asBoolean(false)
                && checkout.toString().equals(worktree.path("checkout_path").asText(""));
    }

    /** The one workspace open on {@code checkout}. */
    private Optional<JsonNode> workspaceOn(Path checkout) throws IOException {
        Answer listed = ask(List.of("workspace", "list"));
        if (!listed.ok()) {
            throw refused(listed);
        }
        List<JsonNode> found = new ArrayList<>();
        for (JsonNode space : listed.result().path("workspaces")) {
            if (isOn(space, checkout)) {
                found.add(space);
            }
        }
        // Before 0.9.2, Herdr could take the clone's own workspace for that of its worktree
        if (found.size() > 1) {
            throw new IOException("Herdr has several workspaces on " + checkout + ": close one there first");
        }
        return found.stream().findFirst();
    }

    private String idToClose(JsonNode space) throws IOException {
        String id;
        try {
            id = Tab.id(space.path("workspace_id").asText(""));
        } catch (IllegalArgumentException unnamed) {
            throw new IOException("Herdr did not name its workspace: update Herdr");
        }
        if (workspace.filter(id::equals).isPresent()) {
            throw new IOException("gh-luna runs in the Herdr workspace of this worktree");
        }
        return id;
    }

    @Override
    public Removal removeWorktree(Path checkout, boolean force) throws IOException {
        Optional<JsonNode> space = workspaceOn(checkout);
        if (space.isEmpty()) {
            return Removal.NOT_OPEN;
        }
        String id = idToClose(space.get());
        if (ACTIVE.contains(space.get().path("agent_status").asText(""))) {
            throw new IOException("An agent is active in the Herdr workspace of this worktree, or needs you");
        }
        List<String> remove = new ArrayList<>(List.of("worktree", "remove", "--workspace", id));
        if (force) {
            remove.add("--force");
        }
        Answer removed = run(WORKTREE, anywhere(), remove);
        if (removed.ok()) {
            return Removal.REMOVED;
        }
        if (!force && removed.code().equals("dirty_worktree_requires_force")) {
            return Removal.DIRTY;
        }
        throw refused(removed);
    }

    @Override
    public void closeWorkspace(Path checkout) throws IOException {
        Optional<JsonNode> space = workspaceOn(checkout);
        if (space.isEmpty()) {
            return;
        }
        Answer closed = ask(List.of("workspace", "close", idToClose(space.get())));
        if (!closed.ok() && !closed.code().equals("workspace_not_found")) {
            throw refused(closed);
        }
    }

    // Herdr silently cuts values at 80 characters. One of the 16 tokens holds the encoded length.
    private static final int CHUNK = 80;
    private static final int LIMIT = 15 * CHUNK;

    private Tab mark(Tab tab, PaneIdentity identity) throws IOException {
        String token = identity.encode(tab);
        if (token.length() > LIMIT) throw new IOException("Task identity too long for Herdr");
        List<String> command = new ArrayList<>(List.of(
                "pane",
                "report-metadata",
                tab.pane(),
                "--source",
                "custom:gh-luna",
                "--token",
                "luna=" + token.length()));
        for (int i = 0; i < token.length(); i += CHUNK) {
            command.addAll(List.of(
                    "--token", "luna" + (i / CHUNK) + "=" + token.substring(i, Math.min(i + CHUNK, token.length()))));
        }
        Answer marked = ask(command);
        if (!marked.ok()) throw refused(marked);
        return new Tab(tab.pane(), tab.terminal(), tab.name(), Optional.of(token), tab.thread());
    }

    private static String token(JsonNode pane) {
        JsonNode tokens = pane.path("tokens");
        int length = tokens.path("luna").asInt(0);
        if (length <= 0 || length > LIMIT) return "";
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < length; i += CHUNK)
            value.append(tokens.path("luna" + (i / CHUNK)).asText(""));
        return value.length() == length ? value.toString() : "";
    }

    /** Starts the agent in the pane of {@code tab}, once its shell takes a command. */
    private Started startIn(Tab tab, AgentKind kind, Path folder, List<String> arguments) throws IOException {
        List<String> start = new ArrayList<>(List.of("agent", "start", tab.name(), "--kind", kind.program()));
        start.addAll(List.of("--pane", tab.pane(), "--timeout", String.valueOf(ready.toMillis()), "--"));
        start.addAll(arguments);
        Answer started;
        try {
            started = launch(tab, folder, start);
        } catch (Unanswered timeout) {
            return afterTimeout(tab, kind)
                    .orElseThrow(
                            () -> tab.writable() ? startupFailure(tab, kind, folder, timeout.getMessage()) : timeout);
        }
        if (started.ok()) {
            return new Started(tab, true);
        }
        // Not ready is open all the same: the agent asks something first, such as whether to trust the folder
        if (started.code().equals("agent_not_ready") || started.code().equals("agent_blocked")) {
            return new Started(tab, false);
        }
        if (started.code().equals("timeout") || started.code().equals("agent_start_failed")) {
            Optional<Started> live = afterTimeout(tab, kind);
            if (live.isPresent()) return live.get();
        }
        if (tab.owner().isPresent()) {
            throw startupFailure(tab, kind, folder, started.message());
        }
        throw new IOException(kind.title() + " did not start in its Herdr tab: " + started.message());
    }

    private static IOException startupFailure(Tab tab, AgentKind kind, Path folder, String reason) {
        String hint = tab.writable() ? " Check for a startup prompt or a stalled MCP server." : "";
        return new IOException(kind.title() + " startup failed. No message sent. Inspect Herdr pane " + tab.pane() + "."
                + hint + " " + reason + " (" + folder + ")");
    }

    /** The expected agent may be waiting at a dialog or have become ready since the timeout. */
    private Optional<Started> afterTimeout(Tab tab, AgentKind kind) throws IOException {
        Answer found = agent(tab.name());
        JsonNode live = found.result().path("agent");
        if (!found.ok()
                || !samePane(tab, live)
                || !kind.program().equalsIgnoreCase(live.path("agent").asText())) return Optional.empty();
        verifyOwner(tab, live);
        if (!STATUSES.contains(live.path("agent_status").asText(""))
                && !live.path("launch_pending").asBoolean()) {
            return Optional.empty();
        }
        return Optional.of(new Started(tab, state(live) == State.READY));
    }

    private Answer launch(Tab tab, Path folder, List<String> start) throws IOException {
        Answer started = run(ready.plus(answer), folder, start);
        // Refused before anything was typed: the tab's shell is still running its startup files
        long deadline = System.nanoTime() + SHELL.toNanos();
        while (started.code().equals("agent_pane_busy") && System.nanoTime() < deadline) {
            try {
                Thread.sleep(SHELL_LOOK);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
            verifyPane(tab, folder);
            started = run(ready.plus(answer), folder, start);
        }
        return started;
    }

    @Override
    public List<AgentTasks.Recovered> owned() throws IOException {
        List<AgentTasks.Recovered> owned = new ArrayList<>();
        for (JsonNode agent : listed()) {
            owned(agent).ifPresent(owned::add);
        }
        return List.copyOf(owned);
    }

    private JsonNode listed() throws IOException {
        Answer found = ask(List.of("agent", "list"));
        if (!found.ok()) throw refused(found);
        JsonNode agents = found.result().path("agents");
        if (!agents.isArray()) throw new IOException("Herdr did not list its agents. Check its version with !");
        return agents;
    }

    private static Optional<AgentTasks.Recovered> owned(JsonNode agent) {
        String token = token(agent);
        if (token.isEmpty() || agent.path("agent").asText("").isEmpty()) return Optional.empty();
        try {
            Tab tab = new Tab(
                    agent.path("pane_id").asText(""),
                    agent.path("terminal_id").asText(""),
                    agent.path("name").asText(""),
                    Optional.of(token));
            var bound = PaneIdentity.decode(tab);
            tab = bound.tab();
            if (showsAnother(tab, agent)) return Optional.empty();
            var identity = bound.identity();
            return Optional.of(new AgentTasks.Recovered(identity.task(), identity.write(), tab, look(tab, agent)));
        } catch (IllegalArgumentException | IOException unknown) {
            // A partial identity or unknown state is never enough to take control.
            return Optional.empty();
        }
    }

    @Override
    public List<ResumedAgent.Pane> unowned() throws IOException {
        List<ResumedAgent.Pane> unowned = new ArrayList<>();
        for (JsonNode agent : listed()) {
            Optional<AgentKind> kind = Arrays.stream(AgentKind.values())
                    .filter(each ->
                            each.program().equalsIgnoreCase(agent.path("agent").asText("")))
                    .findFirst();
            if (kind.isEmpty() || owned(agent).isPresent()) continue;
            String folder = agent.path("foreground_cwd").asText("");
            try {
                unowned.add(new ResumedAgent.Pane(
                        kind.get(),
                        agent.path("pane_id").asText(""),
                        agent.path("terminal_id").asText(""),
                        Path.of(folder.isEmpty() ? agent.path("cwd").asText("") : folder),
                        agent.path("terminal_title_stripped").asText(title(agent)),
                        new Tab.Look(
                                state(agent),
                                agent.path("agent_status").asText().equals("working"),
                                agent.path("state_change_seq").asLong(0))));
            } catch (IllegalArgumentException unnamed) {
                // Without its ids or its folder, there is nothing to go to
            }
        }
        return List.copyOf(unowned);
    }

    @Override
    public boolean focus(ResumedAgent.Pane pane) throws IOException {
        Answer found = agent(pane.id());
        if (found.ok()
                && !pane.terminal()
                        .equals(found.result().path("agent").path("terminal_id").asText(""))) {
            return false;
        }
        Answer focused = found.ok() ? ask(List.of("agent", "focus", pane.id())) : found;
        if (focused.ok()) {
            return true;
        }
        if (focused.code().equals("agent_not_found")) {
            return false;
        }
        throw refused(focused);
    }

    private static void verifyOwner(Tab tab, JsonNode pane) throws IOException {
        if (tab.owner().isEmpty()) {
            return;
        }
        if (!tab.owner().get().equals(token(pane)) && completed(tab, pane).isEmpty()
                || !tab.pane().equals(pane.path("pane_id").asText(""))
                || !tab.terminal().equals(pane.path("terminal_id").asText(""))) {
            throw new IOException("Cannot verify ownership of Herdr pane " + tab.pane());
        }
    }

    /**
     * The thread {@code pane} was already marked with while {@code tab} still awaits it: Herdr took the update, but
     * gh-luna failed before it could adopt it, or another gh-luna made it.
     */
    private static Optional<String> completed(Tab tab, JsonNode pane) {
        String token = token(pane);
        if (!tab.awaitingThread() || tab.owner().isEmpty() || token.isEmpty()) {
            return Optional.empty();
        }
        try {
            var before = PaneIdentity.decode(tab);
            var after = PaneIdentity.decode(new Tab(tab.pane(), tab.terminal(), tab.name(), Optional.of(token)));
            if (after.tab().awaitingThread() || !after.identity().equals(before.identity())) {
                return Optional.empty();
            }
            return after.tab()
                    .thread()
                    .filter(shown ->
                            tab.thread().isEmpty() || tab.thread().get().equals(shown));
        } catch (IllegalArgumentException | IOException another) {
            return Optional.empty();
        }
    }

    private void verifyPane(Tab tab, Path folder) throws IOException {
        if (tab.owner().isEmpty()) return;
        Answer found = ask(List.of("pane", "get", tab.pane()));
        if (!found.ok()) throw refused(found);
        JsonNode pane = found.result().path("pane");
        verifyOwner(tab, pane);
        if (!folder.toString().equals(pane.path("cwd").asText(""))
                || !folder.toString().equals(pane.path("foreground_cwd").asText(folder.toString())))
            throw new IOException("Herdr pane " + tab.pane() + " did not open in " + folder);
    }

    private Answer agent(String name) throws IOException {
        return ask(List.of("agent", "get", name));
    }

    /** The agent named {@code name}, when it runs. */
    private Optional<Started> running(String name) throws IOException {
        Answer found = agent(name);
        if (!found.ok()) {
            if (found.code().equals("agent_not_found")) {
                return Optional.empty();
            }
            throw refused(found);
        }
        JsonNode agent = found.result().path("agent");
        if (agent.path("agent").asText("").isEmpty()) {
            return Optional.empty();
        }
        try {
            Tab tab = new Tab(
                    agent.path("pane_id").asText(""), agent.path("terminal_id").asText(""), name);
            return Optional.of(new Started(tab, state(agent) == State.READY));
        } catch (IllegalArgumentException unnamed) {
            return Optional.empty();
        }
    }

    /** How the agent of {@code tab} stands. A pane that is not the one opened, though its id is, counts as gone. */
    @Override
    public Tab.Look look(Tab tab) throws IOException {
        Answer found = agent(tab.name());
        if (!found.ok()) {
            if (found.code().equals("agent_not_found")) {
                return GONE;
            }
            throw refused(found);
        }
        JsonNode agent = found.result().path("agent");
        if (!agent.isObject()) throw new IOException("Herdr did not report the agent state");
        if (!samePane(tab, agent) || agent.path("agent").asText("").isEmpty() || showsAnother(tab, agent)) {
            return GONE;
        }
        return look(tab, agent);
    }

    private static Tab.Look look(Tab tab, JsonNode agent) throws IOException {
        if (tab.owner().isPresent()) {
            verifyOwner(tab, agent);
            if (!tab.awaitingThread()
                    && tab.thread().isPresent()
                    && !CodexTab.shows(title(agent), tab.thread().get()))
                throw new IOException("Cannot verify Codex thread");
            var identity = PaneIdentity.decode(tab).identity();
            String program = identity.task().kind().program();
            if (!program.equalsIgnoreCase(agent.path("agent").asText(""))) {
                throw new IOException("Agent changed in Herdr");
            }
            boolean known = STATUSES.contains(agent.path("agent_status").asText(""));
            if (!known && !agent.path("launch_pending").asBoolean()) {
                throw new IOException("Unknown Herdr agent state");
            }
        }
        return new Tab.Look(
                tab.awaitingThread() ? State.BLOCKED : state(agent),
                agent.path("agent_status").asText().equals("working"),
                agent.path("state_change_seq").asLong(0));
    }

    private static boolean showsAnother(Tab tab, JsonNode agent) {
        return tab.thread()
                .filter(thread -> CodexTab.showsAnother(title(agent), thread))
                .isPresent();
    }

    /**
     * Whether the user moved {@code tab} to a conversation of theirs, asked right before acting on it: gh-luna must not
     * write to that one, stop it nor close it.
     */
    private boolean moved(Tab tab) throws IOException {
        if (tab.thread().isEmpty()) {
            return false;
        }
        Answer found = agent(tab.name());
        return found.ok() && showsAnother(tab, found.result().path("agent"));
    }

    private static String title(JsonNode agent) {
        return agent.path("terminal_title").asText("");
    }

    /** Herdr can report Codex ready on a menu. Only its title identifies the conversation. */
    @Override
    public Tab shown(Tab tab, Optional<String> session) throws IOException {
        Tab pending = tab.awaiting(session);
        boolean confirmed = false;
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (true) {
            Answer found = agent(tab.name());
            if (!found.ok()) {
                if (!tab.awaitingThread() && found.code().equals("agent_not_found")) closeQuietly(tab);
                throw new IOException(
                        "Codex opened no conversation in its Herdr tab. Run codex in a terminal to check startup");
            }
            JsonNode agent = found.result().path("agent");
            verifyOwner(pending, agent);
            Optional<String> expected = completed(pending, agent).or(() -> session);
            if (!samePane(pending, agent)
                    || !"codex".equalsIgnoreCase(agent.path("agent").asText())
                    || showsAnother(tab.awaiting(expected), agent)) {
                throw new IOException("Codex tab changed during startup");
            }
            String title = title(agent);
            Optional<String> thread =
                    expected.isPresent() ? expected.filter(id -> CodexTab.shows(title, id)) : CodexTab.thread(title);
            if (thread.isPresent()) {
                Tab shown = tab.showing(thread.get());
                if (tab.owner().isEmpty()) return shown;
                PaneIdentity identity = PaneIdentity.decode(pending).identity();
                verifyPane(pending, identity.folder());
                if (identity.write()) identity.verifyCheckout(identity.folder());
                Tab marked = mark(shown, identity);
                verifyPane(marked, identity.folder());
                return marked;
            }
            if (tab.awaitingThread()) return pending;
            String screen = screen(tab);
            if (!confirmed && CodexTab.asksToOpenRestricted(screen)) {
                confirmed = true;
                keys(tab, List.of("enter"));
            } else if (state(agent) == State.BLOCKED
                    || screen.contains("Trust and continue")
                    || System.nanoTime() >= deadline) {
                return pending;
            }
            try {
                Thread.sleep(SHELL_LOOK);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Interrupted while waiting for Codex", interrupted);
            }
        }
    }

    private static boolean samePane(Tab tab, JsonNode agent) {
        return tab.pane().equals(agent.path("pane_id").asText(""))
                && tab.terminal().equals(agent.path("terminal_id").asText(""));
    }

    private void closeQuietly(Tab tab) {
        try {
            close(tab);
        } catch (IOException leftOpen) {
            // The reason it did not start matters more than the tab left behind
        }
    }

    /** What the pane of {@code tab} shows, as text; empty when Herdr does not say. */
    private String screen(Tab tab) throws IOException {
        Output read = output(answer, anywhere(), List.of("pane", "read", tab.pane()));
        return read.exitCode() == 0 ? read.text() : "";
    }

    private static State state(JsonNode agent) {
        String status = agent.path("agent_status").asText();
        if (status.equals("blocked")) return State.BLOCKED;
        // Herdr also accepts steering while an agent is working.
        if (!status.equals("working") && !agent.path("interactive_ready").asBoolean(true)) return State.BLOCKED;
        return agent.path("launch_pending").asBoolean(false) ? State.STARTING : State.READY;
    }

    /**
     * Types {@code text} into the agent of {@code tab} and submits it, once. Whether it arrived is for the agent's record
     * to say: Herdr may call a message stalled that the agent took.
     */
    @Override
    public Sent prompt(Tab tab, String text) throws IOException {
        if (tab.awaitingThread()) return Sent.BLOCKED;
        if (tab.owner().isPresent()) {
            if (taskState(tab) != State.READY) return Sent.BLOCKED;
            verifyPane(tab, PaneIdentity.decode(tab).identity().folder());
        }
        if (moved(tab)) {
            return Sent.GONE;
        }
        Answer sent;
        try {
            sent = ask(List.of("agent", "prompt", tab.name(), text));
        } catch (Unanswered _) {
            return Sent.UNCERTAIN;
        }
        if (sent.ok()) {
            return Sent.SENT;
        }
        if (UNCERTAIN.contains(sent.code())) {
            return Sent.UNCERTAIN;
        }
        return switch (sent.code()) {
            case "agent_blocked", "agent_not_ready", "agent_launch_pending" -> Sent.BLOCKED;
            case "agent_not_found" -> Sent.GONE;
            default -> throw refused(sent);
        };
    }

    /** Presses the stop keys in the agent of {@code tab}. */
    @Override
    public void stop(Tab tab, AgentKind kind) throws IOException {
        if (tab.awaitingThread()) return;
        // Escape could answer a dialog that appeared since the watch last checked.
        if (tab.owner().isPresent()) {
            if (taskState(tab) == State.READY) keys(tab, kind.stopKeys());
        } else if (!moved(tab)) {
            keys(tab, kind.stopKeys());
        }
    }

    /** A write task whose pane is gone is never typed into: another agent may have taken its name. */
    private State taskState(Tab tab) throws IOException {
        State current = look(tab).state();
        if (current == State.GONE) throw new IOException("Task pane is gone");
        return current;
    }

    private void keys(Tab tab, List<String> keys) throws IOException {
        List<String> command = new ArrayList<>(List.of("agent", "send-keys", tab.name()));
        command.addAll(keys);
        Answer pressed = ask(command);
        if (!pressed.ok() && !pressed.code().equals("agent_not_found")) {
            throw refused(pressed);
        }
    }

    /** Moves the focus to {@code tab}; false when it is gone. */
    @Override
    public boolean focus(Tab tab) throws IOException {
        if (tab.owner().isPresent()) taskState(tab);
        if (moved(tab)) {
            return false;
        }
        Answer focused = ask(List.of("agent", "focus", tab.name()));
        if (focused.ok()) {
            return true;
        }
        if (focused.code().equals("agent_not_found")) {
            return false;
        }
        throw refused(focused);
    }

    /**
     * Closes the pane of {@code tab}, with its agent, when it is still the one opened: same pane id and same terminal. A
     * pane gone already, whose id another pane took since, or that shows another conversation now, is left alone. False
     * when there was nothing to close.
     */
    @Override
    public boolean close(Tab tab) throws IOException {
        Answer found = ask(List.of("pane", "get", tab.pane()));
        if (!found.ok()) {
            if (found.code().equals("pane_not_found")) {
                return false;
            }
            throw refused(found);
        }
        if (!found.result().path("pane").path("terminal_id").asText("").equals(tab.terminal()) || moved(tab)) {
            return false;
        }
        verifyOwner(tab, found.result().path("pane"));
        if (tab.owner().isPresent()) taskState(tab);
        Answer closed = ask(List.of("pane", "close", tab.pane()));
        if (closed.ok()) {
            return true;
        }
        if (closed.code().equals("pane_not_found")) {
            return false;
        }
        throw refused(closed);
    }

    /** Herdr's name for the agent of a conversation: the same each time, within the letters and length it takes. */
    static String name(AgentKind kind, String session) {
        String id = UUID.nameUUIDFromBytes((kind.program() + " " + session).getBytes(StandardCharsets.UTF_8))
                .toString();
        return "luna-" + id.substring(0, 18);
    }

    private static IOException refused(Answer refusal) {
        return new IOException("Herdr refused: " + refusal.message());
    }

    private static Path anywhere() {
        return Path.of(System.getProperty("java.io.tmpdir"));
    }

    private record Output(int exitCode, String text, String errors) {}

    private Output output(Duration timeout, Path folder, List<String> arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(arguments);
        StringBuilder output = new StringBuilder();
        LiveCommand.Ending ending;
        try {
            ending = LiveCommand.start(
                            new LiveCommand.Request(command, folder, Map.of(), Agents::token, "", timeout),
                            line -> output.append(line).append('\n'))
                    .await();
        } catch (IOException cannotStart) {
            // The system's message holds the whole command
            throw new IOException("Herdr's command could not be started", cannotStart);
        }
        if (ending.end() != LiveCommand.End.FINISHED) {
            throw new Unanswered();
        }
        return new Output(ending.exitCode(), output.toString(), ending.errors());
    }

    private Answer ask(List<String> arguments) throws IOException {
        return run(answer, anywhere(), arguments);
    }

    private Answer run(Duration timeout, Path folder, List<String> arguments) throws IOException {
        Output output = output(timeout, folder, arguments);
        if (output.exitCode() == 0) {
            return new Answer(json(output.text()).path("result"), "", "");
        }
        JsonNode error = json(output.errors()).path("error");
        // Some refusals come on the standard output
        if (error.isMissingNode()) {
            error = json(output.text()).path("error");
        }
        String message = Transcript.oneLine(error.path("message").asText(""));
        return new Answer(
                error,
                error.path("code").asText("unknown"),
                message.isEmpty() ? "its command failed with exit code " + output.exitCode() : message);
    }

    private static JsonNode json(String text) {
        try {
            JsonNode node = JSON.readTree(text);
            return node == null ? JSON.missingNode() : node;
        } catch (JsonProcessingException notJson) {
            return JSON.missingNode();
        }
    }
}
