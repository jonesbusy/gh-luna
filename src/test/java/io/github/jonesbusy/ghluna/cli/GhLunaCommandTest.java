package io.github.jonesbusy.ghluna.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.main.Launch;
import io.quarkus.test.junit.main.LaunchResult;
import io.quarkus.test.junit.main.QuarkusMainTest;
import org.junit.jupiter.api.Test;

/** Runs the CLI in the JVM. {@link GhLunaCommandIT} runs the same checks against the runner JAR or native binary. */
@QuarkusMainTest
class GhLunaCommandTest {

    @Test
    @Launch("--version")
    void version(LaunchResult result) {
        assertEquals("gh-luna " + System.getProperty("project.version", "0.0.1-SNAPSHOT"), result.getOutput());
    }

    @Test
    @Launch("smoke")
    void smoke(LaunchResult result) {
        assertTrue(result.getOutput().contains("signed in as octocat"), result.getOutput());
        assertTrue(result.getOutput().contains("Personal"), result.getOutput());
        assertTrue(result.getOutput().contains("Smoke test passed: gh-luna "), result.getOutput());
    }

    @Test
    @Launch(
            value = {},
            exitCode = GhLunaCommand.EXIT_NO_TERMINAL)
    void refusesToStartTheTuiWithoutATerminal(LaunchResult result) {
        assertTrue(result.getErrorOutput().contains("needs an interactive terminal"), result.getErrorOutput());
    }

    @Test
    @Launch("--help")
    void helpListsTheCommands(LaunchResult result) {
        assertTrue(result.getOutput().contains("smoke"), result.getOutput());
        assertTrue(result.getOutput().contains("whoami"), result.getOutput());
    }
}
