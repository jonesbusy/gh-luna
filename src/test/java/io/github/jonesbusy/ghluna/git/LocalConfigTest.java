package io.github.jonesbusy.ghluna.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class LocalConfigTest {

    @Test
    void theNamesGitListsAreSplitOnNulOrLines() {
        assertEquals(
                List.of("core.bare", "remote.origin.url", "core.worktree"),
                LocalConfig.names("core.bare\0remote.origin.url\0core.worktree\0"));
        assertEquals(List.of("core.bare", "core.fsmonitor"), LocalConfig.names("core.bare\ncore.fsmonitor\n"));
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
