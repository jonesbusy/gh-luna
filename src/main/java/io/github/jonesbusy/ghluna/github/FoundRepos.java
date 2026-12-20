package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoFlags;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * What GitHub's repository search found, in its order (the best match first).
 *
 * @param repos the repositories of the first page of the answer
 * @param flags fork, archived and private flags by repository; a repository missing from the map has none
 * @param pushed when each repository was last pushed to; a repository missing from the map was never pushed
 * @param stars the stars of each repository
 * @param total how many repositories GitHub found in all, more than {@code repos} holds when it found many
 */
public record FoundRepos(
        List<RepoRef> repos,
        Map<RepoRef, RepoFlags> flags,
        Map<RepoRef, Instant> pushed,
        Map<RepoRef, Integer> stars,
        int total) {

    public FoundRepos {
        repos = List.copyOf(repos);
        flags = Map.copyOf(flags);
        pushed = Map.copyOf(pushed);
        stars = Map.copyOf(stars);
    }
}
