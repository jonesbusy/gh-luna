package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The folders the user trusts to run git in although their own git configuration names a program or another work tree.
 * The list lives in the user's configuration folder, never in a repository, so a repository cannot trust itself.
 */
public final class TrustedFolders {

    private static final String APP = "gh-luna";

    private final Optional<Path> file;

    /** Trusted in this run: a folder whose name the file cannot hold stays trusted until gh-luna exits. */
    private final Set<Path> session = ConcurrentHashMap.newKeySet();

    private TrustedFolders(Optional<Path> file) {
        this.file = file;
    }

    /** The user's own list, in {@link #defaultFile}. */
    public static TrustedFolders user() {
        return at(defaultFile(System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home"))));
    }

    static TrustedFolders at(Path file) {
        return new TrustedFolders(Optional.of(file));
    }

    /** Remembers nothing beyond this run: for tests. */
    static TrustedFolders none() {
        return new TrustedFolders(Optional.empty());
    }

    /** Whether {@code folder}, a real path, was trusted in this run or an earlier one. */
    public boolean contains(Path folder) {
        return session.contains(folder) || saved().contains(folder.toString());
    }

    /** Trusts {@code folder}, a real path, from now on. It is trusted in this run even when the file cannot be written. */
    public void add(Path folder) throws IOException {
        session.add(folder);
        if (file.isEmpty() || saved().contains(folder.toString())) {
            return;
        }
        String name = folder.toString();
        if (name.contains("\n") || name.contains("\r")) {
            throw new IOException("Trusted for this run only: the folder's name has a line break");
        }
        Path target = file.get();
        List<String> lines = new ArrayList<>(saved());
        lines.add(name);
        Files.createDirectories(target.toAbsolutePath().getParent());
        Path temporary = Files.createTempFile(target.toAbsolutePath().getParent(), ".trusted", ".tmp");
        try {
            Files.write(temporary, lines, StandardCharsets.UTF_8);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private List<String> saved() {
        if (file.isEmpty() || !Files.isRegularFile(file.get())) {
            return List.of();
        }
        try {
            return Files.readAllLines(file.get(), StandardCharsets.UTF_8).stream()
                    .filter(line -> !line.isBlank())
                    .toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    /**
     * The file of the list: {@code $XDG_CONFIG_HOME/gh-luna} or {@code ~/.config/gh-luna} on Linux, {@code
     * ~/Library/Application Support/gh-luna} on macOS, {@code %APPDATA%\gh-luna} on Windows.
     */
    static Path defaultFile(Function<String, String> environment, String osName, Path home) {
        String os = osName.toLowerCase(Locale.ROOT);
        Path folder;
        if (os.contains("win")) {
            String roaming = environment.apply("APPDATA");
            Path base = blank(roaming) ? home.resolve("AppData").resolve("Roaming") : Path.of(roaming);
            folder = base.resolve(APP);
        } else if (os.contains("mac")) {
            folder = home.resolve("Library").resolve("Application Support").resolve(APP);
        } else {
            // The XDG base directory spec says a relative XDG_CONFIG_HOME must be ignored
            String xdg = environment.apply("XDG_CONFIG_HOME");
            Path base = blank(xdg) || !Path.of(xdg).isAbsolute() ? home.resolve(".config") : Path.of(xdg);
            folder = base.resolve(APP);
        }
        return folder.resolve("trusted-folders");
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
