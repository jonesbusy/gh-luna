package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.LabelClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * In the label picker ({@code l}), {@code /} types a name: it filters the labels, and a name no label has is offered as
 * a new label of the repository. Delete offers to delete the label under the cursor from the repository. Each change
 * waits for Enter in a confirmation.
 */
class RepoLabelTest {

    private static AppModel picker(String... labels) {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        model.onLabels(load.requestId(), List.of(labels));
        return model;
    }

    private static PullPopup.Labels labels(AppModel model) {
        return (PullPopup.Labels) model.state().detailPopup().orElseThrow();
    }

    private static void type(AppModel model, String text) {
        text.codePoints().forEach(codePoint -> model.update(new Action.Type(codePoint)));
    }

    private static List<Effect> flatten(Effect effect) {
        List<Effect> all = new ArrayList<>();
        if (effect instanceof Effect.Batch batch) {
            batch.effects().forEach(inner -> all.addAll(flatten(inner)));
        } else {
            all.add(effect);
        }
        return all;
    }

    @Test
    void slashTypesAFilterThatKeepsTheMatchingLabels() {
        AppModel model = picker("bug", "docs", "good first issue");
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        type(model, "d f");
        assertEquals(List.of("good first issue"), labels(model).shown());
        assertTrue(labels(model).newName().isPresent(), "no label is named \"d f\"");
        model.update(Command.MOVE_UP);
        assertFalse(model.state().filtering(), "a move ends the typing");
        model.update(Command.MARK);
        assertTrue(labels(model).chosen().contains("good first issue"));
    }

    @Test
    void aNameNoLabelHasIsCreatedOnceConfirmedAndTicked() {
        AppModel model = picker("bug", "docs");
        model.update(Command.START_FILTER);
        type(model, "needs triage");
        assertTrue(labels(model).onNew());
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(
                Optional.of(PullPopup.Labels.RepoLabel.creation("needs triage")),
                labels(model).proposed());
        assertEquals(KeyMap.CONFIRM_HINTS, AppView.hintsFor(model.state()));

        Effect.CreateLabel create = assertInstanceOf(Effect.CreateLabel.class, model.update(Command.OPEN));
        assertEquals("needs triage", create.name());
        assertEquals(PullFixtures.GH_LUNA, create.repo());

        model.onLabelCreated(create.requestId(), List.of("needs triage"), Map.of("needs triage", 0xEDEDED));
        PullPopup.Labels after = labels(model);
        assertEquals(List.of("bug", "docs", "needs triage"), after.available().orElseThrow());
        assertTrue(after.chosen().contains("needs triage"), "the new label is ticked for the issue");
        assertEquals(Optional.of("needs triage"), after.selected());
        assertEquals("", after.filter());
        assertTrue(after.note().orElseThrow().ok());

        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(Optional.of(new PullChange.Labels(List.of("needs triage"), List.of())), run.change());
    }

    @Test
    void aNameALabelHasWhateverItsCaseIsNotOffered() {
        AppModel model = picker("Bug");
        model.update(Command.START_FILTER);
        type(model, "bug");
        assertTrue(labels(model).newName().isEmpty());
        model.update(Command.OPEN);
        assertTrue(labels(model).proposed().isEmpty());
        assertFalse(labels(model).typing(), "Enter ends the typing");
    }

    @Test
    void escClearsTheFilterThenClosesThePicker() {
        AppModel model = picker("bug", "docs");
        model.update(Command.START_FILTER);
        type(model, "do");
        model.update(Command.CLOSE_OVERLAY);
        assertEquals("", labels(model).filter());
        assertFalse(labels(model).typing());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(model.state().detailPopup().isEmpty());
    }

    @Test
    void deleteCountsTheItemsThatLoseTheLabelThenDeletesItOnceConfirmed() {
        AppModel model = picker("bug", "crash");
        // The open issue carries bug: the deletion takes it off the issue too
        Effect.CountLabelUses count = assertInstanceOf(Effect.CountLabelUses.class, model.update(Command.DELETE));
        assertEquals("bug", count.name());
        PullPopup.Labels.RepoLabel proposed = labels(model).proposed().orElseThrow();
        assertFalse(proposed.create());
        assertEquals("Counting the issues and pull requests that carry it…", AppView.labelUsesLine(proposed));

        model.onLabelUses(count.requestId(), new LabelClient.LabelUses(3, 9));
        assertEquals(
                "12 issues and pull requests lose it: 3 open, 9 closed.",
                AppView.labelUsesLine(labels(model).proposed().orElseThrow()));

        Effect.DeleteLabel delete = assertInstanceOf(Effect.DeleteLabel.class, model.update(Command.OPEN));
        assertEquals("bug", delete.name());
        List<Effect> after = flatten(model.onLabelDeleted(delete.requestId()));
        assertEquals(List.of("crash"), labels(model).available().orElseThrow());
        assertFalse(labels(model).chosen().contains("bug"));
        assertFalse(labels(model).current().contains("bug"));
        assertTrue(after.stream().anyMatch(Effect.LoadIssue.class::isInstance), "the issue had the label");
        assertTrue(after.stream().anyMatch(Effect.LoadWork.class::isInstance), "the lists show labels too");
    }

