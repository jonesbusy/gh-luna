package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The keyword of a repository's pull requests or issues tab as GitHub search terms, for a list that holds only the
 * newest part of GitHub's. The keyword is in GitHub's own language, so it goes as typed, but for {@code branch:}, which
 * GitHub calls {@code head:}. A few qualifiers are gh-luna's own, which GitHub ignores or reads otherwise: they are
 * left out of the search and checked here on what it finds ({@link #onGitHub}).
 */
final class RepoSearch {

    /** The values of {@code is:} only gh-luna can tell, and those the search itself sets. */
    private static final Set<String> OWN_STATES =
            Set.of("pr", "issue", "stale", "pinned", "sub-issue", "parent", "blocked", "blocking", "stacked");

    private RepoSearch() {}

    /**
     * The search for {@code keyword} in the pull requests or the issues of {@code repo}: the open ones only, unless the
     * tab lists closed ones too.
     */
    static String terms(String keyword, RepoRef repo, boolean pullRequests, boolean closed) {
        List<String> terms = new ArrayList<>();
        terms.add("repo:" + repo.fullName());
        terms.add(pullRequests ? "is:pr" : "is:issue");
        if (!closed) {
            terms.add("is:open");
        }
        for (FilterQuery.Term term : FilterQuery.parse(keyword).terms()) {
            if (onGitHub(term)) {
                terms.add(asTyped(term));
            }
        }
        return String.join(" ", terms);
    }

    /** Whether the keyword has a term GitHub's search answers: one with only gh-luna's own terms is not searched. */
    static boolean searchable(String keyword) {
        return FilterQuery.parse(keyword).terms().stream().anyMatch(RepoSearch::onGitHub);
    }

    /** Whether GitHub's search answers the term: the others are checked by gh-luna on what it found. */
    static boolean onGitHub(FilterQuery.Term term) {
        return switch (term.key().orElse("")) {
            case "repo" -> false;
            case "is" -> !OWN_STATES.contains(term.value());
            default -> true;
        };
    }

    /** The term as GitHub reads it: quoted when it holds a space, {@code branch:} as {@code head:}. */
    private static String asTyped(FilterQuery.Term term) {
        String value = term.value().chars().anyMatch(Character::isWhitespace) ? '"' + term.value() + '"' : term.value();
        String key =
                term.key().map(name -> name.equals("branch") ? "head" : name).orElse("");
        return (term.negated() ? "-" : "") + (key.isEmpty() ? "" : key + ":") + value;
    }
}
