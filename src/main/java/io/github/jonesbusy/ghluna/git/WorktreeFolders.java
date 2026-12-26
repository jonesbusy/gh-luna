package io.github.jonesbusy.ghluna.git;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.function.Function;

/**
 * Where gh-luna creates worktrees: under {@code root}, in one folder per clone. It is in the user's data folder, not the
 * cache, as a worktree may hold work that no commit has.
 */
public record WorktreeFolders(Path root) {

    private static final String APP = "gh-luna";

    /** The folders of the user running gh-luna. */
    public static WorktreeFolders user() {
        return new WorktreeFolders(real(
                defaultRoot(System::getenv, System.getProperty("os.name"), Path.of(System.getProperty("user.home")))));
    }

    /**
     * {@code $XDG_DATA_HOME/gh-luna/worktrees} or {@code ~/.local/share/gh-luna/worktrees} on Linux,
     * {@code ~/Library/Application Support/gh-luna/worktrees} on macOS, {@code %LOCALAPPDATA%\gh-luna\worktrees} on
     * Windows.
     */
    static Path defaultRoot(Function<String, String> environment, String osName, Path home) {
        String os = osName.toLowerCase(Locale.ROOT);
        Path base;
        if (os.contains("win")) {
            String local = environment.apply("LOCALAPPDATA");
            base = blank(local) ? home.resolve("AppData").resolve("Local") : Path.of(local);
        } else if (os.contains("mac")) {
            base = home.resolve("Library").resolve("Application Support");
        } else {
            // The XDG base directory spec says a relative XDG_DATA_HOME must be ignored
            String xdg = environment.apply("XDG_DATA_HOME");
            base = blank(xdg) || !Path.of(xdg).isAbsolute()
                    ? home.resolve(".local").resolve("share")
                    : Path.of(xdg);
        }
        return base.resolve(APP).resolve("worktrees");
    }

    /** The folder for the worktrees of {@code clone}: its name, and a hash of its path as two clones may share a name. */
    public Path of(Path clone) {
        Path folder = clone.normalize();
        String name =
                folder.getFileName() == null ? "clone" : folder.getFileName().toString();
        return root.resolve(name + "-" + hash(folder.toString().replace('\\', '/')));
    }

    /** {@code path} with the links in the part that exists resolved: git lists a worktree by its real path. */
    static Path real(Path path) {
        Path absolute = path.toAbsolutePath().normalize();
        for (Path walk = absolute; walk != null; walk = walk.getParent()) {
            try {
                return walk.toRealPath().resolve(walk.relativize(absolute)).normalize();
            } catch (IOException missing) {
                // Not created yet: its parent may be
            }
        }
        return absolute;
    }

    private static String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 4);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every Java runtime provides SHA-256", impossible);
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
