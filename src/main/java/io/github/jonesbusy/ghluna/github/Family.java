package io.github.jonesbusy.ghluna.github;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.Objects;
import java.util.Optional;

/**
 * Where an issue sits among GitHub's sub-issues and dependencies: the parent it belongs to, how many sub-issues it has
 * and how many of those are closed, how many open issues block it and how many issues it blocks. A pull request has
 * none.
 */
public record Family(Optional<Parent> parent, int subIssues, int subIssuesDone, int blockedBy, int blocking) {

    public static final Family NONE = new Family(Optional.empty(), 0, 0);

    /** Without dependencies. */
    public Family(Optional<Parent> parent, int subIssues, int subIssuesDone) {
        this(parent, subIssues, subIssuesDone, 0, 0);
    }

    /** The parent issue, which may live in another repository. */
    public record Parent(RepoRef repo, int number) {

        public Parent {
            Objects.requireNonNull(repo, "repo");
        }

        /** {@code #12} in its own repository, {@code owner/name#12} in another one. */
        public String reference(RepoRef from) {
            return (repo.equals(from) ? "" : repo.fullName()) + "#" + number;
        }
    }

    public Family {
        Objects.requireNonNull(parent, "parent");
        subIssues = Math.max(0, subIssues);
        subIssuesDone = Math.clamp(subIssuesDone, 0, subIssues);
        blockedBy = Math.max(0, blockedBy);
        blocking = Math.max(0, blocking);
    }

    /** Whether an open issue blocks this one. */
    public boolean isBlocked() {
        return blockedBy > 0;
    }

    public boolean isBlocking() {
        return blocking > 0;
    }

    public boolean isSubIssue() {
        return parent.isPresent();
    }

    public boolean isParent() {
        return subIssues > 0;
    }
}
