package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What GitHub says of {@code base...head}: the commits the head has that the base does not, and the files they change
 * since the commit both share.
 *
 * @param ahead the commits the head has that the base does not
 * @param behind the commits the base has that the head does not
 * @param total every commit of the comparison, of which {@code commits} holds the newest
 * @param baseSha the commit the base named when GitHub was asked, so older commits are read from the same comparison
 * @param commits the newest commits of the comparison, newest first: at most {@link #COMMIT_LIMIT}
 * @param files the files changed, at most {@link #FILE_LIMIT}
 */
public record Comparison(
        Status status, int ahead, int behind, int total, String baseSha, List<Commit> commits, List<FileDiff> files) {

    /** GitHub lists at most this many commits in a comparison asked without a page. */
    public static final int COMMIT_LIMIT = 250;

    /** GitHub lists at most this many files in a comparison. */
    public static final int FILE_LIMIT = 300;

    public Comparison {
        commits = List.copyOf(commits);
        files = List.copyOf(files);
    }

    /** How the head stands against the base, as GitHub words it. */
    public enum Status {
        AHEAD,
        BEHIND,
        DIVERGED,
        IDENTICAL,
        UNKNOWN;

        static Status of(String value) {
            return switch (value.toLowerCase(Locale.ROOT)) {
                case "ahead" -> AHEAD;
                case "behind" -> BEHIND;
                case "diverged" -> DIVERGED;
                case "identical" -> IDENTICAL;
                default -> UNKNOWN;
            };
        }
    }

    /** The commit the comparison reaches on the head side, empty when the head has no commit the base lacks. */
    public Optional<String> headSha() {
        return commits.isEmpty()
                ? Optional.empty()
                : Optional.of(commits.getFirst().sha());
    }

    /** Whether GitHub may have left files out: it lists no more than {@link #FILE_LIMIT}. */
    public boolean filesCut() {
        return files.size() >= FILE_LIMIT;
    }
}
