package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Locale;

/**
 * Where the checks of one commit stand together, as GitHub's commit lists show them: a mark and how many of them passed.
 * A check passed when it finished without failing: success, and also neutral, skipped or stale, which GitHub counts as
 * no failure ({@link Check.Outcome#passed()}). The commit lists and the commit view count with the same rule.
 *
 * @param state the mark, from GitHub's own rollup in the lists, so a required check not reported yet stays pending
 * @param passed how many checks passed
 * @param total every check run and commit status of the commit; 0 when it has none
 */
public record CheckRollup(State state, int passed, int total) {

    /** A commit with no check: the lists show nothing for it. */
    public static final CheckRollup NONE = new CheckRollup(State.SUCCESS, 0, 0);

    public CheckRollup {
        if (passed < 0 || total < 0 || passed > total) {
            throw new IllegalArgumentException("Cannot pass " + passed + " checks of " + total);
        }
    }

    /** The mark of the checks together. */
    public enum State {
        SUCCESS,
        FAILURE,
        PENDING;

        /**
         * GitHub's {@code StatusState} of a rollup: an error is a failure, and a required check not reported yet
         * ({@code EXPECTED}) is pending, as GitHub shows it.
         */
        public static State of(String word) {
            return switch (word == null ? "" : word.toUpperCase(Locale.ROOT)) {
                case "SUCCESS" -> SUCCESS;
                case "FAILURE", "ERROR" -> FAILURE;
                default -> PENDING;
            };
        }
    }

    /** Whether the commit has any check: one with none shows nothing. */
    public boolean any() {
        return total > 0;
    }

    /** {@code n/m}: how many passed out of all of them. */
    public String count() {
        return passed + "/" + total;
    }

    /**
     * The rollup of checks read one by one, as the commit view reads them: failed when one fails, pending while one
     * runs, passed otherwise.
     */
    public static CheckRollup of(List<Check> checks) {
        int passed =
                (int) checks.stream().filter(check -> check.outcome().passed()).count();
        State state = checks.stream().anyMatch(check -> check.outcome() == Check.Outcome.FAILING)
                ? State.FAILURE
                : checks.stream().anyMatch(check -> check.outcome() == Check.Outcome.PENDING)
                        ? State.PENDING
                        : State.SUCCESS;
        return new CheckRollup(state, passed, checks.size());
    }
}
