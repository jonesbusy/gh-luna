package io.github.jonesbusy.ghluna.tui;

import java.time.Instant;
import java.util.Optional;

/**
 * The tab on a repository screen and the two lists behind the tabs. {@code pull} is the pull request open from the
 * pull requests tab, and {@code issue} the issue open from the issues tab: while one is present, the screen shows it
 * instead of the tabs. At most one is open. {@code files} is the clone's file tree on the overview, empty when the
 * repository is not cloned.
 */
public record RepoWork(
        Section section,
        Pane pulls,
        Pane issues,
        Optional<PullScreen> pull,
        Optional<IssueScreen> issue,
        FileTree files,
        Dashboard.Bulk bulk) {

    public RepoWork(
            Section section, Pane pulls, Pane issues, Optional<PullScreen> pull, FileTree files, Dashboard.Bulk bulk) {
        this(section, pulls, issues, pull, Optional.empty(), files, bulk);
    }

    /** The pull request or the issue on screen, if one is open. */
    public Optional<DetailScreen> detail() {
        return pull.<DetailScreen>map(screen -> screen).or(() -> issue.map(screen -> screen));
    }

    public boolean detailOpen() {
        return pull.isPresent() || issue.isPresent();
    }

    /** Opening an issue closes the pull request, and the other way round. */
    public RepoWork withIssue(Optional<IssueScreen> value) {
        return new RepoWork(section, pulls, issues, value.isPresent() ? Optional.empty() : pull, value, files, bulk);
    }

    public static RepoWork initial() {
        return new RepoWork(
                Section.OVERVIEW,
                Pane.loading(),
                Pane.loading(),
                Optional.empty(),
                Optional.empty(),
                FileTree.EMPTY,
                Dashboard.Bulk.none());
    }

    public RepoWork next() {
        return new RepoWork(section.next(), pulls, issues, pull, issue, files, bulk);
    }

    public RepoWork withSection(Section value) {
        return new RepoWork(value, pulls, issues, pull, issue, files, bulk);
    }

    public RepoWork withPulls(Items items, Instant readAt) {
        return new RepoWork(section, pulls.withItems(items, readAt), issues, pull, issue, files, bulk);
    }

    public RepoWork withIssues(Items items, Instant readAt) {
        return new RepoWork(section, pulls, issues.withItems(items, readAt), pull, issue, files, bulk);
    }

    /** The filter of the list on the current tab. The overview has no list, so the filter is left as it is. */
    public RepoWork withFilter(ListFilter value) {
        return switch (section) {
            case OVERVIEW -> this;
            case PULLS -> new RepoWork(section, pulls.withFilter(value), issues, pull, issue, files, bulk);
            case ISSUES -> new RepoWork(section, pulls, issues.withFilter(value), pull, issue, files, bulk);
        };
    }

    public RepoWork withPull(Optional<PullScreen> value) {
        return new RepoWork(section, pulls, issues, value, value.isPresent() ? Optional.empty() : issue, files, bulk);
    }

    public RepoWork withFiles(FileTree value) {
        return new RepoWork(section, pulls, issues, pull, issue, value, bulk);
    }

    public RepoWork withBulk(Dashboard.Bulk value) {
        return new RepoWork(section, pulls, issues, pull, issue, files, value);
    }

    /** The list on the current tab, or empty on the overview. */
    public Optional<Pane> pane() {
        return switch (section) {
            case OVERVIEW -> Optional.empty();
            case PULLS -> Optional.of(pulls);
            case ISSUES -> Optional.of(issues);
        };
    }

    public RepoWork moved(int delta) {
        return switch (section) {
            case OVERVIEW -> this;
            case PULLS -> new RepoWork(section, pulls.moved(delta), issues, pull, issue, files, bulk);
            case ISSUES -> new RepoWork(section, pulls, issues.moved(delta), pull, issue, files, bulk);
        };
    }
}
