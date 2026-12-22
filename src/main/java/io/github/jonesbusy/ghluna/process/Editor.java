package io.github.jonesbusy.ghluna.process;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The user's text editor: {@code VISUAL}, then {@code EDITOR}, then {@code vi} ({@code notepad} on Windows). The
 * command goes through the shell as git runs it, so {@code EDITOR="code --wait"} works.
 */
public final class Editor {

    private final UnaryOperator<String> environment;
    private final boolean windows;

    Editor(UnaryOperator<String> environment, boolean windows) {
        this.environment = environment;
        this.windows = windows;
    }

    /** The editor this process's environment names. */
    public static Editor system() {
        return new Editor(System::getenv, System.getProperty("os.name", "").startsWith("Windows"));
    }

    /** The editor command as the user wrote it. */
    public String name() {
        return Optional.ofNullable(environment.apply("VISUAL"))
                .filter(value -> !value.isBlank())
                .or(() -> Optional.ofNullable(environment.apply("EDITOR")).filter(value -> !value.isBlank()))
                .map(String::strip)
                .orElse(windows ? "notepad" : "vi");
    }

    /** The command that opens {@code file}: the file is an argument, never part of the shell text. */
    List<String> command(Path file) {
        if (windows) {
            return List.of(Executables.system("cmd", environment.apply("SystemRoot")), "/c", name(), file.toString());
        }
        return List.of("sh", "-c", name() + " \"$@\"", name(), file.toString());
    }

    /**
     * Opens {@code file} in the editor, on this terminal, and waits until the editor exits.
     *
     * @return why it failed, or empty when the editor exited with 0
     */
    public Optional<String> edit(Path file, Path directory) {
        try {
            // No deadline, unlike Processes.run: the editor is the user's, and runs as long as they need it
            Process process = new ProcessBuilder(command(file))
                    .directory(directory.toFile())
                    .inheritIO()
                    .start();
            int code = process.waitFor();
            return code == 0 ? Optional.empty() : Optional.of(name() + " exited with " + code);
        } catch (IOException failure) {
            return Optional.of("Cannot start " + name() + ": " + failure.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.of(name() + " was interrupted");
        }
    }
}
