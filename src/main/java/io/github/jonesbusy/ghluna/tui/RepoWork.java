package io.github.jonesbusy.ghluna.tui;

import java.time.Instant;
import java.util.Optional;

/**
 * The tab on a repository screen and the lists behind the tabs. {@code pull} is the pull request open from the pull
 * requests tab, and {@code issue} the issue open from the issues tab: while one is present, the screen shows it instead
 * of the tabs. At most one is open. {@code files} is the clone's file tree on the overview, empty when the repository is
 * not cloned.
 *
 * @param closedPulls whether the pull requests tab lists closed and merged pull requests too, not only open ones
 * @param closedIssues whether the issues tab lists closed issues too, not only open ones
 * @param popup the branch picker or the file viewer over the overview, the new issue popup, the workflow picker and a
 *     run over the actions tab, or a release over the releases tab
 * @param actions the workflow runs of the actions tab
 * @param releases the releases of the releases tab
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
        ReleasesTab releases) {

    public RepoWork(
            Section section, Pane pulls, Pane issues, Optional<PullScreen> pull, FileTree files, Dashboard.Bulk bulk) {
        this(
                section,
                pulls,
                issues,
                pull,
                Optional.empty(),
                files,
                bulk,
                false,
                false,
                Optional.empty(),
                ActionsTab.initial(),
                ReleasesTab.initial());
    }

    public RepoWork(
            Section section,
            Pane pulls,
            Pane issues,
            Optional<PullScreen> pull,
            Optional<IssueScreen> issue,
            FileTree files,
            Dashboard.Bulk bulk,
            boolean closedPulls,
            Optional<RepoPopup> popup) {
        this(
                section,
                pulls,
                issues,
                pull,
                issue,
                files,
                bulk,
                closedPulls,
                false,
                popup,
                ActionsTab.initial(),
                ReleasesTab.initial());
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
                ReleasesTab.initial());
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

    public RepoWork next() {
        return withSection(section.next());
    }

    public RepoWork withSection(Section value) {
        return new RepoWork(
                value, pulls, issues, pull, issue, files, bulk, closedPulls, closedIssues, popup, actions, releases);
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
                releases);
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
                releases);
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
                        releases);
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
                        releases);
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
                releases);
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
                releases);
    }

    public RepoWork withFiles(FileTree value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, value, bulk, closedPulls, closedIssues, popup, actions, releases);
    }

    public RepoWork withBulk(Dashboard.Bulk value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, value, closedPulls, closedIssues, popup, actions, releases);
    }

    public RepoWork withClosedPulls(boolean value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, bulk, value, closedIssues, popup, actions, releases);
    }

    public RepoWork withClosedIssues(boolean value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, bulk, closedPulls, value, popup, actions, releases);
    }

    public RepoWork withPopup(Optional<RepoPopup> value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, bulk, closedPulls, closedIssues, value, actions, releases);
    }

    public RepoWork withActions(ActionsTab value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, bulk, closedPulls, closedIssues, popup, value, releases);
    }

    public RepoWork withReleases(ReleasesTab value) {
        return new RepoWork(
                section, pulls, issues, pull, issue, files, bulk, closedPulls, closedIssues, popup, actions, value);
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
                        releases);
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
                        releases);
            case ACTIONS -> withActions(actions.moved(delta));
            case RELEASES -> withReleases(releases.moved(delta));
        };
    }
}
