package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;

/** Copilot CLI streams deltas and then repeats the whole message, including between tool calls. */
final class CopilotTranscript extends Transcript {
    private final Optional<String> resumed;
    private boolean streamed;
    private boolean error;

    CopilotTranscript(Optional<String> resumed) {
        this.resumed = resumed;
    }

    @Override
    void read(JsonNode event) {
        JsonNode data = event.path("data");
        switch (event.path("type").asText()) {
            // Only the final result echoes the id when resuming.
            case "session.resume" -> resumed.ifPresent(this::session);
            case "session.start" -> session(data.path("sessionId").asText(""));
            case "assistant.message_delta" -> {
                String delta = data.path("deltaContent").asText("");
                streamed |= !delta.isEmpty();
                text(delta);
            }
            case "assistant.message" -> {
                if (!streamed) text(data.path("content").asText(""));
                streamed = false;
                newBlock();
            }
            case "tool.execution_start" -> tool(data.path("toolName").asText(), data.path("arguments"));
            case "session.error" -> {
                error = true;
                privateFailure(data.path("message").asText());
            }
            case "result" -> {
                if (!error && textSaid() && event.path("exitCode").asInt(-1) == 0) completed();
            }
            default -> {}
        }
    }
}
