package io.github.jonesbusy.ghluna.process;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ExecutablesTest {

    private static Path program(Path folder, String name) throws IOException {
        Path file = Files.createFile(folder.resolve(name));
        file.toFile().setExecutable(true);
        return file;
    }

    /** {@code folder} written relative to this process's current folder. */
    private static String relative(Path folder) {
        return Path.of("").toAbsolutePath().relativize(folder.toAbsolutePath()).toString();
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void findsTheFirstProgramInTheAbsoluteFolders(@TempDir Path first, @TempDir Path second) throws IOException {
        Path git = program(second, "git");
        assertEquals(Optional.of(git), Executables.onPath("git", first + File.pathSeparator + second, false));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void skipsARelativeFolderEvenWhenItHoldsTheProgram(@TempDir Path planted, @TempDir Path installed)
            throws IOException {
        program(planted, "git");
        Path git = program(installed, "git");
        String path = relative(planted) + File.pathSeparator + installed;
        assertEquals(Optional.of(git), Executables.onPath("git", path, false));
        assertEquals(Optional.empty(), Executables.onPath("git", relative(planted), false));
    }

    @Test
    void skipsEmptyAndDotFolders(@TempDir Path installed) throws IOException {
        Path git = program(installed, "git");
        String separator = File.pathSeparator;
        assertEquals(
                Optional.of(git),
                Executables.onPath("git", separator + "." + separator + " " + separator + installed, false));
        assertEquals(Optional.empty(), Executables.onPath("git", "." + separator + separator + "..", false));
        assertEquals(Optional.empty(), Executables.onPath("git", "", false));
        assertEquals(Optional.empty(), Executables.onPath("git", null, false));
    }

    @Test
    void onWindowsOnlyAnExeCounts(@TempDir Path bin) throws IOException {
        program(bin, "gh.cmd");
        program(bin, "gh.bat");
        program(bin, "gh");
        assertEquals(Optional.empty(), Executables.onPath("gh", bin.toString(), true));
        Path exe = program(bin, "gh.exe");
        assertEquals(Optional.of(exe), Executables.onPath("gh", bin.toString(), true));
        assertEquals(Optional.of(exe), Executables.onPath("gh.exe", bin.toString(), true));
    }

    @Test
    void onWindowsTheFoldersAreSplitOnSemicolonsAndMayBeQuoted(@TempDir Path bin) throws IOException {
        Path exe = program(bin, "git.exe");
        assertEquals(Optional.of(exe), Executables.onPath("git", ".;;\"" + bin + "\"", true));
    }

    @Test
    void onWindowsABareNameBecomesTheAbsoluteProgram(@TempDir Path bin) throws IOException {
        Path exe = program(bin, "git.exe");
        assertEquals(
                List.of(exe.toString(), "remote", "-v"),
                Executables.resolve(List.of("git", "remote", "-v"), ".;" + bin, true));
    }

    @Test
    void onWindowsAMissingProgramFailsInsteadOfFallingBackToTheBareName(@TempDir Path bin) {
        IOException failure = assertThrows(
                IOException.class, () -> Executables.resolve(List.of("luna-missing-tool"), "." + ";" + bin, true));
        assertTrue(failure.getMessage().contains("luna-missing-tool"));
        assertThrows(IOException.class, () -> Executables.resolve(List.of("git"), "", true));
        assertThrows(IOException.class, () -> Executables.resolve(List.of("git"), null, true));
    }

    @Test
    void onWindowsARelativePathIsRefused() {
        assertThrows(IOException.class, () -> Executables.resolve(List.of(".\\git.exe"), "C:\\Git\\cmd", true));
        assertThrows(IOException.class, () -> Executables.resolve(List.of("bin/git"), "C:\\Git\\cmd", true));
        assertThrows(IOException.class, () -> Executables.resolve(List.of("C:git.exe"), "C:\\Git\\cmd", true));
    }

    @Test
    void onWindowsAnAbsoluteProgramIsKept() throws IOException {
        List<String> command = List.of("C:\\Program Files\\Git\\cmd\\git.exe", "status");
        assertEquals(command, Executables.resolve(command, "", true));
    }

    @Test
    void elsewhereTheCommandIsLeftAsItIs() throws IOException {
        assertEquals(List.of("git", "status"), Executables.resolve(List.of("git", "status"), "", false));
    }

    @Test
    void systemProgramsComeFromSystem32() {
        assertEquals("D:\\Win\\System32\\cmd.exe", Executables.system("cmd", "D:\\Win"));
        assertEquals("D:\\Win\\System32\\clip.exe", Executables.system("clip.exe", "D:\\Win\\"));
        assertEquals("C:\\Windows\\System32\\rundll32.exe", Executables.system("rundll32", null));
        assertEquals("C:\\Windows\\System32\\rundll32.exe", Executables.system("rundll32", "."));
    }

    @Test
    void windowsAbsolutePaths() {
        assertTrue(Executables.isWindowsAbsolute("C:\\Git"));
        assertTrue(Executables.isWindowsAbsolute("c:/Git"));
        assertTrue(Executables.isWindowsAbsolute("\\\\server\\share"));
        assertFalse(Executables.isWindowsAbsolute("C:Git"));
        assertFalse(Executables.isWindowsAbsolute("\\Git"));
        assertFalse(Executables.isWindowsAbsolute("."));
        assertFalse(Executables.isWindowsAbsolute(""));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aGitPlantedInTheCurrentFolderIsNotStarted() throws IOException {
        assumeTrue(Executables.onPath("git", System.getenv("PATH"), true).isPresent(), "git is not installed");
        Path planted = Path.of("").toAbsolutePath().resolve("git.exe");
        assumeTrue(!Files.exists(planted), "a git.exe is already in the current folder");
        // The fake is cmd.exe: run as git, it prints its banner and never "git version"
        Files.copy(Path.of(Executables.system("cmd")), planted, StandardCopyOption.COPY_ATTRIBUTES);
        try {
            Processes.Result result = Processes.run(
                    List.of("git", "--version"), Optional.empty(), Map.of(), true, Duration.ofSeconds(30));
            assertTrue(result.output().startsWith("git version"), result.output());
        } finally {
            Files.deleteIfExists(planted);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void aProgramOnlyInTheCurrentFolderIsNotFound() throws IOException {
        Path planted = Path.of("").toAbsolutePath().resolve("luna-planted-tool.exe");
        assumeTrue(!Files.exists(planted), "the planted tool is already in the current folder");
        Files.copy(Path.of(Executables.system("cmd")), planted, StandardCopyOption.COPY_ATTRIBUTES);
        try {
            assertThrows(
                    IOException.class,
                    () -> Processes.run(
                            List.of("luna-planted-tool", "/c", "exit 0"),
                            Optional.empty(),
                            Map.of(),
                            true,
                            Duration.ofSeconds(30)));
        } finally {
            Files.deleteIfExists(planted);
        }
    }
}
