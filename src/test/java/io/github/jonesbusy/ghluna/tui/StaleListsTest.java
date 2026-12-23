package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A change made on one screen reaches the lists and the dashboard behind it, without r. */
class StaleListsTest {

    /** Signed in as {@code login}, with every dashboard tile read: {@code items} in {@code group}. */
    private static AppModel withDashboard(AppModel model, String login, Dashboard.Group group, WorkItem... items) {
        model.onOwners(model.state().picker().requestId(), new RepoListing.Owners(login, "GH_TOKEN", List.of()));
        long id = model.state().dashboard().requestId();
        for (Dashboard.Group each : Dashboard.Group.values()) {
            model.onDashboard(id, each, new Items.Ready(each == group ? List.of(items) : List.of()));
            model.onDashboardDone(id, each);
        }
        return model;
    }

    private static List<Integer> tile(AppModel model, Dashboard.Group group) {
        return model.state().dashboard().allRows(group).stream()
                .map(WorkItem::number)
                .toList();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(point -> model.update(new Action.Type(point)));
    }

    private static Effect.RunPull runPull(AppModel model, Command command) {
        model.update(command);
        return assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
    }

    private static Effect done(AppModel model, Effect.RunPull run) {
        return model.onPullActionDone(new PullActionResult(run.requestId(), run.operation(), 42, true, "Done"));
    }

    @Test
    void anItemClosedFromItsScreenLeavesWhatGitHubsSearchFound() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE_OVERLAY);
        long lists = model.state().open().requestId();
        model.onPulls(lists, new Items.Ready(List.of(PullFixtures.item(50)), Optional.empty(), true));
        model.update(Command.START_FILTER);
        type(model, "thing");
        Effect.SearchWork search = Effects.find(model.update(Command.OPEN), Effect.SearchWork.class);
        model.onSearchWork(search.requestId(), true, 1, new Items.Ready(List.of(PullFixtures.item(42))));
        model.update(Command.END);
        assertEquals(
                42, model.state().open().work().pulls().selected().orElseThrow().number());
        long pull = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(pull, PullFixtures.detail(PullFixtures.clean()));

        done(model, runPull(model, Command.CLOSE));

        assertEquals(
                List.of(50),
                model.state().open().work().pulls().rows().stream()
                        .map(WorkItem::number)
                        .toList());
    }

    @Test
    void anIssueClosedAsADuplicateLeavesTheDashboard() {
        AppModel model = withDashboard(
                IssueFixtures.opened(IssueFixtures.open(), List.of()),
                "octocat",
                Dashboard.Group.ASSIGNED,
                IssueFixtures.item());
        model.update(Command.RELATIONS);
        model.update(Command.APPROVE);
        model.update(Command.PREVIOUS_TAB);
        type(model, "15");
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));

        model.onIssueActionDone(new PullActionResult(run.requestId(), PullOperation.RELATE, 7, true, "Closed"));

        assertEquals(List.of(), tile(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void anApprovalReadsTheListsAndTheDashboardTakesTheirDecision() {
        AppModel model = withDashboard(
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean())),
                "octocat",
                Dashboard.Group.REVIEW,
                PullFixtures.item(42).withReview(ReviewDecision.REQUIRED));

        Effect after = done(model, runPull(model, Command.APPROVE));
        Effect.LoadWork work = Effects.find(after, Effect.LoadWork.class);
        model.onPulls(
                work.requestId(), new Items.Ready(List.of(PullFixtures.item(42).withReview(ReviewDecision.APPROVED))));

        assertEquals(
                ReviewDecision.APPROVED,
                model.state()
                        .dashboard()
                        .allRows(Dashboard.Group.REVIEWED)
                        .getFirst()
                        .review());
    }

    @Test
    void anItemNoTileShowsJoinsTheAssignedOneOnceAssigned() {
        AppModel model = withDashboard(
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean())), "octocat", Dashboard.Group.MINE);

        done(model, runPull(model, Command.ASSIGN));

        assertEquals(List.of(42), tile(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void aReopenedPullRequestGoesBackToItsAuthorsTile() {
        AppModel model = withDashboard(
                PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean())),
                "alice",
                Dashboard.Group.MINE,
                PullFixtures.item(42));
        Effect closed = done(model, runPull(model, Command.CLOSE));
        assertEquals(List.of(), tile(model, Dashboard.Group.MINE));
        model.onPullHead(
                PullFixtures.openedPull(closed),
                PullFixtures.pull(WorkItem.State.CLOSED, false, Optional.empty(), "unknown", false));

        Effect reopened = done(model, runPull(model, Command.CLOSE));
        model.onPullHead(PullFixtures.openedPull(reopened), PullFixtures.clean());

        assertEquals(List.of(42), tile(model, Dashboard.Group.MINE));
    }

    @Test
    void anItemOpenedWhileABulkChangeRanOnItIsReadAgain() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.CLOSE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        long pull = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(pull, PullFixtures.detail(PullFixtures.clean()));

        Effect after = model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.CLOSE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Closed"))));

        Effect.LoadPull read = Effects.find(after, Effect.LoadPull.class);
        assertEquals(42, read.number());
        assertTrue(read.parts().contains(PullScreen.Part.HEAD));
    }
}
