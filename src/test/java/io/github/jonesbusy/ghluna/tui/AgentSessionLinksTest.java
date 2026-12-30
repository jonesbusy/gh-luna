package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** From an issue or a pull request to the agent sessions on it, and back: the mark in the lists, and J both ways. */
class AgentSessionLinksTest {

    private static final AgentTask TASK = AgentTask.plan(
            PullFixtures.GH_LUNA,
            CloneFixtures.CLONE,
            AgentKind.CLAUDE,
            "Issue #7",
            new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
    private static final Linked FIX =
            PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 42, "Add the thing", WorkItem.State.OPEN);

    /** A conversation found again in Herdr. */
    private static AgentTasks.Recovered saved(AgentTask task, boolean write, Tab.State state, boolean working) {
        String id = task.id().substring(0, 4);
        return new AgentTasks.Recovered(
                task, write, new Tab("w1:" + id, "term_" + id, "gl-claude"), new Tab.Look(state, working, 1));
    }

    private static AgentTasks.Recovered working(AgentTask task) {
        return saved(task, true, Tab.State.READY, true);
    }

    private static AgentTask reading(String context) {
        return AgentTask.plan(
                PullFixtures.GH_LUNA,
                CloneFixtures.CLONE,
                AgentKind.CLAUDE,
                context,
                new WorktreeFolders(CloneFixtures.ROOT.resolve("worktrees")));
    }

    private static AppModel with(AgentTasks.Recovered... saved) {
        AppModel model = overview();
        model.agents().recovered(model.state().agents().list().checkId(), List.of(saved));
        return model;
    }

    private static AppModel issues(AgentTasks.Recovered... saved) {
        AppModel model = with(saved);
        model.update(Command.TAB_ISSUES);
        return model;
    }

