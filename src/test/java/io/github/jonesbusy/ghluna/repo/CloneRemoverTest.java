package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Deletes throwaway folders that look like clones: never anything outside them. */
class CloneRemoverTest {

    private static final RepoRef REPO = new RepoRef("octocat", "gone");
    private static final List<Remote> REMOTES = List.of(new Remote("origin", "git@github.com:octocat/gone.git"));

    @TempDir
    Path dir;

    private Path root;
    private Path clone;
    private Path outside;
    private final CloneRemover remover = new CloneRemover(folder -> REMOTES);

    @BeforeEach
    void layout() throws IOException {
        root = Files.createDirectories(dir.resolve("git"));
        clone = Files.createDirectories(root.resolve("gone"));
        Files.createDirectories(clone.resolve(".git/objects"));
        Files.writeString(clone.resolve(".git/objects/abc"), "object");
        Files.createDirectories(clone.resolve("src/main"));
        Files.writeString(clone.resolve("src/main/App.java"), "class App {}");
        outside = Files.createDirectories(dir.resolve("precious"));
        Files.writeString(outside.resolve("keep.txt"), "keep");
    }

    @Test
    void theCloneGoesAndNothingElse() throws IOException {
        remover.remove(clone, root, REPO, Set.of(REPO));
        assertFalse(Files.exists(clone));
        assertTrue(Files.isDirectory(root));
        assertEquals("keep", Files.readString(outside.resolve("keep.txt")));
    }

    @Test
    void linksInsideAreRemovedNotFollowed() throws IOException {
        Files.createSymbolicLink(clone.resolve("to-folder"), outside);
        Files.createSymbolicLink(clone.resolve("src/to-file"), outside.resolve("keep.txt"));
        Files.createSymbolicLink(clone.resolve("dangling"), dir.resolve("nowhere"));
        remover.remove(clone, root, REPO, Set.of(REPO));
        assertFalse(Files.exists(clone));
        assertEquals("keep", Files.readString(outside.resolve("keep.txt")));
        assertEquals(1, Files.list(outside).count());
    }

    @Test
    void aLinkedCloneFolderIsRefused() throws IOException {
        Path link = Files.createSymbolicLink(root.resolve("alias"), clone);
        assertThrows(IOException.class, () -> remover.remove(link, root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")));
    }

    @Test
    void aFolderOutsideTheRootIsRefused() throws IOException {
        Files.createDirectories(outside.resolve(".git"));
        assertThrows(IOException.class, () -> remover.remove(outside, root, REPO, Set.of(REPO)));
        assertThrows(IOException.class, () -> remover.remove(root.resolve("../precious"), root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(outside.resolve("keep.txt")));
    }

    @Test
    void theRootItselfIsRefused() throws IOException {
        Files.createDirectories(root.resolve(".git"));
        assertThrows(IOException.class, () -> remover.remove(root, root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(clone));
    }

    @Test
    void aWorktreeIsRefused() throws IOException {
        Files.walk(clone.resolve(".git"))
                .sorted(Comparator.reverseOrder())
                .forEach(path -> path.toFile().delete());
        Files.writeString(clone.resolve(".git"), "gitdir: /elsewhere/.git/worktrees/gone");
        assertThrows(IOException.class, () -> remover.remove(clone, root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")));
    }

    @Test
    void aCloneOfAnotherRepositoryIsRefused() {
        CloneRemover other =
                new CloneRemover(folder -> List.of(new Remote("origin", "git@github.com:octocat/other.git")));
        assertThrows(IOException.class, () -> other.remove(clone, root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")));
    }

    @Test
    void aForkWhoseParentExistsKeepsItsClone() throws IOException {
        RepoRef parent = new RepoRef("them", "gone");
        CloneRemover fork = new CloneRemover(folder -> List.of(
                new Remote("origin", "git@github.com:octocat/gone.git"),
                new Remote("upstream", "git@github.com:them/gone.git")));
        assertThrows(IOException.class, () -> fork.remove(clone, root, REPO, Set.of(REPO)));
        assertThrows(IOException.class, () -> fork.remove(clone, root, parent, Set.of(parent)));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")));

        fork.remove(clone, root, parent, Set.of(REPO, parent));
        assertFalse(Files.exists(clone));
    }

    @Test
    void githubIsAskedAboutTheForkAndItsParent() throws IOException {
        RepoRef parent = new RepoRef("them", "gone");
        CloneRemover fork = new CloneRemover(folder -> List.of(
                new Remote("origin", "git@github.com:octocat/gone.git"),
                new Remote("upstream", "git@github.com:them/gone.git")));
        List<RepoRef> asked = new ArrayList<>();

        IOException kept = assertThrows(
                IOException.class,
                () -> fork.confirmGone(clone, REPO, repo -> {
                    asked.add(repo);
                    return repo.equals(REPO);
                }));

        assertEquals(List.of(REPO, parent), asked);
        assertTrue(kept.getMessage().contains("them/gone"), kept.getMessage());
        assertEquals(Set.of(REPO, parent), fork.confirmGone(clone, parent, repo -> true));
        assertThrows(IOException.class, () -> fork.confirmGone(clone, new RepoRef("other", "gone"), repo -> true));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")), "asking deletes nothing");
    }

    @Test
    void aRepositoryNotConfirmedGoneKeepsItsClone() {
        assertThrows(IOException.class, () -> remover.remove(clone, root, REPO, Set.of()));
        assertTrue(Files.exists(clone.resolve("src/main/App.java")));
    }

    @Test
    void aFolderWithoutAGitHubRemoteIsRefused() {
        CloneRemover none = new CloneRemover(folder -> List.of());
        assertThrows(IOException.class, () -> none.remove(clone, root, REPO, Set.of(REPO)));
        assertTrue(Files.exists(clone));
    }
}
