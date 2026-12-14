package io.github.jonesbusy.ghluna.tui;

import java.util.Optional;

/** The tab on a repository screen and the two lists behind the tabs. */
public record RepoWork(Section section, Pane pulls, Pane issues) {

    public static RepoWork initial() {
        return new RepoWork(Section.OVERVIEW, Pane.loading(), Pane.loading());
    }

    public RepoWork next() {
        return new RepoWork(section.next(), pulls, issues);
    }

    public RepoWork withSection(Section value) {
        return new RepoWork(value, pulls, issues);
    }

    public RepoWork withPulls(Items items) {
        return new RepoWork(section, pulls.withItems(items), issues);
    }

    public RepoWork withIssues(Items items) {
        return new RepoWork(section, pulls, issues.withItems(items));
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
            case PULLS -> new RepoWork(section, pulls.moved(delta), issues);
            case ISSUES -> new RepoWork(section, pulls, issues.moved(delta));
        };
    }
}
