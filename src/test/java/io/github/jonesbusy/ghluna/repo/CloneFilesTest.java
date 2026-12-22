package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assumptions;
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

    /** Windows needs a privilege to create a link: the test is skipped without it. */
    private static void link(Path link, Path target) throws IOException {
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | FileSystemException denied) {
            Assumptions.abort("Cannot create a link here: " + denied.getMessage());
        }
    }

    private static String refusal(Path clone, String path) {
        return assertThrows(IOException.class, () -> CloneFiles.editable(clone, path))
                .getMessage();
    }

    @Test
    void theEditorOpensALinkToAFileOfTheClone() throws IOException {
        Path clone = checkout();
        link(clone.resolve("app.java"), Path.of("src", "App.java"));
        assertEquals(clone.resolve("src/App.java").toRealPath(), CloneFiles.editable(clone, "app.java"));
        assertEquals(clone.resolve("src/App.java").toRealPath(), CloneFiles.editable(clone, "src/App.java"));
    }

    @Test
    void theEditorMayCreateAMissingFileInTheClone() throws IOException {
        Path clone = checkout();
        assertEquals(clone.toRealPath().resolve("src/New.java"), CloneFiles.editable(clone, "src/New.java"));
    }

    @Test
    void theEditorRefusesALinkToAFileOutsideTheClone() throws IOException {
        Path clone = checkout();
        Path victim = Files.writeString(dir.resolve("victim.txt"), "mine");
        link(clone.resolve("notes.md"), Path.of("..", "victim.txt"));
        String message = refusal(clone, "notes.md");
        assertTrue(message.contains("links outside the clone"), message);
        assertTrue(message.contains(victim.toRealPath().toString()), message);
    }

    @Test
    void theEditorRefusesADanglingLink() throws IOException {
        Path clone = checkout();
        link(clone.resolve("new.md"), Path.of("..", "created.txt"));
        String message = refusal(clone, "new.md");
        assertTrue(message.contains("links to a missing file"), message);
        assertTrue(message.contains("created.txt"), message);
        assertFalse(Files.exists(dir.resolve("created.txt")));
    }

    @Test
    void theEditorRefusesAFileUnderALinkedFolder() throws IOException {
        Path clone = checkout();
        Path outside = Files.createDirectories(dir.resolve("outside"));
        Files.writeString(outside.resolve("config"), "mine");
        link(clone.resolve("docs"), outside);
        assertTrue(refusal(clone, "docs/config").contains("links outside the clone"));
        assertTrue(refusal(clone, "docs/missing").contains("links outside the clone"));
    }

    @Test
    void theEditorRefusesALinkIntoGit() throws IOException {
        Path clone = checkout();
        Files.createDirectories(clone.resolve(".git/hooks"));
        Files.writeString(clone.resolve(".git/config"), "[core]\n");
        link(clone.resolve("config.md"), Path.of(".git", "config"));
        link(clone.resolve("hooks"), Path.of(".git", "hooks"));
        assertTrue(refusal(clone, "config.md").contains("git's own files"));
        assertTrue(refusal(clone, "hooks/pre-commit").contains("git's own files"));
        assertTrue(refusal(clone, ".git/config").contains("git's own files"));
    }

    @Test
    void theEditorRefusesAPathOutsideTheCloneAndAFolder() throws IOException {
        Path clone = checkout();
        assertTrue(refusal(clone, "../secret.txt").contains("outside the clone"));
        assertTrue(refusal(clone, "src").contains("is not a file"));
    }

    @Test
    void theViewerRefusesALinkIntoGitButShowsGithubAndGitignore() throws IOException {
        Path clone = checkout();
        Files.createDirectories(clone.resolve(".git"));
        Files.writeString(clone.resolve(".git/config"), "[core]\n");
        Files.createDirectories(clone.resolve(".github"));
        Files.writeString(clone.resolve(".github/CODEOWNERS"), "* @octocat\n");
        Files.writeString(clone.resolve(".gitignore"), "target/\n");
        link(clone.resolve("config.md"), Path.of(".git", "config"));
        IOException failure = assertThrows(IOException.class, () -> CloneFiles.read(clone, "config.md"));
        assertTrue(failure.getMessage().contains("git's own files"), failure.getMessage());
        assertEquals("* @octocat\n", CloneFiles.read(clone, ".github/CODEOWNERS"));
        assertEquals("target/\n", CloneFiles.read(clone, ".gitignore"));
    }
}
