package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.Git;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Prepares writable checkouts and rediscovers live conversations from the terminal. */
public final class AgentTasks {
    /** Why a tab or a worktree stays while its agent is at work or asks the user something. */
    public static final String BUSY = "The agent is active or needs you";

    private final Git git;
    private final AgentTrust trust;
    private final Agents agents;

    public AgentTasks(Git git, AgentTrust trust, Agents agents) {
        this.git = git;
        this.trust = trust;
        this.agents = agents;
    }

    /** A live conversation verified by the backend. Read-only questions run in the source folder. */
    public record Recovered(AgentTask task, boolean write, Tab tab, Tab.Look look) {}

    /** Lets git run in {@code folder}, as the user was last shown its configuration and hooks. Blocking. */
    public void trustGit(Path folder) throws IOException {
        git.trust(folder);
    }

    /**
     * Creates the checkout of {@code task} from {@code base}, and says whether agents may run in it. Asked again after a
     * folder was not trusted, it goes on with the checkout already made: its folder is the task's own. Blocking.
     */
    public AgentTrust.Inspection prepare(AgentTask task, String base) throws IOException {
        trust.require(task.source());

        if (Files.notExists(task.folder(), LinkOption.NOFOLLOW_LINKS)) {
            git.addTask(task.source(), task.folder(), task.branch(), base);
            try {
                git.inheritTrust(task.source(), task.folder());
            } catch (IOException unsaved) {
                // It still counts for this run, or git refuses the folder below and says why
            }
        }
        git.verifyTask(task.source(), task.folder(), Optional.of(task.branch()));

        return trust.inherit(task.source(), trust.inspect(task.folder()));
    }

    /** @param model the model to use, empty for the agent's own default */
    public Agents.Opened launch(AgentTask task, Optional<ModelChoice> model) throws IOException {
        git.verifyTask(task.source(), task.folder(), Optional.of(task.branch()));
        trust.require(task.folder());
        return agents.delegate(task, model);
    }

    /** Check the checkout again before steering a writable task. Stopping and closing need no checkout. */
    public Tab.Sent send(Tab tab, Path folder, String text) throws IOException {
        if (tab.writable()) {
            PaneIdentity identity = PaneIdentity.decode(tab).identity();
            AgentTask task = identity.task();
            trust.require(folder);
            identity.verifyCheckout(folder);
            // Older panes have no checkout identity, so keep their original branch constraint.
            git.verifyTask(
                    task.source(),
                    folder,
                    identity.checkout().isPresent() ? Optional.empty() : Optional.of(task.branch()));
        }
        return agents.send(tab, folder, text);
    }

    /** What became of a task's worktree the user asked to remove. The branch stays in every case. */
    public sealed interface Removal {

        record Removed() implements Removal {}

        /**
         * Kept, as it holds work that no commit has: it goes only once the user confirmed that too.
         *
         * @param files what is changed or untracked; empty when git refuses without naming any, as with submodules
         */
        record Uncommitted(List<String> files) implements Removal {
            public Uncommitted {
                files = List.copyOf(files);
            }
        }
    }

    /**
     * Removes the worktree of {@code task}, with its workspace in Herdr or its tab. An agent at work, a lock, or a commit
     * that no branch holds keeps it. Blocking, one at a time: git fails while another removal deletes its entry.
     *
     * @param tab its tab while it is open, as far as gh-luna knows
     * @param discard whether the user confirmed that its uncommitted work is lost
     * @throws IOException when it stays, with a message for the user
     */
    public synchronized Removal remove(AgentTask task, Optional<Tab> tab, boolean discard) throws IOException {
        Path folder = task.folder();
        if (tab.isPresent()) {
            requireIdle(tab.get(), folder);
        }
        if (Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) {
            agents.closeWorkspace(folder);
            closeTab(tab, folder);
            return new Removal.Removed();
        }
        git.verifyRemovable(task.source(), folder);
        if (!discard) {
            List<String> files = git.uncommitted(folder);
            if (!files.isEmpty()) {
                return new Removal.Uncommitted(files);
            }
        }
        switch (agents.removeWorktree(folder, discard)) {
            case DIRTY -> {
                return new Removal.Uncommitted(List.of());
            }
            case REMOVED -> closeTab(tab, folder);
            case NOT_OPEN -> {
                // A tab of an older gh-luna is not in a workspace of its own, and Windows deletes no folder in use
                closeTab(tab, folder);
                git.removeTask(task.source(), folder, discard);
            }
        }
        return new Removal.Removed();
    }

