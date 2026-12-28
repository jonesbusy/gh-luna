package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;

/** Hermes chat's stream-json result carries the final session id and the whole answer. */
final class HermesTranscript extends Transcript {
    @Override
    void read(JsonNode event) {
        switch (event.path("type").asText()) {
            case "text" -> text(event.path("text").asText(""));
            case "result" -> {
                if (event.path("exit_code").asInt(-1) != 0 || event.hasNonNull("error")) {
                    privateFailure(event.path("error").asText(""));
                    return;
                }
                session(event.path("session_id").asText(""));
                if (!textSaid()) {
                    text(event.path("text").asText(""));
                }
                if (textSaid()) {
                    completed();
                }
            }
        }
    }
}
