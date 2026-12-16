package io.github.jonesbusy.ghluna.github;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What a repository allows when a pull request merges: the methods, and whether auto-merge can be turned on. GitHub
 * shows these only to a user who can push, so {@link #UNKNOWN} offers every method and leaves GitHub to refuse.
 */
public record MergeSettings(Set<MergeMethod> allowed, boolean autoMerge) {

    public static final MergeSettings UNKNOWN = new MergeSettings(EnumSet.allOf(MergeMethod.class), false);

    public MergeSettings {
        allowed = allowed.isEmpty() ? Set.copyOf(EnumSet.allOf(MergeMethod.class)) : Set.copyOf(allowed);
    }

    /** The allowed methods in GitHub's order: merge commit, squash, rebase. */
    public List<MergeMethod> methods() {
        return EnumSet.copyOf(allowed).stream().toList();
    }

    /** The method a bulk merge uses: a merge commit where allowed, else the first one the repository allows. */
    public MergeMethod preferred() {
        return methods().getFirst();
    }
}
