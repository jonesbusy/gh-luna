package io.github.jonesbusy.ghluna.process;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The user's shell: {@code SHELL}, then {@code sh} ({@code COMSPEC}, then {@code cmd.exe} on Windows). It runs on this
 * terminal in a clone until the user leaves it. What they run there is theirs: gh-luna writes nothing itself.
 */
public final class Shell {

    /** The line printed before the shell starts, so the user knows how to come back. */
    static final String BANNER = "gh-luna: type exit to come back";

    /** Set to {@code 1} in the shell's environment, so a prompt can show that gh-luna waits behind it. */
    static final String MARKER = "GH_LUNA_SHELL";

    private final UnaryOperator<String> environment;
    private final boolean windows;

    Shell(UnaryOperator<String> environment, boolean windows) {
        this.environment = environment;
        this.windows = windows;
    }

    /** The shell this process's environment names. */
    public static Shell system() {
        return new Shell(System::getenv, Executables.windows());
    }

    /** The shell's program as the environment names it. */
    public String name() {
        if (windows) {
            return Optional.ofNullable(environment.apply("COMSPEC"))
                    .map(String::strip)
                    .filter(Executables::isWindowsAbsolute)
                    .orElseGet(() -> Executables.system("cmd", environment.apply("SystemRoot")));
        }
        return Optional.ofNullable(environment.apply("SHELL"))
                .map(String::strip)
                .filter(value -> !value.isEmpty())
                .orElse("sh");
    }

    /**
     * The command that starts the shell: its program alone, which reads the terminal. On Windows only an absolute
     * {@code COMSPEC} is taken, since the system would look for a bare name in the clone first.
     */
    List<String> command() {
        return List.of(name());
    }

    /** The variables the shell gets on top of this process's. */
    Map<String, String> environment() {
        return Map.of(MARKER, "1");
    }

    /**
     * Prints {@link #BANNER} on {@code out}, then runs the shell in {@code directory}, on this terminal, until it exits.
     * Its exit code is the one of the last command typed, so only a shell that cannot start is a failure.
     *
     * @return why the shell could not start, or empty
     */
    public Optional<String> open(Path directory, PrintStream out) {
        try {
            out.println(BANNER);
            out.flush();
            // No deadline, unlike Processes.run: the shell is the user's, and runs as long as they need it
            ProcessBuilder builder =
                    new ProcessBuilder(command()).directory(directory.toFile()).inheritIO();
            builder.environment().putAll(environment());
            builder.start().waitFor();
            return Optional.empty();
        } catch (IOException | IllegalArgumentException failure) {
            return Optional.of("Cannot start " + name() + ": " + failure.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.of(name() + " was interrupted");
        }
    }
}
