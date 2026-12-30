package io.github.jonesbusy.ghluna.git;

import io.github.jonesbusy.ghluna.github.FileDiff;
import java.util.List;
import java.util.Optional;

/**
 * What was done in the worktree of a task: its commits and what is not committed yet.
 *
 * @param base the commit the work is on top of; empty when git no longer knows where the task began, and then
 *     {@code files} are only the changes not committed
 * @param head the commit checked out
 * @param commits the newest first, at most {@link GitLog#PAGE}
 * @param files the net change of every commit and of the working tree, untracked files included
 */
public record TaskWork(Optional<String> base, String head, GitLog commits, List<FileDiff> files) {

    public TaskWork {
        files = List.copyOf(files);
    }
}
