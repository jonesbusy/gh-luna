package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;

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

    /** Whether the list on screen takes typed text: the keys are then the keyword, not commands. */
    public boolean filtering() {
        return switch (screen) {
            case PICKER -> picker.filtering();
            case DASHBOARD -> dashboard.typing();
            case REPOSITORY ->
                open != null
                        && open.work().pull().isEmpty()
                        && open.work()
                                .pane()
                                .map(pane -> pane.filter().typing())
                                .orElse(false);
        };
    }

    /**
     * @param requestId id of the latest load or operation: results with another id are dropped
     * @param progress the parts of the latest load still running, and when the last load finished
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
            Optional<RepoOperation> running,
            RepoWork work,
            Progress<Part> progress) {

        public record Note(boolean ok, String text) {}

        /** What a load of the repository reads: GitHub's facts with the clone, and the two lists. */
        public enum Part {
            DETAILS,
            LISTS
        }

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
                    RepoWork.initial(),
                    Progress.idle());
        }

        /** A new id drops the answers of every earlier request, so their parts no longer count as running. */
        public OpenRepo withRequest(long id) {
            return new OpenRepo(
                    repo, path, root, id, info, git, note, proposed, running, work, progress.started(Set.of()));
        }

        public OpenRepo withProgress(Progress<Part> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, running, work, value);
        }

        public OpenRepo withInfo(RepoInfo value) {
            return new OpenRepo(
                    repo, path, root, requestId, Optional.of(value), git, note, proposed, running, work, progress);
        }

        public OpenRepo withGit(Optional<GitStatus> value) {
            return new OpenRepo(repo, path, root, requestId, info, value, note, proposed, running, work, progress);
        }

        public OpenRepo withNote(Optional<Note> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, value, proposed, running, work, progress);
        }

        public OpenRepo withProposed(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, value, running, work, progress);
        }

        public OpenRepo withRunning(Optional<RepoOperation> value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, value, work, progress);
        }

        public OpenRepo withPath(Optional<Path> value) {
            return new OpenRepo(repo, value, root, requestId, info, git, note, proposed, running, work, progress);
        }

        public OpenRepo withWork(RepoWork value) {
            return new OpenRepo(repo, path, root, requestId, info, git, note, proposed, running, value, progress);
        }
    }
}
