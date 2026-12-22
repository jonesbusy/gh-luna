package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.github.PullDetail.Checks;
import java.util.List;
import java.util.Optional;

/**
 * The checks of one commit and the pull requests that contain it, as GitHub's commit page shows them.
 *
 * @param pulls the pull requests GitHub associates with the commit, newest first
 * @param pullsFailure why the pull requests could not be read; the checks carry their own failure
 */
public record CommitChecks(Checks checks, List<Pull> pulls, Optional<String> pullsFailure) {

    public CommitChecks {
        pulls = List.copyOf(pulls);
    }

    /** One pull request that contains the commit. */
    public record Pull(int number, String title, WorkItem.State state) {

        public Pull {
            title = title == null ? "" : title;
        }
    }
}
