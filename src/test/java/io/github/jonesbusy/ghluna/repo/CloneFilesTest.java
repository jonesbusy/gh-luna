package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CloneFilesTest {

    @TempDir
    Path dir;

    private Path checkout() throws IOException {
        Path clone = Files.createDirectories(dir.resolve("clone"));
        Files.createDirectories(clone.resolve("src"));
        Files.writeString(clone.resolve("src/App.java"), "class App {}\r\n");
        return clone;
    }

    @Test
    void readsATextFileOfTheClone() throws IOException {
        assertEquals("class App {}\n", CloneFiles.read(checkout(), "src/App.java"));
    }

    @Test
    void aPathOutsideTheCloneIsRefused() throws IOException {
        Path clone = checkout();
        Files.writeString(dir.resolve("secret.txt"), "no");
        IOException failure = assertThrows(IOException.class, () -> CloneFiles.read(clone, "../secret.txt"));
        assertTrue(failure.getMessage().contains("outside the clone"), failure.getMessage());
    }

    @Test
    void aLinkOutOfTheCloneIsRefused() throws IOException {
        Path clone = checkout();
        Files.writeString(dir.resolve("secret.txt"), "no");
        Files.createSymbolicLink(clone.resolve("link.txt"), dir.resolve("secret.txt"));
        assertThrows(IOException.class, () -> CloneFiles.read(clone, "link.txt"));
    }

    @Test
    void aBinaryFileIsRefused() throws IOException {
        Path clone = checkout();
        Files.write(clone.resolve("logo.png"), new byte[] {(byte) 0x89, 'P', 'N', 'G', 0, 1});
        IOException failure = assertThrows(IOException.class, () -> CloneFiles.read(clone, "logo.png"));
        assertTrue(failure.getMessage().contains("binary"), failure.getMessage());
    }

    @Test
    void aLargeFileIsRefused() throws IOException {
        Path clone = checkout();
        Files.write(clone.resolve("big.txt"), new byte[(int) CloneFiles.MAX_BYTES + 1]);
        IOException failure = assertThrows(IOException.class, () -> CloneFiles.read(clone, "big.txt"));
        assertTrue(failure.getMessage().contains("Too large"), failure.getMessage());
    }

    @Test
    void aFolderIsNotAFile() throws IOException {
        assertThrows(IOException.class, () -> CloneFiles.read(checkout(), "src"));
    }
}
