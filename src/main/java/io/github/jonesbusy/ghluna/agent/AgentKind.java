package io.github.jonesbusy.ghluna.agent;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The coding agents gh-luna can run, each with the arguments that make it answer without changing anything: file
 * reading tools only, no MCP server, none of the repository's own agent settings, and never a question back. The
 * prompt goes through standard input. The user's own settings stay, since they hold the account and the model.
 */
public enum AgentKind {
    /**
     * {@code --setting-sources user} rather than {@code --restricted}: both kept a hostile folder out, and the user's
     * model and provider settings still apply.
     */
    CLAUDE(
            "claude",
            "Claude Code",
            "claude auth login",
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
                    "none"),
            Map.of(),
            ClaudeTranscript::new),
    /**
     * It has no read-only flag: an agent of our own denies every tool but the reading ones. It is passed in a variable
     * that wins over the user's configuration, and nothing is written.
     */
    OPENCODE(
            "opencode",
            "OpenCode",
            "opencode auth login",
            List.of("run", "--standalone", "--format", "json", "--agent", "gh-luna"),
            Map.of(
                    "OPENCODE_DISABLE_PROJECT_CONFIG",
                    "1",
                    "OPENCODE_CONFIG_CONTENT",
                    "{\"agent\":{\"gh-luna\":{\"mode\":\"primary\",\"permission\":{\"*\":\"deny\",\"read\":\"allow\","
                            + "\"grep\":\"allow\",\"glob\":\"allow\",\"list\":\"allow\","
                            + "\"external_directory\":\"deny\"}}}}"),
            OpenCodeTranscript::new),
    /** Unlike the other two, it can read files outside the folder: it has no flag against it. */
    PI(
            "pi",
            "pi",
            "pi auth login <provider>",
            List.of("--mode", "json", "--tools", "read,grep,find,ls", "--no-mcp", "--no-approve"),
            Map.of(),
            PiTranscript::new);

    private final String program;
    private final String title;
    private final String signIn;
    private final List<String> arguments;
    private final Map<String, String> environment;
    private final Supplier<Transcript> transcript;

    AgentKind(
            String program,
            String title,
            String signIn,
            List<String> arguments,
            Map<String, String> environment,
            Supplier<Transcript> transcript) {
        this.program = program;
        this.title = title;
        this.signIn = signIn;
        this.arguments = arguments;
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

    Map<String, String> environment() {
        return environment;
    }

    /** Reads the output of one run. */
    Transcript transcript() {
        return transcript.get();
    }
}
