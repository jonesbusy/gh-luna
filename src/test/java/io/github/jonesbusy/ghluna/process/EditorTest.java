package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class EditorTest {

    private static Editor editor(Map<String, String> environment, boolean windows) {
        return new Editor(environment::get, windows);
    }

    @Test
    void visualComesFirst() {
        assertEquals(
                "nvim",
                editor(Map.of("VISUAL", "nvim", "EDITOR", "nano"), false).name());
    }

    @Test
    void editorWhenVisualIsBlank() {
        assertEquals(
                "nano", editor(Map.of("VISUAL", " ", "EDITOR", "nano"), false).name());
    }

    @Test
    void viWithoutEither() {
        assertEquals("vi", editor(Map.of(), false).name());
    }

    @Test
    void notepadOnWindows() {
        assertEquals("notepad", editor(Map.of(), true).name());
    }

    @Test
    void theShellRunsTheCommandAndTheFileStaysAnArgument() {
        Path file = Path.of("a dir", "x; rm -rf ~.txt");
        assertEquals(
                List.of("sh", "-c", "code --wait \"$@\"", "code --wait", file.toString()),
                editor(Map.of("EDITOR", "code --wait"), false).command(file));
    }

    @Test
    void cmdRunsItOnWindows() {
        Path file = Path.of("README.md");
        assertEquals(
                List.of("C:\\Windows\\System32\\cmd.exe", "/c", "notepad", "README.md"),
                editor(Map.of(), true).command(file));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void runsInTheCloneAndReportsAFailure(@TempDir Path clone) throws IOException {
        Path file = Files.writeString(clone.resolve("notes.txt"), "old");
        Editor writes = editor(Map.of("EDITOR", "sh -c 'echo new > \"$1\"; pwd > where' editor"), false);
        assertEquals(Optional.empty(), writes.edit(file, clone));
        assertEquals("new", Files.readString(file).strip());
        assertEquals(
                clone.toRealPath().toString(),
                Files.readString(clone.resolve("where")).strip());

        Optional<String> failure = editor(Map.of("EDITOR", "false"), false).edit(file, clone);
        assertTrue(failure.orElseThrow().contains("exited with 1"), failure.toString());
    }
}
