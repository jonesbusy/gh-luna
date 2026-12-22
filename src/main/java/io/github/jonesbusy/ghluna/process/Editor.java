package io.github.jonesbusy.ghluna.process;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * The user's text editor: {@code VISUAL}, then {@code EDITOR}, then {@code vi} ({@code notepad} on Windows). The
 * command goes through the shell as git runs it, so {@code EDITOR="code --wait"} works.
 */
public final class Editor {

    /** The variable that carries the file to {@code cmd.exe}, which would otherwise parse its name. */
    static final String FILE_VARIABLE = "GH_LUNA_FILE";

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

    /**
     * The command that opens {@code file}. With {@code sh}, the file is an argument, never part of the shell text. With
     * {@code cmd.exe}, every argument is shell text, so the file comes in {@link #FILE_VARIABLE} and the text only
     * names it, in quotes: {@code &}, {@code ^} and spaces stay literal there, a {@code %} in the name is not expanded
     * again, and {@code /v:off} keeps {@code !} literal. A Windows file name cannot hold a {@code "}. {@code /s} strips
     * the outer quotes only, so an editor path in quotes keeps its own. {@code /d} skips the AutoRun commands.
     */
    List<String> command(Path file) {
        if (windows) {
            return List.of(
                    Executables.system("cmd", environment.apply("SystemRoot")),
                    "/d",
                    "/v:off",
                    "/s",
                    "/c",
                    "\"" + name() + " \"%" + FILE_VARIABLE + "%\"\"");
        }
        return List.of("sh", "-c", name() + " \"$@\"", name(), file.toString());
    }

    /**
     * The variables the editor's process gets on top of this one's. On Windows, the file, and
     * {@code NoDefaultCurrentDirectoryInExePath} so that {@code cmd.exe} does not look for the editor in the clone first,
     * where a {@code notepad.bat} could wait.
     */
    Map<String, String> environment(Path file) {
        if (windows) {
            return Map.of(FILE_VARIABLE, file.toString(), "NoDefaultCurrentDirectoryInExePath", "1");
        }
        return Map.of();
    }

    /**
     * Opens {@code file} in the editor, on this terminal, and waits until the editor exits.
     *
     * @return why it failed, or empty when the editor exited with 0
     */
    public Optional<String> edit(Path file, Path directory) {
        try {
            // No deadline, unlike Processes.run: the editor is the user's, and runs as long as they need it
            ProcessBuilder builder = new ProcessBuilder(command(file))
                    .directory(directory.toFile())
                    .inheritIO();
            builder.environment().putAll(environment(file));
            int code = builder.start().waitFor();
            return code == 0 ? Optional.empty() : Optional.of(name() + " exited with " + code);
        } catch (IOException | IllegalArgumentException failure) {
            // IllegalArgumentException: the JDK refuses the quoted cmd.exe text under allowAmbiguousCommands=false
            return Optional.of("Cannot start " + name() + ": " + failure.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.of(name() + " was interrupted");
        }
    }
}
