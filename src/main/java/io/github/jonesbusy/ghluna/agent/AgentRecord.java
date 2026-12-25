package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reads an agent's own record of a conversation into a {@link Conversation}: what was asked, in gh-luna or in the agent's
 * tab, and what came back. An entry it does not know is skipped, and so is a line that is not whole JSON, such as the
 * last one while the agent writes it. A new instance reads each time: the record is read whole again.
 */
abstract class AgentRecord {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final List<Conversation.Turn> turns = new ArrayList<>();
    private boolean open;
    private String question = "";
    private final List<String> blocks = new ArrayList<>();
    private Ending ending = Ending.ANSWERING;
    private Optional<AgentEvent.ToolUsed> tool = Optional.empty();
    private String message = "";
    private Optional<String> refusal = Optional.empty();

    /** Reads lines that hold one JSON object each. */
    final Conversation lines(List<String> lines, boolean cut) {
        for (String line : lines) {
            JsonNode entry = parse(line);
            if (entry.isObject()) {
                read(entry);
            }
        }
        return conversation(cut);
    }

    /** Reads a record that is one JSON document. */
    final Conversation document(String text) {
        JsonNode whole = parse(text);
        if (whole.isObject()) {
            read(whole);
        }
        return conversation(false);
    }

    abstract void read(JsonNode entry);

    private static JsonNode parse(String text) {
        if (text.isBlank()) {
            return JSON.missingNode();
        }
        try {
            JsonNode node = JSON.readTree(text);
            return node == null ? JSON.missingNode() : node;
        } catch (JsonProcessingException partlyWritten) {
            return JSON.missingNode();
        }
    }

    /** A new question: the turn before ends here, whatever it said. */
    final void question(String text) {
        close();
        open = true;
        question = text.strip();
    }

    /** Whether a question was read: what an agent says before one belongs to a part of the record not read. */
    final boolean asked() {
        return open;
    }

    /** A block of the answer: blocks are paragraphs apart. */
    final void text(String text) {
        if (!open || text.isBlank()) {
            return;
        }
        blocks.add(text.strip());
        ending = Ending.ANSWERING;
        tool = Optional.empty();
    }

    final void tool(String name, JsonNode input) {
        if (!open) {
            return;
        }
        tool = Optional.of(Transcript.toolUsed(name, input));
        ending = Ending.ANSWERING;
    }

    /** The turn so far ends as {@code value}; a later text or tool takes it up again. */
    final void ended(Ending value, String why) {
        if (!open) {
            return;
        }
        ending = value;
        message = value == Ending.FAILED ? Transcript.oneLine(why) : "";
        if (value != Ending.ANSWERING) {
            tool = Optional.empty();
        }
    }

    final Ending ending() {
        return ending;
    }

    /** gh-luna sends nothing more: this conversation is not the read-only one it started. */
    final void refuse(String why) {
        if (refusal.isEmpty()) {
            refusal = Optional.of(why);
        }
    }

    private void close() {
        if (open) {
            turns.add(new Conversation.Turn(question, String.join("\n\n", blocks), ending, tool, message));
        }
        open = false;
        question = "";
        blocks.clear();
        ending = Ending.ANSWERING;
        tool = Optional.empty();
        message = "";
    }

    private Conversation conversation(boolean cut) {
        close();
        return new Conversation(turns, cut, refusal);
    }

    /** The text of a message's content: a string, or the {@code text} of its parts of type {@code text}. */
    static String plain(JsonNode content) {
        if (content.isTextual()) {
            return content.asText();
        }
        List<String> texts = new ArrayList<>();
        for (JsonNode part : content) {
            if (part.path("type").asText().equals("text")) {
                texts.add(part.path("text").asText(""));
            }
        }
        return String.join("\n", texts);
    }
}
