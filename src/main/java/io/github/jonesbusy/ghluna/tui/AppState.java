package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;

public record AppState(Screen screen, OpenRepo open, PickerState picker, boolean helpVisible) {

    public enum Screen {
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
            Optional<RepoOperation> running) {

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
