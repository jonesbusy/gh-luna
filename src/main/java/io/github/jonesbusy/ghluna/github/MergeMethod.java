package io.github.jonesbusy.ghluna.github;

import java.util.Arrays;
import java.util.Optional;

/** How GitHub merges a pull request, in the order GitHub offers them. */
public enum MergeMethod {
    MERGE("merge", "Create a merge commit", "with a merge commit"),
    SQUASH("squash", "Squash and merge", "squashed into one commit"),
    REBASE("rebase", "Rebase and merge", "rebased onto the base branch");

    private final String api;
    private final String label;
    private final String words;

    MergeMethod(String api, String label, String words) {
        this.api = api;
        this.label = label;
        this.words = words;
    }

    /** The REST name, as {@code merge_method} and {@code auto_merge.merge_method} spell it. */
    public String api() {
        return api;
    }

    /** The choice as GitHub's merge button names it. */
    public String label() {
        return label;
    }

    /** How the commits land, for a question: "Merge #42 into main squashed into one commit?". */
    public String words() {
        return words;
    }

    /** The GraphQL name: MERGE, SQUASH or REBASE. */
    public String graphql() {
        return name();
    }

    public static Optional<MergeMethod> ofApi(String value) {
        return Arrays.stream(values())
                .filter(method -> method.api.equalsIgnoreCase(value))
                .findFirst();
    }
}
