package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.git.PullCheckout;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * On a pull request, s proposes checking it out in the clone, and Enter runs it: on its own branch where a remote has
 * it, otherwise on a branch named after its number.
 */
class CheckOutPullTest {

    private static final AppView VIEW = new AppView(Theme.MONO, "1.2.3", TestClock.FIXED);

    private static final RepoRef FORK = new RepoRef("alice", "gh-luna");

    private static final Remote ORIGIN = new Remote("origin", "git@github.com:octocat/gh-luna.git");

    private static final Remote ALICE = new Remote("alice", "https://github.com/Alice/gh-luna.git");

    private static PullRequest from(RepoRef head) {
        return PullFixtures.clean().withHeadRepo(Optional.of(head));
    }

    private static GitStatus on(Remote... remotes) {
        return CloneFixtures.clean().withRemotes(List.of(remotes));
    }

    private static AppModel open(GitStatus status, PullRequest pull) {
        AppModel model = CloneFixtures.insideAClone(status);
        model.update(Command.TAB_PULLS);
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(pull));
        return model;
    }

    private static DetailScreen detail(AppModel model) {
        return model.state().open().work().detail().orElseThrow();
    }

    private static String frame(AppModel model) {
        return Frames.toPlainText(Frames.render(VIEW.render(model.state(), 120, 30), 120, 30));
    }

    private static boolean offered(AppModel model) {
        return VIEW.hintsFor(model.state()).contains(new KeyMap.Hint("s", "switch"));
    }

    private static PullCheckout confirmed(AppModel model) {
        model.update(Command.SYNC_FORK);
        return assertInstanceOf(Effect.CheckOutPull.class, model.update(Command.OPEN))
                .checkout();
    }

    @Test
    void sProposesTheBranchOfAPullRequestOfTheRepositoryAndEnterChecksItOut() {
        AppModel model = open(on(ORIGIN), from(PullFixtures.GH_LUNA));
        assertTrue(offered(model));

        assertEquals(Effect.NONE, model.update(Command.SYNC_FORK));
        assertEquals(Optional.of(PullOperation.CHECK_OUT), detail(model).proposed());
        String frame = frame(model);
        assertTrue(frame.contains("Switch the clone from main to feature, #42 fetched from"), frame);

        Effect.CheckOutPull run = assertInstanceOf(Effect.CheckOutPull.class, model.update(Command.OPEN));
        assertEquals(CloneFixtures.CLONE, run.path());
        assertEquals(new PullCheckout(42, "origin", Optional.of("feature")), run.checkout());
        assertEquals(Optional.of(PullOperation.CHECK_OUT), detail(model).running());
        assertFalse(offered(model), "one change at a time");
    }

    @Test
    void aForkWithoutARemoteGetsABranchNamedAfterTheNumber() {
        AppModel model = open(on(ORIGIN), from(FORK));
        model.update(Command.SYNC_FORK);
        assertEquals(
                "Switch the clone from main to pr/42, #42 fetched from origin, without a branch to push to",
                RepoPlan.checkOutWords(model.state().open(), from(FORK)));
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(new PullCheckout(42, "origin", Optional.empty()), confirmed(model));
    }

    @Test
    void aForkThatIsARemoteKeepsItsOwnBranch() {
        AppModel model = open(on(ORIGIN, ALICE), from(FORK));
        assertEquals(new PullCheckout(42, "alice", Optional.of("feature")), confirmed(model));
    }

    @Test
    void aMergedPullRequestOrADeletedForkIsReadFromThePullRequestItself() {
        PullCheckout number = new PullCheckout(42, "origin", Optional.empty());
        PullRequest merged = PullFixtures.pull(WorkItem.State.MERGED, false, Optional.empty(), "unknown", false)
                .withHeadRepo(Optional.of(PullFixtures.GH_LUNA));
        assertEquals(number, confirmed(open(on(ORIGIN), merged)));
        assertEquals(number, confirmed(open(on(ORIGIN), PullFixtures.clean())));
    }

    @Test
    void onTheBranchAlreadyTheConfirmationSpeaksOfAnUpdate() {
        GitStatus feature = new GitStatus("feature", Optional.of("origin/feature"), 0, 0, 0, 0)
                .withRemotes(List.of(ORIGIN));
        PullRequest pull = from(PullFixtures.GH_LUNA);
        assertEquals(
                "Update feature, #42 fetched from origin",
                RepoPlan.checkOutWords(open(feature, pull).state().open(), pull));
    }

    @Test
    void escCancelsAndNothingRuns() {
        AppModel model = open(on(ORIGIN), from(FORK));
        model.update(Command.SYNC_FORK);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(detail(model).proposed().isEmpty());
        assertTrue(model.state().open().work().pull().isPresent(), "Esc leaves the pull request on screen");
    }

    private static void refused(AppModel model, String reason) {
        assertFalse(offered(model));
        model.update(Command.SYNC_FORK);
        assertTrue(detail(model).proposed().isEmpty());
        assertEquals(reason, detail(model).note().orElseThrow().text());
    }

    @Test
    void eachReasonToWaitIsNamedAndTheKeyIsNotOffered() {
        refused(
                PullFixtures.openPull(PullFixtures.detail(from(FORK))),
                "Checking out #42 needs a clone: press 1, then c to clone octocat/gh-luna");
        GitStatus changed =
                new GitStatus("main", Optional.of("origin/main"), 0, 0, 2, 0).withRemotes(List.of(ORIGIN));
        refused(
                open(changed, from(FORK)),
                "2 changed files: commit (C) or stash them on the overview (1) first");
        refused(
                open(on(new Remote("origin", "https://example.com/x.git")), from(FORK)),
                "No remote of the clone is octocat/gh-luna: #42 cannot be fetched");
    }

    @Test
    void theCloneIsReadAgainWhetherItWorkedOrNot() {
        for (boolean ok : List.of(true, false)) {
            AppModel model = open(on(ORIGIN), from(FORK));
            model.update(Command.SYNC_FORK);
            Effect.CheckOutPull run = assertInstanceOf(Effect.CheckOutPull.class, model.update(Command.OPEN));
            Effect after = model.onPullActionDone(
                    new PullActionResult(run.requestId(), PullOperation.CHECK_OUT, 42, ok, "On pr/42"));

            Effect.Batch batch = assertInstanceOf(Effect.Batch.class, after);
            assertTrue(batch.effects().stream().anyMatch(Effect.LoadRepo.class::isInstance));
            assertTrue(detail(model).running().isEmpty());
            assertEquals("On pr/42", detail(model).note().orElseThrow().text());
        }
    }

    @Test
    void aPullRequestsBranchOffersNoPushAndNoNewPullRequest() {
        AppModel model = CloneFixtures.insideAClone(
                new GitStatus("pr/7", Optional.empty(), 0, 0, 0, 0).withPull(Optional.of(7)));
        AppState.OpenRepo open = model.state().open();
        assertTrue(RepoPlan.pushRefusal(open).orElseThrow().startsWith("pr/7 holds #7"));
        assertTrue(RepoPlan.pullRefusal(open).orElseThrow().startsWith("pr/7 holds #7"));
        assertFalse(VIEW.hintsFor(model.state()).stream()
                .anyMatch(hint -> hint.key().equals("P")));
    }

    @Test
    void anIssueRefusesIt() {
        assertEquals(
                Optional.of("Check out is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.CHECK_OUT, Optional.empty()));
    }
}
