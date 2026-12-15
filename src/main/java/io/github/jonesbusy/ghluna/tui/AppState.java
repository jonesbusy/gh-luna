package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The whole screen. {@code home} is the start page Tab switches between and Esc returns to: the dashboard or the
 * repository picker.
 */
public record AppState(
        Screen screen,
        Screen home,
        OpenRepo open,
        PickerState picker,
        Dashboard dashboard,
        boolean helpVisible,
        Optional<Upstream> upstream,
        Optional<Reader> reader) {

    public AppState(
            Screen screen,
            Screen home,
            OpenRepo open,
            PickerState picker,
            Dashboard dashboard,
            boolean helpVisible,
            Optional<Upstream> upstream) {
        this(screen, home, open, picker, dashboard, helpVisible, upstream, Optional.empty());
    }

    public AppState(
            Screen screen, Screen home, OpenRepo open, PickerState picker, Dashboard dashboard, boolean helpVisible) {
        this(screen, home, open, picker, dashboard, helpVisible, Optional.empty());
    }

    /**
     * The popup that picks a related repository: a fork's upstream (f) when the parent and the source differ, or one of
     * the user's forks (F) when there are several. Shown while GitHub is asked too.
     *
     * @param requestId id of the lookup: an answer with another id is dropped
     * @param fork the repository the lookup starts from
     * @param options the parent then the source, or the forks with the user's own first; empty while loading or when
     *     there is none
     * @param note why there is nothing to choose, empty while loading
     * @param kind whether the options are upstreams or forks
     */
    public record Upstream(
            long requestId, RepoRef fork, List<RepoRef> options, int cursor, Optional<String> note, Kind kind) {

        public enum Kind {
            UPSTREAM,
            FORK
        }

        public Upstream {
            options = List.copyOf(options);
        }

        public Upstream(long requestId, RepoRef fork, List<RepoRef> options, int cursor, Optional<String> note) {
            this(requestId, fork, options, cursor, note, Kind.UPSTREAM);
        }

        static Upstream loading(long requestId, RepoRef fork) {
            return loading(requestId, fork, Kind.UPSTREAM);
        }

        static Upstream loading(long requestId, RepoRef fork, Kind kind) {
            return new Upstream(requestId, fork, List.of(), 0, Optional.empty(), kind);
        }

        public boolean loading() {
            return options.isEmpty() && note.isEmpty();
        }

        Upstream moved(int delta) {
            int last = Math.max(0, options.size() - 1);
            return new Upstream(requestId, fork, options, Math.min(Math.max(cursor + delta, 0), last), note, kind);
        }
    }

    /**
     * The popup that shows one pull request comment, or its description, in full, wrapped to the terminal.
     *
     * @param scroll the first row shown
     * @param description whether the text is the pull request's description rather than a comment
     */
    public record Reader(Comment comment, int scroll, boolean description) {

        public Reader(Comment comment, int scroll) {
            this(comment, scroll, false);
        }

        Reader scrolled(int delta, int last) {
            return new Reader(comment, Math.min(Math.max(scroll + delta, 0), Math.max(0, last)), description);
        }
    }

    public enum Screen {
        DASHBOARD,
        PICKER,
        REPOSITORY
    }

    /** The popup over the open pull request or issue that the keys go to, if any. */
    public Optional<PullPopup> detailPopup() {
        if (screen != Screen.REPOSITORY || open == null) {
            return Optional.empty();
        }
        return open.work().detail().flatMap(DetailScreen::shownPopup);
    }

    /**
     * The popup over the overview that the keys go to, if any: the file viewer, or the branch picker until a branch is
     * picked and its switch waits for Enter.
     */
    public Optional<RepoPopup> repoPopup() {
        if (screen != Screen.REPOSITORY || open == null || open.work().detailOpen()) {
            return Optional.empty();
        }
        return open.work()
                .popup()
                .filter(popup ->
                        popup instanceof RepoPopup.File || open.proposed().isEmpty());
    }

    /** Whether the branch picker is open: the keys then type its filter. */
    public boolean pickingBranch() {
        return repoPopup().filter(RepoPopup.Branches.class::isInstance).isPresent();
    }

    /** Whether the title or the description editor is open: the keys are then text, not commands. */
    public boolean editingText() {
        return detailPopup()
                .filter(popup -> popup instanceof PullPopup.Title || popup instanceof PullPopup.Body)
                .isPresent();
    }

    /** Whether the list on screen takes typed text: the keys are then the keyword, not commands. */
    public boolean filtering() {
        if (pickingBranch()) {
            return true;
        }
        return switch (screen) {
            case PICKER -> picker.filtering();
            case DASHBOARD -> dashboard.typing();
            case REPOSITORY ->
                open != null
                        && !open.work().detailOpen()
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
