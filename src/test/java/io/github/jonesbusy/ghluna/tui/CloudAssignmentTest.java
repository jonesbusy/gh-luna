package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.ScreensGoldenTest.assertGolden;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.CloudRuns;
import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CloudAssignmentTest {
    private static final CopilotTarget TARGET = new CopilotTarget("main", false, "repo", "issue");

    private static Effect.CheckCopilot check(AppModel model) {
        assertInstanceOf(Effect.FindOwnForks.class, model.update(Command.AGENT));
        return assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
    }

    @Test
    void onlyConfirmationWritesEvenWithoutAClone() throws Exception {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        assertInstanceOf(Effect.FindOwnForks.class, model.update(Command.AGENT));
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
    void theLocalAndCloudChoicesLineUp() throws Exception {
        AppModel model = CloneFixtures.insideAClone(CloneFixtures.clean());
        model.update(Command.TAB_ISSUES);
        assertSame(Effect.NONE, model.update(Command.AGENT));
        assertGolden("copilot-destination-local-80x24.txt", model, 80, 24);
        model.update(Command.MOVE_DOWN);
        assertGolden("copilot-destination-cloud-80x24.txt", model, 80, 24);
    }

    @Test
    void aFailedAssignmentKeepsTheInstructionsAndChecksTheIssueAgain() throws Exception {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.agents().onCopilotTarget(check(model).requestId(), TARGET);
        AgentFixtures.type(model, "Add a regression test");
        model.update(Command.SAVE);
        var write = assertInstanceOf(Effect.AssignCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotAssigned(write.requestId(), Optional.of("Default branch changed to next"));
        assertGolden("copilot-unassigned-80x24.txt", model, 80, 24);

        var again = assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotUnavailable(again.requestId(), "Offline");
        again = assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
        var next = new CopilotTarget("next", false, "repo", "issue");
        model.agents().onCopilotTarget(again.requestId(), next);
        model.update(Command.SAVE);
        write = assertInstanceOf(Effect.AssignCopilot.class, model.update(Command.OPEN));
        assertEquals(next, write.target());
        assertEquals("Add a regression test", write.instructions());

        // The reply was lost, but the assignment went through
        model.agents().onCopilotAssigned(write.requestId(), Optional.of("Timed out"));
        again = assertInstanceOf(Effect.CheckCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotTarget(again.requestId(), new CopilotTarget("next", true, "repo", "issue"));
        assertInstanceOf(
                AgentPopup.Assigned.class, model.state().agents().popup().orElseThrow());
    }

    @Test
    void agentsLooksForTheTaskOfANewAssignmentUntilItShows() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.agents().onCopilotTarget(check(model).requestId(), TARGET);
        model.update(Command.SAVE);
        var write = assertInstanceOf(Effect.AssignCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotAssigned(write.requestId(), Optional.empty());
        var look = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS));
        var none = new CloudRuns(Optional.of(List.of()), List.of(), true, List.of());
        var soon = assertInstanceOf(Effect.WaitCloud.class, model.agents().onCloudRuns(look.requestId(), none));
        assertTrue(soon.delay().compareTo(Duration.ofMinutes(1)) < 0);
        var read = assertInstanceOf(Effect.ReadCloud.class, model.agents().onCloudPoll(soon.requestId()));
        var task = new CloudRun(
                CloudRun.Kind.TASK,
                "task",
                Optional.of(write.repo()),
                "Fix",
                CloudRun.State.QUEUED,
                TestClock.NOW,
                TestClock.NOW,
                Optional.empty(),
                Optional.empty(),
                "https://github.com/task");
        var later = assertInstanceOf(
                Effect.WaitCloud.class,
                model.agents()
                        .onCloudRuns(
                                read.requestId(),
                                new CloudRuns(Optional.of(List.of(task)), List.of(), true, List.of())));
        assertEquals(Duration.ofMinutes(1), later.delay());
    }

    @Test
    void aTaskThatNeverShowsIsLookedForThreeTimesOnly() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());
        model.agents().onCopilotTarget(check(model).requestId(), TARGET);
        model.update(Command.SAVE);
        var write = assertInstanceOf(Effect.AssignCopilot.class, model.update(Command.OPEN));
        model.agents().onCopilotAssigned(write.requestId(), Optional.empty());
        var none = new CloudRuns(Optional.of(List.of()), List.of(), true, List.of());
        long id = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.SHOW_AGENTS))
                .requestId();
        for (int read = 0; read < 3; read++) {
            assertInstanceOf(Effect.WaitCloud.class, model.agents().onCloudRuns(id, none));
            id = assertInstanceOf(Effect.ReadCloud.class, model.agents().onCloudPoll(id))
                    .requestId();
        }
        assertSame(Effect.NONE, model.agents().onCloudRuns(id, none));
        long again = assertInstanceOf(Effect.CheckAgents.class, model.update(Command.REFRESH))
                .requestId();
        assertSame(Effect.NONE, model.agents().onCloudRuns(again, none));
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
