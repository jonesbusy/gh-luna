package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * c on the pull requests tab lists closed and merged pull requests too, and on the issues tab closed issues too; c again
 * lists open ones only. Each tab keeps its own choice.
 */
class ClosedPullsTest {

    private static AppModel onThePullsTab() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_PULLS);
        return model;
    }

    @Test
    void closedPullRequestsAreHiddenAtFirst() {
        assertFalse(onThePullsTab().state().open().work().closedPulls());
    }

    @Test
    void cListsClosedOnesTooAndReadsTheListAgain() {
        AppModel model = onThePullsTab();
        Effect.LoadWork load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));
        assertTrue(load.closedPulls());
        assertTrue(model.state().open().work().closedPulls());

        load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));
        assertFalse(load.closedPulls());
    }

    @Test
    void aRefreshKeepsTheChoice() {
        AppModel model = onThePullsTab();
        model.update(Command.CHANGE_SCOPE);
        model.onWorkDone(model.state().open().listsId());
        Effect effect = model.update(Command.REFRESH);
        assertTrue(
                effect instanceof Effect.Batch batch
                        && batch.effects().stream()
                                .filter(Effect.LoadWork.class::isInstance)
                                .map(Effect.LoadWork.class::cast)
                                .allMatch(Effect.LoadWork::closedPulls),
                effect.toString());
    }

    @Test
    void withClosedOnesShownAMergedPullRequestStaysInItsPlaceAsMerged() {
        AppModel model = onThePullsTab();
        model.update(Command.CHANGE_SCOPE);
        long lists = model.state().open().listsId();
        model.onPulls(lists, new Items.Ready(List.of(PullFixtures.item(42), PullFixtures.item(43))));
        model.onWorkDone(lists);
        model.update(Command.MARK);
        model.update(Command.MERGE);
        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));

        model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.MERGE,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 42, true, "Merged #42"))));

        List<WorkItem> rows = ((Items.Ready) model.state().open().work().pulls().items()).items();
        assertEquals(List.of(42, 43), rows.stream().map(WorkItem::number).toList());
        assertEquals(WorkItem.State.MERGED, rows.get(0).state());
        assertEquals(WorkItem.State.OPEN, rows.get(1).state());
    }

    @Test
    void cOnTheIssuesTabListsClosedIssuesAndLeavesThePullRequestsAlone() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        Effect.LoadWork load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));
        assertTrue(load.closedIssues());
        assertFalse(load.closedPulls());
        assertTrue(model.state().open().work().closedIssues());
        assertFalse(model.state().open().work().closedPulls());

        load = assertInstanceOf(Effect.LoadWork.class, model.update(Command.CHANGE_SCOPE));
        assertFalse(load.closedIssues());
    }

    @Test
    void theIssuesBarSaysWhatCDoes() {
        List<String> labels = KeyMap.repositoryTabHints(
                        Section.ISSUES, Optional.empty(), false, false, "dashboard", true, false, false, false)
                .stream()
                .map(KeyMap.Hint::label)
                .toList();
        assertTrue(labels.contains("show closed"), labels.toString());
    }

    @Test
    void cOnTheOverviewStillProposesTheCloneAndNotTheToggle() {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.CHANGE_SCOPE);
        assertFalse(model.state().open().work().closedPulls());
    }

    @Test
    void theBarSaysWhatCDoes() {
        List<String> labels = KeyMap.repositoryTabHints(
                        Section.PULLS, Optional.empty(), false, false, "dashboard", true, false, false, true)
                .stream()
                .map(KeyMap.Hint::label)
                .toList();
        assertTrue(labels.contains("open only"), labels.toString());
    }
}
