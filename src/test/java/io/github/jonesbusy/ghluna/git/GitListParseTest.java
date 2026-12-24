package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class GitListParseTest {

    @Test
    void stashesNameTheirBranchAndMessage() {
        List<GitStash> stashes = GitStash.parse(List.of(
                "stash@{0}\t1700000000\tOn main: half done",
                "stash@{1}\t1600000000\tWIP on feat/x: abc1234 Add a key", "nonsense", "stash@{2}\tx\tsomething else"));
        assertEquals(3, stashes.size());
        assertEquals(Optional.of("main"), stashes.get(0).branch());
        assertEquals("half done", stashes.get(0).message());
        assertEquals(
                Optional.of(Instant.ofEpochSecond(1700000000)), stashes.get(0).date());
        assertEquals(Optional.of("feat/x"), stashes.get(1).branch());
        assertEquals("Add a key", stashes.get(1).message());
        assertEquals(Optional.empty(), stashes.get(2).branch());
        assertEquals(Optional.empty(), stashes.get(2).date());
    }

    @Test
    void onlyAStashRefIsTaken() {
        assertTrue(GitStash.isRef("stash@{12}"));
        assertFalse(GitStash.isRef("stash@{-1}"));
        assertFalse(GitStash.isRef("--all"));
        assertThrows(
                IllegalArgumentException.class, () -> new GitStash("HEAD", Optional.empty(), "", Optional.empty()));
    }

    @Test
    void remotesKeepTheirPushAddressAndTheBlock() {
        List<GitRemote> remotes = GitRemote.parse(List.of(
                "remote.origin.url git@github.com:octocat/gh-luna.git",
                "remote.origin.fetch +refs/heads/*:refs/remotes/origin/*",
                "remote.my.fork.url https://github.com/me/gh-luna.git",
                "remote.my.fork.pushurl git@github.com:me/gh-luna.git",
                "remote.upstream.url https://github.com/up/gh-luna.git",
                "remote.upstream.pushurl " + GitRemote.BLOCKED_URL,
                "remote.upstream.gh-luna-pushurl https://elsewhere",
                "remote.nourl.fetch +refs/heads/*:refs/remotes/nourl/*"));
        assertEquals(
                List.of("origin", "my.fork", "upstream"),
                remotes.stream().map(GitRemote::name).toList());
        assertEquals(Optional.empty(), remotes.get(0).pushUrl());
        assertEquals(
                Optional.of("git@github.com:me/gh-luna.git"), remotes.get(1).pushUrl());
        assertTrue(remotes.get(2).blocked());
        assertEquals(Optional.empty(), remotes.get(2).pushUrl());
    }

    @Test
    void aRemoteNameMustBePlain() {
        assertTrue(GitRemote.validName("my-fork_2.x"));
        assertFalse(GitRemote.validName("-f"));
        assertFalse(GitRemote.validName("a b"));
        assertFalse(GitRemote.validName("a..b"));
        assertFalse(GitRemote.validUrl("has space"));
        assertTrue(GitRemote.validUrl("git@github.com:me/x.git"));
    }

    @Test
    void worktreesComeMainFirstWithTheirState() {
        List<GitWorktree> worktrees = GitWorktree.parse(List.of(
                "worktree /work/gh-luna",
                "HEAD 1111111111111111111111111111111111111111",
                "branch refs/heads/main",
                "",
                "worktree /work/gh-luna.worktrees/feat-x",
                "HEAD 2222222222222222222222222222222222222222",
                "branch refs/heads/feat/x",
                "locked",
                "",
                "worktree /tmp/gone",
                "HEAD 3333333333333333333333333333333333333333",
                "detached",
                "prunable gitdir file points to non-existent location"));
        assertEquals(3, worktrees.size());
        assertTrue(worktrees.get(0).main());
        assertEquals(Path.of("/work/gh-luna"), worktrees.get(0).path());
        assertEquals(Optional.of("feat/x"), worktrees.get(1).branch());
        assertEquals(Optional.of(""), worktrees.get(1).locked());
        assertFalse(worktrees.get(1).main());
        assertEquals("3333333 (detached)", worktrees.get(2).what());
        assertTrue(worktrees.get(2).prunable().isPresent());
    }

    @Test
    void theWorktreesOfABareRepositoryAreAllLinkedOnes() {
        List<GitWorktree> worktrees = GitWorktree.parse(List.of(
                "worktree /work/luna.git",
                "bare",
                "",
                "worktree /work/main",
                "HEAD 1111111111111111111111111111111111111111",
                "branch refs/heads/main"));
        assertEquals(1, worktrees.size());
        assertFalse(worktrees.getFirst().main());
    }
}
