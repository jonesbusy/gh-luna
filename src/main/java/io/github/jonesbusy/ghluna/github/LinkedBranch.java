package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Collectors;

/** A branch GitHub lists in an issue's <em>Development</em> section. It may live in a fork. */
public record LinkedBranch(RepoRef repo, String name) {

    public LinkedBranch {
        Objects.requireNonNull(repo, "repo");
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A linked branch needs a name");
        }
    }

    /** {@code name} in its own repository, {@code owner:name} in another one, as GitHub writes a fork's branch. */
    public String reference(RepoRef from) {
        return (repo.equals(from) ? "" : repo.owner() + ":") + name;
    }

    public String url() {
        return "https://github.com/" + repo.fullName() + "/tree/"
                + Arrays.stream(name.split("/", -1)).map(GitHubHttp::segment).collect(Collectors.joining("/"));
    }
}
