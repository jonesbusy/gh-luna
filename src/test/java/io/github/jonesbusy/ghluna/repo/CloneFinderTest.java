package io.github.jonesbusy.ghluna.repo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Scans real folder trees, with a fake remote reader so no git binary is needed. */
class CloneFinderTest {

    @TempDir
    Path root;

    private final Map<Path, List<Remote>> remotes = new HashMap<>();

    private CloneFinder finder() {
        return new CloneFinder(clone -> remotes.getOrDefault(clone, List.of()));
    }

    /** Makes a clone folder with a GitHub origin. */
    private Path clone(String relative, String url) throws IOException {
        Path dir = root.resolve(relative);
        Files.createDirectories(dir.resolve(".git"));
        remotes.put(dir.toAbsolutePath().normalize(), List.of(new Remote("origin", url)));
        return dir;
    }

    private Path folder(String relative) throws IOException {
        return Files.createDirectories(root.resolve(relative));
    }

    @Test
    void findsFlatAndNestedClonesUpToDepthThree() throws IOException {
        clone("flat", "git@github.com:me/flat.git");
        clone("group/nested", "git@github.com:me/nested.git");
        clone("a/b/deep", "git@github.com:me/deep.git");
        clone("a/b/c/too-deep", "git@github.com:me/too-deep.git");

        List<RepoRef> found = finder().scan(root, CloneFinder.DEFAULT_DEPTH).stream()
                .map(LocalClone::repo)
                .toList();
        assertEquals(List.of(new RepoRef("me", "deep"), new RepoRef("me", "flat"), new RepoRef("me", "nested")), found);
    }

    @Test
    void skipsHiddenFoldersAndBuildOutput() throws IOException {
        clone(".hidden/repo", "git@github.com:me/hidden.git");
        clone("node_modules/pkg", "git@github.com:me/pkg.git");
        clone("target/copy", "git@github.com:me/copy.git");
        assertTrue(finder().scan(root, CloneFinder.DEFAULT_DEPTH).isEmpty());
    }

    @Test
    void skipsFoldersThatAreNotGitHubClones() throws IOException {
        clone("elsewhere", "/srv/git/elsewhere.git");
        folder("plain");
        assertTrue(finder().scan(root, CloneFinder.DEFAULT_DEPTH).isEmpty());
    }

    @Test
    void aWorktreeCountsOnceAndTheMainCloneIsKept() throws IOException {
        // "a-worktree" sorts before "main", so without the preference the worktree would win
        Path worktree = folder("a-worktree");
        // A linked worktree has a .git file, not a directory
        Files.writeString(worktree.resolve(".git"), "gitdir: /elsewhere/.git/worktrees/feature\n");
        remotes.put(worktree.toAbsolutePath().normalize(), List.of(new Remote("origin", "git@github.com:me/repo.git")));
        Path main = clone("main", "git@github.com:me/repo.git");

        List<LocalClone> found = finder().scan(root, CloneFinder.DEFAULT_DEPTH);
        assertEquals(1, found.size());
        assertEquals(main.toAbsolutePath().normalize(), found.get(0).path());
    }

    @Test
    void enclosingFindsTheCloneAboveTheStartFolder() throws IOException {
        Path repo = clone("repo", "git@github.com:me/repo.git");
        Path inside = folder("repo/src/main/java");
        LocalClone found = finder().enclosing(inside).orElseThrow();
        assertEquals(new RepoRef("me", "repo"), found.repo());
        assertEquals(repo.toAbsolutePath().normalize(), found.path());
    }

    @Test
    void enclosingIgnoresACloneWithoutAGitHubRemote() throws IOException {
        clone("elsewhere", "/srv/git/elsewhere.git");
        assertTrue(finder().enclosing(folder("elsewhere/src")).isEmpty());
    }

    @Test
    void aForkCloneOpensOnOriginAndNamesItsParentToo() throws IOException {
        Path fork = clone("project", "git@github.com:me/project.git");
        remotes.put(
                fork.toAbsolutePath().normalize(),
                List.of(
                        new Remote("origin", "git@github.com:me/project.git"),
                        new Remote("upstream", "https://github.com/them/project")));
        RepoRef mine = new RepoRef("me", "project");
        RepoRef parent = new RepoRef("them", "project");

        LocalClone scanned = finder().scan(root, CloneFinder.DEFAULT_DEPTH).getFirst();
        LocalClone enclosing = finder().enclosing(folder("project/src")).orElseThrow();

        for (LocalClone found : List.of(scanned, enclosing)) {
            assertEquals(mine, found.repo());
            assertEquals("origin", found.remote().remote().name());
            assertEquals(List.of(mine, parent), found.repos());
            assertTrue(found.names(parent));
            assertFalse(found.names(new RepoRef("other", "project")));
        }
    }

    @Test
    void aNewCloneGoesBesideTheCloneGhLunaRunsIn() throws IOException {
        Path repo = clone("code/repo", "git@github.com:me/repo.git");
        Path code = root.resolve("code").toAbsolutePath().normalize();
        assertEquals(code, CloneFinder.cloneRoot(repo));
        assertEquals(code, CloneFinder.cloneRoot(folder("code/repo/src/main")));
        assertEquals(code, CloneFinder.cloneRoot(code));
    }

    @Test
    void aNewCloneFromALinkedWorktreeGoesBesideItsMainClone() throws IOException {
        Path repo = clone("code/repo", "git@github.com:me/repo.git");
        Path code = root.resolve("code").toAbsolutePath().normalize();
        Path worktree = folder("data/worktrees/repo-1/feat-x");
        Files.writeString(
                worktree.resolve(".git"), "gitdir: " + repo.toAbsolutePath().normalize() + "/.git/worktrees/feat-x\n");
        assertEquals(code, CloneFinder.cloneRoot(worktree));

        // A submodule has a .git file too: it is a repository of its own
        Path submodule = folder("code/repo/sub");
        Files.writeString(submodule.resolve(".git"), "gitdir: ../.git/modules/sub\n");
        assertEquals(code.resolve("repo"), CloneFinder.cloneRoot(submodule));
    }

    @Test
    void parsesFetchLinesOfGitRemoteVerbose() {
        String output = """
                origin\tgit@github.com:me/fork.git (fetch)
                origin\tgit@github.com:me/fork.git (push)
                upstream\thttps://github.com/them/project (fetch)
                upstream\thttps://github.com/them/project (push)
                """;
        assertEquals(
                List.of(
                        new Remote("origin", "git@github.com:me/fork.git"),
                        new Remote("upstream", "https://github.com/them/project")),
                CloneFinder.parseRemoteVerbose(output));
    }

    @Test
    void aPartialCloneNamesItsFilterAfterItsRemote() {
        assertEquals(
                List.of(new Remote("origin", "https://github.com/me/big.git")),
                CloneFinder.parseRemoteVerbose("origin\thttps://github.com/me/big.git (fetch) [blob:none]\n"
                        + "origin\thttps://github.com/me/big.git (push)\n"));
    }
}
