package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.TerminalBackend;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * The agents screen: empty, with every state at once, narrow and wide, and outside a backend. The frames are plain
 * text drawn without colour, and the coloured frame must say the same.
 */
class AgentsScreenGoldenTest {

    private static final AppView MONO = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
    private static final AppView COLOUR = new AppView(Theme.RGB, "1.2.3", TestClock.FIXED);

    private static String frame(AppView view, AppState state, int width, int height) {
        return Frames.toPlainText(Frames.render(view.render(state, width, height), width, height))
                .replace('\\', '/');
    }

    private static void assertFrame(String name, AppState state, int width, int height) throws IOException {
        String actual = frame(MONO, state, width, height);
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(Path.of("src/test/resources/golden", name), actual);
        }
        try (InputStream in =
                Objects.requireNonNull(AgentsScreenGoldenTest.class.getResourceAsStream("/golden/" + name), name)) {
            assertEquals(new String(in.readAllBytes(), StandardCharsets.UTF_8), actual);
        }
        assertEquals(actual, frame(COLOUR, state, width, height), "colour adds nothing the text lacks");
    }

    /** The agents screen opened from the dashboard, the look for agents answered with {@code refusal}. */
    private static void shown(AppModel model, Optional<String> refusal) {
        model.update(Command.SHOW_DASHBOARD);
        Effect.CheckAgents check = (Effect.CheckAgents) model.update(Command.SHOW_AGENTS);
        model.agents().onAgentsChecked(check.requestId(), refusal);
    }

    /**
     * Six runs, one in each state, started a minute apart. A question never waits for the user, so the one that needs
     * you is set in the state drawn, as a session will be.
     */
    private static AppState everyState(AppModel[] holder) {
        AgentFixtures.MovingClock clock = new AgentFixtures.MovingClock(TestClock.NOW.minus(Duration.ofMinutes(30)));
        AppModel model = overview(clock);
        holder[0] = model;
        long done = ask(model, clock, "How is gh-luna built and tested?");
        model.agents().onAgentEvents(done, List.of(new AgentEvent.TextAdded("Maven."), new AgentEvent.Done()));
        long failed = ask(model, clock, "Why does the native build need Mandrel?");
        model.agents()
                .onAgentEvents(
                        failed,
                        List.of(new AgentEvent.Failed(AgentEvent.Reason.OTHER, "Claude Code: the API is overloaded")));
        long stopped = ask(model, clock, "List every key\u001b[31m of the inbox");
        long waiting = ask(model, clock, "Review the open pull request");
        long working = ask(model, clock, "Where are GitHub's errors mapped to a message?");
        ask(model, clock, "Which tests cover the doctor?");
        model.agents().onAgentEvents(done, List.of(new AgentEvent.TextAdded("Maven."), new AgentEvent.Done()));
        model.agents()
                .onAgentEvents(
                        failed,
                        List.of(new AgentEvent.Failed(AgentEvent.Reason.OTHER, "Claude Code: the API is overloaded")));
        model.agents().onAgentEvents(stopped, List.of(new AgentEvent.TextAdded("Partly")));
        model.agents()
                .onAgentEvents(
                        working,
                        List.of(new AgentEvent.SessionStarted("s"), new AgentEvent.ToolUsed("Grep", "GitHubErrors")));
        clock.set(TestClock.NOW);
        shown(model, Optional.empty());
        model.update(Command.END);
        model.update(Command.MOVE_UP);
        model.update(Command.MOVE_UP);
        model.update(Command.CLOSE);
        model.update(Command.OPEN);
        model.update(Command.CLOSE_OVERLAY);
        AgentState agents = model.state().agents();
        AgentQuestion run = agents.run(waiting).orElseThrow();
        AgentQuestion needing = new AgentQuestion(
                run.id(),
                run.turn(),
                run.runKind(),
                run.repo(),
                run.folder(),
                AgentKind.PI,
                run.earlier(),
                run.session(),
                run.first(),
                run.question(),
                run.started(),
                AgentQuestion.Status.NEEDS_YOU,
                "",
                "",
                Optional.empty(),
                "",
                false,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
        return model.state().withAgents(agents.with(needing));
    }

    private static long ask(AppModel model, AgentFixtures.MovingClock clock, String question) {
        long id = askedClaude(model, question).runId();
        model.update(Command.CLOSE_OVERLAY);
        clock.advance(Duration.ofMinutes(1));
        return id;
    }

    @Test
    void empty() throws IOException {
        AppModel model = overview();
        shown(model, Optional.empty());
        assertFrame("agents-empty-80x24.txt", model.state(), 80, 24);
        assertFrame("agents-empty-60x16.txt", model.state(), 60, 16);
    }

    @Test
    void everyStateTogether() throws IOException {
        AppModel[] holder = new AppModel[1];
        AppState state = everyState(holder);
        assertFrame("agents-states-80x24.txt", state, 80, 24);
        assertFrame("agents-states-120x24.txt", state, 120, 24);
        assertFrame("agents-states-60x16.txt", state, 60, 16);
        String frame = frame(MONO, state, 80, 24);
        assertTrue(frame.contains("? needs you") && frame.contains("! stopped") && frame.contains("✗ failed"), frame);
        assertFalse(frame.contains("\u001b"), "the question is cleaned");
    }

    @Test
    void stopAsked() throws IOException {
        AppModel model = overview();
        askedClaude(model, "Where are GitHub's errors mapped to a message?");
        model.update(Command.CLOSE_OVERLAY);
        shown(model, Optional.empty());
        model.update(Command.CLOSE);
        assertFrame("agents-stop-80x24.txt", model.state(), 80, 24);
    }

    @Test
    void outsideABackend() throws IOException {
        AppModel model = overview();
        long id = askedClaude(model, "How is gh-luna built and tested?").runId();
        model.agents().onAgentEvents(id, List.of(new AgentEvent.TextAdded("Maven."), new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);
        shown(model, Optional.of(TerminalBackend.NEEDED));
        assertFrame("agents-no-backend-80x24.txt", model.state(), 80, 24);
    }

    @Test
    void theCountAndTheEndOnAnotherScreen() throws IOException {
        AppModel model = overview();
        long one = askedClaude(model, "One?").runId();
        model.update(Command.CLOSE_OVERLAY);
        askedClaude(model, "Two?");
        model.update(Command.CLOSE_OVERLAY);
        long three = askedClaude(model, "Three?").runId();
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onAgentEvents(one, List.of(new AgentEvent.Done()));
        model.agents().onAgentEvents(three, List.of(new AgentEvent.Done()));
        model.update(Command.SHOW_DASHBOARD);
        assertFrame("agents-announced-80x24.txt", model.state(), 80, 24);
        assertFrame("agents-announced-60x16.txt", model.state(), 60, 16);
        model.update(Command.QUIT);
        assertFrame("quit-local-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().quitAsked());
        assertEquals(
                1,
                model.state().agents().runs().stream()
                        .filter(AgentQuestion::running)
                        .count());
    }

    @Test
    void theTabOfARepositoryWithNothingAsked() throws IOException {
        AppModel model = overview();
        AgentFixtures.askedIn(model, "acme/api", "Asked elsewhere?");
        model.update(Command.TAB_RELEASES);
        model.update(Command.NEXT_TAB);
        assertFrame("agents-tab-empty-80x24.txt", model.state(), 80, 24);
    }

    /** The agents screen's list under the header of the repository, the runs of another one left out. */
    @Test
    void theTabOfARepository() throws IOException {
        AgentFixtures.MovingClock clock = new AgentFixtures.MovingClock(TestClock.NOW.minus(Duration.ofMinutes(9)));
        AppModel model = overview(clock);
        long done = ask(model, clock, "How is gh-luna built and tested?");
        ask(model, clock, "Where are GitHub's errors mapped to a message?");
        long other = AgentFixtures.askedIn(model, "octocat/gh-luna-docs", "Which pages are out of date?");
        ask(model, clock, "Which tests cover the doctor?");
        model.agents().onAgentEvents(done, List.of(new AgentEvent.TextAdded("Maven."), new AgentEvent.Done()));
        model.agents().onAgentEvents(other, List.of(new AgentEvent.TextAdded("None."), new AgentEvent.Done()));
        clock.set(TestClock.NOW);
        assertFrame("agents-tab-elsewhere-80x24.txt", model.state(), 80, 24);
        model.update(Command.TAB_RELEASES);
        model.update(Command.NEXT_TAB);
        assertFrame("agents-tab-80x24.txt", model.state(), 80, 24);
        assertFrame("agents-tab-120x24.txt", model.state(), 120, 24);
        assertFrame("agents-tab-60x16.txt", model.state(), 60, 16);
        model.update(Command.HOME);
        model.update(Command.CLOSE);
        assertFrame("agents-tab-stop-80x24.txt", model.state(), 80, 24);
    }

    @Test
    void agentsTheUserResumed() throws IOException {
        AppModel model = overview();
        shown(model, Optional.empty());
        AgentFixtures.resumed(
                model,
                AgentFixtures.resumedAgent(1, "Issue #195 linked branches", true),
                AgentFixtures.resumedAgent(2, "", false));
        assertFrame("agents-resumed-80x24.txt", model.state(), 80, 24);
        assertFrame("agents-resumed-120x24.txt", model.state(), 120, 24);
        assertFrame("agents-resumed-60x16.txt", model.state(), 60, 16);
    }
}
