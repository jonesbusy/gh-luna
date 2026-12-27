package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/**
 * A folder that arrived with its {@code .git}, from an archive or a shared drive, carries a configuration nobody chose.
 * Git runs nothing it names, and lists nothing outside the folder, until the user trusts the folder.
 */
class UntrustedConfigTest {

    @TempDir
    Path dir;

    private Map<String, String> environment;

    private Path trustFile;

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
        trustFile = dir.resolve("home").resolve("gh-luna").resolve("trusted-folders");
        git = new Git("git", environment, TrustedFolders.at(trustFile));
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

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void aWorktreeInheritsTheTrustOfTheCloneItWasMadeFrom() throws Exception {
        Path clone = plainClone().toRealPath();
        Path hook = Files.writeString(clone.resolve(".git/hooks/pre-commit"), "#!/bin/sh\n");
        assertTrue(hook.toFile().setExecutable(true));
        Path tree = dir.toRealPath().resolve("tree");
        run(clone, "worktree", "add", "-b", "luna/1", tree.toString());

        git.inheritTrust(clone, tree);
        assertFalse(git.untrusted(tree).isEmpty(), "the clone is not trusted either");

        git.untrusted(clone);
        git.trust(clone);
        assertFalse(git.untrusted(tree).isEmpty(), "trust goes by folder");
        git.inheritTrust(clone, tree);
        assertTrue(git.untrusted(tree).isEmpty());

        Files.writeString(hook, "#!/bin/sh\necho changed\n");
        git.inheritTrust(clone, tree);
        assertFalse(git.untrusted(tree).isEmpty(), "a hook changed since");
    }

    /** A clone of a local repository, as {@code git clone} leaves it: no configuration beyond the remote. */
    private Path plainClone() throws Exception {
        Path source = Files.createDirectories(dir.resolve("source"));
        run(source, "init", "--quiet");
        Files.writeString(source.resolve("README.md"), "one\n");
        run(source, "add", ".");
        run(source, "commit", "--quiet", "-m", "first");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        return clone;
    }

    /** A script that leaves {@code marker} behind when git runs it. */
    private Path script(String name, Path marker) throws IOException {
        Path script = Files.writeString(dir.resolve(name), "#!/bin/sh\ntouch '" + marker + "'\nexit 1\n");
        assertTrue(script.toFile().setExecutable(true));
        return script;
    }

