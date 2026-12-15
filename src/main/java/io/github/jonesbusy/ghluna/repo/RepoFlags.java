package io.github.jonesbusy.ghluna.repo;

/** What GitHub says about a repository in a list: whether it is a fork, and whether it is archived. */
public record RepoFlags(boolean fork, boolean archived) {

    public static final RepoFlags NONE = new RepoFlags(false, false);
}
