package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import java.util.Optional;

/**
 * The files of a repository that is not cloned, read from GitHub: the branch they come from, the commit they were read
 * at, and the README. The tree itself goes in {@link RepoWork#files()}, as a clone's does.
 *
 * @param requestId id of the read: an answer with another id is dropped
 * @param branch the branch or tag chosen with b, or empty for the default branch
 * @param commit the sha the tree was read at, empty while it is read
 * @param truncated whether GitHub left files out of the tree
 * @param failure why the tree could not be read
 * @param readme the README, once GitHub sent it
 * @param readmeRead whether GitHub has answered for the README: with it, without one, or with a failure
 * @param readmeFailure why the README could not be read
 */
public record RemoteFiles(
        long requestId,
        Optional<String> branch,
        Optional<String> commit,
        boolean truncated,
        Optional<String> failure,
        Optional<ContentClient.Readme> readme,
        boolean readmeRead,
        Optional<String> readmeFailure) {

    public static final RemoteFiles NONE = reading(0, Optional.empty());

    public static RemoteFiles reading(long requestId, Optional<String> branch) {
        return new RemoteFiles(
                requestId,
                branch,
                Optional.empty(),
                false,
                Optional.empty(),
                Optional.empty(),
                false,
                Optional.empty());
    }

    /** A new read of the same branch keeps what is on screen until the answer comes. */
    RemoteFiles rereading(long id) {
        return new RemoteFiles(id, branch, commit, truncated, failure, readme, readmeRead, readmeFailure);
    }

    RemoteFiles withTree(ContentClient.Tree tree) {
        return new RemoteFiles(
                requestId,
                branch,
                Optional.of(tree.commit()),
                tree.truncated(),
                Optional.empty(),
                readme,
                readmeRead,
                readmeFailure);
    }

    RemoteFiles withFailure(String message) {
        return new RemoteFiles(
                requestId,
                branch,
                Optional.empty(),
                false,
                Optional.of(message),
                Optional.empty(),
                true,
                Optional.empty());
    }

    RemoteFiles withReadme(Optional<ContentClient.Readme> value) {
        return new RemoteFiles(requestId, branch, commit, truncated, failure, value, true, Optional.empty());
    }

    RemoteFiles withReadmeFailure(String message) {
        return new RemoteFiles(
                requestId, branch, commit, truncated, failure, Optional.empty(), true, Optional.of(message));
    }

    /** Whether {@code path} is the README GitHub names: Enter shows it laid out as Markdown. */
    public boolean isReadme(String path) {
        return readme.filter(found -> found.path().equals(path)).isPresent();
    }
}
