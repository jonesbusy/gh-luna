package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** x closes an issue as completed: on its screen, on the issues tab, or on the dashboard. Enter confirms each. */
class IssueCloseTest {

    @Test
    void xOnTheIssueScreenProposesClosingItAsCompleted() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CLOSE);
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(Optional.of(PullOperation.CLOSE), issue.proposed());
        assertEquals(
                "Close #7 as completed?",
                IssuePlan.question(issue.head().orElseThrow(), PullOperation.CLOSE, Optional.empty()));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE, run.operation());
    }

    @Test
    void aClosedIssueIsNotClosedAgain() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.CLOSED, "completed", List.of(), List.of(), ""), List.of());
        model.update(Command.CLOSE);
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertTrue(issue.proposed().isEmpty());
        assertEquals("#7 is already closed", issue.note().orElseThrow().text());
    }

    @Test
    void aDoneCloseTakesTheIssueOffTheDashboardAndReadsTheListsAgain() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CLOSE);
        Effect.RunIssue run = (Effect.RunIssue) model.update(Command.OPEN);
        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), PullOperation.CLOSE, 7, true, "Closed #7"));
        assertTrue(
                after instanceof Effect.Batch batch
                        && batch.effects().stream().anyMatch(Effect.LoadWork.class::isInstance),
                after.toString());
    }

    @Test
    void xOnTheIssuesTabProposesClosingTheIssueUnderTheCursor() {
        AppModel model = IssueFixtures.opening();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        Dashboard.Bulk bulk = model.state().open().work().bulk();
        assertEquals(PullOperation.CLOSE, bulk.proposed().orElseThrow().operation());
        assertEquals(
                List.of(IssueFixtures.item()), bulk.proposed().orElseThrow().items());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE, run.operation());
        assertTrue(model.state().open().work().issue().isEmpty(), "Enter confirmed, it did not open the issue");
    }

    @Test
    void escCancelsTheCloseOnTheIssuesTab() {
        AppModel model = IssueFixtures.opening();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().open().work().bulk().proposed().isEmpty());
        assertEquals(AppState.Screen.REPOSITORY, model.state().screen());
    }

    @Test
    void aDoneCloseOnTheIssuesTabTakesTheIssueOffTheList() {
        AppModel model = IssueFixtures.opening();
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        Effect.RunBulk run = (Effect.RunBulk) model.update(Command.OPEN);
        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.CLOSE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 7, true, "Closed #7")),
                "issues"));
        assertTrue(model.state().open().work().issues().rows().isEmpty());
        assertEquals(
                "1 of 1 issues closed.",
                model.state().open().work().bulk().note().orElseThrow().text());
    }

    @Test
    void xOnTheDashboardClosesTheItemUnderTheCursorWhenNothingIsMarked() {
        AppModel model = new AppModel(
                new AppModel.Startup(java.nio.file.Path.of("/work"), Optional.empty(), Optional.empty(), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().dashboard().requestId();
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(IssueFixtures.item())));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());
        model.update(Command.CLOSE);
        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.CLOSE, proposal.operation());
        assertEquals(List.of(IssueFixtures.item()), proposal.items());
    }

    @Test
    void theBulkSummaryNamesTheItems() {
        BulkResult result = new BulkResult(
                1,
                PullOperation.CLOSE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 7, true, "Closed #7")),
                "issues");
        assertEquals("1 of 1 issues closed.", result.summary());
        assertEquals(
                "1 of 1 pull requests closed.",
                new BulkResult(
                                1,
                                PullOperation.CLOSE,
                                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Closed #42")))
                        .summary());
    }
}
