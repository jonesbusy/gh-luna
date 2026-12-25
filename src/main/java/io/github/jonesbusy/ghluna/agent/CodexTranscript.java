package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;

/** Codex exec emits one completed item per message and one completion per turn. */
final class CodexTranscript extends Transcript {
    @Override
    void read(JsonNode event) {
        JsonNode item = event.path("item");
        switch (event.path("type").asText()) {
            case "thread.started" -> session(event.path("thread_id").asText(""));
            case "item.started" -> {
                if (item.path("type").asText().equals("command_execution")) {
                    tool("shell", item);
                }
            }
            case "item.completed" -> {
                if (item.path("type").asText().equals("agent_message")) {
                    newBlock();
                    text(item.path("text").asText(""));
                }
            }
            case "turn.completed" -> {
                if (textSaid()) {
                    completed();
                }
            }
            case "turn.failed" ->
                privateFailure(event.path("error").path("message").asText());
            case "error" -> privateFailure(event.path("message").asText());
            default -> {}
        }
    }
}
