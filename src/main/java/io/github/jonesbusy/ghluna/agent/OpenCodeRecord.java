package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import java.time.Instant;
import java.util.Optional;

/**
 * OpenCode's record, as {@code opencode session export} prints it: one JSON document whose {@code messages} are of type
 * {@code user}, {@code assistant} and {@code idle}, the last one ending a turn. Each answer names the agent that gave it:
 * one that is not gh-luna's read-only agent stops gh-luna from sending more.
 */
final class OpenCodeRecord extends AgentRecord {

    static final String AGENT = "gh-luna";

    @Override
    void read(JsonNode document) {
        for (JsonNode message : document.path("messages")) {
            JsonNode time = message.path("time");
            at(millis(time.path("completed")).or(() -> millis(time.path("created"))));
            switch (message.path("type").asText()) {
                case "user" -> question(message.path("text").asText(""));
                case "assistant" -> assistant(message);
                case "idle" -> idle(message.path("outcome").asText(""));
                default -> {}
            }
        }
    }

    private static Optional<Instant> millis(JsonNode time) {
        return time.canConvertToLong() ? Optional.of(Instant.ofEpochMilli(time.asLong())) : Optional.empty();
    }

    private void assistant(JsonNode message) {
        String agent = message.path("agent").asText("");
        if (!agent.isEmpty() && !agent.equals(AGENT)) {
            refuse("OpenCode answered as its agent " + Transcript.oneLine(agent)
                    + ", which is not read-only: gh-luna sends nothing more to this conversation");
        }
        for (JsonNode part : message.path("content")) {
            switch (part.path("type").asText()) {
                case "text" -> text(part.path("text").asText(""));
                case "tool" ->
                    tool(part.path("name").asText(), part.path("state").path("input"));
                default -> {}
            }
        }
        switch (message.path("finish").asText("")) {
            case "stop", "length" -> ended(Ending.DONE, "");
            case "error" -> {
                JsonNode error = message.path("error");
                if (error.path("type").asText().equals("aborted")) {
                    ended(Ending.STOPPED, "");
                } else {
                    ended(Ending.FAILED, "OpenCode: " + error.path("message").asText("it failed"));
                }
            }
            default -> ended(Ending.ANSWERING, "");
        }
    }

    private void idle(String outcome) {
        switch (outcome) {
            case "succeeded" -> {
                if (ending() == Ending.ANSWERING) {
                    ended(Ending.DONE, "");
                }
            }
            case "interrupted", "aborted" -> ended(Ending.STOPPED, "");
            case "" -> {}
            default -> {
                if (ending() != Ending.FAILED) {
                    ended(Ending.FAILED, "OpenCode ended its answer as " + outcome);
                }
            }
        }
    }
}
