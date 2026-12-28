package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Installed coding agents with their read-only launch options: hidden behind gh-luna with the prompt on standard input,
 * or in their own interface in a Herdr tab.
 */
public enum AgentKind {
    /**
     * {@code --setting-sources user} rather than {@code --restricted}: both kept a hostile folder out, and the user's
     * model and provider settings still apply. {@code --tools} does not reach MCP tools, and Claude Code's own plugins
     * add some despite {@code --strict-mcp-config}: {@code --disallowedTools=mcp__*} removes them all.
     */
    CLAUDE(
            "claude",
            "Claude Code",
            "claude auth login",
            "--session-id",
            "--resume",
            List.of(
                    "-p",
                    "--output-format",
                    "stream-json",
                    "--verbose",
                    "--include-partial-messages",
                    "--tools",
                    "Read,Grep,Glob",
                    "--strict-mcp-config",
                    "--setting-sources",
                    "user",
                    "--permission-mode",
                    "dontAsk",
                    "--permission-prompts",
                    "none",
                    "--disallowedTools=mcp__*"),
            List.of(
                    "--tools",
                    "Read,Grep,Glob",
                    "--strict-mcp-config",
                    "--setting-sources",
                    "user",
                    "--permission-mode",
                    "dontAsk",
                    "--disallowedTools=mcp__*"),
            1,
            Map.of(),
            _ -> new ClaudeTranscript()),
    /**
     * It has no read-only flag: an agent of our own denies every tool but the reading ones. It is passed in a variable
     * that wins over the user's configuration, and nothing is written. It is the default agent, and the two others an
     * interface could switch to are off. {@code --standalone} everywhere: OpenCode's shared background server never
     * sees these variables, and a conversation run there writes files.
     */
    OPENCODE(
            "opencode",
            "OpenCode",
            "opencode auth login",
            "--session",
            "--session",
            List.of("run", "--standalone", "--format", "json", "--agent", "gh-luna"),
            List.of("--standalone"),
            2,
            Map.of(
                    "OPENCODE_DISABLE_PROJECT_CONFIG",
                    "1",
                    "OPENCODE_CONFIG_CONTENT",
                    "{\"default_agent\":\"gh-luna\",\"agent\":{\"build\":{\"disable\":true},"
                            + "\"plan\":{\"disable\":true},\"gh-luna\":{\"mode\":\"primary\",\"permission\":{"
                            + "\"*\":\"deny\",\"read\":\"allow\",\"grep\":\"allow\",\"glob\":\"allow\","
                            + "\"list\":\"allow\",\"external_directory\":\"deny\"}}}}"),
            _ -> new OpenCodeTranscript()),
    /** Unlike the other two, it can read files outside the folder: it has no flag against it. */
    PI(
            "pi",
            "pi",
            "pi auth login <provider>",
            "--session-id",
            "--session",
            List.of("--mode", "json", "--tools", "read,grep,find,ls", "--no-mcp", "--no-approve"),
            List.of("--tools", "read,grep,find,ls", "--no-mcp", "--no-approve"),
            1,
            Map.of(),
            _ -> new PiTranscript()),
    /**
     * Codex chooses its own thread id, and only {@code exec} can ignore the user's settings: {@link CodexTab} has the
     * arguments of its interface.
     */
    CODEX(
            "codex",
            "Codex",
            "codex login",
            "",
            "resume",
            List.of(
                    "exec",
                    "--json",
                    "--ignore-user-config",
                    "--ignore-rules",
                    "--sandbox",
                    "read-only",
                    "--web-search",
                    "disabled",
                    // --no-subagents is rejected on resume.
                    "--disable",
                    "multi_agent",
                    "--disable",
                    "multi_agent_v2",
                    // Some models bring subagents whatever these two say.
                    "-c",
                    "agents.enabled=false",
                    "--disable",
                    "apps",
                    "--disable",
                    "hooks",
                    "--disable",
                    "plugins",
                    "-c",
                    "mcp_servers={}",
                    "-c",
                    "approval_policy=\"never\"",
                    "-c",
                    "project_root_markers=[]",
                    "--skip-git-repo-check"),
            List.of(),
            1,
            Map.of(),
            _ -> new CodexTranscript()),
    /**
     * Read-only runs hidden only: its interface wants the folder trusted first, then starts the hooks and MCP servers of
     * the repository, with no option against it. {@link CopilotTrust} covers a folder it trusts already. The question
     * goes without {@code -p}, which would take it as an argument.
     */
    COPILOT(
            "copilot",
            "Copilot CLI",
            "copilot login",
            "--session-id",
            "--resume",
            List.of(
                    "--available-tools",
                    "view",
                    "glob",
                    "grep",
                    "--disable-builtin-mcps",
                    "--no-custom-instructions",
                    "--disallow-temp-dir",
                    "--sync-session=off",
                    "--no-ask-user",
                    "--output-format",
                    "json"),
            List.of(),
            2,
            // The first two would approve tools, and the first trusts the folder too
            Map.of(
                    "COPILOT_ALLOW_ALL",
                    "false",
                    "COPILOT_ASSISTED_APPROVAL",
                    "false",
                    "COPILOT_PLUGIN_DIR_ONLY",
                    "true",
                    "COPILOT_DISABLE_RESUME_AUTO_CD",
                    "1",
                    "COPILOT_DISABLE_LOGIN_SHELL_ENV",
                    "1",
                    "COPILOT_AUTO_UPDATE",
                    "false"),
            CopilotTranscript::new),

