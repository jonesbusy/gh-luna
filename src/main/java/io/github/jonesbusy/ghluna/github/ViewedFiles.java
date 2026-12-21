package io.github.jonesbusy.ghluna.github;

import java.util.HashMap;
import java.util.Map;

/**
 * Which files of a pull request the signed-in user marked as viewed, as GitHub's files tab ticks them.
 *
 * @param pullId the pull request's node id, which marking a file names
 * @param files each file's state by path; a file GitHub did not list is unviewed
 */
public record ViewedFiles(String pullId, Map<String, State> files) {

    public ViewedFiles {
        files = Map.copyOf(files);
    }

    /** GitHub's {@code FileViewedState}. */
    public enum State {
        UNVIEWED,
        VIEWED,
        /** Marked as viewed, then changed by a later commit: GitHub unticks it. */
        DISMISSED;

        static State of(String value) {
            return switch (value) {
                case "VIEWED" -> VIEWED;
                case "DISMISSED" -> DISMISSED;
                default -> UNVIEWED;
            };
        }
    }

    /** The state of {@code path}: unviewed when GitHub did not list it. */
    public State of(String path) {
        return files.getOrDefault(path, State.UNVIEWED);
    }

    /** The same files with {@code path} marked as viewed, or not. */
    public ViewedFiles with(String path, boolean viewed) {
        HashMap<String, State> changed = new HashMap<>(files);
        changed.put(path, viewed ? State.VIEWED : State.UNVIEWED);
        return new ViewedFiles(pullId, changed);
    }
}
