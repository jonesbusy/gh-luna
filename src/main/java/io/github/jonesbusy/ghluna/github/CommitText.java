package io.github.jonesbusy.ghluna.github;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The commit message GitHub proposes when a pull request merges, for the two methods that write one. GitHub's API sets
 * its title and its body apart but accepts these pairs only, the ones its settings page offers, in its order.
 */
public enum CommitText {
    MERGE_DEFAULT(MergeMethod.MERGE, "MERGE_MESSAGE", "PR_TITLE", "Default message"),
    MERGE_TITLE(MergeMethod.MERGE, "PR_TITLE", "BLANK", "Pull request title"),
    MERGE_DESCRIPTION(MergeMethod.MERGE, "PR_TITLE", "PR_BODY", "Title and description"),
    SQUASH_DEFAULT(MergeMethod.SQUASH, "COMMIT_OR_PR_TITLE", "COMMIT_MESSAGES", "Default message"),
    SQUASH_TITLE(MergeMethod.SQUASH, "PR_TITLE", "BLANK", "Pull request title"),
    SQUASH_COMMITS(MergeMethod.SQUASH, "PR_TITLE", "COMMIT_MESSAGES", "Title and commit details"),
    SQUASH_DESCRIPTION(MergeMethod.SQUASH, "PR_TITLE", "PR_BODY", "Title and description");

    private final MergeMethod method;
    private final String title;
    private final String message;
    private final String label;

    CommitText(MergeMethod method, String title, String message, String label) {
        this.method = method;
        this.title = title;
        this.message = message;
        this.label = label;
    }

    public MergeMethod method() {
        return method;
    }

    /** The value of {@code merge_commit_title} or {@code squash_merge_commit_title}. */
    public String title() {
        return title;
    }

    /** The value of {@code merge_commit_message} or {@code squash_merge_commit_message}. */
    public String message() {
        return message;
    }

    public String label() {
        return label;
    }

    /** The messages {@code method} can propose: none for a rebase, which keeps the commits' own. */
    public static List<CommitText> of(MergeMethod method) {
        return Arrays.stream(values()).filter(text -> text.method == method).toList();
    }

    /** The pair GitHub gave, empty for one its settings page does not offer. */
    static Optional<CommitText> of(MergeMethod method, String title, String message) {
        return of(method).stream()
                .filter(text -> text.title.equals(title) && text.message.equals(message))
                .findFirst();
    }

    /** The message after this one, the first after the last. */
    public CommitText next() {
        List<CommitText> all = of(method);
        return all.get((all.indexOf(this) + 1) % all.size());
    }
}
