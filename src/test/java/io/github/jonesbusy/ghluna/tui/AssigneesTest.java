package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.Family;
import io.github.jonesbusy.ghluna.github.PullRequest;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** I picks the assignees among the users GitHub lets be assigned: on a pull request, or on the marked items. */
class AssigneesTest {

    private static final RepoRef GH_LUNA = PullFixtures.GH_LUNA;

    /** #42 with bob assigned. */
    private static AppModel openPull() {
        PullRequest clean = PullFixtures.clean();
        return PullFixtures.openPull(PullFixtures.detail(new PullRequest(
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
                List.of("bob"))));
    }

    private static PullScreen pull(AppModel model) {
        return model.state().open().work().pull().orElseThrow();
    }

    private static PullPopup.Labels popup(AppModel model) {
        return assertInstanceOf(PullPopup.Labels.class, pull(model).shownPopup().orElseThrow());
    }

    @Test
    void iOpensThePickerWithTheAssigneesTickedAndAsksWhoCanBeAssigned() {
        AppModel model = openPull();

        Effect.LoadAssignees load = assertInstanceOf(Effect.LoadAssignees.class, model.update(Command.ASSIGNEES));

        assertEquals(GH_LUNA, load.repo());
        PullPopup.Labels picker = popup(model);
        assertEquals(Picking.ASSIGNEES, picker.picking());
        assertTrue(picker.available().isEmpty());
        assertEquals(Set.of("bob"), picker.chosen());
    }

    @Test
    void enterProposesOnlyTheChangedAssigneesAndASecondEnterSendsThem() {
        AppModel model = openPull();
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("carol", "Alice"));
        assertEquals(List.of("Alice", "bob", "carol"), popup(model).available().orElseThrow());

