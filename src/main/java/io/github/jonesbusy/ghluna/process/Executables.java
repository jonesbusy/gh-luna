package io.github.jonesbusy.ghluna.process;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Finds the program a command names. On Windows the system would search the current folder first, which is the clone
 * gh-luna was started in, so a bare name is resolved here to an absolute path, and a command that cannot be found fails
 * instead of falling back to that search.
 */
public final class Executables {

    private static final Map<String, Path> FOUND = new ConcurrentHashMap<>();

    private Executables() {}

    /** Whether this process runs on Windows. */
    public static boolean windows() {
        return System.getProperty("os.name", "").startsWith("Windows");
    }

    /**
     * The first program called {@code name} in the absolute folders of {@code path}. A relative folder, such as
     * {@code .} or an empty entry, is skipped: it names the current folder. Only an {@code .exe} counts on Windows: a
     * {@code .cmd} or a {@code .bat} runs through cmd.exe, which would read its arguments again.
     */
    public static Optional<Path> onPath(String name, String path, boolean windows) {
        if (path == null || path.isBlank() || name.isBlank()) {
            return Optional.empty();
        }
        String file = windows && !name.toLowerCase(Locale.ROOT).endsWith(".exe") ? name + ".exe" : name;
        String separator = windows ? ";" : File.pathSeparator;
        for (String folder : path.split(separator)) {
            String stripped = unquoted(folder.strip());
            if (stripped.isEmpty()) {
                continue;
            }
            try {
                Path dir = Path.of(stripped);
                if (!dir.isAbsolute()) {
                    continue;
                }
                Path candidate = dir.resolve(file);
                if (Files.isRegularFile(candidate) && (windows || Files.isExecutable(candidate))) {
                    return Optional.of(candidate);
                }
            } catch (InvalidPathException _) {
                // A folder the system cannot name is skipped, as the shell skips it
            }
        }
        return Optional.empty();
    }

    /** A program of Windows itself, such as cmd.exe, taken from {@code %SystemRoot%\System32} and never searched. */
    public static String system(String name, String systemRoot) {
        String root = systemRoot != null && isWindowsAbsolute(systemRoot.strip()) ? systemRoot.strip() : "C:\\Windows";
        if (root.endsWith("\\") || root.endsWith("/")) {
            root = root.substring(0, root.length() - 1);
        }
        String file = name.toLowerCase(Locale.ROOT).endsWith(".exe") ? name : name + ".exe";
        return root + "\\System32\\" + file;
    }

    /** A program of Windows itself, from this process's {@code SystemRoot}. */
    public static String system(String name) {
        return system(name, System.getenv("SystemRoot"));
    }

    /**
     * {@code command} with its program as an absolute path on Windows, searched in {@code path}. Elsewhere the command
     * is returned as it is.
     *
     * @throws IOException when the program is not found, or is named by a relative path
     */
    static List<String> resolve(List<String> command, String path, boolean windows) throws IOException {
        if (!windows || command.isEmpty()) {
            return command;
        }
        String program = command.getFirst();
        Path resolved;
        if (isWindowsAbsolute(program) || Path.of(program).isAbsolute()) {
            return command;
        } else if (program.contains("/") || program.contains("\\") || program.contains(":")) {
            throw new IOException("Refusing to run " + program + ": a relative path names the current folder");
        } else {
            String key = program.toLowerCase(Locale.ROOT) + "\0" + path;
            resolved = FOUND.get(key);
            if (resolved == null) {
                resolved = onPath(program, path, true)
                        .orElseThrow(() -> new IOException(program + " was not found on the PATH"));
                FOUND.put(key, resolved);
            }
        }
        List<String> absolute = new ArrayList<>(command);
        absolute.set(0, resolved.toString());
        return List.copyOf(absolute);
    }

    /** {@code command} as {@link #resolve(List, String, boolean)} for this process, with its own or a given PATH. */
    static List<String> resolve(List<String> command, Map<String, String> environment) throws IOException {
        String path = environment.containsKey("PATH") ? environment.get("PATH") : System.getenv("PATH");
        return resolve(command, path, windows());
    }

    /** A drive and a root ({@code C:\x}) or a UNC path ({@code \\server\share}); {@code C:x} and {@code \x} are not. */
    static boolean isWindowsAbsolute(String path) {
        if (path.startsWith("\\\\") || path.startsWith("//")) {
            return path.length() > 2;
        }
        return path.length() >= 3
                && Character.isLetter(path.charAt(0))
                && path.charAt(1) == ':'
                && (path.charAt(2) == '\\' || path.charAt(2) == '/');
    }

    private static String unquoted(String folder) {
        if (folder.length() >= 2 && folder.startsWith("\"") && folder.endsWith("\"")) {
            return folder.substring(1, folder.length() - 1).strip();
        }
        return folder;
    }
}
