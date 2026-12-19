package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import io.github.jonesbusy.ghluna.tui.AppModel.Effect;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** P pins an issue to its repository, or unpins it: on its screen, and from the issues tab. */
class PinTest {

    private static WorkItem issue(int number, boolean pinned) {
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
                "https://github.com/octocat/gh-luna/issues/" + number,
                Map.of(),
                pinned);
    }

    /** A repository on its issues tab, listing the given issues. */
    private static AppModel issues(WorkItem... items) {
        AppModel model = new AppModel(
                new AppModel.Startup(Path.of("/work"), Optional.empty(), Optional.of(PullFixtures.GH_LUNA), false),
                TestClock.FIXED);
        model.start();
        long id = model.state().open().requestId();
        model.onPulls(id, new Items.Ready(List.of()));
        model.onIssues(id, new Items.Ready(List.of(items)));
        model.update(Command.TAB_ISSUES);
        return model;
    }

    private static Dashboard.Bulk.Proposal proposal(AppModel model) {
        return model.state().open().work().bulk().proposed().orElseThrow();
    }

    @Test
    void pOnAnIssueThatIsNotPinnedProposesPinningItThenEnterRunsIt() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open().withPinned(false), List.of());

        model.update(Command.PUSH);
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(Optional.of(PullOperation.PIN), issue.proposed());
        assertEquals(
                "Pin #7 to the repository? It is listed first.",
                IssuePlan.question(issue.head().orElseThrow(), PullOperation.PIN, Optional.empty()));

        Effect.RunIssue run = assertInstanceOf(Effect.RunIssue.class, model.update(Command.OPEN));
        assertEquals(PullOperation.PIN, run.operation());
        assertEquals(7, run.number());
    }

    @Test
    void pOnAPinnedIssueProposesUnpinningIt() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open().withPinned(true), List.of());

        model.update(Command.PUSH);
        assertEquals(
                Optional.of(PullOperation.UNPIN),
                model.state().open().work().issue().orElseThrow().proposed());
    }

    @Test
    void anIssueGitHubDidNotSayIsPinnedIsNeitherPinnedNorUnpinned() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open(), List.of());

        model.update(Command.PUSH);
        IssueScreen issue = model.state().open().work().issue().orElseThrow();
        assertEquals(Optional.empty(), issue.proposed());
        assertEquals(
                "GitHub did not say whether #7 is pinned: refresh with r",
                issue.note().orElseThrow().text());
    }

    @Test
    void anIssueIsNotPinnedTwice() {
        assertEquals(
                Optional.of("#7 is already pinned"),
                IssuePlan.refusal(
                        Optional.of(IssueFixtures.open().withPinned(true)), PullOperation.PIN, Optional.empty()));
        assertEquals(
                Optional.of("#7 is already unpinned"),
                IssuePlan.refusal(
                        Optional.of(IssueFixtures.open().withPinned(false)), PullOperation.UNPIN, Optional.empty()));
    }

    @Test
    void aPullRequestIsNeverPinned() {
        assertEquals(
                Optional.of("Only an issue can be pinned"),
                PullPlan.refusal(Optional.of(PullFixtures.detail(PullFixtures.clean())), PullOperation.PIN));
    }

    @Test
    void aPinnedIssueReadsItsHeadAndTheListsAgain() {
        AppModel model = IssueFixtures.opened(IssueFixtures.open().withPinned(false), List.of());
        model.update(Command.PUSH);
        Effect.RunIssue run = (Effect.RunIssue) model.update(Command.OPEN);

        Effect after =
                model.onIssueActionDone(new PullActionResult(run.requestId(), PullOperation.PIN, 7, true, "Pinned #7"));

        assertTrue(
                after instanceof Effect.Batch batch
                        && batch.effects().stream().anyMatch(Effect.LoadWork.class::isInstance)
                        && batch.effects().stream().anyMatch(Effect.LoadIssue.class::isInstance),
                after.toString());
    }

    @Test
    void pInTheListProposesPinningTheIssueUnderTheCursor() {
        AppModel model = issues(issue(7, false));

        model.update(Command.PUSH);
        assertEquals(PullOperation.PIN, proposal(model).operation());

        Effect.RunBulk run = assertInstanceOf(Effect.RunBulk.class, model.update(Command.OPEN));
        assertEquals(PullOperation.PIN, run.operation());
    }

    @Test
    void pUnpinsTheMarksOnlyWhenEveryOneIsPinned() {
        AppModel pinned = issues(issue(7, true), issue(8, true));
        pinned.update(Command.MARK);
        pinned.update(Command.MOVE_DOWN);
        pinned.update(Command.MARK);
        pinned.update(Command.PUSH);
        assertEquals(PullOperation.UNPIN, proposal(pinned).operation());
        assertEquals(2, proposal(pinned).items().size());

        AppModel mixed = issues(issue(7, true), issue(8, false));
        mixed.update(Command.MARK);
        mixed.update(Command.MOVE_DOWN);
        mixed.update(Command.MARK);
        mixed.update(Command.PUSH);
        assertEquals(PullOperation.PIN, proposal(mixed).operation());
    }

    @Test
    void aDonePinKeepsTheIssueOnTheListAndReadsItAgain() {
        AppModel model = issues(issue(7, false));
        model.update(Command.PUSH);
        Effect.RunBulk run = (Effect.RunBulk) model.update(Command.OPEN);

        Effect after = model.onBulkDone(new BulkResult(
                run.requestId(),
                PullOperation.PIN,
                List.of(new BulkResult.Outcome(PullFixtures.GH_LUNA, 7, true, "Pinned #7")),
                "issues"));

        assertEquals(1, model.state().open().work().issues().rows().size());
        assertInstanceOf(Effect.LoadWork.class, after);
    }

    @Test
    void theStatusBarOffersPinOrUnpinOnlyWhenGitHubSaidWhichApplies() {
        KeyMap.Offers pin = new KeyMap.Offers(
                false, Optional.empty(), false, false, false, false, false, Optional.of(PullOperation.PIN));
        KeyMap.Offers unpin = new KeyMap.Offers(
                false, Optional.empty(), false, false, false, false, false, Optional.of(PullOperation.UNPIN));
        assertTrue(KeyMap.issueHints(pin, false, false, false).contains(new KeyMap.Hint("P", "pin")));
        assertTrue(KeyMap.issueHints(unpin, false, false, false).contains(new KeyMap.Hint("P", "unpin")));
        assertFalse(KeyMap.issueHints(KeyMap.Offers.NONE, false, false, false).stream()
                .anyMatch(hint -> hint.key().equals("P")));
    }
}
