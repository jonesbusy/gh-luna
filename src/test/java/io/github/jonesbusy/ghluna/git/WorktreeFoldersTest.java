package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class WorktreeFoldersTest {

    private static final Function<String, String> NONE = name -> null;

    @Test
    void theyAreInTheUsersDataFolder() {
        Path home = Path.of("/home/me");
        Path share = Path.of("/home/me/.local/share/gh-luna/worktrees");
        assertEquals(share, WorktreeFolders.defaultRoot(NONE, "Linux", home));
        assertEquals(share, WorktreeFolders.defaultRoot(Map.of("XDG_DATA_HOME", "relative")::get, "Linux", home));
        Path xdg = Path.of("data").toAbsolutePath();
        assertEquals(
                xdg.resolve("gh-luna").resolve("worktrees"),
                WorktreeFolders.defaultRoot(Map.of("XDG_DATA_HOME", xdg.toString())::get, "Linux", home));
        assertEquals(
                Path.of("/home/me/Library/Application Support/gh-luna/worktrees"),
                WorktreeFolders.defaultRoot(NONE, "Mac OS X", home));
        assertEquals(
                Path.of("/home/me/AppData/Local/gh-luna/worktrees"),
                WorktreeFolders.defaultRoot(NONE, "Windows 11", home));
        assertEquals(
                Path.of("D:/local/gh-luna/worktrees"),
                WorktreeFolders.defaultRoot(Map.of("LOCALAPPDATA", "D:/local")::get, "Windows 11", home));
    }

    @Test
    void twoClonesOfTheSameNameHaveTheirOwnFolder() {
        WorktreeFolders folders = new WorktreeFolders(Path.of("/data"));
        Path one = folders.of(Path.of("/work/repo"));
        assertEquals(one, folders.of(Path.of("/work/other/../repo")));
        assertNotEquals(one, folders.of(Path.of("/fork/repo")));
        assertEquals(Path.of("/data"), one.getParent());
        assertTrue(one.getFileName().toString().matches("repo-[0-9a-f]{8}"), one.toString());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aLinkedDataFolderIsResolvedBeforeTheWorktreesExist(@TempDir Path temp) throws IOException {
        Path real = Files.createDirectory(temp.toRealPath().resolve("real"));
        Path link = Files.createSymbolicLink(temp.resolve("link"), real);
        assertEquals(real.resolve("gh-luna/worktrees"), WorktreeFolders.real(link.resolve("gh-luna/worktrees")));
    }
}
