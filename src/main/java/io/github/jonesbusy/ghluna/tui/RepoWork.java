package io.github.jonesbusy.ghluna.tui;

import java.util.Optional;

/**
 * The tab on a repository screen and the two lists behind the tabs. {@code pull} is the pull request open from the
 * pull requests tab: while it is present, the screen shows it instead of the tabs.
 */
public record RepoWork(Section section, Pane pulls, Pane issues, Optional<PullScreen> pull) {

    public static RepoWork initial() {
        return new RepoWork(Section.OVERVIEW, Pane.loading(), Pane.loading(), Optional.empty());
    }

    public RepoWork next() {
        return new RepoWork(section.next(), pulls, issues, pull);
    }

    public RepoWork withSection(Section value) {
        return new RepoWork(value, pulls, issues, pull);
    }

    public RepoWork withPulls(Items items) {
        return new RepoWork(section, pulls.withItems(items), issues, pull);
    }

    public RepoWork withIssues(Items items) {
        return new RepoWork(section, pulls, issues.withItems(items), pull);
    }

    public RepoWork withPull(Optional<PullScreen> value) {
        return new RepoWork(section, pulls, issues, value);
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
            case PULLS -> new RepoWork(section, pulls.moved(delta), issues, pull);
            case ISSUES -> new RepoWork(section, pulls, issues.moved(delta), pull);
        };
    }
}
