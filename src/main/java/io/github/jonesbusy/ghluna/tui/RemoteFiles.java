package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.ContentClient;
import io.github.jonesbusy.ghluna.github.ContentClient.Extent;
import java.util.Optional;

/**
 * The files of a repository that is not cloned, read from GitHub: the branch they come from and the commit they were
 * read at. The tree itself goes in {@link RepoWork#files()}, as a clone's does, and the README in {@link
 * RepoWork#readme()}.
 *
 * @param requestId id of the read: an answer with another id is dropped
 * @param branch the branch or tag chosen with b, or empty for the default branch
 * @param commit the sha the tree was read at, empty while it is read
 * @param extent how much of the branch the tree holds
 * @param failure why the tree could not be read
 */
public record RemoteFiles(
        long requestId, Optional<String> branch, Optional<String> commit, Extent extent, Optional<String> failure) {

    public static final RemoteFiles NONE = reading(0, Optional.empty());

    public static RemoteFiles reading(long requestId, Optional<String> branch) {
        return new RemoteFiles(requestId, branch, Optional.empty(), Extent.READING, Optional.empty());
    }

    /** A new read of the same branch keeps what is on screen until the answer comes. */
    RemoteFiles rereading(long id) {
        return new RemoteFiles(id, branch, commit, extent, failure);
    }

    /** The commit whose tree is on screen, when reading it again would give nothing more. */
    Optional<String> known() {
        return extent.settled() ? commit : Optional.empty();
    }

    /** The files on screen are no longer this read's, as after a clone: the next read must give them again. */
    RemoteFiles replaced() {
        return new RemoteFiles(requestId, branch, commit, Extent.UNFINISHED, failure);
    }

    RemoteFiles withTree(ContentClient.Tree tree) {
        return new RemoteFiles(requestId, branch, Optional.of(tree.commit()), tree.extent(), Optional.empty());
    }

    RemoteFiles withFailure(String message) {
        return new RemoteFiles(requestId, branch, Optional.empty(), Extent.UNFINISHED, Optional.of(message));
    }
}
