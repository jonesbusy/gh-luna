package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.Signature;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Runs the real git against a throwaway source repository and clones of it. */
class GitTest {

    @TempDir
    Path dir;

    /**
     * git's configuration for these tests alone: the machine's global and system files are never read, so its
     * identity, signing, hooks or default branch neither help nor break a test.
     */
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
                [tag]
                	gpgsign = false
                [init]
                	defaultBranch = main
                [core]
                	hooksPath = /dev/null
                """);
        // git ranks GIT_AUTHOR_* and GIT_COMMITTER_* above user.name and user.email, so a shell that exports them
        // would otherwise author the test commits.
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

    private void run(Path where, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(where.toFile()).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        process.getInputStream().readAllBytes();
        assertEquals(0, process.waitFor(), "git " + List.of(arguments));
    }

    private String head(Path where) throws Exception {
        ProcessBuilder builder = new ProcessBuilder("git", "rev-parse", "HEAD").directory(where.toFile());
        builder.environment().putAll(environment);
        Process process = builder.start();
        String sha = new String(process.getInputStream().readAllBytes()).strip();
        assertEquals(0, process.waitFor());
        return sha;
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
    void blameNamesTheCommitOfEachLineAndLinesNotCommittedYet() throws Exception {
        Path source = source();
        Files.writeString(source.resolve("README.md"), "one\ntwo\n");
        run(source, "commit", "--quiet", "-am", "second");
        Files.writeString(source.resolve("README.md"), "one\ntwo\nthree\n");

        Blame blame = git.blame(source, "README.md");

        assertEquals(3, blame.ranges().size());
        assertEquals("first", blame.at(1).orElseThrow().commit().headline());
        assertEquals("test", blame.at(1).orElseThrow().commit().author());
        assertEquals("second", blame.at(2).orElseThrow().commit().headline());
        assertFalse(blame.at(3).orElseThrow().committed());
    }

    @Test
    void showGivesTheFilesACommitChangedAndRefusesAnythingButAFullSha() throws Exception {
        Path source = source();
        Files.writeString(source.resolve("README.md"), "one\ntwo\n");
        run(source, "commit", "--quiet", "-am", "second");
        String sha = git.blame(source, "README.md").at(2).orElseThrow().commit().sha();

        List<FileDiff> files = git.show(source, sha);

        assertEquals(List.of("README.md"), files.stream().map(FileDiff::path).toList());
        assertThrows(IOException.class, () -> git.show(source, "--output=/tmp/x"));
    }

    /** main and feat/x from one commit, merged on main, with a tag, a remote branch and a stash. */
    private Path merged() throws Exception {
        Path source = source();
        run(source, "switch", "--quiet", "-c", "feat/x");
        Files.writeString(source.resolve("x.txt"), "x\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "on x");
        run(source, "switch", "--quiet", "main");
        Files.writeString(source.resolve("README.md"), "one\ntwo\n");
        run(source, "commit", "--quiet", "-am", "on main");
        run(source, "merge", "--quiet", "--no-ff", "-m", "merge x", "feat/x");
        run(source, "tag", "v1");
        run(source, "update-ref", "refs/remotes/origin/main", "HEAD~1");
        run(source, "symbolic-ref", "refs/remotes/origin/HEAD", "refs/remotes/origin/main");
        Files.writeString(source.resolve("README.md"), "stashed\n");
        run(source, "stash", "--quiet");
        return source;
    }

    private static List<String> headlines(GitLog log) {
        return log.commits().stream().map(Commit::headline).toList();
    }

    @Test
    void logFlagsOnlyUnpushedUnsignedCommitsEvenWithoutAVerifier() throws Exception {
        Path source = source();
        run(source, "update-ref", "refs/remotes/origin/main", "HEAD");
        run(source, "commit", "--allow-empty", "-m", "unsigned", "-m", "gpgsig fake");
        Path key = dir.resolve("signing");
        assertEquals(
                0,
                new ProcessBuilder("ssh-keygen", "-q", "-t", "ed25519", "-N", "", "-f", key.toString())
                        .start()
                        .waitFor());
        run(
                source,
                "-c",
                "gpg.format=ssh",
                "-c",
                "user.signingkey=" + key,
                "commit",
                "-S",
                "--allow-empty",
                "-m",
                "signed");
        run(source, "config", "--global", "gpg.ssh.program", "missing-verifier");
        run(source, "config", "log.showSignature", "true");

        List<Commit> commits = git.log(source, Optional.empty(), 0).commits();
        assertEquals(Optional.of(Signature.LOCAL_SIGNED), commits.getFirst().signature());
        assertEquals(Optional.of(Signature.LOCAL_UNSIGNED), commits.get(1).signature());
        assertTrue(commits.getLast().signature().isEmpty());
        assertEquals(
                Optional.of(Signature.LOCAL_UNSIGNED),
                git.search(source, Optional.empty(), "unsigned", 0)
                        .commits()
                        .getFirst()
                        .signature());
    }

    @Test
    void logListsEveryBranchAndTagWithTheirNamesAndLeavesTheStashOut() throws Exception {
        Path source = merged();

        GitLog log = git.log(source, Optional.empty(), 0);

        assertEquals(4, log.commits().size());
        assertEquals("merge x", log.commits().getFirst().headline());
        assertEquals("first", log.commits().getLast().headline());
        assertEquals(2, log.commits().getFirst().parents().size());
        assertEquals("test", log.commits().getFirst().author());
        assertTrue(log.commits().getFirst().authoredAt().isAfter(Instant.EPOCH));
        List<GitLog.Ref> onHead = log.names().get(head(source));
        assertTrue(onHead.contains(new GitLog.Ref(GitLog.Kind.LOCAL, "main", true)), onHead.toString());
        assertTrue(onHead.contains(new GitLog.Ref(GitLog.Kind.TAG, "v1", false)), onHead.toString());
        assertEquals(
                List.of("main", "feat/x", "origin/main", "v1"),
                log.refs().stream()
                        .sorted(Comparator.comparing(GitLog.Ref::kind).thenComparing(ref -> !ref.head()))
                        .map(GitLog.Ref::name)
                        .toList());
        assertFalse(log.more());
        assertEquals(Set.of(), log.cut());
    }

    @Test
    void logOfOneBranchLeavesTheOthersOutAndSkipsWhatWasRead() throws Exception {
        Path source = merged();
        GitLog.Ref branch = new GitLog.Ref(GitLog.Kind.LOCAL, "feat/x", false);

        assertEquals(List.of("on x", "first"), headlines(git.log(source, Optional.of(branch), 0)));
        assertEquals(List.of("first"), headlines(git.log(source, Optional.of(branch), 1)));
    }

    @Test
    void searchFindsTheMessagesOfTheWholeHistoryIgnoringCaseAndLiterally() throws Exception {
        Path source = source();
        for (String message : List.of("Fix a.b\n\nCloses the LEAK", "fix aXb", "other")) {
            run(source, "commit", "--quiet", "--allow-empty", "-m", message);
        }

        GitLog fixes = git.search(source, Optional.empty(), "fix A.B", 0);

        assertEquals(List.of("Fix a.b"), headlines(fixes), "a dot is a dot");
        assertEquals("Closes the LEAK", fixes.commits().getFirst().body());
        assertEquals(List.of("Fix a.b"), headlines(git.search(source, Optional.empty(), "leak", 0)));
        assertEquals(List.of("fix aXb", "Fix a.b"), headlines(git.search(source, Optional.empty(), "fix", 0)));
        assertEquals(List.of("Fix a.b"), headlines(git.search(source, Optional.empty(), "fix", 1)));
        assertEquals(List.of(), headlines(git.search(source, Optional.empty(), "--all", 0)));
    }

    @Test
    void pointedToGivesTheCommitOfEachTagAloneWithItsNames() throws Exception {
        Path source = merged();
        GitLog.Ref tag = new GitLog.Ref(GitLog.Kind.TAG, "v1", false);

        GitLog log = git.pointedTo(source, List.of(tag));

        assertEquals(List.of("merge x"), headlines(log));
        assertTrue(log.names().get(head(source)).contains(tag));
    }

    @Test
    void logOfADetachedHeadNamesIt() throws Exception {
        Path source = source();
        run(source, "switch", "--quiet", "--detach");
        Files.writeString(source.resolve("README.md"), "two\n");
        run(source, "commit", "--quiet", "-am", "on no branch");

        GitLog log = git.log(source, Optional.empty(), 0);

        assertEquals(List.of("on no branch", "first"), headlines(log));
        assertEquals(
                List.of(new GitLog.Ref(GitLog.Kind.HEAD, "HEAD", true)),
                log.names().get(head(source)));
    }

    @Test
    void logOfARepositoryWithoutACommitIsEmpty() throws Exception {
        Path empty = Files.createDirectories(dir.resolve("empty"));
        run(empty, "init", "--quiet");

        GitLog log = git.log(empty, Optional.empty(), 0);

        assertEquals(List.of(), log.commits());
        assertEquals(List.of(), log.refs());
    }

    @Test
    void logOfAShallowCloneSaysWhereItsHistoryIsCut() throws Exception {
        Path source = merged();
        Path clone = dir.resolve("shallow");
        run(dir, "clone", "--quiet", "--depth", "1", source.toUri().toString(), clone.toString());

        GitLog log = git.log(clone, Optional.empty(), 0);

        assertEquals(List.of("merge x"), headlines(log));
        assertEquals(Set.of(head(clone)), log.cut());
    }

    @Test
    void statsCountTheHistoryTheRefsAndTheSizeStepByStep() throws Exception {
        Path source = merged();
        List<RepoStats> parts = new ArrayList<>();

        RepoStats stats = git.stats(source, parts::add);

        assertTrue(stats.fromClone());
        assertEquals(Optional.of("main"), stats.branch());
        assertEquals(Optional.of(4L), stats.history().commits());
        assertTrue(stats.history().first().isPresent());
        assertTrue(stats.latest().isPresent());
        assertEquals(Optional.of(1), stats.history().contributors());
        assertEquals(Optional.of(2), stats.branches());
        assertEquals(Optional.of(1), stats.remoteBranches(), "a remote's HEAD is no branch");
        assertEquals(Optional.of(1), stats.tags());
        assertTrue(stats.size().orElseThrow() > 0);
        assertEquals(Optional.of(RepoStats.HashAlgorithm.SHA1), stats.hash());
        assertEquals(Optional.of("files"), stats.refStorage());
        assertEquals(RepoStats.History.UNREAD, parts.getFirst().history(), "the quick figures come first");

        parts.clear();
        assertEquals(stats, git.stats(source, parts::add));
        assertEquals(List.of(), parts, "the history of the same head is not walked again");
    }

    @Test
    void aSha256RepositoryIsReadAsAnyOther() throws Exception {
        Path source = Files.createDirectories(dir.resolve("sha256"));
        run(source, "init", "--quiet", "--object-format=sha256");
        Files.writeString(source.resolve("README.md"), "one\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "first");
        Files.writeString(source.resolve("README.md"), "one\ntwo\n");
        run(source, "commit", "--quiet", "-am", "second");
        String head = head(source);
        assertEquals(64, head.length());

        assertEquals(
                Optional.of(RepoStats.HashAlgorithm.SHA256),
                git.stats(source, ignored -> {}).hash());
        assertEquals(List.of("second", "first"), headlines(git.log(source, Optional.empty(), 0)));
        assertEquals(1, git.show(source, head).size());
        Blame blame = git.blame(source, "README.md");
        assertEquals(head, blame.at(2).orElseThrow().commit().sha());
        assertEquals("first", blame.at(1).orElseThrow().commit().headline());
        git.createTag(source, "v1", Optional.of(head), Optional.empty());
        assertEquals(List.of("v1"), tagNames(source));
        assertEquals("main", git.status(source).branch());

        Path clone = dir.resolve("sha256-clone");
        run(dir, "clone", "--quiet", source.toUri().toString(), clone.toString());
        Files.writeString(source.resolve("README.md"), "three\n");
        run(source, "commit", "--quiet", "-am", "third");
        git.pull(clone);
        assertEquals(head(source), head(clone));
    }

    @Test
    void settingsComeFromEveryFileWithTheirScope() throws Exception {
        Path source = source();
        run(source, "config", "user.name", "someone else");
        run(source, "config", "http.https://github.com/.extraheader", "Authorization: Basic s3cret");

        List<GitSetting> settings = git.settings(source);

        assertEquals("local", settings.getFirst().scope());
        assertEquals("user.name=someone else", settings.getFirst().line());
        assertEquals(".git/config", settings.getFirst().origin().replace('\\', '/'));
        assertEquals("global", settings.get(1).scope());
        assertTrue(settings.get(1).overridden());
        assertTrue(settings.stream().noneMatch(setting -> setting.name().equals("submodule.recurse")));
        assertFalse(settings.toString().contains("s3cret"), "secrets are masked");
    }

    @Test
    void settingsOfAnUntrustedFolderAreNotRead() throws Exception {
        Path source = source();
        run(source, "config", "core.fsmonitor", "touch pwned");

        assertThrows(UntrustedFolderException.class, () -> git.settings(source));
        assertThrows(UntrustedFolderException.class, () -> git.stats(source, ignored -> {}));
        assertThrows(UntrustedFolderException.class, () -> git.log(source, Optional.empty(), 0));
    }

    @Test
    void statsTakeTheOldestOfSeveralRoots() throws Exception {
        Path source = source();
        run(source, "switch", "--quiet", "--orphan", "other");
        run(source, "commit", "--quiet", "--allow-empty", "--date=2001-02-03T04:05:06Z", "-m", "imported");
        run(source, "switch", "--quiet", "main");
        run(source, "merge", "--quiet", "--allow-unrelated-histories", "-m", "join", "other");

        assertEquals(
                Optional.of(Instant.parse("2001-02-03T04:05:06Z")),
                git.stats(source, ignored -> {}).history().first());
    }

    @Test
    void statsOfAShallowCloneLeaveItsHistoryOut() throws Exception {
        Path source = merged();
        Path clone = dir.resolve("shallow");
        run(dir, "clone", "--quiet", "--depth", "1", source.toUri().toString(), clone.toString());

        RepoStats stats = git.stats(clone, ignored -> {});

        assertTrue(stats.shallow());
        assertEquals(RepoStats.History.UNREAD, stats.history());
        assertTrue(stats.latest().isPresent());
    }

    @Test
    void statsOfARepositoryWithoutACommitSaySo() throws Exception {
        Path empty = Files.createDirectories(dir.resolve("empty"));
        run(empty, "init", "--quiet");

        RepoStats stats = git.stats(empty, ignored -> {});

        assertTrue(stats.empty());
        assertEquals(Optional.of("main"), stats.branch());
        assertEquals(Optional.empty(), stats.latest());
    }

    @Test
    void showOfAMergeGivesWhatItBroughtToItsFirstParent() throws Exception {
        Path source = merged();

        assertEquals(
                List.of("x.txt"),
                git.show(source, head(source)).stream().map(FileDiff::path).toList());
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
    void aRemoteIsReachableUntilItIsGone() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        assertTrue(git.reachable(clone, "origin"));
        Files.walk(source)
                .sorted(Comparator.reverseOrder())
                .forEach(path -> path.toFile().delete());
        assertFalse(git.reachable(clone, "origin"));
        assertFalse(git.reachable(clone, "--upload-pack=evil"));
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
    void theStatusNamesTheChangeOfEachFile() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("keep.txt"), "keep\n");
        Files.writeString(clone.resolve("drop.txt"), "drop\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "more");
        Files.writeString(clone.resolve("README.md"), "two\n");
        Files.delete(clone.resolve("drop.txt"));
        run(clone, "mv", "keep.txt", "kept.txt");
        Files.writeString(clone.resolve("staged.txt"), "new\n");
        run(clone, "add", "staged.txt");
        Files.createDirectories(clone.resolve("new dir"));
        Files.writeString(clone.resolve("new dir/é.txt"), "new\n");

        GitStatus status = git.status(clone);
        assertEquals(
                Map.of(
                        "README.md", FileChange.MODIFIED,
                        "drop.txt", FileChange.DELETED,
                        "kept.txt", FileChange.RENAMED,
                        "staged.txt", FileChange.ADDED,
                        "new dir/é.txt", FileChange.UNTRACKED),
                status.files());
        assertTrue(git.files(clone).contains("new dir/é.txt"));
    }

    @Test
    void theDiffShowsEveryChangeAndTheUntrackedFiles() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("README.md"), "one\ntwo\n");
        Files.writeString(clone.resolve("staged.txt"), "new\n");
        run(clone, "add", "staged.txt");
        Files.writeString(clone.resolve("notes.txt"), "a\nb\nc\n");

        Map<String, FileDiff> byPath = new HashMap<>();
        git.diff(clone).forEach(file -> byPath.put(file.path(), file));
        assertEquals(Set.of("README.md", "staged.txt", "notes.txt"), byPath.keySet());
        assertEquals("modified", byPath.get("README.md").status());
        assertEquals(1, byPath.get("README.md").additions());
        assertEquals("added", byPath.get("staged.txt").status());
        assertEquals(3, byPath.get("notes.txt").additions());
        assertEquals(
                "@@ -1 +1,2 @@\n one\n+two", byPath.get("README.md").patch().orElseThrow());
        assertTrue(git.status(clone).change("staged.txt").isPresent(), "the diff stages nothing new");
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

        // Windows may check the file out with CRLF (core.autocrlf)
        assertEquals("one\n", Files.readString(clone.resolve("README.md")).replace("\r\n", "\n"));
        assertTrue(Files.exists(clone.resolve("notes.txt")));
        GitStatus status = git.status(clone);
        assertEquals(0, status.ahead());
        assertEquals(0, status.changed());
    }

    @Test
    void resetActsOnTheFolderGivenEvenWithAnInheritedGitDir() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        Path other = dir.resolve("other");
        git.clone(source.toString(), clone);
        git.clone(source.toString(), other);
        Files.writeString(clone.resolve("README.md"), "changed\n");
        Files.writeString(other.resolve("README.md"), "precious\n");
        // git sets GIT_DIR for an alias run in a worktree: it must not pick the repository gh-luna acts on
        Map<String, String> inherited = new HashMap<>(environment);
        inherited.put("GIT_DIR", other.resolve(".git").toString());
        inherited.put("GIT_WORK_TREE", other.toString());

        new Git("git", inherited).reset(clone);

        assertEquals("one\n", Files.readString(clone.resolve("README.md")).replace("\r\n", "\n"));
        assertEquals("precious\n", Files.readString(other.resolve("README.md")));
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

        assertEquals(
                List.of(
                        new GitBranch("feature/login", false, List.of("origin"), false),
                        GitBranch.local("local-only"),
                        new GitBranch("main", true, List.of("origin"), false)),
                untipped(git.branches(clone)));
        // Every branch starts at the one commit the source has
        assertEquals(
                1,
                git.branches(clone).stream()
                        .map(branch -> branch.tip().orElseThrow())
                        .distinct()
                        .count());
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
    void branchesDropTheRemoteAndItsHeadAndKeepWhereEachLives() {
        assertEquals(
                List.of(
                        new GitBranch("a", true, List.of("origin", "upstream"), false),
                        new GitBranch("b/c", false, List.of("origin"), false),
                        new GitBranch("old", true, List.of(), true)),
                Git.parseBranches(
                        List.of(
                                "refs/heads/a\t",
                                "refs/heads/old\tgone",
                                "refs/remotes/origin/HEAD\t",
                                "refs/remotes/upstream/a\t",
                                "refs/remotes/origin/a\t",
                                "refs/remotes/origin/b/c\t"),
                        "/work/clone"));
    }

    @Test
    void aBranchReadsTheTipOfItsLocalBranchOrElseOfItsFirstRemote() {
        List<GitBranch> branches = Git.parseBranches(
                List.of(
                        "refs/heads/a\t\t\taaa",
                        "refs/remotes/origin/a\t\t\tbbb",
                        "refs/remotes/origin/b\t\t\tccc",
                        "refs/remotes/upstream/b\t\t\tddd"),
                "/work/clone");
        assertEquals(Optional.of("aaa"), branches.get(0).tip());
        assertEquals(Optional.of("ccc"), branches.get(1).tip());
    }

    /** The branches without their tips, which name commits a test cannot know before it runs. */
    private static List<GitBranch> untipped(List<GitBranch> branches) {
        return branches.stream()
                .map(branch -> new GitBranch(
                        branch.name(), branch.local(), branch.remotes(), branch.gone(), branch.worktree()))
                .toList();
    }

    @Test
    void aBranchWhoseRemoteBranchWasDeletedReadsAsGoneAfterAFetch() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.switchTo(clone, "feature");
        git.switchTo(clone, "main");
        run(source, "branch", "-D", "feature");

        git.fetch(clone);

        assertEquals(
                new GitBranch("feature", true, List.of(), true),
                untipped(git.branches(clone)).getFirst());
    }

    @Test
    void aBranchCheckedOutInAnotherWorktreeSaysWhere() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Path elsewhere = dir.resolve("elsewhere");
        run(clone, "worktree", "add", "--quiet", "-b", "side", elsewhere.toString());

        List<GitBranch> branches = git.branches(clone);

        GitBranch side = branches.stream()
                .filter(branch -> branch.name().equals("side"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                elsewhere.toRealPath(), Path.of(side.worktree().orElseThrow()).toRealPath());
        assertTrue(side.worktreeRemoval().orElseThrow().startsWith("git worktree remove "));
        GitBranch main = branches.stream()
                .filter(branch -> branch.name().equals("main"))
                .findFirst()
                .orElseThrow();
        assertTrue(main.worktree().isEmpty(), "the clone's own branch is not another worktree's");
        assertThrows(
                IOException.class,
                () -> git.deleteBranch(clone, new BranchDeletion("side", true, Optional.empty())),
                "git refuses it");
    }

    @Test
    void aMergedBranchLosesNothingAndAnUnpushedOneLosesItsCommits() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "merged");
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(clone.resolve("work.txt"), "work\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "work");
        run(clone, "switch", "--quiet", "main");

        assertEquals(0, git.lostCommits(clone, List.of(new BranchDeletion("merged", true, Optional.empty()))));
        assertEquals(1, git.lostCommits(clone, List.of(new BranchDeletion("work", true, Optional.empty()))));
    }

    @Test
    void aPushedBranchLosesItsCommitsOnlyWhenBothCopiesGo() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(clone.resolve("work.txt"), "work\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "work");
        git.push(clone, "origin");
        run(clone, "switch", "--quiet", "main");

        assertEquals(0, git.lostCommits(clone, List.of(new BranchDeletion("work", true, Optional.empty()))));
        assertEquals(0, git.lostCommits(clone, List.of(new BranchDeletion("work", false, Optional.of("origin")))));
        assertEquals(1, git.lostCommits(clone, List.of(new BranchDeletion("work", true, Optional.of("origin")))));
    }

    @Test
    void aBranchIsDeletedOnItsRemoteAndHere() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.switchTo(clone, "feature");
        git.switchTo(clone, "main");

        String message = git.deleteBranch(clone, new BranchDeletion("feature", true, Optional.of("origin")));

        assertEquals("Deleted feature locally and on origin.", message);
        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(clone)));
        Path other = dir.resolve("other");
        git.clone(source.toString(), other);
        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(other)));
    }

    @Test
    void anUnmergedLocalBranchIsDeletedWhenAsked() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(clone.resolve("work.txt"), "work\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "work");
        run(clone, "switch", "--quiet", "main");

        assertEquals(
                "Deleted work locally.", git.deleteBranch(clone, new BranchDeletion("work", true, Optional.empty())));
        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(clone)));
    }

    @Test
    void twoBranchesThatShareCommitsLoseThemOnlyTogether() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "-c", "one");
        Files.writeString(clone.resolve("work.txt"), "work\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "work");
        run(clone, "branch", "two");
        run(clone, "switch", "--quiet", "main");

        BranchDeletion one = new BranchDeletion("one", true, Optional.empty());
        BranchDeletion two = new BranchDeletion("two", true, Optional.empty());
        assertEquals(0, git.lostCommits(clone, List.of(one)));
        assertEquals(1, git.lostCommits(clone, List.of(one, two)));
    }

    private List<String> tagNames(Path clone) throws IOException {
        return git.tags(clone, "origin").tags().stream().map(Tag::name).toList();
    }

    private Tag.Remote onOrigin(Path clone, String name) throws IOException {
        return git.tags(clone, "origin").tags().stream()
                .filter(tag -> tag.name().equals(name))
                .findFirst()
                .flatMap(Tag::remote)
                .orElseThrow();
    }

    @Test
    void aTagNotPushedIsDeletedHere() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "tag", "v1.0.0");

        assertEquals(
                "Deleted the tag v1.0.0 locally.",
                git.deleteTag(clone, new TagDeletion("v1.0.0", true, Optional.empty())));
        assertEquals(List.of(), tagNames(clone));
    }

    @Test
    void aPushedTagIsDeletedOnTheRemoteAndHere() throws Exception {
        Path source = source();
        run(source, "tag", "-a", "v1.0.0", "-m", "Release 1.0.0");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        assertEquals(Tag.Remote.PUSHED, onOrigin(clone, "v1.0.0"));

        String message = git.deleteTag(clone, new TagDeletion("v1.0.0", true, Optional.of("origin")));

        assertEquals("Deleted the tag v1.0.0 locally and on origin.", message);
        assertEquals(List.of(), tagNames(clone));
        assertEquals(List.of(), tagNames(source));
    }

    @Test
    void aTagTheRemoteRefusesToDeleteStaysHere() throws Exception {
        Path source = source();
        run(source, "tag", "v1.0.0");
        // The remote refuses every push, as a protected tag rule does on GitHub: its own hooks override the tests' none
        Path hooks = Files.createDirectories(dir.resolve("hooks"));
        Path hook =
                Files.writeString(hooks.resolve("pre-receive"), "#!/bin/sh\necho 'tags are protected' >&2\nexit 1\n");
        assertTrue(hook.toFile().setExecutable(true));
        run(source, "config", "core.hooksPath", hooks.toString());
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);

        assertThrows(
                IOException.class, () -> git.deleteTag(clone, new TagDeletion("v1.0.0", true, Optional.of("origin"))));

        assertEquals(List.of("v1.0.0"), tagNames(clone), "the remote goes first: the clone keeps its tag");
        assertEquals(Tag.Remote.PUSHED, onOrigin(clone, "v1.0.0"));
    }

    @Test
    void severalTagsAreDeletedAndAFailureDoesNotStopTheOthers() throws Exception {
        Path source = source();
        run(source, "tag", "v1.0.0");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "tag", "a");
        run(clone, "tag", "b");

        assertEquals(
                "Deleted 2 tags.",
                git.deleteTags(
                        clone,
                        List.of(
                                new TagDeletion("a", true, Optional.empty()),
                                new TagDeletion("v1.0.0", false, Optional.of("origin")))));
        IOException partly = assertThrows(
                IOException.class,
                () -> git.deleteTags(
                        clone,
                        List.of(
                                new TagDeletion("missing", true, Optional.empty()),
                                new TagDeletion("b", true, Optional.empty()))));

        assertTrue(partly.getMessage().startsWith("deleted 1 of 2 tags, missing left"), partly.getMessage());
        assertEquals(List.of("v1.0.0"), tagNames(clone), "deleted on the remote only");
        assertEquals(List.of(), tagNames(source));
    }

    @Test
    void aTagNameGitCouldReadAsAnOptionIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> new TagDeletion("--all", true, Optional.empty()));
        assertThrows(IllegalArgumentException.class, () -> new TagDeletion("v1", false, Optional.empty()));
    }

    @Test
    void severalBranchesAreDeletedAndAFailureDoesNotStopTheOthers() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "a");
        run(clone, "branch", "b");

        assertEquals(
                "Deleted 2 branches.",
                git.deleteBranches(
                        clone,
                        List.of(
                                new BranchDeletion("a", true, Optional.empty()),
                                new BranchDeletion("feature", false, Optional.of("origin")))));
        IOException partly = assertThrows(
                IOException.class,
                () -> git.deleteBranches(
                        clone,
                        List.of(
                                new BranchDeletion("missing", true, Optional.empty()),
                                new BranchDeletion("b", true, Optional.empty()))));

        assertTrue(partly.getMessage().startsWith("deleted 1 of 2 branches, missing left"), partly.getMessage());
        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(clone)));
    }

    @Test
    void aBranchRefusedJustBeforeItsDeletionStaysHereAndOnTheRemote() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "a");
        BranchDeletion feature = new BranchDeletion("feature", false, Optional.of("origin"));
        Kept.Check<BranchDeletion> check = deletion ->
                deletion.branch().equals("feature") ? Optional.of("an agent works there") : Optional.empty();

        IOException alone =
                assertThrows(IOException.class, () -> git.deleteBranches(clone, List.of(feature), List.of(), check));
        assertEquals("an agent works there", alone.getMessage());
        IOException partly = assertThrows(
                IOException.class,
                () -> git.deleteBranches(
                        clone,
                        List.of(new BranchDeletion("a", true, Optional.empty()), feature),
                        List.of(new Kept("b", "marked")),
                        check));

        assertEquals(
                "deleted 1 of 3 branches, b, feature left (b: marked; feature: an agent works there)",
                partly.getMessage());
        run(source, "rev-parse", "--verify", "--quiet", "refs/heads/feature");
        assertEquals(
                List.of("feature", "main"),
                git.branches(clone).stream().map(GitBranch::name).toList());
    }

    @Test
    void moreRemoteTagsThanPushesAtOnceAreAllDeletedHereAndThere() throws Exception {
        Path source = source();
        run(source, "config", "receive.autogc", "false");
        int count = Git.PARALLEL_PUSHES * 2 + 3;
        List<TagDeletion> deletions = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            run(source, "tag", "v" + index);
            deletions.add(new TagDeletion("v" + index, true, Optional.of("origin")));
        }
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "tag", "kept");
        deletions.add(new TagDeletion("kept", true, Optional.of("nowhere")));

        IOException partly = assertThrows(IOException.class, () -> git.deleteTags(clone, List.copyOf(deletions)));

        assertTrue(
                partly.getMessage().startsWith("deleted " + count + " of " + (count + 1) + " tags, kept left"),
                partly.getMessage());
        assertEquals(List.of("kept"), tagNames(clone), "a tag its remote refused stays here");
        assertEquals(List.of(), tagNames(source));
    }

    @Test
    void eachWayToDeleteIsCountedInItsOrder() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(clone.resolve("work.txt"), "work\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "work");
        run(clone, "switch", "--quiet", "main");
        run(clone, "branch", "same");
        List<List<BranchDeletion>> choices = List.of(
                List.of(new BranchDeletion("same", true, Optional.empty())),
                List.of(new BranchDeletion("work", true, Optional.empty())),
                List.of(new BranchDeletion("missing", true, Optional.empty())));

        assertEquals(List.of(0, 1, 0), git.lostByEach(clone, choices));
    }

    @Test
    void moreRemoteBranchesThanPushesAtOnceAreAllDeletedHereAndThere() throws Exception {
        Path source = source();
        // After each push the source runs a detached pack-refs, which can write back a loose ref another push is
        // deleting at that moment.
        run(source, "config", "receive.autogc", "false");
        int count = Git.PARALLEL_PUSHES * 2 + 3;
        List<BranchDeletion> deletions = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            run(source, "branch", "topic-" + index);
            deletions.add(new BranchDeletion("topic-" + index, true, Optional.of("origin")));
        }
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        for (int index = 0; index < count; index++) {
            run(clone, "branch", "--quiet", "--track", "topic-" + index, "origin/topic-" + index);
        }
        deletions.add(new BranchDeletion("missing", true, Optional.of("origin")));

        IOException partly = assertThrows(IOException.class, () -> git.deleteBranches(clone, List.copyOf(deletions)));

        assertTrue(
                partly.getMessage().startsWith("deleted " + count + " of " + (count + 1) + " branches, missing left"),
                partly.getMessage());
        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(clone)));
        assertEquals(
                List.of("main"),
                git.branches(source).stream().map(GitBranch::name).toList());
    }

    @Test
    void theDefaultBranchIsUpdatedWithoutLeavingTheCurrentOne() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(clone.resolve("mine.txt"), "not committed\n");
        Files.writeString(source.resolve("README.md"), "two\n");
        run(source, "commit", "--quiet", "-am", "second");

        assertEquals("Updated main from origin/main: 1 new commit.", git.updateBranch(clone, "main"));
        assertEquals("work", git.status(clone).branch());
        assertEquals("not committed\n", Files.readString(clone.resolve("mine.txt")));
        assertEquals("main is already up to date with origin/main.", git.updateBranch(clone, "main"));
    }

    @Test
    void aDefaultBranchWithItsOwnCommitsIsNotUpdatedOverThem() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(clone.resolve("local.txt"), "local\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "local");
        run(clone, "switch", "--quiet", "-c", "work");
        Files.writeString(source.resolve("README.md"), "two\n");
        run(source, "commit", "--quiet", "-am", "second");

        assertThrows(IOException.class, () -> git.updateBranch(clone, "main"));
    }

    @Test
    void aBranchThatTracksNothingIsNotUpdated() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "solo");

        IOException refused = assertThrows(IOException.class, () -> git.updateBranch(clone, "solo"));
        assertEquals("solo does not track a remote branch: nothing to update it from", refused.getMessage());
        assertThrows(IOException.class, () -> git.updateBranch(clone, "absent"));
    }

    @Test
    void aRemoteThatRefusesTheDeletionLeavesTheLocalBranch() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "solo");
        run(clone, "remote", "set-url", "origin", dir.resolve("missing").toString());

        // The remote cannot be read: the push fails, so the local branch stays
        assertThrows(
                IOException.class,
                () -> git.deleteBranch(clone, new BranchDeletion("solo", true, Optional.of("origin"))));
        assertTrue(untipped(git.branches(clone)).contains(GitBranch.local("solo")));
    }

    @Test
    void aResetThatWouldOverwriteAnUntrackedFileIsRefusedAndTheFileStays() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("new.txt"), "theirs\n");
        Files.createDirectories(source.resolve("docs"));
        Files.writeString(source.resolve("docs/guide.md"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Files.writeString(clone.resolve("README.md"), "changed\n");
        Files.writeString(clone.resolve("new.txt"), "mine\n");
        Files.writeString(clone.resolve("docs"), "a file where the upstream has a folder\n");

        IOException refused = assertThrows(IOException.class, () -> git.reset(clone));

        assertTrue(refused.getMessage().contains("new.txt"), refused.getMessage());
        assertTrue(refused.getMessage().contains("docs"), refused.getMessage());
        assertEquals("mine\n", Files.readString(clone.resolve("new.txt")));
        assertEquals("changed\n", Files.readString(clone.resolve("README.md")), "nothing was reset");
    }

    @Test
    void anIgnoredFileInTheWayAlsoRefusesTheReset() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("local.env"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Files.writeString(clone.resolve(".git/info/exclude"), "local.env\n");
        Files.writeString(clone.resolve("local.env"), "secret\n");

        assertThrows(IOException.class, () -> git.reset(clone));
        assertEquals("secret\n", Files.readString(clone.resolve("local.env")));
    }

    @Test
    void anUntrackedFileOutOfTheWayDoesNotStopTheReset() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("new.txt"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Files.writeString(clone.resolve("notes.txt"), "mine\n");

        git.reset(clone);

        // Windows may check the file out with CRLF (core.autocrlf)
        assertEquals("theirs\n", Files.readString(clone.resolve("new.txt")).replace("\r\n", "\n"));
        assertEquals("mine\n", Files.readString(clone.resolve("notes.txt")));
    }

    /** A name git quotes in a line of output: the guard must still find it on disk. Windows refuses these names. */
    @ParameterizedTest
    @ValueSource(strings = {"q\"uote", "back\\slash", "tab\tname", "new\nline", "dir/q\"uote"})
    @DisabledOnOs(OS.WINDOWS)
    void aResetThatWouldOverwriteAnUntrackedFileWithAQuotedNameIsRefused(String name) throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.createDirectories(source.resolve(name).getParent());
        Files.writeString(source.resolve(name), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Files.createDirectories(clone.resolve(name).getParent());
        Files.writeString(clone.resolve(name), "mine\n");

        IOException refused = assertThrows(IOException.class, () -> git.reset(clone));

        assertTrue(refused.getMessage().contains(name), refused.getMessage());
        assertEquals("mine\n", Files.readString(clone.resolve(name)));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void anUntrackedLinkWhereTheUpstreamAddsAFolderRefusesTheReset() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.createDirectories(source.resolve("d"));
        Files.writeString(source.resolve("d/x"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Path elsewhere = Files.createDirectories(dir.resolve("elsewhere"));
        Files.writeString(elsewhere.resolve("kept.txt"), "mine\n");
        Files.createSymbolicLink(clone.resolve("d"), elsewhere);

        IOException refused = assertThrows(IOException.class, () -> git.reset(clone));

        assertTrue(refused.getMessage().contains("d"), refused.getMessage());
        assertTrue(Files.isSymbolicLink(clone.resolve("d")), "the link stays");
        assertEquals("mine\n", Files.readString(elsewhere.resolve("kept.txt")));
        assertFalse(Files.exists(elsewhere.resolve("x")));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void anUntrackedLinkToAFolderThatHoldsTheAddedFileAlsoRefusesTheReset() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.createDirectories(source.resolve("d"));
        Files.writeString(source.resolve("d/x"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        Path elsewhere = Files.createDirectories(dir.resolve("elsewhere"));
        Files.writeString(elsewhere.resolve("x"), "mine\n");
        Files.createSymbolicLink(clone.resolve("d"), elsewhere);

        assertThrows(IOException.class, () -> git.reset(clone));
        assertTrue(Files.isSymbolicLink(clone.resolve("d")));
        assertEquals("mine\n", Files.readString(elsewhere.resolve("x")));
    }

    @Test
    void aTrackedPathWithAPatternInItsNameIsNotTakenForAnUntrackedOne() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("a[b]"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        git.fetch(clone);
        // "ab" is tracked here and matches the pattern "a[b]": only the literal name counts
        Files.writeString(clone.resolve("ab"), "tracked\n");
        run(clone, "add", "ab");
        run(clone, "commit", "--quiet", "-m", "local");
        Files.writeString(clone.resolve("a[b]"), "mine\n");

        assertEquals(List.of("a[b]"), git.resetWouldOverwrite(clone));
    }

    /** Names git would quote in a line come back as they are on disk. Windows refuses these names. */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void filesStatusAndDiffGiveNamesGitWouldQuoteAsTheyAre() throws Exception {
        Path source = source();
        Files.writeString(source.resolve("q\"uote"), "tracked\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "second");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(clone.resolve("tab\tname"), "new\n");
        Files.writeString(clone.resolve("new\nline"), "new\n");
        Files.writeString(clone.resolve("back\\slash"), "new\n");
        Files.writeString(clone.resolve("Café"), "new\n");
        run(clone, "mv", "q\"uote", "re\"named");

        assertEquals(
                List.of("Café", "README.md", "back\\slash", "new\nline", "re\"named", "tab\tname"),
                git.files(clone).stream().sorted().toList());
        GitStatus status = git.status(clone);
        assertEquals(FileChange.UNTRACKED, status.change("tab\tname").orElseThrow());
        assertEquals(FileChange.UNTRACKED, status.change("new\nline").orElseThrow());
        assertEquals(FileChange.UNTRACKED, status.change("back\\slash").orElseThrow());
        assertEquals(FileChange.RENAMED, status.change("re\"named").orElseThrow());
        assertEquals(Map.of("re\"named", "q\"uote"), status.origins());
        assertEquals(4, status.untracked());
        List<String> untracked = git.diff(clone).stream()
                .map(FileDiff::path)
                .filter(path -> !path.contains("named"))
                .toList();
        assertEquals(List.of("Café", "back\\slash", "new\nline", "tab\tname"), untracked);
    }

    @Test
    void recordsSplitOnNulAndKeepLineBreaks() {
        assertEquals(List.of("a\nb", "c\td"), Git.splitRecords("a\nb\0c\td\0"));
        assertEquals(List.of(), Git.splitRecords(""));
    }

    @Test
    void gitRefusesASwitchThatWouldOverwriteAnUntrackedFile() throws Exception {
        Path source = source();
        run(source, "switch", "--quiet", "-c", "other");
        Files.writeString(source.resolve("new.txt"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "on other");
        run(source, "switch", "--quiet", "main");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(clone.resolve("new.txt"), "mine\n");

        assertThrows(IOException.class, () -> git.switchTo(clone, "other"));

        assertEquals("main", git.status(clone).branch());
        assertEquals("mine\n", Files.readString(clone.resolve("new.txt")));
    }

    @Test
    void aBranchNameGitCouldReadAsAnOptionIsNeverOffered() {
        assertEquals(
                List.of(GitBranch.local("a")),
                Git.parseBranches(List.of("refs/heads/a", "refs/remotes/origin/--orphan=evil", "refs/heads/-x"), ""));
    }

    @Test
    void aSwitchToANameThatLooksLikeAnOptionIsRefused() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);

        assertThrows(IOException.class, () -> git.switchTo(clone, "--orphan=evil"));

        assertEquals("main", git.status(clone).branch());
    }

    @Test
    void aNewBranchTakesTheChangesAlong() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("README.md"), "changed\n");
        assertEquals("Created feat/x and switched to it.", git.createBranch(clone, "feat/x"));
        GitStatus status = git.status(clone);
        assertEquals("feat/x", status.branch());
        assertEquals(Optional.of(FileChange.MODIFIED), status.change("README.md"));
        assertThrows(IOException.class, () -> git.createBranch(clone, "bad name"));
        assertThrows(IOException.class, () -> git.createBranch(clone, "feat/x"));
        assertThrows(IOException.class, () -> git.createBranch(clone, "-x"));
    }

    @Test
    void aTagIsCreatedListedNewestFirstAndPushedAlone() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        String first = head(clone);

        assertTrue(git.createTag(clone, "v1.0.0", Optional.empty(), Optional.empty())
                .startsWith("Created the tag v1.0.0 on "));
        Files.writeString(clone.resolve("README.md"), "two\n");
        git.commit(clone, "second", List.of());
        // A second apart, so the newest is the annotated one whatever the clock's resolution
        Thread.sleep(1100);
        git.createTag(clone, "v1.1.0", Optional.empty(), Optional.of("Release 1.1.0\n\nWith notes"));

        Tag.Local local = git.tags(clone, "origin");
        assertEquals(
                List.of("v1.1.0", "v1.0.0"),
                local.tags().stream().map(Tag::name).toList());
        Tag annotated = local.tags().getFirst();
        assertTrue(annotated.annotated());
        assertEquals(head(clone), annotated.commit());
        assertFalse(local.tags().get(1).annotated());
        assertEquals(first, local.tags().get(1).commit());
        assertEquals(Optional.empty(), local.unreachable());
        assertEquals(
                List.of(Optional.of(Tag.Remote.MISSING), Optional.of(Tag.Remote.MISSING)),
                local.tags().stream().map(Tag::remote).toList());

        assertEquals("Pushed the tag v1.1.0 to origin.", git.pushTag(clone, "origin", "v1.1.0"));
        List<Tag> after = git.tags(clone, "origin").tags();
        assertEquals(Optional.of(Tag.Remote.PUSHED), after.get(0).remote());
        assertEquals(Optional.of(Tag.Remote.MISSING), after.get(1).remote());
    }

    @Test
    void aTagGoesOnTheCommitChosenAndABadOneIsRefused() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        String first = head(clone);
        Files.writeString(clone.resolve("README.md"), "two\n");
        git.commit(clone, "second", List.of());

        git.createTag(clone, "old", Optional.of(first), Optional.empty());
        assertEquals(first, git.tags(clone, "origin").tags().getFirst().commit());

        assertThrows(IOException.class, () -> git.createTag(clone, "old", Optional.empty(), Optional.empty()));
        assertThrows(IOException.class, () -> git.createTag(clone, "bad name", Optional.empty(), Optional.empty()));
        assertThrows(IOException.class, () -> git.createTag(clone, "-x", Optional.empty(), Optional.empty()));
        assertThrows(IOException.class, () -> git.createTag(clone, "bad..name", Optional.empty(), Optional.empty()));
        assertThrows(IOException.class, () -> git.createTag(clone, "x", Optional.of("HEAD~1"), Optional.empty()));
        assertThrows(IOException.class, () -> git.pushTag(clone, "--mirror", "old"));
        assertThrows(IOException.class, () -> git.pushTag(clone, "origin", "-x"));
    }

    @Test
    void aTagTheRemoteHasOnAnotherCommitReadsAsMovedAndIsNotReplaced() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(source.resolve("README.md"), "upstream\n");
        run(source, "commit", "--quiet", "-am", "upstream");
        run(source, "tag", "v1");
        git.createTag(clone, "v1", Optional.empty(), Optional.empty());

        assertEquals(
                Optional.of(Tag.Remote.MOVED),
                git.tags(clone, "origin").tags().getFirst().remote());
        assertThrows(IOException.class, () -> git.pushTag(clone, "origin", "v1"));
    }

    @Test
    void anUnreadableRemoteLeavesTheTagsUnknown() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        git.createTag(clone, "v1", Optional.empty(), Optional.empty());

        Tag.Local local = git.tags(clone, "nowhere");
        assertTrue(local.unreachable().isPresent());
        assertEquals(Optional.of(Tag.Remote.UNKNOWN), local.tags().getFirst().remote());
    }

    @Test
    void remoteTagsAreMatchedThroughTheirPeeledCommit() {
        Tag light = new Tag("light", "aaa", Optional.empty(), false, Optional.empty());
        Tag annotated = new Tag("annotated", "bbb", Optional.empty(), true, Optional.empty());
        Tag moved = new Tag("moved", "ccc", Optional.empty(), false, Optional.empty());
        Tag missing = new Tag("missing", "ddd", Optional.empty(), false, Optional.empty());
        List<Tag> tags = Git.onRemote(
                List.of(light, annotated, moved, missing),
                List.of(
                        "aaa\trefs/tags/light",
                        "fff\trefs/tags/annotated",
                        "bbb\trefs/tags/annotated^{}",
                        "eee\trefs/tags/moved",
                        "aaa\trefs/heads/missing"));
        assertEquals(
                List.of(Tag.Remote.PUSHED, Tag.Remote.PUSHED, Tag.Remote.MOVED, Tag.Remote.MISSING),
                tags.stream().map(tag -> tag.remote().orElseThrow()).toList());
    }

    @Test
    void aTagNamedLikeAnOptionIsNotListed() {
        assertEquals(
                List.of("v1"),
                Git.parseTags(List.of("v1\tcommit\taaa\t\t1700000000", "-x\tcommit\tbbb\t\t1700000000", "short"))
                        .stream()
                        .map(Tag::name)
                        .toList());
    }

    @Test
    void discardOnlyConfirmedLiteralFiles() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Path readme = clone.resolve("README.md");
        String original = Files.readString(readme);
        Files.writeString(readme, "changed");
        Files.writeString(clone.resolve("added"), "new");
        run(clone, "add", "README.md", "added");
        Files.writeString(clone.resolve("[a]"), "new");
        Files.writeString(clone.resolve("a"), "keep");
        git.discard(clone, git.status(clone), List.of("README.md", "added", "[a]"));
        assertEquals(original, Files.readString(readme));
        assertEquals(Map.of("a", FileChange.UNTRACKED), git.status(clone).files());
        run(clone, "mv", "README.md", "new name");
        git.discard(clone, git.status(clone), List.of("new name"));
        assertEquals(original, Files.readString(readme));
        assertFalse(Files.exists(clone.resolve("new name")));
        Files.delete(readme);
        git.discard(clone, git.status(clone), List.of("README.md"));
        assertEquals(original, Files.readString(readme));
        GitStatus before = git.status(clone);
        Files.delete(clone.resolve("a"));
        Files.createDirectory(clone.resolve("a"));
        Files.writeString(clone.resolve("a/keep"), "safe");
        assertThrows(IOException.class, () -> git.discard(clone, before, List.of("a")));
        assertTrue(Files.exists(clone.resolve("a/keep")));
    }

    @Test
    void amendAndLease() throws Exception {
        Path source = source();
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "checkout", "-b", "topic");
        Files.writeString(clone.resolve("README.md"), "two");
        git.commit(clone, "second", List.of());
        Files.writeString(clone.resolve("README.md"), "three");
        Git.Head local = git.amendHead(clone);
        assertTrue(local.pushed().isEmpty());
        git.commit(clone, "second", List.of("README.md"), Optional.of(local));
        git.push(clone, "origin");
        Git.Head published = git.amendHead(clone);
        assertEquals(Optional.of("origin/topic"), published.pushed());
        Files.writeString(clone.resolve("other"), "keep staged");
        run(clone, "add", "other");
        git.commit(clone, "replacement", List.of(), Optional.of(published));
        assertEquals(FileChange.ADDED, git.status(clone).files().get("other"));
        git.pushWithLease(clone, git.lease(clone, "topic", "origin"));
        git.commit(clone, "again", List.of(), Optional.of(git.amendHead(clone)));
        Git.Lease lease = git.lease(clone, "topic", "origin");
        run(source, "checkout", "topic");
        run(source, "commit", "--allow-empty", "-m", "new remote work");
        run(source, "checkout", "-b", "elsewhere");
        assertThrows(IOException.class, () -> git.pushWithLease(clone, lease));
    }

    @Test
    void aCommitTakesTheMarkedFilesOnly() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        Files.writeString(clone.resolve("README.md"), "changed\n");
        Files.writeString(clone.resolve("new file.txt"), "new\n");
        Files.writeString(clone.resolve("other.txt"), "left out\n");
        run(clone, "add", "other.txt");

        String id = git.commit(clone, "Change the readme\n\nWith a reason", List.of("README.md", "new file.txt"));
        assertFalse(id.isBlank());
        GitStatus status = git.status(clone);
        assertEquals(Map.of("other.txt", FileChange.ADDED), status.files(), "the staged file stays out");
        assertEquals(1, status.ahead());
        assertEquals(Optional.of("Change the readme\n\nWith a reason"), git.lastMessage(clone));
    }

    @Test
    void aCommitWithoutPathsTakesEveryChangeAndARenameKeepsItsOrigin() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        run(clone, "mv", "README.md", "READ.md");
        Files.writeString(clone.resolve("notes.txt"), "new\n");
        git.commit(clone, "Rename", List.of("READ.md"));
        assertEquals(
                Map.of("notes.txt", FileChange.UNTRACKED), git.status(clone).files());

        git.commit(clone, "#1 keeps its hash", List.of());
        assertTrue(git.status(clone).clean());
        assertEquals(Optional.of("#1 keeps its hash"), git.lastMessage(clone));
        assertThrows(IOException.class, () -> git.commit(clone, " ", List.of()));
    }

    @Test
    void aNewBranchIsPushedAndTracked() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        git.createBranch(clone, "feat/push");
        Files.writeString(clone.resolve("pushed.txt"), "x\n");
        git.commit(clone, "Add a file", List.of());
        assertEquals("Pushed to origin, which the branch now tracks.", git.push(clone, "origin"));
        GitStatus status = git.status(clone);
        assertEquals(Optional.of("origin/feat/push"), status.upstream());
        assertEquals(0, status.ahead());

        Files.writeString(clone.resolve("pushed.txt"), "y\n");
        git.commit(clone, "Change it", List.of());
        assertEquals("Pushed.", git.push(clone, "origin"));
        assertEquals(0, git.status(clone).ahead());
    }

    @Test
    void aRepositoryWithoutACommitHasNoLastMessage() throws Exception {
        Path empty = dir.resolve("empty");
        Files.createDirectories(empty);
        run(empty, "init", "--quiet");
        assertEquals(Optional.empty(), git.lastMessage(empty));
    }

    @Test
    void grepFindsTheTextInTrackedAndUntrackedFilesButNotIgnoredOnes() throws Exception {
        Path clone = Files.createDirectories(dir.resolve("grep"));
        run(clone, "init");
        Files.writeString(clone.resolve(".gitignore"), "ignored.txt\n");
        Files.writeString(clone.resolve("tracked.txt"), "one\nHello there\nthree\n");
        run(clone, "add", ".");
        run(clone, "commit", "-m", "first");
        Files.writeString(clone.resolve("untracked.txt"), "hello again\n");
        Files.writeString(clone.resolve("ignored.txt"), "hello hidden\n");

        GrepMatch.Found found = git.grep(clone, "hello", 100);

        assertEquals(
                List.of(
                        new GrepMatch("tracked.txt", 2, "Hello there"),
                        new GrepMatch("untracked.txt", 1, "hello again")),
                found.matches().stream()
                        .sorted(Comparator.comparing(GrepMatch::path))
                        .toList());
        assertFalse(found.cut());
        assertEquals(
                List.of(new GrepMatch("tracked.txt", 2, "Hello there")),
                git.grep(clone, "Hello", 100).matches(),
                "a capital makes the search match case");
        assertEquals(List.of(), git.grep(clone, "nowhere", 100).matches(), "no match is no failure");
        assertEquals(
                List.of(), git.grep(clone, "h.llo", 100).matches(), "the text is matched as typed, not as a pattern");
    }

    @Test
    void grepStopsAtTheLimitAndSaysThereIsMore() throws Exception {
        Path clone = Files.createDirectories(dir.resolve("many"));
        run(clone, "init");
        Files.writeString(clone.resolve("lines.txt"), "match\n".repeat(50));

        GrepMatch.Found found = git.grep(clone, "match", 10);

        assertEquals(10, found.matches().size());
        assertTrue(found.cut());
    }

    @Test
    void parseGrepReadsPathsWithColonsAndSkipsBrokenLines() {
        assertEquals(
                List.of(new GrepMatch("a:b.txt", 12, "x: y")),
                Git.parseGrep(List.of("a:b.txt\u000012\u0000x: y", "broken line")));
    }

    /** #7 of {@code source}, as GitHub keeps a pull request from a fork: only {@code refs/pull/7/head} has it. */
    private String pullSeven(Path source, String file) throws Exception {
        run(source, "switch", "--quiet", "--force-create", "work", "main");
        Files.writeString(source.resolve(file), "from the fork\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", file);
        String sha = head(source);
        run(source, "update-ref", "refs/pull/7/head", sha);
        run(source, "switch", "--quiet", "main");
        run(source, "branch", "--quiet", "-D", "work");
        return sha;
    }

    private static final PullCheckout SEVEN = new PullCheckout(7, "origin", Optional.empty());

    private static PullCheckout onBranch(String remote) {
        return new PullCheckout(42, remote, Optional.of("feature"));
    }

    @Test
    void aForksPullRequestGetsABranchThatTracksNothingAndSurvivesAFetch() throws Exception {
        Path source = source();
        String sha = pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);

        assertEquals("On pr/7, a new branch with the commits of #7.", git.checkOut(clone, SEVEN));
        git.fetch(clone);

        GitStatus status = git.status(clone);
        assertEquals("pr/7", status.branch());
        assertEquals(Optional.empty(), status.upstream());
        assertEquals(Optional.of(7), status.pull());
        assertEquals(sha, head(clone));
        assertEquals("On pr/7, up to date with #7.", git.checkOut(clone, SEVEN));
    }

    @Test
    void aPullRequestsBranchFollowsAForcePush() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.checkOut(clone, SEVEN);
        run(clone, "switch", "--quiet", "main");

        String forced = pullSeven(source, "b.txt");
        assertEquals("On pr/7, updated to the latest commits of #7.", git.checkOut(clone, SEVEN));
        assertEquals(forced, head(clone));
        assertFalse(Files.exists(clone.resolve("a.txt")));
    }

    @Test
    void commitsMadeOnAPullRequestsBranchAreKept() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.checkOut(clone, SEVEN);
        Files.writeString(clone.resolve("mine.txt"), "mine\n");
        git.commit(clone, "Mine", List.of());
        String mine = head(clone);
        assertEquals("On pr/7, up to date with #7.", git.checkOut(clone, SEVEN));

        pullSeven(source, "b.txt");
        String message = "On pr/7, not updated: it has commits of its own, and #7 has moved on.";
        assertEquals(message, git.checkOut(clone, SEVEN));
        assertEquals(message, git.checkOut(clone, SEVEN), "asking twice drops nothing either");
        assertEquals(mine, head(clone));
    }

    @Test
    void anUntrackedFileInTheWayStopsTheUpdateAndTheNextOneStillWorks() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.checkOut(clone, SEVEN);
        String forced = pullSeven(source, "b.txt");
        Path inTheWay = Files.writeString(clone.resolve("b.txt"), "mine\n");

        assertThrows(IOException.class, () -> git.checkOut(clone, SEVEN));
        assertEquals("mine\n", Files.readString(inTheWay));

        Files.delete(inTheWay);
        git.checkOut(clone, SEVEN);
        assertEquals(forced, head(clone));
    }

    @Test
    void aBranchTheUserNamedLikeAPullRequestIsLeftAlone() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "branch", "pr/7");

        IOException refused = assertThrows(IOException.class, () -> git.checkOut(clone, SEVEN));
        assertTrue(refused.getMessage().contains("was not made by gh-luna"), refused.getMessage());
        assertEquals("main", git.status(clone).branch());
        run(clone, "switch", "--quiet", "pr/7");
        assertEquals(Optional.empty(), git.status(clone).pull());
    }

    @Test
    void aPullRequestsBranchIsNeverPushedButABranchFromItIs() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.checkOut(clone, SEVEN);

        IOException refused = assertThrows(IOException.class, () -> git.push(clone, "origin"));
        assertEquals(Git.noPush("pr/7", 7), refused.getMessage());

        git.createBranch(clone, "mine");
        assertEquals("Pushed to origin, which the branch now tracks.", git.push(clone, "origin"));
    }

    @Test
    void aDeletedPullRequestsBranchLeavesNothingBehind() throws Exception {
        Path source = source();
        pullSeven(source, "a.txt");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.checkOut(clone, SEVEN);
        git.switchTo(clone, "main");
        git.deleteBranch(clone, new BranchDeletion("pr/7", true, Optional.empty()));

        run(clone, "branch", "pr/7");
        git.switchTo(clone, "pr/7");
        assertEquals(Optional.empty(), git.status(clone).pull(), "the name is the user's again");
    }

    @Test
    void aPullRequestsOwnBranchIsTrackedOnTheRemoteNamedWhenTwoHaveIt() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "remote", "add", "fork", source.toString());
        run(clone, "fetch", "--quiet", "fork");

        assertEquals("On feature, a new branch that tracks fork/feature.", git.checkOut(clone, onBranch("fork")));
        assertEquals(Optional.of("fork/feature"), git.status(clone).upstream());

        run(source, "switch", "--quiet", "feature");
        Files.writeString(source.resolve("new.txt"), "new\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "new");
        run(clone, "switch", "--quiet", "main");
        assertEquals("On feature, updated from fork/feature.", git.checkOut(clone, onBranch("fork")));
        assertEquals(head(source), head(clone));
        assertEquals("On feature, up to date with fork/feature.", git.checkOut(clone, onBranch("fork")));

        IOException refused = assertThrows(IOException.class, () -> git.checkOut(clone, onBranch("origin")));
        assertTrue(refused.getMessage().contains("does not track origin/feature"), refused.getMessage());
    }

    @Test
    void aPullRequestsOwnBranchThatDivergedIsCheckedOutAsItIs() throws Exception {
        Path source = source();
        run(source, "switch", "--quiet", "-c", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        Files.writeString(clone.resolve("mine.txt"), "mine\n");
        git.commit(clone, "Mine", List.of());
        String mine = head(clone);
        Files.writeString(source.resolve("theirs.txt"), "theirs\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "theirs");

        assertEquals(
                "On feature, not updated: it and origin/feature each have commits the other lacks.",
                git.checkOut(clone, onBranch("origin")));
        assertEquals(mine, head(clone));
    }

    @Test
    void aCheckoutRefusesNamesGitCouldReadAsOptions() throws Exception {
        Path clone = source();
        assertThrows(
                IOException.class, () -> git.checkOut(clone, new PullCheckout(7, "--upload-pack=x", Optional.empty())));
        assertThrows(
                IOException.class, () -> git.checkOut(clone, new PullCheckout(7, "origin", Optional.of("--force"))));
    }

    private Path cloned() throws Exception {
        Path clone = dir.resolve("clone");
        git.clone(source().toString(), clone);
        return clone;
    }

    @Test
    void aResetOfWorkDoneSinceItWasConfirmedIsRefused() throws Exception {
        Path clone = cloned();
        Files.writeString(clone.resolve("README.md"), "changed\n");
        Optional<GitStatus> confirmed = Optional.of(git.status(clone));
        Files.writeString(clone.resolve("precious.txt"), "mine\n");
        run(clone, "add", "precious.txt");

        IOException refused = assertThrows(IOException.class, () -> git.reset(clone, confirmed));

        assertTrue(refused.getMessage().contains("changed since it was read"), refused.getMessage());
        assertEquals("mine\n", Files.readString(clone.resolve("precious.txt")));
        git.reset(clone, Optional.of(git.status(clone)));
        assertFalse(Files.exists(clone.resolve("precious.txt")));
    }

    @Test
    void aBranchThatMovedOnTheRemoteSinceTheFetchIsNotDeletedThere() throws Exception {
        Path source = source();
        run(source, "branch", "work");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(source, "switch", "--quiet", "work");
        run(source, "commit", "--quiet", "--allow-empty", "-m", "pushed by someone else");
        String theirs = head(source);
        run(source, "switch", "--quiet", "main");

        IOException refused = assertThrows(
                IOException.class,
                () -> git.deleteBranch(clone, new BranchDeletion("work", false, Optional.of("origin"))));

        assertEquals("work has other commits on origin now: fetch, then delete it again", refused.getMessage());
        run(source, "switch", "--quiet", "work");
        assertEquals(theirs, head(source));
    }

    @Test
    void aPushGoesToTheUpstreamConfirmedWhateverTheUsersPushSettings() throws Exception {
        Path source = source();
        run(source, "branch", "work");
        run(source, "branch", "other");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "switch", "--quiet", "other");
        run(clone, "commit", "--quiet", "--allow-empty", "-m", "not to push");
        String mine = head(clone);
        run(clone, "switch", "--quiet", "work");
        run(clone, "commit", "--quiet", "--allow-empty", "-m", "to push");
        run(clone, "config", "push.default", "matching");
        run(clone, "remote", "add", "elsewhere", dir.resolve("nowhere").toString());
        run(clone, "config", "remote.pushDefault", "elsewhere");

        git.push(clone, "origin");

        run(source, "switch", "--quiet", "work");
        assertEquals(head(clone), head(source));
        run(source, "switch", "--quiet", "other");
        assertFalse(mine.equals(head(source)));
    }

    @Test
    void aDiffNamesItsFilesWhateverTheUsersPrefixesAndSpaces() throws Exception {
        Path clone = cloned();
        Files.writeString(clone.resolve("two words.txt"), "one\n");
        run(clone, "add", ".");
        run(clone, "commit", "--quiet", "-m", "add");
        run(clone, "config", "diff.noprefix", "true");
        Files.writeString(clone.resolve("two words.txt"), "two\n");

        assertEquals(
                List.of("two words.txt"),
                git.diff(clone).stream().map(FileDiff::path).toList());
        assertEquals(
                List.of("two words.txt"),
                git.show(clone, head(clone)).stream().map(FileDiff::path).toList());
    }

    @Test
    void aRemoteThatPushesToTwoAddressesGetsBothBackOnceUnblocked() throws Exception {
        Path clone = cloned();
        run(clone, "config", "--add", "remote.origin.pushurl", "git@github.com:me/one.git");
        run(clone, "config", "--add", "remote.origin.pushurl", "git@github.com:me/two.git");

        git.change(clone, new CloneChange.BlockRemote(git.remotes(clone).getFirst(), true));
        assertTrue(git.remotes(clone).getFirst().blocked());
        git.change(clone, new CloneChange.BlockRemote(git.remotes(clone).getFirst(), false));

        assertEquals(
                List.of("git@github.com:me/one.git", "git@github.com:me/two.git"),
                git.settings(clone).stream()
                        .filter(setting -> setting.name().equals("remote.origin.pushurl"))
                        .map(setting -> setting.value().orElseThrow())
                        .toList());
    }

    @Test
    void aFailureGivesGitsReasonAndNotTheAdviceAfterIt() {
        assertEquals(
                "[rejected]        HEAD -> main (non-fast-forward)",
                Git.reason(
                        List.of(
                                "To github.com:me/luna.git",
                                " ! [rejected]        HEAD -> main (non-fast-forward)",
                                "error: failed to push some refs to 'github.com:me/luna.git'",
                                "hint: Updates were rejected because the tip of your current branch is behind",
                                "hint: See the 'Note about fast-forwards' in 'git push --help' for details."),
                        "failed"));
        assertEquals(
                "git@github.com: Permission denied (publickey).",
                Git.reason(
                        List.of(
                                "git@github.com: Permission denied (publickey).",
                                "fatal: Could not read from remote repository.",
                                "",
                                "Please make sure you have the correct access rights",
                                "and the repository exists."),
                        "failed"));
        assertEquals("the hook said no", Git.reason(List.of("checking", "the hook said no"), "failed"));
        assertEquals("failed", Git.reason(List.of("hint: only advice"), "failed"));
    }

    @Test
    void grepReadsTheLinesWhateverTheUsersColumnSetting() throws Exception {
        Path clone = cloned();
        run(clone, "config", "grep.column", "true");
        assertEquals(
                List.of(new GrepMatch("README.md", 1, "one")),
                git.grep(clone, "one", 10).matches());
    }

    @Test
    void aBranchAlreadyGoneOnItsRemoteIsStillDeletedHere() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        git.switchTo(clone, "feature");
        git.switchTo(clone, "main");
        run(source, "branch", "-D", "feature");

        git.deleteBranch(clone, new BranchDeletion("feature", true, Optional.of("origin")));

        assertEquals(List.of(new GitBranch("main", true, List.of("origin"), false)), untipped(git.branches(clone)));
    }

    @Test
    void aBranchItsRemoteDoesNotTrackIsDeleted() throws Exception {
        Path source = source();
        run(source, "branch", "feature");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "config", "remote.origin.fetch", "+refs/heads/main:refs/remotes/origin/main");

        git.deleteBranch(clone, new BranchDeletion("feature", false, Optional.of("origin")));

        assertEquals(
                List.of("main"),
                git.branches(source).stream().map(GitBranch::name).toList());
        assertEquals(
                List.of("main"),
                git.branches(clone).stream().map(GitBranch::name).toList());
    }

    /** A clone with its remote's default branch known, and the worktree of a task in it. */
    private Path taskWorktree() throws Exception {
        Path source = source();
        run(dir, "clone", "--quiet", source.toString(), "clone");
        Path worktree = dir.resolve("task");
        git.addTask(dir.resolve("clone"), worktree, "luna/task", "HEAD");
        return worktree;
    }

    private void commitFile(Path where, String file, String text) throws Exception {
        Files.writeString(where.resolve(file), text);
        run(where, "add", ".");
        run(where, "commit", "--quiet", "-m", "change " + file);
    }

    private static List<String> paths(TaskWork work) {
        return work.files().stream().map(FileDiff::path).toList();
    }

    private static List<String> headlines(TaskWork work) {
        return work.commits().commits().stream().map(Commit::headline).toList();
    }

    @Test
    void theWorkOfATaskIsItsCommitsAndWhatIsNotCommittedOncePerFile() throws Exception {
        Path worktree = taskWorktree();
        String start = head(worktree);
        assertEquals(
                new TaskWork(
                        Optional.of(start),
                        start,
                        new GitLog(List.of(), Map.of(), false, Set.of(), List.of()),
                        List.of()),
                git.work(worktree));
        Files.writeString(dir.resolve("clone").resolve("README.md"), "the main clone is dirty\n");

        commitFile(worktree, "README.md", "one\ntwo\n");
        run(worktree, "commit", "--quiet", "--amend", "-m", "amended");
        Files.writeString(worktree.resolve("README.md"), "one\ntwo\nthree\n");
        Files.writeString(worktree.resolve("staged.txt"), "staged\n");
        run(worktree, "add", "staged.txt");
        Files.writeString(worktree.resolve("untracked.txt"), "untracked\n");

        TaskWork work = git.work(worktree);
        assertEquals(Optional.of(start), work.base());
        assertEquals(head(worktree), work.head());
        assertEquals(List.of("amended"), headlines(work));
        assertEquals(List.of("README.md", "staged.txt", "untracked.txt"), paths(work));
        assertEquals(2, work.files().getFirst().additions(), "the commit and the edit over it are one change");
        assertEquals(work.files(), git.work(worktree).files(), "nothing was staged");
    }

    @Test
    void theWorkOfATaskLeavesOutWhatItWasRebasedOn() throws Exception {
        Path worktree = taskWorktree();
        run(worktree, "switch", "--quiet", "-c", "feat/topic");
        commitFile(worktree, "mine.txt", "mine\n");
        commitFile(dir.resolve("source"), "upstream.txt", "upstream\n");
        run(worktree, "fetch", "--quiet");
        run(worktree, "rebase", "--quiet", "origin/main");

        TaskWork work = git.work(worktree);
        assertEquals(Optional.of(head(dir.resolve("source"))), work.base());
        assertEquals(List.of("change mine.txt"), headlines(work));
        assertEquals(List.of("mine.txt"), paths(work));
    }

    @Test
    void theWorkOfATaskOnANewerBranchIsOnlyWhatIsNotCommittedUntilItCommits() throws Exception {
        Path worktree = taskWorktree();
        commitFile(dir.resolve("source"), "upstream.txt", "upstream\n");
        run(worktree, "fetch", "--quiet");
        run(worktree, "switch", "--quiet", "-c", "feat/topic", "origin/main");
        Files.writeString(worktree.resolve("mine.txt"), "mine\n");

        assertEquals(List.of("mine.txt"), paths(git.work(worktree)));
        assertEquals(List.of(), headlines(git.work(worktree)));
    }

    @Test
    void theWorkOfATaskLeavesOutTheDefaultBranchMergedIntoIt() throws Exception {
        Path worktree = taskWorktree();
        commitFile(worktree, "mine.txt", "mine\n");
        commitFile(dir.resolve("source"), "upstream.txt", "upstream\n");
        run(worktree, "fetch", "--quiet");
        run(worktree, "merge", "--quiet", "-m", "merge", "origin/main");

        TaskWork work = git.work(worktree);
        assertEquals(List.of("mine.txt"), paths(work));
        assertEquals(Set.of("merge", "change mine.txt"), Set.copyOf(headlines(work)));
    }

    @Test
    void theWorkOfATaskStaysOnceItWasMerged() throws Exception {
        Path worktree = taskWorktree();
        commitFile(worktree, "mine.txt", "mine\n");
        run(dir.resolve("source"), "pull", "--quiet", worktree.toString(), "luna/task");
        run(worktree, "fetch", "--quiet");
        assertEquals(List.of("mine.txt"), paths(git.work(worktree)));
    }

    @Test
    void theWorkOfATaskWhoseStartIsForgottenIsWhatIsNotCommitted() throws Exception {
        Path worktree = taskWorktree();
        commitFile(worktree, "mine.txt", "mine\n");
        Files.writeString(worktree.resolve("later.txt"), "later\n");
        run(worktree, "reflog", "expire", "--expire=all", "HEAD");

        TaskWork work = git.work(worktree);
        assertEquals(Optional.empty(), work.base());
        assertEquals(List.of("later.txt"), paths(work));
        assertEquals(List.of(), headlines(work));
    }

    @Test
    void theWorkOfATaskIsNeverReadFromTheCloneAroundAWorktreeThatIsGone() throws Exception {
        Path source = source();
        Path worktree = source.resolve("task");
        git.addTask(source, worktree, "luna/task", "HEAD");
        assertEquals(List.of(), git.work(worktree).files());
        run(source, "worktree", "remove", "task");
        Files.createDirectories(worktree);
        assertTrue(assertThrows(IOException.class, () -> git.work(worktree))
                .getMessage()
                .contains("no worktree"));
    }
}
