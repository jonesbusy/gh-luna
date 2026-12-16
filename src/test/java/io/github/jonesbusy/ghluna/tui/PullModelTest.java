package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The pull request screen: opened from the pull requests tab, changed only after a proposal is confirmed. */
class PullModelTest {

    private static final Path ROOT = Path.of("/work");

    /** A repository opened on its pull requests tab, with one pull request (#42) in the list. */
    private static AppModel onThePullsTab() {
        AppModel model = new AppModel(
                new AppModel.Startup(ROOT, Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        Effect.LoadRepo load = find(model.start(), Effect.LoadRepo.class);
        model.onPulls(load.requestId(), new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(load.requestId(), new Items.Ready(List.of()));
        model.update(Command.TAB_PULLS);
        return model;
    }

    /** The first effect of the type, looking inside batches at any depth. */
    private static <T extends Effect> T find(Effect effect, Class<T> type) {
        return flatten(effect).stream()
                .filter(type::isInstance)
                .map(type::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("no " + type.getSimpleName() + " in " + effect));
    }

    private static List<Effect> flatten(Effect effect) {
        if (effect instanceof Effect.Batch batch) {
            return batch.effects().stream()
                    .flatMap(child -> flatten(child).stream())
                    .toList();
        }
        return List.of(effect);
    }

    private static PullDetail detail(PullRequest pull) {
        return PullFixtures.withComments(
                pull,
                List.of(
                        new Comment("dave", Instant.parse("2026-12-04T09:00:00Z"), "Looks good", false),
                        new Comment("erin", Instant.parse("2026-12-05T09:00:00Z"), "Nit", true)),
                List.of(PullFixtures.review("carol", "APPROVED")));
    }

    /** Opens #42 and gives GitHub's answer for it. */
    private static AppModel openWith(PullRequest pull) {
        AppModel model = onThePullsTab();
        Effect effect = model.update(Command.OPEN);
        long id = find(effect, Effect.LoadPull.class).requestId();
        model.onPullDetail(id, detail(pull));
        return model;
    }

    @Test
    void enterOnAPullRequestOpensItAndAsksGitHubForIt() {
        AppModel model = onThePullsTab();
        Effect effect = model.update(Command.OPEN);
        Effect.LoadPull load = assertInstanceOf(Effect.LoadPull.class, effect);
        assertEquals(42, load.number());
        assertNotEquals(model.state().open().requestId(), load.requestId(), "a fresh id per opening");
        assertEquals(Screen.REPOSITORY, model.state().screen());
        assertEquals(42, model.state().open().work().pull().orElseThrow().number());
    }

    @Test
    void theDetailOfAnotherPullRequestIsIgnored() {
        AppModel model = onThePullsTab();
        long id = find(model.update(Command.OPEN), Effect.LoadPull.class).requestId();
        model.onPullDetail(
                id,
                detail(new PullRequest(
                        PullFixtures.GH_LUNA,
                        7,
                        "Other",
                        "bob",
                        WorkItem.State.OPEN,
                        false,
                        "main",
                        "x",
                        "s",
                        Optional.of(true),
                        "clean",
                        false,
                        "u")));
        assertTrue(model.state().open().work().pull().orElseThrow().detail().isEmpty());
    }

    @Test
    void aStaleRequestIsIgnored() {
        AppModel model = onThePullsTab();
        long id = find(model.update(Command.OPEN), Effect.LoadPull.class).requestId();
        model.onPullDetail(id - 1, detail(PullFixtures.clean()));
        assertTrue(model.state().open().work().pull().orElseThrow().detail().isEmpty());
    }

    @Test
    void approvalIsProposedThenRunsOnlyOnEnterWithTheHeadItWasShownWith() {
        AppModel model = openWith(PullFixtures.clean());
        assertEquals(Effect.NONE, model.update(Command.APPROVE));
        assertEquals(
                Optional.of(PullOperation.APPROVE),
                model.state().open().work().pull().orElseThrow().proposed());

        Effect effect = model.update(Command.OPEN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, effect);
        assertEquals(PullOperation.APPROVE, run.operation());
        assertEquals(42, run.number());
        assertEquals("abc123", run.headSha());
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertEquals(Optional.of(PullOperation.APPROVE), pull.running());
        assertTrue(pull.proposed().isEmpty());
    }

    @Test
    void mergeOfABlockedPullRequestIsRefusedForAUserWithoutAdminRights() {
        AppModel model = openWith(PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(true), "blocked", false));
        model.update(Command.MERGE);
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.proposed().isEmpty());
        assertFalse(pull.note().orElseThrow().ok());
        assertTrue(pull.note().orElseThrow().text().contains("Blocked by branch protection"));
    }

    @Test
    void aBlockedPullRequestForAnAdminIsOfferedAnAdminMerge() {
        AppModel model = openWith(PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(true), "blocked", true));
        model.update(Command.MERGE);
        PullPopup.Merge merge = assertInstanceOf(
                PullPopup.Merge.class, model.state().detailPopup().orElseThrow());
        assertEquals(PullOperation.ADMIN_MERGE, merge.chosen().orElseThrow().operation());
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.ADMIN_MERGE, run.operation());
    }

    @Test
    void aCommitThatArrivesWhileTheMergePopupIsOpenIsNotMergedUnseen() {
        AppModel model = onThePullsTab();
        long id = find(model.update(Command.OPEN), Effect.LoadPull.class).requestId();
        model.onPullDetail(id, detail(PullFixtures.clean()));
        // r, then m before GitHub answers: the popup is offered for the commit on screen
        long again = find(model.update(Command.REFRESH), Effect.LoadPull.class).requestId();
        model.update(Command.MERGE);
        PullRequest shown = PullFixtures.clean();
        model.onPullHead(
                again,
                new PullRequest(
                        shown.repo(),
                        shown.number(),
                        shown.title(),
                        shown.author(),
                        shown.state(),
                        shown.draft(),
                        shown.base(),
                        shown.head(),
                        "def456",
                        shown.mergeable(),
                        shown.mergeState(),
                        shown.adminAccess(),
                        shown.url()));

        assertEquals(Effect.NONE, model.update(Command.OPEN));
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.running().isEmpty());
        assertTrue(pull.note().orElseThrow().text().contains("New commits arrived"));
    }

    @Test
    void theMergePopupSendsTheChosenMethodAndEscWritesNothing() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.MERGE);
        assertEquals(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().detailPopup().isEmpty());

        model.update(Command.MERGE);
        model.update(Command.MOVE_DOWN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.MERGE, run.operation());
        assertEquals(Optional.of(new PullChange.Merge(MergeMethod.SQUASH)), run.change());
        assertTrue(model.state().detailPopup().isEmpty(), "the popup closes once the merge starts");
    }

    @Test
    void autoMergeOnIsTurnedOffFromTheMergePopup() {
        AppModel model = openWith(PullFixtures.autoMerging(
                PullFixtures.pull(WorkItem.State.OPEN, false, Optional.of(true), "blocked", false),
                MergeMethod.SQUASH));
        model.update(Command.MERGE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.DISABLE_AUTO_MERGE, run.operation());
        assertEquals(Optional.empty(), run.change());
    }

    @Test
    void aMergeWaitsForEnterAndSendsTheHeadThatWasShown() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.MERGE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.MERGE, run.operation());
        assertEquals(Optional.of(new PullChange.Merge(MergeMethod.MERGE)), run.change());
        assertEquals("abc123", run.headSha());
    }

    @Test
    void escCancelsTheProposalThenGoesBackToThePullsTab() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.APPROVE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().orElseThrow().proposed().isEmpty());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(Section.PULLS, model.state().open().work().section());
    }

    @Test
    void tabLeavesAPullRequestAndTheNumberKeysDoNothingInIt() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.TAB_ISSUES);
        assertEquals(Section.PULLS, model.state().open().work().section());
        assertTrue(model.state().open().work().pull().isPresent());

        model.update(Command.NEXT_TAB);
        assertTrue(model.state().open().work().pull().isEmpty());
        assertEquals(Section.PULLS, model.state().open().work().section());
    }

    @Test
    void theCursorMovesOverTheDescriptionAndTheCommentsAndStaysInTheList() {
        AppModel model = openWith(PullFixtures.clean());
        for (int i = 0; i < 5; i++) {
            model.update(Command.MOVE_DOWN);
        }
        // The description, then two comments
        assertEquals(2, model.state().open().work().pull().orElseThrow().clampedCursor());
        model.update(Command.MOVE_UP);
        model.update(Command.MOVE_UP);
        model.update(Command.MOVE_UP);
        assertEquals(0, model.state().open().work().pull().orElseThrow().clampedCursor());
    }

    @Test
    void aFinishedChangeShowsItsOutcomeAndReadsTheRepositoryAgain() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.APPROVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        Effect after = model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.APPROVE, 42, true, "Approved #42"));
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.running().isEmpty());
        assertTrue(pull.note().orElseThrow().ok());
        assertEquals("Approved #42", pull.note().orElseThrow().text());
        find(after, Effect.LoadPull.class);
    }

    @Test
    void tMarksADraftReadyOnlyOnEnterThenReadsItAndTheListsAgain() {
        AppModel model = openWith(PullFixtures.pull(WorkItem.State.OPEN, true, Optional.of(true), "draft", false));
        assertEquals(Effect.NONE, model.update(Command.DRAFT));
        assertEquals(
                Optional.of(PullOperation.MARK_READY),
                model.state().open().work().pull().orElseThrow().proposed());

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.MARK_READY, run.operation());
        Effect after = model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.MARK_READY, 42, true, "Marked #42 ready for review"));
        find(after, Effect.LoadPull.class);
        find(after, Effect.LoadWork.class);
    }

    @Test
    void tProposesConvertingAnOpenPullRequestToADraft() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.DRAFT);
        assertEquals(
                Optional.of(PullOperation.CONVERT_TO_DRAFT),
                model.state().open().work().pull().orElseThrow().proposed());
    }

    @Test
    void tOnAMergedPullRequestIsRefusedWithTheReason() {
        AppModel model = openWith(PullFixtures.pull(WorkItem.State.MERGED, false, Optional.of(true), "clean", false));
        model.update(Command.DRAFT);
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertTrue(pull.proposed().isEmpty());
        assertEquals("#42 is already merged", pull.note().orElseThrow().text());
    }

    @Test
    void aRefusedChangeShowsGitHubsReasonAndChangesNothing() {
        AppModel model = openWith(PullFixtures.clean());
        model.update(Command.APPROVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.MERGE, 42, false, "Merge failed: not mergeable"));
        PullScreen pull = model.state().open().work().pull().orElseThrow();
        assertFalse(pull.note().orElseThrow().ok());
        assertEquals("Merge failed: not mergeable", pull.note().orElseThrow().text());
    }
}
