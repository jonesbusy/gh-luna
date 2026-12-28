package io.github.jonesbusy.ghluna.github;

import java.util.List;
import java.util.Optional;

/**
 * One read of Copilot's work on GitHub. Its parts fail on their own.
 *
 * @param tasks empty when they could not be read
 * @param reviews those the user asked for, one for each pull request
 * @param reviewsWhole whether every place they are looked for answered
 * @param failures why the missing parts are missing
 */
public record CloudRuns(
        Optional<List<CloudRun>> tasks, List<CloudRun> reviews, boolean reviewsWhole, List<String> failures) {

    public CloudRuns {
        tasks = tasks.map(List::copyOf);
        reviews = List.copyOf(reviews);
        failures = List.copyOf(failures);
    }
}
