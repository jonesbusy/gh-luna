package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Release;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The releases tab: the latest releases of the repository. They are read the first time the tab is shown, not with the
 * repository, so a repository whose releases are never looked at costs no request. Read-only: nothing here changes
 * GitHub.
 *
 * <p>The keyword typed after {@code /} is a {@link FilterQuery}: plain words must each appear in the tag, title, author
 * or kind, and these qualifiers narrow on one field: {@code author:}, {@code tag:} and {@code is:} ({@code latest},
 * {@code prerelease}, {@code draft}, {@code release} for one that is neither a draft nor a pre-release). A leading
 * {@code -} excludes.
 *
 * @param requestId id of the latest read of the releases: an answer with another id is dropped
 * @param releases the releases, newest first; empty until GitHub answered once
 * @param failure why GitHub could not list them
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the releases read before stay on screen meanwhile
 * @param cursor the row under the cursor, among the rows the filter keeps
 * @param filter the keyword typed after {@code /}; its stale flag and order are not used here
 * @param sort the order of the rows
 * @param notice what the last {@code y} reported: the link copied, or why it was not
 */
public record ReleasesTab(
        long requestId,
        Optional<List<Release>> releases,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        int cursor,
        ListFilter filter,
        ReleaseSort sort,
        Optional<AppState.OpenRepo.Note> notice) {

    /** The qualifiers the keyword knows, suggested while it is typed. */
    public static final List<String> QUALIFIERS =
            List.of("author:", "tag:", "is:latest", "is:prerelease", "is:draft", "is:release");

    public ReleasesTab {
        releases = releases.map(List::copyOf);
        filter = filter == null ? ListFilter.initial() : filter;
        sort = sort == null ? ReleaseSort.NEWEST : sort;
    }

    public static ReleasesTab initial() {
        return new ReleasesTab(
                0,
                Optional.empty(),
                Optional.empty(),
                false,
                false,
                0,
                ListFilter.initial(),
                ReleaseSort.NEWEST,
                Optional.empty());
    }

    /** Whether the releases were asked for at least once: the tab reads them when first shown. */
    public boolean asked() {
        return loading || releases.isPresent() || failure.isPresent() || signIn;
    }

    /** Every release GitHub listed, before the keyword. */
    public List<Release> allRows() {
        return releases.orElse(List.of());
    }

    /** The releases the keyword keeps, in the chosen order. */
    public List<Release> rows() {
        FilterQuery query = FilterQuery.parse(filter.keyword());
        return sort.sorted(allRows().stream()
                .filter(release -> query.matches(release, ReleasesTab::matchesText, ReleasesTab::matchesQualifier))
                .toList());
    }

    public int clampedCursor() {
        return Math.min(Math.max(cursor, 0), Math.max(0, rows().size() - 1));
    }

    public Optional<Release> selected() {
        List<Release> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    /** A move clears the notice: it was about the row the cursor left. */
    ReleasesTab moved(int delta) {
        return new ReleasesTab(
                requestId, releases, failure, signIn, loading, clampedCursor() + delta, filter, sort, Optional.empty());
    }

    private ReleasesTab withCursor(int value) {
        return new ReleasesTab(requestId, releases, failure, signIn, loading, value, filter, sort, notice);
    }

    ReleasesTab requesting(long id) {
        return new ReleasesTab(id, releases, Optional.empty(), false, true, cursor, filter, sort, Optional.empty());
    }

    /** New releases keep the cursor on the release it was on, when it is still listed. */
    ReleasesTab withReleases(List<Release> value) {
        Optional<Release> before = selected();
        ReleasesTab next = new ReleasesTab(
                requestId, Optional.of(value), Optional.empty(), false, false, cursor, filter, sort, notice);
        int index = before.map(release -> indexOf(next.rows(), release.id())).orElse(-1);
        return index < 0 ? next : next.withCursor(index);
    }

    ReleasesTab withFailure(String message) {
        return new ReleasesTab(requestId, releases, Optional.of(message), false, false, cursor, filter, sort, notice);
    }

    ReleasesTab needingSignIn() {
        return new ReleasesTab(requestId, releases, Optional.empty(), true, false, cursor, filter, sort, notice);
    }

    /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
    ReleasesTab withFilter(ListFilter value) {
        int next = value.keyword().equals(filter.keyword()) ? cursor : 0;
        return new ReleasesTab(requestId, releases, failure, signIn, loading, next, value, sort, notice);
    }

    /** A new order keeps the cursor on the release it was on. */
    ReleasesTab withSort(ReleaseSort value) {
        Optional<Release> before = selected();
        ReleasesTab next =
                new ReleasesTab(requestId, releases, failure, signIn, loading, cursor, filter, value, notice);
        int index = before.map(release -> indexOf(next.rows(), release.id())).orElse(-1);
        return index < 0 ? next : next.withCursor(index);
    }

    ReleasesTab withNotice(Optional<AppState.OpenRepo.Note> value) {
        return new ReleasesTab(requestId, releases, failure, signIn, loading, cursor, filter, sort, value);
    }

    private static int indexOf(List<Release> releases, long id) {
        for (int index = 0; index < releases.size(); index++) {
            if (releases.get(index).id() == id) {
                return index;
            }
        }
        return -1;
    }

    private static boolean matchesText(Release release, FilterQuery.Term term) {
        String needle = term.text();
        return contains(release.tag(), needle)
                || contains(release.name(), needle)
                || contains(release.author(), needle)
                || contains(release.kind(), needle);
    }

    /** A qualified term, or empty when the key or the value is not one this list knows. */
    private static Optional<Boolean> matchesQualifier(Release release, FilterQuery.Term term) {
        String value = term.value();
        return switch (term.key().orElseThrow()) {
            case "author" -> Optional.of(contains(release.author(), value));
            case "tag" -> Optional.of(contains(release.tag(), value));
            case "is" ->
                switch (value) {
                    case "latest" -> Optional.of(release.latest());
                    case "prerelease", "pre-release" -> Optional.of(release.prerelease());
                    case "draft" -> Optional.of(release.draft());
                    case "release", "stable" -> Optional.of(!release.draft() && !release.prerelease());
                    default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }

    private static boolean contains(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).contains(needle);
    }
}
