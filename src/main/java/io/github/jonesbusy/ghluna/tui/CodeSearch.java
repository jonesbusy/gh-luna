package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.CodeMatches;
import io.github.jonesbusy.ghluna.github.CodeMatches.File;
import io.github.jonesbusy.ghluna.github.CodeMatches.Hit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * The Search tab on code: the query typed and the files GitHub found for the last one sent, a row per matching line.
 *
 * @param shown whether the tab is on code, rather than on issues and pull requests
 * @param query the query the results are for, empty before the first search
 * @param found the files read so far, empty until the first answer
 * @param rows what the cursor moves over: each matching line, or the file when only its path matches
 * @param pages how many pages {@code found} holds
 * @param failure why the last search or page could not be read
 * @param requestId id of the search on its way, 0 when none is
 * @param growing whether that search reads the page after the results, rather than replacing them
 */
public record CodeSearch(
        boolean shown,
        ListFilter draft,
        String query,
        Optional<CodeMatches> found,
        List<Row> rows,
        int pages,
        Optional<String> failure,
        int cursor,
        long requestId,
        boolean growing) {

    /** GitHub's code search syntax, as its REST API takes it. */
    static final List<String> QUALIFIERS = List.of(
            "repo:", "org:", "user:", "language:", "path:", "filename:", "extension:", "in:file", "in:path", "size:");

    static final CodeSearch EMPTY = new CodeSearch(
            false, ListFilter.initial(), "", Optional.empty(), List.of(), 0, Optional.empty(), 0, 0, false);

    /** A matching line of a file, or the file itself when only its path matches. */
    public record Row(File file, Optional<Hit> hit) {}

    private final class Copy {
        boolean shown = CodeSearch.this.shown;
        ListFilter draft = CodeSearch.this.draft;
        String query = CodeSearch.this.query;
        Optional<CodeMatches> found = CodeSearch.this.found;
        List<Row> rows = CodeSearch.this.rows;
        int pages = CodeSearch.this.pages;
        Optional<String> failure = CodeSearch.this.failure;
        int cursor = CodeSearch.this.cursor;
        long requestId = CodeSearch.this.requestId;
        boolean growing = CodeSearch.this.growing;

        CodeSearch made() {
            return new CodeSearch(shown, draft, query, found, rows, pages, failure, cursor, requestId, growing);
        }
    }

    private CodeSearch copy(Consumer<Copy> change) {
        Copy next = new Copy();
        change.accept(next);
        return next.made();
    }

    boolean loading() {
        return requestId != 0;
    }

    Optional<Row> selected() {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(cursor));
    }

    /** Whether the cursor is on the last row and GitHub has files after it. */
    boolean wantsMore() {
        return !loading() && found.filter(CodeMatches::more).isPresent() && cursor >= rows.size() - 1;
    }

    CodeSearch showing(boolean value) {
        return copy(next -> next.shown = value);
    }

    /** The query typed; an edit given up goes back to the query the results are for. */
    CodeSearch editing(ListFilter filter) {
        return copy(next -> next.draft = filter.typing() ? filter : filter.withKeyword(query, false));
    }

    CodeSearch moved(int delta) {
        return copy(next -> next.cursor = Math.clamp((long) cursor + delta, 0, Math.max(0, rows.size() - 1)));
    }

    /** Nothing typed and nothing found, still on code. */
    CodeSearch cleared() {
        return EMPTY.showing(shown);
    }

    /** A new search: nothing found before answers it. */
    CodeSearch searching(String terms, long id) {
        return EMPTY.copy(next -> {
            next.shown = shown;
            next.draft = draft.withKeyword(terms, false);
            next.query = terms;
            next.requestId = id;
        });
    }

    /** The page after the results, or the first one again: the results stay until the answer comes. */
    CodeSearch reading(long id, boolean more) {
        return copy(next -> {
            next.requestId = id;
            next.growing = more;
            next.failure = Optional.empty();
        });
    }

    CodeSearch answered(CodeMatches answer) {
        List<File> files = new ArrayList<>(growing ? found.orElseThrow().files() : List.of());
        // The index may have moved between two pages: a file listed already is not listed twice
        int before = files.size();
        for (File file : answer.files()) {
            if (files.subList(0, before).stream().noneMatch(file::sameAs)) {
                files.add(file);
            }
        }
        boolean incomplete =
                answer.incomplete() || growing && found.orElseThrow().incomplete();
        List<Row> listed = rowsOf(files);
        return copy(next -> {
            next.found = Optional.of(new CodeMatches(files, answer.total(), answer.more(), incomplete));
            next.rows = listed;
            next.pages = growing ? pages + 1 : 1;
            next.failure = Optional.empty();
            next.cursor = growing ? cursor : rowOf(listed);
            next.requestId = 0;
            next.growing = false;
        });
    }

    /** What was found before stays on screen. */
    CodeSearch failed(String message) {
        return copy(next -> {
            next.failure = Optional.of(message);
            next.requestId = 0;
            next.growing = false;
        });
    }

    private static List<Row> rowsOf(List<File> files) {
        List<Row> rows = new ArrayList<>();
        for (File file : files) {
            if (file.hits().isEmpty()) {
                rows.add(new Row(file, Optional.empty()));
            }
            file.hits().forEach(hit -> rows.add(new Row(file, Optional.of(hit))));
        }
        return List.copyOf(rows);
    }

    /** Where {@code listed} has the line under the cursor, or else its file; the same row when both are gone. */
    private int rowOf(List<Row> listed) {
        Optional<Row> chosen = selected();
        if (chosen.isEmpty()) {
            return 0;
        }
        int fallback = -1;
        for (int index = 0; index < listed.size(); index++) {
            Row row = listed.get(index);
            if (row.file().sameAs(chosen.get().file())) {
                if (row.hit().equals(chosen.get().hit())) {
                    return index;
                }
                fallback = fallback < 0 ? index : fallback;
            }
        }
        return fallback >= 0 ? fallback : Math.clamp(cursor, 0, Math.max(0, listed.size() - 1));
    }
}
