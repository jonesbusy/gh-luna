package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.TrustedFolders;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * The feed's filter kept between runs: the keyword typed after {@code /} on the feed, one line in {@code feed-filter}
 * in the user's configuration folder. An empty keyword removes the file.
 */
public final class FeedFilterFile {

    private final Path file;

    FeedFilterFile(Path file) {
        this.file = file;
    }

    /** The user's own file, in {@link TrustedFolders#configFolder}. */
    public static FeedFilterFile user() {
        return new FeedFilterFile(TrustedFolders.configFolder(
                        System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home")))
                .resolve("feed-filter"));
    }

    /** The saved keyword; empty when none was saved, or the file cannot be read. */
    public String read() {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                    .map(String::strip)
                    .filter(line -> !line.isEmpty())
                    .findFirst()
                    .orElse("");
        } catch (IOException unreadable) {
            return "";
        }
    }

    /** Saves {@code keyword}, replacing the file whole so that a crash never leaves half of it. */
    public void write(String keyword) throws IOException {
        String line = keyword.strip();
        if (line.contains("\n") || line.contains("\r")) {
            throw new IOException("the keyword has a line break");
        }
        if (line.isEmpty()) {
            Files.deleteIfExists(file);
            return;
        }
        Path folder = file.toAbsolutePath().getParent();
        Files.createDirectories(folder);
        Path temporary = Files.createTempFile(folder, ".feed-filter", ".tmp");
        try {
            Files.writeString(temporary, line + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
