package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;

/** OpenCode's {@code run --format json}: each part of the answer comes whole, once it is written. */
final class OpenCodeTranscript extends Transcript {

    @Override
    void read(JsonNode event) {
        session(event.path("sessionID").asText(""));
        JsonNode part = event.path("part");
        switch (event.path("type").asText()) {
            case "text" -> {
                newBlock();
                text(part.path("text").asText(""));
            }
            case "tool_use" ->
                tool(part.path("tool").asText(), part.path("state").path("input"));
            case "step_finish" -> {
                switch (part.path("reason").asText()) {
                    case "stop" -> completed();
                    case "length" -> failed(false, "the answer reached the model's length limit");
                    default -> {}
                }
            }
            case "error" -> {
                JsonNode error = event.path("error");
                String message = error.path("message")
                        .asText(error.path("data").path("message").asText(""));
                failed(
                        error.path("type").asText().equals("provider.auth")
                                || error.path("status").asInt() == 401,
                        message.isBlank() ? "the model could not answer" : message);
            }
            default -> {}
        }
    }
}
