package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The agents screen through the model: several runs, their confirmations, the cursor, and the way back. */
class AgentsScreenTest {

    private static AgentState agents(AppModel model) {
        return model.state().agents();
    }

    private static AgentQuestion run(AppModel model, long id) {
        return agents(model).run(id).orElseThrow();
    }

    /** A question asked on the overview, its popup closed so the next one can be asked. */
    private static long asked(AppModel model, String question) {
        long id = askedClaude(model, question).runId();
        model.update(Command.CLOSE_OVERLAY);
        return id;
    }

    private static long selected(AppModel model) {
        return agents(model).selected().orElseThrow().id();
    }

    /** The agents screen opened with ; and the check of the backend answered: one can start. */
    private static void shown(AppModel model) {
        Effect.CheckAgents check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        model.agents().onAgentsChecked(check.requestId(), Optional.empty());
    }

    @Test
    void severalRunsWhoseEventsMixEachKeepTheirOwnAnswer() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        long three = asked(model, "Three?");

        model.agents().onAgentEvents(two, List.of(new AgentEvent.TextAdded("B1 ")));
        model.agents().onAgentEvents(one, List.of(new AgentEvent.TextAdded("A1 ")));
        model.agents().onAgentEvents(three, List.of(new AgentEvent.TextAdded("C1"), new AgentEvent.Done()));
        model.agents().onAgentEvents(two, List.of(new AgentEvent.TextAdded("B2")));
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Failed(AgentEvent.Reason.OTHER, "overloaded")));

        assertEquals("A1 ", run(model, one).answer());
        assertEquals(AgentQuestion.Status.FAILED, run(model, one).status());
        assertEquals("B1 B2", run(model, two).answer());
        assertEquals(AgentQuestion.Status.WORKING, run(model, two).status());
        assertEquals("C1", run(model, three).answer());
        assertEquals(AgentQuestion.Status.DONE, run(model, three).status());
        assertEquals(1, agents(model).running());
        assertEquals(2, agents(model).unseen(), "two ended unseen: the newest is announced");
        assertEquals(three, agents(model).reported().orElseThrow().id());
    }

    @Test
    void theRowsAreNewestFirstAndTheCursorStartsOnTheAnnouncedEnd() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        long three = asked(model, "Three?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        model.update(Command.SHOW_DASHBOARD);

        shown(model);

        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals(
                List.of(three, two, one),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        assertEquals(one, selected(model));
        assertTrue(run(model, one).seen(), "the list shows how it ended");
        assertTrue(agents(model).reported().isEmpty());
    }

    @Test
    void deletingAnAnswerLeavesOtherMarkedRunsOnTheAgentsScreen() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        model.agents().onAgentEvents(two, List.of(new AgentEvent.Done()));
        shown(model);
        model.update(Command.MARK_ALL);
        long keep = selected(model) == one ? two : one;
        model.update(Command.OPEN);
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertTrue(agents(model).popup().isEmpty());
        assertEquals(Set.of(keep), agents(model).list().marked());
        assertEquals(keep, selected(model));
        assertEquals(1, agents(model).runs().size());
    }

    @Test
    void xStopsTheRunTheConfirmationNamedWhateverTheCursorIsOnThen() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        long three = asked(model, "Three?");
        shown(model);
        model.update(Command.MOVE_DOWN);
        assertEquals(two, selected(model));

        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertEquals(
                Optional.of(new AgentList.Proposal(AgentList.Change.STOP, two)),
                agents(model).list().proposed());
        assertEquals(KeyMap.CANCEL_RUN_HINTS, AppView.hintsFor(model.state()));
        // A new run arrives at the top meanwhile: the confirmation still names the same run
        model.agents().onAgentEvents(three, List.of(new AgentEvent.TextAdded("still going")));

        assertEquals(new Effect.StopAgent(two), model.update(Command.OPEN));

        assertEquals(AgentQuestion.Status.STOPPED, run(model, two).status());
        assertTrue(run(model, one).running() && run(model, three).running(), "the others go on");
        assertEquals(two, selected(model));
    }

    @Test
    void escOnTheStopKeepsItRunning() {
        AppModel model = overview();
        long one = asked(model, "One?");
        shown(model);
        model.update(Command.CLOSE);

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(agents(model).list().proposed().isEmpty());
        assertTrue(run(model, one).running());
        assertEquals(Screen.AGENTS, model.state().screen());
    }

    @Test
    void aRunThatEndsWhileItsStopIsAskedHasNothingToStop() {
        AppModel model = overview();
        long one = asked(model, "One?");
        shown(model);
        model.update(Command.CLOSE);

        model.agents().onAgentEvents(one, List.of(new AgentEvent.TextAdded("All."), new AgentEvent.Done()));

        assertTrue(agents(model).list().proposed().isEmpty(), "the question no longer holds");
        assertTrue(agents(model).list().note().orElseThrow().text().contains("ended before it was stopped"));
        assertEquals(AgentQuestion.Status.DONE, run(model, one).status());
        assertEquals("All.", run(model, one).answer());
    }

    @Test
    void deleteRemovesAnEndedRunOnlyAndALateEventChangesNothing() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        shown(model);
        assertEquals(two, selected(model));
        model.update(Command.DELETE);
        assertTrue(agents(model).list().proposed().isEmpty(), "a run that goes is not removed");
        assertTrue(agents(model).list().note().orElseThrow().text().contains("x stops it first"));

        model.agents().onAgentEvents(two, List.of(new AgentEvent.Done()));
        model.update(Command.DELETE);
        assertEquals(Effect.NONE, model.update(Command.OPEN));

        assertTrue(agents(model).run(two).isEmpty());
        assertEquals(one, selected(model), "the cursor goes to the next run");
        model.agents().onAgentEvents(two, List.of(new AgentEvent.TextAdded("late"), new AgentEvent.Done()));
        model.agents().onAgentNotStarted(two, "late");
        assertEquals(
                List.of(one),
                agents(model).runs().stream().map(AgentQuestion::id).toList());
    }

    @Test
    void xOnAnEndedRunSaysWhyAndProposesNothing() {
        AppModel model = overview();
        long one = asked(model, "One?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        shown(model);

        assertEquals(Effect.NONE, model.update(Command.CLOSE));

        assertTrue(agents(model).list().proposed().isEmpty());
        assertTrue(agents(model).list().note().isPresent());
    }

    @Test
    void theCursorStaysOnItsRunThroughNewRunsTheFilterAndTheSort() {
        AppModel model = overview();
        long one = asked(model, "Build?");
        long two = asked(model, "Tests?");
        shown(model);
        model.update(Command.MOVE_DOWN);
        assertEquals(one, selected(model));

        // A new run from the overview lands on top
        model.update(Command.CLOSE_OVERLAY);
        long three = asked(model, "Docs?");
        model.update(Command.SHOW_AGENTS);
        assertEquals(
                List.of(three, two, one),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        assertEquals(one, selected(model));

        // A keyword that hides it puts the cursor on the first row kept, and clearing it comes back
        model.update(Command.START_FILTER);
        AgentFixtures.type(model, "tests");
        assertEquals(
                List.of(two),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        assertEquals(two, selected(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).list().filter().keyword().isEmpty());
        assertEquals(one, selected(model));

        // Oldest first moves the rows, not the cursor
        model.update(Command.SORT);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.OPEN);
        assertEquals(AgentSort.OLDEST, agents(model).list().sort());
        assertEquals(
                List.of(one, two, three),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        assertEquals(one, selected(model));
    }

    @Test
    void theFilterKnowsTheStatesTheAgentsAndTheRepository() {
        AppModel model = overview();
        long one = asked(model, "Build?");
        long two = asked(model, "Tests?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        shown(model);
        model.update(Command.START_FILTER);

        AgentFixtures.type(model, "is:done");
        assertEquals(
                List.of(one),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        AgentFixtures.type(model, "is:running agent:claude repo:gh-luna");
        assertEquals(
                List.of(two),
                agents(model).rows().stream().map(AgentQuestion::id).toList());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        AgentFixtures.type(model, "-is:question");
        assertTrue(agents(model).rows().isEmpty());
    }

    @Test
    void thoseThatNeedYouComeFirst() {
        RepoRef repo = new RepoRef("octocat", "gh-luna");
        Path folder = Path.of("/work/gh-luna");
        AgentQuestion old = AgentQuestion.asked(1, repo, folder, AgentKind.CLAUDE, "Old", TestClock.NOW);
        AgentQuestion waiting = new AgentQuestion(
                2,
                2,
                AgentQuestion.RunKind.QUESTION,
                repo,
                folder,
                AgentKind.PI,
                List.of(),
                Optional.empty(),
                "Waiting",
                TestClock.NOW,
                AgentQuestion.Status.NEEDS_YOU,
                "",
                "",
                Optional.empty(),
                "",
                false,
                Optional.empty());
        AgentQuestion recent = AgentQuestion.asked(3, repo, folder, AgentKind.OPENCODE, "Recent", TestClock.NOW);

        List<AgentQuestion> rows = AgentList.INITIAL.rows(List.of(old, waiting, recent));

        assertEquals(List.of(2L, 3L, 1L), rows.stream().map(AgentQuestion::id).toList());
        assertTrue(waiting.running(), "a run that waits for you still counts against the limit");
    }

    @Test
    void enterReadsTheAnswerWhileItIsWrittenAndEscComesBackToTheList() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        shown(model);
        model.update(Command.MOVE_DOWN);
        model.agents().onAgentEvents(one, List.of(new AgentEvent.TextAdded("So far")));

        model.update(Command.OPEN);
        assertEquals(one, ((AgentPopup.Showing) agents(model).popup().orElseThrow()).runId());
        assertEquals(KeyMap.AGENT_RUNNING_HINTS, AppView.hintsFor(model.state()));
        model.agents().onAgentEvents(two, List.of(new AgentEvent.Done()));
        assertFalse(run(model, two).running());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals(one, selected(model));
        assertTrue(run(model, two).seen(), "it ended while the list was on screen");
    }

    @Test
    void gGoesToTheRepositoryAndEscComesBackWithTheCursorInPlace() {
        AppModel model = overview();
        long one = asked(model, "One?");
        asked(model, "Two?");
        model.update(Command.SHOW_DASHBOARD);
        shown(model);
        model.update(Command.MOVE_DOWN);
        assertEquals(one, selected(model));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to dashboard")));

        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals("octocat/gh-luna", model.state().open().repo().fullName());
        assertTrue(
                AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to agents")),
                AppView.hintsFor(model.state()).toString());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals(one, selected(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void aRunThatEndedWhileGShowedItsRepositoryIsSeenOnceBackOnTheList() {
        AppModel model = overview();
        long one = asked(model, "One?");
        model.update(Command.SHOW_DASHBOARD);
        shown(model);
        model.update(Command.COPILOT);
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        assertEquals(one, agents(model).reported().orElseThrow().id());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertTrue(run(model, one).seen(), "the list shows how it ended");
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).reported().isEmpty(), "it is not announced again");
    }

    @Test
    void escGoesBackToTheRepositoryItWasOpenedFromAndNeverLoops() {
        AppModel model = overview();
        asked(model, "One?");
        model.update(Command.TAB_PULLS);
        shown(model);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(Section.PULLS, model.state().open().work().section(), "the tab it was on");

        // ; then g to the same repository, then ; again: Esc goes back once each, then home
        shown(model);
        model.update(Command.COPILOT);
        shown(model);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.DASHBOARD, model.state().screen());
    }

    @Test
    void escGoesBackToTheStartPageTabLeft() {
        AppModel model = overview();
        model.update(Command.SHOW_FEED);
        assertInstanceOf(Effect.CheckAgents.class, model.update(Command.NEXT_TAB));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to feed")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.FEED, model.state().screen());

        model.update(Command.SHOW_PICKER);
        assertInstanceOf(Effect.CheckAgents.class, model.update(Command.PREVIOUS_TAB));
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("esc", "back to repos")));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.PICKER, model.state().screen());
    }

    @Test
    void tabLeavesTheAgentsScreenOpenedOverARepositoryAndTheRunGoesOn() {
        for (Command tab : List.of(Command.NEXT_TAB, Command.PREVIOUS_TAB)) {
            AppModel model = overview();
            long id = asked(model, "One?");
            shown(model);
            model.update(tab);
            Screen reached = tab == Command.NEXT_TAB ? Screen.PICKER : Screen.FEED;
            assertEquals(reached, model.state().screen());
            assertEquals(reached, model.state().home());
            assertTrue(run(model, id).running());

            // Back on it from there, Esc goes to that page and no longer to the repository
            model.update(tab == Command.NEXT_TAB ? Command.PREVIOUS_TAB : Command.NEXT_TAB);
            assertEquals(Screen.AGENTS, model.state().screen());
            model.update(Command.CLOSE_OVERLAY);
            assertEquals(reached, model.state().screen());
        }
    }

    @Test
    void tabStaysWhileTheHelpAConfirmationOrAnAnswerIsOpen() {
        AppModel model = overview();
        asked(model, "One?");
        shown(model);

        model.update(Command.CLOSE);
        assertTrue(agents(model).list().proposed().isPresent());
        staysOnTab(model);
        assertTrue(agents(model).list().proposed().isPresent());
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.TOGGLE_HELP);
        staysOnTab(model);
        assertTrue(model.state().helpVisible());
        model.update(Command.TOGGLE_HELP);

        model.update(Command.OPEN);
        staysOnTab(model);
        assertTrue(agents(model).popup().isPresent());
    }

    private static void staysOnTab(AppModel model) {
        for (Command tab : List.of(Command.NEXT_TAB, Command.PREVIOUS_TAB)) {
            assertEquals(Effect.NONE, model.update(tab));
            assertEquals(Screen.AGENTS, model.state().screen());
        }
    }

    @Test
    void colonOnTheOverviewAsksAnotherQuestionWhileOneRuns() {
        AppModel model = overview();
        asked(model, "One?");

        assertInstanceOf(Effect.FindAgents.class, model.update(Command.AGENT));
        assertInstanceOf(AgentPopup.Looking.class, agents(model).popup().orElseThrow());
    }

    @Test
    void colonOnTheAgentsScreenOnlyNamesTheKeyThatAsks() {
        AppModel model = overview();
        long one = asked(model, "One?");
        shown(model);

        assertEquals(Effect.NONE, model.update(Command.AGENT));

        assertTrue(agents(model).popup().isEmpty());
        assertEquals(
                AgentModel.ASK_WITH_N, agents(model).list().note().orElseThrow().text());
        assertEquals(one, selected(model));
    }

    private static void scanned(AppModel model, String... repos) {
        model.onLocals(
                model.state().picker().requestId(),
                Stream.of(repos).map(CloneFixtures::local).toList());
    }

    private static AgentPopup.Picking picking(AppModel model) {
        return assertInstanceOf(AgentPopup.Picking.class, agents(model).popup().orElseThrow());
    }

    @Test
    void nPicksACloneOnTheOneOfTheRunThenOffersWrite() {
        AppModel model = overview();
        long one = asked(model, "One?");
        model.update(Command.SHOW_DASHBOARD);
        scanned(model, "zed/last", "alpha/first");
        shown(model);

        assertEquals(Effect.NONE, model.update(Command.FORK));
        assertEquals(3, picking(model).choices().size());
        assertEquals(
                CloneFixtures.CLONE, picking(model).selected().orElseThrow().folder());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals(one, selected(model));

        model.update(Command.FORK);
        model.update(Command.HOME);
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.OPEN));
        assertEquals(CloneFixtures.local("alpha/first").path(), find.folder());
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        AgentPopup.Asking asking =
                assertInstanceOf(AgentPopup.Asking.class, agents(model).popup().orElseThrow());
        assertTrue(asking.switchable());
        assertFalse(asking.write());
    }

    @Test
    void nWorksOnAnEmptyListAndTheScanKeepsTheCursor() {
        AppModel model = overview();
        shown(model);
        assertTrue(AppView.hintsFor(model.state()).contains(new KeyMap.Hint("n", "new question")));

        model.update(Command.FORK);
        assertFalse(picking(model).scanned());
        assertEquals(
                CloneFixtures.CLONE, picking(model).selected().orElseThrow().folder());

        scanned(model, "alpha/first");
        assertTrue(picking(model).scanned());
        assertEquals(2, picking(model).choices().size());
        assertEquals(
                CloneFixtures.CLONE, picking(model).selected().orElseThrow().folder());
    }

    @Test
    void withoutACloneNothingCanBePicked() {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        scanned(model);
        shown(model);

        model.update(Command.FORK);

        assertTrue(picking(model).choices().isEmpty());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(KeyMap.agentLeaveHints("close"), AppView.hintsFor(model.state()));
    }

    @Test
    void nInAnAnswerOpenedAwayFromTheOverviewAsksAboutItsRepository() {
        AppModel model = overview();
        long one = asked(model, "One?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        model.update(Command.SHOW_DASHBOARD);
        shown(model);
        model.update(Command.OPEN);

        assertEquals(Effect.NONE, model.update(Command.AGENT));
        assertEquals(
                Optional.of(AgentModel.ASK_WITH_N),
                ((AgentPopup.Showing) agents(model).popup().orElseThrow()).note());
        Effect.FindAgents find = assertInstanceOf(Effect.FindAgents.class, model.update(Command.FORK));

        assertEquals(CloneFixtures.CLONE, find.folder());
        model.agents()
                .onAgentsFound(
                        find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        assertTrue(((AgentPopup.Asking) agents(model).popup().orElseThrow()).switchable(), "Write is offered");
    }

    @Test
    void theLimitIsCheckedAgainWhenTheQuestionIsSent() {
        AppModel model = overview();
        for (int count = 0; count < AgentState.MAX_RUNNING - 1; count++) {
            asked(model, "Q" + count);
        }
        AgentFixtures.editing(model, List.of(AgentKind.CLAUDE));
        AgentFixtures.type(model, "Fourth");
        assertInstanceOf(Effect.AskAgent.class, model.update(Command.SAVE), "the fourth may go");
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Effect.NONE, model.update(Command.AGENT));
        assertEquals(
                new AgentPopup.Refused(AgentModel.TOO_MANY),
                agents(model).popup().orElseThrow());
        assertTrue(AgentModel.TOO_MANY.contains("4") && AgentModel.TOO_MANY.contains(";"));
    }

    @Test
    void theListKeepsTwentyRunsAndSaysSoRatherThanDropAnAnswer() {
        AppModel model = overview();
        for (int count = 0; count < AgentState.MAX_KEPT; count++) {
            long id = asked(model, "Q" + count);
            model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("A" + count), new AgentEvent.Done()));
        }

        model.update(Command.AGENT);

        assertEquals(
                new AgentPopup.Refused(AgentModel.LIST_FULL),
                agents(model).popup().orElseThrow());
        assertEquals(AgentState.MAX_KEPT, agents(model).runs().size());
        // ; from the refusal goes to the list, where Delete makes room
        assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        assertEquals(Screen.AGENTS, model.state().screen());
    }

    @Test
    void outsideABackendTheScreenOpensListsTheRunsAndSaysWhy() {
        AppModel model = overview();
        long one = asked(model, "One?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.TextAdded("Kept."), new AgentEvent.Done()));
        Effect.CheckAgents first = (Effect.CheckAgents) model.update(Command.SHOW_AGENTS);
        model.update(Command.REFRESH);

        model.agents().onAgentsChecked(first.requestId(), Optional.empty());
        assertTrue(agents(model).list().unavailable().isEmpty(), "an older look is dropped");
        model.agents().onAgentsChecked(agents(model).list().checkId(), Optional.of(TerminalBackend.NEEDED));

        assertEquals(Optional.of(TerminalBackend.NEEDED), agents(model).list().unavailable());
        model.update(Command.OPEN);
        assertEquals(one, ((AgentPopup.Showing) agents(model).popup().orElseThrow()).runId());
    }

    @Test
    void semicolonWaitsBehindADialogAndIsTypedInAFilter() {
        AppModel model = overview();
        model.update(Command.TOGGLE_HELP);
        assertEquals(Effect.NONE, model.update(Command.SHOW_AGENTS));
        assertTrue(model.state().helpVisible());
        model.update(Command.TOGGLE_HELP);

        model.update(Command.TAB_PULLS);
        model.update(Command.START_FILTER);
        model.update(new Action.Type(';'));
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    /** A question asked on the overview, then pull request #42 of the same repository open with a comment not sent. */
    private static AppModel pullWithCommentNotSent() {
        AppModel model = overview();
        asked(model, "One?");
        model.update(Command.TAB_PULLS);
        model.onPullDetail(
                PullFixtures.openedPull(model.update(Command.OPEN)), PullFixtures.detail(PullFixtures.clean()));
        ReviewFlowTest.commentNotSent(model);
        assertEquals(1, pending(model));
        return model;
    }

    private static int pending(AppModel model) {
        return model.state()
                .open()
                .work()
                .pull()
                .map(pull -> pull.pending().size())
                .orElse(0);
    }

    @Test
    void escBackFromTheAgentsScreenKeepsTheCommentsNotSent() {
        AppModel model = pullWithCommentNotSent();
        shown(model);
        model.update(Command.CLOSE_OVERLAY);

        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(1, pending(model));
    }

    @Test
    void gAsksOnceBeforeDroppingTheCommentsOfAReviewNotSent() {
        AppModel model = pullWithCommentNotSent();
        shown(model);

        assertEquals(Effect.NONE, model.update(Command.COPILOT));
        assertEquals(Screen.AGENTS, model.state().screen(), "the first g only asks");
        assertEquals(1, pending(model));
        String note = agents(model).list().note().orElseThrow().text();
        assertEquals("g again drops 1 comment not sent on #42, Esc keeps it", note);
        assertTrue(note.length() <= 57, "whole at 60 columns, after its symbol");

        model.update(Command.COPILOT);
        assertEquals(Screen.REPOSITORY, model.state().screen(), "the second goes");
        assertTrue(model.state().open().work().pull().isEmpty());
    }

    @Test
    void anyOtherKeyAfterTheQuestionAsksAgain() {
        AppModel model = pullWithCommentNotSent();
        shown(model);
        model.update(Command.COPILOT);
        model.update(Command.MOVE_DOWN);
        assertTrue(agents(model).list().note().isEmpty());
        model.update(Command.COPILOT);
        assertEquals(Screen.AGENTS, model.state().screen(), "asked again");
        model.update(Command.SORT);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.COPILOT);
        assertEquals(Screen.AGENTS, model.state().screen(), "the sort menu reset it too");
        assertEquals(1, pending(model));

        // Esc after the question goes back to the pull request, the comment still there
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(1, pending(model));
    }

    @Test
    void aPopupThatCanHoldTextNotSentKeepsTheAgentsScreenAway() {
        AppModel review = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        review.update(Command.RESET);
        AgentFixtures.type(review, "Looks good");
        review.update(Command.SAVE, 10, 80, 24);
        assertTrue(review.state().detailPopup().isPresent());
        assertEquals(Effect.NONE, review.update(Command.SHOW_AGENTS));
        assertEquals(Effect.NONE, review.update(Command.AGENT));
        assertEquals(Screen.REPOSITORY, review.state().screen());

        AppModel issue = overview();
        issue.update(Command.TAB_ISSUES);
        issue.update(Command.FORK);
        AgentFixtures.type(issue, "A title");
        assertTrue(issue.state().repoPopup().isPresent());
        assertEquals(Effect.NONE, issue.update(Command.SHOW_AGENTS));
        assertEquals(Screen.REPOSITORY, issue.state().screen());
    }

    @Test
    void aPopupThatOnlyReadsStaysUnderTheAgentsScreen() {
        AppModel model = overview();
        model.update(Command.HISTORY);
        assertTrue(model.state().repoPopup().orElseThrow().readOnly());

        assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().repoPopup().isPresent(), "Esc comes back to it");
    }

    @Test
    void markAllRemovesOnlyTheFinishedRunsAfterConfirmation() {
        AppModel model = overview();
        long one = asked(model, "One?");
        long two = asked(model, "Two?");
        long three = asked(model, "Three?");
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        model.agents().onAgentEvents(two, List.of(new AgentEvent.Done()));
        shown(model);
        model.update(Command.MARK_ALL);
        model.update(Command.DELETE);
        assertTrue(agents(model).list().proposed().isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(3, agents(model).runs().size());
        model.update(Command.DELETE);
        model.agents().onAgentEvents(three, List.of(new AgentEvent.Done()));
        model.update(Command.OPEN);
        assertEquals(
                List.of(three),
                agents(model).runs().stream().map(AgentQuestion::id).toList());
    }

    @Test
    void cleanupHonoursTheFilterAndSpaceCanExcludeOneRun() {
        AppModel model = overview();
        long hidden = asked(model, "Hidden");
        long one = asked(model, "Keep one");
        long two = asked(model, "Keep two");
        for (long id : List.of(hidden, one, two)) {
            model.agents().onAgentEvents(id, List.of(new AgentEvent.Done()));
        }
        shown(model);
        model.update(Command.START_FILTER);
        AgentFixtures.type(model, "Keep");
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK_ALL);
        assertEquals(2, agents(model).list().marked().size());
        long keep = selected(model);
        model.update(Command.MARK);
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        assertTrue(agents(model).run(hidden).isPresent());
        assertTrue(agents(model).run(keep).isPresent());
        assertEquals(2, agents(model).runs().size());
    }
}
