package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One read of Copilot's work on GitHub. Its parts fail on their own.
 *
 * @param tasks empty when they could not be read
 * @param reviews by repository, without those that could not be read
 * @param failures why the missing parts are missing
 */
public record CloudRuns(Optional<List<CloudRun>> tasks, Map<RepoRef, List<CloudRun>> reviews, List<String> failures) {

    public CloudRuns {
        tasks = tasks.map(List::copyOf);
        reviews = Map.copyOf(reviews);
        failures = List.copyOf(failures);
    }
}