    // Hermes bundles file reads with writes. Pass an explicit empty list to disable both.
    HERMES(
            "hermes",
            "Hermes",
            "hermes setup",
            "",
            "--resume",
            List.of(
                    "chat",
                    "--safe-mode",
                    "--toolsets=",
                    "--in",
                    ".",
                    "--format",
                    "stream-json",
                    "--oneshot",
                    "--query-file",
                    "-"),
            List.of(),
            0,
            Map.of("HERMES_SAFE_MODE", "1"),
            _ -> new HermesTranscript());

    /** An id the agents give, and nothing a shell or an option parser would read otherwise: Herdr types it in a shell. */
    private static final Pattern SESSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,127}");

    /** OpenCode's variable for a configuration of its own, over the user's. */
    private static final String OPENCODE_CONFIG = "OPENCODE_CONFIG_CONTENT";

    private final String program;
    private final String title;
    private final String signIn;
    private final String begin;
    private final String resume;
    private final List<String> arguments;
    private final List<String> interactive;
    private final int escapes;
    private final Map<String, String> environment;
    private final Function<Optional<String>, Transcript> transcript;

    /**
     * @param begin the option that starts a conversation under an id gh-luna chose, empty when the agent chooses it
     * @param interactive the restricting arguments of its own interface, when they are always the same
     * @param escapes how many presses of Escape stop an answer in its interface: OpenCode and Copilot CLI ask
     *     for a second
     */
    AgentKind(
            String program,
            String title,
            String signIn,
            String begin,
            String resume,
            List<String> arguments,
            List<String> interactive,
            int escapes,
            Map<String, String> environment,
            Function<Optional<String>, Transcript> transcript) {
        this.program = program;
        this.title = title;
        this.signIn = signIn;
        this.begin = begin;
        this.resume = resume;
        this.arguments = arguments;
        this.interactive = interactive;
        this.escapes = escapes;
        this.environment = environment;
        this.transcript = transcript;
    }

    /** Whether the agent gives a new conversation its id, which is only known once its interface is open. */
    boolean namesItsSessions() {
        return this == CODEX;
    }

    /** Whether a read-only question can run in the agent's own interface; otherwise it runs hidden, in Herdr too. */
    public boolean readsInTab() {
        return !interactive.isEmpty() || namesItsSessions();
    }

    /** The name of its program on the {@code PATH}. */
    public String program() {
        return program;
    }

    public String title() {
        return title;
    }

    /** The command that signs in. */
    String signIn() {
        return signIn;
    }

    List<String> arguments() {
        return arguments;
    }

    /**
     * The arguments that continue the conversation {@code session}, the same in the agent's own interface.
     *
     * @throws IOException when {@code session} is not an id
     */
    List<String> resuming(String session) throws IOException {
        return List.of(resume, valid(session));
    }

    private String valid(String session) throws IOException {
        if (!SESSION.matcher(session).matches()) {
            throw new IOException(title + " gave no usable id for this conversation: ask a new question");
        }
        return session;
    }

    /**
     * The arguments of its own interface on the conversation {@code session}: a new one under that id, or the one that
     * goes on, with the restricting arguments each time, since a conversation does not keep them.
     *
     * @throws IOException when {@code session} is not an id, or for Codex, whose arguments depend on the folder
     */
    List<String> interactive(String session, boolean resumed) throws IOException {
        // Never its interface without its restrictions
        if (interactive.isEmpty()) {
            throw new IOException(title + " has no fixed arguments for its interface");
        }
        List<String> all = new ArrayList<>(interactive);
        all.addAll(resumed ? resuming(session) : List.of(begin, valid(session)));
        return List.copyOf(all);
    }

    public boolean supportsWrite() {
        return this != HERMES;
    }

    /** The arguments of its own interface for a write task: a new conversation, with the agent's normal tools. */
    List<String> writable(String session) throws IOException {
        if (!supportsWrite()) {
            throw new IOException(title + " only supports read-only questions");
        }
        if (namesItsSessions()) {
            valid(session);
            return List.of("--no-daemon", "--sandbox", "workspace-write", "-c", CodexTab.TITLE_SETTING);
        }
        return List.of(begin, valid(session));
    }

    /** The arguments that choose {@code model} in a hidden run, none for the agent's own default. */
    List<String> choosing(Optional<ModelChoice> model) {
        return model.map(chosen -> List.of("--model", chosen.id())).orElse(List.of());
    }

    /** The same in its own interface. OpenCode's has no option for it: {@link #environment(Optional, boolean)} does it. */
    List<String> choosingInTab(Optional<ModelChoice> model) {
        return this == OPENCODE ? List.of() : choosing(model);
    }

    /**
     * The variables of its own interface: its restrictions unless it may write, and OpenCode's model, which wins over
     * the user's configuration as the restrictions do.
     */
    Map<String, String> environment(Optional<ModelChoice> model, boolean write) {
        Map<String, String> variables = new HashMap<>(write ? Map.of() : environment);
        if (this == OPENCODE && model.isPresent()) {
            String restrictions = variables.getOrDefault(OPENCODE_CONFIG, "{}").substring(1);
            variables.put(
                    OPENCODE_CONFIG,
                    "{\"model\":\"" + model.get().id() + "\"" + (restrictions.equals("}") ? "" : ",") + restrictions);
        }
        return variables;
    }

    /** A new id of a conversation, in the form the agent takes. */
    String newSession() {
        if (this == OPENCODE) {
            byte[] bytes = new byte[13];
            // Not a static field: the native build rejects a SecureRandom in the image heap
            new SecureRandom().nextBytes(bytes);
            return "ses_" + HexFormat.of().formatHex(bytes);
        }
        return UUID.randomUUID().toString();
    }

    /** The keys that stop an answer in its interface, as Herdr names them. */
    List<String> stopKeys() {
        return Collections.nCopies(escapes, "esc");
    }

    /** Whether only its own command prints its record, a whole process each time, rather than a file it writes. */
    public boolean exportsRecord() {
        return this == OPENCODE;
    }

    Map<String, String> environment() {
        return environment;
    }

    /** Whether the agent has a quota of its own to say, rather than its provider's. */
    public boolean hasQuota() {
        return QuotaRequest.of(this).isPresent();
    }

    /** Reads the output of one run. */
    Transcript transcript(Optional<String> session) {
        return transcript.apply(session);
    }
}
