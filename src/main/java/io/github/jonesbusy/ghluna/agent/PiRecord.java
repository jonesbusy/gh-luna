package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;

/**
 * pi's record: {@code <time>_<session>.jsonl} in its sessions folder, one entry per line. Its messages are entries of
 * type {@code message}; a tool's result and a command typed in the tab have roles of their own.
 */
final class PiRecord extends AgentRecord {

    @Override
    void read(JsonNode entry) {
        if (!entry.path("type").asText().equals("message")) {
            return;
        }
        JsonNode message = entry.path("message");
        switch (message.path("role").asText()) {
            case "user" -> {
                String text = plain(message.path("content")).strip();
                if (!text.isEmpty()) {
                    question(text);
                }
            }
            case "assistant" -> assistant(message);
            default -> {}
        }
    }

    private void assistant(JsonNode message) {
        for (JsonNode part : message.path("content")) {
            switch (part.path("type").asText()) {
                case "text" -> text(part.path("text").asText(""));
                case "toolCall" -> tool(part.path("name").asText(), part.path("arguments"));
                default -> {}
            }
        }
        switch (message.path("stopReason").asText("")) {
            case "stop", "length" -> ended(Ending.DONE, "");
            case "aborted" -> ended(Ending.STOPPED, "");
            case "error" ->
                ended(Ending.FAILED, "pi: " + message.path("errorMessage").asText("it failed"));
            default -> ended(Ending.ANSWERING, "");
        }
    }
}
