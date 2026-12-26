package io.github.jonesbusy.ghluna.agent;

import io.github.jonesbusy.ghluna.git.Git;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/** Prepares writable checkouts and rediscovers live conversations from the terminal. */
public final class AgentTasks {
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

    /** Creates the checkout of {@code task} from {@code base}, and says whether agents may run in it. Blocking. */
    public AgentTrust.Inspection prepare(AgentTask task, String base) throws IOException {
        trust.require(task.source());

        git.addTask(task.source(), task.folder(), task.branch(), base);
        git.verifyTask(task.source(), task.folder(), task.branch());

        return trust.inherit(task.source(), trust.inspect(task.folder()));
    }

    public Agents.Opened launch(AgentTask task) throws IOException {
        git.verifyTask(task.source(), task.folder(), task.branch());
        trust.require(task.folder());
        return agents.delegate(task);
    }

    /** Check the checkout again before steering a writable task. Stopping and closing need no checkout. */
    public Tab.Sent send(Tab tab, Path folder, String text) throws IOException {
        if (tab.writable()) {
            AgentTask task = PaneIdentity.decode(tab).identity().task();
            trust.require(folder);
            git.verifyTask(task.source(), folder, task.branch());
        }
        return agents.send(tab, folder, text);
    }

    public List<Recovered> recover() throws IOException {
        return agents.tabs() ? agents.owned() : List.of();
    }
}
