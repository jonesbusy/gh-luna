package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;

/** pi's {@code --mode json}: the text comes in pieces, and the end of each message says why it ended. */
final class PiTranscript extends Transcript {

    @Override
    void read(JsonNode event) {
        switch (event.path("type").asText()) {
            case "session" -> session(event.path("id").asText(""));
            case "message_update" -> {
                JsonNode piece = event.path("assistantMessageEvent");
                switch (piece.path("type").asText()) {
                    case "text_start" -> newBlock();
                    case "text_delta" -> text(piece.path("delta").asText(""));
                    default -> {}
                }
            }
            case "tool_execution_start" -> tool(event.path("toolName").asText(), event.path("args"));
            case "message_end" -> ended(event.path("message"));
            default -> {}
        }
    }

    /** pi may try again after an error: the last message counts. */
    private void ended(JsonNode message) {
        if (!message.path("role").asText().equals("assistant")) {
            return;
        }
        switch (message.path("stopReason").asText()) {
            case "stop" -> completed();
            case "length" -> failed(false, "the answer reached the model's length limit");
            case "error", "aborted" -> {
                String said = message.path("errorMessage").asText("");
                failed(false, said.isBlank() ? "the model could not answer" : said);
            }
            default -> {}
        }
    }
}
