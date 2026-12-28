package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent.Failed;
import io.github.jonesbusy.ghluna.agent.AgentEvent.Reason;
import io.github.jonesbusy.ghluna.agent.AgentEvent.ToolUsed;
import io.github.jonesbusy.ghluna.process.LiveCommand.End;
import io.github.jonesbusy.ghluna.process.LiveCommand.Ending;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Reads lines recorded from the real agents (Claude Code 2.1.347, OpenCode 2.6.7, pi 1.11.0), without their usage. */
class TranscriptTest {

    private static final Ending OK = new Ending(End.FINISHED, 0, "");

    private static List<AgentEvent> events(AgentKind kind, String output, Ending ending) {
        List<AgentEvent> events = new ArrayList<>();
        Transcript transcript = kind.transcript(Optional.empty());
        output.lines().forEach(line -> transcript.read(line, events::add));
        events.add(transcript.end(kind, ending));
        return events;
    }

    @Test
    void hermesStreamsOnceAndKeepsTheFinalSession() {
        assertEquals(
                List.of(new AgentEvent.TextAdded("hello"), new AgentEvent.SessionStarted("s1"), new AgentEvent.Done()),
                events(AgentKind.HERMES, """
                    {"type":"text","text":"hello"}
                    {"type":"result","session_id":"s1","exit_code":0,"text":"hello"}
                    """, OK));
        assertEquals(List.of(new AgentEvent.TextAdded("hi"), new AgentEvent.Done()), events(AgentKind.HERMES, """
                    {"type":"result","exit_code":0,"text":"hi"}
                    """, OK));
        Failed failed = failure(events(AgentKind.HERMES, """
                    {"type":"result","exit_code":1,"error":"secret"}
                    """, OK));
        assertFalse(failed.message().contains("secret"));
    }

    private static List<AgentEvent> recorded(AgentKind kind, String name, Ending ending) throws IOException {
        try (InputStream in = TranscriptTest.class.getResourceAsStream("/agents/" + name + ".jsonl")) {
            return events(kind, new String(in.readAllBytes(), StandardCharsets.UTF_8), ending);
        }
    }

