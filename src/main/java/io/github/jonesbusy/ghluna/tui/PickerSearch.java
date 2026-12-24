package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.FoundRepos;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;

/**
 * What GitHub's repository search found for the keyword of the repository list, which holds only the repositories of
 * its scope. The list shows them beside its own while its keyword is the one searched, so a repository of any owner can
 * be found and opened without knowing its owner.
 *
 * <p>The keyword is the list's own language turned into GitHub's: {@code owner:} is sent as {@code user:}, {@code
 * is:fork} as {@code fork:only}, {@code is:archived} as {@code archived:true}, and forks are found too unless the
 * keyword says otherwise. {@code is:cloned} and {@code is:gone} are gh-luna's own: they are left out of the search and
 * checked on what it found. Qualifiers the list does not know, such as {@code language:} or {@code stars:}, are sent
 * as typed.
 *
 * @param keyword the keyword searched, as typed; empty when nothing was searched
 * @param found GitHub's answer, once it gave one
 * @param searching the search under way, while it runs: it replaces {@code found} when it answers
 * @param failure why GitHub could not search, when it could not
 */
public record PickerSearch(
        String keyword, Optional<FoundRepos> found, OptionalLong searching, Optional<String> failure) {

    public static final PickerSearch NONE =
            new PickerSearch("", Optional.empty(), OptionalLong.empty(), Optional.empty());

    /** The group the repositories found on GitHub sit under, when the list does not hold them. */
    public static final String GROUP = "Found on GitHub";

    /** The values of {@code is:} only gh-luna can tell. */
    private static final Set<String> OWN_STATES = Set.of("cloned", "gone");

    /** Whether this answers {@code value}: the same terms, whatever the spaces between them. */
    public boolean answers(String value) {
        return !keyword.isBlank() && FilterQuery.parse(keyword).equals(FilterQuery.parse(value));
    }

    /** Whether GitHub answered {@code value}: what it found shows beside the list's own repositories. */
    public boolean shownFor(String value) {
        return answers(value) && searching.isEmpty() && failure.isEmpty() && found.isPresent();
    }

    /**
     * Whether what GitHub found for {@code value} is on screen: once it answered, and while the same keyword is searched
     * again, until the new answer replaces it. A failed search hides it.
     */
    public boolean keptFor(String value) {
        return answers(value) && failure.isEmpty() && found.isPresent();
    }

    public boolean isSearching() {
        return searching.isPresent();
    }

    /** The repositories found for {@code value}, in GitHub's order: none for another keyword. */
    public List<RepoRef> reposFor(String value) {
        return keptFor(value) ? found.get().repos() : List.of();
    }

    /** The stars of a repository GitHub found for {@code value}, when it found it. */
    public Optional<Integer> starsFor(String value, RepoRef repo) {
        return keptFor(value) ? Optional.ofNullable(found.get().stars().get(repo)) : Optional.empty();
    }

    /**
     * {@code value} searched under {@code requestId}. A search of the same keyword again keeps what it found until the
     * answer replaces it.
     */
    public PickerSearch searching(String value, long requestId) {
        return new PickerSearch(
                value, answers(value) ? found : Optional.empty(), OptionalLong.of(requestId), Optional.empty());
    }

    /** GitHub's answer to the search {@code requestId}; an answer to an earlier search changes nothing. */
    public PickerSearch answered(long requestId, FoundRepos answer) {
        if (!awaits(requestId)) {
            return this;
        }
        return new PickerSearch(keyword, Optional.of(answer), OptionalLong.empty(), Optional.empty());
    }

    /** The search {@code requestId} failed: what was found before stays hidden, and the list says why. */
    public PickerSearch failed(long requestId, String message) {
        if (!awaits(requestId)) {
            return this;
        }
        return new PickerSearch(keyword, found, OptionalLong.empty(), Optional.of(message));
    }

    /** Without {@code repos}, deleted on GitHub: its search still finds them for a while. */
    public PickerSearch without(Collection<RepoRef> repos) {
        return new PickerSearch(
                keyword,
                found.map(answer -> new FoundRepos(
                        answer.repos().stream()
                                .filter(repo -> !repos.contains(repo))
                                .toList(),
                        answer.flags(),
                        answer.pushed(),
                        answer.stars(),
                        answer.total())),
                searching,
                failure);
    }

    private boolean awaits(long requestId) {
        return searching.isPresent() && searching.getAsLong() == requestId;
    }

    /** The keyword as GitHub's repository search terms. */
    static String terms(String keyword) {
        List<String> terms = new ArrayList<>();
        boolean forks = false;
        for (FilterQuery.Term term : FilterQuery.parse(keyword).terms()) {
            if (!onGitHub(term)) {
                continue;
            }
            String key = term.key().orElse("");
            if (key.equals("fork") || (key.equals("is") && term.value().equals("fork"))) {
                forks = true;
            }
            terms.add(asGitHub(term));
        }
        // GitHub leaves forks out unless asked: a project's forks are what a search by its name is often for
        if (!forks) {
            terms.add("fork:true");
        }
        return String.join(" ", terms);
    }

    /** Whether the keyword has a term GitHub's search answers: one with only gh-luna's own terms is not searched. */
    static boolean searchable(String keyword) {
        return FilterQuery.parse(keyword).terms().stream().anyMatch(PickerSearch::onGitHub);
    }

    /** Whether GitHub's search answers the term: the others are checked by gh-luna on what it found. */
    static boolean onGitHub(FilterQuery.Term term) {
        return !(term.key().orElse("").equals("is") && OWN_STATES.contains(term.value()));
    }

    /** The term as GitHub's repository search reads it. */
    private static String asGitHub(FilterQuery.Term term) {
        String key = term.key().orElse("");
        boolean negated = term.negated();
        if (key.equals("is")) {
            switch (term.value()) {
                case "fork" -> {
                    return negated ? "fork:false" : "fork:only";
                }
                case "archived" -> {
                    return "archived:" + !negated;
                }
                case "private", "public" -> {
                    boolean isPrivate = term.value().equals("private") != negated;
                    return isPrivate ? "is:private" : "is:public";
                }
                default -> {}
            }
        }
        String value = term.value().chars().anyMatch(Character::isWhitespace) ? '"' + term.value() + '"' : term.value();
        String name = Map.of("owner", "user").getOrDefault(key, key);
        return (negated ? "-" : "") + (name.isEmpty() ? "" : name + ":") + value;
    }
}
