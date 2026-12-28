package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;

/**
 * Copilot CLI's record: {@code events.jsonl} in the folder of the session, one event per line, without the streamed
 * parts. Each round of tools has a {@code assistant.turn_end} of its own: only one after a message that asks for no tool
 * ends the answer.
 */
final class CopilotRecord extends AgentRecord {
    private boolean finalMessage;

    @Override
    void read(JsonNode entry) {
        JsonNode data = entry.path("data");
        switch (entry.path("type").asText()) {
            case "user.message" -> {
                // Its own notes, such as what it remembers, name their source
                if (data.path("source").asText("").isEmpty()) {
                    finalMessage = false;
                    question(data.path("content").asText(""));
                }
            }
            case "assistant.message" -> {
                String content = data.path("content").asText("");
                text(content);
                finalMessage = !content.isBlank() && data.path("toolRequests").isEmpty();
            }
            case "tool.execution_start" -> {
                finalMessage = false;
                tool(data.path("toolName").asText(), data.path("arguments"));
            }
            case "assistant.turn_end" -> {
                if (finalMessage) ended(Ending.DONE, "");
            }
            case "abort" -> ended(Ending.STOPPED, "");
            case "session.error" -> ended(Ending.FAILED, "Copilot CLI could not complete this turn");
            default -> {}
        }
    }
}
