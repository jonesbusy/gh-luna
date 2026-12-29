package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Where the agents work, asked of git off the screen's thread, and the last check that none does before a worktree or a
 * branch goes. Every call blocks.
 */
final class AgentCheckouts {

    /** Whether the agent of a run is at work or waits for the user, asked of its terminal now. */
    @FunctionalInterface
    interface Live {
        boolean busy(AgentQuestion run) throws IOException;
    }

    /** The agent the user resumed in a worktree that is busy there, asked of the terminal now. */
    @FunctionalInterface
    interface Resumed {
        Optional<ResumedAgent.Pane> busyIn(Path worktree) throws IOException;
    }

    private final Git git;
    private final Supplier<AgentState> agents;
    private final Live live;
    private final Resumed resumed;

    /** @param agents the agents as they are when it is asked, from any thread */
    AgentCheckouts(Git git, Supplier<AgentState> agents, Live live, Resumed resumed) {
        this.git = git;
        this.agents = agents;
        this.live = live;
        this.resumed = resumed;
    }

    /**
     * What git says of {@code folders}, each with the clone it belongs to: git is asked once per clone. A folder git
     * does not know, or whose clone it does not read, has no branch.
     */
    Map<Path, AgentState.Checkout> read(Map<Path, Path> folders) {
        Map<Path, Map<Path, Optional<String>>> clones = new HashMap<>();
        for (Path clone : new HashSet<>(folders.values())) {
            Map<Path, Optional<String>> branches = new HashMap<>();
            try {
                git.worktrees(clone)
                        .forEach(worktree ->
                                branches.put(RepoPopup.Worktrees.realOf(worktree.path()), worktree.branch()));
            } catch (IOException | RuntimeException unread) {
                // The folders alone still tell the worktrees where agents are
            }
            clones.put(clone, branches);
        }
        Map<Path, AgentState.Checkout> found = new HashMap<>();
        folders.forEach((folder, clone) -> {
            Path real = RepoPopup.Worktrees.realOf(folder);
            found.put(
                    folder,
                    new AgentState.Checkout(
                            real,
                            RepoPopup.Worktrees.realOf(clone),
                            clones.get(clone).getOrDefault(real, Optional.empty())));
        });
        return found;
    }

    /** Why {@code worktree} must stay: an agent that works there now, or needs the user. */
    Optional<String> keepsWorktree(Path worktree) {
        List<AgentQuestion> runs = agents.get().in(RepoPopup.Worktrees.realOf(worktree));
        // Those known to run come first
        Optional<String> known = runs.stream().findFirst().flatMap(AgentState::keeps);
        return known.isPresent()
                ? known
                : runs.stream()
                        .filter(this::startedAgain)
                        .findFirst()
                        .map(run -> AgentState.keeps(run, AgentQuestion.Status.WORKING))
                        .or(() -> resumedIn(worktree));
    }

    private Optional<String> resumedIn(Path worktree) {
        Optional<ResumedAgent.Pane> busy;
        try {
            busy = resumed.busyIn(worktree);
        } catch (IOException | RuntimeException unknown) {
            // Without an answer, what gh-luna saw last holds
            Path real = RepoPopup.Worktrees.realOf(worktree);
            busy = agents.get().resumed().stream()
                    .filter(row -> row.running()
                            && RepoPopup.Worktrees.realOf(row.agent().worktree())
                                    .equals(real))
                    .map(row -> row.agent().pane())
                    .findFirst();
        }
        return busy.map(pane -> AgentState.keeps(pane.kind(), AgentQuestion.Status.of(pane.look()), ""));
    }

    /** The same for a branch, by the worktrees of {@code clone} as they are now: an agent may have switched to it. */
    Optional<String> keepsBranch(Path clone, String branch) throws IOException {
        for (GitWorktree worktree : git.worktrees(clone)) {
            if (worktree.branch().equals(Optional.of(branch))) {
                Optional<String> kept = keepsWorktree(worktree.path());
                if (kept.isPresent()) {
                    return kept;
                }
            }
        }
        return Optional.empty();
    }

    /** Whether a run that ended works again, such as on a message typed in its tab a moment ago. */
    private boolean startedAgain(AgentQuestion run) {
        try {
            return run.tabOpen() && live.busy(run);
        } catch (IOException | RuntimeException unknown) {
            // Without an answer, what gh-luna saw last holds: it ended
            return false;
        }
    }
}