    /**
     * Closes the workspaces Herdr still has open on those of {@code worktrees} that are gone. One that does not close
     * is left: the worktree went, which is what was asked.
     */
    public void closeRemoved(List<Path> worktrees) {
        for (Path worktree : worktrees) {
            if (Files.notExists(worktree, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    agents.closeWorkspace(worktree);
                } catch (IOException leftOpen) {
                    // Herdr shows it, on a folder marked as deleted
                }
            }
        }
    }

    /** Whether the agent of {@code tab} is at work or waits for the user, asked of Herdr now. Blocking. */
    public boolean busy(Tab tab, Path folder) throws IOException {
        return agents.tabState(tab, folder).busy();
    }

    private void requireIdle(Tab tab, Path folder) throws IOException {
        if (busy(tab, folder)) {
            throw new IOException(BUSY);
        }
    }

    private void closeTab(Optional<Tab> tab, Path folder) throws IOException {
        if (tab.isPresent() && agents.tabState(tab.get(), folder).state() != Tab.State.GONE) {
            agents.closeTab(tab.get(), folder);
        }
    }

    public List<Recovered> recover() throws IOException {
        return agents.tabs() ? agents.owned() : List.of();
    }

    /**
     * The agents without gh-luna's identity in the worktrees of its Write tasks, those the user resumed after a crash.
     * An agent anywhere else is the user's own business and is left out. Blocking.
     *
     * @param repository the repository of a worktree; one without any is left out
     */
    public List<ResumedAgent> resumed(Function<Path, Optional<RepoRef>> repository) throws IOException {
        List<ResumedAgent> found = new ArrayList<>();
        for (ResumedAgent.Pane pane : unowned()) {
            Optional<Path> worktree = AgentTask.worktreeAround(pane.folder());
            Optional<RepoRef> repo = worktree.flatMap(repository);
            if (repo.isPresent()) {
                found.add(checkedOut(pane, worktree.get(), repo.get()));
            }
        }
        return List.copyOf(found);
    }

    private ResumedAgent checkedOut(ResumedAgent.Pane pane, Path worktree, RepoRef repo) {
        List<GitWorktree> worktrees = List.of();
        try {
            worktrees = git.worktrees(worktree);
        } catch (IOException | RuntimeException unread) {
            // Shown all the same: only the branch and the clone are missing
        }
        return new ResumedAgent(
                pane,
                worktree,
                repo,
                worktrees.stream()
                        .filter(GitWorktree::main)
                        .map(GitWorktree::path)
                        .findFirst(),
                worktrees.stream()
                        .filter(each -> same(each.path(), worktree))
                        .findFirst()
                        .flatMap(GitWorktree::branch));
    }

    /** The agent the user resumed in {@code worktree} that is at work or waits for them, asked of Herdr now. Blocking. */
    public Optional<ResumedAgent.Pane> busyIn(Path worktree) throws IOException {
        return unowned().stream()
                .filter(pane -> pane.look().busy())
                .filter(pane -> AgentTask.worktreeAround(pane.folder())
                        .filter(around -> same(around, worktree))
                        .isPresent())
                .findFirst();
    }

    /** Moves the focus to an agent the user resumed; false when it is gone. Blocking. */
    public boolean focus(ResumedAgent.Pane pane) throws IOException {
        return agents.focus(pane);
    }

    private List<ResumedAgent.Pane> unowned() throws IOException {
        return agents.tabs() ? agents.unowned() : List.of();
    }

    private static boolean same(Path one, Path other) {
        try {
            return one.toRealPath().equals(other.toRealPath());
        } catch (IOException gone) {
            return false;
        }
    }
}
