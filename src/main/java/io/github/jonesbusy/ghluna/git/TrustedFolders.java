package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The folders the user trusts to run git in although their own git configuration names a program or another work tree,
 * each with a fingerprint of what it held then: a setting or hook added or changed since is asked about again. The list
 * lives in the user's configuration folder, never in a repository, so a repository cannot trust itself.
 */
public final class TrustedFolders {

    private static final String APP = "gh-luna";

    private final Optional<Path> file;

    /** A saved line: the fingerprint, a space, then the folder. A line without a fingerprint is an older entry. */
    private static final Pattern LINE = Pattern.compile("(sha256:[0-9a-f]{64}) (.+)");

    /** Trusted in this run, by folder: a folder whose name the file cannot hold stays trusted until gh-luna exits. */
    private final Map<Path, String> session = new ConcurrentHashMap<>();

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

    /**
     * Whether {@code folder}, a real path, was trusted in this run or an earlier one while its configuration and hooks
     * had {@code fingerprint}. A folder trusted before fingerprints were kept is not trusted: it is asked about once
     * more.
     */
    public boolean contains(Path folder, String fingerprint) {
        String here = session.get(folder);
        if (here != null) {
            return here.equals(fingerprint);
        }
        return fingerprint.equals(saved().get(folder.toString()));
    }

    /**
     * Trusts {@code folder}, a real path, from now on, as long as its configuration and hooks keep {@code fingerprint}.
     * It is trusted in this run even when the file cannot be written.
     */
    public void add(Path folder, String fingerprint) throws IOException {
        if (!fingerprint.matches("sha256:[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Not a fingerprint");
        }
        session.put(folder, fingerprint);
        String name = folder.toString();
        if (file.isEmpty() || fingerprint.equals(saved().get(name))) {
            return;
        }
        if (name.contains("\n") || name.contains("\r")) {
            throw new IOException("Trusted for this run only: the folder's name has a line break");
        }
        Path target = file.get();
        List<String> lines = new ArrayList<>();
        for (String line : lines()) {
            if (!folderOf(line).equals(name)) {
                lines.add(line);
            }
        }
        lines.add(fingerprint + " " + name);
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

    /** The folder of a saved line, with or without its fingerprint. */
    private static String folderOf(String line) {
        Matcher matcher = LINE.matcher(line);
        return matcher.matches() ? matcher.group(2) : line;
    }

    /** The fingerprint saved for each folder; an older line, a folder alone, has none and is left out. */
    private Map<String, String> saved() {
        Map<String, String> saved = new HashMap<>();
        for (String line : lines()) {
            Matcher matcher = LINE.matcher(line);
            if (matcher.matches()) {
                saved.put(matcher.group(2), matcher.group(1));
            }
        }
        return saved;
    }

    private List<String> lines() {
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

    /** The file of the list, {@code trusted-folders} in {@link #configFolder}. */
    static Path defaultFile(Function<String, String> environment, String osName, Path home) {
        return configFolder(environment, osName, home).resolve("trusted-folders");
    }

    /**
     * The user's configuration folder for gh-luna: {@code $XDG_CONFIG_HOME/gh-luna} or {@code ~/.config/gh-luna} on
     * Linux, {@code ~/Library/Application Support/gh-luna} on macOS, {@code %APPDATA%\gh-luna} on Windows.
     */
    public static Path configFolder(Function<String, String> environment, String osName, Path home) {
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
        return folder;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
