package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;

/** Claude Code's {@code --output-format stream-json}: the text comes in pieces, each tool use whole. */
final class ClaudeTranscript extends Transcript {

    private boolean signedOut;

    @Override
    void read(JsonNode event) {
        session(event.path("session_id").asText(""));
        // What an agent of the agent says is not the answer
        if (event.path("parent_tool_use_id").isTextual()) {
            return;
        }
        switch (event.path("type").asText()) {
            case "stream_event" -> piece(event.path("event"));
            case "assistant" -> {
                signedOut |= event.path("error").asText().equals("authentication_failed");
                for (JsonNode part : event.path("message").path("content")) {
                    if (part.path("type").asText().equals("tool_use")) {
                        tool(part.path("name").asText(), part.path("input"));
                    }
                }
            }
            case "result" -> result(event);
            default -> {}
        }
    }

    private void piece(JsonNode event) {
        switch (event.path("type").asText()) {
            case "content_block_start" -> {
                if (event.path("content_block").path("type").asText().equals("text")) {
                    newBlock();
                }
            }
            case "content_block_delta" -> text(event.path("delta").path("text").asText(""));
            default -> {}
        }
    }

    private void result(JsonNode event) {
        String result = event.path("result").asText("");
        if (event.path("is_error").asBoolean(false)
                || !event.path("subtype").asText().equals("success")) {
            failed(signedOut, result.isBlank() ? event.path("subtype").asText() : result);
            return;
        }
        if (!textSaid()) {
            text(result);
        }
        completed();
    }
}