    @Test
    void escOnAProposedDeletionGoesBackToThePicker() {
        AppModel model = picker("bug", "crash");
        model.update(Command.MOVE_DOWN);
        model.update(Command.DELETE);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(labels(model).proposed().isEmpty());
        assertEquals(Optional.of("crash"), labels(model).selected());
    }

    @Test
    void aRefusalKeepsTheLabelsWithGitHubsReason() {
        AppModel model = picker("bug");
        model.update(Command.START_FILTER);
        type(model, "wontfix");
        model.update(Command.OPEN);
        Effect.CreateLabel create = assertInstanceOf(Effect.CreateLabel.class, model.update(Command.OPEN));
        model.onLabelRefused(create.requestId(), "needs push access");
        assertEquals(List.of("bug"), labels(model).available().orElseThrow());
        assertEquals(
                new AppState.OpenRepo.Note(false, "Not changed: needs push access"),
                labels(model).note().orElseThrow());
    }

    @Test
    void theAssigneePickerFiltersButDoesNotDelete() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        Effect.LoadAssignees load = assertInstanceOf(Effect.LoadAssignees.class, model.update(Command.ASSIGNEES));
        model.onAssignees(load.requestId(), List.of("alice", "bob"));
        model.update(Command.START_FILTER);
        assertTrue(model.state().filtering());
        Effect.LookupLogin old = (Effect.LookupLogin) model.update(new Action.Type('a'));
        Effect.LookupLogin search = (Effect.LookupLogin) model.update(new Action.Type('l'));
        assertFalse(search.exact());
        assertFalse(model.awaitingLogin(old.requestId()));
        model.onLoginSuggestions(old.requestId(), List.of("albert"));
        model.onLoginSuggestions(search.requestId(), List.of("ALICE", "alex"));
        assertEquals(List.of("alice", "alex"), labels(model).shown());
        model.update(Command.MOVE_DOWN);
        model.update(Command.MARK);
        assertTrue(labels(model).chosen().contains("alex"));
        assertEquals(Effect.NONE, model.update(Command.DELETE));
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(labels(model).chosen().contains("alex"));
    }

    @Test
    void anUnlistedAssigneeNeedsAnExactLookupBeforeItCanBeTicked() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        Effect.LoadAssignees load = (Effect.LoadAssignees) model.update(Command.ASSIGNEES);
        model.onAssignees(load.requestId(), List.of());
        model.update(Command.START_FILTER);
        type(model, "nobody");
        Effect.LookupLogin check = (Effect.LookupLogin) model.update(Command.OPEN);
        assertTrue(check.exact());
        model.onLogin(check.requestId(), Optional.empty());
        assertFalse(labels(model).note().orElseThrow().ok());
        assertTrue(labels(model).change().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        model.update(Command.START_FILTER);
        type(model, "dana");
        check = (Effect.LookupLogin) model.update(Command.OPEN);
        model.onLogin(check.requestId(), Optional.of("Dana"));
        assertTrue(labels(model).chosen().contains("Dana"));
        assertEquals(
                new PullChange.Assignees(List.of("Dana"), List.of()),
                labels(model).change().orElseThrow());
    }

    @Test
    void aDeletedLabelLeavesTheDashboardRowsOfItsRepository() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        WorkItem other = new WorkItem(
                WorkItem.Kind.ISSUE,
                new RepoRef("octocat", "elsewhere"),
                3,
                "Elsewhere",
                "bob",
                WorkItem.State.OPEN,
                false,
                Optional.empty(),
                List.of("bug"),
                Instant.parse("2026-12-01T10:00:00Z"),
                "https://github.com/octocat/elsewhere/issues/3");
        long id = model.state().dashboard().requestId();
        model.onDashboard(id, Dashboard.Group.ASSIGNED, new Items.Ready(List.of(IssueFixtures.item(), other)));
        for (Dashboard.Group group : Dashboard.Group.values()) {
            model.onDashboardDone(id, group);
        }
        Effect.LoadLabels load = assertInstanceOf(Effect.LoadLabels.class, model.update(Command.EDIT_LABELS));
        model.onLabels(load.requestId(), List.of("bug", "crash"));
        model.update(Command.DELETE);
        Effect.DeleteLabel delete = assertInstanceOf(Effect.DeleteLabel.class, model.update(Command.OPEN));

        model.onLabelDeleted(delete.requestId());

        List<WorkItem> rows = model.state().dashboard().allRows(Dashboard.Group.ASSIGNED);
        assertEquals(List.of(), rows.get(0).labels(), "GitHub took it off every item of the repository");
        assertEquals(List.of("bug"), rows.get(1).labels(), "another repository has its own labels");
    }
}
