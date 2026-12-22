package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

    @Test
    void aTrustedFolderIsRememberedForTheNextRun() throws Exception {
        Path file = dir.resolve("config").resolve("trusted-folders");
        Path folder = Files.createDirectories(dir.resolve("clone")).toRealPath();
        TrustedFolders first = TrustedFolders.at(file);
        assertFalse(first.contains(folder));

        first.add(folder);
        first.add(folder);

        assertTrue(first.contains(folder));
        assertTrue(TrustedFolders.at(file).contains(folder));
        assertEquals(List.of(folder.toString()), Files.readAllLines(file));
        assertFalse(TrustedFolders.at(file).contains(folder.resolve("inner")));
    }

    @Test
    void withoutAFileTheTrustLastsForThisRun() throws Exception {
        TrustedFolders folders = TrustedFolders.none();
        Path folder = dir.toRealPath();
        folders.add(folder);
        assertTrue(folders.contains(folder));
    }

    @Test
    void theFileIsInTheUsersConfigurationFolder() {
        Path home = Path.of("/home/me");
        assertEquals(
                Path.of("/home/me/.config/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.<String, String>of()::get, "Linux", home));
        assertEquals(
                Path.of("/xdg/gh-luna/trusted-folders"),
                TrustedFolders.defaultFile(Map.of("XDG_CONFIG_HOME", "/xdg")::get, "Linux", home));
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