    /** The issue screen on #7, with what GitHub links to it. */
    private static AppModel issue(List<Linked> linked, AgentTasks.Recovered... saved) {
        AppModel model = issues(saved);
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));
        model.onIssueLinked(load.requestId(), 7, linked);
        return model;
    }

    private static Optional<Long> shown(AppModel model) {
        return model.state()
                .agents()
                .popup()
                .filter(AgentPopup.Showing.class::isInstance)
                .map(popup -> ((AgentPopup.Showing) popup).runId());
    }

    private static PullPopup.Links list(AppModel model) {
        return assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
    }

    private static AgentQuestion run(AppModel model) {
        return model.state().agents().runs().getLast();
    }

    private static String row(AppModel model, int width) {
        return ScreensGoldenTest.frame(model, width, 24)
                .lines()
                .filter(line -> line.contains("● #7"))
                .findFirst()
                .orElseThrow();
    }

    private static boolean hinted(AppModel model, String key, String label) {
        return AppView.hintsFor(model.state()).contains(new KeyMap.Hint(key, label));
    }

    @Test
    void openingARepositoryLooksForSessions() {
        AppModel model = overview();
        Effect.Batch batch = assertInstanceOf(Effect.Batch.class, model.update(Command.REFRESH));
        assertTrue(batch.effects().stream().anyMatch(Effect.CheckAgents.class::isInstance), batch.toString());
    }

    @Test
    void theIssueIsMarkedOnceUntilTheLastSessionStops() {
        AppModel model = issues(working(TASK), saved(reading("Issue #7"), false, Tab.State.READY, true));
        assertEquals(2, row(model, 80).split("agent", -1).length, row(model, 80));
        assertTrue(row(model, 80).contains("⋯ agent "));
        assertTrue(row(model, 60).contains("⋯ "), "a narrow row keeps the symbol");

        List<Long> ids =
                model.state().agents().runs().stream().map(AgentQuestion::id).toList();
        model.agents().onTabState(ids.getFirst(), Tab.State.GONE, false);
        assertTrue(row(model, 80).contains("⋯ agent "), "one still works");
        model.agents().onTabState(ids.getLast(), Tab.State.GONE, false);
        assertFalse(row(model, 80).contains("agent"), row(model, 80));
    }

    @Test
    void aSessionThatEndedOrIsOnAnotherItemLeavesTheRowUnmarked() {
        AppModel model = issues(
                saved(TASK, true, Tab.State.READY, false),
                working(reading("Issue #70")),
                working(reading("")),
                working(reading("failed job #7")));
        assertFalse(row(model, 80).contains("agent"), row(model, 80));
    }

    @Test
    void aSessionThatNeedsTheUserSaysSo() {
        AppModel model = issues(working(TASK), saved(reading("Issue #7"), false, Tab.State.BLOCKED, false));
        assertTrue(row(model, 80).contains("? agent "), row(model, 80));
    }

    @Test
    void aPullRequestIsMarkedByItsSession() {
        AppModel model = with(working(reading("PR #42")));
        model.update(Command.TAB_PULLS);
        assertTrue(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "));
    }

    @Test
    void jGoesFromTheIssueToItsSessionAndBack() {
        AppModel model = issue(List.of(), working(TASK));
        assertTrue(hinted(model, "J", "linked"));

        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertEquals(Optional.of(run(model).id()), shown(model));
        assertTrue(hinted(model, "J", "links"));

        assertEquals(Effect.NONE, model.update(Command.LINKED), "the issue is under the session: nothing to ask");
        assertEquals(Optional.empty(), shown(model));
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
        assertTrue(model.state().open().work().conversation().isEmpty(), "going back and forth piles nothing up");

        model.update(Command.CLOSE_OVERLAY);
        assertFalse(model.state().open().work().detailOpen());
    }

    @Test
    void aSessionAndALinkedPullRequestOpenTheList() {
        AppModel model = issue(List.of(FIX), working(TASK));

        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertEquals(List.of(run(model).id()), list(model).sessions());
        assertEquals(List.of(FIX), list(model).items());
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains("⋯ session"), frame);
        assertTrue(frame.contains("Claude Code working"), frame);

        model.update(Command.OPEN);
        assertEquals(Optional.of(run(model).id()), shown(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty(), "Esc comes back to the issue, not to the list");

        model.update(Command.LINKED);
        model.update(Command.MOVE_DOWN);
        assertEquals(
                42,
                assertInstanceOf(Effect.LoadPull.class, model.update(Command.OPEN))
                        .number());
    }

    @Test
    void theListOpensOnTheSessionsBeforeGitHubAnswersThenFills() {
        AppModel model = issues(working(TASK));
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));

        model.update(Command.LINKED);
        assertTrue(list(model).unread().isPresent());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("Still asking GitHub for the linked"));

        model.onIssueLinked(load.requestId(), 7, List.of(FIX));
        assertEquals(List.of(FIX), list(model).items());
        assertTrue(list(model).unread().isEmpty());
        assertTrue(list(model).session().isPresent(), "the cursor stays on the session");
    }

    @Test
    void jOnAListedIssueOpensItsSessionAndFromThereTheIssue() {
        AppModel model = issues(working(TASK));
        assertTrue(hinted(model, "J", "session"));

        model.update(Command.LINKED);
        assertEquals(Optional.of(run(model).id()), shown(model));

        Effect.ResolveReference asked = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.LINKED));
        assertEquals(7, asked.number());
        model.onReference(asked.requestId(), WorkItem.Kind.ISSUE);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());
        assertTrue(hinted(model, "esc", "back to the answer"));

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.of(run(model).id()), shown(model));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(shown(model).isEmpty());
        assertFalse(model.state().open().work().detailOpen());
        assertEquals(Section.ISSUES, model.state().open().work().section());
    }

    @Test
    void jOnAListedIssueWithSeveralSessionsOpensItWithTheList() {
        AppModel model = issues(working(TASK), saved(reading("Issue #7"), false, Tab.State.READY, false));

        assertInstanceOf(Effect.LoadIssue.class, model.update(Command.LINKED));
        assertEquals(2, list(model).sessions().size());
    }

    @Test
    void jOnAListedIssueWithoutSessionSaysSo() {
        AppModel model = issues();
        assertFalse(hinted(model, "J", "session"));
        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("No agent session is on #7"));
    }

    @Test
    void aPullRequestFindsTheSessionOfTheIssueItCloses() {
        Linked closes = PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN);
        AppModel model = PullFixtures.linkedPull(List.of(closes));
        model.agents().recovered(model.state().agents().list().checkId(), List.of(working(TASK)));

        model.update(Command.LINKED);
        assertEquals(1, list(model).sessions().size());
        assertEquals(List.of(closes), list(model).items());
    }

    @Test
    void aPullRequestFindsTheTaskThatNamesIt() {
        AppModel model = PullFixtures.linkedPull(List.of());
        model.agents().recovered(model.state().agents().list().checkId(), List.of(working(TASK)));
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id,
                        new Conversation(
                                List.of(new Conversation.Turn(
                                        "Work on it",
                                        "Opened https://github.com/octocat/gh-luna/pull/42",
                                        Conversation.Ending.DONE,
                                        Optional.empty(),
                                        "")),
                                false,
                                Optional.empty()));

        model.update(Command.LINKED);
        assertEquals(Optional.of(id), shown(model));

        model.update(Command.LINKED);
        assertEquals(
                List.of(7, 42),
                ((AgentPopup.Showing) model.state().agents().popup().orElseThrow())
                        .links().list().orElseThrow().rows().stream()
                                .map(row -> row.reference().number())
                                .toList());
    }

    @Test
    void jOnTheAgentsScreenOpensTheIssueAndEscComesBack() {
        AppModel model = with(working(TASK));
        model.update(Command.SHOW_AGENTS);
        assertTrue(hinted(model, "J", "linked"));

        Effect.ResolveReference asked = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.LINKED));
        model.onReference(asked.requestId(), WorkItem.Kind.ISSUE);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(shown(model).isPresent());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Screen.AGENTS, model.state().screen());
    }

    @Test
    void jIsOfferedForWhatTheAnswerNamesAndForThePullRequestOfTheBranch() {
        AppModel model = with(working(reading("")));
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id,
                        new Conversation(
                                List.of(new Conversation.Turn(
                                        "Look", "It is #12", Conversation.Ending.DONE, Optional.empty(), "")),
                                false,
                                Optional.empty()));
        model.update(Command.SHOW_AGENTS);
        assertTrue(hinted(model, "J", "linked"));

        AgentTask task = reading("");
        model = with(working(task));
        model.onPulls(model.state().open().listsId(), new Items.Ready(List.of(onBranch(task.branch()))));
        model.update(Command.SHOW_AGENTS);
        assertTrue(hinted(model, "J", "linked"));
        model.update(Command.OPEN);
        assertTrue(hinted(model, "J", "links"), AppView.hintsFor(model.state()).toString());
    }

    private static WorkItem onBranch(String branch) {
        WorkItem item = PullFixtures.item(42);
        return new WorkItem(
                item.kind(),
                item.repo(),
                item.number(),
                item.title(),
                item.author(),
                item.state(),
                item.draft(),
                Optional.of(branch),
                List.of(),
                item.updatedAt(),
                item.url());
    }

    @Test
    void jOnARunAboutNothingSaysSo() {
        AppModel model = with(working(reading("")));
        model.update(Command.SHOW_AGENTS);
        assertFalse(hinted(model, "J", "linked"));
        assertEquals(Effect.NONE, model.update(Command.LINKED));
        assertTrue(model.state().agents().list().note().isPresent());
        assertTrue(shown(model).isEmpty());
    }

    @Test
    void aQuestionAskedOnTheIssueIsAboutIt() {
        AppModel model = issues();
        Effect.LoadIssue load = assertInstanceOf(Effect.LoadIssue.class, model.update(Command.OPEN));
        model.onIssueFailure(load.requestId(), 7, IssueScreen.Part.HEAD, "offline");
        model.onIssueFailure(load.requestId(), 7, IssueScreen.Part.COMMENTS, "offline");
        AgentFixtures.editing(model, List.of(AgentKind.CLAUDE));
        AgentFixtures.asked(model, "Where is it?");
        assertEquals(7, run(model).item().orElseThrow().number());
        model.agents().onAgentEvents(run(model).id(), List.of(new AgentEvent.Done()));
        assertEquals(7, run(model).item().orElseThrow().number());
    }

    @Test
    void markedIssues80x24() throws IOException {
        ScreensGoldenTest.assertGolden("issues-agent-80x24.txt", issues(working(TASK)), 80, 24);
    }

    @Test
    void markedIssues60x16() throws IOException {
        ScreensGoldenTest.assertGolden("issues-agent-60x16.txt", issues(working(TASK)), 60, 16);
    }

    @Test
    void sessionAndLinkedPullRequest80x24() throws IOException {
        AppModel model = issue(List.of(FIX), working(TASK));
        model.update(Command.LINKED);
        ScreensGoldenTest.assertGolden("issue-sessions-80x24.txt", model, 80, 24);
    }

    @Test
    void aNewQuestionAfterAWriteTaskIsAboutTheClone() {
        AppModel model = with(saved(TASK, true, Tab.State.READY, false));
        assertFalse(run(model).folder().equals(CloneFixtures.CLONE), "the task has a worktree of its own");
        model.agents().onWorktreeGone(run(model).id());
        model.update(Command.SHOW_AGENTS);

        model.update(Command.FORK);
        assertEquals(
                CloneFixtures.CLONE,
                assertInstanceOf(Effect.FindAgents.class, model.update(Command.OPEN))
                        .folder(),
                "on the list");
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.OPEN);
        assertEquals(
                CloneFixtures.CLONE,
                assertInstanceOf(Effect.FindAgents.class, model.update(Command.FORK))
                        .folder(),
                "in its answer");
    }

    @Test
    void aPullRequestFindsTheTaskThatNamesItBetweenBackticks() {
        AppModel model = PullFixtures.linkedPull(List.of());
        model.agents().recovered(model.state().agents().list().checkId(), List.of(working(TASK)));
        long id = run(model).id();
        model.agents()
                .onAgentRecorded(
                        id,
                        new Conversation(
                                List.of(new Conversation.Turn(
                                        "Work on it", "Opened `#42`", Conversation.Ending.DONE, Optional.empty(), "")),
                                false,
                                Optional.empty()));

        model.update(Command.LINKED);
        assertEquals(Optional.of(id), shown(model));
    }

    /** git says the worktree of every run has {@code branch} checked out. */
    private static void checkedOut(AppModel model, String branch) {
        Effect.ReadCheckouts read = Effects.find(model.agents().readCheckouts(), Effect.ReadCheckouts.class);
        Map<Path, AgentState.Checkout> found = new HashMap<>();
        read.folders()
                .forEach((folder, clone) ->
                        found.put(folder, new AgentState.Checkout(folder, clone, Optional.of(branch))));
        model.agents().onCheckouts(read.requestId(), found);
    }

    /** The pull requests tab, with #42 from {@code branch}. The recovery's own read of the checkouts is answered. */
    private static AppModel pulls(WorkItem pull, AgentTasks.Recovered saved) {
        AppModel model = overview();
        Effect started = model.agents().recovered(model.state().agents().list().checkId(), List.of(saved));
        model.agents()
                .onCheckouts(Effects.find(started, Effect.ReadCheckouts.class).requestId(), Map.of());
        model.onPulls(model.state().open().listsId(), new Items.Ready(List.of(pull)));
        model.update(Command.TAB_PULLS);
        return model;
    }

    @Test
    void aPullRequestIsMarkedByTheTaskThatSwitchedToItsBranch() {
        AppModel model = pulls(onBranch("feat/topic"), working(TASK));
        assertFalse(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "));
        assertFalse(hinted(model, "J", "session"));

        checkedOut(model, "feat/topic");
        assertTrue(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "));
        assertTrue(hinted(model, "J", "session"));
        model.update(Command.LINKED);
        assertEquals(Optional.of(run(model).id()), shown(model));
        assertTrue(hinted(model, "J", "links"), "and J there lists the pull request");
        model.update(Command.CLOSE_OVERLAY);

        checkedOut(model, "feat/next");
        assertFalse(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "), "it moved on");
    }

    @Test
    void aForksBranchOfTheSameNameIsNotMarked() {
        WorkItem own = onBranch("feat/topic");
        WorkItem fork = new WorkItem(
                own.kind(),
                own.repo(),
                own.number(),
                own.title(),
                own.author(),
                own.state(),
                own.draft(),
                own.branch(),
                own.labels(),
                own.updatedAt(),
                own.url(),
                own.labelColors(),
                own.pinned(),
                own.family(),
                own.assignees(),
                own.createdAt(),
                own.review(),
                own.checks(),
                own.stack(),
                true);
        AppModel model = pulls(fork, working(TASK));
        checkedOut(model, "feat/topic");
        assertFalse(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "));
        assertFalse(hinted(model, "J", "session"));
    }

    @Test
    void aReadOnlyQuestionOnTheBranchDoesNotMarkItsPullRequest() {
        AppModel model = pulls(onBranch("feat/topic"), saved(reading(""), false, Tab.State.READY, true));
        checkedOut(model, "feat/topic");
        assertFalse(ScreensGoldenTest.frame(model, 100, 24).contains("⋯ agent "));
    }

    @Test
    void theCheckoutsAreReadAgainWhenTheAgentDidSomethingOneReadAtATime() {
        AppModel model = with(working(TASK));
        // The recovery asked already: what happens meanwhile waits for its answer
        long first = model.agents().readsCheckouts();
        assertEquals(Effect.NONE, model.agents().onTabState(run(model).id(), Tab.State.BLOCKED, false));
        assertEquals(Effect.NONE, model.agents().onCheckouts(first + 1000, Map.of()), "another read's answer");
        Effect again = model.agents().onCheckouts(first, Map.of());
        long second = assertInstanceOf(Effect.ReadCheckouts.class, again).requestId();
        assertEquals(Effect.NONE, model.agents().onCheckouts(second, Map.of()));
        assertInstanceOf(
                Effect.ReadCheckouts.class, model.agents().onTabState(run(model).id(), Tab.State.READY, true));
    }

    @Test
    void openingWorkCancelsThePendingJumpEvenAfterEsc() {
        AppModel model = with(working(TASK));
        model.update(Command.SHOW_AGENTS);
        model.update(Command.OPEN);
        Effect.ResolveReference asked = assertInstanceOf(Effect.ResolveReference.class, model.update(Command.LINKED));
        assertInstanceOf(Effect.LoadTaskWork.class, model.update(Command.VIEW_DIFF));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Effect.NONE, model.onReference(asked.requestId(), WorkItem.Kind.ISSUE));
        assertTrue(shown(model).isPresent());
    }
}
