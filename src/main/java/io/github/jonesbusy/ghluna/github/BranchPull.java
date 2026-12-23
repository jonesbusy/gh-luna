package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.Objects;

/**
 * The latest pull request GitHub has from a branch of the clone, to tell whether the branch is done with.
 *
 * @param branch the head branch's name
 * @param repo the repository the pull request is in
 * @param number its number
 * @param title its title
 * @param state open, merged or closed without a merge
 * @param base the branch it merges into
 * @param headSha the head commit GitHub last saw: a branch whose tip differs was pushed to or rewritten since
 * @param headOwner the owner of the head branch's repository
 * @param at when it was merged, closed, or opened while it is still open
 */
public record BranchPull(
        String branch,
        RepoRef repo,
        int number,
        String title,
        WorkItem.State state,
        String base,
        String headSha,
        String headOwner,
        Instant at) {

    public BranchPull {
        Objects.requireNonNull(branch);
        Objects.requireNonNull(repo);
        Objects.requireNonNull(state);
        title = title == null ? "" : title;
        base = base == null ? "" : base;
        headSha = headSha == null ? "" : headSha;
        headOwner = headOwner == null ? "" : headOwner;
        at = at == null ? Instant.EPOCH : at;
    }

    /** Whether {@code tip} is the head GitHub merged or closed: no commit came after it. */
    public boolean sameHead(String tip) {
        return !headSha.isEmpty() && headSha.equals(tip);
    }
}
