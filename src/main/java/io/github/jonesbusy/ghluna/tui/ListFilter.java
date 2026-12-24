package io.github.jonesbusy.ghluna.tui;

import static io.github.jonesbusy.ghluna.tui.FilterQuery.contains;

import io.github.jonesbusy.ghluna.github.ReviewDecision;
import io.github.jonesbusy.ghluna.github.WorkItem;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * How one list is narrowed and ordered: the keyword typed after {@code /}, whether items with no activity for a month
 * are hidden, and the order {@code S} chose. Staleness is measured from {@code asOf}, the moment the list was read, so
 * the rows do not move while the user reads them; a refresh reads them again.
 *
 * <p>The keyword is a {@link FilterQuery}: plain words must each appear in the title, number, repository, author, a
 * label or the branch, and these qualifiers narrow on one field: {@code label:} and {@code author:}, which match a
 * whole name as GitHub's search does, {@code repo:},
 * {@code branch:}, {@code is:} ({@code pr}, {@code issue}, {@code open}, {@code closed}, {@code merged}, {@code draft},
 * {@code pinned}, {@code stale}, {@code stacked}), {@code review:} ({@code approved}, {@code changes_requested}, {@code required},
 * {@code none}) and {@code no:label}. A leading {@code -} excludes. A pinned issue is never hidden as
 * stale: it is pinned to be seen.
 *
 * @param keyword the query typed after {@code /}; empty for none
 * @param typing whether the keys go to the keyword
 * @param hideStale whether items not updated in the month before {@code asOf} are left out
 * @param asOf when the list was read
 * @param sort the order of the rows
 */
public record ListFilter(String keyword, boolean typing, boolean hideStale, Instant asOf, ListSort sort) {

    /** The qualifiers {@link #matchesQualifier} knows, suggested while the keyword is typed. */
    public static final List<String> QUALIFIERS = List.of(
            "label:",
            "author:",
            "repo:",
            "branch:",
            "is:pr",
            "is:issue",
            "is:open",
            "is:closed",
            "is:merged",
            "is:draft",
            "is:pinned",
            "is:sub-issue",
            "is:parent",
            "is:blocked",
            "is:blocking",
            "is:stale",
            "is:stacked",
            "review:approved",
            "review:changes_requested",
            "review:required",
            "review:none",
            "no:label");

    public ListFilter {
        keyword = keyword == null ? "" : keyword;
        sort = sort == null ? ListSort.UPDATED : sort;
    }

    public ListFilter(String keyword, boolean typing, boolean hideStale, Instant asOf) {
        this(keyword, typing, hideStale, asOf, ListSort.UPDATED);
    }

    public static ListFilter initial() {
        return new ListFilter("", false, true, Instant.EPOCH, ListSort.UPDATED);
    }

    /** Whether any filter is set or being typed: the line with the keyword shows then. */
    public boolean active() {
        return typing || !keyword.isEmpty();
    }

    public ListFilter withKeyword(String value, boolean stillTyping) {
        return new ListFilter(value, stillTyping, hideStale, asOf, sort);
    }

    public ListFilter withTyping(boolean stillTyping) {
        return new ListFilter(keyword, stillTyping, hideStale, asOf, sort);
    }

    public ListFilter toggledStale() {
        return new ListFilter(keyword, typing, !hideStale, asOf, sort);
    }

    public ListFilter readAt(Instant value) {
        return new ListFilter(keyword, typing, hideStale, value, sort);
    }

    public ListFilter withSort(ListSort value) {
        return new ListFilter(keyword, typing, hideStale, asOf, value);
    }

    /** The items this filter keeps, in its order. */
    public List<WorkItem> apply(List<WorkItem> items) {
        return apply(items, List.of());
    }

    /**
     * The items this filter keeps, and those GitHub's search {@code found} for its keyword, each once, in its order.
     * GitHub already matched what it found against the keyword, words in the description and comments included: only
     * the terms it does not answer ({@link RepoSearch#onGitHub}) and the stale rule are checked again. A found item the
     * list also holds is shown as the list has it.
     */
    public List<WorkItem> apply(List<WorkItem> items, List<WorkItem> found) {
        FilterQuery query = FilterQuery.parse(keyword);
        List<WorkItem> kept = new ArrayList<>(
                items.stream().filter(item -> keeps(item, query)).toList());
        if (!found.isEmpty()) {
            Map<Integer, WorkItem> listed = new HashMap<>();
            items.forEach(item -> listed.put(item.number(), item));
            Set<Integer> shown = new HashSet<>();
            kept.forEach(item -> shown.add(item.number()));
            int own = kept.size();
            FilterQuery ownTerms = query.only(term -> !RepoSearch.onGitHub(term));
            for (WorkItem hit : found) {
                WorkItem item = listed.getOrDefault(hit.number(), hit);
                if (shown.add(item.number()) && keeps(item, ownTerms)) {
                    kept.add(item);
                }
            }
            if (sort == ListSort.UPDATED && kept.size() > own) {
                // GitHub's order of the list says nothing about the items it does not hold: the pinned ones stay first
                kept.sort(Comparator.comparing(WorkItem::pinned)
                        .thenComparing(WorkItem::updatedAt)
                        .reversed());
            }
        }
        return sort.sorted(kept);
    }

