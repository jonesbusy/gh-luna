package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import java.util.ArrayList;
import java.util.List;

/**
 * Codex's record: {@code rollout-<time>-<thread>.jsonl} in the folder of its day, one entry per line. The questions and
 * the answers are read from its events, not from the model's messages beside them, which hold what Codex adds in the
 * user's name. For read-only questions each turn says what it may do: one that may write or ask for more stops gh-luna
 * from sending more.
 */
final class CodexRecord extends AgentRecord {

    private final boolean write;

    /** Whether a turn runs: a command that was stopped with its turn says that it ended afterwards. */
    private boolean running = true;

    /** @param write whether the conversation is a write task's, whose permissions are not read-only on purpose */
    CodexRecord(boolean write) {
        this.write = write;
    }

    @Override
    void read(JsonNode entry) {
        JsonNode payload = entry.path("payload");
        switch (entry.path("type").asText()) {
            case "turn_context" -> {
                if (!write) {
                    permissions(payload);
                }
            }
            case "event_msg" -> event(payload);
            // The command itself is in a script: what it read is known once it ended
            case "response_item" -> {
                if (running && payload.path("type").asText().equals("custom_tool_call")) {
                    tool("shell", payload);
                }
            }
            default -> {}
        }
    }

    private void permissions(JsonNode turn) {
        // No profile is a turn of a hidden run, whose sandbox alone says it is read-only
        String profile = turn.path("active_permission_profile").path("id").asText(CodexTab.PROFILE);
        if (!turn.path("sandbox_policy").path("type").asText().equals("read-only")
                || !profile.equals(CodexTab.PROFILE)
                || !turn.path("approval_policy").asText().equals("never")) {
            refuse("Codex answered with permissions that are not read-only: gh-luna sends nothing more to this"
                    + " conversation");
        }
    }

    private void event(JsonNode event) {
        switch (event.path("type").asText()) {
            case "task_started" -> running = true;
            case "item_completed" -> item(event.path("item"));
            case "task_complete" -> {
                running = false;
                complete(event);
            }
            case "turn_aborted" -> {
                running = false;
                ended(Ending.STOPPED, "");
            }
            default -> {}
        }
    }

    private void item(JsonNode item) {
        switch (item.path("type").asText()) {
            case "UserMessage" -> question(plain(item.path("content")));
            case "AgentMessage" -> {
                List<String> texts = new ArrayList<>();
                item.path("content").forEach(part -> texts.add(part.path("text").asText("")));
                text(String.join("\n", texts));
            }
            case "CommandExecution" -> {
                if (running) {
                    tool("shell", item.path("parsed_cmd").path(0));
                }
            }
            default -> {}
        }
    }

    /** Its reason may hold anything the provider said: only what to do about it shows, as for a hidden run. */
    private void complete(JsonNode event) {
        if (event.path("error").isObject()) {
            ended(Ending.FAILED, "Codex could not complete this turn. Press t to see why in its tab");
        } else {
            ended(Ending.DONE, "");
        }
    }
}
