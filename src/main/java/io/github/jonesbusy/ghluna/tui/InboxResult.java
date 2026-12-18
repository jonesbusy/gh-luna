package io.github.jonesbusy.ghluna.tui;

import java.util.List;

/**
 * The outcome of a confirmed change on inbox threads: one outcome per thread, in the order they were named.
 * {@code requestId} is the id the run was started with, so a stale result is dropped.
 */
public record InboxResult(long requestId, InboxOperation operation, List<Outcome> outcomes) {

    /** {@code message} is why the change was refused or failed; empty when it was made. */
    public record Outcome(String id, String title, boolean ok, String message) {}

    public InboxResult {
        outcomes = List.copyOf(outcomes);
    }

    public boolean succeeded(String id) {
        return outcomes.stream()
                .anyMatch(outcome -> outcome.ok() && outcome.id().equals(id));
    }

    public boolean anySucceeded() {
        return outcomes.stream().anyMatch(Outcome::ok);
    }

    public boolean allOk() {
        return outcomes.stream().allMatch(Outcome::ok);
    }

    /** One line: how many changed, and the first reasons why the rest did not. */
    public String summary() {
        long done = outcomes.stream().filter(Outcome::ok).count();
        String noun = outcomes.size() == 1 ? "notification" : "notifications";
        String head = done + " of " + outcomes.size() + " " + noun + " " + operation.pastTense() + ".";
        List<String> failed = outcomes.stream()
                .filter(outcome -> !outcome.ok())
                .limit(3)
                .map(outcome -> AppView.fit(outcome.title(), 30).strip() + ": " + outcome.message())
                .toList();
        return failed.isEmpty() ? head : head + " Not done: " + String.join("; ", failed);
    }
}
