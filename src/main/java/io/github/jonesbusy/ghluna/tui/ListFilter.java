package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.WorkItem;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Locale;

/**
 * The filter of one list: the keyword typed after {@code /}, and whether items with no activity for a month are hidden.
 * Staleness is measured from {@code asOf}, the moment the list was read, so the rows do not move while the user reads
 * them; a refresh reads them again.
 *
 * @param keyword the text the title, number, repository, author, labels or branch must contain; empty for none
 * @param typing whether the keys go to the keyword
 * @param hideStale whether items not updated in the month before {@code asOf} are left out
 * @param asOf when the list was read
 */
public record ListFilter(String keyword, boolean typing, boolean hideStale, Instant asOf) {

    public ListFilter {
        keyword = keyword == null ? "" : keyword;
    }

    public static ListFilter initial() {
        return new ListFilter("", false, true, Instant.EPOCH);
    }

    /** Whether any filter is set or being typed: the line with the keyword shows then. */
    public boolean active() {
        return typing || !keyword.isEmpty();
    }

    public ListFilter withKeyword(String value, boolean stillTyping) {
        return new ListFilter(value, stillTyping, hideStale, asOf);
    }

    public ListFilter withTyping(boolean stillTyping) {
        return new ListFilter(keyword, stillTyping, hideStale, asOf);
    }

    public ListFilter toggledStale() {
        return new ListFilter(keyword, typing, !hideStale, asOf);
    }

    public ListFilter readAt(Instant value) {
        return new ListFilter(keyword, typing, hideStale, value);
    }

    /** Whether the item was updated in the month before the list was read, or earlier. */
    public boolean stale(WorkItem item) {
        return item.updatedAt().isBefore(cutoff());
    }

    /** Whether the item is listed under this filter: not hidden as stale, and matching the keyword. */
    public boolean keeps(WorkItem item) {
        if (hideStale && stale(item)) {
            return false;
        }
        return keyword.isEmpty() || matches(item);
    }

    private Instant cutoff() {
        return asOf.atZone(ZoneOffset.UTC).minusMonths(1).toInstant();
    }

    private boolean matches(WorkItem item) {
        String needle = keyword.toLowerCase(Locale.ROOT);
        return contains(item.title(), needle)
                || contains(item.repo().fullName(), needle)
                || contains(item.author(), needle)
                || contains("#" + item.number(), needle)
                || item.labels().stream().anyMatch(label -> contains(label, needle))
                || item.branch().filter(branch -> contains(branch, needle)).isPresent();
    }

    private static boolean contains(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).contains(needle);
    }
}
