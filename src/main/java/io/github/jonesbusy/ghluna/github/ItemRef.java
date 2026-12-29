package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Objects;

/** A pull request or an issue named by its repository and number only, as a short reference names it. */
public record ItemRef(RepoRef repo, int number) {

    public static ItemRef of(WorkItem item) {
        return new ItemRef(item.repo(), item.number());
    }

    public ItemRef {
        Objects.requireNonNull(repo, "repo");
    }
}
