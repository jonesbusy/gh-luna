package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;

/**
 * The head branch of a merged pull request, as GitHub has it now: what decides whether it may be deleted. Only a merged
 * pull request reads it; any other is {@link Unknown}.
 */
public sealed interface HeadBranch {

    /** Not read: the pull request is not merged, or GitHub could not say. */
    record Unknown() implements HeadBranch {}

    /** GitHub has no such branch any more: deleted already, by hand or by the repository's own setting. */
    record Gone() implements HeadBranch {}

    /**
     * The branch still on GitHub.
     *
     * @param id the ref's GraphQL id, which {@code deleteRef} takes
     * @param repo the repository the branch is in: a fork for a pull request from one
     * @param sha the commit the branch points at
     * @param deletable GitHub's {@code viewerCanDeleteHeadRef}: the user may push to {@code repo}
     * @param defaultBranch the branch is the default branch of {@code repo}
     * @param protectedBranch branch protection or a ruleset forbids deleting it
     * @param openPulls the open pull requests from or into the branch, which deleting it would close
     */
    record Present(
            String id,
            String name,
            RepoRef repo,
            String sha,
            boolean deletable,
            boolean defaultBranch,
            boolean protectedBranch,
            int openPulls)
            implements HeadBranch {}

    HeadBranch UNKNOWN = new Unknown();

    HeadBranch GONE = new Gone();
}