        // Alice is first: tick her; then bob: untick him
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);

        PullChange.Assignees change = new PullChange.Assignees(List.of("Alice"), List.of("bob"));
        assertEquals(Optional.of(PullOperation.REASSIGN), pull(model).proposed());
        assertEquals(Optional.of(change), pull(model).change());
        assertEquals("On #42, assign Alice and unassign bob?", PullPlan.question(42, change));

        Effect.RunPull run = assertInstanceOf(Effect.RunPull.class, model.update(Command.OPEN));
        assertEquals(PullOperation.REASSIGN, run.operation());
        assertEquals(Optional.of(change), run.change());
    }

    @Test
    void theAssigneePickerCannotDelegateToCopilot() {
        AppModel model = openPull();
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("copilot-swe-agent", "Copilot-SWE-Agent[bot]", "alice"));

        assertEquals(List.of("alice", "bob"), popup(model).available().orElseThrow());
    }

    @Test
    void untouchedAssigneesAreNotProposed() {
        AppModel model = openPull();
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("bob"));

        model.update(Command.OPEN);

        assertTrue(pull(model).proposed().isEmpty());
        assertEquals(
                "The assignees are unchanged", pull(model).note().orElseThrow().text());
    }

    @Test
    void aFailedReadIsShownInThePicker() {
        AppModel model = openPull();
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);

        model.onAssigneesFailure(load.requestId(), "Not Found");

        assertEquals(
                Optional.of("Cannot read the assignable users: Not Found"),
                popup(model).failure());
    }

    @Test
    void anAnswerForTheLabelPickerDoesNotFillTheAssigneePicker() {
        AppModel model = openPull();
        Effect.LoadLabels labels = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.ASSIGNEES);

        model.onLabels(labels.requestId(), List.of("bug"));

        assertTrue(popup(model).available().isEmpty());
    }

    // The marked items

    private static WorkItem item(int number, String... assignees) {
        return new WorkItem(
                WorkItem.Kind.ISSUE,
                GH_LUNA,
                number,
                "Item " + number,
                "octocat",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(),
                TestClock.FIXED.instant(),
                "https://github.com/octocat/gh-luna/issues/" + number,
                Map.of(),
                false,
                Family.NONE,
                List.of(assignees));
    }

    private static AppModel dashboard(List<WorkItem> mine) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        long id = ((Effect.Batch) model.start())
                .effects().stream()
                        .filter(Effect.LoadDashboard.class::isInstance)
                        .map(effect -> ((Effect.LoadDashboard) effect).requestId())
                        .findFirst()
                        .orElseThrow();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(mine));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        model.update(Command.HOME);
        for (int index = 0; index < mine.size(); index++) {
            model.update(Command.MARK);
            model.update(Command.MOVE_DOWN);
        }
        return model;
    }

    @Test
    void theBulkPickerTicksWhoEveryItemHasAndCountsTheOthers() {
        BulkLabels picker =
                BulkLabels.loading(Picking.ASSIGNEES, 1, GH_LUNA, List.of(item(1, "bob", "carol"), item(2, "bob")));

        assertEquals(Set.of("bob"), picker.chosen());
        assertEquals(1, picker.count("carol"));
        assertEquals(
                "add alice to 2, remove carol from 1",
                BulkLabels.summary(
                        Picking.ASSIGNEES, List.of(item(1, "bob", "carol"), item(2, "bob")), List.of("alice", "bob")));
    }

    @Test
    void iOnTheMarkedItemsProposesTheTickedAssigneesAndTheListsShowThemOnceDone() {
        AppModel model = dashboard(List.of(item(7, "bob"), item(8)));

        Effect.LoadAssignees load = assertInstanceOf(Effect.LoadAssignees.class, model.update(Command.ASSIGNEES));
        assertEquals(Picking.ASSIGNEES, model.state().bulkLabels().orElseThrow().picking());
        model.onAssignees(load.requestId(), List.of("alice", "bob"));
        // bob is on one of the two: ticking him gives him to both
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);

        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.REASSIGN, proposal.operation());
        assertEquals(List.of("bob"), proposal.labels());
        assertEquals(List.of(8), proposal.items().stream().map(WorkItem::number).toList());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.REASSIGN, run.operation());
        model.onBulkDone(
                new BulkResult(
                        run.requestId(),
                        PullOperation.REASSIGN,
                        List.of(new BulkResult.Outcome(GH_LUNA, 8, true, "Changed the assignees of #8"))),
                run.labels());

        List<WorkItem> rows = model.state().dashboard().rows(Dashboard.Group.MINE);
        assertTrue(rows.stream().allMatch(row -> row.assignees().equals(List.of("bob"))));
    }

    @Test
    void bulkAssignmentNeitherSpreadsNorRemovesAnExistingCloudAssignment() {
        String agent = "copilot-swe-agent[bot]";
        AppModel model = dashboard(List.of(item(7, agent), item(8)));
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of("alice", "copilot-swe-agent"));

        BulkLabels picker = model.state().bulkLabels().orElseThrow();
        assertEquals(List.of("alice"), picker.available().orElseThrow());
        assertTrue(picker.changed().isEmpty());
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(List.of("alice"), run.labels());
        assertEquals("add alice to 2", BulkLabels.summary(Picking.ASSIGNEES, picker.items(), run.labels()));

        model.onBulkDone(
                new BulkResult(
                        run.requestId(),
                        PullOperation.REASSIGN,
                        List.of(
                                new BulkResult.Outcome(GH_LUNA, 7, true, "Changed #7"),
                                new BulkResult.Outcome(GH_LUNA, 8, true, "Changed #8"))),
                run.labels());
        List<WorkItem> rows = model.state().dashboard().rows(Dashboard.Group.MINE);
        for (WorkItem row : rows) {
            assertTrue(row.assigned("alice"));
            assertEquals(row.number() == 7, row.assigned(agent));
        }
    }

    @Test
    void eachPickerKnowsTheChangeItWrites() {
        assertEquals(
                Picking.ASSIGNEES, Picking.changedBy(PullOperation.REASSIGN).orElseThrow());
        assertEquals(Picking.LABELS, Picking.changedBy(PullOperation.RELABEL).orElseThrow());
    }
}
