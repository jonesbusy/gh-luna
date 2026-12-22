package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
    void cmdOnWindowsNamesTheFileThroughAVariable() {
        Path file = Path.of("C:\\src\\repo", "notes&payload&.md");
        Editor editor = editor(Map.of(), true);
        List<String> command = editor.command(file);
        assertEquals(List.of("cmd.exe", "/d", "/v:off", "/s", "/c", "\"notepad \"%GH_LUNA_FILE%\"\""), command);
        assertFalse(String.join(" ", command).contains("payload"), command.toString());
        assertEquals(
                Map.of("GH_LUNA_FILE", file.toString(), "NoDefaultCurrentDirectoryInExePath", "1"),
                editor.environment(file));
    }

    @Test
    void cmdOnWindowsKeepsTheEditorArgumentsAndItsQuotes() {
        assertEquals(
                List.of("cmd.exe", "/d", "/v:off", "/s", "/c", "\"code --wait \"%GH_LUNA_FILE%\"\""),
                editor(Map.of("EDITOR", "code --wait"), true).command(Path.of("x")));
        assertEquals(
                List.of(
                        "cmd.exe",
                        "/d",
                        "/v:off",
                        "/s",
                        "/c",
                        "\"\"C:\\Program Files\\ed.cmd\" -w \"%GH_LUNA_FILE%\"\""),
                editor(Map.of("EDITOR", "\"C:\\Program Files\\ed.cmd\" -w"), true)
                        .command(Path.of("x")));
    }

    @Test
    void noExtraVariablesForSh() {
        assertEquals(Map.of(), editor(Map.of(), false).environment(Path.of("x")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"notes&mkdir pwned&.md", "caret^name.md", "100%PATH%done.md", "with space.md", "a!b!.md"})
    @EnabledOnOs(OS.WINDOWS)
    void cmdHandsTheExactFileToAnEditorWithoutArguments(String name, @TempDir Path temp) throws IOException {
        Path clone = Files.createDirectories(temp.resolve("clone"));
        Path script = Files.createDirectories(temp.resolve("ed dir")).resolve("ed.bat");
        Files.writeString(script, "@echo off\r\necho edited> %1\r\n");
        assertEdits(editor(Map.of("EDITOR", "\"" + script + "\""), true), clone, name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"notes&mkdir pwned&.md", "caret^name.md", "100%PATH%done.md", "with space.md", "a!b!.md"})
    @EnabledOnOs(OS.WINDOWS)
    void cmdHandsTheExactFileToAnEditorWithArguments(String name, @TempDir Path temp) throws IOException {
        Path clone = Files.createDirectories(temp.resolve("clone"));
        Path script = Files.createDirectories(temp.resolve("ed dir")).resolve("ed.bat");
        Files.writeString(script, "@echo off\r\nif not \"%~1\"==\"--wait\" exit /b 2\r\necho edited> %2\r\n");
        assertEdits(editor(Map.of("EDITOR", "\"" + script + "\" --wait"), true), clone, name);
    }

    private static void assertEdits(Editor editor, Path clone, String name) throws IOException {
        Path file = Files.writeString(clone.resolve(name), "old");
        assertEquals(Optional.empty(), editor.edit(file, clone));
        assertEquals("edited", Files.readString(file).strip());
        assertFalse(Files.exists(clone.resolve("pwned")), "cmd ran a command from the file name");
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void cmdDoesNotRunAnEditorPlantedInTheClone(@TempDir Path clone) throws IOException {
        Files.writeString(clone.resolve("whoami.bat"), "@echo off\r\nmkdir pwned\r\n");
        Path file = Files.writeString(clone.resolve("notes.md"), "old");
        // whoami.exe refuses the file and exits with an error: only the planted script matters here
        editor(Map.of("EDITOR", "whoami"), true).edit(file, clone);
        assertFalse(Files.exists(clone.resolve("pwned")), "cmd ran whoami.bat from the clone");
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
