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
        Optional<Reader> reader,
        Optional<RepoAction> repoAction,
        Optional<SortMenu> sortMenu) {

    public AppState(
            Screen screen,
            Screen home,
            OpenRepo open,
            PickerState picker,
            Dashboard dashboard,
            boolean helpVisible,
            Optional<Upstream> upstream,
            Optional<Reader> reader,
            Optional<RepoAction> repoAction) {
        this(screen, home, open, picker, dashboard, helpVisible, upstream, reader, repoAction, Optional.empty());
    }

    public AppState(
            Screen screen,
            Screen home,
            OpenRepo open,
            PickerState picker,
            Dashboard dashboard,
            boolean helpVisible,
            Optional<Upstream> upstream,
            Optional<Reader> reader) {
        this(screen, home, open, picker, dashboard, helpVisible, upstream, reader, Optional.empty());
    }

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

    /**
     * The popup {@code S} opens over a list: its orders, the default first.
     *
     * @param options how each order is named, in the order they are offered
     * @param current the list's order now
     * @param cursor the order Enter applies
     */
    public record SortMenu(List<String> options, int current, int cursor) {

        public SortMenu {
            options = List.copyOf(options);
        }

        SortMenu moved(int delta) {
            return new SortMenu(options, current, Math.min(Math.max(cursor + delta, 0), options.size() - 1));
        }
    }

    AppState withScreen(Screen value, Screen newHome) {
        return new AppState(
                value, newHome, open, picker, dashboard, helpVisible, upstream, reader, repoAction, sortMenu);
    }

    AppState withOpen(OpenRepo value) {
        return new AppState(
                screen, home, value, picker, dashboard, helpVisible, upstream, reader, repoAction, sortMenu);
    }

    AppState withPicker(PickerState value) {
        return new AppState(screen, home, open, value, dashboard, helpVisible, upstream, reader, repoAction, sortMenu);
    }

    AppState withDashboard(Dashboard value) {
        return new AppState(screen, home, open, picker, value, helpVisible, upstream, reader, repoAction, sortMenu);
    }

    AppState withHelp(boolean value) {
        return new AppState(screen, home, open, picker, dashboard, value, upstream, reader, repoAction, sortMenu);
    }

    AppState withUpstream(Optional<Upstream> value) {
        return new AppState(screen, home, open, picker, dashboard, helpVisible, value, reader, repoAction, sortMenu);
    }

    AppState withRepoAction(Optional<RepoAction> value) {
        return new AppState(screen, home, open, picker, dashboard, helpVisible, upstream, reader, value, sortMenu);
    }

    /** Whether the popup that deletes a fork takes typed text: its name, to confirm. */
    public boolean typingRepoName() {
        return repoAction
                .filter(RepoAction.Delete.class::isInstance)
                .map(RepoAction.Delete.class::cast)
                .filter(RepoAction.Delete::typing)
                .isPresent();
    }

    AppState withSortMenu(Optional<SortMenu> value) {
        return new AppState(screen, home, open, picker, dashboard, helpVisible, upstream, reader, repoAction, value);
    }

    AppState withReader(Optional<Reader> value) {
        return new AppState(screen, home, open, picker, dashboard, helpVisible, upstream, value, repoAction, sortMenu);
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

    /** The bulk label picker over the dashboard or a repository's pull requests or issues tab, while it takes the keys. */
    public Optional<BulkLabels> bulkLabels() {
        return switch (screen) {
            case DASHBOARD -> dashboard.bulk().shownLabels();
            case REPOSITORY ->
                open == null || !open.work().onItemList() || open.work().detailOpen()
                        ? Optional.empty()
                        : open.work().bulk().shownLabels();
            case PICKER -> Optional.empty();
        };
    }

    /**
     * The popup over a repository tab that the keys go to, if any: one that only reads (the file viewer, the workflow
     * picker, a run), or the branch picker until a branch is picked and its switch waits for Enter.
     */
    public Optional<RepoPopup> repoPopup() {
        if (screen != Screen.REPOSITORY || open == null || open.work().detailOpen()) {
            return Optional.empty();
        }
        return open.work()
                .popup()
                .filter(popup -> popup.readOnly() || open.proposed().isEmpty());
    }

    /** Whether the branch picker is open: the keys then type its filter. */
    public boolean pickingBranch() {
        return repoPopup().filter(RepoPopup.Branches.class::isInstance).isPresent();
    }

    /** Whether the help or a dialog covers the screen: a click on what lies under it does nothing. */
    public boolean overlaid() {
        return helpVisible()
                || repoAction().isPresent()
                || upstream().isPresent()
                || sortMenu().isPresent()
                || reader().isPresent()
                || detailPopup().isPresent()
                || repoPopup().isPresent()
                || bulkLabels().isPresent();
    }

    /**
     * Whether the title, the description, the comment or the new issue editor is open: the keys are then text, not
     * commands.
     */
    public boolean editingText() {
        if (repoPopup().orElse(null) instanceof RepoPopup.NewIssue issue && issue.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.Dispatch dispatch && dispatch.writing()) {
            return true;
        }
        return detailPopup()
                .filter(popup -> popup instanceof PullPopup.Title
                        || popup instanceof PullPopup.Body
                        || popup instanceof PullPopup.Compose)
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
                        && open.work().filter().map(ListFilter::typing).orElse(false);
        };
    }

    /**
     * Each kind of answer carries its own id, so a newer request of one kind never drops the answers of another: a
     * change confirmed while the repository loads does not lose the clone's status or the lists.
     *
     * @param requestId id of the latest read of GitHub's facts and the clone: answers with another id are dropped
     * @param listsId id of the latest read of the two lists
     * @param actionId id of the latest change: on the clone, the fork, the pull request or the issue
     * @param progress the parts of the latest load still running, and when the last load finished
     */
    public record OpenRepo(
            RepoRef repo,
            Optional<Path> path,
            Path root,
            long requestId,
            long listsId,
            long actionId,
            Optional<RepoInfo> info,
            Optional<GitStatus> git,
            Optional<Note> note,
            Optional<RepoOperation> proposed,
            Optional<RepoOperation> running,
            RepoWork work,
            Progress<Part> progress) {

        /**
         * A line under the screen's actions: a success, a failure, or with {@code info} a plain fact that needs nothing
         * done, such as a branch already up to date.
         */
        public record Note(boolean ok, String text, boolean info) {

            public Note(boolean ok, String text) {
                this(ok, text, false);
            }

            public static Note info(String text) {
                return new Note(true, text, true);
            }
        }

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
                    0,
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    RepoWork.initial(),
                    Progress.idle());
        }

        /** A new read of everything: answers of every earlier read are dropped, so their parts no longer count. */
        public OpenRepo withRequest(long id) {
            return new OpenRepo(
                    repo,
                    path,
                    root,
                    id,
                    id,
                    actionId,
                    info,
                    git,
                    note,
                    proposed,
                    running,
                    work,
                    progress.started(Set.of()));
        }

        /** A new read of the two lists alone: a read of GitHub's facts and the clone still on its way still counts. */
        public OpenRepo withListsRequest(long id) {
            return new OpenRepo(
                    repo,
                    path,
                    root,
                    requestId,
                    id,
                    actionId,
                    info,
                    git,
                    note,
                    proposed,
                    running,
                    work,
                    progress.adding(Set.of(Part.LISTS)));
        }

        public OpenRepo withAction(long id) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, id, info, git, note, proposed, running, work, progress);
        }

        public OpenRepo withProgress(Progress<Part> value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, git, note, proposed, running, work, value);
        }

        public OpenRepo withInfo(RepoInfo value) {
            return new OpenRepo(
                    repo,
                    path,
                    root,
                    requestId,
                    listsId,
                    actionId,
                    Optional.of(value),
                    git,
                    note,
                    proposed,
                    running,
                    work,
                    progress);
        }

        public OpenRepo withGit(Optional<GitStatus> value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, value, note, proposed, running, work,
                    progress);
        }

        public OpenRepo withNote(Optional<Note> value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, git, value, proposed, running, work,
                    progress);
        }

        public OpenRepo withProposed(Optional<RepoOperation> value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, git, note, value, running, work, progress);
        }

        public OpenRepo withRunning(Optional<RepoOperation> value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, git, note, proposed, value, work, progress);
        }

        public OpenRepo withPath(Optional<Path> value) {
            return new OpenRepo(
                    repo, value, root, requestId, listsId, actionId, info, git, note, proposed, running, work,
                    progress);
        }

        public OpenRepo withWork(RepoWork value) {
            return new OpenRepo(
                    repo, path, root, requestId, listsId, actionId, info, git, note, proposed, running, value,
                    progress);
        }
    }
}
