package io.github.jonesbusy.ghluna.github;

/**
 * One check on a commit: a check run or a commit status, reduced to what the screen shows. The constants are in the
 * order the screen lists them: what needs attention first.
 */
public record Check(String name, Outcome outcome) {

    public enum Outcome {
        FAILING,
        PENDING,
        PASSING,
        NEUTRAL
    }
}
