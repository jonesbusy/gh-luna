package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.AuthorCount;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The whole screen. {@code home} is the start page Tab switches between and Esc returns to: the dashboard, search, the inbox,
 * the feed or the repository picker.
 */
public record AppState(
        Screen screen,
        Screen home,
        OpenRepo open,
        PickerState picker,
        Dashboard dashboard,
        Inbox inbox,
        Feed feed,
        GlobalSearch search,
        KeyHelp help,
        Optional<Upstream> upstream,
        Optional<Reader> reader,
        Optional<RepoAction> repoAction,
        Optional<SortMenu> sortMenu,
        boolean quitAsked,
        Optional<Doctor> doctor,
        Optional<StackMerge> stackMerge,
        AgentState agents,
        ProfileModel.Page profile,
        String profileBack,
        Optional<CodeJump> jump,
        Optional<AuthorCount> authorCount,
        Caret caret) {

    /**
     * A state with nothing over the screen. {@link AppModel#state()} sets what the model follows across screens: the
     * stack merge and the agents.
     */
    public AppState(
            Screen screen,
            Screen home,
            OpenRepo open,
            PickerState picker,
            Dashboard dashboard,
            Inbox inbox,
            Feed feed,
            GlobalSearch search,
            KeyHelp help) {
        this(
                screen,
                home,
                open,
                picker,
                dashboard,
                inbox,
                feed,
                search,
                help,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                false,
                Optional.empty(),
                Optional.empty(),
                AgentState.NONE,
                null,
                "",
                Optional.empty(),
                Optional.empty(),
                Caret.END);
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
     * @param link the link Tab chose among {@link CommentText#links} of the text, which o and Enter open, or -1
     */
    public record Reader(Comment comment, int scroll, boolean description, int link) {

        public Reader(Comment comment, int scroll, boolean description) {
            this(comment, scroll, description, -1);
        }

        Reader scrolled(int delta, int last) {
            return new Reader(comment, Clamp.to(scroll + delta, last), description, link);
        }

        /** The link {@code index} chosen, scrolled into the {@code visible} rows from its {@code row}. */
        Reader choosing(int index, int row, int visible) {
            int top = row < scroll ? row : row >= scroll + visible ? row - visible + 1 : scroll;
            return new Reader(comment, Math.max(0, top), description, index);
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

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        Screen screen = AppState.this.screen;
        Screen home = AppState.this.home;
        OpenRepo open = AppState.this.open;
        PickerState picker = AppState.this.picker;
        Dashboard dashboard = AppState.this.dashboard;
        Inbox inbox = AppState.this.inbox;
        GlobalSearch search = AppState.this.search;
        Feed feed = AppState.this.feed;
        KeyHelp help = AppState.this.help;
        Optional<Upstream> upstream = AppState.this.upstream;
        Optional<Reader> reader = AppState.this.reader;
        Optional<RepoAction> repoAction = AppState.this.repoAction;
        Optional<SortMenu> sortMenu = AppState.this.sortMenu;
        boolean quitAsked = AppState.this.quitAsked;
        Optional<Doctor> doctor = AppState.this.doctor;
        Optional<StackMerge> stackMerge = AppState.this.stackMerge;
        AgentState agents = AppState.this.agents;
        ProfileModel.Page profile = AppState.this.profile;
        String profileBack = AppState.this.profileBack;
        Optional<CodeJump> jump = AppState.this.jump;
        Optional<AuthorCount> authorCount = AppState.this.authorCount;
        Caret caret = AppState.this.caret;

        AppState made() {
            return new AppState(
                    screen,
                    home,
                    open,
                    picker,
                    dashboard,
                    inbox,
                    feed,
                    search,
                    help,
                    upstream,
                    reader,
                    repoAction,
                    sortMenu,
                    quitAsked,
                    doctor,
                    stackMerge,
                    agents,
                    profile,
                    profileBack,
                    jump,
                    authorCount,
                    caret);
        }
    }

    private AppState copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    AppState withScreen(Screen value, Screen newHome) {
        return copy(next -> {
            next.screen = value;
            next.home = newHome;
        });
    }

    AppState withOpen(OpenRepo value) {
        return copy(next -> next.open = value);
    }

    AppState withPicker(PickerState value) {
        return copy(next -> next.picker = value);
    }

    AppState withDashboard(Dashboard value) {
        return copy(next -> next.dashboard = value);
    }

    AppState withInbox(Inbox value) {
        return copy(next -> next.inbox = value);
    }

    AppState withSearch(GlobalSearch value) {
        return copy(next -> next.search = value);
    }

    AppState withFeed(Feed value) {
        return copy(next -> next.feed = value);
    }

    AppState withHelp(KeyHelp value) {
        return copy(next -> next.help = value);
    }

    AppState withUpstream(Optional<Upstream> value) {
        return copy(next -> next.upstream = value);
    }

    AppState withRepoAction(Optional<RepoAction> value) {
        return copy(next -> next.repoAction = value);
    }

    /** Whether a delete or bulk change popup takes typed text: the name or the phrase that confirms it. */
    public boolean typingRepoName() {
        return repoAction
                .filter(action -> action instanceof RepoAction.Delete delete && delete.typing()
                        || action instanceof RepoAction.Bulk bulk && bulk.typing())
                .isPresent();
    }

    AppState withSortMenu(Optional<SortMenu> value) {
        return copy(next -> next.sortMenu = value);
    }

    AppState withReader(Optional<Reader> value) {
        return copy(next -> next.reader = value);
    }

    /** The confirmation that q opens: Enter or q again quits, Esc stays. */
    AppState withQuitAsked(boolean value) {
        return copy(next -> next.quitAsked = value);
    }

    /** The stack merge running on GitHub, or its result until the next key. */
    AppState withStackMerge(Optional<StackMerge> value) {
        return copy(to -> to.stackMerge = value);
    }

    /** The coding agents asked during the session, and their popup. */
    AppState withAgents(AgentState value) {
        return copy(next -> next.agents = value);
    }

    /** The doctor popup, open over every screen, or closed. */
    AppState withDoctor(Optional<Doctor> value) {
        return copy(next -> next.doctor = value);
    }

    AppState withProfile(ProfileModel.Page page, String back) {
        return page == null && back.isEmpty()
                ? this
                : copy(next -> {
                    next.profile = page;
                    next.profileBack = back;
                    if (page != null) next.screen = Screen.PROFILE;
                });
    }

    /** What the author of the item on screen has open in its repository, once GitHub counted it. */
    AppState withCaret(Caret value) {
        return value.equals(caret) ? this : copy(next -> next.caret = value);
    }

    AppState withAuthorCount(Optional<AuthorCount> value) {
        return value.equals(authorCount) ? this : copy(next -> next.authorCount = value);
    }

    AppState withJump(Optional<CodeJump> value) {
        return copy(next -> next.jump = value);
    }

    /** Whether the search was opened over the open repository: Esc goes back to it then. */
    boolean searchOverRepository() {
        return screen == Screen.SEARCH && home != Screen.SEARCH && open != null;
    }

    /**
     * Whether Esc on the search acts on the marks, the proposal or the note before anything else. A summary with no
     * failure does not hold the way back to a repository.
     */
    boolean searchHoldsEscape() {
        return !search.code().shown()
                && !search.draft().typing()
                && (searchLeaves() ? search.bulk().holdsEscape() : search.bulk().escapable());
    }

    /** Whether Esc on the search leaves for the repository, rather than give up an edit of the query sent. */
    boolean searchLeaves() {
        return searchOverRepository() && (!search.edited() || search.sent().isEmpty());
    }

    public enum Screen {
        PROFILE,
        DASHBOARD,
        INBOX,
        SEARCH,
        FEED,
        PICKER,
        REPOSITORY,
        /** Every coding agent run of the session: opened with {@code ;} from anywhere, or with Tab. */
        AGENTS
    }

    /** The repository whose agents tab is on screen, if one is. */
    Optional<RepoRef> agentsTab() {
        return screen == Screen.REPOSITORY
                        && open != null
                        && open.work().section() == Section.AGENTS
                        && !open.work().detailOpen()
                ? Optional.of(open.repo())
                : Optional.empty();
    }

    /** Whether a list of agents is on screen: the agents screen, or the agents tab of a repository. */
    boolean onAgents() {
        return screen == Screen.AGENTS || agentsTab().isPresent();
    }

    /** The runs of the list on screen: every repository's, but on the agents tab of one. */
    AgentRuns agentRuns() {
        return agents.within(agentsTab());
    }

    /** The popup over the open pull request or issue that the keys go to, if any. */
    public Optional<PullPopup> detailPopup() {
        if (screen != Screen.REPOSITORY || open == null) {
            return Optional.empty();
        }
        return open.work().detail().flatMap(DetailScreen::shownPopup);
    }

    /**
     * The editor on screen that offers mentions and references, while its Markdown text takes the keys: one over the
     * open pull request or issue, else the new issue or pull request form.
     */
    Optional<PullPopup> discussionPopup() {
        return screen == Screen.REPOSITORY && open != null
                ? open.work().discussion().flatMap(DiscussionScreen::popup)
                : Optional.empty();
    }

    public Optional<Completing> completingEditor() {
        Optional<Completing> editor = detailPopup()
                .or(this::discussionPopup)
                .filter(Completing.class::isInstance)
                .map(Completing.class::cast)
                .or(() -> repoPopup().filter(Completing.class::isInstance).map(Completing.class::cast));
        return editor.filter(found -> found.completing().isPresent());
    }

    /**
     * The mentions or references offered in the editor on screen, while one is typed. The participants come from the
     * conversation of the open pull request or issue, and the open items the tabs hold join what GitHub's search found.
     */
    public Optional<Completion.Offer> completionOffer() {
        Optional<Completing> editor = completingEditor();
        if (editor.isEmpty()) {
            return Optional.empty();
        }
        TextEdit edit = editor.get().completing().orElseThrow();
        // The saved replies take the list's place, and its keys, while they are open
        if (Completion.wordAt(edit).isEmpty() || savedReplies().isPresent()) {
            return Optional.empty();
        }
        // A form of the repository writes no reply: no conversation, no item to leave out
        Optional<DetailScreen> detail =
                editor.get() instanceof PullPopup ? open.work().detail() : Optional.empty();
        List<WorkItem> held = heldItems();
        return editor.get()
                .completion()
                .offer(
                        edit,
                        detail.map(screen -> Completion.participants(screen.conversation()))
                                .or(() -> open.work()
                                        .discussion()
                                        .map(screen -> Completion.participants(screen.entries().stream()
                                                .map(DiscussionScreen.Entry::comment)
                                                .toList())))
                                .orElse(List.of()),
                        picker.login(),
                        held,
                        detail.map(DetailScreen::number).orElse(0));
    }

    /** The user's saved replies, while the editor on screen lists them. */
    Optional<SavedReplies> savedReplies() {
        return completingEditor().map(editor -> editor.completion().replies()).filter(SavedReplies::open);
    }

    /** The pull requests and issues the repository's tabs hold, offered after {@code #} beside what GitHub found. */
    public List<WorkItem> heldItems() {
        if (open == null) {
            return List.of();
        }
        List<WorkItem> held = new ArrayList<>(open.work().pulls().allRows());
        held.addAll(open.work().issues().allRows());
        return held;
    }

    /** The bulk label picker over the dashboard, the search or a repository's pull requests or issues tab, while it takes the keys. */
    public Optional<BulkLabels> bulkLabels() {
        return switch (screen) {
            case DASHBOARD -> dashboard.bulk().shownLabels();
            case REPOSITORY ->
                open == null || !open.work().onItemList() || open.work().detailOpen()
                        ? Optional.empty()
                        : open.work().bulk().shownLabels();
            case SEARCH ->
                search.code().shown() ? Optional.empty() : search.bulk().shownLabels();
            case INBOX, FEED, PICKER, PROFILE, AGENTS -> Optional.empty();
        };
    }

    /**
     * The popup over a repository tab that the keys go to, if any: one that only reads (the file viewer, the workflow
     * picker, a run), or the branch picker until a branch is picked and its switch waits for Enter. Over an issue, only
     * the new sub-issue popup, and over a pull request, only its own worktrees.
     */
    public Optional<RepoPopup> repoPopup() {
        if (screen != Screen.REPOSITORY || open == null) {
            return Optional.empty();
        }
        return open.work()
                .popup()
                .filter(this::overWhatIsOpen)
                .filter(popup -> popup.readOnly() || open.proposed().isEmpty());
    }

    /** Whether {@code popup} belongs over the tab, the issue or the pull request on screen. */
    private boolean overWhatIsOpen(RepoPopup popup) {
        if (popup instanceof RepoPopup.Worktrees worktrees) {
            return worktrees
                            .pull()
                            .map(RepoPopup.Worktrees.OfPull::number)
                            .equals(open.work().detail().map(DetailScreen::number))
                    && open.work().issue().isEmpty();
        }
        return !open.work().detailOpen() || popup instanceof RepoPopup.NewIssue issue && issue.sub();
    }

    /** The list state of the stash, remotes or worktrees popup, when {@code popup} is one of them. */
    static Optional<RepoPopup.ListState<?>> listOf(RepoPopup popup) {
        return Optional.ofNullable(
                switch (popup) {
                    case RepoPopup.Stashes stashes -> stashes.list();
                    case RepoPopup.Remotes remotes -> remotes.list();
                    case RepoPopup.Worktrees worktrees -> worktrees.list();
                    case null, default -> null;
                });
    }

    /** The line typed in the stash, remotes or worktrees popup on screen, while the keys are text. */
    static Optional<RepoPopup.LineInput> lineInput(Optional<RepoPopup> popup) {
        return popup.flatMap(AppState::listOf)
                .filter(list -> list.proposed().isEmpty() && list.running().isEmpty())
                .flatMap(RepoPopup.ListState::input);
    }

    /** Whether the branch picker is open: the keys then type its filter. */
    public boolean pickingBranch() {
        return repoPopup().filter(RepoPopup.Branches.class::isInstance).isPresent();
    }

    /** Whether the overview of a repository is what the keys go to. */
    boolean onOverview() {
        return screen() == Screen.REPOSITORY
                && open().work().section() == Section.OVERVIEW
                && !open().work().detailOpen()
                && upstream().isEmpty();
    }

    /** Whether a pull request or an issue is on screen. */
    boolean detailOpen() {
        return screen() == Screen.REPOSITORY && open().work().detailOpen();
    }

    boolean issueOpen() {
        return screen() == Screen.REPOSITORY && open().work().issue().isPresent();
    }

    boolean pullOpen() {
        return screen() == Screen.REPOSITORY && open().work().pull().isPresent();
    }

    /** Whether the help covers the screen. */
    public boolean helpVisible() {
        return help.visible();
    }

    /** Whether the popup that chooses the dashboard's context is open: it takes a login. */
    boolean choosingContext() {
        return screen() == Screen.DASHBOARD && dashboard().context().chooser().isPresent();
    }

    /** Whether the help or a dialog covers the screen. */
    public boolean overlaid() {
        return helpVisible()
                || doctor.isPresent()
                || agents.popup().isPresent()
                || quitAsked()
                || repoAction().isPresent()
                || upstream().isPresent()
                || sortMenu().isPresent()
                || (screen() == Screen.FEED && feed().choosing().isPresent())
                || choosingContext()
                || reader().isPresent()
                || detailPopup().isPresent()
                || discussionPopup().isPresent()
                || repoPopup().isPresent()
                || bulkLabels().isPresent();
    }

    /**
     * Whether the title, the description, the comment or the new issue editor is open: the keys are then text, not
     * commands.
     */
    public boolean editingText() {
        if (discussionPopup().orElse(null) instanceof PullPopup.Title) return true;
        if (discussionPopup().orElse(null) instanceof PullPopup.Body) return true;
        if (discussionPopup().orElse(null) instanceof PullPopup.Compose) return true;
        if (repoPopup().orElse(null) instanceof RepoPopup.NewIssue issue && issue.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.Dispatch dispatch && dispatch.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.Commit commit && commit.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.Settings settings
                && settings.editing().isPresent()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.NewTag tag && tag.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.CommitCompose compose && compose.writing()) {
            return true;
        }
        if (repoPopup().orElse(null) instanceof RepoPopup.NewPull pull && pull.writing()) {
            return true;
        }
        return detailPopup()
                .filter(popup -> popup instanceof PullPopup.Title
                        || popup instanceof PullPopup.Body
                        || popup instanceof PullPopup.Compose
                        || popup instanceof PullPopup.ReviewCompose compose && compose.writing()
                        || popup instanceof PullPopup.Review review && review.writing()
                        || popup instanceof PullPopup.Relations relations && relations.writing()
                        || popup instanceof PullPopup.LinkBranch branch
                                && branch.picking().isEmpty())
                .isPresent();
    }

    /** Whether the branches to pick a base from are on screen: a pull request's, or a new branch's. */
    boolean pickingBase() {
        return detailPopup()
                .filter(popup -> popup instanceof PullPopup.Base
                        || popup instanceof PullPopup.LinkBranch branch
                                && branch.picking().isPresent())
                .isPresent();
    }

    /** Whether the list on screen takes typed text: the keys are then the keyword, not commands. */
    public boolean filtering() {
        if (TextSearch.shown(this).filter(TextSearch::typing).isPresent()
                || pickingBranch()
                || repoPopup()
                        .filter(RepoPopup.GitHubBranches.class::isInstance)
                        .isPresent()
                || repoPopup().orElse(null) instanceof RepoPopup.Tags tags && tags.typing()
                || repoPopup().orElse(null) instanceof RepoPopup.Workflows workflows && workflows.typing()
                || repoPopup().orElse(null) instanceof RepoPopup.Topics topics && topics.typing()
                || repoPopup().orElse(null) instanceof RepoPopup.CommitLog log && log.typing()
                || repoPopup().orElse(null) instanceof RepoPopup.CloneGraph clone
                        && clone.picking().isPresent()
                || repoPopup().orElse(null) instanceof RepoPopup.GitDetails details && details.typing()
                || repoPopup().orElse(null) instanceof RepoPopup.FindFile
                || repoPopup().orElse(null) instanceof RepoPopup.Search
                || lineInput(repoPopup()).isPresent()
                || repoPopup().orElse(null) instanceof SecurityPopup security
                        && (security.typing()
                                || security.dismissal()
                                        .filter(SecurityPopup.Dismissal::typing)
                                        .isPresent())
                || detailPopup().orElse(null) instanceof PullPopup.Labels labels && labels.typing()
                || pickingBase()
                || detailPopup().orElse(null) instanceof PullPopup.Transfer) {
            return true;
        }
        if (onAgents()) {
            return agentRuns().list().typing();
        }
        return switch (screen) {
            case PICKER -> picker.filtering();
            case DASHBOARD -> dashboard.typing();
            case INBOX -> inbox.typing();
            case SEARCH -> search.typed().typing();
            case FEED -> feed.typing();
            case PROFILE, AGENTS -> false;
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

            /** Why something was not done. */
            public static Note refused(String text) {
                return new Note(false, text);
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

        /** Where the short references of a comment, a description or release notes lead: {@code #12} is here. */
        public CommentText.Links textLinks() {
            return CommentText.Links.in(repo.fullName());
        }

        /**
         * Where the relative links of the file at {@code path} lead on GitHub: the commit it was read at, the branch
         * browsed, or {@code HEAD} for a clone, whose branch may not be on GitHub. Its badges say what the README's do.
         */
        public CommentText.Links links(String path, Optional<String> commit) {
            String ref = commit.or(() -> work.remote().branch()).orElse("HEAD");
            return CommentText.Links.of(repo.fullName(), ref, path)
                    .withBadges(work.readme().links().badges());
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
