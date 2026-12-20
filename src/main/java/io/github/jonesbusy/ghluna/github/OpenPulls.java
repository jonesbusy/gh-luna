package io.github.jonesbusy.ghluna.github;

import java.util.List;

/**
 * The open pull requests that deleting a fork would close.
 *
 * @param names those GitHub listed, as {@code owner/name#number}, each once
 * @param total how many there are: more than {@code names} when GitHub counted more than it listed
 */
public record OpenPulls(List<String> names, int total) {

    public OpenPulls {
        names = List.copyOf(names);
        total = Math.max(total, names.size());
    }

    /** Exactly the pull requests named. */
    public static OpenPulls of(List<String> names) {
        return new OpenPulls(names, names.size());
    }

    public boolean isEmpty() {
        return total == 0;
    }

    /** How many of {@link #total()} are not named. */
    public int unnamed() {
        return total - names.size();
    }
}
