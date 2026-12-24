package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.AsyncMerge;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Objects;

/**
 * A stacked pull request merged with GitHub's asynchronous merge API: what was asked, and where it stands. It is followed
 * whatever screen is shown, and its result stays on screen until the next key.
 *
 * @param requestId the merge the answers must carry
 * @param number the pull request merged, the top of what the merge takes
 * @param pulls every pull request the merge takes, bottom first, {@code number} last
 * @param base the branch the stack merges into
 * @param message GitHub's words once it answered, empty before
 * @param polls how often GitHub was asked again
 * @param misses how often in a row it could not be asked
 */
public record StackMerge(
        long requestId,
        RepoRef repo,
        int number,
        int stack,
        List<Integer> pulls,
        String base,
        MergeMethod method,
        AsyncMerge.Status status,
        String message,
        int polls,
        int misses) {

    /** How often in a row GitHub may not answer before the merge is no longer followed. */
    private static final int MAX_MISSES = 3;

    public StackMerge {
        Objects.requireNonNull(status, "status");
        pulls = List.copyOf(pulls);
        message = message == null ? "" : message;
    }

    static StackMerge started(
            long requestId, RepoRef repo, int number, int stack, List<Integer> pulls, String base, MergeMethod method) {
        return new StackMerge(requestId, repo, number, stack, pulls, base, method, AsyncMerge.Status.PENDING, "", 0, 0);
    }

    /** Whether GitHub has finished with it: what is shown is its result. */
    public boolean done() {
        return status != AsyncMerge.Status.PENDING;
    }

    StackMerge answered(AsyncMerge answer) {
        return new StackMerge(
                requestId,
                repo,
                number,
                stack,
                pulls,
                base,
                method,
                answer.status(),
                answer.message(),
                answer.done() ? polls : polls + 1,
                0);
    }

    /** GitHub did not say where the merge stands this time: it goes on there all the same. */
    StackMerge missed() {
        return new StackMerge(requestId, repo, number, stack, pulls, base, method, status, message, polls, misses + 1);
    }

    /** Whether GitHub may be asked again after a missed answer. */
    boolean followed() {
        return misses < MAX_MISSES;
    }

    /**
     * GitHub could not be asked: before it accepted the merge, nothing was merged; once it had, where the merge stands
     * is no longer known.
     */
    StackMerge failed(String reason) {
        AsyncMerge.Status lost = polls > 0 ? AsyncMerge.Status.EXPIRED : AsyncMerge.Status.FAILED;
        return new StackMerge(requestId, repo, number, stack, pulls, base, method, lost, reason, polls, misses);
    }

    /** {@code #392, #393 and #394}: the pull requests the merge takes, bottom first. */
    public String named() {
        return named(pulls);
    }

    static String named(List<Integer> numbers) {
        List<String> names = numbers.stream().map(number -> "#" + number).toList();
        if (names.size() <= 1) {
            return String.join("", names);
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }

    /** One line, symbol first so it reads without colour. */
    public String summary() {
        String what = named() + " of stack #" + stack;
        String reason = message.isBlank() ? "" : ": " + message.strip();
        return switch (status) {
            case PENDING -> "⋯ Merging " + what + " into " + base + " by " + method.api() + " on GitHub";
            case MERGED -> "✓ Merged " + what + " into " + base;
            case ENQUEUED -> "✓ " + what + (pulls.size() == 1 ? " is" : " are") + " in the merge queue of " + base;
            case FAILED -> "✗ The merge of " + what + " failed" + reason + ". Nothing was merged";
            case UNAVAILABLE ->
                "✗ " + (message.isBlank() ? "Asynchronous merge is not available" : message.strip())
                        + ": nothing was merged";
            case EXPIRED -> "! Lost track of the merge of " + what + reason + ". Look at the pull requests";
        };
    }
}
