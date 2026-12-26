package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.github.Commit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The search over a list of commits: those whose message or tags hold the keyword, ignoring case, among the commits
 * read and the older ones asked for on Enter. The commits found are worked out when something changes, never by a view.
 *
 * @param cursor the row among {@code matches}
 * @param matches the commits found, or every commit read while the keyword is blank
 */
record CommitSearch(String keyword, boolean typing, int cursor, List<Commit> matches, Older older) {

    /** Tags whose commits are looked up at once, the newest first. */
    static final int TAG_LIMIT = 100;

    CommitSearch {
        matches = List.copyOf(matches);
        cursor = Clamp.index(cursor, matches.size());
    }

    /**
     * What was asked beyond the commits read, for one keyword.
     *
     * @param keyword what was asked, empty when nothing was
     * @param reading the search of the messages, while it runs
     * @param pages the pages of that search read so far
     * @param more whether it has another page
     * @param readingTags the read of the commits of the matching tags, while it runs
     * @param tagsCut whether more than {@link #TAG_LIMIT} tags matched
     */
    record Older(
            String keyword,
            Optional<Long> reading,
            int pages,
            boolean more,
            Optional<String> failure,
            List<Commit> commits,
            Optional<Long> readingTags,
            boolean tagsCut) {

        static final Older NONE = asking("");

        Older {
            commits = List.copyOf(commits);
        }

        static Older asking(String keyword) {
            return new Older(keyword, Optional.empty(), 0, false, Optional.empty(), List.of(), Optional.empty(), false);
        }

        boolean asked() {
            return !keyword.isEmpty();
        }

        /** Whether the messages are searched, or being searched, rather than read page by page. */
        boolean messages() {
            return pages > 0 || reading.isPresent();
        }

        boolean waiting() {
            return reading.isPresent() || readingTags.isPresent();
        }

        Older reading(long requestId) {
            return new Older(
                    keyword, Optional.of(requestId), pages, more, Optional.empty(), commits, readingTags, tagsCut);
        }

        Older readingTags(long requestId, boolean cut) {
            return new Older(keyword, reading, pages, more, failure, commits, Optional.of(requestId), cut);
        }

        private List<Commit> with(List<Commit> found) {
            Set<String> seen = new HashSet<>();
            List<Commit> all = new ArrayList<>(commits);
            all.addAll(found);
            return all.stream().filter(commit -> seen.add(commit.sha())).toList();
        }
    }

    /** The search just opened over {@code read}, its cursor where the list had it. */
    static CommitSearch over(List<Commit> read, int cursor) {
        return new CommitSearch("", true, cursor, read, Older.NONE);
    }

    String text() {
        return keyword.strip();
    }

    /** Whether it narrows the list: a blank keyword leaves every commit shown. */
    boolean filters() {
        return !text().isEmpty();
    }

    boolean atEnd() {
        return cursor >= matches.size() - 1;
    }

    Optional<Commit> chosen() {
        return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(cursor));
    }

    CommitSearch typing(boolean value) {
        return new CommitSearch(keyword, value, cursor, matches, older);
    }

    CommitSearch moved(int delta) {
        return new CommitSearch(keyword, false, cursor + delta, matches, older);
    }

    CommitSearch withOlder(Older value) {
        return new CommitSearch(keyword, typing, cursor, matches, value);
    }

    /** Another keyword: what was asked for the last one no longer answers it. {@link #matching} finds its commits. */
    CommitSearch withKeyword(String value) {
        return new CommitSearch(
                value, true, cursor, matches, value.strip().equals(older.keyword()) ? older : Older.NONE);
    }

    /** The commits found again among {@code read} and the older ones, the cursor on the commit it was on. */
    CommitSearch matching(List<Commit> read, Map<String, List<GitLog.Ref>> names) {
        List<Commit> found = read;
        if (filters()) {
            String wanted = text().toLowerCase(Locale.ROOT);
            Set<String> known = new HashSet<>();
            read.forEach(commit -> known.add(commit.sha()));
            List<Commit> all = new ArrayList<>(read);
            older.commits().stream()
                    .filter(commit -> !known.contains(commit.sha()))
                    .sorted(Comparator.comparing(Commit::authoredAt).reversed())
                    .forEach(all::add);
            found = all.stream()
                    .filter(commit -> holds(commit.headline(), wanted)
                            || holds(commit.body(), wanted)
                            || names.getOrDefault(commit.sha(), List.of()).stream()
                                    .anyMatch(ref -> ref.kind() == GitLog.Kind.TAG && holds(ref.name(), wanted)))
                    .toList();
        }
        return new CommitSearch(keyword, typing, indexOf(found, chosen()).orElse(0), found, older);
    }

    static Optional<Integer> indexOf(List<Commit> commits, Optional<Commit> wanted) {
        if (wanted.isPresent()) {
            for (int index = 0; index < commits.size(); index++) {
                if (commits.get(index).sha().equals(wanted.get().sha())) {
                    return Optional.of(index);
                }
            }
        }
        return Optional.empty();
    }

    private static boolean holds(String text, String wanted) {
        return text.toLowerCase(Locale.ROOT).contains(wanted);
    }

    /** The {@code tags} the keyword finds whose commit is neither in {@code read} nor read for this search. */
    List<GitLog.Ref> unread(List<GitLog.Ref> tags, List<Commit> read, Map<String, List<GitLog.Ref>> names) {
        String wanted = text().toLowerCase(Locale.ROOT);
        Set<GitLog.Ref> known = new HashSet<>();
        read.forEach(commit -> known.addAll(names.getOrDefault(commit.sha(), List.of())));
        older.commits().forEach(commit -> known.addAll(names.getOrDefault(commit.sha(), List.of())));
        return tags.stream()
                .filter(tag -> holds(tag.name(), wanted) && !known.contains(tag))
                .toList();
    }

    boolean waitsFor(long requestId) {
        return older.reading().filter(id -> id == requestId).isPresent()
                || older.readingTags().filter(id -> id == requestId).isPresent();
    }

    /** The answer to the read {@code requestId}: a page of the messages found, or the commits of the matching tags. */
    CommitSearch found(long requestId, List<Commit> commits, boolean more) {
        boolean tags = older.readingTags().filter(id -> id == requestId).isPresent();
        return withOlder(new Older(
                older.keyword(),
                tags ? older.reading() : Optional.empty(),
                tags ? older.pages() : older.pages() + 1,
                tags ? older.more() : more,
                older.failure(),
                older.with(commits),
                tags ? Optional.empty() : older.readingTags(),
                older.tagsCut()));
    }

    CommitSearch failed(long requestId, String message) {
        boolean tags = older.readingTags().filter(id -> id == requestId).isPresent();
        return withOlder(new Older(
                older.keyword(),
                tags ? older.reading() : Optional.empty(),
                older.pages(),
                older.more(),
                Optional.of(message),
                older.commits(),
                tags ? Optional.empty() : older.readingTags(),
                older.tagsCut()));
    }

    CommitSearch counted(UnaryOperator<Commit> recount) {
        return new CommitSearch(
                keyword,
                typing,
                cursor,
                matches.stream().map(recount).toList(),
                new Older(
                        older.keyword(),
                        older.reading(),
                        older.pages(),
                        older.more(),
                        older.failure(),
                        older.commits().stream().map(recount).toList(),
                        older.readingTags(),
                        older.tagsCut()));
    }
}
