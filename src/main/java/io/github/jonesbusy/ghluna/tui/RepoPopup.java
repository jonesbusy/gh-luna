package io.github.jonesbusy.ghluna.tui;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** A popup over the repository overview: the branch picker or the file viewer. One at a time. */
public sealed interface RepoPopup {

    /**
     * The branches of the clone to switch to, filtered by what the user types.
     *
     * @param requestId id of the branch read: an answer with another id is dropped
     * @param branches local and remote branch names, without the remote's prefix; empty while git is asked
     * @param current the branch checked out now
     * @param chosen the branch picked with Enter, while its switch waits for confirmation
     */
    record Branches(
            long requestId,
            Optional<List<String>> branches,
            String current,
            String filter,
            int cursor,
            Optional<String> failure,
            Optional<String> chosen)
            implements RepoPopup {

        public Branches {
            branches = branches.map(List::copyOf);
        }

        static Branches loading(long requestId, String current) {
            return new Branches(requestId, Optional.empty(), current, "", 0, Optional.empty(), Optional.empty());
        }

        /** The branches whose name contains the filter, ignoring case. */
        public List<String> shown() {
            String needle = filter.toLowerCase(Locale.ROOT);
            return branches.orElse(List.of()).stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
        }

        public int clampedCursor() {
            return Math.min(Math.max(cursor, 0), Math.max(0, shown().size() - 1));
        }

        public Optional<String> selected() {
            List<String> shown = shown();
            return shown.isEmpty() ? Optional.empty() : Optional.of(shown.get(clampedCursor()));
        }

        Branches withBranches(List<String> value) {
            return new Branches(requestId, Optional.of(value), current, filter, 0, Optional.empty(), chosen);
        }

        Branches withFailure(String message) {
            return new Branches(requestId, branches, current, filter, cursor, Optional.of(message), chosen);
        }

        Branches withFilter(String value) {
            return new Branches(requestId, branches, current, value, 0, failure, chosen);
        }

        Branches moved(int delta) {
            int last = Math.max(0, shown().size() - 1);
            return new Branches(
                    requestId,
                    branches,
                    current,
                    filter,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    failure,
                    chosen);
        }

        Branches withChosen(Optional<String> value) {
            return new Branches(requestId, branches, current, filter, cursor, failure, value);
        }
    }

    /**
     * One file of the clone, shown read-only with syntax colours.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param path the path relative to the clone, as the file tree shows it
     * @param text the file's text, empty while it is read
     * @param failure why it cannot be shown: unreadable, too large or binary
     * @param scroll the first line shown
     * @param column the first column shown, for lines wider than the popup
     */
    record File(long requestId, String path, Optional<String> text, Optional<String> failure, int scroll, int column)
            implements RepoPopup {

        static File loading(long requestId, String path) {
            return new File(requestId, path, Optional.empty(), Optional.empty(), 0, 0);
        }

        public int lineCount() {
            return text.map(value -> (int) value.lines().count()).orElse(0);
        }

        /** The widest line, tabs as the viewer shows them: ← and → stop where the last column is still in view. */
        int widestLine() {
            return text.map(value -> value.lines()
                            .mapToInt(line -> line.replace("\t", "    ").length())
                            .max()
                            .orElse(0))
                    .orElse(0);
        }

        File withText(String value) {
            return new File(requestId, path, Optional.of(value), Optional.empty(), 0, 0);
        }

        File withFailure(String message) {
            return new File(requestId, path, text, Optional.of(message), scroll, column);
        }

        File scrolledTo(int row, int last) {
            return new File(requestId, path, text, failure, Math.min(Math.max(row, 0), Math.max(0, last)), column);
        }

        File shifted(int delta) {
            int last = Math.max(0, widestLine() - 1);
            return new File(requestId, path, text, failure, scroll, Math.min(Math.max(0, column + delta), last));
        }
    }
}
