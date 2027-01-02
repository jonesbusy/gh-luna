package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

/** Giving the marked pull requests or issues the same labels, from the dashboard or a repository tab. */
class BulkLabelsTest {

    private static final RepoRef GH_LUNA = new RepoRef("octocat", "gh-luna");
    private static final RepoRef OTHER = new RepoRef("octocat", "other");

    private static WorkItem item(RepoRef repo, WorkItem.Kind kind, int number, String... labels) {
        return new WorkItem(
                kind,
                repo,
                number,
                "Item " + number,
                "octocat",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of(labels),
                TestClock.FIXED.instant(),
                "https://github.com/" + repo.fullName() + "/issues/" + number);
    }

    private static WorkItem pull(int number, String... labels) {
        return item(GH_LUNA, WorkItem.Kind.PULL_REQUEST, number, labels);
    }

    private static WorkItem issue(int number, String... labels) {
        return item(GH_LUNA, WorkItem.Kind.ISSUE, number, labels);
    }

    // The picker

    @Test
    void opensWithTheLabelsEveryItemHasTicked() {
        BulkLabels labels = BulkLabels.loading(Picking.LABELS, 1, List.of(pull(1, "bug", "ui"), pull(2, "bug")));

        assertEquals(Set.of("bug"), labels.chosen());
    }

    @Test
    void listsTheRepositoryLabelsAndTheItemsOwnSorted() {
        BulkLabels labels = BulkLabels.loading(Picking.LABELS, 1, List.of(pull(1, "legacy")))
                .withAvailable(List.of("ui", "Bug"), Map.of());

        assertEquals(Optional.of(List.of("Bug", "legacy", "ui")), labels.available());
    }

    @Test
    void countsTheItemsThatHaveALabel() {
        BulkLabels labels =
                BulkLabels.loading(Picking.LABELS, 1, List.of(pull(1, "bug", "ui"), pull(2, "bug"), pull(3)));

        assertEquals(2, labels.count("bug"));
        assertEquals(1, labels.count("ui"));
        assertEquals(0, labels.count("docs"));
    }

    @Test
    void aLabelOnlySomeItemsHaveStaysUntilItIsChosen() {
        WorkItem first = pull(1, "ui");
        WorkItem second = pull(2);
        BulkLabels labels = BulkLabels.loading(Picking.LABELS, 1, List.of(first, second))
                .withAvailable(List.of("bug", "ui"), Map.of());

        BulkLabels bug = labels.toggled();
        assertEquals(new BulkLabels.Change(List.of("bug"), List.of()), bug.change());
        assertEquals(List.of("ui", "bug"), bug.change().applied(Picking.LABELS, first));
        assertEquals(List.of("bug"), bug.change().applied(Picking.LABELS, second));

        BulkLabels ui = labels.moved(1).toggled();
        assertEquals(new BulkLabels.Change(List.of("ui"), List.of()), ui.change());
        assertEquals(List.of(second), ui.changed());
        ui = ui.toggled();
        assertEquals(new BulkLabels.Change(List.of(), List.of("ui")), ui.change());
        assertEquals(List.of(first), ui.changed());
        assertEquals(BulkLabels.Change.NONE, ui.toggled().change());
    }

    @Test
    void aLabelEveryItemHasComesOffOnceUnticked() {
        BulkLabels labels = BulkLabels.loading(Picking.LABELS, 1, List.of(pull(1, "bug"), pull(2, "bug")))
                .withAvailable(List.of("bug"), Map.of());

        assertEquals(BulkLabels.Change.NONE, labels.change());
        assertEquals(List.of("bug"), labels.toggled().change().remove());
        assertEquals(labels, labels.toggled().toggled());
    }

    @Test
    void theSummaryCountsTheItemsEachLabelChanges() {
        List<WorkItem> items = List.of(pull(1, "bug", "ui"), pull(2, "ui"), pull(3));

        assertEquals(
                "add bug to 2, remove ui from 2",
                new BulkLabels.Change(List.of("bug"), List.of("ui")).summary(Picking.LABELS, items));
    }

