package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Claude Code's record: {@code <session>.jsonl} in its projects folder, one entry per line. A question is a user entry
 * with text; a user entry that carries a tool's result, a command typed in the tab or a note of Claude Code's own is
 * not one. A message taken while it works is an attachment instead, and no user entry follows for it.
 */
final class ClaudeRecord extends AgentRecord {

    private static final String INTERRUPTED = "[Request interrupted by user";

    /** What Claude Code writes as a user entry for a command typed in its tab, or a note of its own. */
    private static final Pattern NOT_ASKED =
            Pattern.compile("^<(command-|local-command-|bash-|user-memory|system-reminder|task-notification)");

    private static final Pattern PASTE = Pattern.compile("<pasted_content id=\"([0-9a-f]{4})\">");

    private static final Set<String> FINISHED = Set.of("end_turn", "stop_sequence", "max_tokens", "refusal");

    @Override
    void read(JsonNode entry) {
        // What an agent of the agent says is not the answer
        if (entry.path("isSidechain").asBoolean(false)) {
            return;
        }
        JsonNode message = entry.path("message");
        switch (entry.path("type").asText()) {
            case "user" -> user(entry, message.path("content"));
            case "assistant" -> assistant(entry, message);
            case "attachment" -> queued(entry.path("attachment"));
            default -> {}
        }
    }

    private void user(JsonNode entry, JsonNode content) {
        if (entry.path("isMeta").asBoolean(false)
                || entry.path("isCompactSummary").asBoolean(false)) {
            return;
        }
        for (JsonNode part : content) {
            if (part.path("type").asText().equals("tool_result")) {
                return;
            }
        }
        asked(content);
    }

    /** Its other modes, such as {@code task-notification}, and what another agent sent ({@code isMeta}) are no question. */
    private void queued(JsonNode attachment) {
        if (attachment.path("type").asText().equals("queued_command")
                && attachment.path("commandMode").asText().equals("prompt")
                && !attachment.path("isMeta").asBoolean(false)) {
            asked(attachment.path("prompt"));
        }
    }

    private void asked(JsonNode content) {
        String text = unwrapPaste(plain(content).strip());
        if (text.startsWith(INTERRUPTED)) {
            ended(Ending.STOPPED, "");
        } else if (!NOT_ASKED.matcher(text).find()) {
            question(text);
        }
    }

    /** Claude wraps a pasted prompt and repeats its id on the closing tag. */
    private static String unwrapPaste(String text) {
        var start = PASTE.matcher(text);
        if (start.lookingAt()) {
            String end = "</pasted_content id=\"" + start.group(1) + "\">";
            if (text.endsWith(end) && text.indexOf(end) == text.length() - end.length()) {
                return text.substring(start.end(), text.length() - end.length()).strip();
            }
        }
        return text;
    }

    private void assistant(JsonNode entry, JsonNode message) {
        if (entry.path("isApiErrorMessage").asBoolean(false)) {
            ended(Ending.FAILED, plain(message.path("content")));
            return;
        }
        for (JsonNode part : message.path("content")) {
            switch (part.path("type").asText()) {
                case "text" -> text(part.path("text").asText(""));
                case "tool_use" -> tool(part.path("name").asText(), part.path("input"));
                default -> {}
            }
        }
        String stop = message.path("stop_reason").asText("");
        ended(FINISHED.contains(stop) ? Ending.DONE : Ending.ANSWERING, "");
    }
}
