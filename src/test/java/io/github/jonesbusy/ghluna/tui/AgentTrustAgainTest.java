package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.lookedUp;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.Agents;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.agent.UntrustedForAgentsException;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A folder whose trust no longer holds is asked about wherever an agent would start, and what waited then runs. */
class AgentTrustAgainTest {

    private static final AgentTrust.Inspection CHANGED = AgentFixtures.inspection(true, List.of(".mcp.json"), false);

    private static final TrustNeeded AGENTS = TrustNeeded.of(
                    new UntrustedForAgentsException(CHANGED, "Agent files changed since you trusted this folder"))
            .orElseThrow();

    private static final TrustNeeded GIT = TrustNeeded.of(
                    new UntrustedFolderException(CloneFixtures.CLONE, List.of("core.fsmonitor")))
            .orElseThrow();

    private static Object popup(AppModel model) {
        return model.state().agents().popup().orElse(null);
    }

    private static AgentQuestion run(AppModel model, long id) {
        return model.state().agents().run(id).orElseThrow();
    }

    /** Enter on the question, and the trust kept. */
    private static Effect trusted(AppModel model) {
        Effect.TrustAgentFolder trust = assertInstanceOf(Effect.TrustAgentFolder.class, model.update(Command.OPEN));
        assertEquals(CHANGED, trust.seen());
        return model.agents().onAgentFolderTrusted(trust.requestId(), Optional.empty());
    }

    /** A conversation in a tab, answered, its tab open. */
    private static Effect.TabAgent tabbed(AppModel model) {
        lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        AgentFixtures.type(model, "Why?");
        return assertInstanceOf(Effect.TabAgent.class, model.update(Command.SAVE));
    }

    @Test
    void aQuestionRefusedWhenItStartsIsAskedAboutThenGoes() {
        AppModel model = overview();
        Effect.AskAgent ask = askedClaude(model, "Why?");

        model.agents().onUntrusted(ask.runId(), AGENTS, ask);

        assertEquals(
                CHANGED,
                assertInstanceOf(AgentPopup.Trusting.class, popup(model)).seen());
        assertEquals(ask, trusted(model));
        assertEquals(AgentPopup.Showing.of(ask.runId()), popup(model));
        assertTrue(run(model, ask.runId()).running());
    }

