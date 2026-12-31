package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.tamboui.buffer.Buffer;
import dev.tamboui.style.Color;
import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.AgentTrust.Inspection;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.Conversation.Ending;
import io.github.jonesbusy.ghluna.agent.Conversation.Turn;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AgentQuestion.Status;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * A conversation in a tab of Herdr: the question goes there, the answer shows here from the agent's own record, the
 * messages typed in the tab too, and Delete closes the tab. No agent and no Herdr ever run.
 */
class AgentTabTest {

    private static final Tab TAB = new Tab("w1:p4", "term_1", "luna-1");

    private static AgentQuestion run(AppModel model) {
        return model.state().agents().runs().getLast();
    }

    private static Optional<String> note(AppModel model) {
        return assertInstanceOf(
                        AgentPopup.Showing.class, model.state().agents().popup().orElseThrow())
                .note();
    }

    private static Turn turn(String question, String answer, Ending ending) {
        return new Turn(question, answer, ending, Optional.empty(), "");
    }

    private static Conversation record(Turn... turns) {
        return new Conversation(List.of(turns), false, Optional.empty());
    }

    /** {@code :} on the overview of a clone in Herdr, the folder trusted, the question asked: its effect. */
    private static Effect.TabAgent asked(AppModel model, String question) {
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        type(model, question);
        return assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
    }

    /** The first message as the record holds it: gh-luna's words about the repository, then the question. */
    private static String sent(String question) {
        return AgentModel.prompt(PullFixtures.GH_LUNA, question).strip();
    }

