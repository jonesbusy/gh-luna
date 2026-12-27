package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.BranchDeletion;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.Kept;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** The agents in the worktrees popup and the branch picker: how each one stands, and what it keeps from going. */
class AgentPlacesTest {

    private static final AgentTask ONE = task(1, "Issue #7");
    private static final AgentTask TWO = task(2, "");
    private static final String KEPT_ONE = "Claude Code is working there (Issue #7). Esc, then ; shows it";

    /** A Write task whose ids are always the same, for the golden frames. */
    private static AgentTask task(int number, String context) {
        return new AgentTask(
                new UUID(0, number),
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                "session-" + number,
                context,
                Path.of("/work/trees/" + number));
    }

    private static AgentTasks.Recovered saved(AgentTask task, boolean write, Tab.State state, boolean working) {
        String id = task.session() + (write ? "w" : "r");
        return new AgentTasks.Recovered(
                task, write, new Tab("w1:" + id, "term_" + id, "gl-claude"), new Tab.Look(state, working, 1));
    }

    private static AgentTasks.Recovered working(AgentTask task) {
        return saved(task, true, Tab.State.READY, true);
    }

    private static AgentTasks.Recovered done(AgentTask task) {
        return saved(task, true, Tab.State.READY, false);
    }

    private static AppModel with(AgentTasks.Recovered... saved) {
        AppModel model = AgentFixtures.overview();
        find(model, saved);
        return model;
    }

    /** Agents found while the screen is up: git has not said yet what they have checked out. */
    private static void find(AppModel model, AgentTasks.Recovered... saved) {
        model.agents().recovered(model.state().agents().list().checkId(), List.of(saved));
        long read = model.agents().readsCheckouts();
        if (read != 0) {
            model.agents().onCheckouts(read, Map.of());
        }
    }

    private static void checkedOut(AppModel model, Map<AgentTask, String> branches) {
        Effect.ReadCheckouts read = Effects.find(model.agents().readCheckouts(), Effect.ReadCheckouts.class);
        Map<Path, AgentState.Checkout> found = new HashMap<>();
        branches.forEach((task, branch) -> found.put(task.folder(), checkout(task, Optional.of(branch))));
        model.agents().onCheckouts(read.requestId(), found);
    }

    /** What git says of the worktree of {@code task}: its folders are real ones, with their drive on Windows. */
    private static AgentState.Checkout checkout(AgentTask task, Optional<String> branch) {
        return new AgentState.Checkout(
                RepoPopup.Worktrees.realOf(task.folder()), RepoPopup.Worktrees.realOf(task.source()), branch);
    }

    private static GitWorktree tree(Path folder, String branch, boolean main) {
        return new GitWorktree(folder, Optional.of(branch), "abc", main, Optional.empty(), Optional.empty());
    }

    private static final GitWorktree MAIN = tree(CloneFixtures.CLONE, "main", true);
    private static final GitWorktree FIRST = tree(ONE.folder(), "feat/one", false);
    private static final GitWorktree SECOND = tree(TWO.folder(), "feat/two", false);
    private static final GitWorktree FREE = tree(Path.of("/work/trees/free"), "free", false);

    private static AppModel worktrees(AppModel model) {
        Effect.ReadClone read = assertInstanceOf(Effect.ReadClone.class, model.update(Command.WORKTREES));
        model.onWorktrees(read.requestId(), List.of(MAIN, FIRST, SECOND, FREE), List.of());
        return model;
    }

    private static RepoPopup.Worktrees trees(AppModel model) {
        return (RepoPopup.Worktrees) model.state().open().work().popup().orElseThrow();
    }

    private static final GitBranch ONE_BRANCH = held("feat/one", ONE);
    private static final GitBranch TWO_BRANCH = held("feat/two", TWO);

    private static GitBranch held(String name, AgentTask task) {
        return new GitBranch(
                name, true, List.of("origin"), false, Optional.of(task.folder().toString()), Optional.empty());
    }

    private static AppModel branches(AppModel model) {
        Effect.LoadBranches load = Effects.find(model.update(Command.BRANCHES), Effect.LoadBranches.class);
        long read = model.agents().readsCheckouts();
        if (read != 0) {
            model.agents().onCheckouts(read, Map.of());
        }
        model.onBranches(
                load.requestId(),
                List.of(
                        ONE_BRANCH,
                        TWO_BRANCH,
                        new GitBranch("free", true, List.of("origin"), false),
                        new GitBranch("main", true, List.of("origin"), false)));
        return model;
    }

    private static RepoPopup.Branches picker(AppModel model) {
        return (RepoPopup.Branches) model.state().open().work().popup().orElseThrow();
    }