    @Test
    void severalRepositoriesOfferOnlyTheLabelsTheyShare() {
        assertEquals(
                List.of("bug", "docs"),
                BulkLabels.common(List.of(List.of("bug", "chore", "docs"), List.of("docs", "bug", "java"))));

        BulkLabels labels = BulkLabels.loading(
                        Picking.LABELS, 1, List.of(pull(1, "chore"), item(OTHER, WorkItem.Kind.ISSUE, 9)))
                .withAvailable(List.of("bug", "docs"), Map.of());
        assertEquals(List.of("bug", "docs"), labels.available().orElseThrow(), "chore is unknown to the other");
        assertEquals(List.of("chore", "bug"), labels.toggled().change().applied(Picking.LABELS, pull(1, "chore")));
    }

    // The dashboard

    private static AppModel dashboard(List<WorkItem> mine) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.empty(), false), TestClock.FIXED);
        Effect start = model.start();
        long id = (start instanceof Effect.Batch batch
                        ? batch.effects().stream()
                                .filter(Effect.LoadDashboard.class::isInstance)
                                .map(Effect.LoadDashboard.class::cast)
                                .findFirst()
                                .orElseThrow()
                        : (Effect.LoadDashboard) start)
                .requestId();
        model.onDashboard(id, Dashboard.Group.MINE, new Items.Ready(mine));
        model.onDashboard(id, Dashboard.Group.REVIEW, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of()));
        model.onDashboard(id, Dashboard.Group.REVIEWED, new Items.Ready(List.of()));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        model.update(Command.HOME);
        return model;
    }

    private static void markAll(AppModel model, int count) {
        model.update(Command.HOME);
        for (int index = 0; index < count; index++) {
            model.update(Command.MARK);
            model.update(Command.MOVE_DOWN);
        }
    }

    private static BulkLabels picker(AppModel model) {
        return model.state().bulkLabels().orElseThrow();
    }

    @Test
    void lOnTheDashboardOpensThePickerForTheMarkedItemsAndReadsTheirLabels() {
        AppModel model = dashboard(List.of(pull(42, "bug"), pull(43)));
        markAll(model, 2);

        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));

        assertEquals(GH_LUNA, load.repo());
        assertEquals(
                List.of(42, 43),
                picker(model).items().stream().map(WorkItem::number).toList());
    }

    @Test
    void withNothingMarkedThePickerIsForTheItemUnderTheCursor() {
        AppModel model = dashboard(List.of(pull(42), pull(43)));

        model.update(Command.EDIT_LABELS);

        assertEquals(
                List.of(42),
                picker(model).items().stream().map(WorkItem::number).toList());
    }

    @Test
    void itemsOfSeveralRepositoriesAskForTheLabelsOfEach() {
        AppModel model = dashboard(List.of(pull(42), item(OTHER, WorkItem.Kind.PULL_REQUEST, 9)));
        markAll(model, 2);

        Effect.LoadCommonLabels load =
                assertInstanceOf(Effect.LoadCommonLabels.class, model.update(Command.EDIT_LABELS));

        assertEquals(List.of(GH_LUNA, OTHER), load.repos());
        model.onLabelsFailure(load.requestId(), "octocat/other: not found");
        assertTrue(picker(model).failure().orElseThrow().contains("octocat/other"));
    }

    @Test
    void assigneesOfSeveralRepositoriesAreRefused() {
        AppModel model = dashboard(List.of(pull(42), item(OTHER, WorkItem.Kind.PULL_REQUEST, 9)));
        markAll(model, 2);

        assertEquals(Effect.NONE, model.update(Command.ASSIGNEES));

        assertTrue(model.state().bulkLabels().isEmpty());
        assertTrue(model.state().dashboard().bulk().note().orElseThrow().text().contains("one repository"));
    }

    @Test
    void enterProposesTheTickedLabelsAndASecondEnterRunsThem() {
        AppModel model = dashboard(List.of(pull(42, "bug"), pull(43)));
        markAll(model, 2);
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "ui"), Map.of());

        // bug is on one of the two: ticking it gives it to both
        model.update(Command.MARK);
        model.update(Command.OPEN);

        Dashboard.Bulk.Proposal proposal =
                model.state().dashboard().bulk().proposed().orElseThrow();
        assertEquals(PullOperation.RELABEL, proposal.operation());
        assertEquals(new BulkLabels.Change(List.of("bug"), List.of()), proposal.names());
        assertEquals(
                List.of(43), proposal.items().stream().map(WorkItem::number).toList());
        assertTrue(model.state().bulkLabels().isEmpty());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.RELABEL, run.operation());
        assertEquals(List.of("bug"), run.names().add());
    }

    @Test
    void escOnTheProposalGoesBackToThePicker() {
        AppModel model = dashboard(List.of(pull(42)));
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug"), Map.of());
        model.update(Command.MARK);
        model.update(Command.OPEN);

        model.update(Command.CLOSE_OVERLAY);

        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(Set.of("bug"), picker(model).chosen());

        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().bulkLabels().isEmpty());
    }

    @Test
    void anUnchangedChoiceClosesThePickerWithTheReason() {
        AppModel model = dashboard(List.of(pull(42, "bug")));
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug"), Map.of());

        model.update(Command.OPEN);

        assertTrue(model.state().bulkLabels().isEmpty());
        assertTrue(model.state().dashboard().bulk().proposed().isEmpty());
        assertEquals(
                "The labels are unchanged",
                model.state().dashboard().bulk().note().orElseThrow().text());
    }

    @Test
    void theListsShowTheNewLabelsOnceTheRunSucceeds() {
        AppModel model = dashboard(List.of(pull(42, "bug"), pull(43, "ui")));
        markAll(model, 2);
        Effect.LoadLabels load = (Effect.LoadLabels) model.update(Command.EDIT_LABELS);
        model.onLabels(load.requestId(), List.of("bug", "ui"), Map.of());
        // bug comes off 42, and 42 gets ui
        model.update(Command.MARK);
        model.update(Command.MARK);
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        model.update(Command.OPEN);
        Effect.RunBulk run = (Effect.RunBulk) model.update(Command.OPEN);
        assertEquals(new BulkLabels.Change(List.of("ui"), List.of("bug")), run.names());

        model.onBulkDone(
                new BulkResult(
                        run.requestId(),
                        PullOperation.RELABEL,
                        List.of(
                                new BulkResult.Outcome(GH_LUNA, 42, true, "Changed the labels of #42"),
                                new BulkResult.Outcome(GH_LUNA, 43, true, "Changed the labels of #43"))),
                run.names());

        List<WorkItem> rows = model.state().dashboard().rows(Dashboard.Group.MINE);
        assertTrue(rows.stream().allMatch(row -> row.labels().equals(List.of("ui"))));
        assertTrue(model.state().dashboard().bulk().note().orElseThrow().ok());
    }

    // A repository tab

    @Test
    void lOnTheIssuesTabActsOnTheMarkedIssues() {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(GH_LUNA), false), TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of(issue(7, "bug"), issue(8, "bug"))));
        model.update(Command.TAB_ISSUES);
        markAll(model, 2);

        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        model.onLabels(load.requestId(), List.of("bug", "ui"), Map.of());
        // Unticks bug on both
        model.update(Command.MARK);
        model.update(Command.OPEN);

        Dashboard.Bulk.Proposal proposal =
                model.state().open().work().bulk().proposed().orElseThrow();
        assertEquals(new BulkLabels.Change(List.of(), List.of("bug")), proposal.names());
        assertEquals(
                List.of(7, 8), proposal.items().stream().map(WorkItem::number).toList());
        assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
    }
}
