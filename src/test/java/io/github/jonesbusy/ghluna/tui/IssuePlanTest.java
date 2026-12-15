package io.github.jonesbusy.ghluna.tui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class IssuePlanTest {

    @Test
    void theStateSaysWhyAnIssueClosed() {
        assertEquals("Open", IssuePlan.status(IssueFixtures.open()).text());
        assertEquals("Closed as completed", status("completed"));
        assertEquals("Closed as not planned", status("not_planned"));
        assertEquals("Closed as a duplicate", status("duplicate"));
        assertEquals("Closed", status(""));
    }

    private static String status(String reason) {
        return IssuePlan.status(IssueFixtures.issue(WorkItem.State.CLOSED, reason, List.of(), List.of(), ""))
                .text();
    }

    @Test
    void assignAndUnassignFollowTheAssignees() {
        var assigned = Optional.of(IssueFixtures.issue(WorkItem.State.OPEN, "", List.of("Me"), List.of(), ""));
        assertEquals(
                Optional.of("You are already assigned to #7"),
                IssuePlan.refusal(assigned, PullOperation.ASSIGN, Optional.of("me")));
        assertTrue(IssuePlan.refusal(assigned, PullOperation.UNASSIGN, Optional.of("me"))
                .isEmpty());
        assertTrue(IssuePlan.refusal(assigned, PullOperation.ASSIGN, Optional.empty())
                .isEmpty());
    }

    @Test
    void pullRequestChangesAreRefused() {
        assertEquals(
                Optional.of("Merge is for pull requests"),
                IssuePlan.refusal(Optional.of(IssueFixtures.open()), PullOperation.MERGE, Optional.empty()));
        assertEquals(
                Optional.of("Still loading the issue"),
                IssuePlan.refusal(Optional.empty(), PullOperation.RENAME, Optional.empty()));
    }

    @Test
    void theQuestionNamesTheChange() {
        assertEquals(
                "Rename #7 to \"Crash at start\"?",
                IssuePlan.question(
                        IssueFixtures.open(),
                        PullOperation.RENAME,
                        Optional.of(new PullChange.Title("Crash at start"))));
        assertEquals(
                "Assign #7 to you?", IssuePlan.question(IssueFixtures.open(), PullOperation.ASSIGN, Optional.empty()));
    }
}
