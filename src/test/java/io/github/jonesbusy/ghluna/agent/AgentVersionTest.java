package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AgentVersionTest {
    @Test
    void acceptsTheInstalledReleasesAndNewerVersions() throws IOException {
        AgentVersion.require(AgentKind.CLAUDE, Optional.of("2.1.358 (Claude Code)"));
        AgentVersion.require(AgentKind.OPENCODE, Optional.of("opencode v2.6.7+e78283a"));
        AgentVersion.require(AgentKind.PI, Optional.of("1.12.0"));
        AgentVersion.require(AgentKind.CODEX, Optional.of("codex-cli 0.180.0"));
        AgentVersion.require(AgentKind.COPILOT, Optional.of("GitHub Copilot CLI 1.0.129."));
        AgentVersion.require(AgentKind.HERMES, Optional.of("Hermes Agent v1.1.2 (2026.9.24)"));
        AgentVersion.require(AgentKind.CODEX, Optional.of("codex-cli 0.1000.0"));
        AgentVersion.require(AgentKind.CLAUDE, Optional.of("3.0.0"));
    }

    @Test
    void rejectsAnOlderPatchAndMalformedOutput() {
        assertThrows(IOException.class, () -> AgentVersion.require(AgentKind.CLAUDE, Optional.of("2.1.357")));
        assertThrows(IOException.class, () -> AgentVersion.require(AgentKind.PI, Optional.of("999999999999.0.0")));
    }
}
