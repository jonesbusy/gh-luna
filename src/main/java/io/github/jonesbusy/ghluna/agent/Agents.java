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

    /**
     * Never passed to an agent: GitHub's tokens, a variable that would widen OpenCode's permissions, and what tells a
     * Claude Code started from another one that it belongs to it.
     */
    private static final Set<String> WITHHELD = Set.of(
            "GH_TOKEN",
            "GITHUB_TOKEN",
            "GH_ENTERPRISE_TOKEN",
            "GITHUB_ENTERPRISE_TOKEN",
            "OPENCODE_PERMISSION",
            "CLAUDECODE",
            "CLAUDE_PID",
            "CLAUDE_CODE_ENTRYPOINT",
            "CLAUDE_CODE_EXECPATH");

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
        Optional<Path> program = find(kind);
        if (program.isEmpty()) {
            return Optional.empty();
        }
        List<String> lines = new ArrayList<>();
        // Beside the program, not in the current folder: that may be a clone with agent settings of its own
        Path folder = program.get().getParent();
        try {
            LiveCommand.Ending ending = LiveCommand.start(
                            new LiveCommand.Request(
                                    List.of(program.get().toString(), "--version"),
                                    folder,
                                    Map.of(),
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
     * Asks {@code kind} a question about {@code folder}, which the user must have {@linkplain AgentTrust trusted}, and
     * returns once it started. {@code events} gets what it does,
     * on another thread and in order; the last one is {@link AgentEvent.Done} or {@link AgentEvent.Failed}.
     *
     * @param prompt the question with its context, passed on standard input: arguments show in the process list
     * @throws IOException when nothing was started, with a message for the user
     */
    public AgentRun ask(AgentKind kind, Path folder, String prompt, Consumer<AgentEvent> events) throws IOException {
        if (backend().isEmpty()) {
            throw new IOException(TerminalBackend.NEEDED);
        }
        if (prompt.isBlank()) {
            throw new IOException("There is no question to ask");
        }
        Path real = folder.toRealPath();
        trust.require(real);
        String path = pathOutside(real);
        Path program = Executables.onPath(kind.program(), path, windows)
                .orElseThrow(() -> new IOException(missing(kind, find(kind).isPresent())));
        List<String> command = new ArrayList<>();
        command.add(program.toString());
        command.addAll(kind.arguments());
        Map<String, String> variables = new HashMap<>(kind.environment());
        variables.put("PATH", path);
        variables.putAll(extra);

        Transcript transcript = kind.transcript();
        CompletableFuture<AgentEvent> last = new CompletableFuture<>();
        LiveCommand started;
        try {
            started = LiveCommand.start(
                    new LiveCommand.Request(command, real, variables, Agents::withheld, prompt, timeout),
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

    private String missing(AgentKind kind, boolean inside) {
        if (inside) {
            return kind.title() + " was found only inside this repository, where gh-luna runs nothing";
        }
        return kind.title() + " is not installed: no " + kind.program() + (windows ? ".exe" : "") + " on the PATH";
    }

    static boolean withheld(String variable) {
        String name = variable.toUpperCase(Locale.ROOT);
        return WITHHELD.contains(name) || WITHHELD_PREFIXES.stream().anyMatch(name::startsWith);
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
