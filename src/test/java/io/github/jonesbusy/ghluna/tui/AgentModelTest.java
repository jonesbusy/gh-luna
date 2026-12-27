package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.editing;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.lookedUp;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.type;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.OpenRepo.Note;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The agent popup through the model: what each key does, and how the events of a run are matched. */
class AgentModelTest {

    private static AgentState agents(AppModel model) {
        return model.state().agents();
    }

    private static AgentPopup popup(AppModel model) {
        return agents(model).popup().orElseThrow();
    }

    private static AgentQuestion run(AppModel model, long id) {
        return agents(model).run(id).orElseThrow();
    }

    @Test
    void colonOnTheOverviewOfACloneLooksForTheAgentsOffTheScreensThread() {
        AppModel model = overview();

        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.AGENT));

        assertEquals(CloneFixtures.CLONE, find.folder());
        assertInstanceOf(AgentPopup.Looking.class, popup(model));
        assertEquals(KeyMap.agentLeaveHints("close"), AppView.hintsFor(model.state()));
    }

    @Test
    void withoutACloneItSaysToCloneFirstAndLooksForNothing() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();

        assertEquals(Effect.NONE, model.update(Command.AGENT));

        assertEquals(new AgentPopup.Refused(AgentModel.CLONE_FIRST), popup(model));
        assertTrue(AgentModel.CLONE_FIRST.contains("press c"));
    }

    @Test
    void outsideHerdrNothingStartsAndOOpensTheLink() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.refused(TerminalBackend.NEEDED));

        assertEquals(new AgentPopup.Refused(TerminalBackend.NEEDED), popup(model));
        assertEquals(new Effect.OpenUrl("https://herdr.dev"), model.update(Command.OPEN_BROWSER));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
        assertTrue(agents(model).runs().isEmpty());
    }

    @Test
    void elsewhereColonOnlySaysThereIsNothingToAskAbout() {
        AppModel model = overview();
        model.update(Command.TAB_PULLS);

        assertEquals(Effect.NONE, model.update(Command.AGENT));

        assertEquals(new AgentPopup.Refused(AgentModel.NOTHING_TO_ASK), popup(model));
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void anUntrustedFolderIsAskedAboutAndEscStartsNothing() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.firstTime(), false));
        assertInstanceOf(AgentPopup.Trusting.class, popup(model));
        assertEquals(KeyMap.AGENT_TRUST_HINTS, AppView.hintsFor(model.state()));

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));

        assertTrue(agents(model).popup().isEmpty());
        assertTrue(agents(model).runs().isEmpty());
    }

    @Test
    void enterTrustsTheFolderAsTheUserWasShownIt() {
        AppModel model = overview();
        AgentTrust.Inspection shown = AgentFixtures.firstTime();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, shown, false));

        Effect.TrustAgentFolder trust = assertInstanceOf(Effect.TrustAgentFolder.class, model.update(Command.OPEN));
        assertSame(shown, trust.seen(), "the inspection shown, never a fresh one");
        assertTrue(((AgentPopup.Trusting) popup(model)).saving());
        assertEquals(Effect.NONE, model.update(Command.OPEN), "Enter twice trusts once");

        model.agents().onAgentFolderTrusted(trust.requestId(), Optional.empty());
        assertInstanceOf(AgentPopup.Choosing.class, popup(model));
        model.update(Command.OPEN);
        AgentPopup.Asking asking = assertInstanceOf(AgentPopup.Asking.class, popup(model));
        assertEquals(AgentKind.CLAUDE, asking.kind());
        assertTrue(asking.note().isEmpty());
    }

    @Test
    void aTrustThatCannotBeSavedStillCountsAndSaysSo() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(List.of(AgentKind.PI), AgentFixtures.firstTime(), false));
        Effect.TrustAgentFolder trust = (Effect.TrustAgentFolder) model.update(Command.OPEN);

        model.agents().onAgentFolderTrusted(trust.requestId(), Optional.of("Read-only file system"));

        AgentPopup.Asking asking = assertInstanceOf(AgentPopup.Asking.class, popup(model));
        assertTrue(
                asking.note().orElseThrow().contains("this session only"),
                asking.note().toString());
        assertTrue(asking.note().orElseThrow().contains("Read-only file system"));
    }

    @Test
    void aFolderRefusedForItsGitConfigCannotRunAnAgentAndSaysWhy() {
        AppModel model = overview();
        String why = "Git not run: this folder's own git config can run a program (core.sshcommand). No agent runs"
                + " where git may not";
        lookedUp(model, AgentLookup.refused(why));

        assertEquals(new AgentPopup.Refused(why), popup(model));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void aLateLookupIsDropped() {
        AppModel model = overview();
        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.AGENT);
        model.update(Command.CLOSE_OVERLAY);

        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));

        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void ctrlSSendsTheQuestionAtOnce() {
        AppModel model = overview();
        editing(model, List.of(AgentKind.CLAUDE));
        assertTrue(agents(model).writing());

        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertEquals(Optional.of("Type a question first"), ((AgentPopup.Asking) popup(model)).note());

        type(model, "How are: errors mapped?");
        Effect.AskAgent ask = assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE));
        assertEquals(AgentKind.CLAUDE, ask.kind());
        assertEquals(CloneFixtures.CLONE, ask.folder());
        assertTrue(ask.prompt().contains("How are: errors mapped?"));
        assertTrue(ask.prompt().contains("octocat/gh-luna"));
        assertEquals(AgentQuestion.Status.STARTING, run(model, ask.runId()).status());
        assertEquals(AgentPopup.Showing.of(ask.runId()), popup(model));
    }

    @Test
    void escOnATypedQuestionAsksBeforeDroppingIt() {
        AppModel model = overview();
        editing(model, List.of(AgentKind.CLAUDE));
        type(model, "Why?");

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((AgentPopup.Asking) popup(model)).discarding());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void theAgentChosenIsKeptForTheSession() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        assertEquals(0, ((AgentPopup.Choosing) popup(model)).cursor());
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(AgentKind.OPENCODE, ((AgentPopup.Asking) popup(model)).kind());
        Effect.AskAgent first = AgentFixtures.asked(model, "One?");
        assertEquals(AgentKind.OPENCODE, first.kind());
        model.agents().onAgentEvents(first.runId(), List.of(new AgentEvent.Done()));

        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.FORK));
        assertEquals(CloneFixtures.CLONE, find.folder());
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));

        AgentPopup.Choosing again = assertInstanceOf(AgentPopup.Choosing.class, popup(model));
        assertEquals(AgentKind.OPENCODE, again.choices().get(again.cursor()));
        model.update(Command.OPEN);
        assertEquals(AgentKind.OPENCODE, ((AgentPopup.Asking) popup(model)).kind());
    }

    @Test
    void aloneAnAgentIsNotChosen() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(List.of(AgentKind.PI), AgentFixtures.trusted(), false));

        assertEquals(
                AgentKind.PI,
                assertInstanceOf(AgentPopup.Asking.class, popup(model)).kind());
        assertEquals(KeyMap.agentEditHints(false, false, "ask"), AppView.hintsFor(model.state()));
    }

    @Test
    void escOnTheAgentsStartsNothing() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        assertEquals(KeyMap.AGENT_CHOOSE_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.MOVE_DOWN);

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));

        assertTrue(agents(model).popup().isEmpty());
        assertTrue(agents(model).runs().isEmpty());
        assertTrue(agents(model).chosen().isEmpty(), "only Enter chooses");
    }

    @Test
    void tabChangesNothingWhereOnlyReadOnlyIsOffered() {
        AppModel model = overview();
        editing(model, AgentFixtures.ALL);
        type(model, "Why?");
        AgentPopup before = popup(model);

        model.update(Command.NEXT_TAB);
        model.update(Command.PREVIOUS_TAB);

        assertEquals(before, popup(model));
    }

    @Test
    void escOnTheQuestionGoesBackToTheAgentsAndKeepsTheText() {
        AppModel model = overview();
        editing(model, AgentFixtures.ALL);
        type(model, "Why?");
        assertEquals(KeyMap.agentEditHints(true, false, "ask"), AppView.hintsFor(model.state()));

        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.END);
        model.update(Command.OPEN);
        AgentPopup.Asking asking = assertInstanceOf(AgentPopup.Asking.class, popup(model));
        assertEquals(AgentKind.PI, asking.kind());
        assertEquals("Why?", asking.edit().text());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(2, ((AgentPopup.Choosing) popup(model)).cursor(), "on the agent the question was for");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(((AgentPopup.Choosing) popup(model)).discarding(), "a question typed is not dropped at once");
        model.update(Command.MOVE_UP);
        assertFalse(((AgentPopup.Choosing) popup(model)).discarding());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
    }

    @Test
    void theAnswerArrivesWithWhatTheAgentDoes() {
        AppModel model = overview();
        long id = askedClaude(model, "What does pom.xml build?").runId();

        model.agents()
                .onAgentEvents(
                        id, List.of(new AgentEvent.SessionStarted("s1"), new AgentEvent.ToolUsed("Read", "pom.xml")));
        assertEquals(AgentQuestion.Status.WORKING, run(model, id).status());
        assertEquals("reading pom.xml", run(model, id).doing());

        model.agents()
                .onAgentEvents(
                        id, List.of(new AgentEvent.TextAdded("A **native** "), new AgentEvent.TextAdded("app.")));
        assertEquals("A **native** app.", run(model, id).answer());
        assertEquals("", run(model, id).doing(), "writing, no longer reading");
        assertEquals(KeyMap.AGENT_RUNNING_HINTS, AppView.hintsFor(model.state()));
    }

    @Test
    void whatTheAgentSaysIsCleanedBeforeItIsDrawn() {
        AppModel model = overview();
        long id = askedClaude(model, "Colours?").runId();

        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.ToolUsed("Read\u001b]0;owned\u0007", "pom\u009b.xml"),
                                new AgentEvent.TextAdded("red \u001b[31mtext‮")));
        model.agents().onAgentEvents(id, List.of(new AgentEvent.Failed(AgentEvent.Reason.OTHER, "bad\u001b[2J news")));

        AgentQuestion run = run(model, id);
        assertFalse(run.answer().chars().anyMatch(c -> TerminalText.unsafe((char) c)), run.answer());
        assertFalse(run.message().chars().anyMatch(c -> TerminalText.unsafe((char) c)), run.message());
        assertFalse(run.summary(TestClock.NOW).chars().anyMatch(c -> TerminalText.unsafe((char) c)));
        assertFalse(AgentQuestion.doing(new AgentEvent.ToolUsed("Read\u0007", "a\u001bb"))
                .chars()
                .anyMatch(c -> TerminalText.unsafe((char) c)));
    }

    @Test
    void escClosesThePopupAndTheRunGoesOnWhateverTheScreen() {
        AppModel model = overview();
        long id = askedClaude(model, "Explain the build").runId();

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(agents(model).popup().isEmpty());
        assertTrue(agents(model).reported().isEmpty(), "a run that goes is counted in the status bar, not announced");

        model.update(Command.SHOW_DASHBOARD);
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("Maven."), new AgentEvent.Done()));

        AgentQuestion ended = run(model, id);
        assertEquals(AgentQuestion.Status.DONE, ended.status());
        assertEquals("Maven.", ended.answer());
        assertTrue(agents(model).reported().orElseThrow().summary(TestClock.NOW).contains("answered"));

        // ; on the dashboard opens the agents screen on it, and Enter reads it; it is no longer announced
        model.update(Command.SHOW_AGENTS);
        assertEquals(AppState.Screen.AGENTS, model.state().screen());
        assertTrue(agents(model).reported().isEmpty());
        model.update(Command.OPEN);
        assertEquals(id, ((AgentPopup.Showing) popup(model)).runId());
        assertEquals(KeyMap.agentEndedHints(false, false, false, true), AppView.hintsFor(model.state()));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.AGENTS, model.state().screen(), "Esc on the answer comes back to the list");
    }

    @Test
    void anAnswerThatEndsWhileOnScreenIsSeen() {
        AppModel model = overview();
        long id = askedClaude(model, "Q").runId();

        model.agents().onAgentEvents(id, List.of(new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);

        assertTrue(run(model, id).seen());
        assertTrue(agents(model).reported().isEmpty());
    }

    @Test
    void xStopsTheRunKeepsWhatCameAndALateEventChangesNothing() {
        AppModel model = overview();
        long id = askedClaude(model, "Long one").runId();
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("First part.")));

        assertEquals(new Effect.StopAgent(id), model.update(Command.CLOSE));
        assertEquals(AgentQuestion.Status.STOPPED, run(model, id).status());

        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.TextAdded(" More."),
                                new AgentEvent.Failed(AgentEvent.Reason.STOPPED, "Claude Code was stopped")));
        model.agents().onAgentNotStarted(id, "too late");

        AgentQuestion stopped = run(model, id);
        assertEquals(AgentQuestion.Status.STOPPED, stopped.status());
        assertEquals("First part.", stopped.answer());
        assertEquals(Effect.NONE, model.update(Command.CLOSE), "x again does nothing");
        assertEquals(new Effect.Copy("First part.", "the answer"), model.update(Command.COPY_SHA));
    }

    @Test
    void aStopPressedBeforeTheAgentStartedStillAsksForTheStop() {
        AppModel model = overview();
        long id = askedClaude(model, "Quick").runId();
        assertEquals(AgentQuestion.Status.STARTING, run(model, id).status());

        assertEquals(new Effect.StopAgent(id), model.update(Command.CLOSE));
        assertEquals(AgentQuestion.Status.STOPPED, run(model, id).status());
    }

    @Test
    void aNewQuestionKeepsTheAnswersBefore() {
        AppModel model = overview();
        long first = askedClaude(model, "First").runId();
        model.agents().onAgentEvents(first, List.of(new AgentEvent.TextAdded("One."), new AgentEvent.Done()));
        model.update(Command.FORK);
        AgentPopup.Looking looking = (AgentPopup.Looking) popup(model);
        model.agents()
                .onAgentsFound(
                        looking.requestId(),
                        AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), false));
        long second = AgentFixtures.asked(model, "Second").runId();

        model.agents().onAgentEvents(first, List.of(new AgentEvent.TextAdded("stale")));

        assertEquals("One.", run(model, first).answer(), "the ended run kept its answer, and takes nothing more");
        assertEquals("", run(model, second).answer());
        assertEquals(second, agents(model).runs().getLast().id());
    }

    @Test
    void fourQuestionsAtATimeAndNoQueue() {
        AppModel model = overview();
        for (int count = 0; count < AgentState.MAX_RUNNING; count++) {
            askedClaude(model, "Running " + count);
            model.update(Command.CLOSE_OVERLAY);
        }

        assertEquals(Effect.NONE, model.update(Command.AGENT));

        assertEquals(new AgentPopup.Refused(AgentModel.TOO_MANY), popup(model));
        assertEquals(AgentState.MAX_RUNNING, agents(model).runs().size(), "nothing queued");
    }

    @Test
    void aRunThatCannotStartSaysWhyWhereTheAnswerWouldBe() {
        AppModel model = overview();
        long id = askedClaude(model, "Q").runId();

        model.agents().onAgentNotStarted(id, "Agent files changed since you trusted this folder: .mcp.json");

        AgentQuestion failed = run(model, id);
        assertEquals(AgentQuestion.Status.FAILED, failed.status());
        assertTrue(failed.message().contains(".mcp.json"));
    }

    @Test
    void yCopiesTheAnswerAndTheNoteShowsInThePopup() {
        AppModel model = overview();
        long id = askedClaude(model, "Q").runId();
        assertEquals(Effect.NONE, model.update(Command.COPY_SHA));
        assertEquals(Optional.of("Nothing to copy yet"), ((AgentPopup.Showing) popup(model)).note());

        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("\n# Answer\n\nText.\n")));
        Effect.Copy copy = assertInstanceOf(Effect.Copy.class, model.update(Command.COPY_SHA));
        assertEquals("# Answer\n\nText.", copy.text());

        model.onCopied(new Note(true, "Copied the answer"));
        assertEquals(Optional.of("Copied the answer"), ((AgentPopup.Showing) popup(model)).note());
    }

    @Test
    void theAnswerScrollsAndFollowsItsEndUntilMovedUp() {
        AppModel model = overview();
        long id = askedClaude(model, "Long").runId();
        StringBuilder text = new StringBuilder();
        for (int line = 1; line <= 60; line++) {
            text.append("Line ").append(line).append("\n\n");
        }
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded(text.toString())));
        assertTrue(((AgentPopup.Showing) popup(model)).following());

        model.update(Command.MOVE_UP, 10, 80, 24);
        AgentPopup.Showing moved = (AgentPopup.Showing) popup(model);
        assertFalse(moved.following());
        model.update(Command.END, 10, 80, 24);
        assertTrue(((AgentPopup.Showing) popup(model)).following());
        model.update(Command.HOME, 10, 80, 24);
        assertEquals(0, ((AgentPopup.Showing) popup(model)).scroll());
    }

    @Test
    void colonTypesAColonInTheQuestionAndQIsText() {
        AppModel model = overview();
        editing(model, List.of(AgentKind.CLAUDE));

        model.update(new Action.Type(':'));
        model.update(new Action.Paste("q\nnext"));

        assertEquals(":q\nnext", ((AgentPopup.Asking) popup(model)).edit().text());
        assertFalse(model.state().quitAsked());
    }

    @Test
    void theTimeSpentMovesWithTheClock() {
        AgentFixtures.MovingClock clock = new AgentFixtures.MovingClock(TestClock.NOW);
        AppModel model = overview(clock);
        long id = askedClaude(model, "Q").runId();
        clock.advance(Duration.ofSeconds(72));
        model.agents().onAgentEvents(id, List.of(new AgentEvent.Done()));

        assertEquals(Duration.ofSeconds(72), run(model, id).elapsed(TestClock.NOW.plusSeconds(500)));
        assertEquals("1:12", AgentQuestion.clock(run(model, id).elapsed(clock.instant())));
    }

    @Test
    void theStatusBarOfEveryScreenCountsTheRunsThatGo() {
        AppModel model = overview();
        askedClaude(model, "Q");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_DASHBOARD);

        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("⋯ 1 agent"), frame);
        assertFalse(frame.contains("is answering"), "no row above the status bar while it only runs");
    }
}
