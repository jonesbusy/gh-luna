package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.TrustedFolders;
import io.github.jonesbusy.ghluna.process.WholeFile;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Copilot's sessions on GitHub that the user took off the agents screen, kept between runs in {@code hidden-sessions} in
 * the user's configuration folder: on each line, when the session had changed last and its key.
 */
public final class HiddenSessionsFile {

    /** Lines kept, the sessions changed last: GitHub lists the older ones no more. */
    static final int MAX = 500;

    private final Path file;

    HiddenSessionsFile(Path file) {
        this.file = file;
    }

    /** The user's own file, in {@link TrustedFolders#configFolder}. */
    public static HiddenSessionsFile user() {
        return new HiddenSessionsFile(TrustedFolders.configFolder(
                        System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home")))
                .resolve("hidden-sessions"));
    }

    /** What was saved; a line that cannot be read hides nothing. */
    public Map<String, Instant> read() {
        Map<String, Instant> hidden = new HashMap<>();
        if (!Files.isRegularFile(file)) {
            return hidden;
        }
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.strip().split(" ", 2);
                if (parts.length == 2) {
                    try {
                        hidden.put(parts[1], Instant.parse(parts[0]));
                    } catch (DateTimeParseException broken) {
                        continue;
                    }
                }
            }
        } catch (IOException unreadable) {
            return new HashMap<>();
        }
        return hidden;
    }

    /** Saves {@code hidden}, replacing the file whole so that a crash never leaves half of it. */
    public synchronized void write(Map<String, Instant> hidden) throws IOException {
        String text = hidden.entrySet().stream()
                .sorted(Map.Entry.<String, Instant>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry.comparingByKey()))
                .limit(MAX)
                .map(each -> each.getValue() + " " + each.getKey() + "\n")
                .collect(Collectors.joining());
        Files.createDirectories(file.toAbsolutePath().getParent());
        WholeFile.write(file, ".hidden-sessions", text.getBytes(StandardCharsets.UTF_8));
    }
}
