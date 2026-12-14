package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.PullPlan.Tone;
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
            assertEquals(PullOperation.MERGE, PullPlan.mergeOperation(detail.get()), state);
        }
    }

    @Test
    void theMergeKeyBecomesAnAdminMergeOnlyWhereBranchProtectionBlocksIt() {
        Optional<PullDetail> blockedAdmin = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", true)));
        assertEquals(PullOperation.ADMIN_MERGE, PullPlan.mergeOperation(blockedAdmin.get()));
        assertTrue(PullPlan.refusal(blockedAdmin, PullOperation.ADMIN_MERGE).isEmpty());

        // An admin of a pull request that is clean merges normally: no bypass is needed
        Optional<PullDetail> cleanAdmin = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "clean", true)));
        assertEquals(PullOperation.MERGE, PullPlan.mergeOperation(cleanAdmin.get()));

        // A non-admin never gets an admin merge, even when it is blocked
        Optional<PullDetail> blockedUser = Optional.of(
                PullFixtures.detail(PullFixtures.pull(WorkItem.State.OPEN, false, MERGEABLE, "blocked", false)));
        assertEquals(PullOperation.MERGE, PullPlan.mergeOperation(blockedUser.get()));
        assertEquals(
                "Only an admin can merge past branch protection",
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
