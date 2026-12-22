package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class LocalConfigTest {

    @Test
    void theSettingsGitListsAreSplitOnNulThenOnTheFirstLineBreak() {
        assertEquals(
                List.of(
                        new LocalConfig.Entry("core.bare", Optional.of("false")),
                        new LocalConfig.Entry("core.fsmonitor", Optional.empty()),
                        new LocalConfig.Entry("alias.two", Optional.of("one\ntwo")),
                        new LocalConfig.Entry("user.name", Optional.of(""))),
                LocalConfig.entries("core.bare\nfalse\0core.fsmonitor\0alias.two\none\ntwo\0user.name\n\0"));
    }

    private static String fingerprint(Map<String, String> hooks, String... settings) {
        List<LocalConfig.Entry> entries = new ArrayList<>();
        for (int index = 0; index < settings.length; index += 2) {
            entries.add(new LocalConfig.Entry(settings[index], Optional.ofNullable(settings[index + 1])));
        }
        return LocalConfig.fingerprint(entries, hooks);
    }

    @Test
    void theFingerprintFollowsEachSettingItsValueAndEachHook() {
        String trusted = fingerprint(Map.of("pre-commit", "aa"), "core.sshcommand", "ssh -i key");
        assertTrue(trusted.matches("sha256:[0-9a-f]{64}"), trusted);

        assertEquals(trusted, fingerprint(Map.of("pre-commit", "aa"), "core.sshcommand", "ssh -i key"));
        assertNotEquals(trusted, fingerprint(Map.of("pre-commit", "aa"), "core.sshcommand", "ssh -i other"));
        assertNotEquals(
                trusted,
                fingerprint(Map.of("pre-commit", "aa"), "core.sshcommand", "ssh -i key", "core.fsmonitor", "monitor"));
        assertNotEquals(trusted, fingerprint(Map.of("pre-commit", "bb"), "core.sshcommand", "ssh -i key"));
        assertNotEquals(
                trusted, fingerprint(Map.of("pre-commit", "aa", "pre-push", "aa"), "core.sshcommand", "ssh -i key"));
        assertNotEquals(trusted, fingerprint(Map.of(), "core.sshcommand", "ssh -i key"));
    }

    @Test
    void theFingerprintIgnoresOrderButNotTheWayAValueIsWritten() {
        assertEquals(
                fingerprint(Map.of(), "credential.helper", "a", "core.fsmonitor", "b"),
                fingerprint(Map.of(), "core.fsmonitor", "b", "credential.helper", "a"));
        // A key alone is true, which is not the same as an empty value
        assertNotEquals(fingerprint(Map.of(), "core.fsmonitor", null), fingerprint(Map.of(), "core.fsmonitor", ""));
        assertNotEquals(fingerprint(Map.of(), "remote.a.vcs", "b"), fingerprint(Map.of(), "remote.a", "vcs=b"));
    }

    @Test
    void settingsThatRunAProgramOrMoveTheWorkTreeAreRisky() {
        for (String name : List.of(
                "core.fsmonitor",
                "core.sshCommand",
                "core.worktree",
                "core.hooksPath",
                "core.gitProxy",
                "core.askPass",
                "credential.helper",
                "credential.https://github.com.helper",
                "filter.lfs.process",
                "remote.origin.uploadpack",
                "remote.my.fork.receivepack",
                "remote.origin.vcs",
                "gpg.program",
                "gpg.ssh.program",
                "include.path",
                "includeIf.gitdir:/x/.path",
                "protocol.ext.allow")) {
            assertTrue(LocalConfig.risky(name), name);
        }
    }

    @Test
    void whatAPlainCloneSetsIsNotRisky() {
        for (String name : List.of(
                "core.repositoryformatversion",
                "core.filemode",
                "core.bare",
                "core.logallrefupdates",
                "remote.origin.url",
                "remote.origin.fetch",
                "branch.main.remote",
                "branch.main.merge",
                "remote.core.worktree.url",
                "user.name")) {
            assertFalse(LocalConfig.risky(name), name);
        }
    }

    @Test
    void eachRiskyNameIsKeptOnceInOrder() {
        assertEquals(
                List.of("core.sshcommand", "core.fsmonitor"),
                LocalConfig.risky(List.of("core.bare", "core.sshcommand", "core.fsmonitor", "core.sshcommand")));
    }
}
