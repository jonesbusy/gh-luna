package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RepoPlanTest {

    private static final Path ROOT = Path.of("/work");
    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef UPSTREAM = new RepoRef("jenkins-infra", "gh-luna");

    private static AppState.OpenRepo cloned(GitStatus git) {
        return AppState.OpenRepo.of(GH_LUNA, Optional.of(ROOT.resolve("gh-luna")), ROOT)
                .withGit(Optional.of(git));
    }

    private static GitStatus onMain(int ahead, int behind, int changed, int untracked) {
        return new GitStatus("main", Optional.of("origin/main"), ahead, behind, changed, untracked);
    }

    private static RepoInfo.Details details(boolean fork) {
        return new RepoInfo.Details(GH_LUNA, fork, fork ? Optional.of(UPSTREAM) : Optional.empty(), "main");
    }

    @Test
    void aMissingCloneIsOfferedACloneIntoTheFolder() {
        RepoPlan plan = RepoPlan.of(AppState.OpenRepo.of(GH_LUNA, Optional.empty(), ROOT));
        assertEquals(RepoOperation.CLONE, plan.cloneOffer().orElseThrow().operation());
        // Path separators differ on Windows, so the expected path is built the same way the code builds it
        assertTrue(plan.cloneOffer().orElseThrow().text().endsWith("into " + ROOT.resolve("gh-luna")));
        // Enter is for updating a clone: a clone is offered on c only
        assertTrue(plan.update().isEmpty());
    }

    @Test
    void aCleanCloneBehindItsUpstreamIsUpdated() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(0, 2, 0, 0)));
        assertEquals(RepoOperation.UPDATE, plan.update().orElseThrow().operation());
        assertEquals(
                "Update main with 2 new commits from origin/main",
                plan.update().orElseThrow().text());
    }

    @Test
    void oneNewCommitIsSingular() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(0, 1, 0, 0)));
        assertTrue(plan.update().orElseThrow().text().contains("1 new commit "));
    }

    @Test
    void localChangesBlockEveryUpdate() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(0, 3, 2, 1)));
        assertFalse(plan.update().isPresent());
        assertEquals(
                "2 changed files, 1 untracked file: commit them (C) or stash them to update",
                plan.blocked().orElseThrow());
    }

    @Test
    void aDivergedBranchIsNotTouched() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(2, 3, 0, 0)));
        assertFalse(plan.update().isPresent());
        assertTrue(plan.blocked().orElseThrow().contains("diverged"));
        assertTrue(plan.blocked().orElseThrow().endsWith("resolve it in a terminal, press $ to open a shell here"));
    }

    @Test
    void commitsNotPushedAreReportedNotUpdated() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(2, 0, 0, 0)));
        assertFalse(plan.update().isPresent());
        assertEquals(
                "2 commits on main not pushed to origin/main: P pushes them",
                plan.blocked().orElseThrow());
    }

    @Test
    void anUpToDateBranchSaysSo() {
        RepoPlan plan = RepoPlan.of(cloned(onMain(0, 0, 0, 0)));
        assertEquals("main is up to date with origin/main", plan.blocked().orElseThrow());
    }

    @Test
    void aBranchWithoutUpstreamHasNothingToUpdateFrom() {
        RepoPlan plan = RepoPlan.of(cloned(new GitStatus("main", Optional.empty(), 0, 0, 0, 0)));
        assertFalse(plan.update().isPresent());
        assertTrue(plan.blocked().orElseThrow().contains("no upstream"));
    }

    @Test
    void aFeatureBranchIsSwitchedToTheDefaultBranchWhenClean() {
        AppState.OpenRepo open = cloned(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 1, 0, 0))
                .withInfo(details(false));
        RepoPlan plan = RepoPlan.of(open);
        assertEquals(
                RepoOperation.SWITCH_AND_UPDATE, plan.update().orElseThrow().operation());
        // The 1 commit belongs to feat/x, not to main: the offer gives no count it does not know
        assertEquals(
                "Switch from feat/x to main and update it",
                plan.update().orElseThrow().text());
    }

    @Test
    void aFeatureBranchWithLocalChangesIsNotSwitched() {
        AppState.OpenRepo open = cloned(new GitStatus("feat/x", Optional.of("origin/feat/x"), 0, 0, 1, 0))
                .withInfo(details(false));
        assertFalse(RepoPlan.of(open).update().isPresent());
    }

    @Test
    void aDetachedHeadWithoutGitHubsDefaultBranchIsNotSwitched() {
        RepoPlan plan = RepoPlan.of(cloned(new GitStatus(GitStatus.DETACHED, Optional.empty(), 0, 0, 0, 0)));
        assertFalse(plan.update().isPresent());
        assertTrue(plan.blocked().orElseThrow().contains("sign in"));
    }

    @Test
    void aForkIsOfferedASyncAndAnOrdinaryRepositoryIsNot() {
        AppState.OpenRepo fork = cloned(onMain(0, 0, 0, 0)).withInfo(details(true));
        RepoPlan plan = RepoPlan.of(fork);
        assertEquals(RepoOperation.SYNC_FORK, plan.syncFork().orElseThrow().operation());
        assertTrue(plan.syncFork().orElseThrow().text().contains("jenkins-infra/gh-luna"));

        assertFalse(RepoPlan.of(cloned(onMain(0, 0, 0, 0)).withInfo(details(false)))
                .syncFork()
                .isPresent());
        assertFalse(RepoPlan.of(cloned(onMain(0, 0, 0, 0))).syncFork().isPresent());
    }

    @Test
    void unknownForkStatusOffersNoSync() {
        AppState.OpenRepo open =
                cloned(onMain(0, 0, 0, 0)).withInfo(new RepoInfo.Unavailable("Sign in to see whether this is a fork"));
        assertFalse(RepoPlan.of(open).syncFork().isPresent());
    }

    @Test
    void theCloneIsNotJudgedBeforeGitHasBeenRead() {
        RepoPlan plan = RepoPlan.of(AppState.OpenRepo.of(GH_LUNA, Optional.of(ROOT.resolve("gh-luna")), ROOT));
        assertFalse(plan.update().isPresent());
        assertEquals("Reading the clone", plan.blocked().orElseThrow());
    }

    @Test
    void aCommitNeedsAChangeAndABranch() {
        assertEquals(
                Optional.of("Nothing to commit: the clone has no change"),
                RepoPlan.commitRefusal(cloned(onMain(0, 0, 0, 0))));
        assertEquals(Optional.empty(), RepoPlan.commitRefusal(cloned(onMain(0, 0, 0, 1))));
        assertEquals(
                Optional.of("Not on a branch: create one with b first"),
                RepoPlan.commitRefusal(cloned(new GitStatus(GitStatus.DETACHED, Optional.empty(), 0, 0, 1, 0))));
    }

    @Test
    void aPushNeedsCommitsOrANewBranch() {
        assertEquals(
                Optional.of("Nothing to push: main matches origin/main"),
                RepoPlan.pushRefusal(cloned(onMain(0, 0, 1, 0))));
        assertEquals(Optional.empty(), RepoPlan.pushRefusal(cloned(onMain(2, 0, 0, 0))));
        assertEquals(
                Optional.of("origin/main has 1 commit this branch does not: update it first"),
                RepoPlan.pushRefusal(cloned(onMain(2, 1, 0, 0))));
        AppState.OpenRepo fresh = cloned(new GitStatus("feat/x", Optional.empty(), 0, 0, 0, 0));
        assertEquals(Optional.empty(), RepoPlan.pushRefusal(fresh));
        assertEquals("Push the new branch feat/x to octocat/gh-luna and track it there", RepoPlan.pushWords(fresh));
        assertEquals("Push 2 commits on main to origin/main", RepoPlan.pushWords(cloned(onMain(2, 0, 0, 0))));
    }

    @Test
    void aPullRequestNeedsAPushedBranchOtherThanTheDefault() {
        AppState.OpenRepo onDefault = cloned(onMain(0, 0, 0, 0)).withInfo(details(false));
        assertEquals(
                Optional.of("On the default branch main: create a branch with b first"),
                RepoPlan.pullRefusal(onDefault));
        // A fork's default branch can go to the parent
        assertEquals(
                Optional.empty(),
                RepoPlan.pullRefusal(cloned(onMain(0, 0, 0, 0)).withInfo(details(true))));
        AppState.OpenRepo unpushed =
                cloned(new GitStatus("feat/x", Optional.empty(), 0, 0, 0, 0)).withInfo(details(false));
        assertEquals(Optional.of("feat/x is not on GitHub yet: push it with P first"), RepoPlan.pullRefusal(unpushed));
        AppState.OpenRepo ahead = cloned(new GitStatus("feat/x", Optional.of("origin/feat/x"), 1, 0, 0, 0))
                .withInfo(details(false));
        assertEquals(Optional.of("1 commit not pushed yet: push them with P first"), RepoPlan.pullRefusal(ahead));
        assertEquals(
                Optional.of("Still asking GitHub about octocat/gh-luna"),
                RepoPlan.pullRefusal(cloned(onMain(0, 0, 0, 0))));
    }
}
