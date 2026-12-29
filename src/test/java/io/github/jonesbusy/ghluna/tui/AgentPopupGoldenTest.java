package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.lookedUp;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.git.UntrustedFolderException;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Every step of the agent popup, and the status line of a run behind it, at 80×24. The frames are plain text: what they
 * say reads without colour, and the coloured frame says the same.
 */
class AgentPopupGoldenTest {

    private static final AppView COLOUR = new AppView(Theme.RGB, "1.2.3", TestClock.FIXED);

    private static final String ANSWER = """
            gh-luna is built with **Maven** and runs on Quarkus.

            ## How it builds

            - `./mvnw verify` runs the unit tests and Spotless
            - `./mvnw verify -Dnative` builds the native executable

            The entry point is `GhLunaCommand`, which starts""";

    /** The frame, checked against its golden file, and the same text drawn in colour. */
    private static void assertFrame(String name, AppModel model, int width, int height) throws IOException {
        assertGolden(name, model, width, height);
        String colour = Frames.toPlainText(Frames.render(COLOUR.render(model.state(), width, height), width, height))
                .replace('\\', '/');
        assertEquals(ScreensGoldenTest.frame(model, width, height), colour, "colour adds nothing the text lacks");
    }

    /** A run started {@code ago} before the frames' time, with the answer so far. */
    private static AppModel running(Duration ago) {
        AgentFixtures.MovingClock clock = new AgentFixtures.MovingClock(TestClock.NOW.minus(ago));
        AppModel model = overview(clock);
        long id = askedClaude(model, "How is gh-luna built and tested?").runId();
        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.SessionStarted("s1"),
                                new AgentEvent.ToolUsed("Read", "pom.xml"),
                                new AgentEvent.TextAdded(ANSWER),
                                new AgentEvent.ToolUsed("Grep", "GhLunaCommand")));
        clock.set(TestClock.NOW);
        return model;
    }

    @Test
    void looking() throws IOException {
        AppModel model = overview();
        model.update(Command.AGENT);
        assertFrame("agent-looking-80x24.txt", model, 80, 24);
    }

    @Test
    void outsideHerdr() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.refused(TerminalBackend.NEEDED));
        assertFrame("agent-no-backend-80x24.txt", model, 80, 24);
    }

    @Test
    void noAgentInstalled() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.refused(AgentWork.NONE_INSTALLED));
        assertFrame("agent-none-installed-80x24.txt", model, 80, 24);
    }

    @Test
    void trustGitFirst() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.untrusted(gitConfig()));
        assertFrame("agent-trust-git-80x24.txt", model, 80, 24);
        assertFrame("agent-trust-git-60x16.txt", model, 60, 16);
    }

    private static TrustNeeded gitConfig() {
        return TrustNeeded.of(new UntrustedFolderException(CloneFixtures.CLONE, List.of("core.sshcommand")))
                .orElseThrow();
    }

    @Test
    void theCloneOfANewQuestion() throws IOException {
        AppModel model = overview();
        model.update(Command.SHOW_AGENTS);
        model.update(Command.FORK);
        model.onLocals(
                model.state().picker().requestId(),
                List.of(CloneFixtures.local("octocat/hello-world"), CloneFixtures.local("jonesbusy/gh-luna")));
        assertFrame("agent-clones-80x24.txt", model, 80, 24);
        assertFrame("agent-clones-60x16.txt", model, 60, 16);
    }

    @Test
    void noCloneForANewQuestion() throws IOException {
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        model.update(Command.SHOW_AGENTS);
        model.update(Command.FORK);
        model.onLocals(model.state().picker().requestId(), List.of());
        assertFrame("agent-no-clone-80x24.txt", model, 80, 24);
    }

    @Test
    void trustTheFirstTime() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.firstTime(), false));
        assertFrame("agent-trust-80x24.txt", model, 80, 24);
    }

    @Test
    void trustAgainAfterAChange() throws IOException {
        AppModel model = overview();
        lookedUp(
                model,
                AgentLookup.found(
                        AgentFixtures.ALL,
                        AgentFixtures.inspection(true, List.of(".mcp.json", ".pi/hooks.ts"), false),
                        false));
        assertFrame("agent-trust-changed-80x24.txt", model, 80, 24);
    }

    @Test
    void trustSaving() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.firstTime(), false));
        model.update(Command.OPEN);
        assertFrame("agent-trust-saving-80x24.txt", model, 80, 24);
    }

    @Test
    void choosingTheAgent() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), false));
        model.update(Command.MOVE_DOWN);
        assertFrame("agent-choose-80x24.txt", model, 80, 24);
    }

    @Test
    void droppingTheQuestionFromTheAgents() throws IOException {
        AppModel model = overview();
        AgentFixtures.editing(model, AgentFixtures.ALL);
        AgentFixtures.type(model, "How is gh-luna built and tested?");
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        assertFrame("agent-choose-discard-80x24.txt", model, 80, 24);
    }

    @Test
    void typingTheQuestion() throws IOException {
        AppModel model = overview();
        AgentFixtures.editing(model, AgentFixtures.ALL);
        AgentFixtures.type(model, "How is gh-luna built and tested?\nWhich command runs the native build?");
        assertFrame("agent-question-80x24.txt", model, 80, 24);
    }

    @Test
    void trustNotSaved() throws IOException {
        AppModel model = overview();
        lookedUp(model, AgentLookup.found(List.of(AgentKind.CLAUDE), AgentFixtures.firstTime(), false));
        Effect.TrustAgentFolder trust = (Effect.TrustAgentFolder) model.update(Command.OPEN);
        model.agents().onAgentFolderTrusted(trust.requestId(), Optional.of("Read-only file system"));
        assertFrame("agent-question-unsaved-80x24.txt", model, 80, 24);
    }

    @Test
    void starting() throws IOException {
        AppModel model = overview();
        askedClaude(model, "How is gh-luna built and tested?");
        assertFrame("agent-starting-80x24.txt", model, 80, 24);
    }

    @Test
    void answering() throws IOException {
        assertFrame("agent-answering-80x24.txt", running(Duration.ofSeconds(42)), 80, 24);
    }

    @Test
    void answeringWide() throws IOException {
        assertFrame("agent-answering-120x24.txt", running(Duration.ofSeconds(42)), 120, 24);
    }

    @Test
    void answered() throws IOException {
        AppModel model = running(Duration.ofSeconds(72));
        long id = model.state().agents().runs().getLast().id();
        model.agents()
                .onAgentEvents(
                        id, List.of(new AgentEvent.TextAdded(" picocli and the screen."), new AgentEvent.Done()));
        assertFrame("agent-answered-80x24.txt", model, 80, 24);
        model.update(Command.DELETE);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        assertFrame("agent-remove-answer-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertFrame("agent-answered-80x24.txt", model, 80, 24);
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        assertEquals(Optional.empty(), model.state().agents().popup());
        assertEquals(List.of(), model.state().agents().runs());
    }

    @Test
    void failed() throws IOException {
        AppModel model = overview();
        long id = askedClaude(model, "How is gh-luna built and tested?").runId();
        model.agents()
                .onAgentEvents(
                        id,
                        List.of(new AgentEvent.Failed(
                                AgentEvent.Reason.NOT_SIGNED_IN,
                                "Claude Code is not signed in, or its account was refused: run claude auth login")));
        assertFrame("agent-failed-80x24.txt", model, 80, 24);
        model.update(Command.DELETE);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.OPEN);
        assertEquals(Optional.empty(), model.state().agents().popup());
        assertEquals(List.of(), model.state().agents().runs());
    }

    @Test
    void stopped() throws IOException {
        AppModel model = running(Duration.ofSeconds(30));
        model.update(Command.CLOSE);
        assertFrame("agent-stopped-80x24.txt", model, 80, 24);
        model.update(Command.DELETE);
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        model.update(Command.OPEN);
        assertEquals(Optional.empty(), model.state().agents().popup());
        assertEquals(List.of(), model.state().agents().runs());
    }

    @Test
    void runningBehindTheOverview() throws IOException {
        AppModel model = running(Duration.ofSeconds(42));
        model.update(Command.CLOSE_OVERLAY);
        assertFrame("agent-status-running-80x24.txt", model, 80, 24);
    }

    @Test
    void answerReadyOnTheDashboard() throws IOException {
        AppModel model = running(Duration.ofSeconds(42));
        long id = model.state().agents().runs().getLast().id();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.SHOW_DASHBOARD);
        model.agents().onAgentEvents(id, List.of(new AgentEvent.Done()));
        assertFrame("agent-status-answered-80x24.txt", model, 80, 24);
    }

    /** A long answer, then a failure: its reason stays in sight above the end the view follows. */
    static AppModel failedAfterLongAnswer(String reason) {
        AppModel model = overview();
        long id = askedClaude(model, "How is gh-luna built and tested?").runId();
        StringBuilder text = new StringBuilder();
        for (int line = 1; line <= 40; line++) {
            text.append("Line ").append(line).append(" of the answer.\n\n");
        }
        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.TextAdded(text.toString()),
                                new AgentEvent.Failed(AgentEvent.Reason.OTHER, reason)));
        return model;
    }

    @Test
    void failedAfterALongAnswer() throws IOException {
        assertFrame(
                "agent-failed-long-80x24.txt",
                failedAfterLongAnswer("Claude Code: the API is overloaded, try again in a few minutes"),
                80,
                24);
    }

    @Test
    void trustWithHundredsOfChangedFiles() throws IOException {
        assertFrame("agent-trust-many-80x24.txt", AgentTrustBoundsTest.manyChanged(), 80, 24);
    }

    @Test
    void delegation() throws IOException {
        AppModel model = overview();
        var find = (Effect.FindAgents) model.update(Command.AGENT);
        model.agents()
                .onAgentsFound(find.requestId(), AgentLookup.found(AgentFixtures.ALL, AgentFixtures.trusted(), true));
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        AgentFixtures.type(model, "Fix the build");
        assertFrame("agent-delegate-60x16.txt", model, 60, 16);
        assertFrame("agent-delegate-80x24.txt", model, 80, 24);
    }

    @Test
    void links() throws IOException {
        AppModel model = overview(new AgentFixtures.MovingClock(TestClock.NOW));
        long id = askedClaude(model, "Why is the start slow?").runId();
        model.agents()
                .onAgentEvents(
                        id,
                        List.of(
                                new AgentEvent.TextAdded(
                                        "Reported in #12 and fixed by quarkusio/quarkus#34, in octocat/gh-luna@abc1234.\n"),
                                new AgentEvent.Done()));
        model.update(Command.NEXT_LINK);
        assertFrame("agent-link-chosen-80x24.txt", model, 80, 24);
        assertFrame("agent-link-chosen-120x24.txt", model, 120, 24);
        Effect.ResolveMentions asked = (Effect.ResolveMentions) model.update(Command.LINKED);
        assertFrame("agent-links-80x24.txt", model, 80, 24);
        model.onMentions(
                asked.requestId(),
                List.of(
                        PullFixtures.linked(WorkItem.Kind.ISSUE, 12, "Slow startup", WorkItem.State.OPEN),
                        new Linked(
                                WorkItem.Kind.PULL_REQUEST,
                                RepoRef.parse("quarkusio/quarkus").orElseThrow(),
                                34,
                                "Slow startup",
                                WorkItem.State.OPEN,
                                "https://github.com/quarkusio/quarkus/pull/34")));
        assertFrame("agent-links-resolved-60x16.txt", model, 60, 16);
        assertFrame("agent-links-resolved-120x24.txt", model, 120, 24);
        assertFrame("agent-links-resolved-80x24.txt", model, 80, 24);
    }
}
