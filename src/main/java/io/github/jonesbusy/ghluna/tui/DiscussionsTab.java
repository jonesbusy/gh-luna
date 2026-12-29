package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Discussion;
import io.github.jonesbusy.ghluna.github.DiscussionClient;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The discussions tab. The discussions are read the first time the tab is shown, not with the repository, so one whose
 * discussions are never looked at costs no request.
 *
 * @param requestId id of the latest read of the discussions: an answer with another id is dropped
 * @param discussions the discussions, the pinned ones first, then the most recently updated; empty until GitHub answered
 *     once
 * @param failure why GitHub could not list them
 * @param signIn whether there is no token to ask with
 * @param loading whether a read is on its way; the discussions read before stay on screen meanwhile
 * @param scope what the tab lists
 * @param listed the scope the discussions on screen were read for: another one while the first answer to a change of
 *     scope is on its way
 * @param notice what the last copy or read of older discussions reported
 */
public record DiscussionsTab(
        long requestId,
        Optional<List<Discussion>> discussions,
        Optional<String> failure,
        boolean signIn,
        boolean loading,
        int cursor,
        Scope scope,
        Scope listed,
        Optional<AppState.OpenRepo.Note> notice,
        Paging paging) {

    /**
     * What the tab asks GitHub for.
     *
     * @param closed whether the closed discussions are listed too, not only the open ones
     */
    public record Scope(boolean closed) {

        static final Scope OPEN = new Scope(false);
    }

    /**
     * How far back the discussions reach. GitHub names a page by the cursor of the one before, so they are read one
     * after another.
     *
     * @param pages the pages the discussions come from: a refresh reads as many
     * @param total how many discussions GitHub counts in the scope, once it said
     * @param next the cursor of the page after the ones listed, empty at the end
     * @param growing the read of that page, while it runs
     */
    public record Paging(int pages, OptionalInt total, Optional<String> next, OptionalLong growing) {

        static final Paging NONE = new Paging(1, OptionalInt.empty(), Optional.empty(), OptionalLong.empty());

        Paging withGrowing(OptionalLong value) {
            return new Paging(pages, total, next, value);
        }
    }

    public DiscussionsTab {
        discussions = discussions.map(List::copyOf);
    }

    public static DiscussionsTab initial() {
        return new DiscussionsTab(
                0,
                Optional.empty(),
                Optional.empty(),
                false,
                false,
                0,
                Scope.OPEN,
                Scope.OPEN,
                Optional.empty(),
                Paging.NONE);
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        long requestId = DiscussionsTab.this.requestId;
        Optional<List<Discussion>> discussions = DiscussionsTab.this.discussions;
        Optional<String> failure = DiscussionsTab.this.failure;
        boolean signIn = DiscussionsTab.this.signIn;
        boolean loading = DiscussionsTab.this.loading;
        int cursor = DiscussionsTab.this.cursor;
        Scope scope = DiscussionsTab.this.scope;
        Scope listed = DiscussionsTab.this.listed;
        Optional<AppState.OpenRepo.Note> notice = DiscussionsTab.this.notice;
        Paging paging = DiscussionsTab.this.paging;

        DiscussionsTab made() {
            return new DiscussionsTab(
                    requestId, discussions, failure, signIn, loading, cursor, scope, listed, notice, paging);
        }
    }

    private DiscussionsTab copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    /** Whether the discussions were asked for at least once: the tab reads them when first shown. */
    public boolean asked() {
        return loading || discussions.isPresent() || failure.isPresent() || signIn;
    }

    /** Every discussion read. */
    public List<Discussion> allRows() {
        return discussions.orElse(List.of());
    }

    /** The discussions the tab shows. */
    public List<Discussion> rows() {
        return allRows();
    }

    public int clampedCursor() {
        return Clamp.index(cursor, rows().size());
    }

    public Optional<Discussion> selected() {
        List<Discussion> rows = rows();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(clampedCursor()));
    }

    /** A move clears the notice: it was about the row the cursor left. */
    DiscussionsTab moved(int delta) {
        int next = Clamp.index(clampedCursor() + delta, rows().size());
        return copy(tab -> {
            tab.cursor = next;
            tab.notice = Optional.empty();
        });
    }

    DiscussionsTab withScope(Scope value) {
        return copy(next -> next.scope = value);
    }

    DiscussionsTab withNotice(Optional<AppState.OpenRepo.Note> value) {
        return copy(next -> next.notice = value);
    }

    /** How many pages a new read asks for: as many as listed, or the first one alone for another scope. */
    int pagesToRead() {
        // A read cut short by this one had not counted every page listed yet
        return discussions.isPresent() && scope.equals(listed)
                ? Math.max(paging.pages(), allRows().size() / DiscussionClient.PAGE)
                : 1;
    }

    /**
     * Read again under {@code id}: the discussions stay until its reports replace them. A page asked for the list
     * they continue is dropped.
     */
    DiscussionsTab requesting(long id) {
        return copy(next -> {
            next.requestId = id;
            next.failure = Optional.empty();
            next.signIn = false;
            next.loading = true;
            next.notice = Optional.empty();
            next.paging = paging.withGrowing(OptionalLong.empty());
        });
    }

    /**
     * One report of a read, of its first {@code pages} pages. While more follow, the discussions read before stay after
     * them, so the list never shrinks under the cursor.
     */
    DiscussionsTab answered(DiscussionClient.Listed answer, int pages) {
        List<Discussion> all = new ArrayList<>(answer.discussions());
        if (answer.reading() && scope.equals(listed)) {
            all = joined(all, allRows());
        }
        List<Discussion> rows = all;
        return anchored(next -> {
            next.discussions = Optional.of(rows);
            next.failure = Optional.empty();
            next.signIn = false;
            next.loading = answer.reading();
            next.listed = scope;
            next.paging = new Paging(pages, OptionalInt.of(answer.total()), answer.next(), OptionalLong.empty());
        });
    }

    /** The read failed: the discussions listed stay, unless they were read for another scope. */
    DiscussionsTab failed(String message) {
        return copy(next -> {
            next.failure = Optional.of(message);
            next.loading = false;
            if (!scope.equals(listed)) {
                next.discussions = Optional.empty();
                next.paging = Paging.NONE;
            }
        });
    }

    DiscussionsTab needingSignIn() {
        return copy(next -> {
            next.signIn = true;
            next.loading = false;
        });
    }

    /** Whether the next page should be read now: the cursor is near the end, and nothing is read already. */
    boolean wantsMore() {
        return !loading
                && discussions.isPresent()
                && paging.next().isPresent()
                && paging.growing().isEmpty()
                && clampedCursor() >= rows().size() - Pane.LOOKAHEAD;
    }

    DiscussionsTab growing(long id) {
        return copy(next -> next.paging = paging.withGrowing(OptionalLong.of(id)));
    }

    boolean waitsForMore(long id) {
        return paging.growing().isPresent() && paging.growing().getAsLong() == id;
    }

    /** The next page: its discussions added at the end, each once, the cursor on the discussion it was on. */
    DiscussionsTab grown(DiscussionClient.Listed answer) {
        return anchored(next -> {
            next.discussions = Optional.of(joined(allRows(), answer.discussions()));
            next.paging =
                    new Paging(paging.pages() + 1, OptionalInt.of(answer.total()), answer.next(), OptionalLong.empty());
        });
    }

    /** The next page could not be read: the ones before stay, and the next move near the end asks again. */
    DiscussionsTab notGrown(String message) {
        return copy(next -> {
            next.paging = paging.withGrowing(OptionalLong.empty());
            next.notice = Optional.of(AppState.OpenRepo.Note.refused("Cannot read older discussions: " + message));
        });
    }

    private static List<Discussion> joined(List<Discussion> first, List<Discussion> then) {
        List<Discussion> all = new ArrayList<>(first);
        Set<Integer> listed = new HashSet<>();
        first.forEach(one -> listed.add(one.number()));
        then.stream().filter(one -> listed.add(one.number())).forEach(all::add);
        return all;
    }

    /** {@code change} applied, the cursor on the discussion it was on while it is still listed. */
    private DiscussionsTab anchored(Consumer<Copy> change) {
        Optional<Integer> before = selected().map(Discussion::number);
        DiscussionsTab changed = copy(change);
        int index = before.map(number -> indexOf(changed.rows(), number)).orElse(-1);
        return index < 0 ? changed : changed.copy(next -> next.cursor = index);
    }

    private static int indexOf(List<Discussion> discussions, int number) {
        for (int index = 0; index < discussions.size(); index++) {
            if (discussions.get(index).number() == number) {
                return index;
            }
        }
        return -1;
    }
}
