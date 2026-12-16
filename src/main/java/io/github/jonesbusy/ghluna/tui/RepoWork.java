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
 * @param popup the branch picker or the file viewer over the overview, the new issue popup, or the workflow picker and
 *     a run over the actions tab
 * @param actions the workflow runs of the actions tab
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
        Optional<RepoPopup> popup,
        ActionsTab actions) {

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
                Optional.empty(),
                ActionsTab.initial());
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
        this(section, pulls, issues, pull, issue, files, bulk, closedPulls, popup, ActionsTab.initial());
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
                Optional.empty(),
                ActionsTab.initial());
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
        return new RepoWork(value, pulls, issues, pull, issue, files, bulk, closedPulls, popup, actions);
    }

    public RepoWork withPulls(Items items, Instant readAt) {
        return new RepoWork(
                section, pulls.withItems(items, readAt), issues, pull, issue, files, bulk, closedPulls, popup, actions);
    }

    public RepoWork withIssues(Items items, Instant readAt) {
        return new RepoWork(
                section, pulls, issues.withItems(items, readAt), pull, issue, files, bulk, closedPulls, popup, actions);
    }

    /** The filter of the list on the current tab. The overview has none, so it is left as it is. */
    public RepoWork withFilter(ListFilter value) {
        return switch (section) {
            case OVERVIEW -> this;
            case ACTIONS -> withActions(actions.withFilter(value));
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
                        popup,
                        actions);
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
                        popup,
                        actions);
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
                popup,
                actions);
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
                popup,
                actions);
    }

    public RepoWork withFiles(FileTree value) {
        return new RepoWork(section, pulls, issues, pull, issue, value, bulk, closedPulls, popup, actions);
    }

    public RepoWork withBulk(Dashboard.Bulk value) {
        return new RepoWork(section, pulls, issues, pull, issue, files, value, closedPulls, popup, actions);
    }

    public RepoWork withClosedPulls(boolean value) {
        return new RepoWork(section, pulls, issues, pull, issue, files, bulk, value, popup, actions);
    }

    public RepoWork withPopup(Optional<RepoPopup> value) {
        return new RepoWork(section, pulls, issues, pull, issue, files, bulk, closedPulls, value, actions);
    }

    public RepoWork withActions(ActionsTab value) {
        return new RepoWork(section, pulls, issues, pull, issue, files, bulk, closedPulls, popup, value);
    }

    /** The list of pull requests or issues on the current tab, or empty on the overview and the actions tab. */
    public Optional<Pane> pane() {
        return switch (section) {
            case OVERVIEW, ACTIONS -> Optional.empty();
            case PULLS -> Optional.of(pulls);
            case ISSUES -> Optional.of(issues);
        };
    }

    /** The keyword of the list on the current tab, or empty on the overview. */
    public Optional<ListFilter> filter() {
        return section == Section.ACTIONS ? Optional.of(actions.filter()) : pane().map(Pane::filter);
    }

    public RepoWork moved(int delta) {
        return switch (section) {
            case OVERVIEW -> this;
            case PULLS ->
                new RepoWork(
                        section, pulls.moved(delta), issues, pull, issue, files, bulk, closedPulls, popup, actions);
            case ISSUES ->
                new RepoWork(
                        section, pulls, issues.moved(delta), pull, issue, files, bulk, closedPulls, popup, actions);
            case ACTIONS -> withActions(actions.moved(delta));
        };
    }
}
