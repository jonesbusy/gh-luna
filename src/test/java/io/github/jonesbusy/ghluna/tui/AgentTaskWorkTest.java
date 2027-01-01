package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.TaskWork;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** v and l on a Write task: the diff and the commits of its worktree, from its conversation and from the list. */
class AgentTaskWorkTest {

    private static final Path WORKTREE = Path.of("/work/trees/1");

    private static final AgentTask TASK = new AgentTask(
            new UUID(0, 1),
            PullFixtures.GH_LUNA,
            CloneFixtures.CLONE,
            AgentKind.CLAUDE,
            "session-1",
            "issue #7",
            WORKTREE);

    private static final Commit NEWER = commit("c", "Test the parser", 1);
    private static final Commit OLDER = commit("b", "Parse the header", 2);

    private static final TaskWork WORK = work(NEWER, OLDER);

    private static Commit commit(String letter, String headline, int hoursAgo) {
        return new Commit(letter.repeat(40), headline, "octocat", TestClock.NOW.minus(Duration.ofHours(hoursAgo)));
    }

    private static TaskWork work(Commit... commits) {
        return new TaskWork(
                Optional.of("a".repeat(40)),
                commits[0].sha(),
                new GitLog(List.of(commits), Map.of(), false, Set.of(), List.of()),
                List.of(
                        file(
                                "src/Parser.java",
                                "modified",
                                "@@ -1,2 +1,2 @@\n class Parser {\n-    // todo\n+    int at;"),
                        file("src/ParserTest.java", "added", "@@ -0,0 +1 @@\n+class ParserTest {}")));
    }

    private static FileDiff file(String path, String status, String patch) {
        return new FileDiff(path, "", status, 1, status.equals("added") ? 0 : 1, Optional.of(patch));
    }

    /** The agents screen, on the row of one agent that ended. */
    private static AppModel listed(boolean write) {
        AppModel model = AgentFixtures.overview();
        model.update(Command.SHOW_AGENTS);
        model.agents()
                .recovered(
                        model.state().agents().list().checkId(),
                        List.of(new AgentTasks.Recovered(
                                TASK,
                                write,
                                new Tab("w1:p1", "term_1", "gl-claude"),
                                new Tab.Look(Tab.State.READY, false, 1))));
        return model;
    }

    private static AppModel conversation() {
        AppModel model = listed(true);
        model.update(Command.OPEN);
        assertInstanceOf(AgentPopup.Showing.class, popup(model));
        return model;
    }

    private static AgentPopup popup(AppModel model) {
        return model.state().agents().popup().orElse(null);
    }

    private static AgentPopup.Work shown(AppModel model) {
        return assertInstanceOf(AgentPopup.Work.class, popup(model));
    }

    private static Effect.LoadTaskWork load(AppModel model, Command command) {
        return assertInstanceOf(Effect.LoadTaskWork.class, model.update(command));
    }

    private static void read(AppModel model, Command command, TaskWork work) {
        model.agents().onTaskWork(load(model, command).requestId(), work);
    }

    private static List<String> keys(AppModel model) {
        return AppView.hintsFor(model.state()).stream()
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
    }

    @Test
    void aWorktreeDiffTakesSearchKeysOverTheAgentsScreen() {
        AppModel model = listed(true);
        read(model, Command.VIEW_DIFF, WORK);
        model.update(Command.START_FILTER);
        assertTrue(model.state().agents().filtering());
        model.update(new Action.Paste("todo"));
        model.update(Command.OPEN);
        assertTrue(shown(model).diff().cursor() > 0);
        assertEquals("todo", shown(model).search().keyword());
        model.update(Command.CLOSE_OVERLAY);
        assertFalse(shown(model).search().active());
    }

    @Test
    void theDiffOfAConversationIsReadFromItsWorktreeAndEscGoesBack() {
        AppModel model = conversation();
        assertTrue(
                keys(model).containsAll(List.of("v diff", "l commits")),
                keys(model).toString());
        Effect.LoadTaskWork load = load(model, Command.VIEW_DIFF);
        assertEquals(WORKTREE, load.worktree());
        model.agents().onTaskWork(load.requestId(), WORK);
        assertEquals(Optional.of(WORK.files()), shown(model).diff().files());
        assertTrue(keys(model).contains("esc back"));

        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(AgentPopup.Showing.class, popup(model));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(null, popup(model));
        assertEquals(AppState.Screen.AGENTS, model.state().screen());
    }

    @Test
    void theRowOfATaskOpensTheSameAndEscGoesBackToIt() {
        AppModel model = listed(true);
        assertTrue(
                keys(model).containsAll(List.of("v diff", "l commits")),
                keys(model).toString());
        read(model, Command.VIEW_DIFF, WORK);
        assertTrue(keys(model).contains("esc close"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(null, popup(model));
        assertTrue(model.state().agents().selected().isPresent());
    }

    @Test
    void theCommitsAndTheDiffComeFromOneRead() {
        AppModel model = conversation();
        read(model, Command.HISTORY, WORK);
        assertTrue(shown(model).onCommits());
        assertEquals(Effect.NONE, model.update(Command.NEXT_TAB));
        assertFalse(shown(model).onCommits());
        assertEquals(Effect.NONE, model.update(Command.HISTORY));
        assertTrue(shown(model).onCommits());
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));
        assertFalse(shown(model).onCommits());
    }

