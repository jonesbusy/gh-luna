package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.MergeSettings;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.PullPlan.Tone;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PullPlanTest {

    private static final Optional<Boolean> MERGEABLE = Optional.of(true);
    private static final Optional<Boolean> CONFLICT = Optional.of(false);

    private static String statusOf(String mergeState, Optional<Boolean> mergeable, boolean admin) {
        return PullPlan.status(PullFixtures.detail(
                        PullFixtures.pull(WorkItem.State.OPEN, false, mergeable, mergeState, admin)))
                .text();
    }

    @Test
    void theMergeStatusSaysWhatGitHubSays() {
        assertEquals("Ready to merge", statusOf("clean", MERGEABLE, false));
        assertEquals("Mergeable, but some checks are failing", statusOf("unstable", MERGEABLE, false));
        assertEquals("Behind the base branch: update the branch", statusOf("behind", MERGEABLE, false));
        assertEquals("Blocked by branch protection", statusOf("blocked", MERGEABLE, false));
        assertEquals("Blocked by branch protection: you can admin merge", statusOf("blocked", MERGEABLE, true));
        assertEquals("Conflicts with the base branch", statusOf("dirty", CONFLICT, false));
        assertEquals("GitHub is still checking whether it can merge", statusOf("unknown", Optional.empty(), false));
    }

    @Test
    void everyStatusCarriesASymbol() {
        for (String state : new String[] {"clean", "unstable", "behind", "blocked", "dirty", "unknown"}) {
            PullPlan.Status status = PullPlan.status(
                    PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, state, false)));
            assertFalse(status.symbol().isBlank(), state);
        }
    }

    @Test
    void tMarksADraftReadyAndTurnsAnyOtherOpenPullRequestIntoADraft() {
        Optional<PullDetail> draft = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, true, MERGEABLE, "draft", false)));
        Optional<PullDetail> ready = Optional.of(PullFixtures.detail(PullFixtures.clean()));

        assertEquals(PullOperation.MARK_READY, PullPlan.draftToggle(draft));
        assertEquals(PullOperation.CONVERT_TO_DRAFT, PullPlan.draftToggle(ready));
        assertTrue(PullPlan.refusal(draft, PullOperation.MARK_READY).isEmpty());
        assertTrue(PullPlan.refusal(ready, PullOperation.CONVERT_TO_DRAFT).isEmpty());
        assertEquals(Optional.of("#42 is not a draft"), PullPlan.refusal(ready, PullOperation.MARK_READY));
        assertEquals(Optional.of("#42 is already a draft"), PullPlan.refusal(draft, PullOperation.CONVERT_TO_DRAFT));
    }

    @Test
    void aClosedOrMergedPullRequestKeepsItsDraftState() {
        Optional<PullDetail> closed = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.CLOSED, true, MERGEABLE, "draft", false)));
        Optional<PullDetail> merged = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.MERGED, false, MERGEABLE, "clean", false)));
        assertTrue(PullPlan.refusal(closed, PullOperation.MARK_READY).isPresent());
        assertTrue(PullPlan.refusal(merged, PullOperation.CONVERT_TO_DRAFT).isPresent());
    }

    @Test
    void aDraftAndAFinishedPullRequestSayWhy() {
        PullPlan.Status draft = PullPlan.status(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, true, MERGEABLE, "draft", false)));
        assertEquals(Tone.MUTED, draft.tone());
        assertTrue(draft.text().startsWith("Draft"), draft.text());
        assertEquals(
                "Merged",
                PullPlan.status(PullFixtures.detail(
                                PullFixtures.pull(WorkItem.State.MERGED, false, MERGEABLE, "clean", false)))
                        .text());
        assertEquals(
                "Closed without merging",
                PullPlan.status(PullFixtures.detail(
                                PullFixtures.pull(WorkItem.State.CLOSED, false, MERGEABLE, "clean", false)))
                        .text());
    }

    @Test
    void aDraftStillShowsItsConflicts() {
        PullPlan.Status status = PullPlan.status(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, true, CONFLICT, "dirty", false)));
        assertEquals("Draft that conflicts with the base branch", status.text());
        assertEquals(Tone.ERROR, status.tone());
    }

    @Test
    void approvalIsRefusedOnlyWhileLoadingOrWhenTheRequestIsNotOpen() {
        assertEquals(
                "Still loading the pull request",
                PullPlan.refusal(Optional.empty(), PullOperation.APPROVE).orElseThrow());
        assertTrue(PullPlan.refusal(Optional.of(PullFixtures.detail(PullFixtures.clean())), PullOperation.APPROVE)
                .isEmpty());
        assertEquals(
                "#42 is already merged",
                PullPlan.refusal(
                                Optional.of(PullFixtures.detail(
                                        PullFixtures.pull(WorkItem.State.MERGED, false, MERGEABLE, "clean", false))),
                                PullOperation.APPROVE)
                        .orElseThrow());
    }

    @Test
    void aMergeIsRefusedWithTheReasonForEachBlock() {
        Optional<PullDetail> draft = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, true, MERGEABLE, "draft", true)));
        assertTrue(PullPlan.refusal(draft, PullOperation.MERGE).orElseThrow().contains("draft"));

        Optional<PullDetail> computing = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, Optional.empty(), "unknown", false)));
        assertTrue(
                PullPlan.refusal(computing, PullOperation.MERGE).orElseThrow().contains("still checking"));

        Optional<PullDetail> conflict = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, CONFLICT, "dirty", false)));
        assertTrue(PullPlan.refusal(conflict, PullOperation.MERGE).orElseThrow().contains("conflicts"));

        Optional<PullDetail> behind = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "behind", false)));
        assertTrue(PullPlan.refusal(behind, PullOperation.MERGE).orElseThrow().contains("behind"));

        Optional<PullDetail> blocked = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", false)));
        assertTrue(PullPlan.refusal(blocked, PullOperation.MERGE).orElseThrow().contains("Blocked"));
    }

    @Test
    void aCleanOrUnstablePullRequestCanBeMerged() {
        for (String state : new String[] {"clean", "unstable", "has_hooks"}) {
            Optional<PullDetail> detail = Optional.of(
                    PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, state, false)));
            assertTrue(PullPlan.refusal(detail, PullOperation.MERGE).isEmpty(), state);
            assertEquals(Optional.of(PullOperation.MERGE), PullPlan.mergeOffer(detail), state);
        }
    }

    @Test
    void theMergePopupOffersEveryMethodTheRepositoryAllows() {
        PullRequest pull = PullFixtures.clean()
                .withSettings(new MergeSettings(EnumSet.of(MergeMethod.SQUASH, MergeMethod.REBASE), false));
        assertEquals(
                List.of(
                        MergeChoice.of(PullOperation.MERGE, MergeMethod.SQUASH),
                        MergeChoice.of(PullOperation.MERGE, MergeMethod.REBASE)),
                PullPlan.mergeChoices(PullFixtures.detail(pull)));
        // Settings GitHub did not show offer the three methods, and GitHub refuses the ones it does not allow
        assertEquals(
                3,
                PullPlan.mergeChoices(PullFixtures.detail(PullFixtures.clean())).size());
    }

    @Test
    void autoMergeIsOfferedWhereARequirementIsMissingAndTheRepositoryAllowsIt() {
        MergeSettings allows = new MergeSettings(EnumSet.of(MergeMethod.SQUASH), true);
        PullDetail blocked =
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", true)
                        .withSettings(allows));
        assertEquals(
                List.of(
                        MergeChoice.of(PullOperation.AUTO_MERGE, MergeMethod.SQUASH),
                        MergeChoice.of(PullOperation.ADMIN_MERGE, MergeMethod.SQUASH)),
                PullPlan.mergeChoices(blocked),
                "auto-merge before the bypass");
        assertEquals(
                "Merge #42 into main squashed into one commit once the required reviews and checks pass?",
                PullPlan.question(blocked, MergeChoice.of(PullOperation.AUTO_MERGE, MergeMethod.SQUASH)));

        PullDetail clean = PullFixtures.detail(PullFixtures.clean().withSettings(allows));
        assertTrue(PullPlan.refusal(Optional.of(clean), PullOperation.AUTO_MERGE)
                .orElseThrow()
                .contains("can merge now"));

        PullDetail notAllowed =
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", false));
        assertEquals(
                Optional.of("The repository does not allow auto-merge"),
                PullPlan.refusal(Optional.of(notAllowed), PullOperation.AUTO_MERGE));
        assertTrue(PullPlan.mergeChoices(notAllowed).isEmpty());
        assertTrue(PullPlan.mergeRefusal(Optional.of(notAllowed)).orElseThrow().contains("Blocked"));
    }

    @Test
    void autoMergeOnCanBeTurnedOffAndShowsInTheStatus() {
        PullRequest pull = PullFixtures.autoMerging(
                PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", false)
                        .withSettings(new MergeSettings(EnumSet.of(MergeMethod.MERGE), true)),
                MergeMethod.REBASE);
        PullDetail detail = PullFixtures.detail(pull);
        assertEquals(List.of(MergeChoice.disableAutoMerge()), PullPlan.mergeChoices(detail));
        assertEquals(Optional.of(PullOperation.DISABLE_AUTO_MERGE), PullPlan.mergeOffer(Optional.of(detail)));
        assertEquals(
                "Auto-merge on: rebase and merge once the requirements pass",
                PullPlan.status(detail).text());
    }

    @Test
    void theMergeKeyBecomesAnAdminMergeOnlyWhereBranchProtectionBlocksIt() {
        Optional<PullDetail> blockedAdmin = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", true)));
        assertEquals(Optional.of(PullOperation.ADMIN_MERGE), PullPlan.mergeOffer(blockedAdmin));
        assertTrue(PullPlan.refusal(blockedAdmin, PullOperation.ADMIN_MERGE).isEmpty());

        // An admin of a pull request that is clean merges normally: no bypass is needed
        Optional<PullDetail> cleanAdmin = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "clean", true)));
        assertEquals(Optional.of(PullOperation.MERGE), PullPlan.mergeOffer(cleanAdmin));
        assertTrue(PullPlan.mergeChoices(cleanAdmin.get()).stream()
                .noneMatch(choice -> choice.operation() == PullOperation.ADMIN_MERGE));

        // A non-admin never gets an admin merge, even when it is blocked
        Optional<PullDetail> blockedUser = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", false)));
        assertEquals(Optional.empty(), PullPlan.mergeOffer(blockedUser));
        assertEquals(
                "Only an admin or a bypass actor can merge past branch protection",
                PullPlan.refusal(blockedUser, PullOperation.ADMIN_MERGE).orElseThrow());
    }

    @Test
    void theQuestionNamesTheChangeAndTheBranch() {
        PullDetail detail = PullFixtures.detail(PullFixtures.clean());
        assertEquals("Approve #42 as your review?", PullPlan.question(detail, PullOperation.APPROVE));
        assertEquals("Merge #42 into main with a merge commit?", PullPlan.question(detail, PullOperation.MERGE));
        assertEquals(
                "Admin merge #42 into main, bypassing branch protection?",
                PullPlan.question(detail, PullOperation.ADMIN_MERGE));
    }
}
