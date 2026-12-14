package io.github.jonesbusy.ghluna.github;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class PullDetailTest {

    private static final Instant WHEN = Instant.parse("2026-12-01T10:00:00Z");

    private static PullDetail with(List<Review> reviews) {
        PullRequest pull = new PullRequest(
                new RepoRef("octocat", "gh-luna"),
                42,
                "t",
                "alice",
                WorkItem.State.OPEN,
                false,
                "main",
                "feature",
                "abc",
                Optional.of(true),
                "clean",
                false,
                "u");
        return new PullDetail(pull, reviews, List.of(), PullDetail.Checks.none());
    }

    private static Review review(String author, String state) {
        return new Review(author, state, WHEN);
    }

    @Test
    void eachReviewerCountsByTheirLatestDecision() {
        PullDetail.ReviewSummary summary = with(List.of(
                        review("bob", "APPROVED"), review("bob", "CHANGES_REQUESTED"), review("carol", "APPROVED")))
                .reviewSummary();
        assertEquals(List.of("carol"), summary.approvedBy());
        assertEquals(List.of("bob"), summary.changesRequestedBy());
    }

    @Test
    void aLaterCommentDoesNotUndoAnApproval() {
        PullDetail.ReviewSummary summary = with(List.of(review("bob", "APPROVED"), review("bob", "COMMENTED")))
                .reviewSummary();
        assertEquals(List.of("bob"), summary.approvedBy());
    }

    @Test
    void aDismissedApprovalNoLongerCounts() {
        PullDetail.ReviewSummary summary = with(List.of(review("bob", "APPROVED"), review("bob", "DISMISSED")))
                .reviewSummary();
        assertEquals(List.of(), summary.approvedBy());
    }

    @Test
    void noReviewsMeansNobodyHasDecided() {
        PullDetail.ReviewSummary summary = with(List.of()).reviewSummary();
        assertEquals(List.of(), summary.approvedBy());
        assertEquals(List.of(), summary.changesRequestedBy());
    }
}
