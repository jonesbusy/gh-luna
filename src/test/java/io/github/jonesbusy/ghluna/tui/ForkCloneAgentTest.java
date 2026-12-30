package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentFiles;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AgentPopup.Destination.Place;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** {@code :} on an issue of a repository that is not cloned, while the user's fork of it is, with one remote. */
class ForkCloneAgentTest {

    /** A renamed fork: only GitHub can tell what it is a fork of. */
    private static final LocalClone CLONE = CloneFixtures.local("jonesbusy/my-luna");

    private static final RepoRef FORK = CLONE.repo();

    private static AppModel issue(List<LocalClone> clones) {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        scanned(model, clones);
        return model;
    }

    private static void scanned(AppModel model, List<LocalClone> clones) {
        model.onLocals(model.state().picker().requestId(), clones);
    }

    private static Effect.FindOwnForks ask(AppModel model) {
        return assertInstanceOf(Effect.FindOwnForks.class, model.update(Command.AGENT));
    }

    private static AgentPopup.Destination choice(AppModel model) {
        return assertInstanceOf(
                AgentPopup.Destination.class, model.state().agents().popup().orElseThrow());
    }

    private static Effect.PrepareTask delegated(AppModel model, long lookup) {
        var trusted = new AgentTrust.Inspection(
                CLONE.path(), Optional.of(FORK.fullName()), new AgentFiles(Map.of(), List.of()), true, List.of(), true);
        model.agents().onAgentsFound(lookup, AgentLookup.found(List.of(AgentKind.CLAUDE), trusted, true));
        return assertInstanceOf(Effect.PrepareTask.class, model.update(Command.SAVE));
    }

    @Test
    void anOpenIssueIsDelegatedInTheCloneOfTheFork() throws Exception {
        AppModel model = issue(List.of(CLONE));
        Effect.FindOwnForks find = ask(model);
        assertEquals(PullFixtures.GH_LUNA, find.repo());
        assertFalse(choice(model).local());

        model.agents().onForks(find.requestId(), List.of(FORK));
        assertTrue(choice(model).cloud(), "the cursor does not move under the user");
        model.update(Command.MOVE_UP);
        assertGolden("copilot-destination-fork-80x24.txt", model, 80, 24);
        assertGolden("copilot-destination-fork-60x16.txt", model, 60, 16);

        var agents = assertInstanceOf(Effect.FindAgents.class, model.update(Command.OPEN));
        assertEquals(CLONE.path(), agents.folder());
        Effect.PrepareTask prepare = delegated(model, agents.requestId());
        assertEquals(PullFixtures.GH_LUNA, prepare.task().repo(), "the task is about the upstream issue");
        assertEquals("Issue #7", prepare.task().context());
        assertEquals(CLONE.path(), prepare.task().source());
        String sent = IssueBriefTest.launched(model, prepare).message().orElseThrow();
        assertTrue(sent.contains("It crashes **every** time."), sent);
    }

    @Test
    void anIssueRowIsReadForTheQuestion() {
        AppModel model = issue(List.of(CLONE));
        model.update(Command.CLOSE_OVERLAY);
        Effect.FindOwnForks find = ask(model);
        model.agents().onForks(find.requestId(), List.of(FORK));
        model.update(Command.MOVE_UP);

        var effects =
                assertInstanceOf(Effect.Batch.class, model.update(Command.OPEN)).effects();
        assertTrue(effects.stream()
                .anyMatch(effect -> effect instanceof Effect.LoadAgentIssue load
                        && load.number() == 7
                        && load.repo().equals(PullFixtures.GH_LUNA)));
        assertTrue(effects.stream()
                .anyMatch(effect -> effect instanceof Effect.FindAgents agents
                        && agents.folder().equals(CLONE.path())));
    }

    @Test
    void aForkIsFoundOnceTheScanIsOver() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        Effect.FindOwnForks find = ask(model);
        model.agents().onForks(find.requestId(), List.of(FORK));
        assertInstanceOf(Place.Looking.class, choice(model).place());

        scanned(model, List.of(CLONE));

        assertEquals(new Place.Fork(FORK, CLONE.path()), choice(model).place());
    }

    @Test
    void anotherRepositoryOfTheSameNameIsNotAFork() throws Exception {
        AppModel model = issue(List.of(CloneFixtures.local("someone/gh-luna")));
        Effect.FindOwnForks find = ask(model);
        model.agents().onForks(find.requestId(), List.of(FORK));

        assertEquals(new Place.Missing(AgentModel.NO_CLONE), choice(model).place());
        model.update(Command.MOVE_UP);
        assertTrue(choice(model).cloud(), "only Copilot cloud can be chosen");
        assertGolden("copilot-destination-no-clone-80x24.txt", model, 80, 24);
    }

    @Test
    void withoutAnyCloneGitHubIsNotAsked() {
        AppModel model = issue(List.of());

        assertSame(Effect.NONE, model.update(Command.AGENT));

        assertEquals(new Place.Missing(AgentModel.NO_CLONE), choice(model).place());
    }

    @Test
    void forksThatCannotBeReadLeaveCopilotCloud() {
        AppModel model = issue(List.of(CLONE));
        Effect.FindOwnForks find = ask(model);
        model.agents().onForksUnread(find.requestId());

        assertEquals(new Place.Missing(AgentModel.FORKS_UNREAD), choice(model).place());
        assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
    }

    @Test
    void anAnswerForAClosedPopupIsDropped() {
        AppModel model = issue(List.of(CLONE));
        Effect.FindOwnForks late = ask(model);
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onForks(late.requestId(), List.of(FORK));
        assertEquals(Optional.empty(), model.state().agents().popup());

        ask(model);
        model.agents().onForks(late.requestId(), List.of(FORK));
        assertInstanceOf(Place.Looking.class, choice(model).place());
    }
}
