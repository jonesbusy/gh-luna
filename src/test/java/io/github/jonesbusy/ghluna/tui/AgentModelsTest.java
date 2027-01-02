package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.editing;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The model of a coding agent, chosen over the question. */
class AgentModelsTest {

    private static final ModelChoice OPUS = new ModelChoice("opus", "Opus 5.6");
    private static final ModelChoice HAIKU = new ModelChoice("haiku", "Haiku 5.5");
    private static final ModelChoice OLDER = new ModelChoice("claude-opus-5-5", "Opus 5.5");

    private static AppModel asking(AgentKind kind) {
        AppModel model = overview();
        editing(model, List.of(kind));
        return model;
    }

    private static Effect.ListModels opened(AppModel model) {
        return assertInstanceOf(Effect.ListModels.class, model.update(Command.AGENT_MODEL));
    }

    /** The list open on Claude Code's models. */
    private static AppModel listed() {
        AppModel model = asking(AgentKind.CLAUDE);
        type(model, "Why?");
        answer(model, opened(model), Optional.of(List.of(OPUS, HAIKU, OLDER)));
        return model;
    }

    private static void answer(AppModel model, Effect.ListModels asked, Optional<List<ModelChoice>> found) {
        model.agents().onAgentModels(asked.requestId(), asked.kind(), found);
    }

    private static AgentPopup popup(AppModel model) {
        return model.state().agents().popup().orElseThrow();
    }

    private static Effect.AskAgent sent(AppModel model) {
        return assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
    }

    @Test
    void withoutAChoiceNoModelIsNamed() {
        AppModel model = asking(AgentKind.CLAUDE);
        type(model, "Why?");
        assertEquals(Optional.empty(), sent(model).model());
    }

    @Test
    void theModelChosenGoesWithTheQuestionItsRepliesAndTheNextOnes() {
        AppModel model = listed();
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(
                "Why?",
                assertInstanceOf(AgentPopup.Asking.class, popup(model)).edit().text());
        Effect.AskAgent first = sent(model);
        assertEquals(Optional.of(HAIKU), first.model());

        model.agents()
                .onAgentEvents(first.runId(), List.of(new AgentEvent.SessionStarted("s1"), new AgentEvent.Done()));
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), false));
        assertEquals(Effect.NONE, model.update(Command.AGENT_MODEL));
        assertEquals(
                Optional.of(AgentModel.KEEPS_MODEL),
                assertInstanceOf(AgentPopup.Asking.class, popup(model)).note());
        type(model, "And?");
        assertEquals(Optional.of(HAIKU), sent(model).model());

        model.update(Command.CLOSE_OVERLAY);
        editing(model, List.of(AgentKind.CLAUDE));
        type(model, "Next");
        assertEquals(Optional.of(HAIKU), sent(model).model());
    }

    @Test
    void theListIsReadOnceAndOpensOnTheModelChosen() {
        AppModel model = listed();
        model.update(Command.END);
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.AGENT_MODEL));
        assertEquals(3, assertInstanceOf(AgentPopup.Models.class, popup(model)).cursor());
        model.update(Command.HOME);
        model.update(Command.OPEN);
        assertEquals(Optional.empty(), sent(model).model(), "back to the default");
    }

    @Test
    void theArrowsMoveInTheFilter() {
        AppModel model = listed();
        type(model, "ops");
        model.update(Command.FOLD);
        type(model, "u");
        assertEquals(
                "opus", assertInstanceOf(AgentPopup.Models.class, popup(model)).filter());
    }

    @Test
    void lettersFilterAndEscDropsTheFilterThenGoesBack() {
        AppModel model = listed();
        type(model, "OPUS 5.5");
        AgentPopup.Models filtered = assertInstanceOf(AgentPopup.Models.class, popup(model));
        assertEquals(
                List.of(Optional.of(OLDER)),
                filtered.rows(model.state().agents().models()));
        type(model, "x");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertInstanceOf(AgentPopup.Models.class, popup(model), "nothing to choose");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", ((AgentPopup.Models) popup(model)).filter());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                "Why?",
                assertInstanceOf(AgentPopup.Asking.class, popup(model)).edit().text());
    }

    @Test
    void aListThatCouldNotBeReadLeavesTheDefaultAndIsAskedAgain() {
        AppModel model = asking(AgentKind.CLAUDE);
        Effect.ListModels first = opened(model);
        answer(model, first, Optional.empty());
        assertEquals(
                1,
                ((AgentPopup.Models) popup(model))
                        .rows(model.state().agents().models())
                        .size());
        model.update(Command.CLOSE_OVERLAY);
        Effect.ListModels second = opened(model);
        answer(model, first, Optional.of(List.of(OPUS)));
        assertTrue(model.state().agents().models().of(AgentKind.CLAUDE).isEmpty(), "a late answer is dropped");
        answer(model, second, Optional.of(List.of(HAIKU)));
        assertEquals(List.of(HAIKU), model.state().agents().models().of(AgentKind.CLAUDE));
    }

    @Test
    void frames() throws IOException {
        AppModel model = asking(AgentKind.CLAUDE);
        type(model, "Why?");
        Effect.ListModels asked = opened(model);
        assertGolden("agent-model-reading-80x24.txt", model, 80, 24);
        answer(model, asked, Optional.of(List.of(OPUS, HAIKU, OLDER)));
        model.update(Command.MOVE_DOWN);
        assertGolden("agent-model-80x24.txt", model, 80, 24);
        assertGolden("agent-model-60x16.txt", model, 60, 16);
        model.update(Command.OPEN);
        assertGolden("agent-model-chosen-80x24.txt", model, 80, 24);

        AppModel copilot = asking(AgentKind.COPILOT);
        answer(copilot, opened(copilot), Optional.of(List.of()));
        assertGolden("agent-model-default-only-80x24.txt", copilot, 80, 24);
    }
}
