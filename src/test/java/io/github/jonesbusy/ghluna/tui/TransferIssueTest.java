package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.IssueClient.TransferTarget;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TransferIssueTest {
    private static final TransferTarget FIRST = new TransferTarget("I7", new RepoRef("octocat", "docs"), "R1");
    private static final TransferTarget SECOND = new TransferTarget("I7", new RepoRef("octocat", "tools"), "R2");

    private static Effect.LoadTransferTargets start(AppModel model) {
        return assertInstanceOf(Effect.LoadTransferTargets.class, model.update(Command.TAGS));
    }

    private static IssueScreen issue(AppModel model) {
        return model.state().open().work().issue().orElseThrow();
    }

    private static AppModel picker() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.onTransferTargets(start(model).requestId(), List.of(FIRST, SECOND), Optional.empty());
        return model;
    }

    @Test
    void onlyAListedDestinationCanBeConfirmed() throws IOException {
        AppModel model = picker();
        ScreensGoldenTest.assertGolden("issue-transfer-80x24.txt", model, 80, 24);
        model.update(Command.MOVE_DOWN);
        assertEquals(Effect.NONE, model.update(Command.OPEN));
        assertEquals(Optional.of(PullOperation.TRANSFER), issue(model).proposed());
        ScreensGoldenTest.assertGolden("issue-transfer-confirm-80x24.txt", model, 80, 24);
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(issue(model).proposed().isEmpty());
        model.update(new Action.Type('z'));
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        model.update(new Action.Type('T'));
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.TRANSFER, run.operation());
        assertEquals(Optional.of(new PullChange.Transfer(SECOND)), run.change());
        assertEquals(7, run.number());
        Effect after = model.onIssueActionDone(
                new PullActionResult(run.requestId(), run.operation(), 7, true, "Transferred to octocat/tools#12"));
        assertInstanceOf(Effect.LoadWork.class, after);
        assertFalse(model.state().issueOpen());
        assertTrue(model.state().open().work().issues().rows().isEmpty());
    }

    @Test
    void cancelledReadCannotPopulateAnotherPickerAndFailureCannotBeConfirmed() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        var old = start(model);
        model.update(Command.CLOSE_OVERLAY);
        var current = start(model);
        model.onTransferTargets(old.requestId(), List.of(FIRST), Optional.empty());
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        model.onTransferTargets(current.requestId(), List.of(), Optional.of("Forbidden"));
        model.update(Command.OPEN);
        assertTrue(issue(model).proposed().isEmpty());
        model.update(Command.CLOSE_OVERLAY);
        assertTrue(issue(model).popup().isEmpty());
    }

    @Test
    void refusedTransferLeavesTheOriginalIssueOpen() {
        AppModel model = picker();
        model.update(Command.OPEN);
        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        model.onIssueActionDone(new PullActionResult(run.requestId(), run.operation(), 7, false, "Forbidden"));
        assertTrue(issue(model).note().isPresent());
        assertTrue(issue(model).running().isEmpty());
        assertEquals(1, model.state().open().work().issues().rows().size());
    }

    @Test
    void closedIssuesCannotBeTransferred() {
        AppModel model = IssueFixtures.opened(
                IssueFixtures.issue(WorkItem.State.CLOSED, "completed", List.of(), List.of(), ""), List.of());
        assertEquals(Effect.NONE, model.update(Command.TAGS));
        assertTrue(issue(model).popup().isEmpty());
        assertTrue(issue(model).proposed().isEmpty());
    }
}
