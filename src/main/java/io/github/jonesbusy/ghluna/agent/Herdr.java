package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Opens an agent in a tab of the Herdr gh-luna runs in, through Herdr's own command. Nothing is kept here: the name of
 * the agent comes from its conversation, so Herdr itself says whether it is open already. A tab is never closed.
 */
final class Herdr {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration ANSWER = Duration.ofSeconds(10);

    /** How long Herdr itself waits for the agent, and a little more for its answer. */
    private static final Duration READY = Duration.ofSeconds(30);

    private final Path program;
    private final Optional<String> workspace;

    /** @param workspace the workspace of gh-luna's own pane, where the tab opens */
    Herdr(Path program, Optional<String> workspace) {
        this.program = program;
        this.workspace = workspace.filter(id -> !id.isBlank());
    }

    /** What Herdr answered: its result, or the code and the message of its refusal. */
    private record Answer(JsonNode result, String code, String message) {

        boolean ok() {
            return code.isEmpty();
        }
    }

    /**
     * Moves the focus to the agent that has {@code session} open, or opens it in a new tab, which gets the focus first:
     * the user sees the agent start, and what it says when it does not.
     */
    void open(AgentKind kind, Path folder, String session, String title) throws IOException {
        List<String> resuming = kind.resuming(session);
        String name = name(kind, session);
        Answer focused = run(ANSWER, folder, List.of("agent", "focus", name));
        if (focused.ok()) {
            return;
        }
        if (!focused.code().equals("agent_not_found")) {
            throw refused(focused);
        }

        List<String> create = new ArrayList<>(List.of("tab", "create"));
        workspace.ifPresent(id -> create.addAll(List.of("--workspace", id)));
        create.addAll(List.of("--cwd", folder.toString(), "--label", title, "--focus"));
        Answer created = run(ANSWER, folder, create);
        if (!created.ok()) {
            throw refused(created);
        }
        String pane = created.result().path("root_pane").path("pane_id").asText("");
        if (pane.isEmpty()) {
            throw new IOException("Herdr opened a tab but did not name its pane: update Herdr");
        }

        List<String> start = new ArrayList<>(List.of("agent", "start", name, "--kind", kind.program()));
        start.addAll(List.of("--pane", pane, "--timeout", String.valueOf(READY.toMillis()), "--"));
        start.addAll(resuming);
        Answer started = run(READY.plus(ANSWER), folder, start);
        // Not ready is open all the same: the agent asks something first, such as whether to trust the folder
        if (!started.ok() && !started.code().equals("agent_not_ready")) {
            throw new IOException(kind.title() + " did not start in its Herdr tab: " + started.message());
        }
    }

    /** Herdr's name for the agent of a conversation: the same each time, within the letters and length it takes. */
    static String name(AgentKind kind, String session) {
        String id = UUID.nameUUIDFromBytes((kind.program() + " " + session).getBytes(StandardCharsets.UTF_8))
                .toString();
        return "luna-" + id.substring(0, 18);
    }

    private static IOException refused(Answer answer) {
        return new IOException("Herdr refused: " + answer.message());
    }

    private Answer run(Duration timeout, Path folder, List<String> arguments) throws IOException {
        List<String> command = new ArrayList<>(List.of(program.toString()));
        command.addAll(arguments);
        StringBuilder output = new StringBuilder();
        LiveCommand.Ending ending;
        try {
            ending = LiveCommand.start(
                            new LiveCommand.Request(command, folder, Map.of(), Agents::token, "", timeout),
                            line -> output.append(line).append('\n'))
                    .await();
        } catch (IOException cannotStart) {
            // The system's message holds the whole command
            throw new IOException("Herdr's command could not be started", cannotStart);
        }
        if (ending.end() != LiveCommand.End.FINISHED) {
            throw new IOException("Herdr did not answer in time");
        }
        if (ending.exitCode() == 0) {
            return new Answer(json(output.toString()).path("result"), "", "");
        }
        JsonNode error = json(ending.errors()).path("error");
        String message = Transcript.oneLine(error.path("message").asText(""));
        return new Answer(
                error,
                error.path("code").asText("unknown"),
                message.isEmpty() ? "its command failed with exit code " + ending.exitCode() : message);
    }

    private static JsonNode json(String text) {
        try {
            return JSON.readTree(text);
        } catch (JsonProcessingException notJson) {
            return JSON.missingNode();
        }
    }
}
