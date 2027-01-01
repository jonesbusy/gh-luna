package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** The stash, remote and worktree changes, on real repositories in a temporary folder. */
class CloneChangeTest {

    @TempDir
    Path dir;

    private Map<String, String> environment;

    private Git git;

    @BeforeEach
    void isolateGit() throws IOException {
        Path config =
                Files.writeString(Files.createDirectories(dir.resolve("home")).resolve(".gitconfig"), """
                [user]
                	name = test
                	email = test@example.com
                [commit]
                	gpgsign = false
                [init]
                	defaultBranch = main
                [core]
                	hooksPath = /dev/null
                """);
        environment = Map.of(
                "GIT_AUTHOR_NAME", "test",
                "GIT_AUTHOR_EMAIL", "test@example.com",
                "GIT_COMMITTER_NAME", "test",
                "GIT_COMMITTER_EMAIL", "test@example.com",
                "GIT_CONFIG_GLOBAL", config.toString(),
                "GIT_CONFIG_NOSYSTEM", "1",
                "HOME", config.getParent().toString(),
                "XDG_CONFIG_HOME", config.getParent().toString());
        git = new Git("git", environment);
    }

    private String run(Path where, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(where.toFile()).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), "git " + List.of(arguments) + ": " + output);
        return output;
    }

    /** A clone of a bare repository with one commit, so pushes have somewhere to go. */
    private Path aClone() throws Exception {
        Path source = Files.createDirectories(dir.resolve("source"));
        run(source, "init", "--quiet");
        Files.writeString(source.resolve("README.md"), "one\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "first");
        run(
                dir,
                "clone",
                "--quiet",
                "--bare",
                source.toString(),
                dir.resolve("origin.git").toString());
        Path clone = dir.resolve("clone");
        git.clone(dir.resolve("origin.git").toString(), clone);
        return clone;
    }

    @Test
    void aStashTakesTheUntrackedFilesAndAnApplyKeepsIt() throws Exception {
        Path clone = aClone();
        Files.writeString(clone.resolve("README.md"), "two\n");
        Files.writeString(clone.resolve("new.txt"), "new\n");

        assertEquals("Stashed the changes as stash@{0}.", git.change(clone, new CloneChange.Stash("half done", true)));

        assertFalse(Files.exists(clone.resolve("new.txt")));
        assertEquals("one\n", Files.readString(clone.resolve("README.md")).replace("\r", ""));
        List<GitStash> stashes = git.stashes(clone);
        assertEquals(1, stashes.size());
        assertEquals("stash@{0}", stashes.getFirst().ref());
        assertEquals(Optional.of("main"), stashes.getFirst().branch());
        assertEquals("half done", stashes.getFirst().message());
        List<String> paths = git.stashDiff(clone, stashes.getFirst()).stream()
                .map(FileDiff::path)
                .sorted()
                .toList();
        assertTrue(paths.contains("README.md"), paths.toString());

        git.change(clone, new CloneChange.ApplyStash(stashes.getFirst(), false));
        assertEquals("two\n", Files.readString(clone.resolve("README.md")));
        assertTrue(Files.exists(clone.resolve("new.txt")));
        assertEquals(1, git.stashes(clone).size(), "apply keeps the stash");

        git.change(clone, new CloneChange.DropStash(git.stashes(clone).getFirst()));
        assertEquals(List.of(), git.stashes(clone));
    }

    @Test
    void aStashThatTookThePlaceOfTheOneMeantIsLeftAlone() throws Exception {
        Path clone = aClone();
        Files.writeString(clone.resolve("README.md"), "meant\n");
        git.change(clone, new CloneChange.Stash("meant", false));
        GitStash meant = git.stashes(clone).getFirst();
        Files.writeString(clone.resolve("README.md"), "newer\n");
        git.change(clone, new CloneChange.Stash("newer", false));

        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.DropStash(meant)));
        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.ApplyStash(meant, true)));

        assertEquals(2, git.stashes(clone).size());
    }

    @Test
    void aPopThatConflictsKeepsTheStashAndSaysSo() throws Exception {
        Path clone = aClone();
        Files.writeString(clone.resolve("README.md"), "mine\n");
        git.change(clone, new CloneChange.Stash("", false));
        Files.writeString(clone.resolve("README.md"), "theirs\n");
        git.commit(clone, "theirs", List.of());

        IOException conflict = assertThrows(
                IOException.class,
                () -> git.change(
                        clone, new CloneChange.ApplyStash(git.stashes(clone).getFirst(), true)));

        assertTrue(conflict.getMessage().startsWith("conflicts in 1 file, the stash was kept"), conflict.getMessage());
        assertEquals(1, git.stashes(clone).size());
    }

    @Test
    void nothingToStashIsSaid() throws Exception {
        Path clone = aClone();
        assertEquals("No local changes to stash.", git.change(clone, new CloneChange.Stash("", true)));
    }

    @Test
    void aRemoteIsAddedFetchedBlockedAndRemoved() throws Exception {
        Path clone = aClone();
        run(
                dir,
                "clone",
                "--quiet",
                "--bare",
                dir.resolve("origin.git").toString(),
                dir.resolve("fork.git").toString());

        String added = git.change(
                clone, new CloneChange.AddRemote("fork", dir.resolve("fork.git").toString()));
        assertEquals("Added the remote fork and fetched its branches.", added);
        assertEquals(
                List.of("origin", "fork"),
                git.remotes(clone).stream().map(GitRemote::name).toList());
        assertTrue(
                git.branches(clone).stream().anyMatch(branch -> branch.remotes().contains("fork")));

        GitRemote fork = git.remotes(clone).get(1);
        git.change(clone, new CloneChange.BlockRemote(fork, true));
        GitRemote blocked = git.remotes(clone).get(1);
        assertTrue(blocked.blocked());
        // git itself refuses the push: a terminal is protected too
        assertThrows(IOException.class, () -> git.push(clone, "fork", true));
        // and fetches still work
        git.fetch(clone);

        git.change(clone, new CloneChange.BlockRemote(blocked, false));
        assertFalse(git.remotes(clone).get(1).blocked());
        assertTrue(git.push(clone, "fork", true).contains("fork"));

        git.change(clone, new CloneChange.RemoveRemote("fork"));
        assertEquals(
                List.of("origin"),
                git.remotes(clone).stream().map(GitRemote::name).toList());
    }

    @Test
    void aRenamedRemoteKeepsItsBlockItsBranchesAndTheBranchesThatTrackIt() throws Exception {
        Path clone = aClone();
        String branch = git.status(clone).branch();
        git.change(clone, new CloneChange.BlockRemote(git.remotes(clone).getFirst(), true));

        assertEquals(
                "Renamed the remote origin to upstream.",
                git.change(clone, new CloneChange.RenameRemote("origin", "upstream")));

        GitRemote renamed = git.remotes(clone).getFirst();
        assertEquals("upstream", renamed.name());
        assertTrue(renamed.blocked());
        assertEquals(Optional.of("upstream/" + branch), git.status(clone).upstream());
        assertTrue(git.branches(clone).stream().anyMatch(one -> one.remotes().contains("upstream")));
        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.RenameRemote("upstream", "-x")));
    }

    @Test
    void anUnblockPutsBackThePushAddressARemoteHad() throws Exception {
        Path clone = aClone();
        run(
                clone,
                "config",
                "remote.origin.pushurl",
                dir.resolve("elsewhere.git").toString());
        GitRemote origin = git.remotes(clone).getFirst();
        assertEquals(Optional.of(dir.resolve("elsewhere.git").toString()), origin.pushUrl());

        git.change(clone, new CloneChange.BlockRemote(origin, true));
        assertTrue(git.remotes(clone).getFirst().blocked());
        git.change(clone, new CloneChange.BlockRemote(git.remotes(clone).getFirst(), false));

        assertEquals(
                Optional.of(dir.resolve("elsewhere.git").toString()),
                git.remotes(clone).getFirst().pushUrl());
        assertFalse(git.remotes(clone).getFirst().blocked());
    }

    @Test
    void aRemoteNameOrAddressGitWouldReadAsAnOptionIsRefused() throws Exception {
        Path clone = aClone();
        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.AddRemote("-x", "https://x")));
        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.AddRemote("x", "--upload-pack=y")));
        assertThrows(IOException.class, () -> git.change(clone, new CloneChange.AddRemote("x", "ext::sh -c y")));
    }

    @Test
    void aWorktreeIsAddedForANewBranchListedAndRemoved() throws Exception {
        Path clone = aClone();
        Path folder = dir.resolve("clone.worktrees").resolve("feat-x");

        git.change(clone, new CloneChange.AddWorktree(folder, "feat/x", true));

        List<GitWorktree> worktrees = git.worktrees(clone);
        assertEquals(2, worktrees.size());
        assertTrue(worktrees.getFirst().main());
        assertEquals(Optional.of("feat/x"), worktrees.get(1).branch());
        assertEquals(folder.toRealPath(), worktrees.get(1).path().toRealPath());

        git.change(
                clone,
                new CloneChange.RemoveWorktrees(List.of(git.worktrees(clone).get(1))));
        assertEquals(1, git.worktrees(clone).size());
        assertThrows(
                IOException.class,
                () -> git.change(
                        clone,
                        new CloneChange.RemoveWorktrees(
                                List.of(git.worktrees(clone).getFirst()))));
    }

    @Test
    void aWorktreeWithChangesIsRemovedAndItsBranchStays() throws Exception {
        Path clone = aClone();
        Path folder = dir.resolve("dirty");
        git.change(clone, new CloneChange.AddWorktree(folder, "task", true));
        Files.writeString(folder.resolve("untracked"), "local");
        try (var tracked = Files.list(folder)) {
            Path file = tracked.filter(
                            path -> Files.isRegularFile(path) && !path.endsWith(".git") && !path.endsWith("untracked"))
                    .findFirst()
                    .orElseThrow();
            Files.writeString(file, "edited");
        }

        git.change(
                clone,
                new CloneChange.RemoveWorktrees(List.of(git.worktrees(clone).get(1))));

        assertFalse(Files.exists(folder));
        assertTrue(Files.isDirectory(clone));
        run(clone, "rev-parse", "--verify", "refs/heads/task");
    }

    @Test
    void aWorktreeThatSwitchedBranchSinceItWasConfirmedIsLeft() throws Exception {
        Path clone = aClone();
        Path folder = dir.resolve("moved");
        git.change(clone, new CloneChange.AddWorktree(folder, "task", true));
        var remove =
                new CloneChange.RemoveWorktrees(List.of(git.worktrees(clone).get(1)));
        run(folder, "switch", "-c", "other");

        IOException moved = assertThrows(IOException.class, () -> git.change(clone, remove));

        assertTrue(moved.getMessage().contains("changed since you confirmed"), moved.getMessage());
        assertTrue(Files.isDirectory(folder));
    }

    @Test
    void severalWorktreesGoAtOnceAndTheLockedOneIsLeft() throws Exception {
        Path clone = aClone();
        List<Path> folders = new ArrayList<>();
        for (String name : List.of("a", "b", "c", "d", "locked")) {
            run(clone, "branch", name);
            Path folder = dir.resolve(name);
            folders.add(folder);
            git.change(clone, new CloneChange.AddWorktree(folder, name, false));
        }
        Files.writeString(folders.get(1).resolve("work.txt"), "unsaved\n");
        run(clone, "worktree", "lock", folders.get(4).toString());
        try (var files = Files.walk(folders.get(3))) {
            files.sorted(Comparator.reverseOrder())
                    .forEach(path -> path.toFile().delete());
        }
        List<GitWorktree> all = git.worktrees(clone);
        assertEquals(6, all.size());
        List<Integer> ended = new CopyOnWriteArrayList<>();

        IOException partial = assertThrows(
                IOException.class,
                () -> git.change(clone, new CloneChange.RemoveWorktrees(all.subList(1, 6)), (done, total) -> {
                    assertEquals(5, total);
                    ended.add(done);
                }));

        assertTrue(partial.getMessage().startsWith("removed 4 of 5 worktrees, left:"), partial.getMessage());
        assertTrue(partial.getMessage().contains("locked"), partial.getMessage());
        assertEquals(5, ended.size());
        assertEquals(5, ended.stream().max(Integer::compare).orElseThrow());
        List<GitWorktree> left = git.worktrees(clone);
        assertEquals(2, left.size());
        assertEquals(folders.get(4).toRealPath(), left.get(1).path().toRealPath());
    }

    @Test
    void aWorktreeRefusedJustBeforeItsRemovalStaysAndTheSummarySaysWhy() throws Exception {
        Path clone = aClone();
        for (String name : List.of("a", "b", "c")) {
            git.change(clone, new CloneChange.AddWorktree(dir.resolve(name), name, true));
        }
        List<GitWorktree> all = git.worktrees(clone);
        Kept.Check<GitWorktree> check = worktree ->
                worktree.branch().equals(Optional.of("b")) ? Optional.of("an agent works there") : Optional.empty();

        IOException partial = assertThrows(
                IOException.class,
                () -> git.change(
                        clone,
                        new CloneChange.RemoveWorktrees(all.subList(1, 3), List.of(new Kept("/c", "marked"))),
                        (done, total) -> {},
                        check));

        assertEquals(
                "removed 1 of 3 worktrees, left: " + all.get(2).path() + ": an agent works there; /c: marked",
                partial.getMessage());
        assertEquals(
                List.of("main", "b", "c"),
                git.worktrees(clone).stream().map(GitWorktree::what).toList());
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the stand-in for git is a shell script")
    void aRemovalThatFailsBesideAnotherIsTriedAgainAlone() throws Exception {
        Path clone = aClone();
        for (String name : List.of("a", "b")) {
            git.change(clone, new CloneChange.AddWorktree(dir.resolve(name), name, true));
        }
        Path script = Files.writeString(dir.resolve("racing-git"), """
                #!/bin/sh
                case "$*" in
                *"worktree remove"*/b)
                    if mkdir "%s" 2>/dev/null; then
                        echo "fatal: failed to read .git/worktrees/a/commondir: No such file or directory" >&2
                        exit 128
                    fi ;;
                esac
                exec git "$@"
                """.formatted(dir.resolve("raced")));
        assertTrue(script.toFile().setExecutable(true));
        Git racing = new Git(script.toString(), environment);

        String done = racing.change(
                clone, new CloneChange.RemoveWorktrees(git.worktrees(clone).subList(1, 3)));

        assertEquals("Removed 2 worktrees.", done);
        assertTrue(Files.isDirectory(dir.resolve("raced")));
        assertEquals(1, git.worktrees(clone).size());
    }

    @Test
    void aWorktreeWhoseFolderIsGoneIsPruned() throws Exception {
        Path clone = aClone();
        run(clone, "branch", "side");
        Path folder = dir.resolve("side");
        git.change(clone, new CloneChange.AddWorktree(folder, "side", false));
        try (var files = Files.walk(folder)) {
            files.sorted(Comparator.reverseOrder())
                    .forEach(path -> path.toFile().delete());
        }
        assertTrue(git.worktrees(clone).get(1).prunable().isPresent());

        git.change(clone, new CloneChange.PruneWorktrees());

        assertEquals(1, git.worktrees(clone).size());
    }

    @Test
    void aBranchTrackingOneRemoteIsPushedToAnotherAndKeepsItsUpstream() throws Exception {
        Path clone = aClone();
        run(
                dir,
                "clone",
                "--quiet",
                "--bare",
                dir.resolve("origin.git").toString(),
                dir.resolve("fork.git").toString());
        run(clone, "remote", "add", "fork", dir.resolve("fork.git").toString());
        Files.writeString(clone.resolve("README.md"), "two\n");
        git.commit(clone, "second", List.of());

        String message = git.push(clone, "fork", true);

        assertEquals("Pushed main to fork; it still tracks origin.", message);
        assertEquals(Optional.of("origin/main"), git.status(clone).upstream());
        assertEquals(1, git.status(clone).ahead(), "origin has not got it");
    }

    /** The clone of a user who added their fork beside the parent, whose main follows no remote. */
    private Path anUntrackedMain() throws Exception {
        Path clone = aClone();
        run(dir, "clone", "--quiet", "--bare", "origin.git", "fork.git");
        run(clone, "remote", "add", "fork", dir.resolve("fork.git").toString());
        run(clone, "branch", "--unset-upstream", "main");
        return clone;
    }

    @Test
    void aBranchThatPullsFromNowhereIsFoundAndRepaired() throws Exception {
        Path clone = anUntrackedMain();
        assertEquals(Set.of("main"), git.untracking(clone));
        String before = run(clone, "rev-parse", "HEAD");

        // The fork was never fetched: the repair reads its branch first
        assertEquals("main now pulls from fork/main.", git.track(clone, "fork", "main"));

        assertEquals(Set.of(), git.untracking(clone));
        assertEquals(Optional.of("fork/main"), git.status(clone).upstream());
        assertEquals("fork", run(clone, "config", "branch.main.remote").strip());
        assertEquals(
                "refs/heads/main", run(clone, "config", "branch.main.merge").strip());
        assertEquals(before, run(clone, "rev-parse", "HEAD"));
    }

    @Test
    void removingTheRemoteABranchPullsFromLeavesItToRepair() throws Exception {
        Path clone = anUntrackedMain();
        git.track(clone, "fork", "main");
        git.change(clone, new CloneChange.RemoveRemote("fork"));
        assertEquals(Set.of("main"), git.untracking(clone));
    }

    @Test
    void aBranchThatNamesAMissingRemoteIsToRepairButOneThatFollowsALocalBranchIsNot() throws Exception {
        Path clone = aClone();
        run(clone, "config", "branch.main.remote", "gone");
        run(clone, "branch", "--track", "feat/x.y", "main");
        assertEquals(Set.of("main"), git.untracking(clone));
    }

    @Test
    void aRepairWorksOfflineAndRefusesARemoteWithoutTheBranch() throws Exception {
        Path clone = anUntrackedMain();
        run(clone, "remote", "set-url", "origin", dir.resolve("moved.git").toString());
        assertEquals("main now pulls from origin/main.", git.track(clone, "origin", "main"));

        run(clone, "branch", "only-here");
        assertThrows(IOException.class, () -> git.track(clone, "fork", "only-here"));
        assertThrows(IOException.class, () -> git.track(clone, "fork", "missing"));
        assertThrows(IOException.class, () -> git.track(clone, "--all", "main"));
        assertEquals(Set.of("only-here"), git.untracking(clone));
    }

    @Test
    void aFetchReadsEveryRemoteWhenGitWouldNotKnowWhichOne() throws Exception {
        Path clone = anUntrackedMain();
        run(clone, "remote", "rename", "origin", "upstream");
        git.fetch(clone);
        assertTrue(
                git.branches(clone).stream().anyMatch(branch -> branch.remotes().contains("fork")));

        run(clone, "config", "branch.main.remote", "gone");
        git.fetch(clone);
    }

    @Test
    void aBranchTwoRemotesHaveIsCreatedFromThePreferredOne() throws Exception {
        Path clone = anUntrackedMain();
        run(clone, "fetch", "--quiet", "--all");
        run(clone, "switch", "--quiet", "--create", "feat/x");
        run(clone, "branch", "--delete", "--force", "main");
        assertThrows(IOException.class, () -> git.switchTo(clone, "main"));

        git.switchTo(clone, "main", Optional.of("fork"));
        assertEquals(Optional.of("fork/main"), git.status(clone).upstream());

        // One the clone has keeps what it tracks
        git.switchTo(clone, "feat/x", Optional.of("fork"));
        git.switchTo(clone, "main", Optional.of("origin"));
        assertEquals(Optional.of("fork/main"), git.status(clone).upstream());
    }
}
