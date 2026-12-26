package io.github.jonesbusy.ghluna.tui;

import java.time.Instant;
import java.util.Optional;

/**
 * The tab on a repository screen and the lists behind the tabs. {@code pull} is the pull request open from the pull
 * requests tab, and {@code issue} the issue open from the issues tab: while one is present, the screen shows it instead
 * of the tabs. At most one is open. {@code files} is the file tree on the overview: the clone's, or for a repository
 * that is not cloned the one {@code remote} read from GitHub.
 *
 * @param closedPulls whether the pull requests tab lists closed and merged pull requests too, not only open ones
 * @param closedIssues whether the issues tab lists closed issues too, not only open ones
 * @param popup the branch picker or the file viewer over the overview, the new issue popup, the workflow picker and a
 *     run over the actions tab, or a release over the releases tab
 * @param actions the workflow runs of the actions tab
 * @param releases the releases of the releases tab
 * @param readme the README the overview shows beside the files: the clone's, or the one GitHub names for the branch
 * @param commits the commits of the last year on the default branch, for the overview
 * @param textLinks the list J opened over a text with links, which holds only in its place, as {@code link} does
 * @param conversation the agent's conversation the open item came from, while an item is open
 */
public record RepoWork(
        Section section,
        Pane pulls,
        Pane issues,
        Optional<PullScreen> pull,
        Optional<IssueScreen> issue,
        FileTree files,
        Dashboard.Bulk bulk,
        boolean closedPulls,
        boolean closedIssues,
        Optional<RepoPopup> popup,
        ActionsTab actions,
        ReleasesTab releases,
        RemoteFiles remote,
        ReadmeTile readme,
        YearCommits commits,
        ChosenLink link,
        Optional<TextLinks> textLinks,
        Optional<ConversationBack> conversation) {

    public RepoWork {
        // It goes with the item: once that is left, a later one must not lead back to the conversation
        conversation = pull.isEmpty() && issue.isEmpty() ? Optional.empty() : conversation;
    }

    public static RepoWork initial() {
        return new RepoWork(
                Section.OVERVIEW,
                Pane.loading(),
                Pane.loading(),
                Optional.empty(),
                Optional.empty(),
                FileTree.EMPTY,
                Dashboard.Bulk.none(),
                false,
                false,
                Optional.empty(),
                ActionsTab.initial(),
                ReleasesTab.initial(),
                RemoteFiles.NONE,
                ReadmeTile.UNREAD,
                YearCommits.UNREAD,
                ChosenLink.NONE,
                Optional.empty(),
                Optional.empty());
    }

    /** The item open came from an agent's conversation, which Esc brings back. */
    RepoWork withConversation(ConversationBack value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                Optional.of(value));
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

    public RepoWork withSection(Section value) {
        return new RepoWork(
                value,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withPulls(Items items, Instant readAt) {
        return new RepoWork(
                section,
                pulls.withItems(items, readAt),
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withIssues(Items items, Instant readAt) {
        return new RepoWork(
                section,
                pulls,
                issues.withItems(items, readAt),
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    /** Both lists' panes, as they are or changed: what a read of more items replaces. */
    public RepoWork withPanes(Pane pullsValue, Pane issuesValue) {
        return new RepoWork(
                section,
                pullsValue,
                issuesValue,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    /** The filter of the list on the current tab. The overview has none, so it is left as it is. */
    public RepoWork withFilter(ListFilter value) {
        return switch (section) {
            case OVERVIEW -> this;
            case ACTIONS -> withActions(actions.withFilter(value));
            case RELEASES -> withReleases(releases.withFilter(value));
            case PULLS ->
                new RepoWork(
                        section,
                        pulls.withFilter(value),
                        issues,
                        pull,
                        issue,
                        files,
                        bulk,
                        closedPulls,
                        closedIssues,
                        popup,
                        actions,
                        releases,
                        remote,
                        readme,
                        commits,
                        link,
                        textLinks,
                        conversation);
            case ISSUES ->
                new RepoWork(
                        section,
                        pulls,
                        issues.withFilter(value),
                        pull,
                        issue,
                        files,
                        bulk,
                        closedPulls,
                        closedIssues,
                        popup,
                        actions,
                        releases,
                        remote,
                        readme,
                        commits,
                        link,
                        textLinks,
                        conversation);
        };
    }

    public RepoWork withPull(Optional<PullScreen> value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                value,
                value.isPresent() ? Optional.empty() : issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    /** Opening an issue closes the pull request, and the other way round. */
    public RepoWork withIssue(Optional<IssueScreen> value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                value.isPresent() ? Optional.empty() : pull,
                value,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withFiles(FileTree value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                value,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withRemote(RemoteFiles value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                value,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withReadme(ReadmeTile value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                value,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withCommits(YearCommits value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                value,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withBulk(Dashboard.Bulk value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                value,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withClosedPulls(boolean value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                value,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withClosedIssues(boolean value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                value,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withPopup(Optional<RepoPopup> value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                value,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    public RepoWork withActions(ActionsTab value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                value,
                releases,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    /** The link ] or [ chose in a release's notes, an alert's text, a Markdown file or the README. */
    public RepoWork withLink(ChosenLink value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                value,
                textLinks,
                conversation);
    }

    /** The list J opened over a text of the repository screen, of the issues and pull requests it links to. */
    public RepoWork withTextLinks(Optional<TextLinks> value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                releases,
                remote,
                readme,
                commits,
                link,
                value,
                conversation);
    }

    public RepoWork withReleases(ReleasesTab value) {
        return new RepoWork(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                closedIssues,
                popup,
                actions,
                value,
                remote,
                readme,
                commits,
                link,
                textLinks,
                conversation);
    }

    /** The list of pull requests or issues on the current tab, or empty on the other tabs. */
    public Optional<Pane> pane() {
        return switch (section) {
            case OVERVIEW, ACTIONS, RELEASES -> Optional.empty();
            case PULLS -> Optional.of(pulls);
            case ISSUES -> Optional.of(issues);
        };
    }

    /** The keyword of the list on the current tab, or empty on the overview. */
    public Optional<ListFilter> filter() {
        return switch (section) {
            case ACTIONS -> Optional.of(actions.filter());
            case RELEASES -> Optional.of(releases.filter());
            case OVERVIEW, PULLS, ISSUES -> pane().map(Pane::filter);
        };
    }

    public RepoWork moved(int delta) {
        return switch (section) {
            case OVERVIEW -> this;
            case PULLS ->
                new RepoWork(
                        section,
                        pulls.moved(delta),
                        issues,
                        pull,
                        issue,
                        files,
                        bulk,
                        closedPulls,
                        closedIssues,
                        popup,
                        actions,
                        releases,
                        remote,
                        readme,
                        commits,
                        link,
                        textLinks,
                        conversation);
            case ISSUES ->
                new RepoWork(
                        section,
                        pulls,
                        issues.moved(delta),
                        pull,
                        issue,
                        files,
                        bulk,
                        closedPulls,
                        closedIssues,
                        popup,
                        actions,
                        releases,
                        remote,
                        readme,
                        commits,
                        link,
                        textLinks,
                        conversation);
            case ACTIONS -> withActions(actions.moved(delta));
            case RELEASES -> withReleases(releases.moved(delta));
        };
    }
}
