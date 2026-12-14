package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;

/**
 * The whole screen. {@code home} is the start page Tab switches between and Esc returns to: the dashboard or the
 * repository picker.
 */
public record AppState(
        Screen screen, Screen home, OpenRepo open, PickerState picker, Dashboard dashboard, boolean helpVisible) {

    public enum Screen {
        DASHBOARD,
        PICKER,
        REPOSITORY
    }

    /** @param requestId id of the latest load or operation: results with another id are dropped */
    public record OpenRepo(
            RepoRef repo,
            Optional<Path> path,
            Path root,
            long requestId,
            Optional<RepoInfo> info,
            Optional<GitStatus> git,
            Optional<Note> note,
            Optional<RepoOperation> proposed,
            Optional<RepoOperation> running,
            RepoWork work) {

        public record Note(boolean ok, String text) {}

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
                    Optional.empty(),
                    RepoWork.initial());
        }

        public OpenRepo withRequest(long id) {
            return new OpenRepo(repo, path, root, id, info, git, note, proposed, running, work);
        }

        public OpenRepo withInfo(RepoInfo value) {
            return new OpenRepo(repo, path, root, requestId, Optional.of(value), git, note, proposed, running, work);
        }

        public OpenRepo withGit(Optional<GitStatus> value) {
            return new OpenRepo(repo, path, root, requestId, info, value, note, proposed, running, work);
        }

        public OpenRepo withNote(Optional<Note> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, value, proposed, running, work);
        }

        public OpenRepo withProposed(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, value, running, work);
        }

        public OpenRepo withRunning(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, value, work);
        }

        public OpenRepo withPath(Optional<Path> value) {
            return new OpenRepo(repo, value, root, requestId, info, git, note, proposed, running, work);
        }

        public OpenRepo withWork(RepoWork value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, running, value);
        }
    }
}
