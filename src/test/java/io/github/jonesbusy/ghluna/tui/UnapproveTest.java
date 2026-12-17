package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullDetail;
import io.github.jonesbusy.ghluna.github.Review;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Withdrawing the signed-in user's approval, so the pull request is a review request again. */
class UnapproveTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    /** One review request (#42), one pull request the user reviewed (#43) and one assigned issue (#7). */
    private static AppModel dashboard() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        Effect start = model.start();
        long id = ((Effect.Batch) start)
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of(PullFixtures.item(43))));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static List<Integer> numbers(AppModel model, Dashboard.Group group) {
        return model.state().dashboard().rows(group).stream()
                .map(WorkItem::number)
                .toList();
    }

    @Test
    void shiftAOnAReviewedPullRequestMovesItBackToTheReviewRequests() {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.REVIEWED, model.state().dashboard().focus());

        model.update(Command.UNAPPROVE);
        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.UNAPPROVE, proposal.operation());
        assertEquals(
                List.of(43), proposal.items().stream().map(WorkItem::number).toList());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        Effect after = model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.UNAPPROVE,
                List.of(new BulkResult.Outcome(GH_LUNA, 43, true, "Withdrew your approval of #43"))));

        assertEquals(List.of(43, 42), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(), numbers(model, Dashboard.Group.REVIEWED));
        // GitHub's search lags behind the change: reading it now would put the pull request back
        assertEquals(Effect.NONE, after);
    }

    @Test
    void aFailedWithdrawalLeavesThePullRequestWhereItWas() {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        model.update(Command.PAGE_DOWN);
        model.update(Command.UNAPPROVE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.UNAPPROVE,
                List.of(new BulkResult.Outcome(GH_LUNA, 43, false, "You have no approval on #43 to withdraw"))));

        assertEquals(List.of(42), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(43), numbers(model, Dashboard.Group.REVIEWED));
    }

    @Test
    void anIssueHasNoApprovalToWithdraw() {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());

        model.update(Command.UNAPPROVE);

        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(
                "#7 is an issue: only a pull request has an approval",
                model.state().dashboard().bulk().note().orElseThrow().text());
    }

    @Test
    void aPullRequestTheUserDidNotApproveRefusesTheWithdrawal() {
        PullDetail detail = new PullDetail(
                PullFixtures.clean(),
                List.of(new Review("me", "CHANGES_REQUESTED", Instant.parse("2026-12-01T10:00:00Z"))),
                List.of(),
                PullDetail.Checks.none());
        assertEquals(
                Optional.of("You have not approved #42"),
                PullPlan.refusal(Optional.of(detail), PullOperation.UNAPPROVE, Optional.of("me")));
        assertFalse(PullPlan.approvedBy(Optional.of(detail), Optional.of("me")));
    }

    @Test
    void theUsersStandingApprovalOffersTheWithdrawal() {
        PullDetail detail = new PullDetail(
                PullFixtures.clean(),
                List.of(new Review("me", "APPROVED", Instant.parse("2026-12-01T10:00:00Z"))),
                List.of(),
                PullDetail.Checks.none());
        assertEquals(
                Optional.empty(), PullPlan.refusal(Optional.of(detail), PullOperation.UNAPPROVE, Optional.of("me")));
        assertTrue(PullPlan.approvedBy(Optional.of(detail), Optional.of("me")));
    }
}
