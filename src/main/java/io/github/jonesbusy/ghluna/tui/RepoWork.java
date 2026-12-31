package io.github.jonesbusy.ghluna.tui;

import java.time.Instant;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The tab on a repository screen and the lists behind the tabs. {@code pull} is the pull request open from the pull
 * requests tab, and {@code issue} the issue open from the issues tab: while one is present, the screen shows it instead
 * of the tabs. At most one is open. {@code files} is the file tree on the overview: the clone's, or for a repository
 * that is not cloned the one {@code remote} read from GitHub.
 *
 * @param pullList the pull requests tab, whose closed ones are the merged ones too
 * @param issueList the issues tab
 * @param popup the branch picker or the file viewer over the overview, the new issue popup, the workflow picker and a
 *     run over the actions tab, or a release over the releases tab
 * @param actions the workflow runs of the actions tab
 * @param releases the releases of the releases tab
 * @param discussion the discussion open over its tab: at most one of it, {@code pull} and {@code issue} is
 * @param discussions the discussions tab, shown only where GitHub says they are enabled
 * @param readme the README the overview shows beside the files: the clone's, or the one GitHub names for the branch
 * @param commits the commits of the last year on the default branch, for the overview
 * @param textLinks the list J opened over a text with links, which holds only in its place, as {@code link} does
 * @param textSearch what {@code /} finds in a text, which holds only in its place too
 * @param conversation the agent's conversation the open item came from, while an item is open
 */
