package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TrustedFoldersTest {

    @TempDir
    Path dir;

    private static final String ONE = "sha256:" + "1".repeat(64);

    private static final String TWO = "sha256:" + "2".repeat(64);

    @Test
    void aTrustedFolderIsRememberedForTheNextRunWithItsFingerprint() throws Exception {
        Path file = dir.resolve("config").resolve("trusted-folders");
        Path folder = Files.createDirectories(dir.resolve("clone")).toRealPath();
        TrustedFolders first = TrustedFolders.at(file);
        assertFalse(first.contains(folder, ONE));

        first.add(folder, ONE);
        first.add(folder, ONE);

        assertTrue(first.contains(folder, ONE));
        assertFalse(first.contains(folder, TWO), "a changed config is not trusted");
        assertTrue(TrustedFolders.at(file).contains(folder, ONE));
        assertFalse(TrustedFolders.at(file).contains(folder, TWO));
        assertEquals(List.of(ONE + " " + folder), Files.readAllLines(file));
        assertFalse(TrustedFolders.at(file).contains(folder.resolve("inner"), ONE));
    }

    @Test
    void trustedAgainTheFolderKeepsOneLineAndTheOthersStay() throws Exception {
        Path file = dir.resolve("trusted-folders");
        Path folder = Files.createDirectories(dir.resolve("clone")).toRealPath();
        Files.write(file, List.of("/older/clone", ONE + " " + folder, "/another"));

        TrustedFolders.at(file).add(folder, TWO);

        assertEquals(List.of("/older/clone", "/another", TWO + " " + folder), Files.readAllLines(file));
        assertTrue(TrustedFolders.at(file).contains(folder, TWO));
        assertFalse(TrustedFolders.at(file).contains(folder, ONE));
    }

    @Test
    void aLineWithoutAFingerprintFromAnOlderVersionIsAskedAgain() throws Exception {
        Path file = dir.resolve("trusted-folders");
        Path folder = Files.createDirectories(dir.resolve("clone")).toRealPath();
        Files.write(file, List.of(folder.toString()));

        assertFalse(TrustedFolders.at(file).contains(folder, ONE));

        TrustedFolders.at(file).add(folder, ONE);
        assertEquals(List.of(ONE + " " + folder), Files.readAllLines(file), "the older line is replaced");
    }

    @Test
    void withoutAFileTheTrustLastsForThisRun() throws Exception {
        TrustedFolders folders = TrustedFolders.none();
        Path folder = dir.toRealPath();
        folders.add(folder, ONE);
        assertTrue(folders.contains(folder, ONE));
        assertFalse(folders.contains(folder, TWO));
    }

    @Test
    void onlyAFingerprintIsKept() {
        assertThrows(IllegalArgumentException.class, () -> TrustedFolders.none().add(dir, "ssh -i key"));
    }

    @Test
    void theFileIsInTheUsersConfigurationFolder() {
        Path home = Path.of("/home/me");
        assertEquals(
                Path.of("/home/me/.config/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.<String, String>of()::get, "Linux", home));
        // Absolute on every OS: on Windows "/xdg" alone has no drive and counts as relative
        Path xdg = Path.of("/xdg").toAbsolutePath();
        assertEquals(
                xdg.resolve("gh-luna").resolve("trusted-folders"),
                TrustedFolders.defaultFile(Map.of("XDG_CONFIG_HOME", xdg.toString())::get, "Linux", home));
        assertEquals(
                Path.of("/home/me/.config/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.of("XDG_CONFIG_HOME", "relative")::get, "Linux", home));
        assertEquals(
                Path.of("/home/me/Library/Application Support/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.<String, String>of()::get, "Mac OS X", home));
        assertEquals(
                Path.of("/roaming/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.of("APPDATA", "/roaming")::get, "Windows 11", home));
    }
}
