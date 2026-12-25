package io.github.jonesbusy.ghluna.agent;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The coding agents gh-luna can run, each with the arguments that make it answer without changing anything: file
 * reading tools only, no MCP server, none of the repository's own agent settings, and never a question back. The
 * prompt goes through standard input. The user's own settings stay, since they hold the account and the model.
 *
 * <p>In Herdr, a conversation runs in the agent's own interface instead, in a tab, with the same restrictions: {@link
 * #interactive} are its arguments, proven read-only by {@code RealAgentsIT} with a real attempt to write.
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
            ClaudeTranscript::new),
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
            OpenCodeTranscript::new),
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
            PiTranscript::new);

    /** An id the agents give, and nothing a shell or an option parser would read otherwise: Herdr types it in a shell. */
    private static final Pattern SESSION = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,127}");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final String program;
    private final String title;
    private final String signIn;
    private final String begin;
    private final String resume;
    private final List<String> arguments;
    private final List<String> interactive;
    private final int escapes;
    private final Map<String, String> environment;
    private final Supplier<Transcript> transcript;

    /**
     * @param begin the option that starts a conversation under an id gh-luna chose
     * @param interactive the restricting arguments of its own interface
     * @param escapes how many presses of Escape stop an answer in its interface: OpenCode asks for a second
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
            Supplier<Transcript> transcript) {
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
     * @throws IOException when {@code session} is not an id
     */
    List<String> interactive(String session, boolean resumed) throws IOException {
        List<String> all = new ArrayList<>(interactive);
        all.addAll(resumed ? resuming(session) : List.of(begin, valid(session)));
        return List.copyOf(all);
    }

    /** A new id of a conversation, in the form the agent takes. */
    String newSession() {
        if (this == OPENCODE) {
            byte[] bytes = new byte[13];
            RANDOM.nextBytes(bytes);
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

    /** Reads the output of one run. */
    Transcript transcript() {
        return transcript.get();
    }
}
