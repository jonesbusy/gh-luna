package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

/**
 * The folders the user told Copilot CLI to trust. In any other, a hidden run skips what the repository configures. In
 * these it runs the hooks and starts the MCP servers, and has no option against it.
 */
final class CopilotTrust {

    /** What Copilot CLI runs from a repository it trusts, Claude Code's hooks included. */
    private static final List<String> RUN = List.of(
            ".mcp.json",
            ".github/mcp.json",
            ".github/hooks",
            ".github/copilot",
            ".github/extensions",
            ".github/lsp.json",
            ".claude/settings.json",
            ".claude/settings.local.json");

    /** Its file starts with comments. */
    private static final ObjectMapper JSON = JsonMapper.builder()
            .configure(JsonParser.Feature.ALLOW_COMMENTS, true)
            .build();

    private CopilotTrust() {}

    /**
     * Fails when Copilot CLI trusts {@code folder} and the repository has something for it to run.
     *
     * @param home Copilot CLI's own folder
     * @throws IOException with a message for the user
     */
    static void requireNothingToRun(Path folder, Path home) throws IOException {
        Optional<String> found = RUN.stream()
                .filter(name -> Files.exists(folder.resolve(name), LinkOption.NOFOLLOW_LINKS))
                .findFirst();
        Path config = home.resolve("config.json");
        if (found.isPresent() && trusts(config, folder)) {
            throw new IOException("Copilot CLI trusts this folder, so it would run what " + found.get()
                    + " sets up, even for a read-only question. Take the folder out of trustedFolders in " + config
                    + ", or ask another agent");
        }
    }

    private static boolean trusts(Path config, Path folder) throws IOException {
        if (!Files.exists(config)) {
            return false;
        }
        JsonNode settings;
        try {
            settings = JSON.readTree(Files.readString(config));
        } catch (IOException unreadable) {
            // Not the cause: its message quotes the file
            throw new IOException("Copilot CLI's trusted folders could not be read in " + config);
        }
        for (JsonNode trusted : settings.path("trustedFolders")) {
            if (holds(trusted.asText(""), folder)) {
                return true;
            }
        }
        return false;
    }

    /** A folder inside a trusted one is trusted. */
    private static boolean holds(String trusted, Path folder) {
        if (trusted.isBlank()) {
            return false;
        }
        try {
            Path path = Path.of(trusted);
            return folder.startsWith(path.normalize()) || folder.startsWith(path.toRealPath());
        } catch (IOException | InvalidPathException gone) {
            return false;
        }
    }
}
