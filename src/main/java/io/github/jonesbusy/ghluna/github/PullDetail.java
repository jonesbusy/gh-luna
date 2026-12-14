package io.github.jonesbusy.ghluna.github;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** A pull request with its reviews and comments, read together. */
public record PullDetail(PullRequest pull, List<Review> reviews, List<Comment> comments) {

    /** The review states that change whether a reviewer approves or asks for changes. Comments do not. */
    private static final Set<String> DECISIONS = Set.of("APPROVED", "CHANGES_REQUESTED", "DISMISSED");

    public PullDetail {
        reviews = List.copyOf(reviews);
        comments = List.copyOf(comments);
    }

    /**
     * Who approved and who asked for changes. Each reviewer counts by their latest decision, as GitHub does: a later
     * comment does not undo an approval, and a dismissed review no longer counts.
     */
    public ReviewSummary reviewSummary() {
        Map<String, String> latest = new LinkedHashMap<>();
        for (Review review : reviews) {
            if (DECISIONS.contains(review.state())) {
                latest.put(review.author(), review.state());
            }
        }
        List<String> approved = new ArrayList<>();
        List<String> changes = new ArrayList<>();
        latest.forEach((author, state) -> {
            if ("APPROVED".equals(state)) {
                approved.add(author);
            } else if ("CHANGES_REQUESTED".equals(state)) {
                changes.add(author);
            }
        });
        return new ReviewSummary(approved, changes);
    }

    public record ReviewSummary(List<String> approvedBy, List<String> changesRequestedBy) {}
}
