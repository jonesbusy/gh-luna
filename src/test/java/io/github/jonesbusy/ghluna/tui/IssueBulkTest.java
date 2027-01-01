package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Bulk changes on issues: marking on the issues tab, closing as completed or as not planned, and assigning. x on a
 * proposed close switches the reason.
 */
class IssueBulkTest {

    private static WorkItem issue(int number) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                PullFixtures.GH_LUNA,
                number,
                "Issue " + number,
                "bob",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/gh-luna/issues/" + number);
    }

    /** A repository on its issues tab, listing #7 and #8, with pull request #42 on the other tab. */
    private static AppModel issues() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onIssues(id, new Items.Ready(List.of(issue(7), issue(8))));
        model.update(Command.TAB_ISSUES);
        return model;
    }

    private static AppModel bothMarked() {
        AppModel model = issues();
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        return model;
    }

    private static Dashboard.Bulk.Proposal proposal(AppModel model) {
        return model.state().open().work().bulk().proposed().orElseThrow();
    }

    private static List<Integer> numbers(List<WorkItem> items) {
        return items.stream().map(WorkItem::number).toList();
    }

    @Test
    void spaceMarksIssuesOnTheIssuesTab() {
        AppModel model = bothMarked();
        assertEquals(List.of(7, 8), numbers(model.state().open().work().bulk().marked()));
        String frame = ScreensGoldenTest.frame(model, 80, 24);
        assertTrue(frame.contains(" *● #7"), frame);
        assertTrue(frame.contains("›*● #8"), frame);
    }

    @Test
    void xClosesTheMarkedIssuesAsCompletedAndXAgainAsNotPlanned() {
        AppModel model = bothMarked();

        model.update(Command.CLOSE);
        assertEquals(PullOperation.CLOSE, proposal(model).operation());
        assertEquals(List.of(7, 8), numbers(proposal(model).items()));

        model.update(Command.CLOSE);
        assertEquals(PullOperation.CLOSE_NOT_PLANNED, proposal(model).operation());
        assertEquals(List.of(7, 8), numbers(proposal(model).items()));

        model.update(Command.CLOSE);
        assertEquals(PullOperation.CLOSE, proposal(model).operation());

        model.update(Command.CLOSE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE_NOT_PLANNED, run.operation());
        assertEquals(List.of(7, 8), numbers(run.items()));
    }

    @Test
    void switchingTabDropsTheSummaryOfAFinishedChange() {
        AppModel model = bothMarked();
        model.update(Command.CLOSE);
        Effect.RunBulk run = (Effect.RunBulk) model.update(Command.OPEN);
        model.onBulkDone(new BulkResult(
                run.requestId(),
                run.operation(),
                List.of(
                        new BulkResult.Outcome(PullFixtures.GH_LUNA, 7, true, "Closed #7"),
                        new BulkResult.Outcome(PullFixtures.GH_LUNA, 8, true, "Closed #8")),
                "issues"));
        assertTrue(model.state().open().work().bulk().note().isPresent());

        model.update(Command.TAB_PULLS);
        model.update(Command.TAB_ISSUES);

        assertEquals(Section.ISSUES, model.state().open().work().section());
        assertTrue(model.state().open().work().bulk().note().isEmpty());
    }

    @Test
    void aDoneCloseAsNotPlannedTakesTheIssuesOffTheList() {
        AppModel model = bothMarked();
        model.update(Command.CLOSE);
        model.update(Command.CLOSE);
        Effect.RunBulk run = (Effect.RunBulk) model.update(Command.OPEN);

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.CLOSE_NOT_PLANNED,
                List.of(
                        new BulkResult.Outcome(PullFixtures.GH_LUNA, 7, true, "Closed #7 as not planned"),
                        new BulkResult.Outcome(PullFixtures.GH_LUNA, 8, true, "Closed #8 as not planned")),
                "issues"));

        assertTrue(model.state().open().work().issues().rows().isEmpty());
        assertEquals(
                "2 of 2 issues closed as not planned.",
                model.state().open().work().bulk().note().orElseThrow().text());
    }

    @Test
    void iAndUAssignAndUnassignTheMarkedIssues() {
        AppModel model = bothMarked();

        model.update(Command.ASSIGN);
        assertEquals(PullOperation.ASSIGN, proposal(model).operation());
        assertEquals(List.of(7, 8), numbers(proposal(model).items()));

        model.update(Command.UPDATE);
        assertEquals(PullOperation.UNASSIGN, proposal(model).operation());
        assertEquals(List.of(7, 8), numbers(proposal(model).items()));
    }

    @Test
    void iWithNothingMarkedAssignsTheIssueUnderTheCursor() {
        AppModel model = issues();
        model.update(Command.MOVE_DOWN);

        model.update(Command.ASSIGN);

        assertEquals(PullOperation.ASSIGN, proposal(model).operation());
        assertEquals(List.of(8), numbers(proposal(model).items()));
    }

    @Test
    void eachTabActsOnItsOwnMarks() {
        AppModel model = issues();
        model.update(Command.MARK);
        model.update(Command.TAB_PULLS);
        model.update(Command.MARK);

        model.update(Command.APPROVE);
        assertEquals(List.of(42), numbers(proposal(model).items()));
        model.update(Command.CLOSE_OVERLAY);

        model.update(Command.TAB_ISSUES);
        model.update(Command.CLOSE);
        assertEquals(List.of(7), numbers(proposal(model).items()));
    }

    @Test
    void xOnTheIssueScreenSwitchesToNotPlanned() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CLOSE);
        model.update(Command.CLOSE);

        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(Optional.of(PullOperation.CLOSE_NOT_PLANNED), issue.proposed());
        assertEquals(
                "Close #7 as not planned?",
                IssuePlan.question(issue.head().orElseThrow(), PullOperation.CLOSE_NOT_PLANNED, Optional.empty()));
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.CLOSE_NOT_PLANNED, run.operation());
    }

    @Test
    void xOnTheDashboardSwitchesTheReasonWhenAnIssueIsProposed() {
        AppModel model = dashboard(List.of(issue(7), WorkNavigationTest.pull(PullFixtures.GH_LUNA, 42)));
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);

        model.update(Command.CLOSE);
        model.update(Command.CLOSE);

        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.CLOSE_NOT_PLANNED, proposal.operation());
        assertEquals(2, proposal.items().size());
    }

    @Test
    void xOnTheDashboardKeepsACloseOfPullRequestsOnly() {
        AppModel model = dashboard(List.of(WorkNavigationTest.pull(PullFixtures.GH_LUNA, 42)));
        model.update(Command.MARK);

        model.update(Command.CLOSE);
        model.update(Command.CLOSE);

        assertEquals(
                PullOperation.CLOSE,
                model.state().dashboard().bulk().proposed().orElseThrow().operation());
    }

    @Test
    void aPullRequestIsNeverClosedAsNotPlanned() {
        assertEquals(
                Optional.of("A pull request closes without a reason: not planned is for issues"),
                PullPlan.refusal(
                        Optional.of(PullFixtures.detail(PullFixtures.clean())), PullOperation.CLOSE_NOT_PLANNED));
    }

    private static AppModel dashboard(List<WorkItem> items) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        model.start();
        long id = model.state().dashboard().requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(items));
        return model;
    }
}
