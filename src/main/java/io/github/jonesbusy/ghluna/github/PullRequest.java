package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Optional;

/**
 * One pull request as GitHub reports it. {@code mergeable} is empty while GitHub is still computing it, and {@code
 * mergeState} is GitHub's word for the merge: clean, blocked, behind, dirty, unstable, draft, has_hooks or unknown.
 */
public record PullRequest(
        RepoRef repo,
        int number,
        String title,
        String author,
        WorkItem.State state,
        boolean draft,
        String base,
        String head,
        String headSha,
        Optional<Boolean> mergeable,
        String mergeState,
        boolean adminAccess,
        String url) {}
