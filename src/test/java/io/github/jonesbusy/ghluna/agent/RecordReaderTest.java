package io.github.jonesbusy.ghluna.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import io.github.jonesbusy.ghluna.agent.Conversation.Turn;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The agents' own records, recorded from real conversations without paths nor accounts, read as gh-luna reads them. */
class RecordReaderTest {

    private static final Path CLONE = Path.of("/work/gh-luna");

    @TempDir
    Path home;

    private final Map<String, String> environment = new HashMap<>();

    private static String resource(String name) throws IOException {
        try (InputStream in = RecordReaderTest.class.getResourceAsStream("/agents/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private RecordReader reader(AgentKind kind, String session) {
        environment.put("HOME", home.toString());
        return new RecordReader(kind, CLONE, session, environment::get, Optional::empty);
    }

    private static Turn turn(String question, String answer, Ending ending) {
        return new Turn(question, answer, ending, Optional.empty(), "");
    }

    @Test
    void claudeCodesRecordGivesTheQuestionsAskedHereAndInTheTab() throws IOException {
        Path file = home.resolve(".claude/projects/-work-gh-luna/c1.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, resource("claude-record.jsonl"));

        Conversation read = reader(AgentKind.CLAUDE, "c1").changed().orElseThrow();

        assertEquals(7, read.turns().size(), read.toString());
        // gh-luna's first message whole: the model takes what it says before the question off
        assertTrue(read.turns().get(0).question().endsWith("Question:\nWhat does it build?"));
        assertEquals(
                "I'll read the build file.\n\nIt builds a **native** terminal UI.",
                read.turns().get(0).answer());
        assertEquals(Ending.DONE, read.turns().get(0).ending());
        // A command typed in the tab, its output and Claude Code's own notes are no question
        assertEquals(
                turn("Typed in the tab: and the tests?", "The tests use JUnit", Ending.STOPPED),
                read.turns().get(1));
        // Sent while it worked, as text, as parts and as a paste; a task's end and another agent's message are not
        // asked
        Optional<AgentEvent.ToolUsed> reading = Optional.of(new AgentEvent.ToolUsed("Read", "README.md"));
        assertEquals(
                List.of(
                        new Turn("Review it", "Reading.", Ending.ANSWERING, reading, ""),
                        new Turn("Include the tests", "", Ending.ANSWERING, reading, ""),
                        turn("And the docs", "", Ending.ANSWERING),
                        turn("Question: !hello", "All reviewed.", Ending.DONE)),
                read.turns().subList(2, 6));
        assertEquals(
                new Turn(
                        "Write a file", "", Ending.ANSWERING, Optional.of(new AgentEvent.ToolUsed("Grep", "TODO")), ""),
                read.turns().get(6));
        // The last line, written in part, is skipped
        assertFalse(read.cut());
    }

    private static void assertTimes(Conversation read) {
        Turn first = read.turns().getFirst();
        assertEquals(Optional.of(Instant.parse("2026-12-28T15:41:47.434Z")), first.asked());
        assertEquals(Optional.of(Instant.parse("2026-12-28T15:42:00Z")), first.finished());
        Turn last = read.turns().getLast();
        assertEquals(Optional.of(Instant.parse("2026-12-28T15:43:00Z")), last.asked());
        assertEquals(Optional.empty(), last.finished());
    }

    @Test
    void theRecordsSayWhenEachQuestionWasAskedAndEnded() {
        String asked = "{\"timestamp\":\"2026-12-28T15:41:47.434Z\",";
        String ended = "{\"timestamp\":\"2026-12-28T15:42:00Z\",";
        String next = "{\"timestamp\":\"2026-12-28T15:43:00Z\",";

        String user = "\"type\":\"user\",\"message\":{\"content\":\"Go\"}}";
        assertTimes(new ClaudeRecord()
                .lines(
                        List.of(
                                asked + user,
                                ended
                                        + "\"type\":\"assistant\",\"message\":{\"content\":[],\"stop_reason\":\"end_turn\"}}",
                                next + user),
                        false,
                        Optional.empty()));

        String pi = "\"type\":\"message\",\"message\":{\"role\":\"user\",\"content\":\"Go\"}}";
        assertTimes(new PiRecord()
                .lines(
                        List.of(
                                asked + pi,
                                ended
                                        + "\"type\":\"message\",\"message\":{\"role\":\"assistant\",\"stopReason\":\"stop\"}}",
                                next + pi),
                        false,
                        Optional.empty()));

        String copilot = "\"type\":\"user.message\",\"data\":{\"content\":\"Go\"}}";
        assertTimes(new CopilotRecord()
                .lines(
                        List.of(asked + copilot, ended + "\"type\":\"abort\"}", next + copilot),
                        false,
                        Optional.empty()));

        String codex = "\"type\":\"event_msg\",\"payload\":{\"type\":\"item_completed\",\"item\":"
                + "{\"type\":\"UserMessage\",\"content\":\"Go\"}}}";
        assertTimes(new CodexRecord(true)
                .lines(
                        List.of(
                                asked + codex,
                                ended + "\"type\":\"event_msg\",\"payload\":{\"type\":\"task_complete\"}}",
                                next + codex),
                        false,
                        Optional.empty()));

        // OpenCode counts in milliseconds, and an answer ends when it is completed
        assertTimes(new OpenCodeRecord().document("""
                {"messages": [
                  {"type": "user", "text": "Go", "time": {"created": 1798472507434}},
                  {"type": "assistant", "finish": "stop", "time": {"created": 1798472510000, "completed": 1798472520000}},
                  {"type": "user", "text": "Go", "time": {"created": 1798472580000}}
                ]}"""));
    }

    @Test
    void aTimeThatCannotBeReadIsNone() {
        Conversation read = new PiRecord()
                .lines(
                        List.of("{\"timestamp\":\"soon\",\"type\":\"message\","
                                + "\"message\":{\"role\":\"user\",\"content\":\"Go\"}}"),
                        false,
                        Optional.empty());
        assertEquals(Optional.empty(), read.turns().getFirst().asked());
    }

    @Test
    void aCutRecordKeepsWhenItsQuestionWasAsked() {
        Instant asked = Instant.parse("2026-12-28T15:41:47Z");
        Turn known = new Turn("Go", "", Ending.ANSWERING, Optional.empty(), "", Optional.of(asked), Optional.empty());
        Conversation read = new PiRecord()
                .lines(
                        List.of("{\"type\":\"message\",\"message\":{\"role\":\"assistant\",\"stopReason\":\"stop\"}}"),
                        true,
                        Optional.of(known));
        assertEquals(Optional.of(asked), read.turns().getFirst().asked());
    }

    @Test
    void piRecordGivesItsTurnsAndHowEachEnded() throws IOException {
        Path file = home.resolve(".pi/agent/sessions/--work-gh-luna--/2026-12-25T16-28-18-518Z_p1.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, resource("pi-record.jsonl"));

        Conversation read = reader(AgentKind.PI, "p1").changed().orElseThrow();

        assertEquals(
                List.of(
                        turn("What does it build?", "A native terminal UI.", Ending.DONE),
                        turn("Write an essay.", "# The Moon", Ending.STOPPED),
                        new Turn("And now?", "", Ending.FAILED, Optional.empty(), "pi: 429 rate limited")),
                read.turns());
    }

    @Test
    void copilotsRecordEndsAnAnswerAfterItsToolsAndSkipsItsOwnNotes() throws IOException {
        Path elsewhere = home.resolve("copilot");
        Path file = elsewhere.resolve("session-state/g1/events.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, resource("copilot-record.jsonl"));
        assertEquals(Optional.empty(), reader(AgentKind.COPILOT, "g1").changed());
        environment.put("COPILOT_HOME", elsewhere.toString());

        Conversation read = reader(AgentKind.COPILOT, "g1").changed().orElseThrow();

        assertEquals(
                List.of(
                        turn(
                                "What does it build?",
                                "I'll read the build file.\n\nA **native** terminal UI.",
                                Ending.DONE),
                        turn("Count to 600", "", Ending.STOPPED),
                        new Turn(
                                "And now?",
                                "",
                                Ending.FAILED,
                                Optional.empty(),
                                "Copilot CLI could not complete this turn"),
                        new Turn(
                                "Find the tests",
                                "",
                                Ending.ANSWERING,
                                Optional.of(new AgentEvent.ToolUsed("grep", "@Test")),
                                "")),
                read.turns());
    }

    private static final String THREAD = "01a2af30-25ff-7a13-9d2e-5b1f0c7e4a10";

    /** The record of {@link #THREAD}, in the folder of the day its id says, moved by {@code days}. */
    private Path rollout(Path codex, int days, String suffix) throws IOException {
        LocalDate day = Instant.ofEpochMilli(Long.parseLong("01a2af3025ff", 16))
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .plusDays(days);
        Path folder = codex.resolve("sessions").resolve(day.format(DateTimeFormatter.ofPattern("yyyy/MM/dd")));
        Files.createDirectories(folder);
        return folder.resolve("rollout-" + day + "T22-51-38-" + THREAD + suffix + ".jsonl");
    }

    @Test
    void codexsRecordGivesTheQuestionsOfTheUserAndHowEachTurnEnded() throws IOException {
        Path file = rollout(home.resolve(".codex"), 0, "");
        Files.writeString(file, resource("codex-record.jsonl"));
        // A thread beside it, in the same folder and at the same time
        Files.writeString(
                Path.of(file.toString().replace(THREAD, "01a2af30-25ff-7a13-9d2e-5b1f0c7e4a11")),
                "{\"type\":\"event_msg\",\"payload\":{}}\n");

        Conversation read = reader(AgentKind.CODEX, THREAD).changed().orElseThrow();

        // Every entry of the recorded lines carries this one time
        Optional<Instant> at = Optional.of(Instant.parse("2026-12-25T21:51:38Z"));
        assertEquals(
                Stream.of(
                                turn(
                                        "What does it build?",
                                        "I'll read the build file.\n\nIt builds a **native** terminal UI.",
                                        Ending.DONE),
                                turn("Write an essay.", "# The Moon", Ending.ANSWERING),
                                // Steered during the turn, then stopped: its command says it ended only later
                                turn("Shorter, please.", "The Moon is", Ending.STOPPED),
                                // The provider's own message may hold anything
                                new Turn(
                                        "And now?",
                                        "",
                                        Ending.FAILED,
                                        Optional.empty(),
                                        "Codex could not complete this turn. Press t to see why in its tab"),
                                new Turn(
                                        "Keep reading",
                                        "",
                                        Ending.ANSWERING,
                                        Optional.of(new AgentEvent.ToolUsed("shell", "src/App.java")),
                                        ""))
                        .map(turn -> new Turn(
                                turn.question(),
                                turn.answer(),
                                turn.ending(),
                                turn.tool(),
                                turn.message(),
                                at,
                                turn.ending() == Ending.ANSWERING ? Optional.empty() : at))
                        .toList(),
                read.turns());
        assertEquals(Optional.empty(), read.refusal());
    }

    @Test
    void aCodexTurnThatMayDoMoreEndsTheConversationHere() throws IOException {
        String record = resource("codex-record.jsonl");
        assertTrue(new CodexRecord(true)
                .lines(record.replace("read-only", "workspace-write").lines().toList(), false, Optional.empty())
                .refusal()
                .isEmpty());
        // A hidden run names no profile
        assertEquals(
                Optional.empty(),
                codex(record.replace("{\"id\": \"gh-luna\"}", "null")).refusal());
        for (String more : List.of(
                record.replaceFirst("\"type\": \"read-only\"", "\"type\": \"workspace-write\""),
                record.replaceFirst("\"approval_policy\": \"never\"", "\"approval_policy\": \"on-request\""),
                record.replaceFirst("\"id\": \"gh-luna\"", "\"id\": \":read-only\""))) {
            assertTrue(codex(more).refusal().orElseThrow().contains("not read-only"));
        }
    }

    private static Conversation codex(String record) {
        return new CodexRecord(false).lines(record.lines().toList(), false, Optional.empty());
    }

    @Test
    void codexsRecordIsFoundInItsOwnFolderNearMidnightAndWhereItGoesOn() throws IOException {
        Path codex = home.resolve("codex home");
        environment.put("CODEX_HOME", codex.toString());
        RecordReader reader = reader(AgentKind.CODEX, THREAD);
        assertEquals(Optional.empty(), reader.changed());

        String first =
                "{\"type\":\"event_msg\",\"payload\":{\"type\":\"item_completed\",\"item\":{\"type\":\"UserMessage\","
                        + "\"content\":[{\"type\":\"text\",\"text\":\"one\"}]}}}\n";
        Path file = Files.writeString(rollout(codex, -1, ""), first);
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().minusSeconds(60)));
        assertEquals(
                List.of(turn("one", "", Ending.ANSWERING)),
                reader.changed().orElseThrow().turns());

        Files.writeString(rollout(codex, 1, "_01a2af33-476e-7c02-8a40-3e9d1b6f2c55"), first.replace("one", "two"));
        assertEquals(
                List.of(turn("two", "", Ending.ANSWERING)),
                reader.changed().orElseThrow().turns());
        assertEquals(Optional.empty(), reader(AgentKind.CODEX, "not-a-thread").changed());
    }

    @Test
    void openCodesExportGivesItsTurnsAndTheAgentThatAnswered() throws IOException {
        String document = resource("opencode-record.json");
        Conversation read = new RecordReader(
                        AgentKind.OPENCODE, CLONE, "ses_1", environment::get, () -> Optional.of(document))
                .changed()
                .orElseThrow();
        assertEquals(
                List.of(
                        turn("What does it build?", "A native terminal UI.", Ending.DONE),
                        turn("Write an essay.", "The Moon has", Ending.STOPPED),
                        new Turn(
                                "Keep reading",
                                "",
                                Ending.ANSWERING,
                                Optional.of(new AgentEvent.ToolUsed("read", "src/App.java")),
                                "")),
                read.turns());
        assertEquals(Optional.empty(), read.refusal());

        Conversation other = new OpenCodeRecord()
                .document(document.replace(
                        "\"agent\": \"gh-luna\", \"content\": [{\"type\": \"reasoning\"",
                        "\"agent\": \"build\", \"content\": [{\"type\": \"reasoning\""));
        assertTrue(other.refusal().orElseThrow().contains("its agent build, which is not read-only"));
    }

    @Test
    void aRecordReadAgainSaysNothingUntilItChanges() throws IOException {
        Path file = home.resolve(".claude/projects/-work-gh-luna/c1.jsonl");
        Files.createDirectories(file.getParent());
        String first = "{\"type\":\"user\",\"message\":{\"content\":\"one\"}}\n";
        Files.writeString(file, first);
        RecordReader reader = reader(AgentKind.CLAUDE, "c1");

        assertEquals(
                List.of(turn("one", "", Ending.ANSWERING)),
                reader.changed().orElseThrow().turns());
        assertEquals(Optional.empty(), reader.changed());

        // Written in part: nothing new yet, then whole
        Files.writeString(
                file,
                "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"text\",\"te",
                StandardOpenOption.APPEND);
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(5)));
        assertEquals(Optional.empty(), reader.changed());
        Files.writeString(
                file,
                first + "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"text\",\"text\":"
                        + "\"two\"}],\"stop_reason\":\"end_turn\"}}\n");
        Files.setLastModifiedTime(file, FileTime.from(Instant.now().plusSeconds(10)));
        assertEquals(
                List.of(turn("one", "two", Ending.DONE)),
                reader.changed().orElseThrow().turns());
    }

    @Test
    void aRecordNotWrittenYetIsNothingAndOneElsewhereIsFound() throws IOException {
        RecordReader reader = reader(AgentKind.CLAUDE, "c2");
        assertEquals(Optional.empty(), reader.changed());
        // Claude Code shortens the folder name of a long path: any of its folders may hold it
        Path file = home.resolve(".claude/projects/-work-gh-luna-1a2b/c2.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"type\":\"user\",\"message\":{\"content\":\"late\"}}\n");
        assertEquals(
                List.of(turn("late", "", Ending.ANSWERING)),
                reader.changed().orElseThrow().turns());
    }

    @Test
    void theRecordFollowsTheAgentsOwnFolderVariables() throws IOException {
        Path elsewhere = home.resolve("config");
        environment.put("CLAUDE_CONFIG_DIR", elsewhere.toString());
        Path file = elsewhere.resolve("projects/-work-gh-luna/c3.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"type\":\"user\",\"message\":{\"content\":\"there\"}}\n");
        assertEquals(
                1,
                reader(AgentKind.CLAUDE, "c3").changed().orElseThrow().turns().size());
    }

    @Test
    void onlyTheEndOfALongRecordIsRead() throws IOException {
        Path file = home.resolve("long.jsonl");
        String line = "{\"type\":\"user\",\"message\":{\"content\":\"" + "x".repeat(1000) + "\"}}\n";
        try (var out = Files.newBufferedWriter(file)) {
            for (int i = 0; i < RecordReader.MAX_BYTES / line.length() + 10; i++) {
                out.write(line);
            }
        }
        RecordReader.Tail tail = RecordReader.tail(file);
        assertTrue(tail.cut());
        assertTrue(tail.text().startsWith("{\"type\""));
        assertTrue(tail.text().length() <= RecordReader.MAX_BYTES);
    }

    @Test
    void anAnswerLongerThanWhatIsReadStillEnds() throws IOException {
        Path file = home.resolve(".claude/projects/-work-gh-luna/c1.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, claudeQuestion("Look at the screens") + claudeAnswer("Looking.", "tool_use"));
        RecordReader reader = reader(AgentKind.CLAUDE, "c1");
        assertTrue(reader.changed().orElseThrow().answering());

        // Large tool results, such as images, push the question out of the part that is read
        String image = "{\"type\":\"user\",\"message\":{\"content\":[{\"type\":\"tool_result\",\"content\":\""
                + "x".repeat(1024 * 1024) + "\"}]}}\n";
        Files.writeString(
                file,
                image.repeat(RecordReader.MAX_BYTES / image.length() + 1) + claudeAnswer("All good.", "end_turn"),
                StandardOpenOption.APPEND);

        Conversation read = reader.changed().orElseThrow();
        assertTrue(read.cut());
        assertEquals(List.of(turn("Look at the screens", "All good.", Ending.DONE)), read.turns());
        // Read for the first time, such as after a restart, nothing names the question
        assertEquals(
                List.of(turn("", "All good.", Ending.DONE)),
                reader(AgentKind.CLAUDE, "c1").changed().orElseThrow().turns());

        // Once the record holds a question again, the turn that was cut is left out
        Files.writeString(
                file, claudeQuestion("Open a PR") + claudeAnswer("Opened.", "end_turn"), StandardOpenOption.APPEND);
        assertEquals(
                List.of(turn("Open a PR", "Opened.", Ending.DONE)),
                reader.changed().orElseThrow().turns());
    }

    private static String claudeQuestion(String text) {
        return "{\"type\":\"user\",\"message\":{\"content\":\"" + text + "\"}}\n";
    }

    private static String claudeAnswer(String text, String stop) {
        return "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"" + text
                + "\"}],\"stop_reason\":\"" + stop + "\"}}\n";
    }

    @Test
    void theFoldersAreNamedAsTheAgentsNameThem() {
        assertEquals("-home-me--pi-agent-gh-luna", RecordReader.claudeFolder(Path.of("/home/me/.pi/agent/gh-luna")));
        assertEquals("--home-me-.pi-agent-gh-luna--", RecordReader.piFolder(Path.of("/home/me/.pi/agent/gh-luna")));
    }

    @Test
    void openCodesRecordIsNothingWhileItHasNone() throws IOException {
        AtomicReference<Optional<String>> printed = new AtomicReference<>(Optional.empty());
        RecordReader reader = new RecordReader(AgentKind.OPENCODE, CLONE, "ses_1", environment::get, printed::get);
        assertEquals(Optional.empty(), reader.changed());
        printed.set(Optional.of("{\"messages\":[{\"type\":\"user\",\"text\":\"hi\"}]}"));
        assertEquals(1, reader.changed().orElseThrow().turns().size());
        assertEquals(Optional.empty(), reader.changed());
    }

    @Test
    void claudeUnwrapsOnlyAnEntirePasteWithMatchingIds() {
        Conversation read = new ClaudeRecord().lines(List.of("""
                {"type":"user","message":{"content":"<pasted_content id=\\"c1c7\\">\\nQuestion: !hello\\n</pasted_content id=\\"c1c7\\">"}}
                """, """
                {"type":"user","message":{"content":"<pasted_content id=\\"aaaa\\">example</pasted_content id=\\"bbbb\\">"}}
                """), false, Optional.empty());
        assertEquals("Question: !hello", read.turns().getFirst().question());
        assertTrue(read.turns().getLast().question().contains("example</pasted_content"));
    }

    @Test
    void piAndOpenCodeRecordAMessageSentWhileTheyWorkAsAQuestion() {
        List<Turn> expected = List.of(
                new Turn(
                        "Review it",
                        "",
                        Ending.ANSWERING,
                        Optional.of(new AgentEvent.ToolUsed("read", "README.md")),
                        ""),
                turn("Include the tests", "All reviewed.", Ending.DONE));

        assertEquals(
                expected,
                new PiRecord()
                        .lines(List.of("""
                {"type":"message","message":{"role":"user","content":"Review it"}}
                """, """
                {"type":"message","message":{"role":"assistant","content":[{"type":"toolCall","name":"read","arguments":{"path":"README.md"}}],"stopReason":"toolUse"}}
                """, """
                {"type":"message","message":{"role":"toolResult","content":[{"type":"text","text":"…"}]}}
                """, """
                {"type":"message","message":{"role":"user","content":"Include the tests"}}
                """, """
                {"type":"message","message":{"role":"assistant","content":[{"type":"text","text":"All reviewed."}],"stopReason":"stop"}}
                """), false, Optional.empty())
                        .turns());
        assertEquals(expected, new OpenCodeRecord().document("""
                {"messages":[
                  {"type":"user","text":"Review it"},
                  {"type":"assistant","content":[{"type":"tool","name":"read","state":{"input":{"filePath":"README.md"}}}],"finish":"tool-calls"},
                  {"type":"user","text":"Include the tests"},
                  {"type":"assistant","content":[{"type":"text","text":"All reviewed."}],"finish":"stop"},
                  {"type":"idle","outcome":"succeeded"}
                ]}
                """).turns());
    }

    @Test
    void aTemporaryEmptyRecordDoesNotEraseAnAnswer() throws IOException {
        Path file = home.resolve(".claude/projects/-work-gh-luna/c1.jsonl");
        Files.createDirectories(file.getParent());
        Files.writeString(file, resource("claude-record.jsonl"));
        RecordReader reader = reader(AgentKind.CLAUDE, "c1");
        assertTrue(reader.changed().isPresent());
        Files.writeString(file, "");
        assertTrue(reader.changed().isEmpty());
        Files.writeString(file, resource("claude-record.jsonl"));
        assertTrue(reader.changed().isEmpty());
    }
}
