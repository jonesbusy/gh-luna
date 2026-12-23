package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The branch picker asks GitHub for the pull request of each branch, so a merged one can be told apart and deleted. */
class BranchPullsTest {

    private static final GitBranch DONE = new GitBranch("done", true, List.of("origin"), true);
    private static final GitBranch WIP = new GitBranch("wip", false, List.of("origin"), false);
    private static final GitBranch SOLO = GitBranch.local("solo");
    private static final GitBranch MAIN = new GitBranch("main", true, List.of("origin"), false);

    private static BranchPull pull(String branch, int number, WorkItem.State state) {
        return new BranchPull(
                branch,
                PullFixtures.GH_LUNA,
                number,
                "Work on " + branch,
                state,
                "main",
                "abc",
                "octocat",
                Instant.EPOCH);
    }

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 80, 24), 80, 24));
    }

    private static RepoPopup.Branches branches(AppModel model) {
        return (RepoPopup.Branches) model.state().open().work().popup().orElseThrow();
    }

    private static List<String> shown(AppModel model, String filter) {
        return branches(model).withFilter(filter).shown().stream()
                .map(GitBranch::name)
                .toList();
    }

    @Test
    void theBranchesGitListedAreAskedLocalFirstWithoutTheDefaultBranch() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);

        Effect.LoadBranchPulls ask = assertInstanceOf(
                Effect.LoadBranchPulls.class, model.onBranches(load.requestId(), List.of(DONE, MAIN, SOLO, WIP)));

        assertEquals(List.of("done", "solo", "wip"), ask.branches());
        assertEquals(List.of(PullFixtures.GH_LUNA), ask.repos());
        assertEquals(Set.of("octocat"), ask.owners());
        assertTrue(branches(model).pulls().reading());
    }

    @Test
    void aForkAsksItsParentTooForHeadsTheRemotesOwnersHold() {
        RepoRef parent = new RepoRef("acme", "gh-luna");
        GitStatus status = new GitStatus(
                "main",
                Optional.of("origin/main"),
                0,
                0,
                0,
                0,
                Map.of(),
                Map.of(),
                Optional.empty(),
                List.of(
                        new Remote("origin", "git@github.com:octocat/gh-luna.git"),
                        new Remote("upstream", "https://github.com/acme/gh-luna.git")));
        AppModel model = CloneFixtures.insideAClone(
                status, new RepoInfo.Details(PullFixtures.GH_LUNA, true, Optional.of(parent), "main"));
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);

        Effect.LoadBranchPulls ask = (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE, MAIN));

        assertEquals(List.of(PullFixtures.GH_LUNA, parent), ask.repos());
        assertEquals(Set.of("octocat", "acme"), ask.owners());
    }

    @Test
    void theQualifiersFilterByTheLatestPullRequest() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask =
                (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE, MAIN, SOLO, WIP));

        assertEquals(List.of(), shown(model, "pr:none"), "no branch is said to have none before GitHub answers");

        model.onBranchPulls(
                ask.requestId(),
                ask.branches(),
                List.of(pull("done", 7, WorkItem.State.MERGED), pull("wip", 8, WorkItem.State.OPEN)));

        assertEquals(List.of("done"), shown(model, "pr:merged"));
        assertEquals(List.of("wip"), shown(model, "pr:open"));
        assertEquals(List.of("solo"), shown(model, "pr:none"), "the default branch was not asked");
        assertEquals(List.of("done"), shown(model, "pr:merged remote:origin"));
        assertEquals(List.of("main", "solo", "wip"), shown(model, "-pr:merged"));
    }

    @Test
    void theRowsAreWorkedOutOnceUntilTheFilterOrTheAnswerChanges() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask =
                (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE, MAIN, SOLO));
        RepoPopup.Branches picker = branches(model).withFilter("pr:merged");

        assertSame(picker.shown(), picker.moved(1).shown());
        assertEquals(List.of(), picker.shown());

        RepoPopup.Branches answered = picker.withPulls(
                picker.pulls().answered(List.of(pull("done", 7, WorkItem.State.MERGED)), ask.branches()));
        assertEquals(List.of(DONE), answered.shown());
        assertEquals(3, answered.withFilter("").shown().size());
    }

    @Test
    void aLongListDrawsTheRowsAroundTheCursorAndTheNewBranchAtItsEnd() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        model.onBranches(
                load.requestId(),
                IntStream.range(100, 300)
                        .mapToObj(index -> GitBranch.local("topic-" + index))
                        .toList());
        for (int row = 0; row < 150; row++) {
            model.update(Command.MOVE_DOWN);
        }
        String middle = frame(model);
        assertTrue(middle.contains("topic-250"), middle);
        assertFalse(middle.contains("topic-100"), middle);

        "topic".codePoints().forEach(point -> model.update(new Action.Type(point)));
        assertFalse(frame(model).contains("+ new branch"), "past the rows that fit");
        model.update(Command.END);
        String end = frame(model);
        assertTrue(end.contains("+ new branch topic"), end);
        assertTrue(end.contains("topic-299"), end);
    }

    @Test
    void anAnswerToAnEarlierReadIsDropped() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask = (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE));

        model.onBranchPulls(ask.requestId() + 1, ask.branches(), List.of(pull("done", 7, WorkItem.State.MERGED)));

        assertEquals(Optional.empty(), branches(model).pull(DONE));
        assertTrue(branches(model).pulls().reading());
    }

    @Test
    void aFailureIsKeptToSayWhy() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask = (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE));

        model.onBranchPullsFailure(ask.requestId(), "rate limited");

        assertEquals(Optional.of("rate limited"), branches(model).pulls().failure());
    }

    @Test
    void afterADeletionThePullRequestsFoundStayAndAreNotAskedAgain() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        Effect.LoadBranches load = (Effect.LoadBranches) model.update(Command.BRANCHES);
        Effect.LoadBranchPulls ask =
                (Effect.LoadBranchPulls) model.onBranches(load.requestId(), List.of(DONE, MAIN, SOLO));
        model.onBranchPulls(ask.requestId(), ask.branches(), List.of(pull("done", 7, WorkItem.State.MERGED)));
        Effect.CountLostCommits count = (Effect.CountLostCommits) model.update(Command.DELETE);
        model.onLostCommits(count.requestId(), List.of(0, 0, 0));
        model.update(Command.OPEN);
        Effect.Run run = (Effect.Run) model.update(Command.OPEN);

        Effect.Batch next = (Effect.Batch) model.onOperationDone(new OperationResult(
                run.requestId(), RepoOperation.DELETE_BRANCH, true, "Deleted done locally.", Optional.empty()));
        Effect.LoadBranches reload = next.effects().stream()
                .filter(Effect.LoadBranches.class::isInstance)
                .map(Effect.LoadBranches.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(7, branches(model).pulls().found().get("done").number(), "kept while git lists again");

        assertEquals(Effect.NONE, model.onBranches(reload.requestId(), List.of(MAIN, SOLO)));
        assertEquals(List.of("solo"), shown(model, "pr:none"));
    }
}
