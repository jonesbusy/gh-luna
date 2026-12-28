package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CloudAssignmentTest {
    private static final CopilotTarget TARGET = new CopilotTarget("main", false, "repo", "issue");

    private static Effect.CheckCopilot check(AppModel model) {
        assertSame(Effect.NONE, model.update(Command.AGENT));
        return assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
    }

    @Test
    void onlyConfirmationWritesEvenWithoutAClone() throws Exception {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        assertSame(Effect.NONE, model.update(Command.AGENT));
        assertGolden("copilot-destination-80x24.txt", model, 80, 24);
        var read = assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotTarget(read.requestId(), TARGET);
        AgentFixtures.type(model, "Add a regression test");
        assertSame(Effect.NONE, model.update(Command.SAVE));
        assertGolden("copilot-assignment-80x24.txt", model, 80, 24);
        assertSame(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        assertTrue(model.state().agents().writing());
        assertSame(Effect.NONE, model.update(Command.SAVE));
        var write = assertInstanceOf(Effect.AssignCopilot.class, model.update(Command.OPEN));
        assertEquals(TARGET, write.target());
        assertEquals(7, write.number());
        assertEquals("Add a regression test", write.instructions());
        assertSame(Effect.NONE, model.update(Command.OPEN));
        var refresh = assertInstanceOf(
                Effect.Batch.class, model.agents().onCopilotAssigned(write.requestId(), Optional.empty()));
        assertTrue(refresh.effects().stream().anyMatch(Effect.CheckAgents.class::isInstance));
        assertTrue(refresh.effects().stream().anyMatch(Effect.LoadIssue.class::isInstance));
        assertTrue(refresh.effects().stream().anyMatch(Effect.LoadWork.class::isInstance));
    }

    @Test
    void cloudInACloneDoesNotStartLocalDiscoveryOrFallBackOnFailure() {
        AppModel model = AgentFixtures.overview();
        model.update(Command.TAB_ISSUES);
        assertSame(Effect.NONE, model.update(Command.AGENT));
        model.update(Command.MOVE_DOWN);
        var lookup = assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotUnavailable(lookup.requestId(), "Access denied");
        assertInstanceOf(
                AgentPopup.Refused.class, model.state().agents().popup().orElseThrow());
        assertSame(Effect.NONE, model.update(Command.OPEN));
    }

    @Test
    void cancelledLookupCannotReplaceAnAlreadyAssignedRow() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.update(Command.CLOSE_OVERLAY);
        var stale = check(model);
        assertSame(Effect.NONE, model.update(Command.CLOSE_OVERLAY));
        var current = check(model);
        model.agents().onCopilotTarget(current.requestId(), new CopilotTarget("main", true, "repo", "issue"));
        model.agents().onCopilotTarget(stale.requestId(), TARGET);
        assertInstanceOf(
                AgentPopup.Assigned.class, model.state().agents().popup().orElseThrow());
        assertSame(Effect.NONE, model.update(Command.SAVE));
        assertSame(Effect.NONE, model.update(Command.OPEN));
    }
}