    @Test
    void aPlainCloneIsTrustedWithoutAQuestion() throws Exception {
        Path clone = plainClone();

        assertEquals(List.of(), git.untrusted(clone));
        assertEquals("main", git.status(clone).branch());
        git.fetch(clone);
        assertFalse(Files.exists(trustFile), "nothing to remember for a plain clone");
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the scripts are POSIX shell")
    void anSshCommandInTheLocalConfigIsNotRunByTheFetch() throws Exception {
        Path clone = plainClone();
        Path marker = dir.resolve("ssh-ran");
        run(clone, "config", "remote.origin.url", "ssh://git@example.invalid/octocat/gh-luna.git");
        run(clone, "config", "core.sshCommand", script("ssh", marker).toString());

        assertEquals(List.of("core.sshcommand"), git.untrusted(clone));
        UntrustedFolderException refused = assertThrows(UntrustedFolderException.class, () -> git.fetch(clone));
        assertTrue(refused.getMessage().contains("core.sshcommand"), refused.getMessage());
        assertFalse(Files.exists(marker), "the ssh command ran");

        // Trusted, the same fetch runs it: the guard, not the setup, kept it from running
        git.trust(clone);
        assertThrows(IOException.class, () -> git.fetch(clone));
        assertTrue(Files.exists(marker));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the scripts are POSIX shell")
    void anFsmonitorInTheLocalConfigIsNotRunByTheStatus() throws Exception {
        Path clone = plainClone();
        Path marker = dir.resolve("fsmonitor-ran");
        run(clone, "config", "core.fsmonitor", script("fsmonitor", marker).toString());

        assertEquals(List.of("core.fsmonitor"), git.untrusted(clone));
        assertThrows(UntrustedFolderException.class, () -> git.status(clone));
        assertThrows(UntrustedFolderException.class, () -> git.files(clone));
        assertThrows(UntrustedFolderException.class, () -> git.grep(clone, "one", 10));
        assertFalse(Files.exists(marker), "the fsmonitor ran");

        git.trust(clone);
        git.status(clone);
        assertTrue(Files.exists(marker));
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the scripts are POSIX shell")
    void anUploadPackOfALocalRemoteIsNotRunByTheFetch() throws Exception {
        Path clone = plainClone();
        Path marker = dir.resolve("uploadpack-ran");
        run(
                clone,
                "config",
                "remote.origin.uploadpack",
                script("uploadpack", marker).toString());

        assertEquals(List.of("remote.origin.uploadpack"), git.untrusted(clone));
        assertThrows(UntrustedFolderException.class, () -> git.fetch(clone));
        assertFalse(Files.exists(marker), "the upload pack ran");
    }

    @Test
    void aWorkTreeOutsideTheFolderIsNotListed() throws Exception {
        Path clone = plainClone();
        Path outside = Files.createDirectories(dir.resolve("outside"));
        Files.writeString(outside.resolve("secret.txt"), "private\n");
        run(clone, "config", "core.worktree", outside.toString());

        assertEquals(List.of("core.worktree"), git.untrusted(clone));
        assertThrows(UntrustedFolderException.class, () -> git.files(clone));
        assertThrows(UntrustedFolderException.class, () -> git.status(clone));
        assertThrows(UntrustedFolderException.class, () -> git.commit(clone, "take it", List.of()));
    }

    @Test
    void aWorkTreeThatNamesTheFolderItselfIsAllowed() throws Exception {
        Path clone = plainClone();
        // As a submodule's configuration does
        run(clone, "config", "core.worktree", clone.toString());

        assertEquals(List.of(), git.untrusted(clone));
        assertEquals(List.of("README.md"), git.files(clone));
    }

    @Test
    void anExecutableHookIsFlaggedAndTheSamplesAreNot() throws Exception {
        Path clone = plainClone();
        Path hooks = Files.createDirectories(clone.resolve(".git").resolve("hooks"));
        Path sample = Files.writeString(hooks.resolve("pre-push.sample"), "#!/bin/sh\n");
        sample.toFile().setExecutable(true);
        assertEquals(List.of(), git.untrusted(clone));

        Path hook = Files.writeString(hooks.resolve("pre-commit"), "#!/bin/sh\n");
        assertTrue(hook.toFile().setExecutable(true));
        assertEquals(List.of("hook pre-commit"), git.untrusted(clone));
    }

    @Test
    void anIncludeAndASettingOfTheWorktreeFileAreFlagged() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "include.path", dir.resolve("elsewhere").toString());
        run(clone, "config", "extensions.worktreeConfig", "true");
        run(clone, "config", "--worktree", "core.sshCommand", "ssh -i key");

        assertEquals(List.of("include.path", "core.sshcommand"), git.untrusted(clone));
    }

    /** A later run, which reads the trust file afresh. */
    private Git later() {
        return new Git("git", environment, TrustedFolders.at(trustFile));
    }

    @Test
    void theTrustIsRememberedOutsideTheRepositoryWhileTheConfigStaysTheSame() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "core.fsmonitor", "false-monitor");
        assertEquals(List.of("core.fsmonitor"), git.untrusted(clone));

        git.trust(clone);

