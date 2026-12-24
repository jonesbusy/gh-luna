package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.CloneFinder.RemoteReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Scans and deletes with the real git: only the folder given is ever read as a clone. */
class CloneGitTest {

    @TempDir
    Path root;

    /** The machine's git configuration is never read, so it neither helps nor breaks a test. */
    private Map<String, String> environment;

    @BeforeEach
    void isolateGit() throws IOException {
        Path config = Files.writeString(root.resolve(".gitconfig"), "");
        environment = Map.of(
                "GIT_CONFIG_GLOBAL", config.toString(),
                "GIT_CONFIG_NOSYSTEM", "1",
                "GIT_CEILING_DIRECTORIES", root.getParent().toString());
    }

    private Path repository(String relative, String url) throws Exception {
        Path folder = Files.createDirectories(root.resolve(relative));
        git(folder, "init", "--quiet");
        git(folder, "remote", "add", "origin", url);
        return folder;
    }

    private void git(Path where, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(where.toFile()).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        process.getInputStream().readAllBytes();
        assertEquals(0, process.waitFor(), "git " + List.of(arguments));
    }

    /** Reads remotes as gh-luna does, with {@code extra} as if inherited from the shell that started it. */
    private RemoteReader reader(Map<String, String> extra) {
        Map<String, String> inherited = new HashMap<>(environment);
        inherited.putAll(extra);
        return clone -> CloneFinder.gitRemotes(clone, inherited);
    }

    @Test
    void anInheritedGitDirPicksNeitherTheListedRepositoryNorTheOneDeleted() throws Exception {
        Path apple = repository("apple", "git@github.com:me/apple.git");
        Path beta = repository("beta", "git@github.com:me/beta.git");
        RemoteReader remotes = reader(Map.of("GIT_DIR", beta.resolve(".git").toString()));

        List<LocalClone> found = new CloneFinder(remotes).scan(root, CloneFinder.DEFAULT_DEPTH);

        assertEquals(
                List.of(new RepoRef("me", "apple"), new RepoRef("me", "beta")),
                found.stream().map(LocalClone::repo).toList());
        assertEquals(apple.toRealPath(), found.getFirst().path().toRealPath());
        assertThrows(
                IOException.class,
                () -> new CloneRemover(remotes)
                        .remove(apple, root, new RepoRef("me", "beta"), Set.of(new RepoRef("me", "beta"))));
        assertTrue(Files.isDirectory(apple.resolve(".git")));
    }

    @Test
    void aBrokenGitFolderInsideAnotherCloneIsNeitherListedNorDeleted() throws Exception {
        Path parent = repository("parent", "git@github.com:me/parent.git");
        Path child = Files.createDirectories(parent.resolve("child/.git")).getParent();
        Files.writeString(child.resolve("unrelated.txt"), "keep");
        RemoteReader remotes = reader(Map.of());

        List<LocalClone> found = new CloneFinder(remotes).scan(root, CloneFinder.DEFAULT_DEPTH);

        assertEquals(1, found.size());
        assertEquals(parent.toRealPath(), found.getFirst().path().toRealPath());
        assertTrue(new CloneFinder(remotes).enclosing(child).isEmpty());
        assertThrows(
                IOException.class,
                () -> new CloneRemover(remotes)
                        .remove(child, root, new RepoRef("me", "parent"), Set.of(new RepoRef("me", "parent"))));
        assertEquals("keep", Files.readString(child.resolve("unrelated.txt")));
    }

    @Test
    void aRealCloneIsStillDeleted() throws Exception {
        Path gone = repository("gone", "git@github.com:me/gone.git");
        new CloneRemover(reader(Map.of()))
                .remove(gone, root, new RepoRef("me", "gone"), Set.of(new RepoRef("me", "gone")));
        assertFalse(Files.exists(gone));
    }
}
