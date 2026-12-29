package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.IsolatedGit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What git says of the folders the agents work in, and the last check before one goes, on a real repository. */
class AgentCheckoutsTest {

    @TempDir
    Path dir;

    private Map<String, String> environment;
    private Git git;
    private Path clone;
    private Path tree;

    @BeforeEach
    void aCloneWithAWorktree() throws Exception {
        Path config = Files.writeString(dir.resolve("gitconfig"), """
                [user]
                	name = test
                	email = test@example.com
                [commit]
                	gpgsign = false
                """);
        environment = Map.of("GIT_CONFIG_GLOBAL", config.toString(), "GIT_CONFIG_NOSYSTEM", "1");
        git = IsolatedGit.with(environment);
        clone = Files.createDirectories(dir.resolve("clone"));
        run(clone, "init", "--quiet", "--initial-branch=main");
        run(clone, "commit", "--quiet", "--allow-empty", "-m", "first");
        tree = dir.resolve("tree");
        git.change(clone, new CloneChange.AddWorktree(tree, "luna/1", true));
    }

    private void run(Path where, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder =
                new ProcessBuilder(command).directory(where.toFile()).redirectErrorStream(true);
        builder.environment().putAll(environment);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes());
        assertEquals(0, process.waitFor(), output);
    }

    /** The state with a Write task in the worktree. */
    private AgentState agent(boolean working) {
        AppModel model = AgentFixtures.overview();
        AgentTask task = new AgentTask(
                new UUID(0, 1), PullFixtures.GH_LUNA, clone, AgentKind.CLAUDE, "session", "Issue #7", tree);
        model.agents()
                .recovered(
                        model.state().agents().list().checkId(),
                        List.of(new AgentTasks.Recovered(
                                task,
                                true,
                                new Tab("w1:1", "term_1", "gl-claude"),
                                new Tab.Look(Tab.State.READY, working, 1))));
        AgentState state = model.agents().state();
        return state.withCheckouts(checkouts(state, false).read(Map.of(tree, clone)));
    }

    private AgentCheckouts checkouts(AgentState state, boolean busy) {
        return new AgentCheckouts(git, () -> state, _ -> busy, _ -> Optional.empty());
    }

    @Test
    void theBranchCheckedOutNowIsReadWithTheRealFolders() throws Exception {
        run(tree, "switch", "--quiet", "-c", "feat/topic");
        Path gone = dir.resolve("gone");
        Map<Path, AgentState.Checkout> found =
                checkouts(AgentState.NONE, false).read(Map.of(tree, clone, clone, clone, gone, gone));

        assertEquals(
                new AgentState.Checkout(tree.toRealPath(), clone.toRealPath(), Optional.of("feat/topic")),
                found.get(tree));
        assertEquals(Optional.of("main"), found.get(clone).branch());
        assertEquals(Optional.empty(), found.get(gone).branch(), "a folder git does not read is no failure");
    }

    @Test
    void anAgentAtWorkKeepsItsWorktreeAndTheBranchItSwitchedTo() throws Exception {
        AgentCheckouts checkouts = checkouts(agent(true), false);
        run(tree, "switch", "--quiet", "-c", "feat/topic");

        assertTrue(checkouts.keepsWorktree(tree).orElseThrow().contains("(Issue #7)"));
        assertTrue(checkouts.keepsBranch(clone, "feat/topic").isPresent(), "git is asked again, not the state");
        assertEquals(Optional.empty(), checkouts.keepsBranch(clone, "luna/1"));
        assertEquals(Optional.empty(), checkouts.keepsWorktree(clone));
    }

    @Test
    void anAgentThatEndedKeepsNothingUnlessItWorksAgain() throws Exception {
        AgentState ended = agent(false);
        assertEquals(Optional.empty(), checkouts(ended, false).keepsWorktree(tree));
        assertEquals(Optional.empty(), checkouts(ended, false).keepsBranch(clone, "luna/1"));

        assertTrue(checkouts(ended, true).keepsWorktree(tree).orElseThrow().contains("is working there"));
        assertTrue(checkouts(ended, true).keepsBranch(clone, "luna/1").isPresent());

        AgentCheckouts unknown = new AgentCheckouts(
                git,
                () -> ended,
                _ -> {
                    throw new IOException("Herdr does not answer");
                },
                _ -> Optional.empty());
        assertEquals(Optional.empty(), unknown.keepsWorktree(tree));
    }

    @Test
    void anAgentTheUserResumedKeepsItsWorktreeWhileItIsBusy() throws Exception {
        var pane = new ResumedAgent.Pane(
                AgentKind.CLAUDE, "w1:p2", "term_2", tree, "", new Tab.Look(Tab.State.READY, true, 1));
        AgentCheckouts live = new AgentCheckouts(
                git,
                () -> AgentState.NONE,
                _ -> false,
                folder -> Files.isSameFile(folder, tree) ? Optional.of(pane) : Optional.empty());
        assertTrue(live.keepsWorktree(tree).orElseThrow().startsWith("Claude Code is working there"));
        assertTrue(live.keepsBranch(clone, "luna/1").isPresent());
        assertEquals(Optional.empty(), live.keepsWorktree(clone));

        AgentState seen = AgentState.NONE.withResumed(List.of(new ResumedRow(
                1, new ResumedAgent(pane, tree, PullFixtures.GH_LUNA, Optional.of(clone), Optional.empty()))));
        AgentCheckouts unanswered = new AgentCheckouts(git, () -> seen, _ -> false, _ -> {
            throw new IOException("Herdr does not answer");
        });
        assertTrue(unanswered.keepsWorktree(tree).isPresent(), "what was seen last holds");
    }
}
