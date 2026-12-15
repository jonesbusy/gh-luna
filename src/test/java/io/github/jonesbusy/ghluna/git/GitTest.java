package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real git against a throwaway source repository and clones of it. */
class GitTest {

    @TempDir
    Path dir;

    private final Git git = new Git();

    private static void run(Path where, String... arguments) throws Exception {
        List<String> command = new java.util.ArrayList<>(List.of(
                "git",
                "-c",
                "user.name=test",
                "-c",
                "user.email=test@example.com",
                "-c",
                "commit.gpgsign=false",
                "-c",
                "init.defaultBranch=main"));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command)
                .directory(where.toFile())
                .redirectErrorStream(true)
                .start();
        process.getInputStream().readAllBytes();
        assertEquals(0, process.waitFor(), "git " + List.of(arguments));
    }

    private Path source() throws Exception {
        Path source = dir.resolve("source");
        Files.createDirectories(source);
        run(source, "init", "--quiet");
        Files.writeString(source.resolve("README.md"), "one\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "first");
        return source;
    }

    @Test
    void filesListTheWorkingTreeWithoutGitOrIgnoredFiles() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve(".gitignore"), "target/\n");
        Files.createDirectories(clone.resolve("target"));
        Files.writeString(clone.resolve("target/out.class"), "x");
        Files.createDirectories(clone.resolve("src"));
        Files.writeString(clone.resolve("src/Café.java"), "class A {}");
        assertEquals(
                List.of(".gitignore", "README.md", "src/Café.java"),
                git.files(clone).stream().sorted().toList());
    }

    @Test
    void aFreshCloneIsCleanAndTracksTheRemote() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        GitStatus status = git.status(clone);
        assertEquals("main", status.branch());
        assertTrue(status.upstream().isPresent());
        assertTrue(status.clean());
        assertEquals(0, status.ahead());
        assertEquals(0, status.behind());
    }

    @Test
    void newFilesAndLocalCommitsShowInTheStatus() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("notes.txt"), "local\n");
        assertEquals(1, git.status(clone).untracked());
        assertFalse(git.status(clone).clean());

        Files.delete(clone.resolve("notes.txt"));
        run(clone, "commit", "--quiet", "--allow-empty", "-m", "local");
        assertEquals(1, git.status(clone).ahead());
    }

    @Test
    void pullFastForwardsFromTheUpstream() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("README.md"), "two\n");
        run(source, "commit", "--quiet", "-am", "second");

        // Before a fetch the clone does not know about the new commit
        assertEquals(0, git.status(clone).behind());
        git.fetch(clone);
        assertEquals(1, git.status(clone).behind());
        git.pull(clone);
        assertEquals(0, git.status(clone).behind());
        // Windows may check the file out with CRLF (core.autocrlf)
        assertEquals("two\n", Files.readString(clone.resolve("README.md")).replace("\r\n", "\n"));
    }

    @Test
    void aReadThatIsNotARepositoryFailsWithGitsReason() {
        IOException failure = assertThrows(IOException.class, () -> git.status(dir));
        assertFalse(failure.getMessage().isBlank());
    }

    @Test
    void resetDropsLocalChangesAndCommitsButKeepsUntrackedFiles() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("README.md"), "changed\n");
        run(clone, "commit", "--quiet", "-am", "local");
        Files.writeString(clone.resolve("README.md"), "changed again\n");
        Files.writeString(clone.resolve("notes.txt"), "mine\n");

        git.reset(clone);

        assertEquals("one\n", Files.readString(clone.resolve("README.md")));
        assertTrue(Files.exists(clone.resolve("notes.txt")));
        GitStatus status = git.status(clone);
        assertEquals(0, status.ahead());
        assertEquals(0, status.changed());
    }

    @Test
    void resetWithoutAnUpstreamIsRefusedByGit() throws Exception {
        Path source = source();
        assertThrows(IOException.class, () -> git.reset(source));
    }

    @Test
    void branchesListLocalAndRemoteBranchesOnce() throws Exception {
        Path source = source();
        run(source, "branch", "feature/login");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "local-only");

        assertEquals(List.of("feature/login", "local-only", "main"), git.branches(clone));
        assertTrue(git.hasUpstream(clone));
    }

    @Test
    void switchingToARemoteBranchTracksItSoItCanBeUpdated() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.switchTo(clone, "feature");
        assertEquals("feature", git.status(clone).branch());
        assertTrue(git.hasUpstream(clone));
        run(clone, "switch", "--quiet", "-c", "solo");
        assertFalse(git.hasUpstream(clone));
    }

    @Test
    void branchNamesDropTheRemoteAndItsHead() {
        assertEquals(
                List.of("a", "b/c"),
                Git.branchNames(List.of(
                        "refs/heads/a",
                        "refs/remotes/origin/HEAD",
                        "refs/remotes/origin/a",
                        "refs/remotes/origin/b/c")));
    }
}
