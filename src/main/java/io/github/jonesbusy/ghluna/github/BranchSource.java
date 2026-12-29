package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/**
 * Where a branch for an issue can be created, as GitHub answered before anything is proposed.
 *
 * @param repo the issue's repository
 * @param issueId the issue's node id, which binds the confirmation to it
 * @param defaultBranch the branch a new one starts from unless another is picked
 * @param writable whether the user can push to {@code repo}
 * @param fork the user's fork of {@code repo}, read only when they cannot push to it
 * @param forkable whether {@code repo} can be forked
 * @param login the signed-in user, who a new fork goes to
 */
public record BranchSource(
        RepoRef repo,
        String issueId,
        String defaultBranch,
        boolean writable,
        Optional<RepoRef> fork,
        boolean forkable,
        String login) {

    /** The repository that gets the branch, or empty while the user has none to push to. */
    public Optional<RepoRef> target() {
        return writable ? Optional.of(repo) : fork;
    }

    /** Whether {@link #repo} must be forked first. */
    public boolean needsFork() {
        return target().isEmpty();
    }

    /** Why no branch can be created at all. */
    public Optional<String> refusal() {
        return needsFork() && !forkable
                ? Optional.of("You cannot push to " + repo.fullName() + ", and it cannot be forked")
                : Optional.empty();
    }
}
