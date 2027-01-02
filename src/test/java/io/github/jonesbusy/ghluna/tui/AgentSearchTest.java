package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import io.github.jonesbusy.ghluna.agent.Conversation.Turn;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** {@code /} in the conversation with a coding agent. */
class AgentSearchTest {

    /** Sixty paragraphs, the first, the 31st and the last of which name the engine. */
    private static final String LONG = IntStream.range(0, 60)
            .mapToObj(at -> at % 30 == 0 || at == 59 ? "Step " + at + ": the querying engine." : "Step " + at + ".")
            .collect(Collectors.joining("\n\n"));

    private static AppModel answering(String answer) {
        AppModel model = overview();
        long id = askedClaude(model, "How does it work?").runId();
        says(model, id, new AgentEvent.SessionStarted("s1"), new AgentEvent.TextAdded(answer));
        return model;
    }

    private static AppModel answered(String answer) {
        AppModel model = answering(answer);
        says(model, runId(model), new AgentEvent.Done());
        return model;
    }

    private static void says(AppModel model, long id, AgentEvent... events) {
        model.agents().onAgentEvents(id, List.of(events));
    }

    private static long runId(AppModel model) {
        return model.state().agents().runs().getLast().id();
    }

    private static AgentPopup.Showing shown(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Showing.class, model.state().agents().popup().orElseThrow());
    }

    private static void find(AppModel model, String text) {
        model.update(Command.START_FILTER);
        text.codePoints().forEach(letter -> model.update(new Action.Type(letter)));
    }

    private static String frame(AppModel model) {
        return ScreensGoldenTest.frame(model, 80, 24);
    }

    private static void assertFrame(AppModel model, String... texts) {
        String frame = frame(model);
        for (String text : texts) {
            assertTrue(frame.contains(text), text + " in\n" + frame);
        }
    }

    private static List<String> keys(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    @Test
    void lettersAreTextWhileTypingThenNGoesOverTheMatches() {
        AppModel model = answered(LONG);
        assertTrue(keys(model).contains("/ find"));

        find(model, "querying");
        assertEquals(KeyMap.Mode.FILTER, GhLunaApp.modeOf(model.state()));
        assertEquals("querying", shown(model).search().keyword());
        // The view was on the last rows: the search starts from there
        assertFrame(model, "Step 59", "3 of 3");

        model.update(Command.OPEN);
        assertEquals(KeyMap.Mode.BROWSE, GhLunaApp.modeOf(model.state()));
        assertTrue(keys(model).containsAll(List.of("n next", "N previous", "esc clear")));
        assertFalse(keys(model).contains("n new question"));

        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertFrame(model, "Step 0:", "1 of 3");
        model.update(Command.FORK);
        assertFrame(model, "Step 30:", "2 of 3");
        model.update(Command.SHOW_INBOX);
        assertFrame(model, "Step 0:", "1 of 3");
    }

    @Test
    void escClearsTheSearchThenClosesAndNAsksAgain() {
        AppModel model = answered(LONG);
        find(model, "engine");
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(shown(model).search().active());

        find(model, "engine");
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(shown(model).search().active());
        assertTrue(keys(model).contains("esc close"));
        assertInstanceOf(Effect.FindAgents.class, model.update(Command.FORK));

        AppModel other = answered(LONG);
        other.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.empty(), other.state().agents().popup());
    }

    @Test
    void theWholeConversationIsSearchedWithItsQuestions() {
        AppModel model = answered("With Maven.");
        Effect.FindAgents look = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(look.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        AgentFixtures.type(model, "Is maven tested?");
        Effect.AskAgent ask = (Effect.AskAgent) model.update(Command.SAVE);
        says(model, ask.runId(), new AgentEvent.TextAdded("Yes, MAVEN runs JUnit."), new AgentEvent.Done());

        find(model, "maven");
        assertFrame(model, "1 of 3");
    }

    @Test
    void textThatArrivesLeavesTheViewOnTheMatch() {
        AppModel model = answering(LONG);
        find(model, "engine");
        model.update(Command.OPEN);
        assertFalse(shown(model).following());
        int scroll = shown(model).scroll();

        says(model, runId(model), new AgentEvent.TextAdded("\n\n" + LONG), new AgentEvent.Done());

        assertEquals(scroll, shown(model).scroll());
        assertFrame(model, "Step 59", "3 of 6");
    }

    @Test
    void aMessageTypedInTheTabLeavesTheSearchOnItsMatch() {
        AppModel model = overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        AgentFixtures.type(model, "Which engine?");
        long id = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE))
                .runId();
        model.agents().onTabOpened(id, new Agents.Opened(new Tab("w1:p4", "term_1", "luna-1"), "c-1", true));
        Turn first =
                turn(AgentModel.prompt(PullFixtures.GH_LUNA, "Which engine?").strip(), LONG);
        model.agents().onAgentRecorded(id, record(first));
        find(model, "engine");
        model.update(Command.OPEN);
        model.update(Command.SHOW_INBOX);
        assertFrame(model, "Step 30:", "2 of 3");

        // The first question now shows above its answer, and names the engine too
        model.agents().onAgentRecorded(id, record(first, turn("And then?", "Nothing.")));

        assertFrame(model, "Step 30:", "3 of 4");
    }

    private static Turn turn(String question, String answer) {
        return new Turn(question, answer, Ending.DONE, Optional.empty(), "");
    }

    private static Conversation record(Turn... turns) {
        return new Conversation(List.of(turns), false, Optional.empty());
    }

    @Test
    void aConfirmationAndTheListOfLinksTakeNoSearch() {
        AppModel model = answered("See #12 and #13.");
        model.update(Command.DELETE);
        model.update(Command.START_FILTER);
        assertTrue(shown(model).removal().isPresent());
        assertFalse(shown(model).search().active());
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.LINKED);
        model.update(Command.START_FILTER);
        assertTrue(shown(model).links().list().isPresent());
        assertFalse(shown(model).search().active());
    }

    @Test
    void typingAsDrawn() throws IOException {
        AppModel model = answered(LONG);
        find(model, "engine");
        assertGolden("agent-find-typing-80x24.txt", model, 80, 24);
    }

    @Test
    void noMatchAsDrawn() throws IOException {
        AppModel model = answered(LONG);
        find(model, "enginex");
        assertGolden("agent-find-none-80x24.txt", model, 80, 24);
    }

    @ParameterizedTest
    @CsvSource({"60,16", "80,24", "120,24"})
    void aMatchAsDrawn(int width, int height) throws IOException {
        AppModel model = answered(LONG);
        find(model, "engine");
        model.update(Command.OPEN);
        model.update(Command.FORK);
        assertGolden("agent-find-%dx%d.txt".formatted(width, height), model, width, height);
    }
}
