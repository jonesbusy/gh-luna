package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionCategory;
import io.github.jonesbusy.ghluna.github.DiscussionClient.Scope;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** The keyword of the discussions tab: matched on the discussions it holds, and as GitHub search terms. */
final class DiscussionSearch {

    static final List<String> QUALIFIERS = List.of(
            "category:",
            "author:",
            "label:",
            "is:open",
            "is:closed",
            "is:answered",
            "is:unanswered",
            "is:pinned",
            "is:locked");

    private DiscussionSearch() {}

    static boolean matches(Discussion discussion, FilterQuery query) {
        return query.matches(discussion, DiscussionSearch::matchesText, DiscussionSearch::matchesQualifier);
    }

    private static boolean matchesText(Discussion discussion, FilterQuery.Term term) {
        String needle = term.text();
        return contains("#" + discussion.number(), needle)
                || contains(discussion.title(), needle)
                || contains(discussion.author(), needle)
                || contains(discussion.category().name(), needle)
                || discussion.labels().stream().anyMatch(label -> contains(label, needle));
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(Discussion discussion, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "category" -> Optional.of(contains(discussion.category().name(), value));
            case "author" -> Optional.of(contains(discussion.author(), value));
            case "label" -> Optional.of(discussion.labels().stream().anyMatch(label -> contains(label, value)));
            case "is" ->
                switch (value) {
                    case "open" -> Optional.of(!discussion.closed());
                    case "closed" -> Optional.of(discussion.closed());
                    case "answered" -> Optional.of(discussion.answered());
                    case "unanswered" -> Optional.of(discussion.unanswered());
                    case "pinned" -> Optional.of(discussion.pinned());
                    case "locked" -> Optional.of(discussion.locked());
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }

    /** Whether GitHub's search answers the term. It knows nothing of pins: gh-luna checks those on what it found. */
    static boolean onGitHub(FilterQuery.Term term) {
        return !(term.key().orElse("").equals("is") && term.value().equals("pinned"));
    }

    /** Whether the keyword has a term GitHub's search answers. */
    static boolean searchable(String keyword) {
        return FilterQuery.parse(keyword).terms().stream().anyMatch(DiscussionSearch::onGitHub);
    }

    /**
     * The search for {@code keyword} among the discussions of {@code scope}.
     *
     * @param categories the names of the categories known: GitHub wants the whole name, while the list matches a part
     */
    static String terms(String keyword, RepoRef repo, Scope scope, List<String> categories) {
        List<String> terms = new ArrayList<>();
        terms.add("repo:" + repo.fullName());
        if (!scope.closed()) {
            terms.add("is:open");
        }
        scope.category()
                .map(DiscussionCategory::name)
                // No way to write a quote inside a quoted name: what is found is checked by category anyway
                .filter(name -> !name.contains("\""))
                .ifPresent(name -> terms.add("category:" + quoted(name)));
        for (FilterQuery.Term term : FilterQuery.parse(keyword).terms()) {
            if (onGitHub(term)) {
                terms.add(asTyped(term, categories));
            }
        }
        return String.join(" ", terms);
    }

    private static String asTyped(FilterQuery.Term term, List<String> categories) {
        String key = term.key().orElse("");
        String value = key.equals("category") ? wholeName(term.value(), categories) : term.value();
        return (term.negated() ? "-" : "") + (key.isEmpty() ? "" : key + ":") + quoted(value);
    }

    /** The one category whose name holds {@code part}, or {@code part} itself when none or several do. */
    private static String wholeName(String part, List<String> categories) {
        List<String> names = categories.stream()
                .filter(name -> !name.contains("\"") && contains(name, part))
                .distinct()
                .toList();
        boolean whole =
                names.stream().anyMatch(name -> name.toLowerCase(Locale.ROOT).equals(part));
        return names.size() == 1 && !whole ? names.getFirst() : part;
    }

    /** Quoted unless it is one plain word: a space ends a term, and a bare {@code &} is no part of a name. */
    private static String quoted(String value) {
        boolean plain = value.codePoints().allMatch(c -> Character.isLetterOrDigit(c) || "-_./#@:".indexOf(c) >= 0);
        return plain ? value : '"' + value + '"';
    }
}
