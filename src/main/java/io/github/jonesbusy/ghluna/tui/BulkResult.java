package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;

/**
 * The outcome of a bulk change from the dashboard: one outcome per item, in the order the user marked them.
 * {@code requestId} is the id the run was started with, so a stale result is dropped.
 */
public record BulkResult(long requestId, PullOperation operation, List<Outcome> outcomes) {

    /** GitHub's message when the change was made, or the reason it was refused or failed. */
    public record Outcome(RepoRef repo, int number, boolean ok, String message) {

        String reference() {
            return repo.fullName() + " #" + number;
        }
    }

    public BulkResult {
        outcomes = List.copyOf(outcomes);
    }

    public boolean succeeded(RepoRef repo, int number) {
        return outcomes.stream()
                .anyMatch(outcome -> outcome.ok()
                        && outcome.number() == number
                        && outcome.repo().equals(repo));
    }

    /** One line for the dashboard: how many changed, and the first reasons why the rest did not. */
    public String summary() {
        long done = outcomes.stream().filter(Outcome::ok).count();
        boolean assignment = operation == PullOperation.ASSIGN || operation == PullOperation.UNASSIGN;
        String head = done + " of " + outcomes.size() + (assignment ? " items " : " pull requests ")
                + pastTense(operation) + ".";
        List<String> failed = outcomes.stream()
                .filter(outcome -> !outcome.ok())
                .map(outcome -> outcome.reference() + ": " + outcome.message())
                .toList();
        return failed.isEmpty() ? head : head + " Not done: " + String.join("; ", failed);
    }

    private static String pastTense(PullOperation operation) {
        return switch (operation) {
            case APPROVE -> "approved";
            case MERGE, ADMIN_MERGE -> "merged";
            case CLOSE -> "closed";
            case ASSIGN -> "assigned to you";
            case UNASSIGN -> "unassigned from you";
            case RENAME -> "renamed";
            case RELABEL -> "relabelled";
        };
    }
}
