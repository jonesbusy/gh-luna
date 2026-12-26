package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A conversation that goes on: a follow-up in the popup, and the way to the agent's own interface in Herdr. */
class AgentConversationTest {

    private static AgentState agents(AppModel model) {
        return model.state().agents();
    }

    private static AgentPopup popup(AppModel model) {
        return agents(model).popup().orElseThrow();
    }

    private static Optional<String> note(AppModel model) {
        return assertInstanceOf(AgentPopup.Showing.class, popup(model)).note();
    }

    /** One question answered, in the conversation s1. */
    private static AppModel answered() {
        AppModel model = overview();
        long id = askedClaude(model, "How is it built?").runId();
        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.SessionStarted("s1"),
                                new AgentEvent.TextAdded("With **Maven**."),
                                new AgentEvent.Done()));
        return model;
    }

    private static Effect.AskAgent reply(AppModel model, String question) {
        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        type(model, question);
        return (Effect.AskAgent) model.update(Command.SAVE);
    }

    @Test
    void aReplyContinuesTheSameConversationInTheSameRun() {
        AppModel model = answered();
        AgentQuestion first = agents(model).runs().getLast();

        Effect.AskAgent ask = reply(model, "And tested?");

        assertEquals(Optional.of("s1"), ask.session());
        assertEquals("And tested?\n", ask.prompt());
        assertEquals(AgentKind.CLAUDE, ask.kind());
        assertEquals(1, agents(model).runs().size());
        AgentQuestion next = agents(model).runs().getLast();
        assertEquals(first.id(), next.id());
        assertEquals(ask.runId(), next.turn());
        assertTrue(next.running());
        assertEquals(List.of(new AgentQuestion.Exchange("How is it built?", "With **Maven**.")), next.earlier());

        model.agents()
                .onAgentEvents(ask.runId(), List.of(new AgentEvent.TextAdded("With JUnit."), new AgentEvent.Done()));
        AgentQuestion done = agents(model).runs().getLast();
        assertEquals("With JUnit.", done.answer());
        assertTrue(done.continuable());
        assertEquals(
                List.of("Q  How is it built?", "With Maven.", "", "Q  And tested?", "With JUnit."),
                AgentAnswerText.rows(done, 60).stream()
                        .map(CommentText.Row::text)
                        .toList());
    }

    @Test
    void whatTheStoppedQuestionStillSaysIsNotTakenForTheReplysAnswer() {
        AppModel model = overview();
        long first = askedClaude(model, "How is it built?").runId();
        model.agents().onAgentEvents(first, List.of(new AgentEvent.SessionStarted("s1")));
        model.update(Command.CLOSE);
        Effect.AskAgent ask = reply(model, "Shorter?");

        model.agents()
                .onAgentEvents(
                        first,
                        List.of(
                                new AgentEvent.TextAdded("late"),
                                new AgentEvent.Failed(AgentEvent.Reason.STOPPED, "Claude Code was stopped")));

        AgentQuestion run = agents(model).runs().getLast();
        assertTrue(run.running());
        assertEquals("", run.answer());
        assertEquals(new Effect.StopAgent(ask.runId()), model.update(Command.CLOSE));
    }

    @Test
    void aReplyWaitsForTheAnswerAndNeedsAConversation() {
        AppModel model = overview();
        long id = askedClaude(model, "How is it built?").runId();
        assertEquals(Effect.NONE, model.update(Command.REPLY));
        // Behind gh-luna, it has no terminal that takes a message
        assertEquals(Optional.of(AgentModel.NOT_STEERABLE), note(model));

        model.agents().onAgentNotStarted(id, "Claude Code could not be started");
        for (Command key : List.of(Command.REPLY, Command.DRAFT)) {
            assertEquals(Effect.NONE, model.update(key));
            assertEquals(Optional.of(AgentModel.NOT_CONTINUABLE), note(model));
        }
    }

    @Test
    void escFromAReplyGoesBackToTheConversationAtEveryStep() {
        AppModel model = answered();
        long id = agents(model).runs().getLast().id();

        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.REPLY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AgentPopup.Showing.of(id), popup(model));
        // The lookup's answer comes late: nothing opens over the conversation
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        assertEquals(AgentPopup.Showing.of(id), popup(model));

        find = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.firstTime(), false));
        assertInstanceOf(AgentPopup.Trusting.class, popup(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AgentPopup.Showing.of(id), popup(model));

        find = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.firstTime(), false));
        Effect.TrustAgentFolder trust = (Effect.TrustAgentFolder) model.update(Command.OPEN);
        model.agents().onAgentFolderTrusted(trust.requestId(), Optional.empty());
        AgentPopup.Asking asking = assertInstanceOf(AgentPopup.Asking.class, popup(model));
        assertEquals(List.of(AgentKind.CLAUDE), asking.installed());
        assertEquals(Optional.of(id), asking.follows());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AgentPopup.Showing.of(id), popup(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void anAgentUninstalledSinceIsSaid() {
        AppModel model = answered();
        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.PI), AgentFixtures.trusted(), false));
        assertEquals(
                new AgentPopup.Refused(
                        "Claude Code is not installed any more",
                        Optional.of(agents(model).runs().getLast().id())),
                popup(model));
    }

    @Test
    void escOnARefusedReplyGoesBackToTheConversation() {
        for (Command back : List.of(Command.CLOSE_OVERLAY, Command.OPEN)) {
            AppModel model = answered();
            long id = agents(model).runs().getLast().id();
            Effect.FindAgents find = (Effect.FindAgents) model.update(Command.REPLY);
            assertEquals("back", escHint(model), "a reply goes back while the folder is checked too");
            model.agents().onAgentsFound(find.requestId(), AgentLookup.refused("This folder is gone"));
            assertInstanceOf(AgentPopup.Refused.class, popup(model));
            assertEquals("back", escHint(model));

            model.update(back);
            assertEquals(AgentPopup.Showing.of(id), popup(model));
        }
    }

    @Test
    void escOnAConversationThatDidNotOpenInHerdrGoesBackToIt() {
        AppModel model = answered();
        long id = agents(model).runs().getLast().id();
        model.update(Command.DRAFT);
        model.update(Command.OPEN);
        model.agents().onAgentOpened(id, Optional.of("Run claude in a terminal"));
        assertInstanceOf(AgentPopup.Refused.class, popup(model));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AgentPopup.Showing.of(id), popup(model));
    }

    private static String escHint(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals("esc"))
                .findFirst()
                .orElseThrow()
                .label();
    }

    @Test
    void tOpensTheConversationInHerdrOnlyOnceConfirmed() {
        AppModel model = answered();
        AgentQuestion run = agents(model).runs().getLast();

        assertEquals(Effect.NONE, model.update(Command.DRAFT));
        assertEquals(KeyMap.AGENT_OPEN_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AgentPopup.Showing.of(run.id()), popup(model));

        model.update(Command.DRAFT);
        assertEquals(
                new Effect.OpenAgent(run.id(), AgentKind.CLAUDE, run.folder(), "s1", "gh-luna Claude Code"),
                model.update(Command.OPEN));
        // While it opens, neither key starts anything more
        assertEquals(Effect.NONE, model.update(Command.DRAFT));
        assertEquals(Effect.NONE, model.update(Command.REPLY));

        model.agents().onAgentOpened(run.id(), Optional.empty());
        assertTrue(note(model).orElseThrow().startsWith("Open in Herdr"));
    }

    @Test
    void whyItDidNotOpenIsSaidEvenOnceThePopupClosed() {
        AppModel model = answered();
        long id = agents(model).runs().getLast().id();
        model.update(Command.DRAFT);
        model.update(Command.OPEN);
        model.agents().onAgentOpened(id, Optional.of("Herdr refused: no"));
        assertEquals(new AgentPopup.Refused("Herdr refused: no", Optional.of(id)), popup(model));

        model = answered();
        model.update(Command.DRAFT);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onAgentOpened(id, Optional.of("Herdr refused: no"));
        assertFalse(agents(model).popup().isPresent());
        assertEquals(
                "Herdr refused: no", agents(model).list().note().orElseThrow().text());
    }

    @Test
    void theStepsAsDrawn() throws IOException {
        AppModel model = answered();
        model.update(Command.DRAFT);
        ScreensGoldenTest.assertGolden("agent-open-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        Effect.AskAgent ask = reply(model, "And tested?");
        ScreensGoldenTest.assertGolden("agent-reply-waiting-80x24.txt", model, 80, 24);
        model.agents()
                .onAgentEvents(ask.runId(), List.of(new AgentEvent.TextAdded("With JUnit."), new AgentEvent.Done()));
        ScreensGoldenTest.assertGolden("agent-replied-80x24.txt", model, 80, 24);
    }
}
