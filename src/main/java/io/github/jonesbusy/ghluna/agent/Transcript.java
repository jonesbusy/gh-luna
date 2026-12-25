package io.github.jonesbusy.ghluna.agent;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.jonesbusy.ghluna.agent.AgentEvent.Reason;
import io.github.jonesbusy.ghluna.process.LiveCommand;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Reads the JSON lines of one run into {@link AgentEvent}s. An unknown line is ignored: agents add new ones often.
 * Whether the run succeeded comes from the events, not the exit code alone: pi exits with 0 after a refused key.
 */
abstract class Transcript {

    private static final ObjectMapper JSON = new ObjectMapper();

    /** The longest failure message or tool detail, in characters. */
    static final int MAX_MESSAGE = 300;

    private static final Pattern UNKNOWN_OPTION =
            Pattern.compile("unknown option|unexpected argument|unrecognized (flag|option|argument|feature)");

    private static final Pattern SIGNED_OUT = Pattern.compile("not logged in|not signed in|no models available"
            + "|authentication|unauthorized|invalid (x-)?api[- ]key|\\b401\\b|/login");

    private Consumer<AgentEvent> events = _ -> {};
    private boolean sessionSaid;
    private boolean textSaid;
    private boolean newBlock;
    private boolean complete;
    private Optional<Problem> problem = Optional.empty();

    private record Problem(boolean signedOut, String message) {}

    /** Reads one line of output, giving what it says to {@code events}. */
    final void read(String line, Consumer<AgentEvent> events) {
        if (line.isBlank()) {
            return;
        }
        JsonNode event;
        try {
            event = JSON.readTree(line);
        } catch (JsonProcessingException notJson) {
            return;
        }
        if (event != null && event.isObject()) {
            this.events = events;
            read(event);
        }
    }

    abstract void read(JsonNode event);

    final void session(String id) {
        if (!sessionSaid && !id.isBlank()) {
            sessionSaid = true;
            events.accept(new AgentEvent.SessionStarted(id));
        }
    }

    /** The next text starts a paragraph of its own: agents write one part, use a tool, then write another. */
    final void newBlock() {
        newBlock = textSaid;
    }

    final void text(String text) {
        if (text.isEmpty()) {
            return;
        }
        events.accept(new AgentEvent.TextAdded(newBlock ? "\n\n" + text : text));
        newBlock = false;
        textSaid = true;
    }

    final boolean textSaid() {
        return textSaid;
    }

    final void tool(String name, JsonNode input) {
        events.accept(toolUsed(name, input));
    }

    /** A tool and the file or pattern it asks for, the same whether a run says it or a record holds it. */
    static AgentEvent.ToolUsed toolUsed(String name, JsonNode input) {
        String detail = "";
        for (String key : List.of("pattern", "query", "file_path", "filePath", "path")) {
            if (input.path(key).isTextual()) {
                detail = oneLine(input.path(key).asText());
                break;
            }
        }
        return new AgentEvent.ToolUsed(oneLine(name), detail);
    }

    /** The answer is whole, unless a later event says otherwise. */
    final void completed() {
        complete = true;
        problem = Optional.empty();
    }

    /** Classify an error that may contain command output or credentials without showing it verbatim. */
    final void privateFailure(String message) {
        failed(SIGNED_OUT.matcher(message.toLowerCase(Locale.ROOT)).find(), "The agent could not complete this turn");
    }

    final void failed(boolean signedOut, String message) {
        complete = false;
        problem = Optional.of(new Problem(signedOut, message));
    }

    /** The last event of the run. Its message never repeats the error output, which may hold anything. */
    final AgentEvent end(AgentKind kind, LiveCommand.Ending ending) {
        switch (ending.end()) {
            case STOPPED -> {
                return new AgentEvent.Failed(Reason.STOPPED, kind.title() + " was stopped");
            }
            case TIMED_OUT -> {
                return new AgentEvent.Failed(Reason.TIMED_OUT, kind.title() + " did not finish in time");
            }
            case BROKEN -> {
                return new AgentEvent.Failed(Reason.OTHER, "The answer of " + kind.title() + " could not be read");
            }
            case FINISHED -> {}
        }
        if (complete) {
            return new AgentEvent.Done();
        }
        String errors = ending.errors().toLowerCase(Locale.ROOT);
        String said = problem.map(Problem::message).orElse("");
        if (problem.map(Problem::signedOut).orElse(false)
                || SIGNED_OUT.matcher(said.toLowerCase(Locale.ROOT)).find()
                || (problem.isEmpty() && SIGNED_OUT.matcher(errors).find())) {
            return new AgentEvent.Failed(
                    Reason.NOT_SIGNED_IN,
                    kind.title() + " is not signed in, or its account was refused: run " + kind.signIn());
        }
        if (problem.isEmpty() && UNKNOWN_OPTION.matcher(errors).find()) {
            return new AgentEvent.Failed(
                    Reason.TOO_OLD, kind.title() + " refused an option gh-luna needs: update " + kind.title());
        }
        // What setsid, perl and the shell end with when the program itself cannot run
        if (said.isBlank() && (ending.exitCode() == 126 || ending.exitCode() == 127)) {
            return new AgentEvent.Failed(Reason.OTHER, kind.title() + " could not be started");
        }
        String why = !said.isBlank()
                ? ": " + oneLine(said)
                : ending.exitCode() == 0 ? " ended without an answer" : " failed with exit code " + ending.exitCode();
        return new AgentEvent.Failed(Reason.OTHER, kind.title() + why);
    }

    /** {@code text} on one line, cut when it is long. */
    static String oneLine(String text) {
        String line = text.strip().replaceAll("\\s+", " ");
        return line.length() <= MAX_MESSAGE ? line : line.substring(0, MAX_MESSAGE - 1) + "…";
    }
}
