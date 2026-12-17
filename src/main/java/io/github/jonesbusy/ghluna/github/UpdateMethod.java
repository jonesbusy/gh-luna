package io.github.jonesbusy.ghluna.github;

/** How GitHub brings the base branch into a pull request's branch, in the order GitHub's "Update branch" offers them. */
public enum UpdateMethod {
    MERGE("Update with a merge commit", "with a merge commit"),
    /** Replays the pull request's commits on the base branch: their shas change, so a local copy must be reset. */
    REBASE("Update with rebase", "by rebasing its commits");

    private final String label;
    private final String words;

    UpdateMethod(String label, String words) {
        this.label = label;
        this.words = words;
    }

    /** The choice as GitHub's button names it. */
    public String label() {
        return label;
    }

    /** How the branch is updated, for a question: "Update #42 with main by rebasing its commits?". */
    public String words() {
        return words;
    }

    /** GraphQL's {@code PullRequestBranchUpdateMethod}: MERGE or REBASE. */
    public String graphql() {
        return name();
    }
}