    /** Whether the item was not updated in the month before the list was read. */
    public boolean stale(WorkItem item) {
        return item.updatedAt().isBefore(cutoff());
    }

    /** How many of the items only the stale rule hides: stale ones the keyword would otherwise keep. */
    public int staleHidden(List<WorkItem> items) {
        return staleHidden(items, List.of());
    }

    /** As {@link #staleHidden(List)}, with the items GitHub's search {@code found} for the keyword. */
    public int staleHidden(List<WorkItem> items, List<WorkItem> found) {
        if (!hideStale) {
            return 0;
        }
        if (!found.isEmpty()) {
            return toggledStale().apply(items, found).size()
                    - apply(items, found).size();
        }
        FilterQuery query = FilterQuery.parse(keyword);
        ListFilter withStale = toggledStale();
        return (int) items.stream()
                .filter(item -> hidesAsStale(item) && withStale.keeps(item, query))
                .count();
    }

    /** Whether the item is listed under this filter: not hidden as stale, and matching the keyword. */
    public boolean keeps(WorkItem item) {
        return keeps(item, FilterQuery.parse(keyword));
    }

    private boolean keeps(WorkItem item, FilterQuery query) {
        if (hideStale && hidesAsStale(item)) {
            return false;
        }
        return query.matches(item, ListFilter::matchesText, this::matchesQualifier);
    }

    private boolean hidesAsStale(WorkItem item) {
        return stale(item) && !item.pinned();
    }

    private Instant cutoff() {
        return asOf.atZone(ZoneOffset.UTC).minusMonths(1).toInstant();
    }

    private static boolean matchesText(WorkItem item, FilterQuery.Term term) {
        String needle = term.text();
        return contains(item.title(), needle)
                || contains(item.repo().fullName(), needle)
                || contains(item.author(), needle)
                || contains("#" + item.number(), needle)
                || item.labels().stream().anyMatch(label -> contains(label, needle))
                || item.branch().filter(branch -> contains(branch, needle)).isPresent();
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private Optional<Boolean> matchesQualifier(WorkItem item, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "label" -> Optional.of(item.labels().stream().anyMatch(label -> named(label, value)));
            case "author" -> Optional.of(named(item.author(), value));
            case "repo" -> Optional.of(contains(item.repo().fullName(), value));
            case "branch" ->
                Optional.of(
                        item.branch().filter(branch -> contains(branch, value)).isPresent());
            case "no" -> value.equals("label") ? Optional.of(item.labels().isEmpty()) : Optional.empty();
            case "is" -> is(item, value);
            case "review" -> review(item, value);
            default -> Optional.empty();
        };
    }

    /**
     * GitHub's {@code review:} values on an open pull request. A decision not read yet matches nothing, rather than
     * {@code review:none}.
     */
    private static Optional<Boolean> review(WorkItem item, String value) {
        Optional<ReviewDecision> wanted = switch (value) {
            case "approved" -> Optional.of(ReviewDecision.APPROVED);
            case "changes_requested" -> Optional.of(ReviewDecision.CHANGES_REQUESTED);
            case "required" -> Optional.of(ReviewDecision.REQUIRED);
            case "none" -> Optional.of(ReviewDecision.NONE);
            default -> Optional.empty();
        };
        return wanted.map(decision -> item.kind() == WorkItem.Kind.PULL_REQUEST
                && item.state() == WorkItem.State.OPEN
                && item.review() == decision);
    }

    /** Whether {@code name} is {@code value} whole, whatever its case: GitHub's search reads a label or a login so. */
    private static boolean named(String name, String value) {
        return name.toLowerCase(Locale.ROOT).equals(value);
    }

    private Optional<Boolean> is(WorkItem item, String value) {
        return switch (value) {
            case "pr" -> Optional.of(item.kind() == WorkItem.Kind.PULL_REQUEST);
            case "issue" -> Optional.of(item.kind() == WorkItem.Kind.ISSUE);
            case "open" -> Optional.of(item.state() == WorkItem.State.OPEN);
            case "closed" -> Optional.of(item.state() != WorkItem.State.OPEN);
            case "merged" -> Optional.of(item.state() == WorkItem.State.MERGED);
            case "draft" -> Optional.of(item.draft());
            case "pinned" -> Optional.of(item.pinned());
            case "sub-issue" -> Optional.of(item.family().isSubIssue());
            case "parent" -> Optional.of(item.family().isParent());
            case "blocked" -> Optional.of(item.family().isBlocked());
            case "blocking" -> Optional.of(item.family().isBlocking());
            case "stale" -> Optional.of(stale(item));
            case "stacked" -> Optional.of(item.stack().isPresent());
            default -> Optional.empty();
        };
    }
}