    private static String row(AppModel model, String branch) {
        return ScreensGoldenTest.frame(model, 80, 24)
                .lines()
                .filter(line -> line.contains(" " + branch + " ") && !line.contains("Default"))
                .findFirst()
                .orElseThrow();
    }

    private static long id(AppModel model, AgentTask task) {
        return model.state().agents().runs().stream()
                .filter(run -> run.task().equals(Optional.of(task)))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static void ends(AppModel model, Conversation.Ending ending) {
        model.agents()
                .onAgentRecorded(
                        id(model, ONE),
                        new Conversation(
                                List.of(new Conversation.Turn("Go", "", ending, Optional.empty(), "it broke")),
                                false,
                                Optional.empty()));
    }

    /** Both popups follow the same agent through every state, while they are open. */
    @Test
    void eachStateShowsInBothPopupsAndFollowsTheAgent() {
        for (AppModel model : List.of(worktrees(with(working(ONE))), branches(with(working(ONE))))) {
            assertTrue(row(model, "feat/one").contains("⋯ working"), row(model, "feat/one"));
            assertFalse(row(model, "free").contains("working"));
            model.agents().onTabState(id(model, ONE), Tab.State.BLOCKED, false);
            assertTrue(row(model, "feat/one").contains("? needs you"), row(model, "feat/one"));
            model.agents().onTabState(id(model, ONE), Tab.State.READY, false);
            assertTrue(row(model, "feat/one").contains("✓ done"), row(model, "feat/one"));
            ends(model, Conversation.Ending.FAILED);
            assertTrue(row(model, "feat/one").contains("✗ failed"), row(model, "feat/one"));
            ends(model, Conversation.Ending.STOPPED);
            assertTrue(row(model, "feat/one").contains("! stopped"), row(model, "feat/one"));
            model.agents().onWorktreeGone(id(model, ONE));
            assertFalse(row(model, "feat/one").contains("stopped"), row(model, "feat/one"));
        }
    }

    @Test
    void aReadOnlyQuestionShowsOnTheCloneAndItsCurrentBranch() {
        AgentTasks.Recovered question = saved(TWO, false, Tab.State.READY, true);
        assertTrue(row(worktrees(with(question)), "main").contains("⋯ working"));
        AppModel model = branches(with(question));
        assertTrue(row(model, "main").contains("⋯ working"), row(model, "main"));
        assertFalse(row(model, "feat/two").contains("working"), "its worktree is the clone");
    }

    @Test
    void ofSeveralAgentsTheOneThatNeedsYouShowsThenTheOneAtWork() {
        AgentTask asked = new AgentTask(
                new UUID(0, 9), ONE.repo(), ONE.folder(), AgentKind.CLAUDE, "session-9", "", Path.of("/none"));
        AppModel model = worktrees(with(working(ONE), saved(asked, false, Tab.State.BLOCKED, false)));
        assertTrue(row(model, "feat/one").contains("? needs you"), row(model, "feat/one"));

        model = worktrees(with(working(ONE), saved(asked, false, Tab.State.READY, false)));
        assertTrue(row(model, "feat/one").contains("⋯ working"), "the newer one ended: " + row(model, "feat/one"));
    }

    @Test
    void ofSeveralThatEndedTheNewestShows() {
        AgentFixtures.MovingClock clock = new AgentFixtures.MovingClock(TestClock.FIXED.instant());
        AppModel model = AgentFixtures.overview(clock);
        AgentTask asked = new AgentTask(
                new UUID(0, 9), ONE.repo(), ONE.folder(), AgentKind.CLAUDE, "session-9", "", Path.of("/none"));
        find(model, working(ONE), saved(asked, false, Tab.State.READY, false));
        clock.advance(Duration.ofMinutes(1));
        ends(model, Conversation.Ending.STOPPED);
        worktrees(model);
        assertTrue(row(model, "feat/one").contains("! stopped"), "it was asked first and ended last");
    }

    @Test
    void aWorktreeWithAnAgentAtWorkIsNeitherMarkedNorRemoved() {
        AppModel model = worktrees(with(working(ONE), done(TWO)));
        model.update(Command.MOVE_DOWN);
        for (Command command : List.of(Command.MARK, Command.DELETE)) {
            assertEquals(Effect.NONE, model.update(command));
            assertTrue(trees(model).markedWorktrees().isEmpty());
            assertTrue(trees(model).list().proposed().isEmpty());
            assertEquals(KEPT_ONE, trees(model).list().note().orElseThrow().text());
        }
        model.update(Command.MARK_ALL);
        assertEquals(List.of(SECOND, FREE), trees(model).markedWorktrees(), "an agent that ended blocks nothing");
    }

    @Test
    void anAgentStartedAfterTheMarkKeepsItsWorktreeAndTheOthersGo() {
        AppModel model = worktrees(with(done(ONE)));
        model.update(Command.MARK_ALL);
        model.agents().onTabState(id(model, ONE), Tab.State.READY, true);

        model.update(Command.DELETE);
        CloneChange.RemoveWorktrees change = new CloneChange.RemoveWorktrees(
                List.of(SECOND, FREE), List.of(new Kept(ONE.folder().toString(), KEPT_ONE)));
        assertEquals(Optional.of(change), trees(model).list().proposed());
        assertTrue(ScreensGoldenTest.frame(model, 100, 30).contains("! stays: /work/trees/1"));
        assertEquals(
                change,
                assertInstanceOf(Effect.ChangeClone.class, model.update(Command.OPEN))
                        .change());
    }

    @Test
    void aBranchWithAnAgentAtWorkIsNeitherMarkedNorDeletedAnywhere() {
        AppModel model = branches(with(working(ONE), done(TWO)));
        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertTrue(picker(model).deletion().isEmpty());
        assertEquals(Optional.of(KEPT_ONE), picker(model).failure());
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("; shows it"), frame);

        model = branches(with(working(ONE), done(TWO)));
        model.update(new Action.Type(' '));
        assertTrue(picker(model).marked().isEmpty());
        assertEquals(Optional.of(KEPT_ONE), picker(model).failure());
        model.update(Command.MARK_ALL);
        assertEquals(List.of("feat/two", "free"), picker(model).marked());
    }

