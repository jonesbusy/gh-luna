package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The text {@code /} finds in what people wrote: the conversation of a pull request, an issue or a discussion with its
 * comment popup, the conversation with a coding agent, a release's notes, an alert's text files, diffs and job logs. It holds only in its {@code place}, as a {@link
 * ChosenLink} does. The current match is named by its entry and its number there, not by its number in the whole text, so
 * comments that arrive meanwhile do not move it.
 *
 * @param place the text it searches: a conversation with its comment popup, or a {@link LinkedText#place}
 * @param typing whether the keys are the keyword
 * @param inReader whether it was started in the comment popup, and so goes with it
 * @param entry the {@link #key} of the entry that holds the current match, empty for a text of one entry
 * @param match which of the entry's matches is the current one, or -1
 */
public record TextSearch(String place, String keyword, boolean typing, boolean inReader, String entry, int match) {

    public static final TextSearch NONE = new TextSearch("", "", false, false, "", -1);

    /** The characters that only draw the blocks a row is in: a phrase goes on after them on the next row. */
    private static final String FRAME = " \u00A0│┃";

    /** What the view marks in a text: every match of the keyword, and the one the keys are on, or -1. */
    record Marks(String keyword, int current) {
        static final Marks NONE = new Marks("", -1);
    }

    /** The characters of a row that belong to a match. */
    record Piece(int row, int start, int end, boolean current) {}

    /** One match: a piece per row it covers. */
    record Match(List<Piece> pieces) {
        Piece first() {
            return pieces.getFirst();
        }
    }

    /** One text of the place, at the width it is laid out. A folded comment has an empty body: nothing of it shows. */
    record Source(String key, String body, int width, Optional<List<CommentText.Row>> rows) {
        Source(String key, String body, int width) {
            this(key, body, width, Optional.empty());
        }

        Source(List<CommentText.Row> rows) {
            this("", "", 0, Optional.of(rows));
        }
    }

    private static Object lastInput;
    private static List<CommentText.Row> lastRows;

    private static synchronized List<CommentText.Row> plain(Object input, Supplier<Stream<String>> lines) {
        if (input != lastInput) {
            lastRows = lines.get()
                    .map(line -> new CommentText.Row(line, CommentText.Kind.CODE))
                    .toList();
            lastInput = input;
        }
        return lastRows;
    }

    static List<CommentText.Row> patchRows(List<DiffText.Row> rows) {
        return plain(rows, () -> rows.stream().map(row -> " " + row.text()));
    }

    static List<CommentText.Row> logRows(List<LogText.Row> rows) {
        return plain(rows, () -> rows.stream().map(LogText.Row::text));
    }

    static List<CommentText.Row> fileRows(String text) {
        return plain(text, () -> CodeView.plain(text).lines());
    }

    /** Where a match is: its entry, its number in it, and where it begins. */
    record Spot(int entry, int match, int row, int column) {

        private boolean before(int otherEntry, int otherRow, int otherColumn) {
            return entry != otherEntry ? entry < otherEntry : row != otherRow ? row < otherRow : column < otherColumn;
        }
    }

    boolean active() {
        return typing || !keyword.isBlank();
    }

    TextSearch withKeyword(String value) {
        return new TextSearch(place, value, typing, inReader, entry, match);
    }

    TextSearch withTyping(boolean value) {
        return new TextSearch(place, keyword, value, inReader, entry, match);
    }

    TextSearch at(String newEntry, int newMatch) {
        return new TextSearch(place, keyword, typing, inReader, newEntry, newMatch);
    }

    /** What to mark in the entry {@code key} of the text at {@code shown}: nothing when it searches another text. */
    Marks marks(String shown, String key) {
        return place.equals(shown) && !keyword.isBlank()
                ? new Marks(keyword, entry.equals(key) ? match : -1)
                : Marks.NONE;
    }

    // Places

    static String conversationPlace(RepoRef repo, int number) {
        return "conversation:" + repo.fullName() + "#" + number;
    }

    /** Names a comment within its conversation: a review's text has no id, but its author and its time. */
    static String key(Comment comment) {
        return comment.id() + ":" + comment.createdAt() + ":" + comment.author();
    }

    static Optional<PullPopup.Diff> diff(AppState state) {
        return switch (state.repoPopup().orElse(null)) {
            case RepoPopup.Changes changes -> Optional.of(changes.diff());
            case RepoPopup.Stashes stashes -> stashes.diff();
            case RepoPopup.CommitLog history -> history.commits().diff();
            case RepoPopup.Compare compare -> compare.commits().diff();
            case RepoPopup.File file -> file.blaming().flatMap(RepoPopup.Blaming::diff);
            case null ->
                switch (state.detailPopup().orElse(null)) {
                    case PullPopup.Diff whole -> Optional.of(whole);
                    case PullPopup.Commits commits -> commits.diff();
                    case null, default -> Optional.empty();
                };
            default -> Optional.empty();
        };
    }

    static Optional<LogView> log(AppState state) {
        return switch (state.repoPopup().orElse(null)) {
            case RepoPopup.Run run -> run.log();
            case null ->
                state.detailPopup().orElse(null) instanceof PullPopup.Checks checks ? checks.log() : Optional.empty();
            default -> Optional.empty();
        };
    }

    static boolean searchable(PullPopup.Diff diff) {
        return diff.files().isPresent() && !diff.proposing();
    }

    static boolean searchable(LogView log) {
        return log.lines().isPresent() && log.selection().isEmpty();
    }

    static String agentPlace(long runId) {
        return "agent:" + runId;
    }

    static String filePlace(RepoPopup.File file) {
        return file.laidOut() ? LinkedText.filePlace(file) : "source:" + file.requestId();
    }

    static String diffPlace(PullPopup.Diff diff) {
        return "diff:" + diff.requestId();
    }

    static String logPlace(LogView log) {
        return "log:" + log.requestId();
    }

    /** The text {@code /} searches on the screen of {@code state}, or empty where nothing takes it. */
    static Optional<String> place(AppState state) {
        // A file or a commit opened from a link or the search covers every screen, a repository open or not
        if (state.jump().isPresent()) {
            return switch (state.jump().get()) {
                case CodeJump.File jump -> Optional.of(filePlace(jump.file()));
                case CodeJump.Diff jump ->
                    Optional.of(jump.diff()).filter(TextSearch::searchable).map(TextSearch::diffPlace);
                case CodeJump.Loading _, CodeJump.Failed _ -> Optional.empty();
            };
        }
        if (state.agents().popup().orElse(null) instanceof AgentPopup.Work task
                && state.doctor().isEmpty()
                && !state.quitAsked()) {
            return task.shownDiff().filter(TextSearch::searchable).map(TextSearch::diffPlace);
        }
        if (state.agents().popup().orElse(null) instanceof AgentPopup.Showing showing
                && state.doctor().isEmpty()
                && !state.quitAsked()) {
            // What is asked or listed over the conversation takes Enter and Esc
            return showing.removal().isPresent()
                            || showing.links().list().isPresent()
                            || showing.opening() == AgentPopup.Showing.Opening.PROPOSED
                            || state.agents().run(showing.runId()).isEmpty()
                    ? Optional.empty()
                    : Optional.of(agentPlace(showing.runId()));
        }
        AppState.OpenRepo open = state.open();
        if (state.screen() != AppState.Screen.REPOSITORY
                || open == null
                || state.helpVisible()
                || state.doctor().isPresent()
                || state.agents().popup().isPresent()
                || state.quitAsked()
                || state.repoAction().isPresent()
                || state.upstream().isPresent()
                || state.sortMenu().isPresent()) {
            return Optional.empty();
        }
        RepoWork work = open.work();
        // A popup of the repository, such as its worktrees, can cover the conversation
        if ((work.detailOpen() || work.discussion().isPresent())
                && state.repoPopup().isPresent()) {
            return Optional.empty();
        }
        Optional<PullPopup.Diff> patch = diff(state);
        if (patch.isPresent()) {
            return patch.filter(TextSearch::searchable).map(TextSearch::diffPlace);
        }
        Optional<LogView> job = log(state);
        if (job.isPresent()) {
            return job.filter(TextSearch::searchable).map(TextSearch::logPlace);
        }
        if (work.detailOpen()) {
            DetailScreen detail = work.detail().orElseThrow();
            // Enter confirms and Esc cancels what waits there: a keyword must not take them
            return detail.shownPopup().isPresent() || detail.proposed().isPresent()
                    ? Optional.empty()
                    : Optional.of(conversationPlace(open.repo(), detail.number()));
        }
        if (work.discussion().isPresent()) {
            DiscussionScreen screen = work.discussion().get();
            return screen.edit().active()
                    ? Optional.empty()
                    : Optional.of(conversationPlace(open.repo(), screen.number()));
        }
        return switch (state.repoPopup().orElse(null)) {
            case RepoPopup.ReleasePage page -> Optional.of(LinkedText.releasePlace(page.release()));
            case SecurityPopup security
            when security.readOnly() && security.page().isPresent() ->
                Optional.of(LinkedText.alertPlace(security.page().get().alert()));
            case RepoPopup.File file when file.text().isPresent() -> Optional.of(filePlace(file));
            case null, default -> Optional.empty();
        };
    }

    /** The search of the text on screen, if one is typed or set there. */
    static Optional<TextSearch> shown(AppState state) {
        if (state.jump().isPresent()) {
            TextSearch search = state.jump().get().search();
            return search.active()
                            && place(state).filter(search.place()::equals).isPresent()
                    ? Optional.of(search)
                    : Optional.empty();
        }
        if (state.agents().popup().orElse(null) instanceof AgentPopup.Work task) {
            return place(state).filter(task.search().place()::equals).map(_ -> task.search());
        }
        if (state.agents().popup().orElse(null) instanceof AgentPopup.Showing showing) {
            return Optional.of(showing.search())
                    .filter(TextSearch::active)
                    .filter(search ->
                            place(state).filter(search.place()::equals).isPresent());
        }
        if (state.open() == null) {
            return Optional.empty();
        }
        TextSearch search = state.open().work().textSearch();
        return search.active() && place(state).filter(search.place()::equals).isPresent()
                ? Optional.of(search)
                : Optional.empty();
    }

    // Sources

    /** The entries of a pull request's or an issue's conversation, in a tile {@code inner} columns wide. */
    static List<Source> sources(DetailScreen detail, int inner) {
        List<Comment> conversation = detail.conversation();
        List<Source> sources = new ArrayList<>();
        for (int index = 0; index < conversation.size(); index++) {
            Comment comment = conversation.get(index);
            boolean folded =
                    !detail.isDescription(index) && comment.moderation().hidden();
            sources.add(new Source(key(comment), folded ? "" : comment.body(), AppView.entryTextWidth(inner)));
        }
        return sources;
    }

    static List<Source> sources(DiscussionScreen screen, int inner) {
        return screen.entries().stream()
                .map(entry -> {
                    boolean folded = entry.deleted()
                            || entry.kind() != DiscussionScreen.Kind.DESCRIPTION
                                    && entry.comment().moderation().hidden();
                    return new Source(
                            key(entry.comment()),
                            folded ? "" : entry.comment().body(),
                            AppView.entryTextWidth(inner - DiscussionView.indent(entry)));
                })
                .toList();
    }

    // Matches

    /**
     * The matches of {@code keyword} in {@code rows}, in reading order, case ignored. A phrase is found over the rows
     * its paragraph wraps on; code and tables are searched row by row.
     */
    static synchronized List<Match> matches(List<CommentText.Row> rows, String keyword) {
        if (keyword.isBlank()) return List.of();
        if (lastMatches == null
                || lastMatches.rows() != rows
                || !lastMatches.keyword().equals(keyword)) {
            lastMatches = new Matches(rows, keyword, scan(rows, keyword));
        }
        return lastMatches.matches();
    }

    private record Matches(List<CommentText.Row> rows, String keyword, List<Match> matches) {}

    private static Matches lastMatches;

    private static List<Match> scan(List<CommentText.Row> rows, String keyword) {
        String wanted = keyword.strip().replaceAll("\\s+", " ");
        if (wanted.isEmpty()) {
            return List.of();
        }
        StringBuilder text = new StringBuilder();
        // The row of each row's first character in the text, and the column that character has there
        int[] begins = new int[rows.size()];
        int[] columns = new int[rows.size()];
        for (int index = 0; index < rows.size(); index++) {
            String row = rows.get(index).text().replace('\u00A0', ' ');
            int from = 0;
            boolean flows = index > 0 && flows(rows.get(index - 1), rows.get(index));
            while (flows && from < row.length() && FRAME.indexOf(row.charAt(from)) >= 0) {
                from++;
            }
            if (index > 0) {
                text.append(flows ? ' ' : '\n');
            }
            begins[index] = text.length();
            columns[index] = from;
            text.append(flowing(rows.get(index)) ? row.substring(from).stripTrailing() : row.substring(from));
        }
        Matcher matcher = Pattern.compile(Pattern.quote(wanted), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(text);
        List<Match> matches = new ArrayList<>();
        int row = 0;
        while (matcher.find()) {
            while (row + 1 < rows.size() && begins[row + 1] <= matcher.start()) {
                row++;
            }
            List<Piece> pieces = new ArrayList<>();
            for (int at = row; at < rows.size() && begins[at] < matcher.end(); at++) {
                int until = at + 1 < rows.size() ? begins[at + 1] - 1 : text.length();
                int start = Math.max(matcher.start(), begins[at]);
                int end = Math.min(matcher.end(), until);
                if (end > start) {
                    pieces.add(new Piece(at, start - begins[at] + columns[at], end - begins[at] + columns[at], false));
                }
            }
            if (!pieces.isEmpty()) {
                matches.add(new Match(List.copyOf(pieces)));
            }
        }
        return matches;
    }

    private static boolean flows(CommentText.Row before, CommentText.Row row) {
        return flowing(before)
                && before.kind() == row.kind()
                && !before.text().isBlank()
                && !row.text().isBlank();
    }

    private static boolean flowing(CommentText.Row row) {
        return switch (row.kind()) {
            case TEXT, HEADING, QUOTE, ALERT, SUMMARY -> true;
            case CODE, CODE_LABEL, ALERT_TITLE, TABLE, TABLE_HEAD -> false;
        };
    }

    /** The pieces to mark on each row of {@code rows}. */
    static synchronized Map<Integer, List<Piece>> marked(List<CommentText.Row> rows, Marks marks) {
        if (marks.keyword().isBlank()) return Map.of();
        if (lastMarked == null
                || lastMarked.rows() != rows
                || !lastMarked.marks().equals(marks)) {
            lastMarked = new Marked(rows, marks, byRow(rows, marks));
        }
        return lastMarked.pieces();
    }

    private record Marked(List<CommentText.Row> rows, Marks marks, Map<Integer, List<Piece>> pieces) {}

    private static Marked lastMarked;

    private static Map<Integer, List<Piece>> byRow(List<CommentText.Row> rows, Marks marks) {
        Map<Integer, List<Piece>> byRow = new HashMap<>();
        List<Match> matches = matches(rows, marks.keyword());
        for (int index = 0; index < matches.size(); index++) {
            for (Piece piece : matches.get(index).pieces()) {
                byRow.computeIfAbsent(piece.row(), _ -> new ArrayList<>())
                        .add(new Piece(piece.row(), piece.start(), piece.end(), index == marks.current()));
            }
        }
        return byRow;
    }

    private static final int REMEMBERED = 4;

    private record Texts(List<Source> sources, CommentText.Links links) {}

    private record Asked(Texts texts, String keyword) {}

    /** The conversations laid out and searched lately: a frame asks again, and a letter typed only searches again. */
    private static final Map<Texts, List<List<CommentText.Row>>> LAID = remembering();

    private static final Map<Asked, List<Spot>> FOUND = remembering();

    private static <K, V> Map<K, V> remembering() {
        return new LinkedHashMap<>(8, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<K, V> eldest) {
                return size() > REMEMBERED;
            }
        };
    }

    private static <K, V> V remembered(Map<K, V> known, K key, Supplier<V> work) {
        V value = known.get(key);
        if (value == null) {
            value = work.get();
            known.put(key, value);
        }
        return value;
    }

    /** Where {@code keyword} is in {@code sources}, in reading order. */
    static synchronized List<Spot> spots(List<Source> sources, CommentText.Links links, String keyword) {
        if (keyword.isBlank()) {
            return List.of();
        }
        Texts texts = new Texts(sources, links);
        return remembered(FOUND, new Asked(texts, keyword), () -> {
            // Not through the layout's own memory: a long conversation would push what is on screen out of it
            List<List<CommentText.Row>> laid = remembered(
                    LAID,
                    texts,
                    () -> sources.stream()
                            .map(source -> source.rows()
                                    .orElseGet(() -> CommentText.layoutUncached(source.body(), source.width(), links)))
                            .toList());
            List<Spot> spots = new ArrayList<>();
            for (int entry = 0; entry < laid.size(); entry++) {
                List<Match> matches = matches(laid.get(entry), keyword);
                for (int index = 0; index < matches.size(); index++) {
                    Piece first = matches.get(index).first();
                    spots.add(new Spot(entry, index, first.row(), first.start()));
                }
            }
            return List.copyOf(spots);
        });
    }

    /** The index in {@code spots} of the current match, or -1 when none is, or the cursor left its entry. */
    int current(List<Spot> spots, List<Source> sources, int cursor) {
        if (match < 0 || cursor >= sources.size() || !sources.get(cursor).key().equals(entry)) {
            return -1;
        }
        for (int index = 0; index < spots.size(); index++) {
            if (spots.get(index).entry() == cursor && spots.get(index).match() == match) {
                return index;
            }
        }
        return -1;
    }

    /** The first match from a point on, the first of all when none follows it. {@code spots} is not empty. */
    static int from(List<Spot> spots, int entry, int row, int column) {
        for (int index = 0; index < spots.size(); index++) {
            if (!spots.get(index).before(entry, row, column)) {
                return index;
            }
        }
        return 0;
    }

    /** {@code 3 of 12}, {@code 12 matches} while the cursor is on none of them, or {@code no match}. */
    static String position(int current, int count) {
        if (count == 0) {
            return "no match";
        }
        return current < 0 ? count + (count == 1 ? " match" : " matches") : (current + 1) + " of " + count;
    }

    /** The position in a conversation whose cursor is on {@code cursor}. */
    String position(List<Source> sources, CommentText.Links links, int cursor) {
        List<Spot> spots = spots(sources, links, keyword);
        return position(current(spots, sources, cursor), spots.size());
    }
}
