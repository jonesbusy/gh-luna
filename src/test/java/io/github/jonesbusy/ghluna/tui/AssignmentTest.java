package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Assigning and unassigning the signed-in user, from the dashboard and from a pull request. */
class AssignmentTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    /** No pull requests of the user's own, one review request (#42) and one assigned issue (#7). */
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
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    /** The dashboard once GitHub named the signed-in user, octocat. */
    private static AppModel signedIn() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        List<Effect> effects = ((Effect.Batch) model.start()).effects();
        long picker = effects.stream()
                .filter(Effect.Load.class::isInstance)
                .map(effect -> ((Effect.Load) effect).requestId())
                .findFirst()
                .orElseThrow();
        model.onOwners(picker, new RepoListing.Owners("octocat", "GH_TOKEN", List.of()));
        long id = effects.stream()
                .filter(Effect.LoadDashboard.class::isInstance)
                .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                .findFirst()
                .orElseThrow();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onDashboard(
                id,
                Dashboard.Group.ASSIGNED,
                new Items.Ready(
                        List.of(WorkNavigationTest.issue(GH_LUNA, 7).withAssignees(List.of("bob", "Octocat")))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        return model;
    }

    private static List<String> assignees(AppModel model, Dashboard.Group group, int number) {
        return model.state().dashboard().rows(group).stream()
                .filter(row -> row.number() == number)
                .findFirst()
                .orElseThrow()
                .assignees();
    }

    private static List<Integer> numbers(AppModel model, Dashboard.Group group) {
        return model.state().dashboard().rows(group).stream()
                .map(WorkItem::number)
                .toList();
    }

    private static String note(AppModel model) {
        return model.state().dashboard().bulk().note().orElseThrow().text();
    }

    @Test
    void iOnAReviewRequestAssignsItAndMovesItToTheAssignedTile() {
        AppModel model = dashboard();
        assertEquals(Dashboard.Group.REVIEW, model.state().dashboard().focus());

        model.update(Command.ASSIGN);
        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.ASSIGN, proposal.operation());
        assertEquals(
                List.of(42), proposal.items().stream().map(WorkItem::number).toList());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(List.of(42), run.items().stream().map(WorkItem::number).toList());

        Effect after = model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.ASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Assigned #42"))));

        assertEquals(List.of(), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(42, 7), numbers(model, Dashboard.Group.ASSIGNED));
        assertEquals("1 of 1 items assigned to you.", note(model));
        // GitHub's search lags behind the change: reading it now would put the item back
        assertEquals(Effect.NONE, after);
    }

    @Test
    void aProposalOnTheCursorItemSurvivesAReloadOfTheSearches() {
        AppModel model = dashboard();
        model.update(Command.ASSIGN);

        Effect reload = model.update(Command.REFRESH);
        long id = ((Effect.LoadDashboard) reload).requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of(PullFixtures.item(42))));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(WorkNavigationTest.issue(GH_LUNA, 7))));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));

        assertEquals(
                Optional.of(PullOperation.ASSIGN),
                model.state().dashboard().bulk().proposed().map(Dashboard.Bulk.Proposal::operation));
    }

    @Test
    void uOnTheAssignedTileUnassignsTheIssueUnderTheCursor() {
        AppModel model = dashboard();
        model.update(Command.PAGE_DOWN);
        assertEquals(Dashboard.Group.ASSIGNED, model.state().dashboard().focus());

        model.update(Command.UPDATE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.UNASSIGN, run.operation());
        assertEquals(List.of(7), run.items().stream().map(WorkItem::number).toList());

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.UNASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 7, true, "Unassigned #7"))));

        assertEquals(List.of(), numbers(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void aFailedAssignmentLeavesTheTilesAsTheyWere() {
        AppModel model = dashboard();
        model.update(Command.ASSIGN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.ASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 42, false, "Assign to you failed: Not Found"))));

        assertEquals(List.of(42), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(7), numbers(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void whatTheTilesShowAlreadyIsRefusedWithAReason() {
        AppModel model = dashboard();
        model.update(Command.UPDATE);
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals("You are not assigned to #42", note(model));

        model.update(Command.PAGE_DOWN);
        model.update(Command.ASSIGN);
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals("#7 is already assigned to you", note(model));
    }

    @Test
    void markedItemsAreAssignedTogether() {
        AppModel model = dashboard();
        model.update(Command.MARK);
        model.update(Command.PAGE_DOWN);
        model.update(Command.MARK);

        model.update(Command.ASSIGN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        assertEquals(List.of(42, 7), run.items().stream().map(WorkItem::number).toList());
    }

    @Test
    void anItemShowsInOneTileOnly() {
        WorkItem both = PullFixtures.item(42);
        Dashboard dashboard = Dashboard.initial()
                .withItems(Dashboard.Group.MINE, new Items.Ready(List.of(both)), TestClock.NOW)
                .withItems(Dashboard.Group.REVIEW, new Items.Ready(List.of(both, PullFixtures.item(43))), TestClock.NOW)
                .withItems(
                        Dashboard.Group.ASSIGNED, new Items.Ready(List.of(both, PullFixtures.item(43))), TestClock.NOW);

        assertEquals(List.of(both), dashboard.rows(Dashboard.Group.MINE));
        assertEquals(List.of(PullFixtures.item(43)), dashboard.rows(Dashboard.Group.ASSIGNED));
        assertEquals(List.of(), dashboard.rows(Dashboard.Group.REVIEW));
    }

    @Test
    void assigningFromThePullRequestScreenMovesItOnTheDashboard() {
        AppModel model = dashboard();
        model.update(Command.OPEN);
        assertEquals(Screen.REPOSITORY, model.state().screen());
        model.onPullDetail(model.state().open().requestId(), PullFixtures.detail(PullFixtures.clean()));

        model.update(Command.ASSIGN);
        assertEquals(
                Optional.of(PullOperation.ASSIGN),
                model.state().open().work().pull().orElseThrow().proposed());
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.ASSIGN, run.operation());

        model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.ASSIGN, 42, true, "Assigned"));

        assertEquals(List.of(), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(42, 7), numbers(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void theAssigneePickerStartsFromTheUserJustAssignedOrUnassigned() {
        AppModel model = signedIn();
        model.update(Command.ASSIGN);
        Effect.RunBulk assign = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        model.onBulkDone(new BulkResult(
                assign.requestId(),
                PullOperation.ASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 42, true, "Assigned #42"))));

        assertEquals(List.of("octocat"), assignees(model, Dashboard.Group.ASSIGNED, 42));

        model.update(Command.PAGE_DOWN);
        model.update(Command.MOVE_DOWN);
        model.update(Command.UPDATE);
        Effect.RunBulk unassign = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(List.of(7), unassign.items().stream().map(WorkItem::number).toList());
        model.onBulkDone(new BulkResult(
                unassign.requestId(),
                PullOperation.UNASSIGN,
                List.of(new BulkResult.Outcome(GH_LUNA, 7, true, "Unassigned #7"))));

        assertEquals(List.of(42), numbers(model, Dashboard.Group.ASSIGNED));
        assertEquals(List.of("octocat"), assignees(model, Dashboard.Group.ASSIGNED, 42));
    }

    @Test
    void assigningFromThePullRequestScreenGivesItsRowsTheUser() {
        AppModel model = signedIn();
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(PullFixtures.clean()));
        long lists = model.state().open().listsId();
        model.onPulls(lists, new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(43))));

        model.update(Command.ASSIGN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.ASSIGN, 42, true, "Assigned"));

        assertEquals(List.of("octocat"), assignees(model, Dashboard.Group.ASSIGNED, 42));
        List<WorkItem> rows = ((Items.Ready) model.state().open().work().pulls().items()).items();
        assertEquals(List.of("octocat"), rows.get(0).assignees());
        assertEquals(List.of(), rows.get(1).assignees());
    }

    @Test
    void anotherItemDoesNotOpenWhileAChangeRunsSoItsResultStillLands() {
        AppModel model = dashboard();
        model.update(Command.OPEN);
        model.onPullDetail(model.state().open().requestId(), PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.ASSIGN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));

        model.update(Command.SHOW_DASHBOARD);
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Screen.DASHBOARD, model.state().screen());
        assertTrue(note(model).contains("Wait"), note(model));

        model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.ASSIGN, 42, true, "Assigned"));
        assertEquals(List.of(42, 7), numbers(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void approvingFromThePullRequestScreenMovesItToTheReviewedTile() {
        AppModel model = dashboard();
        model.update(Command.OPEN);
        model.onPullDetail(model.state().open().requestId(), PullFixtures.detail(PullFixtures.clean()));
        model.update(Command.APPROVE);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.APPROVE, run.operation());

        model.onPullActionDone(new PullActionResult(run.requestId(), PullOperation.APPROVE, 42, true, "Approved"));

        assertEquals(List.of(), numbers(model, Dashboard.Group.REVIEW));
        assertEquals(List.of(42), numbers(model, Dashboard.Group.REVIEWED));
    }

    @Test
    void aFreshReadOfThePullRequestShowsItsNewLabelsOnTheDashboard() {
        AppModel model = dashboard();
        long id = PullFixtures.openedPull(model.update(Command.OPEN));

        model.onPullHead(id, PullFixtures.labelled("bug"));

        WorkItem row = model.state().dashboard().rows(Dashboard.Group.REVIEW).getFirst();
        assertEquals(List.of("bug"), row.labels());
    }

    @Test
    void uOnAPullRequestProposesUnassignNotAnUpdate() {
        AppModel model = PullFixtures.openPull(PullFixtures.detail(PullFixtures.clean()));

        model.update(Command.UPDATE);

        assertEquals(
                Optional.of(PullOperation.UNASSIGN),
                model.state().open().work().pull().orElseThrow().proposed());
        assertTrue(model.state().open().proposed().isEmpty());
    }

    @Test
    void withTheLoginKnownOnlyTheKeyThatAppliesIsOffered() {
        PullRequest clean = PullFixtures.clean();
        PullRequest mine = new PullRequest(
                clean.repo(),
                clean.number(),
                clean.title(),
                clean.author(),
                clean.state(),
                clean.draft(),
                clean.base(),
                clean.head(),
                clean.headSha(),
                clean.mergeable(),
                clean.mergeState(),
                clean.adminAccess(),
                clean.url(),
                List.of("bob", "Me"));
        Optional<String> me = Optional.of("me");

        assertEquals(
                Optional.of("You are already assigned to #42"),
                PullPlan.refusal(Optional.of(PullFixtures.detail(mine)), PullOperation.ASSIGN, me));
        assertTrue(PullPlan.refusal(Optional.of(PullFixtures.detail(mine)), PullOperation.UNASSIGN, me)
                .isEmpty());
        assertEquals(
                Optional.of("You are not assigned to #42"),
                PullPlan.refusal(Optional.of(PullFixtures.detail(clean)), PullOperation.UNASSIGN, me));
        // Without the login both are offered: GitHub's answer says what happened
        assertTrue(PullPlan.refusal(Optional.of(PullFixtures.detail(clean)), PullOperation.UNASSIGN, Optional.empty())
                .isEmpty());
    }

    /** {@link PullFixtures#clean()} assigned to {@code logins}. */
    private static PullRequest assignedTo(String... logins) {
        PullRequest pull = PullFixtures.clean();
        return new PullRequest(
                pull.repo(),
                pull.number(),
                pull.title(),
                pull.author(),
                pull.state(),
                pull.draft(),
                pull.base(),
                pull.head(),
                pull.headSha(),
                pull.mergeable(),
                pull.mergeState(),
                pull.adminAccess(),
                pull.url(),
                List.of(logins),
                pull.labels());
    }

    /** I: ticks the first login GitHub offers and sends the change, returning the head read it asks for. */
    private static long reassigned(AppModel model) {
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("octocat", "bob"));
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        return PullFixtures.openedPull(model.onPullActionDone(
                new PullActionResult(run.requestId(), PullOperation.REASSIGN, 42, true, "Changed the assignees")));
    }

    /** Q: ticks carol and sends the change, returning the head read it asks for. */
    private static long reviewersChanged(AppModel model) {
        Effect.LoadReviewers load = (Effect.LoadReviewers) model.update(Command.REVIEWERS);
        model.onReviewers(load.requestId(), "alice", List.of("carol"));
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        return PullFixtures.openedPull(model.onPullActionDone(new PullActionResult(
                run.requestId(), PullOperation.REQUEST_REVIEWS, 42, true, "Changed who is asked to review #42")));
    }

    @Test
    void theAssigneesChangedWithCapitalIMoveThePullRequestOnTheDashboard() {
        AppModel model = signedIn();
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(PullFixtures.clean()));

        model.onPullHead(reassigned(model), assignedTo("bob", "octocat"));

        assertEquals(List.of(42, 7), numbers(model, Dashboard.Group.ASSIGNED));
        assertEquals(List.of("bob", "octocat"), assignees(model, Dashboard.Group.ASSIGNED, 42));

        model.onPullHead(reassigned(model), assignedTo("bob"));

        assertEquals(List.of(7), numbers(model, Dashboard.Group.ASSIGNED));
        assertEquals(List.of(42), numbers(model, Dashboard.Group.REVIEW));
    }

    @Test
    void theReviewRequestsChangedWithQMoveThePullRequestOnTheDashboard() {
        AppModel model = signedIn();
        long id = PullFixtures.openedPull(model.update(Command.OPEN));
        model.onPullDetail(id, PullFixtures.detail(PullFixtures.clean().withReviewRequests(List.of("octocat"))));
        model.onPulls(model.state().open().listsId(), new Items.Ready(List.of(PullFixtures.item(42))));

        model.onPullHead(reviewersChanged(model), PullFixtures.clean().withReviewRequests(List.of("carol")));
        assertEquals(List.of(), numbers(model, Dashboard.Group.REVIEW), "the user is no longer asked to review");

        model.onPullHead(reviewersChanged(model), PullFixtures.clean().withReviewRequests(List.of("carol", "Octocat")));
        assertEquals(List.of(42), numbers(model, Dashboard.Group.REVIEW));
    }

    @Test
    void theAssignedTileFollowsAHeadThatAnswersOnceItsScreenIsLeft() {
        AppModel model = signedIn();
        Effect opened = model.update(Command.OPEN);
        PullRequest head = PullFixtures.clean();
        model.onPullDetail(PullFixtures.openedPull(opened), PullFixtures.detail(head));
        Effect again = model.update(Command.REFRESH);
        model.update(Command.CLOSE_OVERLAY);
        assertEquals(AppState.Screen.DASHBOARD, model.state().screen());

        model.onPullHead(PullFixtures.openedPull(again), PullFixtures.assigned(head, "octocat"));

        assertEquals(List.of(42, 7), numbers(model, Dashboard.Group.ASSIGNED));
    }

    @Test
    void aNewlyAssignedRepositoryRowJoinsTheDashboardWithTheChosenAssignees() {
        AppModel model = signedIn();
        model.update(Command.OPEN);
        model.update(Command.NEXT_TAB);
        model.onPulls(model.state().open().listsId(), new Items.Ready(List.of(PullFixtures.item(43))));
        model.update(Command.MARK);
        var load = assertInstanceOf(Effect.LoadAssignees.class, model.update(Command.ASSIGNEES));
        model.onAssignees(load.requestId(), List.of("octocat"));
        model.update(Command.MARK);
        model.update(Command.OPEN);
        var run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        model.onBulkDone(
                new BulkResult(
                        run.requestId(),
                        run.operation(),
                        List.of(new BulkResult.Outcome(GH_LUNA, 43, true, "Assigned"))),
                run.labels());
        assertEquals(List.of("octocat"), assignees(model, Dashboard.Group.ASSIGNED, 43));
    }

    @Test
    void aFilteredDashboardKeepsItsSelectionWhenAnEarlierRowBecomesADraft() {
        Dashboard.Group group = Dashboard.Group.MINE;
        Dashboard dashboard = Dashboard.initial()
                .withItems(
                        group,
                        new Items.Ready(List.of(PullFixtures.item(1), PullFixtures.item(2), PullFixtures.item(3))),
                        TestClock.NOW)
                .withFilter(group, ListFilter.initial().withKeyword("-is:draft", false))
                .moved(1);
        int first = dashboard.rows(group).getFirst().number();
        Dashboard changed = dashboard.withRelabelled(item ->
                item.number() == first ? item.withShown(item.title(), true, item.labels(), item.labelColors()) : item);
        assertEquals(2, changed.rows(group).size());
        assertEquals(dashboard.selected(), changed.selected());
    }
}