public record RepoWork(
        Section section,
        ItemList pullList,
        ItemList issueList,
        Optional<PullScreen> pull,
        Optional<IssueScreen> issue,
        FileTree files,
        Dashboard.Bulk bulk,
        Optional<RepoPopup> popup,
        ActionsTab actions,
        ReleasesTab releases,
        DiscussionsTab discussions,
        Optional<DiscussionScreen> discussion,
        Optional<AppState.OpenRepo> returnRepo,
        RemoteFiles remote,
        ReadmeTile readme,
        YearCommits commits,
        TopCommitters committers,
        ChosenLink link,
        Optional<TextLinks> textLinks,
        TextSearch textSearch,
        Optional<ConversationBack> conversation) {

    public RepoWork {
        // It goes with the item: once that is left, a later one must not lead back to the conversation
        conversation = pull.isEmpty() && issue.isEmpty() && discussion.isEmpty() ? Optional.empty() : conversation;
    }

    /**
     * The list of a tab.
     *
     * @param closed whether it lists the closed ones too, not only the open ones
     */
    record ItemList(Pane pane, boolean closed) {

        static final ItemList LOADING = new ItemList(Pane.loading(), false);

        ItemList withPane(Pane value) {
            return new ItemList(value, closed);
        }

        ItemList withClosed(boolean value) {
            return new ItemList(pane, value);
        }
    }

    public Pane pulls() {
        return pullList.pane();
    }

    public Pane issues() {
        return issueList.pane();
    }

    /** Whether the pull requests tab lists closed and merged pull requests too, not only open ones. */
    public boolean closedPulls() {
        return pullList.closed();
    }

    /** Whether the issues tab lists closed issues too, not only open ones. */
    public boolean closedIssues() {
        return issueList.closed();
    }

    public static RepoWork initial() {
        return new RepoWork(
                Section.OVERVIEW,
                ItemList.LOADING,
                ItemList.LOADING,
                Optional.empty(),
                Optional.empty(),
                FileTree.EMPTY,
                Dashboard.Bulk.none(),
                Optional.empty(),
                ActionsTab.initial(),
                ReleasesTab.initial(),
                DiscussionsTab.initial(),
                Optional.empty(),
                Optional.empty(),
                RemoteFiles.NONE,
                ReadmeTile.UNREAD,
                YearCommits.UNREAD,
                TopCommitters.UNREAD,
                ChosenLink.NONE,
                Optional.empty(),
                TextSearch.NONE,
                Optional.empty());
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        Section section = RepoWork.this.section;
        ItemList pullList = RepoWork.this.pullList;
        ItemList issueList = RepoWork.this.issueList;
        Optional<PullScreen> pull = RepoWork.this.pull;
        Optional<IssueScreen> issue = RepoWork.this.issue;
        FileTree files = RepoWork.this.files;
        Dashboard.Bulk bulk = RepoWork.this.bulk;
        Optional<RepoPopup> popup = RepoWork.this.popup;
        ActionsTab actions = RepoWork.this.actions;
        ReleasesTab releases = RepoWork.this.releases;
        DiscussionsTab discussions = RepoWork.this.discussions;
        Optional<AppState.OpenRepo> returnRepo = RepoWork.this.returnRepo;
        Optional<DiscussionScreen> discussion = RepoWork.this.discussion;
        RemoteFiles remote = RepoWork.this.remote;
        ReadmeTile readme = RepoWork.this.readme;
        YearCommits commits = RepoWork.this.commits;
        TopCommitters committers = RepoWork.this.committers;
        ChosenLink link = RepoWork.this.link;
        Optional<TextLinks> textLinks = RepoWork.this.textLinks;
        TextSearch textSearch = RepoWork.this.textSearch;
        Optional<ConversationBack> conversation = RepoWork.this.conversation;

        RepoWork made() {
            return new RepoWork(
                    section,
                    pullList,
                    issueList,
                    pull,
                    issue,
                    files,
                    bulk,
                    popup,
                    actions,
                    releases,
                    discussions,
                    discussion,
                    returnRepo,
                    remote,
                    readme,
                    commits,
                    committers,
                    link,
                    textLinks,
                    textSearch,
                    conversation);
        }
    }

    private RepoWork copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    /** The item open came from an agent's conversation, which Esc brings back. */
    RepoWork withConversation(ConversationBack value) {
        return copy(next -> next.conversation = Optional.of(value));
    }

    /** The pull request or the issue on screen, if one is open. */
    public Optional<DetailScreen> detail() {
        return pull.<DetailScreen>map(screen -> screen).or(() -> issue.map(screen -> screen));
    }

    public boolean detailOpen() {
        return pull.isPresent() || issue.isPresent();
    }

    /** Whether the tab on screen is a list of pull requests or issues, with a filter, an order and marks. */
    public boolean onItemList() {
        return section == Section.PULLS || section == Section.ISSUES;
    }

    RepoWork returningTo(AppState.OpenRepo repo) {
        return copy(next -> next.returnRepo = Optional.of(repo));
    }

    public RepoWork withSection(Section value) {
        return copy(next -> {
            next.section = value;
            next.discussion = Optional.empty();
        });
    }

    public RepoWork withPulls(Items items, Instant readAt) {
        return copy(next -> next.pullList = pullList.withPane(pulls().withItems(items, readAt)));
    }

    public RepoWork withIssues(Items items, Instant readAt) {
        return copy(next -> next.issueList = issueList.withPane(issues().withItems(items, readAt)));
    }

    /** Both lists' panes, as they are or changed: what a read of more items replaces. */
    public RepoWork withPanes(Pane pullsValue, Pane issuesValue) {
        return copy(next -> {
            next.pullList = pullList.withPane(pullsValue);
            next.issueList = issueList.withPane(issuesValue);
        });
    }

    /** The filter of the list on the current tab. The overview has none, and {@link AgentState} keeps that of the agents. */
    public RepoWork withFilter(ListFilter value) {
        return switch (section) {
            case OVERVIEW, AGENTS -> this;
            case DISCUSSIONS -> withDiscussions(discussions.withFilter(value));
            case ACTIONS -> withActions(actions.withFilter(value));
            case RELEASES -> withReleases(releases.withFilter(value));
            case PULLS -> copy(next -> next.pullList = pullList.withPane(pulls().withFilter(value)));
            case ISSUES -> copy(next -> next.issueList = issueList.withPane(issues().withFilter(value)));
        };
    }

    public RepoWork withPull(Optional<PullScreen> value) {
        return copy(next -> {
            next.pull = value;
            next.issue = value.isPresent() ? Optional.empty() : issue;
            next.discussion = value.isPresent() ? Optional.empty() : discussion;
        });
    }

    /** Opening an issue closes the pull request, and the other way round. */
    public RepoWork withIssue(Optional<IssueScreen> value) {
        return copy(next -> {
            next.pull = value.isPresent() ? Optional.empty() : pull;
            next.discussion = value.isPresent() ? Optional.empty() : discussion;
            next.issue = value;
        });
    }

    public RepoWork withFiles(FileTree value) {
        return copy(next -> next.files = value);
    }

    public RepoWork withRemote(RemoteFiles value) {
        return copy(next -> next.remote = value);
    }

    public RepoWork withReadme(ReadmeTile value) {
        return copy(next -> next.readme = value);
    }

    public RepoWork withCommits(YearCommits value) {
        return copy(next -> next.commits = value);
    }

    public RepoWork withCommitters(TopCommitters value) {
        return copy(next -> next.committers = value);
    }

    public RepoWork withBulk(Dashboard.Bulk value) {
        return copy(next -> next.bulk = value);
    }

    public RepoWork withClosedPulls(boolean value) {
        return copy(next -> next.pullList = pullList.withClosed(value));
    }

    public RepoWork withClosedIssues(boolean value) {
        return copy(next -> next.issueList = issueList.withClosed(value));
    }

    public RepoWork withPopup(Optional<RepoPopup> value) {
        return copy(next -> next.popup = value);
    }

    public RepoWork withActions(ActionsTab value) {
        return copy(next -> next.actions = value);
    }

    /** The link ] or [ chose in a release's notes, an alert's text, a Markdown file or the README. */
    public RepoWork withLink(ChosenLink value) {
        return copy(next -> next.link = value);
    }

    /** The list J opened over a text of the repository screen, of the issues and pull requests it links to. */
    public RepoWork withTextLinks(Optional<TextLinks> value) {
        return copy(next -> next.textLinks = value);
    }

    /** What {@code /} finds in a conversation, a release's notes, an alert's text or a Markdown file. */
    RepoWork withTextSearch(TextSearch value) {
        return copy(next -> next.textSearch = value);
    }

    public RepoWork withReleases(ReleasesTab value) {
        return copy(next -> next.releases = value);
    }

    public RepoWork withDiscussions(DiscussionsTab value) {
        return copy(next -> next.discussions = value);
    }

    public RepoWork withDiscussion(Optional<DiscussionScreen> value) {
        return copy(next -> next.discussion = value);
    }

    /** The list of pull requests or issues on the current tab, or empty on the other tabs. */
    public Optional<Pane> pane() {
        return switch (section) {
            case OVERVIEW, ACTIONS, RELEASES, AGENTS, DISCUSSIONS -> Optional.empty();
            case PULLS -> Optional.of(pulls());
            case ISSUES -> Optional.of(issues());
        };
    }

    /** The keyword of the list on the current tab, or empty on the overview and the agents tab, whose keyword {@link AgentState} keeps. */
    public Optional<ListFilter> filter() {
        return switch (section) {
            case ACTIONS -> Optional.of(actions.filter());
            case RELEASES -> Optional.of(releases.filter());
            case DISCUSSIONS -> Optional.of(discussions.filter());
            case OVERVIEW, PULLS, ISSUES, AGENTS -> pane().map(Pane::filter);
        };
    }

    public RepoWork moved(int delta) {
        return switch (section) {
            case OVERVIEW, AGENTS -> this;
            case PULLS -> copy(next -> next.pullList = pullList.withPane(pulls().moved(delta)));
            case ISSUES -> copy(next -> next.issueList = issueList.withPane(issues().moved(delta)));
            case ACTIONS -> withActions(actions.moved(delta));
            case RELEASES -> withReleases(releases.moved(delta));
            case DISCUSSIONS -> withDiscussions(discussions.moved(delta));
        };
    }
}
