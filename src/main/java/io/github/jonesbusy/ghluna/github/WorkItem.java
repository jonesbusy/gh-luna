package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** A pull request or an issue, read from GitHub. Only what the lists and their detail line show. */
public record WorkItem(
        Kind kind,
        RepoRef repo,
        int number,
        String title,
        String author,
        State state,
        boolean draft,
        Optional<String> branch,
        List<String> labels,
        Instant updatedAt,
        String url) {

    public enum Kind {
        PULL_REQUEST,
        ISSUE
    }

    public enum State {
        OPEN,
        CLOSED,
        MERGED
    }

    public WorkItem {
        labels = List.copyOf(labels);
    }
}
