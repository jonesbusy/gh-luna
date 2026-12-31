package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.AgentFixtures.askedClaude;
import static io.github.jonesbusy.ghluna.tui.AgentFixtures.overview;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.CloudRuns;
import io.github.jonesbusy.ghluna.github.CloudSession;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Copilot's work on GitHub on the agents screen: beside the local runs, with confirmed follow-ups. */
class AgentCloudTest {

    private static final RepoRef REPO = PullFixtures.GH_LUNA;
    private static final RepoRef OTHER = new RepoRef("octocat", "other");
    private static final Instant NOW = TestClock.NOW;
    private static final String SESSION = "5d6e7f80-0000-4000-8000-000000000001";

    private static CloudRun run(
            CloudRun.Kind kind, String id, RepoRef repo, CloudRun.State state, String title, int hours, int pull) {
        Instant created = NOW.minus(Duration.ofHours(hours));
        return new CloudRun(
                kind,
                id,
                Optional.ofNullable(repo),
                title,
                state,
                created,
                created.plus(Duration.ofMinutes(4)),
                pull == 0 ? Optional.empty() : Optional.of("copilot/fix"),
                pull == 0
                        ? Optional.empty()
                        : Optional.of(new CloudRun.Pull(
                                new ItemRef(repo, pull),
                                title,
                                "open",
                                false,
                                ReviewDecision.NONE,
                                kind == CloudRun.Kind.TASK)),
                "https://github.com/" + id);
    }

    private static final CloudRun TASK =
            run(CloudRun.Kind.TASK, "task", OTHER, CloudRun.State.COMPLETED, "Fix the native build", 3, 7);
    private static final CloudRun WAITING =
            run(CloudRun.Kind.TASK, "waiting", null, CloudRun.State.WAITING_FOR_USER, "Which\u001b[31m one?", 5, 0);
    private static final CloudRun WORKING =
            run(CloudRun.Kind.REVIEW, "working", REPO, CloudRun.State.IN_PROGRESS, "Edit more", 1, 42);
    private static final CloudRun REVIEW =
            run(CloudRun.Kind.REVIEW, "review", REPO, CloudRun.State.COMPLETED, "Sort the inbox", 2, 41);

    private static CloudRuns all() {
        return new CloudRuns(Optional.of(List.of(TASK, WAITING)), List.of(WORKING, REVIEW), true, List.of());
    }

    private static AgentState agents(AppModel model) {
        return model.state().agents();
    }

    private static Effect.CheckAgents opened(AppModel model) {
        Effect.CheckAgents check = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        model.agents().onAgentsChecked(check.requestId(), Optional.empty());
        return check;
    }

    private static AppModel listed() {
        AppModel model = overview();
        model.agents().onCloudRuns(opened(model).requestId(), all());
        return model;
    }

    private static List<String> rows(AppModel model) {
        return agents(model).rows().stream()
                .map(row -> row instanceof CloudRow cloud ? cloud.run().id() : "local")
                .toList();
    }

    private static CloudRow selected(AppModel model) {
        return (CloudRow) agents(model).selectedRow().orElseThrow();
    }

    private static void select(AppModel model, String id) {
        model.update(Command.HOME);
        for (int at = rows(model).indexOf(id); at > 0; at--) {
            model.update(Command.MOVE_DOWN);
        }
        assertEquals(id, selected(model).run().id());
    }

    private static String note(AppModel model) {
        return agents(model).list().note().orElseThrow().text();
    }

    private static void filter(AppModel model, String keyword) {
        model.update(Command.START_FILTER);
        AgentFixtures.type(model, keyword);
    }

