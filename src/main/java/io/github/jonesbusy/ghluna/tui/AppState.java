package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Immutable state of the whole screen.
 *
 * @param screen the picker, or the repository screen
 * @param open the repository on the repository screen, null before one is opened
 * @param picker state of the picker, kept while another screen is shown
 * @param helpVisible the help overlay is open
 */
public record AppState(Screen screen, OpenRepo open, PickerState picker, boolean helpVisible) {

    public enum Screen {
        PICKER,
        REPOSITORY
    }

    /**
     * A repository on the repository screen.
     *
     * @param repo the repository
     * @param path its local clone, when there is one
     * @param root the folder clones are kept in, where a clone goes
     * @param requestId id of the latest load or operation; older results are dropped
     * @param info what GitHub says, empty while it is asked
     * @param git the clone's state, empty when there is no clone or it is not read yet
     * @param note the outcome of the last operation or read
     * @param proposed the operation waiting for Enter to confirm
     * @param running the operation in progress
     */
    public record OpenRepo(
            RepoRef repo,
            Optional<Path> path,
            Path root,
            long requestId,
            Optional<RepoInfo> info,
            Optional<GitStatus> git,
            Optional<Note> note,
            Optional<RepoOperation> proposed,
            Optional<RepoOperation> running) {

        /** A line of feedback: what happened, and whether it went well. */
        public record Note(boolean ok, String text) {}

        /** The repository, with nothing loaded yet. */
        public static OpenRepo of(RepoRef repo, Optional<Path> path, Path root) {
            return new OpenRepo(
                    repo,
                    path,
                    root,
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        public OpenRepo withRequest(long id) {
            return new OpenRepo(repo, path, root, id, info, git, note, proposed, running);
        }

        public OpenRepo withInfo(RepoInfo value) {
            return new OpenRepo(repo, path, root, requestId, Optional.of(value), git, note, proposed, running);
        }

        public OpenRepo withGit(Optional<GitStatus> value) {
            return new OpenRepo(repo, path, root, requestId, info, value, note, proposed, running);
        }

        public OpenRepo withNote(Optional<Note> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, value, proposed, running);
        }

        public OpenRepo withProposed(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, value, running);
        }

        public OpenRepo withRunning(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, value);
        }

        public OpenRepo withPath(Optional<Path> value) {
            return new OpenRepo(repo, value, root, requestId, info, git, note, proposed, running);
        }
    }
}