    @Test
    void anAgentStartedAfterTheMarkKeepsItsBranchAndTheOthersGo() {
        AppModel model = branches(with(done(ONE)));
        model.update(Command.MARK_ALL);
        model.agents().onTabState(id(model, ONE), Tab.State.READY, true);

        Effect.CountLostCommits count = assertInstanceOf(Effect.CountLostCommits.class, model.update(Command.DELETE));
        List<Kept> kept = List.of(new Kept("feat/one", KEPT_ONE));
        assertEquals(kept, picker(model).deletion().orElseThrow().kept());
        assertTrue(count.choices().stream()
                .flatMap(List::stream)
                .map(BranchDeletion::branch)
                .noneMatch("feat/one"::equals));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("! feat/one stays"));

        model.onLostCommits(count.requestId(), List.of(0, 0, 0));
        model.update(Command.OPEN);
        assertEquals(
                kept,
                assertInstanceOf(Effect.Run.class, model.update(Command.OPEN)).kept());
    }

    @Test
    void theBranchFollowsTheAgentThatSwitched() {
        AppModel model = branches(with(working(ONE)));
        checkedOut(model, Map.of(ONE, "free"));
        assertTrue(row(model, "free").contains("⋯ working"), row(model, "free"));
        assertFalse(row(model, "feat/one").contains("working"), row(model, "feat/one"));
    }

    @Test
    void anAgentWhoseBranchGitDidNotGiveKeepsTheListedOne() {
        AppModel model = branches(with(working(ONE)));
        Effect.ReadCheckouts read = Effects.find(model.agents().readCheckouts(), Effect.ReadCheckouts.class);
        model.agents().onCheckouts(read.requestId(), Map.of(ONE.folder(), checkout(ONE, Optional.empty())));
        model.update(new Action.Type(' '));
        assertEquals(Optional.of(KEPT_ONE), picker(model).failure());
    }

    @Test
    void anAgentOfAnotherCloneIsNotOnABranchOfTheSameName() {
        AgentTask elsewhere = new AgentTask(
                new UUID(0, 5),
                ONE.repo(),
                Path.of("/other/clone"),
                AgentKind.CLAUDE,
                "session-5",
                "",
                Path.of("/other/tree"));
        AppModel model = branches(with(working(elsewhere)));
        checkedOut(model, Map.of(elsewhere, "free"));
        assertFalse(row(model, "free").contains("working"), row(model, "free"));
    }

    @Test
    void worktrees80x24() throws IOException {
        AppModel model = worktrees(with(working(ONE), done(TWO)));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        ScreensGoldenTest.assertGolden("overview-worktrees-agents-80x24.txt", model, 80, 24);
    }

    @Test
    void branches80x24() throws IOException {
        AppModel model = branches(with(saved(ONE, true, Tab.State.BLOCKED, false), done(TWO)));
        ScreensGoldenTest.assertGolden("overview-branches-agents-80x24.txt", model, 80, 24);
    }
}