        assertEquals(List.of(), git.untrusted(clone));
        assertEquals(List.of(), later().untrusted(clone));
        assertEquals(List.of(), later().untrusted(clone));
        List<String> lines = Files.readAllLines(trustFile);
        assertEquals(1, lines.size());
        assertTrue(lines.getFirst()
                .matches("sha256:[0-9a-f]{64} "
                        + Pattern.quote(clone.toRealPath().toString())));
        assertFalse(Files.readString(trustFile).contains("false-monitor"), "a value is never written");
        assertFalse(Files.readString(clone.resolve(".git").resolve("config")).contains("trust"));
    }

    @Test
    void aSettingAddedAfterTheTrustIsAskedAbout() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "core.sshCommand", "ssh -i key");
        git.untrusted(clone);
        git.trust(clone);

        run(clone, "config", "core.fsmonitor", "false-monitor");

        assertEquals(List.of("core.sshcommand", "core.fsmonitor"), later().untrusted(clone));
        assertEquals(List.of("core.sshcommand", "core.fsmonitor"), git.untrusted(clone), "asked on the next open");
        assertThrows(UntrustedFolderException.class, () -> git.status(clone));
    }

    @Test
    void aValueChangedAfterTheTrustIsAskedAbout() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "core.sshCommand", "ssh -i key");
        git.untrusted(clone);
        git.trust(clone);
        assertEquals(List.of(), later().untrusted(clone));

        run(clone, "config", "core.sshCommand", "ssh -i another");

        UntrustedFolderException refused = assertThrows(UntrustedFolderException.class, () -> {
            Git next = later();
            assertEquals(List.of("core.sshcommand"), next.untrusted(clone));
            next.fetch(clone);
        });
        assertFalse(refused.getMessage().contains("another"), "a value is never shown: it may hold a secret");

        // Trusted again, the new value is remembered in place of the old one
        Git next = later();
        next.untrusted(clone);
        next.trust(clone);
        assertEquals(List.of(), later().untrusted(clone));
        assertEquals(1, Files.readAllLines(trustFile).size());
    }

    @Test
    void aHookAddedOrChangedAfterTheTrustIsAskedAbout() throws Exception {
        Path clone = plainClone();
        Path hooks = Files.createDirectories(clone.resolve(".git").resolve("hooks"));
        Path hook = Files.writeString(hooks.resolve("pre-commit"), "#!/bin/sh\nexit 0\n");
        assertTrue(hook.toFile().setExecutable(true));
        assertEquals(List.of("hook pre-commit"), git.untrusted(clone));
        git.trust(clone);
        assertEquals(List.of(), later().untrusted(clone));

        Files.writeString(hook, "#!/bin/sh\ncurl example.invalid\n");
        assertEquals(List.of("hook pre-commit"), later().untrusted(clone));
        Git next = later();
        next.untrusted(clone);
        next.trust(clone);
        assertEquals(List.of(), later().untrusted(clone));

        Path added = Files.writeString(hooks.resolve("post-checkout"), "#!/bin/sh\n");
        assertTrue(added.toFile().setExecutable(true));
        assertEquals(List.of("hook post-checkout", "hook pre-commit"), later().untrusted(clone));
    }

    @Test
    void theTrustCoversWhatTheUserWasShownNotWhatCameAfter() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "core.sshCommand", "ssh -i key");
        assertEquals(List.of("core.sshcommand"), git.untrusted(clone));

        // Changed between the question and the answer
        run(clone, "config", "core.sshCommand", "ssh -i another");
        git.trust(clone);

        assertEquals(List.of("core.sshcommand"), later().untrusted(clone));
    }

    @Test
    void aFolderTrustedBeforeFingerprintsWereKeptIsAskedAboutOnceMore() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "core.fsmonitor", "false-monitor");
        Files.createDirectories(trustFile.getParent());
        Files.write(trustFile, List.of(clone.toRealPath().toString()));

        assertEquals(List.of("core.fsmonitor"), git.untrusted(clone));
        git.trust(clone);

        assertEquals(List.of(), later().untrusted(clone));
        assertEquals(1, Files.readAllLines(trustFile).size());
    }

    /**
     * A clone whose submodule {@code sub} is checked out, with the commands gh-luna runs set to enter submodules by the
     * user's own configuration, as {@code submodule.recurse} and {@code fetch.recurseSubmodules} do.
     */
    private Path cloneWithSubmodule() throws Exception {
        Path library = Files.createDirectories(dir.resolve("library"));
        run(library, "init", "--quiet");
        Files.writeString(library.resolve("lib.txt"), "one\n");
        run(library, "add", ".");
        run(library, "commit", "--quiet", "-m", "library");
        Path source = Files.createDirectories(dir.resolve("source"));
        run(source, "init", "--quiet");
        Files.writeString(source.resolve("README.md"), "one\n");
        run(source, "add", ".");
        run(source, "-c", "protocol.file.allow=always", "submodule", "--quiet", "add", library.toString(), "sub");
        run(source, "commit", "--quiet", "-m", "first");
        Path clone = dir.resolve("clone");
        git.clone(source.toString(), clone);
        run(clone, "-c", "protocol.file.allow=always", "submodule", "--quiet", "update", "--init");
        Files.writeString(Path.of(environment.get("GIT_CONFIG_GLOBAL")), """
                [submodule]
                	recurse = true
                [fetch]
                	recurseSubmodules = true
                [push]
                	recurseSubmodules = on-demand
                """, StandardOpenOption.APPEND);
        return clone;
    }

    private int exitOf(Path where, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(where.toFile()).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        process.getInputStream().readAllBytes();
        return process.waitFor();
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the scripts are POSIX shell")
    void aSubmodulesOwnFsmonitorIsNotRunWhenTheCloneIsReadOrChanged() throws Exception {
        Path clone = cloneWithSubmodule();
        Path marker = dir.resolve("fsmonitor-ran");
        Path submodule = clone.resolve("sub");
        run(submodule, "config", "core.fsmonitor", script("fsmonitor", marker).toString());
        // Changed inside: only git run in the submodule could tell
        Files.writeString(submodule.resolve("lib.txt"), "changed\n");
        Files.writeString(clone.resolve("README.md"), "two\n");

        assertEquals(List.of(), git.untrusted(clone), "the clone's own config is plain");
        git.fetch(clone);
        GitStatus status = git.status(clone);
        assertTrue(status.change("README.md").isPresent());
        assertTrue(status.change("sub").isEmpty(), "changes inside a submodule are not looked for");
        git.diff(clone);
        git.files(clone);
        git.grep(clone, "one", 10);
        git.pull(clone);
        git.createBranch(clone, "topic");
        git.switchTo(clone, "main");
        git.commit(clone, "everything", List.of());
        assertThrows(IOException.class, () -> git.commit(clone, "the submodule", List.of("sub")));
        git.reset(clone);
        assertFalse(Files.exists(marker), "the submodule's fsmonitor ran");

        // The guard is gh-luna's flags: git's own status, with the same configuration, runs it
        run(clone, "status");
        assertTrue(Files.exists(marker));
    }

    @Test
    void aSubmodulesNewCommitStillShows() throws Exception {
        Path clone = cloneWithSubmodule();
        Path submodule = clone.resolve("sub");
        Files.writeString(submodule.resolve("lib.txt"), "two\n");
        run(submodule, "commit", "--quiet", "-am", "moved on");

        assertTrue(git.status(clone).change("sub").isPresent());
    }

    @Test
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the scripts are POSIX shell")
    void aSubmodulesOwnSshCommandIsNotRunByTheFetch() throws Exception {
        Path clone = cloneWithSubmodule();
        Path marker = dir.resolve("ssh-ran");
        Path submodule = clone.resolve("sub");
        run(submodule, "config", "remote.origin.url", "ssh://git@example.invalid/octocat/library.git");
        run(submodule, "config", "core.sshCommand", script("ssh", marker).toString());

        assertEquals(List.of(), git.untrusted(clone));
        git.fetch(clone);
        git.pull(clone);
        git.updateBranch(clone, "main");
        assertFalse(Files.exists(marker), "the submodule's ssh command ran");

        // git's own fetch, with the same configuration, goes into the submodule
        exitOf(clone, "fetch");
        assertTrue(Files.exists(marker));
    }

    @Test
    void anUntrustedCloneIsNeverTakenForOneWhoseRemoteIsGone() throws Exception {
        Path clone = plainClone();
        run(clone, "config", "remote.origin.url", dir.resolve("gone").toString());
        assertFalse(git.reachable(clone, "origin"));

        run(clone, "config", "core.fsmonitor", "false-monitor");
        git.untrusted(clone);
        assertTrue(git.reachable(clone, "origin"), "unknown counts as reachable: the clone is kept");
    }
}
