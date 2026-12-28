package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import java.time.DateTimeException;
import java.time.Instant;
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

    /** Whether the record's start is missing, and the turn read last as an earlier read showed it. */
    private boolean cut;

    private Optional<Conversation.Turn> known = Optional.empty();

    /** When the entry being read was written; empty when it does not say. */
    private Optional<Instant> at = Optional.empty();

    /** Whether the open turn is one whose question is in the missing part. */
    private boolean resumed;

    private String question = "";
    private final List<String> blocks = new ArrayList<>();
    private Ending ending = Ending.ANSWERING;
    private Optional<AgentEvent.ToolUsed> tool = Optional.empty();
    private String message = "";
    private Optional<Instant> asked = Optional.empty();
    private Optional<Instant> finished = Optional.empty();
    private Optional<String> refusal = Optional.empty();

    /**
     * Reads lines that hold one JSON object each. When the record is {@code cut} and holds no question any more, the
     * turn it goes on with is {@code known}, the one read last: how it ends must not be missed.
     */
    final Conversation lines(List<String> lines, boolean cut, Optional<Conversation.Turn> known) {
        this.cut = cut;
        this.known = known;
        for (String line : lines) {
            JsonNode entry = parse(line);
            if (entry.isObject()) {
                at(instant(entry.path("timestamp").asText("")));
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

    /** Says when what is read next was written. */
    final void at(Optional<Instant> time) {
        at = time;
    }

    private static Optional<Instant> instant(String text) {
        try {
            return text.isEmpty() ? Optional.empty() : Optional.of(Instant.parse(text));
        } catch (DateTimeException notATime) {
            return Optional.empty();
        }
    }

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

    /** A new question: the turn before ends here, whatever it said. Blank, it is none. */
    final void question(String text) {
        if (text.isBlank()) {
            return;
        }
        if (resumed) {
            // Cut short, and older than a question the record holds: left out like the turns before it
            open = false;
        }
        close();
        open = true;
        question = text.strip();
        asked = at;
    }

    /** Whether a turn is open for what the agent did, once the one the cut went through is taken up. */
    private boolean inTurn() {
        if (!open && cut && turns.isEmpty()) {
            open = true;
            resumed = true;
            question = known.map(Conversation.Turn::question).orElse("");
            asked = known.flatMap(Conversation.Turn::asked);
        }
        return open;
    }

    /** A block of the answer: blocks are paragraphs apart. */
    final void text(String text) {
        if (text.isBlank() || !inTurn()) {
            return;
        }
        blocks.add(text.strip());
        ending = Ending.ANSWERING;
        finished = Optional.empty();
        tool = Optional.empty();
    }

    final void tool(String name, JsonNode input) {
        if (!inTurn()) {
            return;
        }
        tool = Optional.of(Transcript.toolUsed(name, input));
        ending = Ending.ANSWERING;
        finished = Optional.empty();
    }

    /** The turn so far ends as {@code value}; a later text or tool takes it up again. */
    final void ended(Ending value, String why) {
        if (!inTurn()) {
            return;
        }
        ending = value;
        finished = value == Ending.ANSWERING ? Optional.empty() : at;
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
            turns.add(new Conversation.Turn(
                    question, String.join("\n\n", blocks), ending, tool, message, asked, finished));
        }
        open = false;
        resumed = false;
        question = "";
        blocks.clear();
        ending = Ending.ANSWERING;
        tool = Optional.empty();
        message = "";
        asked = Optional.empty();
        finished = Optional.empty();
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