    @Test
    void escLeavesTheRunFailedWithTheReason() {
        AppModel model = overview();
        Effect.AskAgent ask = askedClaude(model, "Why?");
        model.agents().onUntrusted(ask.runId(), AGENTS, ask);

        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));

        assertEquals(AgentQuestion.Status.FAILED, run(model, ask.runId()).status());
        assertEquals(AGENTS.message(), run(model, ask.runId()).failureReason());
        assertEquals(AgentPopup.Showing.of(ask.runId()), popup(model));
    }

    @Test
    void openingATabAgainAsksAndKeepsTheFocusWanted() {
        AppModel model = overview();
        long id = tabbed(model).runId();
        Tab tab = new Tab("w1:p4", "term_1", "luna-1");
        model.agents().onTabOpened(id, new Agents.Opened(tab, "s1", true));
        model.agents().onTabState(id, Tab.State.GONE, false);
        Effect.TabAgent focus = assertInstanceOf(Effect.TabAgent.class, model.update(Command.DRAFT));
        assertTrue(focus.focus());

        model.agents().onTabUntrusted(id, AGENTS, Optional.empty(), true);

        assertInstanceOf(AgentPopup.Trusting.class, popup(model));
        assertEquals(focus, trusted(model));
    }

    @Test
    void aMessageFromTheAgentsScreenAsksOverTheList() {
        AppModel model = overview();
        long id = tabbed(model).runId();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_AGENTS);

        model.agents().onTabUntrusted(id, AGENTS, Optional.of("Why?"), false);

        assertInstanceOf(AgentPopup.Trusting.class, popup(model));
        assertEquals(
                Optional.of("Why?"),
                assertInstanceOf(Effect.TabAgent.class, trusted(model)).message());
        assertEquals(null, popup(model), "back to the list");
    }

    @Test
    void awayFromTheRunNothingTakesTheKeysAndTheRunSaysWhy() {
        AppModel model = overview();
        Effect.AskAgent ask = askedClaude(model, "Why?");
        model.update(Command.CLOSE_OVERLAY);

        model.agents().onUntrusted(ask.runId(), AGENTS, ask);

        assertEquals(null, popup(model));
        assertEquals(AgentQuestion.Status.FAILED, run(model, ask.runId()).status());
    }

    @Test
    void aRunStoppedMeanwhileIsNotAskedAbout() {
        AppModel model = overview();
        Effect.AskAgent ask = askedClaude(model, "Why?");
        model.update(Command.CLOSE);

        model.agents().onUntrusted(ask.runId(), AGENTS, ask);

        assertInstanceOf(AgentPopup.Showing.class, popup(model));
        assertEquals(AgentQuestion.Status.STOPPED, run(model, ask.runId()).status());
    }

    @Test
    void theAgentsOwnInterfaceAsksToo() {
        AppModel model = overview();
        long id = askedClaude(model, "Why?").runId();
        model.agents().onAgentEvents(id, List.of(new AgentEvent.SessionStarted("s1"), new AgentEvent.Done()));
        model.update(Command.DRAFT);
        Effect.OpenAgent open = assertInstanceOf(Effect.OpenAgent.class, model.update(Command.OPEN));

        model.agents().onUntrusted(id, AGENTS, open);
        assertEquals(open, trusted(model));

        model.agents().onUntrusted(id, AGENTS, open);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                AgentPopup.Showing.Opening.NO,
                assertInstanceOf(AgentPopup.Showing.class, popup(model)).opening());
    }

    /** A Write task whose worktree is being made. */
    private static Effect.PrepareTask preparing(AppModel model) {
        lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), true));
        model.update(Command.NEXT_TAB);
        AgentFixtures.type(model, "Fix it");
        return assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
    }

    @Test
    void aWriteTaskAsksThenPreparesItsWorktree() {
        AppModel model = overview();
        Effect.PrepareTask prepare = preparing(model);

        model.agents().onUntrusted(prepare.id(), AGENTS, prepare);
        assertEquals(prepare, trusted(model));

        AgentTrust.Inspection there = new AgentTrust.Inspection(
                prepare.task().folder(), CHANGED.repository(), CHANGED.files(), true, List.of(), true);
        assertInstanceOf(Effect.LaunchTask.class, model.agents().onPrepared(prepare.id(), there));
    }

    @Test
    void escOnAWriteTaskCancelsItsLaunch() {
        AppModel model = overview();
        Effect.PrepareTask prepare = preparing(model);
        model.agents().onUntrusted(prepare.id(), GIT, prepare);

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(AgentQuestion.Status.FAILED, run(model, prepare.id()).status());
    }

    @Test
    void gitIsTrustedFirstThenTheAgentsAreLookedForAgain() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.untrusted(GIT));
        assertInstanceOf(AgentPopup.TrustingGit.class, popup(model));
        assertEquals(KeyMap.AGENT_TRUST_HINTS, AppView.hintsFor(model.state()));

        Effect.TrustGitFolder trust = assertInstanceOf(Effect.TrustGitFolder.class, model.update(Command.OPEN));
        assertEquals(CloneFixtures.CLONE, trust.folder());
        Effect.FindAgents again = assertInstanceOf(
                Effect.FindAgents.class,
                model.agents().onAgentFolderTrusted(trust.requestId(), Optional.of("Read-only file system")));

        model.agents()
                .onAgentsFound(
                        again.requestId(),
                        AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.trusted(), false));
        AgentPopup.Asking asking = assertInstanceOf(AgentPopup.Asking.class, popup(model));
        assertTrue(asking.note().orElseThrow().contains("Read-only file system"));
    }

    @Test
    void escOnGitAsksNothing() {
        AppModel model = overview();
        lookedUp(model, AgentLookup.untrusted(GIT));

        model.update(Command.CLOSE_OVERLAY);

        assertEquals(null, popup(model));
    }
}
