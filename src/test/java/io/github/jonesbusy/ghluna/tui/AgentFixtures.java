package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentFiles;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.ResumedAgent;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.CloneFinder.LocalClone;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Match;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** A clone on the overview, and the steps of the agent popup up to a question asked. No agent ever runs. */
final class AgentFixtures {

    static final List<AgentKind> ALL = List.of(AgentKind.CLAUDE, AgentKind.OPENCODE, AgentKind.PI);

    private AgentFixtures() {}

    /** A clock the test moves: a run's time spent is measured with it. */
    static final class MovingClock extends Clock {

        private Instant now;

        MovingClock(Instant now) {
            this.now = now;
        }

        void set(Instant value) {
            now = value;
        }

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** octocat/gh-luna opened in its clone, on the overview, read whole. */
    static AppModel overview(Clock clock) {
        Remote remote = new Remote("origin", "git@github.com:octocat/gh-luna.git");
        LocalClone clone =
                new LocalClone(PullFixtures.GH_LUNA, CloneFixtures.CLONE, new Match(remote, PullFixtures.GH_LUNA));
        AppModel model = new AppModel(
                new AppModel.Startup(CloneFixtures.ROOT, Optional.of(clone), Optional.empty(), false), clock);
        model.start();
        long id = model.state().open().requestId();
        model.onRepoInfo(id, new RepoInfo.Details(PullFixtures.GH_LUNA, false, Optional.empty(), "main"));
        model.onGitStatus(id, CloneFixtures.clean());
        model.onFiles(id, List.of("README.md", "pom.xml", "src/App.java"));
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of(IssueFixtures.item())));
        model.onRepoDone(id);
        model.onWorkDone(id);
        return model;
    }

    static AppModel overview() {
        return overview(TestClock.FIXED);
    }

    /** What the clone holds for agents: two files that can run something and two instruction files. */
    static AgentTrust.Inspection inspection(boolean known, List<String> changed, boolean trusted) {
        return new AgentTrust.Inspection(
                CloneFixtures.CLONE,
                Optional.of("octocat/gh-luna"),
                new AgentFiles(
                        Map.of(".claude/settings.json", "1a2b", ".mcp.json", "3c4d"),
                        List.of("AGENTS.md", "CLAUDE.md")),
                known,
                changed,
                trusted);
    }

    static AgentTrust.Inspection firstTime() {
        return inspection(false, List.of(), false);
    }

    static AgentTrust.Inspection trusted() {
        return inspection(true, List.of(), true);
    }

    static Effect localAgent(AppModel model) {
        Effect effect = model.update(Command.AGENT);
        if (model.state().agents().popup().orElse(null) instanceof AgentPopup.Destination choice && choice.local()) {
            effect = model.update(Command.OPEN);
        }
        return effect;
    }

    /** {@code :} pressed, and the answer of the lookup given. */
    static void lookedUp(AppModel model, AgentLookup lookup) {
        Effect effect = localAgent(model);
        Effect.FindAgents find = (Effect.FindAgents) effect;
        model.agents().onAgentsFound(find.requestId(), lookup);
    }

    /** The editor open on a folder already trusted, with {@code installed} found and the first one chosen. */
    static void editing(AppModel model, List<AgentKind> installed) {
        lookedUp(model, AgentLookup.found(installed, trusted(), false));
        if (installed.size() > 1) {
            model.update(Command.OPEN);
        }
    }

    static void type(AppModel model, String text) {
        text.codePoints().forEach(c -> model.update(new Action.Type(c)));
    }

    /** The question typed and sent: the run's effect. */
    static Effect.AskAgent asked(AppModel model, String question) {
        type(model, question);
        return (Effect.AskAgent) model.update(Command.SAVE);
    }

    /** {@code :} on the overview, the folder trusted, Claude Code alone installed, and {@code question} asked. */
    static Effect.AskAgent askedClaude(AppModel model, String question) {
        editing(model, List.of(AgentKind.CLAUDE));
        return asked(model, question);
    }

    /** {@code question} asked with {@code n} about the clone of {@code repo}, from the agents screen and back. */
    static long askedIn(AppModel model, String repo, String question) {
        LocalClone clone = CloneFixtures.local(repo);
        model.onLocals(model.state().picker().requestId(), List.of(clone));
        model.update(Command.SHOW_AGENTS);
        model.update(Command.FORK);
        model.update(Command.HOME);
        while (!((AgentPopup.Picking) model.state().agents().popup().orElseThrow())
                .selected()
                .orElseThrow()
                .folder()
                .equals(clone.path())) {
            model.update(Command.MOVE_DOWN);
        }
        Effect.FindAgents find = (Effect.FindAgents) model.update(Command.OPEN);
        model.agents().onAgentsFound(find.requestId(), AgentLookup.found(List.of(AgentKind.CLAUDE), trusted(), false));
        long id = asked(model, question).runId();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE_OVERLAY);
        return id;
    }

    /** An agent the user resumed in the worktree of a Write task, on the branch {@code feat/<number>}. */
    static ResumedAgent resumedAgent(int number, String title, boolean working) {
        Path worktree = Path.of("/work/trees/luna-" + new UUID(0, number));
        return new ResumedAgent(
                new ResumedAgent.Pane(
                        AgentKind.CLAUDE,
                        "w1:p" + number,
                        "term_" + number,
                        worktree,
                        title,
                        new Tab.Look(Tab.State.READY, working, 1)),
                worktree,
                PullFixtures.GH_LUNA,
                Optional.of(CloneFixtures.CLONE),
                Optional.of("feat/" + number));
    }

    /** Checks for agents again, and answers with {@code found}. */
    static AppModel.Effect resumed(AppModel model, ResumedAgent... found) {
        AppModel.Effect.CheckAgents check =
                (AppModel.Effect.CheckAgents) model.agents().checkAgents();
        return model.agents().onResumed(check.requestId(), Optional.of(List.of(found)));
    }
}