    /** A question asked, its tab open and its answer in the record. */
    private static AppModel answered() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        model.agents()
                .onAgentRecorded(ask.runId(), record(turn(sent("How is it built?"), "With **Maven**.", Ending.DONE)));
        return model;
    }

    @Test
    void aQuestionGoesToANewTabWithoutTheFocusAndShowsHere() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");

        assertEquals(Optional.empty(), ask.session());
        assertEquals(Optional.empty(), ask.tab());
        assertEquals(Optional.of(AgentModel.prompt(PullFixtures.GH_LUNA, "How is it built?")), ask.message());
        assertFalse(ask.focus());
        assertEquals("gh-luna Claude Code", ask.title());
        assertEquals(Status.STARTING, run(model).status());
        assertEquals("How is it built?", run(model).question());

        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        assertEquals(Optional.of("c-1"), run(model).session());
        assertTrue(run(model).tabOpen());
        assertEquals(Status.STARTING, run(model).status());

        // Read before the question arrived, then while the answer comes, then whole
        model.agents().onAgentRecorded(ask.runId(), Conversation.EMPTY);
        assertEquals(Status.STARTING, run(model).status());
        model.agents().onAgentRecorded(ask.runId(), record(turn(sent("How is it built?"), "With", Ending.ANSWERING)));
        assertEquals(Status.WORKING, run(model).status());
        assertEquals("How is it built?", run(model).question());
        assertEquals("With", run(model).answer());
        model.agents()
                .onAgentRecorded(ask.runId(), record(turn(sent("How is it built?"), "With **Maven**.", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("With **Maven**.", run(model).answer());
        assertTrue(run(model).continuable());
    }

    @Test
    void hermesStaysReadOnlyInTheBackgroundInHerdr() {
        AppModel model = overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.HERMES), AgentFixtures.trusted(), true));
        type(model, "Explain this text");
        AgentPopup.Asking asking = assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
        assertFalse(asking.switchable());
        assertFalse(asking.delegate(new AgentPopup.Delegation(true, "issue")).write());
        Effect.AskAgent ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        assertEquals(AgentKind.HERMES, ask.kind());
        assertTrue(ask.prompt().contains("Use only the supplied text"));
        assertTrue(ask.prompt().contains("Explain this text"));
        assertFalse(run(model).tabbed());
    }

    @Test
    void copilotReadsHiddenInHerdrTooAndWritesInATab() {
        AppModel model = overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.COPILOT), AgentFixtures.trusted(), true));
        type(model, "How is it built?");
        AgentPopup.Asking asking = assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
        assertFalse(asking.inTab());
        assertTrue(asking.switchable());
        assertTrue(asking.toggleMode().inTab());

        Effect.AskAgent ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        assertEquals(AgentKind.COPILOT, ask.kind());
        assertFalse(run(model).tabbed());
        model.agents()
                .onAgentEvents(
                        ask.runId(),
                        List.of(
                                new AgentEvent.SessionStarted("g1"),
                                new AgentEvent.TextAdded("With Maven."),
                                new AgentEvent.Done()));
        String frame = ScreensGoldenTest.frame(model, 100, 30);
        assertTrue(frame.contains("t command"), frame);
        model.update(Command.DRAFT);
        frame = ScreensGoldenTest.frame(model, 100, 30);
        assertTrue(frame.contains("Show the command that goes on with Copilot CLI"), frame);
    }

    @Test
    void anAgentThatAsksTheUserFirstNeedsYouAndTSaysWhere() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", false));

        assertEquals(Status.NEEDS_YOU, run(model).status());
        assertTrue(run(model).doing().contains("t goes there"), run(model).doing());
        Effect.TabAgent go = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertTrue(go.focus());
        assertEquals(Optional.empty(), go.message());

        model.agents().onTabState(ask.runId(), Tab.State.READY, false);
        assertEquals(Status.STARTING, run(model).status());
    }

    @Test
    void anAnswerWhoseQuestionWasCutFromTheRecordKeepsItsNameAndEnds() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id, new Conversation(List.of(turn("", "Still.", Ending.ANSWERING)), true, Optional.empty()));
        assertEquals(Status.WORKING, run(model).status());

        model.agents()
                .onAgentRecorded(
                        id, new Conversation(List.of(turn("", "All good.", Ending.DONE)), true, Optional.empty()));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("How is it built?", run(model).question());
        assertEquals("All good.", run(model).answer());
    }

    @Test
    void messagesTypedInTheTabShowHereWithTheirAnswers() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id,
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("And the tests?", "With JUnit.", Ending.ANSWERING)));

        assertEquals(Status.WORKING, run(model).status());
        assertEquals("And the tests?", run(model).question());
        assertEquals(
                List.of(new AgentQuestion.Exchange("How is it built?", "With **Maven**.")),
                run(model).earlier());
        // The same record read again changes nothing
        AgentQuestion before = run(model);
        model.agents()
                .onAgentRecorded(
                        id,
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("And the tests?", "With JUnit.", Ending.ANSWERING)));
        assertEquals(before, run(model));
    }

    @Test
    void steerFromTheListWhileTheAgentWorks() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With", Ending.ANSWERING);
        model.agents().onAgentRecorded(id, record(first));
        onAgentsScreen(model);
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        type(model, "Include tests");
        Effect.TabAgent steer = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertEquals(id, steer.runId());
        assertEquals(Optional.of(TAB), steer.tab());
        assertEquals(Optional.of("Include tests"), steer.message());
        assertEquals(1, model.state().agents().runs().size());
        assertTrue(model.state().agents().popup().isEmpty());
        model.agents().onTabSubmitted(id, "Include tests", true);
        assertTrue(run(model).steerable());
        model.agents().onAgentRecorded(id, record(first, turn("From the tab", "Other", Ending.DONE)));
        assertEquals("Include tests", run(model).question());
        model.agents()
                .onAgentRecorded(
                        id,
                        record(
                                first,
                                turn("From the tab", "Other", Ending.DONE),
                                turn("Include tests", "JUnit", Ending.DONE)));
        assertEquals("JUnit", run(model).answer());
    }

    /** {@code R} and a message, which Herdr accepts. */
    private static void steer(AppModel model, String message) {
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        type(model, message);
        assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        model.agents().onTabSubmitted(run(model).id(), message, true);
    }

    @Test
    void aRunSteeredTwiceWhileItWorksEndsWithTheLastAnswer() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With", Ending.ANSWERING);
        model.agents().onAgentRecorded(id, record(first));
        steer(model, "Include tests");
        steer(model, "And the docs");
        Turn second = turn("Include tests", "", Ending.ANSWERING);
        model.agents().onAgentRecorded(id, record(first, second));
        assertEquals("And the docs", run(model).question());
        assertTrue(run(model).running());

        model.agents().onAgentRecorded(id, record(first, second, turn("And the docs", "All of it.", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("All of it.", run(model).answer());
        assertEquals(2, run(model).earlier().size());
        assertTrue(run(model).continuable());
        assertTrue(run(model).removable());

        // The record had it: that the agent is idle since is no news
        model.agents().onTabSettled(id, "And the docs");
        assertEquals(Status.DONE, run(model).status());
    }

    private static AgentPopup.Asking replying(AppModel model) {
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), true));
        return editor(model);
    }

    private static AgentPopup.Asking editor(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
    }

    @Test
    void theSameMessageSentTwiceNeedsTwoTurns() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With", Ending.ANSWERING);
        model.agents().onAgentRecorded(id, record(first));
        steer(model, "Go on");
        steer(model, "Go on");
        assertEquals(3, run(model).earlier().size() + 1);
        Turn once = turn("Go on", "Once", Ending.DONE);
        model.agents().onAgentRecorded(id, record(first, once));
        assertEquals(Status.WORKING, run(model).status());
        // Read again, the one turn does not stand for the second message
        model.agents().onAgentRecorded(id, record(first, once));
        assertEquals(Status.WORKING, run(model).status());
        model.agents().onAgentRecorded(id, record(first, once, turn("Go on", "Twice", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("Twice", run(model).answer());
    }

    @Test
    void anEarlierMessageTheAgentMissedIsNotHiddenByALaterOne() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With", Ending.ANSWERING);
        model.agents().onAgentRecorded(id, record(first));
        steer(model, "Include tests");
        steer(model, "And the docs");
        model.agents().onAgentRecorded(id, record(first, turn("And the docs", "Docs.", Ending.DONE)));
        assertEquals("Include tests", run(model).question());
        assertTrue(run(model).running());

        model.agents().onTabSettled(id, "And the docs");
        assertEquals(Status.FAILED, run(model).status());
        assertTrue(
                run(model).message().contains("an earlier message"), run(model).message());
        assertEquals("Docs.", run(model).answer());
        assertEquals("Include tests", run(model).draft());
    }

    @Test
    void aRejectedFollowUpAndRetryKeepTheLiveAnswerAndDraft() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents().onAgentRecorded(id, record(turn(sent("How is it built?"), "With", Ending.ANSWERING)));
        replying(model);
        type(model, "Create a PR");
        for (int attempt = 0; attempt < 2; attempt++) {
            assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
            model.agents().onTabFailed(id, "Cannot verify worktree");
            assertEquals(Status.WORKING, run(model).status());
            assertEquals("With", run(model).answer());
            assertTrue(AgentView.agentReason(run(model), 80).contains("Cannot verify worktree"));
            assertEquals("Create a PR", replying(model).edit().text());
        }
        model.agents().onAgentRecorded(id, record(turn(sent("How is it built?"), "With Maven", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("Create a PR", run(model).draft());
    }

    @Test
    void aMessageThatDidNotGoIsOfferedAgainAndNeverSentByItself() throws IOException {
        AppModel model = answered();
        long id = run(model).id();
        assertEquals("", replying(model).edit().text());
        type(model, "Leave the CLI flags unchanged");
        model.update(Command.SAVE);
        assertEquals(Effect.NONE, model.agents().onTabFailed(id, "Agents may not run in this folder: trust it first"));
        assertEquals(Status.FAILED, run(model).status());
        ScreensGoldenTest.assertGolden("agent-not-sent-80x24.txt", model, 80, 24);

        assertEquals("Leave the CLI flags unchanged", replying(model).edit().text());
        assertEquals(Optional.of(AgentModel.NOT_SENT), editor(model).note());
        // Esc drops nothing: it is offered the next time too
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("Leave the CLI flags unchanged", replying(model).edit().text());
        type(model, ".");
        Effect.TabAgent again = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertEquals(Optional.of("Leave the CLI flags unchanged."), again.message());
        assertEquals("", run(model).draft());
    }

    @Test
    void aMessageHerdrDidNotAnswerForIsUncertainUntilTheRecordHasIt() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With **Maven**.", Ending.DONE);
        replying(model);
        type(model, "Include tests");
        model.update(Command.SAVE);
        model.agents().onTabSubmitted(id, "Include tests", false);
        assertEquals(Status.WORKING, run(model).status());
        assertTrue(
                run(model).doing().startsWith("delivery uncertain"), run(model).doing());

        model.agents().onTabSettled(id, "Include tests");
        assertEquals(Status.FAILED, run(model).status());
        assertEquals("Include tests", replying(model).edit().text());
        assertEquals(Optional.of(AgentModel.MAY_HAVE_ARRIVED), editor(model).note());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);

        model.agents().onAgentRecorded(id, record(first, turn("Include tests", "JUnit", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("", replying(model).edit().text());
    }

    @Test
    void aTabClosedOrStoppedWithAMessageOnItsWayKeepsTheMessage() {
        AppModel closed = answered();
        steer(closed, "Include tests");
        closed.agents().onTabState(run(closed).id(), Tab.State.GONE, false);
        assertEquals(Status.FAILED, run(closed).status());
        assertTrue(run(closed).draftMayHaveArrived());
        assertEquals("Include tests", run(closed).draft());

        AppModel stopped = answered();
        replying(stopped);
        type(stopped, "Include tests");
        stopped.update(Command.SAVE);
        assertInstanceOf(Effect.StopTab.class, stopped.update(Command.CLOSE));
        assertEquals("Include tests", run(stopped).draft());
        assertFalse(run(stopped).draftMayHaveArrived());
        // It was on its way when x was pressed
        stopped.agents().onTabSubmitted(run(stopped).id(), "Include tests", true);
        assertEquals(Status.DONE, run(stopped).status());
        assertTrue(run(stopped).draftMayHaveArrived());
    }

    @Test
    void aReplyToAReadOnlyRunNeverBecomesAWriteTask() {
        AppModel model = answered();
        replying(model);
        type(model, "Fix it");
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertFalse(editor(model).write());
        assertEquals("Fix it", editor(model).edit().text());
        assertEquals(Optional.of(AgentModel.STAYS_READ_ONLY), editor(model).note());
        Effect.TabAgent reply = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertEquals(run(model).id(), reply.runId());
        assertTrue(run(model).task().isEmpty());
    }

    @Test
    void aMessageTheRecordNeverShowsEndsTheRunAsUnknownUntilItShows() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With **Maven**.", Ending.DONE);
        steer(model, "Include tests");
        assertEquals(Status.WORKING, run(model).status());
        model.agents().onTabSettled(id, "An older message");
        assertEquals(Status.WORKING, run(model).status());

        assertEquals(Effect.NONE, model.agents().onTabSettled(id, "Include tests"));
        assertEquals(Status.FAILED, run(model).status());
        assertTrue(
                run(model).message().contains("delivery is unknown"), run(model).message());
        assertEquals("With **Maven**.", run(model).answer());
        assertTrue(run(model).continuable());
        assertTrue(run(model).removable());

        model.agents().onAgentRecorded(id, record(first, turn("Include tests", "JUnit", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("JUnit", run(model).answer());
    }

    @Test
    void aSubmittedPromptCanBeSteeredWithoutATranscriptButNeverIntoAnApproval() throws IOException {
        AppModel model = overview();
        Effect.TabAgent first = asked(model, "How is it built?");
        long id = first.runId();
        model.agents().onTabOpened(id, new Agents.Opened(TAB, "c-1", true));
        assertFalse(run(model).steerable());
        model.agents().onTabSubmitted(id, first.message().orElseThrow(), true);
        assertTrue(run(model).steerable());
        ScreensGoldenTest.assertGolden("agent-steer-80x24.txt", model, 80, 24);
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        type(model, "Mention tests");
        model.agents().onTabState(id, Tab.State.BLOCKED, false);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertFalse(run(model).steerable());
        AgentPopup.Asking draft = assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
        assertEquals("Mention tests", draft.edit().text());
        model.agents().onTabState(id, Tab.State.READY, false);
        Effect.TabAgent next = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertEquals(first.runId(), next.runId());
        assertEquals(Optional.of(TAB), next.tab());
        model.agents().onTabSubmitted(id, first.message().orElseThrow(), true);
        assertFalse(run(model).steerable());
        model.agents().onAgentRecorded(id, record(turn(sent("How is it built?"), "Maven", Ending.DONE)));
        assertEquals("Mention tests", run(model).question());
    }

    @Test
    void aReplyGoesToTheSameTabAndShowsUntilTheRecordHasIt() {
        AppModel model = answered();
        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.REPLY);
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        type(model, "And tested?");
        Effect.TabAgent reply = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));

        assertEquals(Optional.of("And tested?"), reply.message());
        assertEquals(Optional.of("c-1"), reply.session());
        assertEquals(Optional.of(TAB), reply.tab());
        assertEquals(Status.STARTING, run(model).status());
        assertEquals("And tested?", run(model).question());
        assertEquals(1, run(model).earlier().size());

        // Late: the record without the reply yet
        model.agents()
                .onAgentRecorded(reply.runId(), record(turn(sent("How is it built?"), "With **Maven**.", Ending.DONE)));
        assertEquals(Status.STARTING, run(model).status());
        assertEquals("And tested?", run(model).question());
        model.agents()
                .onAgentRecorded(
                        reply.runId(),
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("And tested?", "With JUnit.", Ending.DONE)));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("With JUnit.", run(model).answer());
    }

    @Test
    void aRunWhoseTurnEndedStillWorksWhileHerdrSaysSo() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        long id = ask.runId();
        Conversation ended = record(turn(sent("How is it built?"), "I wait for the build.", Ending.DONE));
        model.agents().onTabOpened(id, new Agents.Opened(TAB, "c-1", true));
        model.agents().onTabState(id, Tab.State.READY, true);
        model.agents().onAgentRecorded(id, ended);
        assertEquals(Status.WORKING, run(model).status());
        assertEquals("I wait for the build.", run(model).answer());
        assertEquals(Optional.empty(), run(model).ended());
        assertTrue(run(model).steerable());

        model.agents().onTabState(id, Tab.State.BLOCKED, false);
        assertEquals(Status.NEEDS_YOU, run(model).status());
        model.agents().onTabState(id, Tab.State.READY, true);
        assertEquals(Status.WORKING, run(model).status());
        model.agents().onTabState(id, Tab.State.READY, false);
        assertEquals(Status.DONE, run(model).status());
        assertTrue(run(model).ended().isPresent());

        // It works again by itself, then its tab closes
        model.agents().onTabState(id, Tab.State.READY, true);
        assertEquals(Status.WORKING, run(model).status());
        model.agents().onTabState(id, Tab.State.GONE, false);
        assertEquals(Status.DONE, run(model).status());
    }

    @Test
    void xStopsARunThatOnlyWorksInTheBackground() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents().onTabState(id, Tab.State.READY, true);
        assertEquals(new Effect.StopTab(id), model.update(Command.CLOSE));
        assertEquals(Status.STOPPED, run(model).status());
    }

    @Test
    void aFailedTurnStaysFailedWhateverHerdrSays() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents().onTabState(id, Tab.State.READY, true);
        model.agents().onAgentRecorded(id, record(turn(sent("How is it built?"), "", Ending.FAILED)));
        assertEquals(Status.FAILED, run(model).status());
    }

    @Test
    void tOnlyMovesTheFocusAndOpensAClosedTabAgain() {
        AppModel model = answered();
        Effect.TabAgent go = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertTrue(go.focus());
        assertEquals(Optional.of(TAB), go.tab());
        assertEquals(Optional.of("Going to its Herdr tab"), note(model));

        model.agents().onTabState(go.runId(), Tab.State.GONE, false);
        assertFalse(run(model).tabOpen());
        assertEquals(Status.DONE, run(model).status());
        Effect.TabAgent again = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertEquals(Optional.empty(), again.tab());
        assertEquals(Optional.of("c-1"), again.session());
        assertEquals(Optional.of("Opening its Herdr tab again on this conversation"), note(model));
    }

    @Test
    void whereTIsGoingIsNoLongerSaidOnceItIsThere() {
        AppModel model = answered();
        long id = run(model).id();
        model.update(Command.DRAFT);
        model.agents().onTabFocused(id, Optional.empty());
        assertEquals(Optional.empty(), note(model));

        model.agents().onTabState(id, Tab.State.GONE, false);
        model.update(Command.DRAFT);
        model.agents().onTabFailed(id, "Herdr refused: no server");
        assertEquals(Optional.empty(), note(model), "it opens no more");
        assertEquals("Herdr refused: no server", run(model).message());
    }

    @Test
    void whyAKeyWasRefusedGoesOnceTheRunStandsOtherwise() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        model.update(Command.DELETE);
        assertEquals(Optional.of("It still runs: x stops it first"), note(model));

        model.agents()
                .onAgentRecorded(
                        ask.runId(), record(turn(sent("How is it built?"), "With **Maven**.", Ending.ANSWERING)));
        assertTrue(note(model).isPresent(), "it still runs");
        model.agents()
                .onAgentRecorded(ask.runId(), record(turn(sent("How is it built?"), "With **Maven**.", Ending.DONE)));
        assertEquals(Optional.empty(), note(model));
    }

    @Test
    void whyTheFocusDidNotMoveStays() {
        AppModel model = answered();
        long id = run(model).id();
        model.update(Command.DRAFT);
        model.agents().onTabFocused(id, Optional.of("Herdr did not move the focus"));
        model.agents().onTabFocused(id, Optional.empty());
        assertEquals(Optional.of("Herdr did not move the focus"), note(model));
    }

    @Test
    void tIsOfferedWhereAReplyIsRefusedButTheTabIsOpen() {
        AppModel model = answered();
        long id = run(model).id();
        Turn first = turn(sent("How is it built?"), "With **Maven**.", Ending.DONE);
        model.agents()
                .onAgentRecorded(id, new Conversation(List.of(first), false, Optional.of("Another agent answered")));
        assertFalse(run(model).continuable());

        List<KeyMap.Hint> hints = AppView.hintsFor(model.state());
        assertTrue(hints.contains(new KeyMap.Hint("t", "go to tab")), hints.toString());
        assertFalse(hints.stream().anyMatch(hint -> hint.key().equals("R")), hints.toString());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("y copy · t go to tab"));
        assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
    }

    @Test
    void aTabLostBeforeCodexHasAThreadCannotBeResumed() throws IOException {
        AppModel model = overview();
        var ask = assertInstanceOf(Effect.TabAgent.class, askedCodex(model, true, "agent-codex-tab-80x24.txt"));
        Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.empty(), Optional.empty(), true);
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(pending, "launch", false));
        model.agents().onTabState(ask.runId(), Tab.State.GONE, false);
        assertFalse(run(model).continuable());
        assertEquals(ask.message().orElseThrow().strip(), run(model).draft());
        assertTrue(run(model).message().contains("n asks a new question"));
    }

    @Test
    void aTabClosedBeforeItsAnswerSaysHowToGoOn() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        model.agents().onTabState(ask.runId(), Tab.State.GONE, false);
        assertEquals(Status.FAILED, run(model).status());
        assertEquals(AgentQuestion.TAB_CLOSED, run(model).message());
        assertTrue(run(model).continuable());
    }

    @Test
    void xStopsTheAnswerAndKeepsTheConversationAndItsTab() {
        AppModel model = answered();
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id,
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("Write an essay", "The", Ending.ANSWERING)));
        assertEquals(new Effect.StopTab(id), model.update(Command.CLOSE));
        assertEquals(Status.STOPPED, run(model).status());
        assertTrue(run(model).tabOpen());
        // The record has not caught up yet: it stays stopped
        model.agents()
                .onAgentRecorded(
                        id,
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("Write an essay", "The Moon", Ending.ANSWERING)));
        assertEquals(Status.STOPPED, run(model).status());
        assertTrue(run(model).continuable());
    }

    @Test
    void xBeforeTheAgentTookTheFirstQuestionIsAStop() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        assertEquals(new Effect.StopTab(ask.runId()), model.update(Command.CLOSE));
        assertEquals(Status.STOPPED, run(model).status());
        assertEquals("Claude Code was stopped", run(model).message());
        assertEquals("How is it built?", run(model).question());
        // Its record is still empty
        model.agents().onAgentRecorded(ask.runId(), Conversation.EMPTY);
        model.agents().onTabState(ask.runId(), Tab.State.READY, false);
        assertEquals(Status.STOPPED, run(model).status());
        assertTrue(run(model).continuable());
    }

    @Test
    void xWhileTheTabOpensIsAStopOnceItIsOpen() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.update(Command.CLOSE);
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", true));
        assertEquals(Status.STOPPED, run(model).status());
    }

    /** gh-luna keeps a reply from being a command of the agent's interface: the user sees what they typed. */
    @Test
    void whatGhLunaPutsBeforeAReplyDoesNotShow() {
        AppModel model = answered();
        model.agents()
                .onAgentRecorded(
                        run(model).id(),
                        record(
                                turn(sent("How is it built?"), "With **Maven**.", Ending.DONE),
                                turn("Question: !touch bang", "That is a shell command.", Ending.DONE),
                                turn("Question: is it fast?", "Yes.", Ending.DONE)));
        assertEquals("!touch bang", run(model).earlier().getLast().question());
        // Typed so in the tab
        assertEquals("Question: is it fast?", run(model).question());
    }

    @Test
    void whyAMessageCouldNotGoIsSaid() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabFailed(ask.runId(), "Agent files changed since you trusted this folder: .mcp.json");
        assertEquals(Status.FAILED, run(model).status());
        assertEquals(
                "Agent files changed since you trusted this folder: .mcp.json",
                run(model).message());
    }

    private static AppModel onAgentsScreen(AppModel model) {
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_AGENTS);
        return model;
    }

    @Test
    void deleteClosesTheTabFirstAndRemovesTheRowOnceItClosed() throws IOException {
        AppModel model = onAgentsScreen(answered());
        long id = run(model).id();
        model.update(Command.DELETE);
        ScreensGoldenTest.assertGolden("agents-delete-tab-80x24.txt", model, 80, 24);

        Effect.CloseTab close = assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        assertEquals(
                new Effect.CloseTab(
                        id,
                        AgentKind.CLAUDE,
                        run(model).folder(),
                        Optional.of("c-1"),
                        Optional.of(TAB),
                        "gh-luna Claude Code"),
                close);
        assertTrue(run(model).inTab().orElseThrow().closing());
        model.update(Command.DELETE);
        assertEquals(
                "Its Herdr tab is closing",
                model.state().agents().list().note().orElseThrow().text());

        model.agents().onTabClosed(id, Optional.empty());
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void aTabThatDidNotCloseKeepsItsRowAndSaysWhy() {
        AppModel model = onAgentsScreen(answered());
        long id = run(model).id();
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        model.agents().onTabClosed(id, Optional.of("Herdr refused: server unavailable"));

        assertEquals(1, model.state().agents().runs().size());
        assertFalse(run(model).inTab().orElseThrow().closing());
        assertEquals(
                "Its Herdr tab did not close, so the run stays: Herdr refused: server unavailable",
                model.state().agents().list().note().orElseThrow().text());
    }

    @Test
    void aRunWhoseTabIsGoneIsRemovedAtOnce() {
        AppModel model = onAgentsScreen(answered());
        long id = run(model).id();
        model.agents().onTabState(id, Tab.State.GONE, false);
        model.update(Command.DELETE);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void aRunThatStillWorksIsStoppedBeforeItIsDeleted() {
        AppModel model = overview();
        asked(model, "How is it built?");
        onAgentsScreen(model);
        model.update(Command.DELETE);
        assertEquals(
                "It still runs: x stops it first",
                model.state().agents().list().note().orElseThrow().text());
    }

    /** A question to Codex on the overview, confirmed, in Herdr or in Herdr App. */
    private static Effect askedCodex(AppModel model, boolean inTabs, String golden) throws IOException {
        AgentFixtures.lookedUp(
                model, AgentLookup.found(List.of(AgentKind.CLAUDE, AgentKind.CODEX), AgentFixtures.trusted(), inTabs));
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        type(model, "How is it built?");
        ScreensGoldenTest.assertGolden(golden, model, 80, 24);
        return model.update(Command.SAVE);
    }

    @Test
    void codexRunsInATabOfHerdrWhereItsThreadIsKnownOnceItIsOpen() throws IOException {
        AppModel model = overview();
        Effect.TabAgent ask =
                assertInstanceOf(Effect.TabAgent.class, askedCodex(model, true, "agent-codex-tab-80x24.txt"));
        assertEquals(AgentKind.CODEX, ask.kind());
        assertEquals(Optional.empty(), ask.session());
        assertFalse(ask.focus());
        Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.empty(), Optional.empty(), true);
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(pending, "launch", false));
        assertEquals(Status.NEEDS_YOU, run(model).status());
        assertTrue(run(model).session().isEmpty());
        Effect.TabAgent focus = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertTrue(focus.focus());
        assertEquals(Optional.of(pending), focus.tab());
        assertTrue(focus.message().isEmpty());
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c1", true));
        model.agents().onTabSubmitted(ask.runId(), ask.message().orElseThrow(), true);
        assertTrue(run(model).steerable());
        assertEquals(Optional.of("c1"), run(model).session());
        assertTrue(AppView.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals("t")));

        Effect.TabAgent go = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertTrue(go.focus());
        assertEquals(Optional.of(TAB), go.tab());
    }

    @Test
    void codexRunsHiddenInHerdrAppAndResumesAfterAnAnswer() throws IOException {
        AppModel model = overview();
        Effect.AskAgent ask =
                assertInstanceOf(Effect.AskAgent.class, askedCodex(model, false, "agent-codex-80x24.txt"));
        assertEquals(AgentKind.CODEX, ask.kind());
        model.agents()
                .onAgentEvents(
                        ask.runId(),
                        List.of(
                                new AgentEvent.SessionStarted("c1"),
                                new AgentEvent.TextAdded("Maven"),
                                new AgentEvent.Done()));
        assertFalse(run(model).tabbed());
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CODEX), AgentFixtures.trusted(), false));
        type(model, "And tests?");
        Effect.AskAgent reply = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        assertEquals(Optional.of("c1"), reply.session());
        assertEquals(AgentKind.CODEX, reply.kind());
    }

    @Test
    void inHerdrAppAQuestionStillRunsHidden() {
        AppModel model = overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), false));
        type(model, "How?");
        Effect.AskAgent ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        model.agents().onAgentEvents(ask.runId(), List.of(new AgentEvent.SessionStarted("s1"), new AgentEvent.Done()));
        assertFalse(run(model).tabbed());
        assertEquals(Effect.NONE, model.update(Command.DRAFT));
    }

    @Test
    void theStepsAsDrawn() throws IOException {
        AppModel model = overview();
        AgentFixtures.lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        type(model, "How is it built?");
        ScreensGoldenTest.assertGolden("agent-tab-question-80x24.txt", model, 80, 24);
        Effect.TabAgent ask = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(TAB, "c-1", false));
        ScreensGoldenTest.assertGolden("agent-tab-needs-you-80x24.txt", model, 80, 24);
        model.agents().onTabState(ask.runId(), Tab.State.READY, false);
        List<Turn> turns = new ArrayList<>(List.of(turn(sent("How is it built?"), "With **Maven**.", Ending.DONE)));
        model.agents().onAgentRecorded(ask.runId(), new Conversation(turns, false, Optional.empty()));
        turns.add(turn("Typed in the tab: and tested?", "With JUnit.", Ending.DONE));
        model.agents().onAgentRecorded(ask.runId(), new Conversation(turns, false, Optional.empty()));
        ScreensGoldenTest.assertGolden("agent-tab-answered-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.QUIT);
        ScreensGoldenTest.assertGolden("quit-tabs-open-80x24.txt", model, 80, 24);
    }

    @Test
    void deletingAnAnswerRechecksItsTurnAndExplainsWhyItStayed() {
        AppModel model = answered();
        long id = run(model).id();
        model.update(Command.DELETE);
        model.agents().onAgentRecorded(id, record(turn("Next", "Partial", Ending.ANSWERING)));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(answerNote(model).contains("changed"));
        model.update(Command.DELETE);
        assertTrue(answerNote(model).contains("x stops it first"));
        assertTrue(run(model).running());
    }

    private static String answerNote(AppModel model) {
        return assertInstanceOf(
                        AgentPopup.Showing.class, model.state().agents().popup().orElseThrow())
                .note()
                .orElseThrow();
    }

    @Test
    void aFailedCloseLeavesTheAnswerOpenForAnotherTry() {
        AppModel model = answered();
        long id = run(model).id();
        model.update(Command.DELETE);
        assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        model.agents().onTabClosed(id, Optional.of("server unavailable"));
        assertTrue(answerNote(model).contains("server unavailable"));
        model.update(Command.DELETE);
        assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        model.agents().onTabClosed(id, Optional.empty());
        assertTrue(model.state().agents().popup().isEmpty());
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void deleteNeverClosesATabThatStartedWorkingAfterTheProposal() {
        AppModel model = onAgentsScreen(answered());
        long id = run(model).id();
        model.update(Command.DELETE);
        model.agents().onAgentRecorded(id, record(turn("Next", "Partial", Ending.ANSWERING)));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(run(model).running());
        assertFalse(run(model).inTab().orElseThrow().closing());
    }

    @Test
    void deleteCannotLoseATabWhileItReopens() {
        AppModel model = answered();
        model.agents().onTabState(run(model).id(), Tab.State.GONE, false);
        model.update(Command.DRAFT);
        onAgentsScreen(model);
        model.update(Command.DELETE);
        assertTrue(model.state().agents().list().proposed().isEmpty());
    }

    @Test
    void aFailedCloseStaysVisibleEvenWhenAnotherTabClosesLater() throws IOException {
        AppModel model = answered();
        long first = run(model).id();
        model.update(Command.CLOSE_OVERLAY);
        Effect.TabAgent second = asked(model, "How do I test it?");
        model.agents()
                .onTabOpened(second.runId(), new Agents.Opened(new Tab("w1:p7", "term_7", "luna-2"), "c-2", true));
        model.agents().onAgentRecorded(second.runId(), record(turn(sent("How do I test it?"), "JUnit", Ending.DONE)));
        onAgentsScreen(model);
        model.update(Command.MARK_ALL);
        model.update(Command.DELETE);
        ScreensGoldenTest.assertGolden("agents-cleanup-80x24.txt", model, 80, 24);
        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        assertEquals(2, batch.effects().size());
        model.agents().onTabClosed(first, Optional.of("busy"));
        model.agents().onTabClosed(second.runId(), Optional.empty());
        AgentState state = model.state().agents();
        assertEquals(1, state.runs().size());
        assertEquals(first, state.runs().getFirst().id());
        assertTrue(state.runs().getFirst().removable());
        assertFalse(state.list().note().orElseThrow().ok());
    }

    private static AppModel delegating() {
        AppModel model = overview();
        var find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.AGENT));
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), true));
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        type(model, "Fix the build");
        return model;
    }

    @Test
    void codexCanWriteInItsOwnCheckout() {
        var model = overview();
        var find = (Effect.FindAgents) model.update(Command.AGENT);
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CODEX), AgentFixtures.trusted(), true));
        type(model, "Fix it");
        model.update(Command.NEXT_TAB);
        assertEquals(
                AgentKind.CODEX,
                assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE))
                        .task()
                        .kind());
    }

    @Test
    void changingAgentKeepsTheWritePrompt() {
        var model = overview();
        var find = (Effect.FindAgents) model.update(Command.AGENT);
        model.agents()
                .onAgentsFound(
                        find.requestId(),
                        AgentLookup.found(List.of(AgentKind.PI, AgentKind.CODEX), AgentFixtures.trusted(), true));
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        type(model, "Fix the build");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        assertEquals(AgentKind.PI, prepare.task().kind());
        assertEquals("Fix the build", run(model).question());
    }

    @Test
    void readOnlyDelegationUsesTheExistingRestrictions() {
        AppModel model = delegating();
        model.update(Command.NEXT_TAB);
        var ask = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertTrue(ask.message().get().contains("change nothing"));
        assertTrue(run(model).task().isEmpty());
    }

    @Test
    void writeTrustSteerAndRemove() {
        AppModel model = delegating();
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        var task = prepare.task();

        var original = AgentFixtures.trusted();
        var seen = new Inspection(task.folder(), original.repository(), original.files(), false, List.of(), false);
        model.agents().onPrepared(prepare.id(), seen);
        assertEquals(
                seen,
                assertInstanceOf(Effect.TrustAgentFolder.class, model.update(Command.OPEN))
                        .seen());
        var launch = assertInstanceOf(
                Effect.LaunchTask.class, model.agents().onAgentFolderTrusted(prepare.id(), Optional.empty()));
        assertEquals(task, launch.task());
        var talk = Effects.find(
                model.agents().onLaunched(launch.id(), new Agents.Opened(TAB, task.session(), true)),
                Effect.TabAgent.class);
        assertEquals(task.folder(), talk.folder());
        assertEquals(Optional.of("Fix the build"), talk.message());
        model.agents().onTabSubmitted(launch.id(), "Fix the build", true);
        var follow = assertInstanceOf(Effect.FindAgents.class, model.update(Command.REPLY));
        assertEquals(task.folder(), follow.folder());
        model.agents()
                .onAgentsFound(
                        follow.requestId(),
                        AgentLookup.found(
                                AgentFixtures.ALL,
                                new Inspection(
                                        task.folder(), original.repository(), original.files(), true, List.of(), true),
                                true));
        type(model, "Run tests");
        var steer = assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
        assertEquals(task.folder(), steer.folder());
        assertEquals(Optional.of(TAB), steer.tab());
        model.agents().onTabSubmitted(launch.id(), "Run tests", false);
        model.agents().onTabSettled(launch.id(), "Run tests");
        assertTrue(run(model).message().contains("2 messages"), run(model).message());
        assertTrue(run(model).message().contains("MCP server"));
        assertEquals("Fix the build\n\nRun tests", run(model).draft());
        assertEquals(task, run(model).task().orElseThrow());
        assertTrue(replying(model).write());
        model.update(Command.SAVE);
        assertInstanceOf(Effect.StopTab.class, model.update(Command.CLOSE));
        model.update(Command.DELETE);
        assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        assertInstanceOf(Effect.CleanTask.class, model.agents().onTabClosed(launch.id(), Optional.empty()));
        model.agents().onCleaned(launch.id(), Optional.empty());
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void writeTasksAreMarkedAndRemovedWithTheOtherRuns() {
        AppModel model = answered();
        long question = run(model).id();
        onAgentsScreen(model);
        var open = task();
        var closed = task();
        var broken = task();
        model.agents()
                .recovered(
                        model.state().agents().list().checkId(),
                        List.of(
                                live(open, new Tab("w1:p8", "term_8", "luna-3")),
                                live(closed, new Tab("w1:p9", "term_9", "luna-4")),
                                live(broken, new Tab("w1:p10", "term_10", "luna-5"))));
        model.agents().onTabState(idOf(model, closed), Tab.State.GONE, false);
        model.agents().onTabState(idOf(model, broken), Tab.State.GONE, false);
        long withTab = idOf(model, open);
        // Its watch says the agent is idle
        model.agents().onTabState(withTab, Tab.State.READY, false);
        model.agents().onAgentRecorded(withTab, record(turn("Fix it", "Fixed", Ending.DONE)));

        model.update(Command.MARK_ALL);
        assertEquals(4, model.state().agents().list().marked().size());
        model.update(Command.MARK);
        assertEquals(3, model.state().agents().list().marked().size());
        model.update(Command.MARK);
        assertEquals(4, model.state().agents().list().marked().size(), "Space marks a task as any run");
        model.update(Command.DELETE);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("[ ] Delete"));

        var batch = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        assertEquals(4, batch.effects().size());
        assertEquals(
                2,
                batch.effects().stream()
                        .filter(Effect.CleanTask.class::isInstance)
                        .count());
        model.agents().onTabClosed(question, Optional.empty());
        assertInstanceOf(Effect.CleanTask.class, model.agents().onTabClosed(withTab, Optional.empty()));
        model.agents().onCleaned(withTab, Optional.empty());
        model.agents().onCleaned(idOf(model, closed), Optional.empty());
        model.agents().onCleaned(idOf(model, broken), Optional.of("Task changed"));

        AgentState left = model.state().agents();
        assertEquals(
                List.of(broken),
                left.runs().stream().map(each -> each.task().orElseThrow()).toList());
        assertFalse(left.list().note().orElseThrow().ok());
        // The removal is over: another one can start
        model.update(Command.DELETE);
        assertTrue(model.state().agents().list().proposed().isPresent());
    }

    private static void records(AppModel model, AgentTask task, boolean cut, Turn... turns) {
        model.agents().onAgentRecorded(idOf(model, task), new Conversation(List.of(turns), cut, Optional.empty()));
    }

    @Test
    void aRowKeepsTheFirstQuestionAndShowsThePullRequestItsTaskOpened() {
        AppModel model = overview();
        model.update(Command.SHOW_AGENTS);
        AgentTask sort = task();
        AgentTask filter = task();
        model.agents()
                .recovered(
                        model.state().agents().list().checkId(),
                        List.of(
                                live(sort, new Tab("w1:p8", "term_8", "luna-3")),
                                live(filter, new Tab("w1:p9", "term_9", "luna-4"))));
        assertEquals("Write", row(model, sort).title(), "nothing is read yet");

        Turn asked = turn("Sort the inbox", "Sorted, as other/tool does", Ending.DONE);
        String base = "https://github.com/";
        records(
                model,
                sort,
                false,
                asked,
                turn(
                        "Create a PR",
                        "Like " + base + "other/tool/pull/7: " + base + "octocat/gh-luna/pull/3120.",
                        Ending.DONE));
        records(
                model,
                filter,
                false,
                turn("Filter the feed", "Done", Ending.DONE),
                turn("Create a PR", "See " + base + "other/tool/pull/7", Ending.DONE));

        assertEquals("Sort the inbox", row(model, sort).title());
        assertEquals("Create a PR", row(model, sort).question());
        assertEquals(
                Optional.of(new ItemRef(PullFixtures.GH_LUNA, 3120)),
                row(model, sort).about());
        assertEquals("Filter the feed", row(model, filter).title());
        assertEquals(Optional.empty(), row(model, filter).about(), "a link to another repository is not its own");

        // The record grew too long: its start, with the first question and the link, is not read any more
        records(model, sort, true, turn("Fix the review", "Fixed", Ending.DONE));
        assertEquals("Sort the inbox", row(model, sort).title());
        assertEquals(
                Optional.of(new ItemRef(PullFixtures.GH_LUNA, 3120)),
                row(model, sort).about());

        String wide = ScreensGoldenTest.frame(model, 120, 24);
        assertTrue(wide.contains("write"), wide);
        List<String> rows = wide.lines()
                .filter(line -> line.contains("Claude Code") && line.contains("write"))
                .toList();
        assertEquals(2, rows.size(), wide);
        String first =
                rows.stream().filter(line -> line.contains("#3120")).findFirst().orElseThrow();
        String second = rows.stream()
                .filter(line -> !line.contains("#3120"))
                .findFirst()
                .orElseThrow();
        assertEquals(first.indexOf("Sort the inbox"), second.indexOf("Filter the feed"), wide);
    }

    private static AgentQuestion row(AppModel model, AgentTask task) {
        return model.state().agents().run(idOf(model, task)).orElseThrow();
    }

    /** The agents screen on one finished task in its workspace. */
    private static AppModel finished(AgentTask task) {
        AppModel model = overview();
        model.update(Command.SHOW_AGENTS);
        model.agents().recovered(model.state().agents().list().checkId(), List.of(live(task, TAB)));
        long id = idOf(model, task);
        model.agents().onTabState(id, Tab.State.READY, false);
        Optional<Instant> now = Optional.of(TestClock.NOW);
        model.agents()
                .onAgentRecorded(id, record(new Turn("Fix it", "Fixed", Ending.DONE, Optional.empty(), "", now, now)));
        return model;
    }

    @Test
    void deleteKeepsTheWorktreeUnlessAskedAndNeverDiscardsWorkOnTheFirstConfirmation() throws IOException {
        AgentTask task = new AgentTask(
                UUID.fromString("7a1c2f30-0000-4000-8000-000000000001"),
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                "7a1c2f30-0000-4000-8000-000000000002",
                "PR #12",
                Path.of("/work/luna-7a1c2f30-0000-4000-8000-000000000001"));
        AppModel model = finished(task);
        long id = idOf(model, task);
        model.update(Command.DELETE);
        assertFrame("agents-delete-task-80x24.txt", model);
        assertFrame("agents-delete-task-60x16.txt", model, 60, 16);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("space", "tick")));
        model.update(Command.CLOSE);
        assertFrame("agents-delete-task-80x24.txt", model);
        model.update(Command.MARK);
        assertFrame("agents-delete-worktree-80x24.txt", model);
        assertFrame("agents-delete-worktree-60x16.txt", model, 60, 16);
        model.update(Command.MARK);
        assertFrame("agents-delete-task-80x24.txt", model);
        model.update(Command.MARK);

        assertEquals(new Effect.RemoveTask(id, task, Optional.of(TAB), false), model.update(Command.OPEN));
        assertEquals(1, model.state().agents().runs().size(), "the row stays while its worktree goes");
        model.agents().onTaskRemoved(id, new AgentTasks.Removal.Uncommitted(List.of("pom.xml", "a", "b", "c")));
        assertFrame("agents-discard-worktree-80x24.txt", model);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        // Esc keeps all of it, and the next Delete starts from the safe choice
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.DELETE);
        assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        model.agents().onTabClosed(id, Optional.of("busy"));

        model.update(Command.DELETE);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        model.agents().onTaskRemoved(id, new AgentTasks.Removal.Uncommitted(List.of()));
        assertEquals(new Effect.RemoveTask(id, task, Optional.of(TAB), true), model.update(Command.OPEN));
        model.agents().onTaskRemoved(id, new AgentTasks.Removal.Removed());
        assertTrue(model.state().agents().runs().isEmpty());
        assertTrue(model.state().agents().list().note().orElseThrow().text().contains(task.branch()));
    }

    private static void assertFrame(String name, AppModel model) throws IOException {
        assertFrame(name, model, 80, 24);
    }

    private static void assertFrame(String name, AppModel model, int width, int height) throws IOException {
        String actual = ScreensGoldenTest.frame(model, width, height);
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
            return;
        }
        try (var in = Objects.requireNonNull(AgentTabTest.class.getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
    }

    @Test
    void theAnswerPopupOffersTheWorktreeTooAndSaysWhyItStays() {
        AgentTask task = task();
        AppModel model = finished(task);
        long id = idOf(model, task);
        model.update(Command.OPEN);
        model.update(Command.DELETE);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("[ ] Delete the worktree too"));
        model.update(Command.MARK);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("[x] Delete the worktree too"));
        assertInstanceOf(Effect.RemoveTask.class, model.update(Command.OPEN));
        model.agents().onTaskRemoved(id, new AgentTasks.Removal.Uncommitted(List.of("pom.xml")));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("1 file changed or untracked: pom.xml"));
        assertTrue(assertInstanceOf(Effect.RemoveTask.class, model.update(Command.OPEN))
                .discard());
        model.agents().onTaskKept(id, "it is locked");
        assertEquals(Optional.of("Worktree not removed: it is locked"), note(model));
        assertTrue(run(model).removable());
    }

    @Test
    void severalMarkedTasksNeverDiscardWork() {
        AgentTask clean = task();
        AgentTask dirty = task();
        AppModel model = overview();
        model.update(Command.SHOW_AGENTS);
        model.agents()
                .recovered(
                        model.state().agents().list().checkId(),
                        List.of(live(clean, TAB), live(dirty, new Tab("w2:p4", "term_2", "luna-2"))));
        model.update(Command.MARK_ALL);
        model.update(Command.DELETE);
        model.update(Command.MARK);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("[x] Delete 2 worktrees too"));
        var batch = assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN));
        assertTrue(batch.effects().stream()
                .allMatch(each -> each instanceof Effect.RemoveTask remove && !remove.discard()));
        model.agents().onTaskRemoved(idOf(model, dirty), new AgentTasks.Removal.Uncommitted(List.of("a")));
        assertTrue(model.state().agents().list().proposed().isEmpty(), "nothing asks to discard it");
        model.agents().onTaskRemoved(idOf(model, clean), new AgentTasks.Removal.Removed());
        assertEquals(dirty, run(model).task().orElseThrow());
        var note = model.state().agents().list().note().orElseThrow();
        assertFalse(note.ok());
        assertTrue(note.text().contains("Removed 1 · kept 1 worktree"), note.text());
    }

    @Test
    void aWorktreeRemovedFromHerdrLeavesARowThatSaysSoAndCanGo() {
        AgentTask task = task();
        AppModel model = finished(task);
        long id = idOf(model, task);
        model.agents().onWorktreeGone(id);
        model.agents().onTabState(id, Tab.State.GONE, false);
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("its worktree was removed, its branch stays"));
        assertEquals(Status.DONE, run(model).status(), "its answer is as good as before");
        model.update(Command.DELETE);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        assertFalse(ScreensGoldenTest.frame(model, 80, 24).contains("Delete the worktree"), "it has none to tick");
        model.update(Command.MARK);
        assertInstanceOf(Effect.CleanTask.class, model.update(Command.OPEN));
        model.agents().onCleaned(id, Optional.empty());
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void removingATaskWhoseWorktreeIsGoneDoesNotSayItIsKept() {
        AgentTask task = task();
        AppModel model = finished(task);
        long id = idOf(model, task);
        model.agents().onWorktreeGone(id);
        model.agents().onTabState(id, Tab.State.GONE, false);
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        model.agents().onCleaned(id, Optional.empty());

        String said = model.state().agents().list().note().orElseThrow().text();
        assertFalse(said.contains("Worktree kept"), said);
    }

    @Test
    void theWorktreesOfTasksWithoutATabAreLookedForAgain() {
        AgentTask task = task();
        AppModel model = finished(task);
        long id = idOf(model, task);
        assertEquals(Map.of(), ((Effect.CheckAgents) model.update(Command.REFRESH)).worktrees(), "its tab is watched");
        model.agents().onTabState(id, Tab.State.GONE, false);
        assertEquals(Map.of(id, task.folder()), ((Effect.CheckAgents) model.update(Command.REFRESH)).worktrees());
        model.agents().onWorktreeGone(id);
        assertEquals(Map.of(), ((Effect.CheckAgents) model.update(Command.REFRESH)).worktrees());
    }

    /** A task whose pane was found again, its agent idle. */
    private static AgentTasks.Recovered live(AgentTask task, Tab tab) {
        return new AgentTasks.Recovered(task, true, tab, new Tab.Look(Tab.State.READY, false, 1));
    }

    private static AgentTask task() {
        return AgentTask.plan(
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                "",
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
    }

    private static long idOf(AppModel model, AgentTask task) {
        return model.state().agents().runs().stream()
                .filter(run -> run.task().equals(Optional.of(task)))
                .findFirst()
                .orElseThrow()
                .id();
    }

    @Test
    void aWorktreeThatInheritedItsTrustLaunchesWithoutAsking() {
        AppModel model = delegating();
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        var original = AgentFixtures.trusted();
        var seen =
                new Inspection(prepare.task().folder(), original.repository(), original.files(), true, List.of(), true);
        var launch = assertInstanceOf(Effect.LaunchTask.class, model.agents().onPrepared(prepare.id(), seen));
        assertEquals(prepare.task(), launch.task());
        assertEquals(
                AgentPopup.Showing.of(prepare.id()),
                model.state().agents().popup().orElseThrow());
        assertEquals(Effect.NONE, model.agents().onPrepared(prepare.id(), seen), "launched once");
    }

    @Test
    void tabSwitchesTheModeAndAReplyKeepsIts() {
        AppModel model = delegating();
        assertTrue(asking(model).write());
        model.update(Command.PREVIOUS_TAB);
        assertFalse(asking(model).write());
        assertEquals("Fix the build", asking(model).edit().text());
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("tab", "mode")));

        AppModel answered = answered();
        Effect.FindAgents find = (Effect.FindAgents) answered.update(Command.REPLY);
        answered.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        answered.update(Command.NEXT_TAB);
        assertFalse(asking(answered).write());
        assertFalse(AppView.hintsFor(answered.state()).contains(new KeyMap.Hint("tab", "mode")));
    }

    @Test
    void eachModeHasItsColour() {
        AppModel model = delegating();
        assertEquals(Optional.of(Theme.RGB.warning()), colourOf(model, "● Write"));
        model.update(Command.NEXT_TAB);
        assertEquals(Optional.of(Theme.RGB.success()), colourOf(model, "● Read-only"));
    }

    private static Optional<Color> colourOf(AppModel model, String text) {
        Buffer buffer =
                Frames.render(new AppView(Theme.RGB, "1.2.3", TestClock.FIXED).render(model.state(), 80, 24), 80, 24);
        for (int y = 0; y < buffer.height(); y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < buffer.width(); x++) {
                row.append(buffer.get(x, y).symbol());
            }
            int at = row.indexOf(text);
            if (at >= 0) {
                return buffer.get(at, y).style().fg();
            }
        }
        throw new AssertionError("Not on screen: " + text);
    }

    private static AgentPopup.Asking asking(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Asking.class, model.state().agents().popup().orElseThrow());
    }

    @Test
    void failedTaskCanBeForgottenWhenHerdrCannotCloseIt() {
        AppModel model = delegating();
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        var task = prepare.task();
        var original = AgentFixtures.trusted();
        model.agents()
                .onPrepared(
                        prepare.id(),
                        new Inspection(
                                task.folder(), original.repository(), original.files(), false, List.of(), false));
        model.update(Command.OPEN);
        model.agents().onAgentFolderTrusted(prepare.id(), Optional.empty());
        model.agents().onLaunched(prepare.id(), new Agents.Opened(TAB, task.session(), true));
        model.agents().onTabFailed(prepare.id(), "Unknown Herdr agent state");
        model.update(Command.SHOW_AGENTS);
        model.update(Command.DELETE);
        assertInstanceOf(Effect.CloseTab.class, model.update(Command.OPEN));
        assertInstanceOf(Effect.CleanTask.class, model.agents().onTabClosed(prepare.id(), Optional.of("unverified")));
        long reading = model.state().agents().list().checkId();
        model.agents().onCleaned(prepare.id(), Optional.empty());
        model.agents().recovered(reading, List.of(live(task, TAB)));
        assertTrue(model.state().agents().runs().isEmpty());
    }

    @Test
    void cancellingTheTrustOfANewWorktreeNeverLaunches() {
        AppModel model = delegating();
        String rendered = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(rendered.contains("No sandbox · a new worktree and branch"), rendered);
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        var task = prepare.task();
        var original = AgentFixtures.trusted();
        model.agents()
                .onPrepared(
                        prepare.id(),
                        new Inspection(
                                task.folder(), original.repository(), original.files(), false, List.of(), false));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Write uses"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Effect.NONE, model.agents().onAgentFolderTrusted(prepare.id(), Optional.empty()));
        assertFalse(run(model).running());
    }

    @Test
    void delegationIncludesThePullNumber() {
        AppModel model = overview();
        model.update(Command.NEXT_TAB);
        model.update(Command.OPEN);
        var asked = assertInstanceOf(Effect.Batch.class, model.update(Command.AGENT));
        var find = assertInstanceOf(Effect.FindAgents.class, asked.effects().getFirst());
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), true));
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        type(model, "Fix the build");
        var prepare = assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
        assertEquals("PR #42", prepare.task().context());
        assertTrue(run(model).question().contains("PR #42"));
    }

    @Test
    void tAfterATabThatNeverOpenedDoesNotSayItIsOpening() {
        AppModel model = overview();
        Effect.TabAgent ask = asked(model, "How is it built?");
        model.agents().onTabFailed(ask.runId(), "Herdr refused: no server");

        assertEquals(Effect.NONE, model.update(Command.DRAFT));
        assertEquals(Optional.of(AgentModel.NOT_CONTINUABLE), note(model));
    }

    /** Three tasks found again together, {@code working} or idle. */
    private static AppModel threeFoundAgain(boolean working) {
        AppModel model = overview();
        var check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        List<AgentTasks.Recovered> saved = new ArrayList<>();
        for (int i = 1; i <= 3; i++) {
            Tab tab = new Tab("w" + i + ":p1", "term_" + i, "luna-" + i);
            saved.add(new AgentTasks.Recovered(task(), true, tab, new Tab.Look(Tab.State.READY, working, 1)));
        }
        model.agents().recovered(check.requestId(), saved);
        return model;
    }

    /** The record of a question asked {@code ago} seconds before now, which took 10 seconds once it ended. */
    private static Conversation timed(String question, Ending ending, int ago) {
        Instant asked = TestClock.NOW.minusSeconds(ago);
        return record(new Turn(
                question,
                "Said",
                ending,
                Optional.empty(),
                "",
                Optional.of(asked),
                ending == Ending.ANSWERING ? Optional.empty() : Optional.of(asked.plusSeconds(10))));
    }

    private static List<String> states(AppModel model) {
        return model.state().agents().runs().stream()
                .map(run -> AgentView.agentState(run, TestClock.NOW))
                .toList();
    }

    @Test
    void workingTasksFoundAgainCountFromTheirOwnQuestions() {
        AppModel model = threeFoundAgain(true);
        assertEquals(List.of("⋯ Working", "⋯ Working", "⋯ Working"), states(model));

        int ago = 90;
        for (AgentQuestion each : model.state().agents().runs()) {
            model.agents().onAgentRecorded(each.id(), timed("Fix it", Ending.ANSWERING, ago));
            ago -= 30;
        }
        assertEquals(List.of("⋯ Working · 1:30", "⋯ Working · 1:00", "⋯ Working · 0:30"), states(model));
    }

    @Test
    void finishedTasksFoundAgainSayWhenTheyReallyEnded() {
        AppModel model = threeFoundAgain(false);
        assertEquals(List.of("✓ Answered", "✓ Answered", "✓ Answered"), states(model));

        AgentQuestion first = model.state().agents().runs().getFirst();
        model.agents().onAgentRecorded(first.id(), timed("Fix it", Ending.DONE, 90));
        first = model.state().agents().runs().getFirst();
        assertEquals("✓ Answered in 0:10", states(model).getFirst());
        assertEquals(Optional.of(TestClock.NOW.minusSeconds(80)), first.ended());
    }

    @Test
    void aFollowUpFoundInTheRecordCountsFromItself() {
        AppModel model = threeFoundAgain(true);
        long id = run(model).id();
        Turn before = timed("Fix it", Ending.DONE, 300).turns().getFirst();
        Turn next = timed("Now the tests", Ending.ANSWERING, 20).turns().getFirst();
        model.agents().onAgentRecorded(id, record(before, next));
        assertEquals("⋯ Working · 0:20", states(model).getLast());
        // Typed in the tab while gh-luna watches
        Turn typed = timed("And the docs", Ending.ANSWERING, 5).turns().getFirst();
        model.agents().onAgentRecorded(id, record(before, next, typed));
        assertEquals("⋯ Working · 0:05", states(model).getLast());
    }

    @Test
    void aRecordWithoutTimesInventsNoneForATaskFoundAgain() {
        AppModel model = threeFoundAgain(false);
        long id = run(model).id();
        Conversation untimed = record(turn("Fix it", "Fixed", Ending.DONE));
        model.agents().onAgentRecorded(id, untimed);
        model.agents().onAgentRecorded(id, untimed);
        assertEquals("✓ Answered", states(model).getLast());
        assertEquals(Optional.empty(), run(model).ended());

        // What gh-luna sees itself has a time all the same
        model.agents()
                .onAgentRecorded(id, record(turn("Fix it", "Fixed", Ending.DONE), turn("More", "", Ending.ANSWERING)));
        assertEquals("⋯ Working · 0:00", states(model).getLast());
    }

    /** The agents screen, with {@code task} found again there, its agent idle; its id. */
    private static long foundAgain(AppModel model, AgentTask task) {
        Effect.CheckAgents check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        model.agents().recovered(check.requestId(), List.of(live(task, TAB)));
        return idOf(model, task);
    }

    @Test
    void refreshDuringThreadDiscoveryKeepsOneWatchForThePane() throws IOException {
        AppModel model = overview();
        var ask = assertInstanceOf(Effect.TabAgent.class, askedCodex(model, true, "agent-codex-tab-80x24.txt"));
        Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.of("first"), Optional.empty(), true);
        model.agents().onTabOpened(ask.runId(), new Agents.Opened(pending, "launch", false));
        model.update(Command.CLOSE_OVERLAY);
        var check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        var task = AgentTask.plan(
                PullFixtures.GH_LUNA,
                ask.folder(),
                AgentKind.CODEX,
                "",
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
        Tab shown = new Tab("w1:p4", "term_1", "luna-1", Optional.of("updated"), Optional.of("thread"));
        var saved = new AgentTasks.Recovered(task, false, shown, new Tab.Look(Tab.State.READY, false, 1));
        model.agents().recovered(check.requestId(), List.of(saved));
        assertEquals(1, model.state().agents().runs().size());
        assertEquals(ask.runId(), run(model).id());
    }

    @Test
    void aPendingCodexTabFoundAgainStaysOneRowAndSendsNothing() {
        AgentTask task = AgentTask.plan(
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CODEX,
                "Issue #7",
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
        for (boolean write : List.of(true, false)) {
            for (Optional<String> resumed : List.of(Optional.<String>empty(), Optional.of("thread"))) {
                AppModel model = overview();
                Tab pending = new Tab("w1:p4", "term_1", "luna-1", Optional.of("first"), resumed, true);
                Tab shown = new Tab("w1:p4", "term_1", "luna-1", Optional.of("updated"), Optional.of("thread"));
                var waiting = new AgentTasks.Recovered(task, write, pending, new Tab.Look(Tab.State.BLOCKED, false, 1));
                var ready = new AgentTasks.Recovered(task, write, shown, new Tab.Look(Tab.State.READY, false, 2));
                var check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
                var watch = Effects.find(
                        model.agents().recovered(check.requestId(), List.of(waiting)), Effect.TabAgent.class);
                assertEquals(resumed, watch.session(), "the id of the launch is no thread");
                assertEquals(Optional.of(pending), watch.tab());
                assertTrue(watch.message().isEmpty());
                assertEquals(Status.NEEDS_YOU, run(model).status());

                // Before the watch binds the thread, Herdr may list the tab as pending or as bound already
                model.agents().recovered(check.requestId(), List.of(waiting));
                model.agents().recovered(check.requestId(), List.of(ready));
                assertEquals(1, model.state().agents().runs().size());

                model.agents().onTabOpened(watch.runId(), new Agents.Opened(shown, "thread", false));
                model.agents().onTabState(watch.runId(), Tab.State.READY, false);
                // A listing made before that comes late
                model.agents().recovered(check.requestId(), List.of(waiting));
                assertEquals(1, model.state().agents().runs().size());
                assertEquals(watch.runId(), run(model).id());
                assertEquals(Optional.of("thread"), run(model).session());
                assertEquals(Status.DONE, run(model).status());
            }
        }
    }

    @Test
    void agentsReattachesToACopilotWriteTaskOnceWithoutSendingAnotherPrompt() {
        AppModel model = overview();
        AgentTask task = AgentTask.plan(
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.COPILOT,
                "Issue #7",
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
        var saved = new AgentTasks.Recovered(task, true, TAB, new Tab.Look(Tab.State.BLOCKED, false, 1));
        var check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        var watch = Effects.find(model.agents().recovered(check.requestId(), List.of(saved)), Effect.TabAgent.class);
        assertEquals(AgentKind.COPILOT, watch.kind());
        assertEquals(Optional.of(task.session()), watch.session());
        assertEquals(Optional.of(TAB), watch.tab());
        assertEquals(task.folder(), watch.folder());
        assertTrue(watch.message().isEmpty());
        assertEquals(Status.NEEDS_YOU, run(model).status());
        assertEquals(Optional.of(task), run(model).task());
        assertEquals(Optional.of(run(model)), model.state().agents().selected());

        var refresh = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH));
        model.agents().recovered(refresh.requestId(), List.of(saved));
        assertEquals(List.of(run(model)), model.state().agents().runs());
        assertEquals(watch.runId(), run(model).id());
    }

    @Test
    void readOnlyRecoveryTracksHerdrWithoutATranscriptAndNeverResends() {
        AppModel model = overview();
        var check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        AgentTask task = task();
        var saved = new AgentTasks.Recovered(task, false, TAB, new Tab.Look(Tab.State.READY, true, 1));
        var watch = Effects.find(model.agents().recovered(check.requestId(), List.of(saved)), Effect.TabAgent.class);
        assertTrue(watch.message().isEmpty());
        assertEquals(task.source(), watch.folder());
        assertTrue(run(model).task().isEmpty());
        assertTrue(run(model).steerable());
        assertEquals(Effect.NONE, model.agents().recovered(check.requestId(), List.of(saved)));
        assertEquals(1, model.state().agents().runs().size());
        model.agents().onTabState(watch.runId(), Tab.State.BLOCKED, false);
        assertEquals(Status.NEEDS_YOU, run(model).status());
        model.agents().onTabState(watch.runId(), Tab.State.READY, false);
        assertEquals(Status.DONE, run(model).status());
        model.agents().onTabState(watch.runId(), Tab.State.READY, true);
        assertTrue(run(model).steerable());
    }

    @Test
    void aTaskFinishedBeforeThisSessionIsNotAnnouncedAsNews() {
        AppModel model = overview();
        long id = foundAgain(model, task());
        model.update(Command.CLOSE_OVERLAY);

        Conversation old = record(turn("Fix it", "Fixed", Ending.DONE));
        model.agents().onAgentRecorded(id, old);
        assertEquals("Fixed", run(model).answer());
        assertTrue(model.state().agents().reported().isEmpty());

        // What ends from now on is news
        Turn first = old.turns().getFirst();
        model.agents().onAgentRecorded(id, record(first, turn("Test it", "", Ending.ANSWERING)));
        model.agents().onAgentRecorded(id, record(first, turn("Test it", "Tested", Ending.DONE)));
        assertEquals(id, model.state().agents().reported().orElseThrow().id());
    }

    @Test
    void aTaskHerdrLostForAMomentIsNoLongerFailedOnceItIsBack() {
        AppModel model = overview();
        AgentTask task = task();
        long id = foundAgain(model, task);
        model.agents().onTabFailed(id, "Herdr did not answer in time");
        assertEquals(Status.FAILED, run(model).status());
        model.agents().onTabOpened(id, new Agents.Opened(TAB, task.session(), true));
        assertEquals(Status.DONE, run(model).status());
        assertEquals("", run(model).message());

        Conversation working = record(turn("Fix it", "", Ending.ANSWERING));
        model.agents().onAgentRecorded(id, working);
        model.agents().onTabFailed(id, "Herdr did not answer in time");
        model.agents().onTabOpened(id, new Agents.Opened(TAB, task.session(), true));
        assertEquals(Status.WORKING, run(model).status());
    }

    @Test
    void gKeepsTheItemWhoseChangeRuns() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CLOSE);
        assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        foundAgain(model, task());

        assertEquals(Effect.NONE, model.update(Command.COPILOT));

        assertEquals(Screen.AGENTS, model.state().screen());
        assertTrue(model.state().open().work().issue().isPresent(), "its result still has a screen to show on");
        assertTrue(model.state().agents().list().note().orElseThrow().text().contains("Wait"));
    }

    @Test
    void gOnAWriteTaskOpensTheCloneNotItsWorktree() {
        AppModel model = overview();
        RepoRef elsewhere = new RepoRef("octocat", "elsewhere");
        Path source = CloneFixtures.ROOT.resolve("elsewhere");
        foundAgain(
                model,
                AgentTask.plan(
                        elsewhere,
                        source,
                        AgentKind.CLAUDE,
                        "",
                        new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees"))));

        model.update(Command.COPILOT);

        assertEquals(elsewhere, model.state().open().repo());
        assertEquals(Optional.of(source), model.state().open().path());
    }

    @Test
    void aTaskAboutTheRepositoryHasNoGapInItsTitle() {
        AppModel model = overview();
        AgentTask task = task();
        foundAgain(model, task);
        assertEquals("Write", run(model).question());
        String frame = ScreensGoldenTest.frame(model, 120, 24);
        assertTrue(frame.contains("Write · " + task.branch()), frame);
    }

    @Test
    void theHintNamesTheScreenEscGoesToFromTheActivityOfAnotherRepository() {
        AppModel model = overview();
        // The activity of the repository: over it, unlike the feed that is a home
        model.update(Command.WITHDRAW_REVIEW);
        assertEquals(Screen.FEED, model.state().screen());
        foundAgain(
                model,
                AgentTask.plan(
                        new RepoRef("octocat", "elsewhere"),
                        CloneFixtures.CLONE,
                        AgentKind.PI,
                        "",
                        new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees"))));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to feed")));
        model.update(Command.COPILOT);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());

        KeyMap.Hint esc = AppView.hintsFor(model.state()).stream()
                .filter(hint -> hint.key().equals("esc"))
                .findFirst()
                .orElseThrow();
        model.update(Command.CLOSE_OVERLAY);
        String reached = model.state().screen().name().toLowerCase(Locale.ROOT);
        assertEquals("back to " + reached, esc.label());
    }
}
