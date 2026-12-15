package io.github.jonesbusy.ghluna.cli;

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
        // Windows prints CRLF. The native executable can also log a Quarkus config warning before the version line,
        // so look for the version line instead of the whole output.
        String expected = "gh-luna " + System.getProperty("project.version", "0.0.1-SNAPSHOT");
        assertTrue(result.getOutput().lines().map(String::strip).anyMatch(expected::equals), result.getOutput());
    }

    @Test
    @Launch("smoke")
    void smoke(LaunchResult result) {
        assertTrue(result.getOutput().contains("Your pull requests"), result.getOutput());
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

    @Test
    @Launch(
            value = {"--repo", "not-a-repo"},
            exitCode = GhLunaCommand.EXIT_USAGE)
    void aBadRepoIsAUsageErrorEvenWithoutATerminal(LaunchResult result) {
        assertTrue(result.getErrorOutput().contains("--repo expects OWNER/NAME"), result.getErrorOutput());
    }

    @Test
    @Launch(
            value = {"--root", "no-such-folder-for-gh-luna"},
            exitCode = GhLunaCommand.EXIT_USAGE)
    void aMissingRootIsAUsageError(LaunchResult result) {
        assertTrue(result.getErrorOutput().contains("--root expects a folder"), result.getErrorOutput());
    }
}