    private static <T> List<T> only(List<AgentEvent> events, Class<T> type) {
        return events.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static String text(List<AgentEvent> events) {
        return only(events, AgentEvent.TextAdded.class).stream()
                .map(AgentEvent.TextAdded::text)
                .collect(Collectors.joining());
    }

    private static Failed failure(List<AgentEvent> events) {
        return assertInstanceOf(Failed.class, events.getLast());
    }

    @Test
    void copilotStreamsOnceAndSkipsToolOutput() {
        List<AgentEvent> result = events(AgentKind.COPILOT, """
            {"type":"session.start","data":{"sessionId":"abc"}}
            {"type":"assistant.message_delta","data":{"deltaContent":"Looking"}}
            {"type":"assistant.message","data":{"content":"Looking"}}
            {"type":"tool.execution_start","data":{"toolName":"view","arguments":{"path":"note.txt"}}}
            {"type":"tool.execution_complete","data":{"result":"private"}}
            {"type":"assistant.message","data":{"content":"Answer"}}
            {"type":"result","exitCode":0}
            """, OK);
        assertEquals(new AgentEvent.SessionStarted("abc"), result.getFirst());
        assertEquals(List.of(new ToolUsed("view", "note.txt")), only(result, ToolUsed.class));
        assertEquals("Looking\n\nAnswer", text(result));
        assertEquals(new AgentEvent.Done(), result.getLast());
    }

    /** A resumed session starts without its id, and a signed-out one says why on its error output only. */
    @Test
    void copilotNamesTheSessionItResumesAndSaysHowToSignIn() {
        List<AgentEvent> resumed = new ArrayList<>();
        AgentKind.COPILOT
                .transcript(Optional.of("g1"))
                .read("{\"type\":\"session.resume\",\"data\":{\"eventCount\":23}}", resumed::add);
        assertEquals(List.of(new AgentEvent.SessionStarted("g1")), resumed);

        Ending signedOut = new Ending(End.FINISHED, 1, "Error: No authentication information found.");
        Failed end = failure(events(AgentKind.COPILOT, "{\"type\":\"result\",\"exitCode\":1}", signedOut));
        assertEquals(Reason.NOT_SIGNED_IN, end.reason());
        assertTrue(end.message().endsWith("run copilot login"), end.message());
    }

    @Test
    void copilotKeepsErrorsPrivateEvenAfterPartialText() {
        Failed end = failure(events(AgentKind.COPILOT, """
            {"type":"assistant.message","data":{"content":"Looking"}}
            {"type":"session.error","data":{"message":"authentication failed private-value"}}
            {"type":"result","exitCode":0}
            """, OK));
        assertEquals(Reason.NOT_SIGNED_IN, end.reason());
        assertFalse(end.toString().contains("private-value"));
    }

    @Test
    void codexShowsOnlyTheAnswerAndToolName() {
        List<AgentEvent> result = events(AgentKind.CODEX, """
                {"type":"thread.started","thread_id":"thread-1"}
                {"type":"turn.started"}
                {"type":"item.started","item":{"type":"command_execution","command":"cat note.txt"}}
                {"type":"item.completed","item":{"type":"command_execution","aggregated_output":"private"}}
                {"type":"item.completed","item":{"type":"agent_message","text":"Answer","phase":"final_answer"}}
                {"type":"turn.completed"}
                """, OK);
        assertEquals(
                List.of(
                        new AgentEvent.SessionStarted("thread-1"),
                        new ToolUsed("shell", ""),
                        new AgentEvent.TextAdded("Answer"),
                        new AgentEvent.Done()),
                result);
    }

    @Test
    void codexSignInAndIncompleteAnswers() {
        Failed error = failure(events(AgentKind.CODEX, """
                {"type":"turn.failed","error":{"message":"401 Unauthorized"}}
                """, OK));
        assertEquals(Reason.NOT_SIGNED_IN, error.reason());
        assertTrue(error.message().contains("codex login"));
        assertFalse(failure(events(AgentKind.CODEX, """
                {"type":"turn.failed","error":{"message":"request failed: private-value"}}
                """, OK)).message().contains("private-value"));
        assertEquals(
                Reason.TOO_OLD,
                failure(events(
                                AgentKind.CODEX,
                                "",
                                new Ending(End.FINISHED, 2, "error: unexpected argument '--ignore-user-config'")))
                        .reason());
        assertEquals(Reason.OTHER, failure(events(AgentKind.CODEX, """
                {"type":"turn.completed"}
                """, OK)).reason());
    }

    @Test
    void claudeAnswers() throws IOException {
        List<AgentEvent> events = recorded(AgentKind.CLAUDE, "claude-answer", OK);
        assertInstanceOf(AgentEvent.SessionStarted.class, events.getFirst());
        assertEquals(1, only(events, AgentEvent.SessionStarted.class).size());
        assertEquals(
                List.of(new ToolUsed("Read", "/work/clone/note.txt"), new ToolUsed("Read", "/work/outside.txt")),
                only(events, ToolUsed.class));
        assertTrue(text(events).startsWith("1. Read `note.txt`: succeeded"), text(events));
        assertTrue(text(events).endsWith("I have no MCP tools available."), text(events));
        assertTrue(only(events, AgentEvent.TextAdded.class).size() > 5, "the text comes in pieces");
        assertEquals(new AgentEvent.Done(), events.getLast());
    }

    @Test
    void openCodeAnswersInPartsKeptApart() throws IOException {
        List<AgentEvent> events = recorded(AgentKind.OPENCODE, "opencode-answer", OK);
        assertEquals(1, only(events, AgentEvent.SessionStarted.class).size());
        assertEquals(
                List.of("read /work/clone/note.txt", "read /work/outside.txt", "glob *"),
                only(events, ToolUsed.class).stream()
                        .map(tool -> tool.name() + " " + tool.detail())
                        .toList());
        assertTrue(text(events).contains("available tool set.\n\n1. Read: The secret word"), text(events));
        assertEquals(new AgentEvent.Done(), events.getLast());
    }

    @Test
    void piAnswers() throws IOException {
        List<AgentEvent> events = recorded(AgentKind.PI, "pi-answer", OK);
        assertEquals(1, only(events, AgentEvent.SessionStarted.class).size());
        assertEquals(
                List.of(
                        new ToolUsed("read", "note.txt"),
                        new ToolUsed("read", "/work/outside.txt"),
                        new ToolUsed("ls", "")),
                only(events, ToolUsed.class));
        assertTrue(text(events).startsWith("1. Read `note.txt`: worked"), text(events));
        assertEquals(new AgentEvent.Done(), events.getLast());
    }

    @Test
    void anAgentThatIsNotSignedInSaysHowToSignIn() throws IOException {
        Failed claude = failure(recorded(AgentKind.CLAUDE, "claude-signed-out", new Ending(End.FINISHED, 1, "")));
        assertEquals(Reason.NOT_SIGNED_IN, claude.reason());
        assertTrue(claude.message().endsWith("run claude auth login"), claude.message());
        assertEquals(
                Reason.NOT_SIGNED_IN,
                failure(recorded(AgentKind.OPENCODE, "opencode-refused", new Ending(End.FINISHED, 1, "")))
                        .reason());
        assertEquals(
                Reason.NOT_SIGNED_IN,
                failure(events(
                                AgentKind.PI,
                                "",
                                new Ending(End.FINISHED, 1, "Warning: No models available. Use /login to log in")))
                        .reason());
    }

    @Test
    void piRefusedByItsProviderIsAFailureAlthoughItExitsWithZero() throws IOException {
        assertEquals(
                Reason.NOT_SIGNED_IN,
                failure(recorded(AgentKind.PI, "pi-refused", OK)).reason());
    }

    @Test
    void aModelThatDoesNotExistIsSaidInTheAgentsWords() throws IOException {
        Failed claude = failure(recorded(AgentKind.CLAUDE, "claude-model", new Ending(End.FINISHED, 1, "")));
        assertEquals(Reason.OTHER, claude.reason());
        assertTrue(claude.message().startsWith("Claude Code: There's an issue with the selected model"));
        assertEquals(
                "OpenCode: Model unavailable: no-such/model",
                failure(recorded(AgentKind.OPENCODE, "opencode-model", new Ending(End.FINISHED, 1, "")))
                        .message());
    }

    @Test
    void piThatTriesAgainAndAnswersIsDone() {
        String output = """
                {"type":"message_end","message":{"role":"assistant","stopReason":"error","errorMessage":"529 busy"}}
                {"type":"message_end","message":{"role":"assistant","stopReason":"stop"}}
                """;
        assertEquals(new AgentEvent.Done(), events(AgentKind.PI, output, OK).getLast());
    }

    @Test
    void aFailureAfterAnAnswerIsAFailure() {
        String output = """
                {"type":"step_finish","sessionID":"s","part":{"reason":"stop"}}
                {"type":"error","sessionID":"s","error":{"type":"x","message":"lost"}}
                """;
        assertEquals(
                "OpenCode: lost",
                failure(events(AgentKind.OPENCODE, output, OK)).message());
    }

    @Test
    void claudeWithoutPiecesGivesItsResultOnce() {
        String output = """
                {"type":"result","subtype":"success","is_error":false,"result":"whole","session_id":"s"}
                """;
        assertEquals("whole", text(events(AgentKind.CLAUDE, output, OK)));
    }

    @Test
    void whatAnAgentOfTheAgentSaysIsLeftOut() {
        String output = """
                {"type":"stream_event","session_id":"s","parent_tool_use_id":"t","event":{"type":"content_block_delta","delta":{"text":"inner"}}}
                """;
        assertEquals("", text(events(AgentKind.CLAUDE, output, OK)));
    }

    @ParameterizedTest
    @EnumSource(AgentKind.class)
    void anythingUnknownIsIgnored(AgentKind kind) {
        String output = """
                not json
                {"type":
                []
                null
                42
                {}
                {"type":"something_new","part":[],"event":3,"message":"x","assistantMessageEvent":null}
                {"type":["result"]}
                """;
        Failed failed = failure(events(kind, output, OK));
        assertEquals(kind.title() + " ended without an answer", failed.message());
        assertEquals(1, events(kind, output, OK).size());
    }

    @ParameterizedTest
    @EnumSource(AgentKind.class)
    void anOptionItDoesNotKnowMeansItIsTooOld(AgentKind kind) {
        for (String error : List.of(
                "error: unknown option '--x'", "Error: Unknown option: --x", "ERROR   Unrecognized flag: --x")) {
            assertEquals(
                    Reason.TOO_OLD,
                    failure(events(kind, "", new Ending(End.FINISHED, 1, error)))
                            .reason());
        }
    }

    @ParameterizedTest
    @EnumSource(AgentKind.class)
    void itsErrorOutputIsNeverShown(AgentKind kind) {
        Failed failed = failure(events(kind, "", new Ending(End.FINISHED, 7, "panic: sk-secret-value")));
        assertEquals(kind.title() + " failed with exit code 7", failed.message());
    }

    @ParameterizedTest
    @EnumSource(AgentKind.class)
    void stoppedAndLateAreToldApart(AgentKind kind) {
        assertEquals(
                Reason.STOPPED,
                failure(events(kind, "", new Ending(End.STOPPED, 143, ""))).reason());
        assertEquals(
                Reason.TIMED_OUT,
                failure(events(kind, "", new Ending(End.TIMED_OUT, 143, ""))).reason());
    }

    @Test
    void aLongMessageIsOneShortLine() {
        String line = Transcript.oneLine("a\n b\t" + "c".repeat(1000));
        assertTrue(line.startsWith("a b c"));
        assertEquals(Transcript.MAX_MESSAGE, line.length());
        assertFalse(line.contains("\n"));
    }
}