    @Test
    void theOpenRepositoryIsLookedAtForReviewsAndTheRowsMixWithLocalRuns() {
        AppModel model = overview();
        long local = askedClaude(model, "One?").runId();
        model.agents().onAgentEvents(local, List.of(new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);

        Effect.CheckAgents check = opened(model);
        assertEquals(List.of(REPO), check.repos());
        assertTrue(agents(model).cloud().loading());
        model.agents().onCloudRuns(check.requestId(), all());

        assertEquals(List.of("waiting", "local", "working", "review", "task"), rows(model));
        assertEquals(local, agents(model).selected().orElseThrow().id(), "the late rows leave the cursor on its run");
        assertEquals(0, agents(model).running(), "work on GitHub takes no place of a run here");
        assertFalse(agents(model).cloud().loading());
    }

    @Test
    void aPageLeavesTheCursorAndTheRemainingTasksUntilTheLastAnswer() {
        AppModel model = listed();
        select(model, "task");
        long selected = selected(model).id();
        var read = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH));
        var page = new CloudRuns(Optional.of(List.of(WAITING)), List.of(), true, List.of());
        model.agents().onCloudProgress(read.requestId(), page);
        assertTrue(agents(model).cloud().loading());
        assertEquals(selected, selected(model).id());
        assertEquals(4, rows(model).size());
        model.agents().onCloudRuns(read.requestId(), all());
        assertEquals(selected, selected(model).id());
        assertFalse(agents(model).cloud().loading());
    }

    @Test
    void pollingStopsAfterThreeReadsOrAnErrorAndNeverChecksLocalAgents() {
        AppModel model = overview();
        long id = opened(model).requestId();
        for (int i = 0; i < 3; i++) {
            var wait = assertInstanceOf(Effect.WaitCloud.class, model.agents().onCloudRuns(id, all()));
            assertEquals(Duration.ofMinutes(1), wait.delay());
            var read = assertInstanceOf(Effect.ReadCloud.class, model.agents().onCloudPoll(wait.requestId()));
            assertEquals(Effect.NONE, model.agents().onCloudPoll(wait.requestId()));
            id = read.requestId();
        }
        assertEquals(Effect.NONE, model.agents().onCloudRuns(id, all()));
        var manual = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH));
        assertEquals(
                Effect.NONE,
                model.agents()
                        .onCloudRuns(
                                manual.requestId(),
                                new CloudRuns(all().tasks(), all().reviews(), true, List.of("rate limit"))));
        assertEquals(Effect.NONE, model.agents().onCloudPoll(manual.requestId()));
    }

    @Test
    void leavingAgentsOrFilteringOutActiveWorkStopsPolling() {
        AppModel model = overview();
        var wait = assertInstanceOf(
                Effect.WaitCloud.class, model.agents().onCloudRuns(opened(model).requestId(), all()));
        filter(model, "is:done");
        assertEquals(Effect.NONE, model.agents().onCloudPoll(wait.requestId()));
        model.update(Command.CLOSE_OVERLAY);
        var refresh = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH));
        model.agents().onCloudRuns(refresh.requestId(), all());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Effect.NONE, model.agents().onCloudPoll(refresh.requestId()));
    }

    @Test
    void openingAnotherRepositoryReadsAgainAndOnlyThatAnswerCounts() {
        AppModel model = overview();
        long old = opened(model).requestId();
        model.agents().onCloudProgress(old, all());
        select(model, "task");
        var read = Effects.find(model.update(Command.LINKED), Effect.CheckAgents.class);
        assertEquals(List.of(OTHER, REPO), read.repos());
        model.agents().onCloudRuns(old, all());
        assertTrue(agents(model).cloud().loading());
        assertEquals(Effect.NONE, model.agents().onCloudRuns(read.requestId(), all()), "no polling off the screen");
        assertFalse(agents(model).cloud().loading());
    }

    @Test
    void aQuestionAboutARowPutsTheNextCheckOff() {
        AppModel model = overview();
        long id = opened(model).requestId();
        model.agents().onCloudRuns(id, all());
        select(model, "task");
        model.update(Command.DELETE);
        assertInstanceOf(Effect.WaitCloud.class, model.agents().onCloudPoll(id));
        assertFalse(agents(model).cloud().loading());
        model.update(Command.CLOSE_OVERLAY);
        assertInstanceOf(Effect.ReadCloud.class, model.agents().onCloudPoll(id));
    }

    @Test
    void signingOutKeepsWhatWasTakenOffTheList() {
        AppModel model = listed();
        select(model, "task");
        model.update(Command.DELETE);
        model.update(Command.OPEN);
        var hidden = agents(model).cloud().hidden();
        assertEquals(1, hidden.size());
        model.agents().cloudAccount(Optional.empty());
        assertEquals(hidden, agents(model).cloud().hidden());
    }

    @Test
    void changingAccountClearsCloudRowsAndRejectsInFlightPages() {
        AppModel model = overview();
        model.agents().cloudAccount(Optional.of("first"));
        long id = opened(model).requestId();
        model.agents().onCloudProgress(id, all());
        select(model, "task");
        model.update(Command.OPEN);
        model.agents().cloudAccount(Optional.of("second"));
        model.agents().onCloudRuns(id, all());
        assertTrue(agents(model).popup().isEmpty());
        assertTrue(rows(model).isEmpty());
        long next = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH))
                .requestId();
        model.agents().onCloudProgress(next, all());
        model.agents().onCloudSignOut(next, "Sign in");
        model.agents().onCloudProgress(next, all());
        assertTrue(rows(model).isEmpty());
        assertEquals(Optional.of("Sign in"), agents(model).cloud().failure());
    }

    @Test
    void aTaskWithoutABranchOrAPullRequestMayBeASyncedCliSession() {
        AppModel model = listed();
        select(model, "waiting");
        assertEquals("✦ Copilot", selected(model).agentName());
        assertEquals("task", selected(model).mode());
        assertEquals("Copilot task", selected(model).place());
        select(model, "task");
        assertEquals("✦ Copilot", selected(model).agentName());
        assertEquals("cloud", selected(model).mode());
        select(model, "review");
        assertEquals("review", selected(model).mode(), "a review is never a session of the CLI");
    }

    /** Copilot's task that opened #42 of the repository on screen, listed once the agents were read. */
    private static void withTaskOnPull42(AppModel model) {
        CloudRun task = run(CloudRun.Kind.TASK, "mine", REPO, CloudRun.State.COMPLETED, "Edit more", 3, 42);
        CloudRun elsewhere = run(CloudRun.Kind.TASK, "other", OTHER, CloudRun.State.COMPLETED, "Edit more", 3, 42);
        CloudRun review = run(CloudRun.Kind.REVIEW, "seen", REPO, CloudRun.State.COMPLETED, "Edit more", 1, 42);
        model.agents()
                .onCloudRuns(
                        agents(model).list().checkId(),
                        new CloudRuns(
                                Optional.of(List.of(elsewhere, task, WAITING)), List.of(review), true, List.of()));
    }

    private static CloudRow shownTask(AppModel model) {
        var popup =
                assertInstanceOf(AgentPopup.Cloud.class, agents(model).popup().orElseThrow());
        return agents(model).cloud().row(popup.rowId()).orElseThrow();
    }

    private static List<String> keys(AppModel model) {
        return AppView.hintsFor(model.state()).stream().map(KeyMap.Hint::key).toList();
    }

    @Test
    void jOnAPullRequestShowsTheTaskGitHubLinksToItAndComesBack() {
        AppModel model = PullFixtures.linkedPull(List.of());
        withTaskOnPull42(model);
        assertTrue(keys(model).contains("J"));

        var load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.LINKED));
        assertEquals("mine", load.taskId(), "neither another repository's #42 nor a review of this one");
        assertEquals("mine", shownTask(model).run().id());
        assertTrue(keys(model).containsAll(List.of("R", "J", ";")));
        assertFalse(keys(model).contains("del"), "the list is not on view");
        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertEquals("mine", shownTask(model).run().id());

        assertEquals(Effect.NONE, model.update(Command.LINKED), "the pull request is under the task");
        assertTrue(agents(model).popup().isEmpty());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());

        model.update(Command.LINKED);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).popup().isEmpty());
        assertEquals(Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void rOnTheTaskOfThePullRequestOnScreenWritesThereWithoutReadingItAgain() {
        AppModel model = PullFixtures.linkedPull(List.of());
        withTaskOnPull42(model);
        model.update(Command.LINKED);
        assertEquals(Effect.NONE, model.update(Command.REPLY));
        var draft = assertInstanceOf(
                PullPopup.Compose.class, model.state().detailPopup().orElseThrow());
        assertTrue(draft.followUp());
    }

    @Test
    void anIssueFindsTheTaskOfThePullRequestThatClosesItAndNoOther() {
        Linked closing = PullFixtures.linked(WorkItem.Kind.PULL_REQUEST, 42, "Edit more", WorkItem.State.OPEN);
        AppModel model = IssueFixtures.linkedIssue(List.of(closing));
        withTaskOnPull42(model);
        model.update(Command.LINKED);
        var links = assertInstanceOf(
                PullPopup.Links.class, model.state().detailPopup().orElseThrow());
        assertEquals(1, links.sessions().size());
        assertEquals(List.of(closing), links.items());

        model.update(Command.OPEN);
        assertEquals("mine", shownTask(model).run().id());
        model.update(Command.LINKED);
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(7, model.state().open().work().issue().orElseThrow().number());

        AppModel mentioned = IssueFixtures.linkedIssue(List.of(new Linked(
                WorkItem.Kind.PULL_REQUEST,
                REPO,
                42,
                "Edit more",
                WorkItem.State.OPEN,
                "",
                Linked.Relation.MENTIONED_IN)));
        withTaskOnPull42(mentioned);
        mentioned.update(Command.LINKED);
        assertTrue(agents(mentioned).popup().isEmpty(), "a mention does not make it the issue's work");
    }

    @Test
    void theAgentsScreenOpensOnTheTaskShownOverAnItem() {
        AppModel model = PullFixtures.linkedPull(List.of());
        withTaskOnPull42(model);
        model.update(Command.LINKED);
        model.update(Command.SHOW_AGENTS);
        assertEquals(Screen.AGENTS, model.state().screen());
        assertEquals("mine", selected(model).run().id());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
    }

    @Test
    void theTasksOfAnItemAreListedWithItsLinks() throws IOException {
        AppModel model = PullFixtures.linkedPull(
                List.of(PullFixtures.linked(WorkItem.Kind.ISSUE, 7, "Crash on start", WorkItem.State.OPEN)));
        withTaskOnPull42(model);
        model.update(Command.LINKED);
        assertFrame("pull-linked-cloud-80x24.txt", model.state(), 80, 24);
        assertEquals(new Effect.OpenUrl("https://github.com/mine"), model.update(Command.OPEN_BROWSER));
    }

    private static CloudSession session(String id, String name, int minutes) {
        return new CloudSession(
                id, name, CloudRun.State.IN_PROGRESS, NOW.minus(Duration.ofMinutes(minutes)), Optional.empty(), "", "");
    }

    /** The details of the task, with an older session and {@link #SESSION}, the newest. */
    private static AppModel detailed() {
        AppModel model = listed();
        select(model, "task");
        var load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.OPEN));
        model.agents()
                .onCloudSessions(
                        load.requestId(), List.of(session(OLDER, "Fix it", 60), session(SESSION, "Try again", 5)));
        return model;
    }

    private static final String OLDER = "5d6e7f80-0000-4000-8000-000000000002";

    private static AgentPopup.CloudLog log(AppModel model) {
        return assertInstanceOf(AgentPopup.CloudLog.class, agents(model).popup().orElseThrow());
    }

    private static List<String> numbered(int from, int to) {
        return IntStream.rangeClosed(from, to).mapToObj(at -> "line " + at).toList();
    }

    @Test
    void enterFollowsTheNewestSessionOrTheOneUnderTheCursor() {
        AppModel model = detailed();
        model.agents().cloudAccount(Optional.of("octocat"));
        var follow = assertInstanceOf(Effect.FollowCloudLog.class, model.update(Command.OPEN));
        assertEquals(new Effect.FollowCloudLog(follow.requestId(), OTHER, "task", SESSION, "octocat"), follow);
        assertEquals(follow.requestId(), model.agents().followedLog());

        model.update(Command.CLOSE_OVERLAY);
        assertEquals(0, model.agents().followedLog(), "Esc stops the follower and shows the details again");
        model.update(Command.MOVE_DOWN);
        follow = assertInstanceOf(Effect.FollowCloudLog.class, model.update(Command.OPEN));
        assertEquals(OLDER, follow.sessionId());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(
                Optional.of(OLDER),
                assertInstanceOf(AgentPopup.Cloud.class, agents(model).popup().orElseThrow())
                        .chosen());
    }

    @Test
    void aLogFollowsItsEndUntilTheUserScrollsUpAndNothingMovesThen() {
        AppModel model = detailed();
        long id = ((Effect.FollowCloudLog) model.update(Command.OPEN)).requestId();
        model.agents().onCloudLog(id - 1, List.of("of an older follower"));
        assertTrue(log(model).lines().isEmpty());
        model.agents().onCloudLog(id, numbered(1, 100));
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("line 100"));

        model.update(Command.MOVE_UP);
        assertFalse(log(model).following());
        String before = ScreensGoldenTest.frame(model, 80, 24);
        model.agents().onCloudLog(id, numbered(50, 150));
        assertEquals(before, ScreensGoldenTest.frame(model, 80, 24));

        model.update(Command.END);
        assertTrue(log(model).following());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("line 150"));
        model.agents().onCloudLogEnded(id, Optional.empty());
        assertFalse(log(model).running());
        assertEquals(0, model.agents().followedLog());
        assertTrue(ScreensGoldenTest.frame(model, 80, 24).contains("End of the log"));
    }

    @Test
    void aSessionGitHubCliCannotNameHasNoLog() {
        AppModel model = listed();
        select(model, "task");
        var load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.OPEN));
        assertEquals(Effect.NONE, model.update(Command.OPEN), "its sessions are not read yet");
        model.agents().onCloudSessions(load.requestId(), List.of(session("42", "Fix it", 5)));
        assertFalse(keys(model).contains("enter"));
        assertEquals(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void changingAccountClosesTheLogAndStopsItsFollower() {
        AppModel model = detailed();
        model.agents().cloudAccount(Optional.of("octocat"));
        model.update(Command.OPEN);
        model.agents().cloudAccount(Optional.of("someone"));
        assertTrue(agents(model).popup().isEmpty());
        assertEquals(0, model.agents().followedLog());
    }

    @Test
    void theLogOfASession() throws IOException {
        AppModel model = detailed();
        assertFrame("agent-cloud-sessions-80x24.txt", model.state(), 80, 24);
        long id = ((Effect.FollowCloudLog) model.update(Command.OPEN)).requestId();
        assertFrame("agent-cloud-log-asking-80x24.txt", model.state(), 80, 24);
        model.agents().onCloudLog(id, numbered(1, 40));
        assertFrame("agent-cloud-log-80x24.txt", model.state(), 80, 24);
        assertFrame("agent-cloud-log-60x16.txt", model.state(), 60, 16);

        AppModel refused = detailed();
        id = ((Effect.FollowCloudLog) refused.update(Command.OPEN)).requestId();
        refused.agents()
                .onCloudLogEnded(
                        id, Optional.of("Sign in to gh with the same GitHub account. Press o to open GitHub."));
        assertFrame("agent-cloud-log-refused-80x24.txt", refused.state(), 80, 24);
    }

    @Test
    void anAnswerOfAnOlderLookIsDropped() {
        AppModel model = overview();
        Effect.CheckAgents old = opened(model);
        Effect.CheckAgents now = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH));

        model.agents().onCloudRuns(old.requestId(), all());
        model.agents().onCloudFailure(old.requestId(), "old");
        assertEquals(List.of(), rows(model));
        assertEquals(Optional.empty(), agents(model).cloud().failure());

        model.agents().onCloudRuns(now.requestId(), all());
        assertEquals(4, rows(model).size());
    }

    @Test
    void aReadThatFailsKeepsWhatWasShownAndRowsKeepTheirIds() {
        AppModel model = listed();
        select(model, "task");
        long id = selected(model).id();

        model.agents()
                .onCloudRuns(
                        ((Effect.CheckAgents) model.update(Command.REFRESH)).requestId(),
                        new CloudRuns(Optional.empty(), List.of(REVIEW), true, List.of("tasks: down")));
        assertEquals(List.of("waiting", "review", "task"), rows(model));
        assertEquals(id, selected(model).id());
        assertEquals(Optional.of("tasks: down"), agents(model).cloud().failure());

        model.agents()
                .onCloudFailure(((Effect.CheckAgents) model.update(Command.REFRESH)).requestId(), "No GitHub token");
        assertEquals(3, rows(model).size());
        assertEquals(Optional.of("No GitHub token"), agents(model).cloud().failure());
    }

    @Test
    void aReviewOfAPlaceThatDidNotAnswerStaysAndOneNoLongerListedLeaves() {
        AppModel model = listed();
        long read = ((Effect.CheckAgents) model.update(Command.REFRESH)).requestId();
        var partial = new CloudRuns(all().tasks(), List.of(REVIEW), false, List.of("reviews of octocat/other: down"));
        model.agents().onCloudRuns(read, partial);
        assertEquals(List.of("waiting", "working", "review", "task"), rows(model));

        read = ((Effect.CheckAgents) model.update(Command.REFRESH)).requestId();
        model.agents().onCloudRuns(read, new CloudRuns(all().tasks(), List.of(REVIEW), true, List.of()));
        assertEquals(List.of("waiting", "review", "task"), rows(model));
    }

    @Test
    void theDetailsOfAReviewSayWhatBecameOfIt() {
        for (Map.Entry<CloudRun.State, String> each : Map.of(
                        CloudRun.State.IN_PROGRESS, "will be on the pull request",
                        CloudRun.State.FAILED, "could not review it",
                        CloudRun.State.TIMED_OUT, "no review within a day",
                        CloudRun.State.CANCELLED, "no longer asked")
                .entrySet()) {
            AppModel model = overview();
            CloudRun review = run(CloudRun.Kind.REVIEW, "review", REPO, each.getKey(), "Sort the inbox", 2, 41);
            model.agents()
                    .onCloudRuns(
                            opened(model).requestId(),
                            new CloudRuns(Optional.of(List.of()), List.of(review), true, List.of()));
            select(model, "review");
            model.update(Command.OPEN);
            String shown = frame(AppViewHolder.MONO, model.state(), 80, 24);
            assertTrue(shown.contains(each.getValue()), shown);
        }
    }

    @Test
    void deleteHidesASessionUntilItChangesOnGitHub() {
        AppModel model = listed();
        select(model, "review");

        assertEquals(Effect.NONE, model.update(Command.DELETE));
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));
        Effect.SaveHiddenSessions save = assertInstanceOf(Effect.SaveHiddenSessions.class, model.update(Command.OPEN));

        assertEquals(Map.of("REVIEW:review", REVIEW.updated()), save.hidden());
        assertEquals(List.of("waiting", "working", "task"), rows(model));
        assertEquals("task", selected(model).run().id(), "the cursor goes to the next row");

        AppModel next = overview();
        next.restoreHiddenSessions(save.hidden());
        next.agents().onCloudRuns(opened(next).requestId(), all());
        assertFalse(rows(next).contains("review"), "it stays hidden the next time");

        CloudRun changed = new CloudRun(
                REVIEW.kind(),
                REVIEW.id(),
                REVIEW.repo(),
                REVIEW.title(),
                REVIEW.state(),
                REVIEW.created(),
                NOW,
                REVIEW.branch(),
                REVIEW.pull(),
                REVIEW.url());
        next.agents()
                .onCloudRuns(
                        ((Effect.CheckAgents) next.update(Command.REFRESH)).requestId(),
                        new CloudRuns(Optional.empty(), List.of(changed), true, List.of()));
        assertTrue(rows(next).contains("review"));
    }

    private static Effect.DeleteCloud deleting(AppModel model) {
        select(model, "task");
        assertEquals(Effect.NONE, model.update(Command.DELETE));
        return assertInstanceOf(Effect.DeleteCloud.class, model.update(Command.OPEN));
    }

    @Test
    void deleteDeletesATaskOnGitHubAndDoesNotRememberItHere() {
        AppModel model = overview();
        long read = opened(model).requestId();
        model.agents().onCloudProgress(read, all());
        Effect.DeleteCloud delete = deleting(model);
        assertEquals(List.of("task"), delete.taskIds());
        assertFalse(rows(model).contains("task"), "it leaves the list at once");

        var save = assertInstanceOf(
                Effect.SaveHiddenSessions.class, model.agents().onCloudDeleted(delete.taskIds(), Map.of()));
        assertEquals(Map.of(), save.hidden(), "nothing is left to hide");
        assertEquals("Deleted 1 task on GitHub", note(model));
        model.agents().onCloudRuns(read, all());
        assertFalse(rows(model).contains("task"), "a read asked before does not bring it back");
    }

    @Test
    void aTaskGitHubDoesNotDeleteIsHiddenHereAndSaysSo() {
        AppModel model = listed();
        Effect.DeleteCloud delete = deleting(model);
        var save = assertInstanceOf(
                Effect.SaveHiddenSessions.class,
                model.agents().onCloudDeleted(delete.taskIds(), Map.of("task", "not found")));
        assertEquals(Map.of("TASK:task", TASK.updated()), save.hidden());
        assertEquals("Removed from the list only, as GitHub did not delete 1 task: not found", note(model));
        assertFalse(rows(model).contains("task"));
    }

    @Test
    void escKeepsTheSession() {
        AppModel model = listed();
        select(model, "review");
        model.update(Command.DELETE);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(4, rows(model).size());
        assertTrue(agents(model).list().proposed().isEmpty());
    }

    @Test
    void markedLocalRunsAndSessionsLeaveTogetherButNotOneThatRuns() {
        AppModel model = overview();
        long local = askedClaude(model, "One?").runId();
        model.agents().onAgentEvents(local, List.of(new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onCloudRuns(opened(model).requestId(), all());

        model.update(Command.MARK_ALL);
        assertEquals(4, agents(model).list().marked().size());
        model.update(Command.DELETE);
        String asked = frame(AppViewHolder.MONO, model.state(), 80, 24);
        assertTrue(asked.contains("3 Copilot sessions, 2 tasks deleted"), asked);
        model.update(Command.OPEN);

        assertEquals(List.of("working"), rows(model));
        assertTrue(agents(model).runs().isEmpty());

        model.update(Command.DELETE);
        assertTrue(agents(model).list().proposed().isEmpty());
        assertTrue(note(model).startsWith("It still runs on GitHub"));
    }

    @Test
    void theKeysThatWouldChangeWorkOnGitHubSayWhyTheyDoNot() {
        AppModel model = listed();
        select(model, "working");
        for (Command key : List.of(Command.CLOSE, Command.REPLY)) {
            assertEquals(Effect.NONE, model.update(key));
            assertEquals(AgentModel.CLOUD_READ_ONLY, note(model));
        }
        assertEquals(new Effect.OpenUrl("https://github.com/working"), model.update(Command.OPEN_BROWSER));
        assertEquals(new Effect.Copy("https://github.com/working", "the link"), model.update(Command.COPY_SHA));
    }

    @Test
    void enterReadsTheSessionsOfATaskAndNoneOfAReview() {
        AppModel model = listed();
        select(model, "task");
        Effect.LoadCloudSessions load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.OPEN));
        assertEquals("task", load.taskId());
        model.agents().onCloudSessions(load.requestId() - 1, List.of());
        assertTrue(frame(AppViewHolder.MONO, model.state(), 80, 24).contains("Reading its sessions"));
        model.agents().onCloudSessionsFailure(load.requestId(), "down");
        assertTrue(frame(AppViewHolder.MONO, model.state(), 80, 24).contains("could not be read: down"));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("task", selected(model).run().id());

        select(model, "review");
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertTrue(agents(model).popup().isPresent());
    }

    @Test
    void jOpensThePullRequestAndEscComesStraightBack() {
        for (String id : List.of("working", "review", "task")) {
            AppModel model = listed();
            select(model, id);
            model.update(Command.OPEN);

            assertTrue(model.update(Command.LINKED) != Effect.NONE);
            assertEquals(Screen.REPOSITORY, model.state().screen());
            assertEquals(id.equals("task") ? OTHER : REPO, model.state().open().repo());
            assertEquals(
                    Map.of("task", 7, "review", 41, "working", 42).get(id),
                    model.state().open().work().pull().orElseThrow().number());

            model.update(Command.CLOSE_OVERLAY);
            assertEquals(Screen.AGENTS, model.state().screen());
            assertEquals(id, selected(model).run().id());
        }
    }

    @Test
    void whereGitHubNamesNoPullRequestOrRepositoryTheKeySaysSo() {
        AppModel model = listed();
        select(model, "waiting");
        model.update(Command.LINKED);
        assertEquals("This session has no pull request", note(model));
        model.update(Command.COPILOT);
        assertEquals("This session is about no repository", note(model));
        assertEquals(Screen.AGENTS, model.state().screen());
    }

    @Test
    void xStopsARunningTaskOnceConfirmedAndLooksAgainSoon() throws IOException {
        AppModel model = overview();
        CloudRun going = run(CloudRun.Kind.TASK, "going", OTHER, CloudRun.State.IN_PROGRESS, "Fix it", 1, 8);
        CloudRuns runs = new CloudRuns(Optional.of(List.of(TASK, going)), List.of(WORKING), true, List.of());
        long read = opened(model).requestId();
        model.agents().onCloudRuns(read, runs);

        for (String kept : List.of("task", "working")) {
            select(model, kept);
            assertEquals(Effect.NONE, model.update(Command.CLOSE));
            assertTrue(agents(model).list().proposed().isEmpty(), kept);
        }
        select(model, "going");
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertFrame("agents-cloud-stop-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(agents(model).list().proposed().isEmpty());

        // From the details too
        model.update(Command.OPEN);
        assertEquals(Effect.NONE, model.update(Command.CLOSE));
        assertEquals(new Effect.StopCloud(OTHER, "copilot/fix"), model.update(Command.OPEN));
        assertEquals(3, rows(model).size(), "a stopped task stays listed");

        assertEquals(Effect.NONE, model.agents().onCloudStopped(Optional.of("Not Found")));
        assertEquals("Copilot was not stopped: Not Found", note(model));
        var soon = assertInstanceOf(Effect.WaitCloud.class, model.agents().onCloudStopped(Optional.empty()));
        assertEquals(read, soon.requestId());
        assertTrue(soon.delay().compareTo(Duration.ofMinutes(1)) < 0);
        assertInstanceOf(Effect.ReadCloud.class, model.agents().onCloudPoll(soon.requestId()));
    }

    @Test
    void theOnlySessionOfATaskIsNotSaidTwice() throws IOException {
        AppModel model = listed();
        select(model, "task");
        var load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.OPEN));
        model.agents()
                .onCloudSessions(
                        load.requestId(),
                        List.of(new CloudSession(
                                SESSION,
                                TASK.title(),
                                CloudRun.State.COMPLETED,
                                TASK.created(),
                                Optional.of(TASK.updated()),
                                "auto",
                                "")));
        assertFrame("agent-cloud-one-session-80x24.txt", model.state(), 80, 24);
        assertInstanceOf(Effect.FollowCloudLog.class, model.update(Command.OPEN));
    }

    @Test
    void theFilterTellsWhereTheWorkRuns() {
        AppModel model = overview();
        long local = askedClaude(model, "One?").runId();
        model.agents().onAgentEvents(local, List.of(new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onCloudRuns(opened(model).requestId(), all());
        for (Map.Entry<String, List<String>> each : Map.of(
                        "is:local", List.of("local"),
                        "is:review", List.of("working", "review"),
                        "is:cloud is:done", List.of("review", "task"),
                        "agent:copilot is:needs-you", List.of("waiting"),
                        "repo:other", List.of("task"),
                        "native", List.of("task"))
                .entrySet()) {
            filter(model, each.getKey());
            assertEquals(each.getValue(), rows(model), each.getKey());
            model.update(Command.CLOSE_OVERLAY);
            while (agents(model).list().filter().active()) {
                model.update(Command.CLOSE_OVERLAY);
            }
        }
    }

    /** The views, built once: the frames of this class are drawn with both. */
    private static final class AppViewHolder {
        static final AppView MONO = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);
        static final AppView COLOUR = new AppView(Theme.RGB, "1.2.3", TestClock.FIXED);
    }

    private static String frame(AppView view, AppState state, int width, int height) {
        return Frames.toPlainText(Frames.render(view.render(state, width, height), width, height))
                .replace('\\', '/');
    }

    private static void assertFrame(String name, AppState state, int width, int height) throws IOException {
        String actual = frame(AppViewHolder.MONO, state, width, height);
        Path golden = Path.of("src/test/resources/golden", name);
        if (Boolean.getBoolean("golden.update")) {
            Files.writeString(golden, actual);
        }
        assertEquals(Files.readString(golden, StandardCharsets.UTF_8).replace("\r\n", "\n"), actual);
        assertEquals(actual, frame(AppViewHolder.COLOUR, state, width, height), "colour adds nothing the text lacks");
        assertFalse(actual.contains("\u001b"), "the title is cleaned");
    }

    @Test
    void onlyAnOpenPullByTheCodingBotInTheTaskRepositoryOffersChanges() {
        var ref = new ItemRef(OTHER, 7);
        for (var pull : List.of(
                new CloudRun.Pull(ref, "Fix", "open", false, ReviewDecision.NONE, false),
                new CloudRun.Pull(ref, "Fix", "merged", false, ReviewDecision.NONE, true),
                new CloudRun.Pull(ref, "Fix", "closed", false, ReviewDecision.NONE, true),
                new CloudRun.Pull(new ItemRef(REPO, 7), "Fix", "open", false, ReviewDecision.NONE, true))) {
            CloudRun task = new CloudRun(
                    TASK.kind(),
                    TASK.id(),
                    TASK.repo(),
                    TASK.title(),
                    TASK.state(),
                    TASK.created(),
                    TASK.updated(),
                    TASK.branch(),
                    Optional.of(pull),
                    TASK.url());
            CloudRow row = new CloudRow(1, task);
            assertFalse(row.followUp());
            assertFalse(KeyMap.cloudHints(row, true).stream()
                    .anyMatch(hint -> hint.key().equals("R")));
        }
        assertFalse(new CloudRow(2, WAITING).followUp());
        assertFalse(new CloudRow(3, WORKING).followUp());
    }

    @Test
    void theReviewOfAnOpenPullRequestIsToldApartFromTheEndOfItsTask() {
        assertEquals("open", standing("open", false, ReviewDecision.NONE));
        assertEquals("open", standing("open", false, ReviewDecision.UNKNOWN), "nothing is said of what was not read");
        assertEquals("draft", standing("open", true, ReviewDecision.NONE));
        assertEquals("draft · review required", standing("open", true, ReviewDecision.REQUIRED));
        assertEquals("open · changes requested", standing("open", false, ReviewDecision.CHANGES_REQUESTED));
        assertEquals("open · approved", standing("open", false, ReviewDecision.APPROVED));
        assertEquals("merged", standing("merged", false, ReviewDecision.APPROVED));
        assertEquals("closed", standing("closed", true, ReviewDecision.REQUIRED));
    }

    @Test
    void aFinishedTaskWhosePullRequestIsADraft() throws IOException {
        CloudRun draft = new CloudRun(
                TASK.kind(),
                TASK.id(),
                TASK.repo(),
                TASK.title(),
                TASK.state(),
                TASK.created(),
                TASK.updated(),
                TASK.branch(),
                Optional.of(new CloudRun.Pull(
                        new ItemRef(OTHER, 7), "Fix", "open", true, ReviewDecision.CHANGES_REQUESTED, true)),
                TASK.url());
        AppModel model = overview();
        model.agents()
                .onCloudRuns(
                        opened(model).requestId(),
                        new CloudRuns(Optional.of(List.of(draft)), List.of(), true, List.of()));
        assertFrame("agents-cloud-draft-80x24.txt", model.state(), 80, 24);
        var load = assertInstanceOf(Effect.LoadCloudSessions.class, model.update(Command.OPEN));
        model.agents().onCloudSessions(load.requestId(), List.of(session(SESSION, "Fix it", 5)));
        assertFrame("agent-cloud-draft-60x16.txt", model.state(), 60, 16);
        assertFrame("agent-cloud-draft-120x24.txt", model.state(), 120, 24);
    }

    private static String standing(String state, boolean draft, ReviewDecision review) {
        return AgentView.pullStanding(new CloudRun.Pull(new ItemRef(OTHER, 7), "Fix", state, draft, review, true));
    }

    private static AppModel followUp(boolean details) {
        AppModel model = listed();
        select(model, "task");
        assertTrue(KeyMap.cloudRowHints(selected(model), false, "home", false)
                .contains(new KeyMap.Hint("R", "ask for changes")));
        if (details) {
            model.update(Command.OPEN);
        }
        long id = PullFixtures.openedPull(model.update(Command.REPLY));
        model.onPullHead(
                id,
                new PullRequest(
                        OTHER,
                        7,
                        "Fix the native build",
                        "Copilot",
                        WorkItem.State.OPEN,
                        true,
                        "main",
                        "copilot/fix",
                        "abc",
                        Optional.of(true),
                        "clean",
                        false,
                        "https://github.com/octocat/other/pull/7"));
        return model;
    }

    @Test
    void requestChangesShowsTheExactCommentAndPostsOnce() throws IOException {
        AppModel model = followUp(false);
        assertEquals(Effect.NONE, model.update(Command.SAVE));
        assertTrue(model.state().editingText());
        AgentFixtures.type(model, "Add a regression test");
        model.update(Command.SAVE);
        assertFrame("agent-cloud-follow-up-80x24.txt", model.state(), 80, 24);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().editingText());
        model.update(Command.SAVE);
        var send = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(OTHER, send.repo());
        assertEquals(7, send.number());
        assertEquals(
                Optional.of(new PullChange.Comment("@copilot Add a regression test", Optional.empty(), true)),
                send.change());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        var refresh = assertInstanceOf(
                Effect.Batch.class,
                model.onPullActionDone(
                        new PullActionResult(send.requestId(), PullOperation.COMMENT, 7, true, "Posted")));
        assertTrue(refresh.effects().stream().anyMatch(Effect.CheckAgents.class::isInstance));
        assertTrue(refresh.effects().stream()
                .anyMatch(effect ->
                        effect instanceof Effect.LoadPull load && load.parts().contains(PullScreen.Part.COMMENTS)));
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void fromDetailsAFailedFollowUpKeepsTheDraft() {
        AppModel model = followUp(true);
        AgentFixtures.type(model, "Fix CI");
        model.update(Command.SAVE);
        var send = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        model.onPullActionDone(new PullActionResult(send.requestId(), PullOperation.COMMENT, 7, false, "Denied"));
        assertEquals(
                "@copilot Fix CI",
                assertInstanceOf(
                                PullPopup.Compose.class,
                                model.state().detailPopup().orElseThrow())
                        .edit()
                        .text());
        assertTrue(model.state().editingText());
    }

    @Test
    void aLongRequestCanBeReadToTheEndBeforeConfirming() {
        AppModel model = followUp(false);
        for (int i = 0; i < 18; i++) {
            AgentFixtures.type(model, "Change " + i);
            model.update(Command.OPEN);
        }
        model.update(Command.SAVE, 10, 80, 24);
        assertFalse(frame(AppViewHolder.MONO, model.state(), 80, 24).contains("Change 17"));
        model.update(Command.END, 10, 80, 24);
        assertTrue(frame(AppViewHolder.MONO, model.state(), 80, 24).contains("Change 17"));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().editingText());
    }

    @Test
    void frames() throws IOException {
        AppModel model = overview();
        long local = askedClaude(model, "How is gh-luna built?").runId();
        model.agents().onAgentEvents(local, List.of(new AgentEvent.Done()));
        model.update(Command.CLOSE_OVERLAY);
        model.agents().onCloudRuns(opened(model).requestId(), all());
        select(model, "task");
        assertFrame("agents-cloud-120x24.txt", model.state(), 120, 24);
        assertFrame("agents-cloud-80x24.txt", model.state(), 80, 24);
        assertFrame("agents-cloud-60x16.txt", model.state(), 60, 16);

        Effect.LoadCloudSessions load = (Effect.LoadCloudSessions) model.update(Command.OPEN);
        model.agents()
                .onCloudSessions(
                        load.requestId(),
                        List.of(
                                new CloudSession(
                                        SESSION,
                                        "Fix the native build",
                                        CloudRun.State.FAILED,
                                        TASK.created(),
                                        Optional.of(TASK.created().plusSeconds(61)),
                                        "gpt-5.4",
                                        "The runner stopped"),
                                new CloudSession(
                                        "5d6e7f80-0000-4000-8000-000000000002",
                                        "Try again",
                                        CloudRun.State.COMPLETED,
                                        TASK.created().plusSeconds(90),
                                        Optional.of(TASK.updated()),
                                        "",
                                        "")));
        assertFrame("agent-cloud-task-80x24.txt", model.state(), 80, 24);
        assertFrame("agent-cloud-task-60x16.txt", model.state(), 60, 16);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.DELETE);
        assertFrame("agents-cloud-remove-80x24.txt", model.state(), 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        select(model, "review");
        model.update(Command.OPEN);
        assertFrame("agent-cloud-review-80x24.txt", model.state(), 80, 24);

        AppModel unread = overview();
        unread.agents().onCloudFailure(opened(unread).requestId(), "No GitHub token");
        assertFrame("agents-cloud-unread-80x24.txt", unread.state(), 80, 24);
    }

    @Test
    void theTabOfARepositoryListsCopilotsWorkThereAndJComesBackToIt() {
        AppModel model = overview();
        long check = opened(model).requestId();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.TAB_RELEASES);
        model.update(Command.NEXT_TAB);
        model.agents().onCloudRuns(check, all());

        AgentRuns shown = model.state().agentRuns();
        assertEquals(
                List.of("working", "review"),
                shown.cloud().stream().map(row -> row.run().id()).toList());
        assertEquals(0, shown.running(), "the count of the tab is of this machine");
        assertFalse(AppView.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals("g")));

        model.update(Command.END);
        long review = model.state().agentRuns().selectedRow().orElseThrow().id();
        model.update(Command.LINKED);
        assertEquals(41, model.state().open().work().pull().orElseThrow().number());
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(Optional.of(REPO), model.state().agentsTab());
        assertEquals(
                review, model.state().agentRuns().selectedRow().orElseThrow().id());

        model.update(Command.DELETE);
        model.update(Command.OPEN);
        assertEquals(1, model.state().agentRuns().cloud().size());
        assertEquals(List.of("waiting", "working", "task"), rows(model), "the other repositories keep theirs");
    }
}
