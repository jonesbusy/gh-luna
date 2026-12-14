package io.github.jonesbusy.ghluna.github;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** A pull request with its reviews, comments and the checks of its head commit, read together. */
public record PullDetail(PullRequest pull, List<Review> reviews, List<Comment> comments, Checks checks) {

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

    /**
     * The checks of the head commit, in {@link Check.Outcome} order. {@code failure} is set when GitHub could not list
     * them, for example when the token cannot read checks: the rest of the pull request still shows.
     */
    public record Checks(List<Check> items, Optional<String> failure) {

        public Checks {
            items = List.copyOf(items);
        }

        public static Checks none() {
            return new Checks(List.of(), Optional.empty());
        }

        public long count(Check.Outcome outcome) {
            return items.stream().filter(check -> check.outcome() == outcome).count();
        }
    }
}