    @Test
    void enterShowsTheDiffOfOneCommitAndEscGoesBackOneStepAtATime() {
        AppModel model = conversation();
        read(model, Command.HISTORY, WORK);
        model.update(Command.MOVE_DOWN);
        var load = assertInstanceOf(Effect.LoadLocalCommitDiff.class, model.update(Command.OPEN));
        assertEquals(WORKTREE, load.checkout());
        assertEquals(OLDER.sha(), load.sha());
        model.onDiff(load.requestId(), List.of(WORK.files().getFirst()));
        assertEquals(
                1,
                shown(model)
                        .commits()
                        .diff()
                        .orElseThrow()
                        .files()
                        .orElseThrow()
                        .size());
        assertTrue(keys(model).contains("esc back"));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.empty(), shown(model).commits().diff());
        assertEquals(Optional.of(OLDER), shown(model).commits().chosen());
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(AgentPopup.Showing.class, popup(model));
    }

    @Test
    void aRefreshKeepsWhatShowsAndTheCursors() {
        AppModel model = conversation();
        Effect.LoadTaskWork first = load(model, Command.VIEW_DIFF);
        model.agents().onTaskWork(first.requestId(), WORK);
        model.update(Command.MOVE_DOWN);
        int line = shown(model).diff().cursor();
        assertEquals(1, line);

        Effect.LoadTaskWork again = load(model, Command.REFRESH);
        assertEquals(Optional.of(WORK.files()), shown(model).diff().files(), "the old diff stays meanwhile");
        TaskWork newer = work(commit("d", "Fix the parser", 0), NEWER, OLDER);
        model.agents().onTaskWork(first.requestId(), newer);
        assertEquals(Optional.of(WORK), shown(model).read(), "an answer to the read before is dropped");
        model.agents().onTaskWork(again.requestId(), newer);
        assertEquals(line, shown(model).diff().cursor());
        assertEquals(Optional.of(NEWER), shown(model).commits().chosen(), "the cursor stays on its commit");

        model.agents().onTaskWorkFailure(load(model, Command.REFRESH).requestId(), "git is busy");
        assertEquals(Optional.of(newer.files()), shown(model).diff().files());
        assertEquals(Optional.of("git is busy"), shown(model).diff().failure());
    }

    @Test
    void anAnswerAfterThePopupClosedIsDropped() {
        AppModel model = listed(true);
        Effect.LoadTaskWork load = load(model, Command.VIEW_DIFF);
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onTaskWork(load.requestId(), WORK);
        assertEquals(null, popup(model));
    }

    @Test
    void aReadOnlyAgentHasNoWorkToShow() {
        AppModel model = listed(false);
        assertFalse(keys(model).contains("v diff"));
        assertEquals(Effect.NONE, model.update(Command.VIEW_DIFF));
        assertEquals(null, popup(model));
        assertTrue(model.state().agents().list().note().orElseThrow().text().startsWith("Read-only"));
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.HISTORY));
        assertTrue(((AgentPopup.Showing) popup(model)).note().orElseThrow().startsWith("Read-only"));
    }

    @Test
    void theWorktreeOfAnAgentResumedByTheUserCanBeRead() {
        AppModel model = AgentFixtures.overview();
        model.update(Command.SHOW_AGENTS);
        var agent = AgentFixtures.resumedAgent(3, "Fix the parser", true);
        AgentFixtures.resumed(model, agent);
        assertTrue(keys(model).contains("v diff"));
        assertEquals(agent.worktree(), load(model, Command.VIEW_DIFF).worktree());
    }

    private static void frames(String name, AppModel model) throws IOException {
        assertGolden("agent-work-" + name + "-60x16.txt", model, 60, 16);
        assertGolden("agent-work-" + name + "-80x24.txt", model, 80, 24);
        assertGolden("agent-work-" + name + "-120x24.txt", model, 120, 24);
    }

    @Test
    void framesOfTheWork() throws IOException {
        AppModel model = conversation();
        long id = load(model, Command.VIEW_DIFF).requestId();
        assertGolden("agent-work-loading-80x24.txt", model, 80, 24);
        model.agents().onTaskWork(id, WORK);
        frames("diff", model);
        model.update(Command.NEXT_TAB);
        frames("commits", model);
    }

    @Test
    void framesWithoutAllOfTheWork() throws IOException {
        AppModel model = conversation();
        long id = load(model, Command.VIEW_DIFF).requestId();
        model.agents().onTaskWorkFailure(id, "There is no worktree at " + WORKTREE);
        assertGolden("agent-work-gone-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        read(
                model,
                Command.VIEW_DIFF,
                new TaskWork(
                        Optional.empty(),
                        NEWER.sha(),
                        new GitLog(List.of(), Map.of(), false, Set.of(), List.of()),
                        WORK.files()));
        assertGolden("agent-work-unknown-start-80x24.txt", model, 80, 24);
    }

    @Test
    void writeConversationShowsWorkKeysAndEscInsideThePopup() {
        AppModel model = conversation();
        assertWorkKeys(model);
        model.update(Command.DELETE);
        assertTrue(assertInstanceOf(AgentPopup.Showing.class, popup(model))
                .removal()
                .isPresent());
        assertWorkKeys(model);
    }

    private static void assertWorkKeys(AppModel model) {
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(
                frame.lines()
                        .anyMatch(line -> line.contains("diff")
                                && line.contains("commits")
                                && line.contains("esc")
                                && line.contains("│")),
                frame);
    }
}
