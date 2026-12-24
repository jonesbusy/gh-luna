package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.text.CharWidth;
import io.github.jonesbusy.ghluna.git.Conflict;
import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.CommitDetail;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The changed files of a pull request laid out for the terminal: an index of the files, then each file's patch. Every
 * row keeps its {@code +} or {@code -}, so a change reads without colour. A line wider than the popup is split, never
 * cut.
 */
public final class DiffText {

    /** How a row is shown: the view picks a style for each kind. */
    public enum Kind {
        INDEX,
        FILE,
        HUNK,
        ADDED,
        REMOVED,
        CONTEXT,
        NOTE,
        /** A file that conflicts with the base branch. */
        CONFLICT,
        /** A line of the pull request's side of a conflict. */
        OURS,
        /** A line of the merge base in a conflict. */
        BASE,
        /** A line of the base branch's side of a conflict. */
        THEIRS,
        /** Who wrote a comment on the commit, and when. */
        COMMENT_HEAD,
        /** A line of a comment on the commit. */
        COMMENT,
        /** The first line of the commit's message. */
        HEADLINE,
        /** A line of the commit's message after its first. */
        MESSAGE,
        /** A fact about the commit: who wrote it, its parents, a pull request that contains it. */
        FACT,
        /** A verified signature, or a check that passed. */
        PASSED,
        /** An unverified signature, or a check still running. */
        PENDING,
        /** A check that failed. */
        FAILED
    }

    /**
     * A row of the layout. {@code name} is the width of the name column before a fact of the commit, which the view
     * draws as a label: 0 on any other row. On a {@link Kind#PASSED}, {@link Kind#PENDING} or {@link Kind#FAILED} row,
     * the symbol right after it carries the state, and only it takes the state's colour.
     */
    public record Row(String text, Kind kind, int name) {

        public Row(String text, Kind kind) {
            this(text, kind, 0);
        }
    }

    /** GitHub's words for the two sides of a diff: the file before the change, and after it. */
    public enum Side {
        LEFT,
        RIGHT
    }

    /**
     * A line of a file's patch, as GitHub places a comment on it.
     *
     * @param side {@link Side#LEFT} for a removed line, {@link Side#RIGHT} for an added line or one left as it was
     * @param line the line's number on its side
     * @param position the line's place in the patch: 1 is the line under the first {@code @@} header, and the count goes
     *     on through the next headers
     * @param hunk which hunk of the file the line is in, from 0
     */
    public record Anchor(String path, Side side, int line, int position, int hunk) {

        /** How GitHub names the line in a link: {@code R12} on the new side, {@code L12} on the old one. */
        String tag() {
            return (side == Side.LEFT ? "L" : "R") + line;
        }

        /** The line in words: {@code line 12}, or {@code old line 12} for a removed one. */
        public String words() {
            return (side == Side.LEFT ? "old line " : "line ") + line;
        }
    }

    /**
     * The lines between a range's two ends, in the order of the diff. A single line has the same anchor at both ends.
     */
    public record Lines(Anchor start, Anchor end) {

        public boolean single() {
            return start.equals(end);
        }

        /** The lines in words, after the file's name: {@code App.java line 12}, {@code App.java lines 10–12}. */
        public String words() {
            String name = start.path().substring(start.path().lastIndexOf('/') + 1);
            if (single()) {
                return name + " " + start.words();
            }
            if (start.side() == end.side()) {
                return name + " " + (start.side() == Side.LEFT ? "old lines " : "lines ") + start.line() + "–"
                        + end.line();
            }
            return name + " " + start.words() + " to " + end.words();
        }

        /** The fragment of a GitHub diff page that shows these lines: {@code #diff-<sha256 of the path>R10-R12}. */
        public String fragment() {
            String lines = single() ? start.tag() : start.tag() + "-" + end.tag();
            return "#diff-" + sha256(start.path()) + lines;
        }
    }

    /**
     * The rows, the row each file's patch starts at (← and → jump between them), the line of a patch each row shows,
     * for the rows that show one (a line split over several rows has the same anchor on each), and the row Enter jumps
     * to from a row of the index: its file's patch. {@code notes} names the comment of the commit each of its rows
     * shows.
     */
    public record Layout(
            List<Row> rows,
            List<Integer> fileStarts,
            List<Optional<Anchor>> anchors,
            Map<Integer, Integer> jumps,
            Map<Integer, CommitComment> notes,
            Map<Integer, ReviewThread.Note> remarks,
            Map<Integer, ReviewThread> talks,
            Map<Integer, PendingComment> drafts,
            Map<Integer, String> paths) {

        public Layout {
            rows = List.copyOf(rows);
            fileStarts = List.copyOf(fileStarts);
            anchors = List.copyOf(anchors);
            jumps = Map.copyOf(jumps);
            notes = Map.copyOf(notes);
            remarks = Map.copyOf(remarks);
            talks = Map.copyOf(talks);
            drafts = Map.copyOf(drafts);
            paths = Map.copyOf(paths);
        }

        public Layout(List<Row> rows, List<Integer> fileStarts, List<Optional<Anchor>> anchors) {
            this(rows, fileStarts, anchors, Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }

        /** The review comment shown on {@code row}, if one is. */
        public Optional<ReviewThread.Note> remarkAt(int row) {
            return Optional.ofNullable(remarks.get(row));
        }

        /** The review thread shown on {@code row}, if one is: its heading or any of its comments. */
        public Optional<ReviewThread> threadAt(int row) {
            return Optional.ofNullable(talks.get(row));
        }

        /** The comment of the user's review, not sent yet, shown on {@code row}, if one is. */
        public Optional<PendingComment> draftAt(int row) {
            return Optional.ofNullable(drafts.get(row));
        }

        /**
         * The file whose index row or patch {@code row} is in, if any: a patch runs from its header to the row before
         * the next one.
         *
         * <p>{@code paths} names each index row's file, and each patch's header row with its file.
         */
        public Optional<String> pathAt(int row) {
            Optional<String> index = Optional.ofNullable(paths.get(row));
            if (index.isPresent() || jumps.containsKey(row)) {
                return index;
            }
            int best = -1;
            for (int start : fileStarts) {
                if (start <= row && start > best && paths.containsKey(start)) {
                    best = start;
                }
            }
            return best < 0 ? Optional.empty() : Optional.of(paths.get(best));
        }

        /** The comment of the commit shown on {@code row}, if one is. */
        public Optional<CommitComment> noteAt(int row) {
            return Optional.ofNullable(notes.get(row));
        }

        /** The row Enter jumps to from {@code row}: the patch of the file an index row names. */
        public OptionalInt jumpFrom(int row) {
            Integer target = jumps.get(row);
            return target == null ? OptionalInt.empty() : OptionalInt.of(target);
        }

        /** A layout with no line of a patch in it. */
        public Layout(List<Row> rows, List<Integer> fileStarts) {
            this(
                    rows,
                    fileStarts,
                    rows.stream().map(row -> Optional.<Anchor>empty()).toList());
        }

        /** The first file below {@code row}, or {@code row} when there is none. */
        public int nextFile(int row) {
            return fileStarts.stream().filter(start -> start > row).findFirst().orElse(row);
        }

        /** The last file above {@code row}, or the top when there is none. */
        public int previousFile(int row) {
            return fileStarts.stream()
                    .filter(start -> start < row)
                    .reduce((first, second) -> second)
                    .orElse(0);
        }

        /** The line of a patch row {@code row} shows, if it shows one. */
        public Optional<Anchor> anchorAt(int row) {
            return row >= 0 && row < anchors.size() ? anchors.get(row) : Optional.empty();
        }

        /**
         * The line of the file as it is now that the row {@code row} stands for, on the new side. A removed line has none
         * there: it stands for the next line the file still has in its hunk, or else the last one before it.
         */
        public Optional<Anchor> fileLineAt(int row) {
            Optional<Anchor> at = anchorAt(row);
            if (at.isEmpty() || at.get().side() == Side.RIGHT) {
                return at;
            }
            Anchor removed = at.get();
            for (int next = row + 1; next < anchors.size(); next++) {
                Optional<Anchor> below = anchors.get(next);
                if (below.isEmpty()
                        || !below.get().path().equals(removed.path())
                        || below.get().hunk() != removed.hunk()) {
                    break;
                }
                if (below.get().side() == Side.RIGHT) {
                    return below;
                }
            }
            for (int previous = row - 1; previous >= 0; previous--) {
                Optional<Anchor> above = anchors.get(previous);
                if (above.isEmpty()
                        || !above.get().path().equals(removed.path())
                        || above.get().hunk() != removed.hunk()) {
                    break;
                }
                if (above.get().side() == Side.RIGHT) {
                    return above;
                }
            }
            return Optional.empty();
        }

        /**
         * The lines from {@code mark} to {@code cursor}, or the line under the cursor without a mark. Empty when the
         * cursor or the mark is not on a line of a patch, or when the range leaves its hunk: GitHub comments on the lines
         * of one hunk only.
         */
        public Optional<Lines> lines(int cursor, OptionalInt mark) {
            Optional<Anchor> at = anchorAt(cursor);
            if (at.isEmpty()) {
                return Optional.empty();
            }
            if (mark.isEmpty()) {
                return Optional.of(new Lines(at.get(), at.get()));
            }
            Optional<Anchor> from = anchorAt(mark.getAsInt());
            if (from.isEmpty()
                    || !from.get().path().equals(at.get().path())
                    || from.get().hunk() != at.get().hunk()) {
                return Optional.empty();
            }
            return mark.getAsInt() <= cursor
                    ? Optional.of(new Lines(from.get(), at.get()))
                    : Optional.of(new Lines(at.get(), from.get()));
        }
    }

    private DiffText() {}

    /** The files of a pull request: a file without a patch points to GitHub. */
    public static Layout layout(List<FileDiff> files, int width) {
        return layout(files, width, true);
    }

    /** @param onGitHub whether the files are on GitHub, where a file without a patch can still be seen */
    public static Layout layout(List<FileDiff> files, int width, boolean onGitHub) {
        return layout(files, Optional.empty(), width, onGitHub);
    }

    /**
     * The files of a diff popup: the conflicts of its pull request first, or the comments of its commit, with each
     * comment on a line under that line.
     */
    public static Layout layout(PullPopup.Diff diff, int width, boolean onGitHub) {
        return layout(
                diff.files().orElse(List.of()),
                diff.conflicts(),
                diff.about(),
                diff.comments(),
                diff.threads(),
                diff.viewed(),
                diff.commit().map(Commit::sha),
                width,
                onGitHub);
    }

    /** The last diff laid out, by its files and settings: each key press draws the screen again, the diff has not changed. */
    private record Laid(
            List<FileDiff> files,
            Optional<PullPopup.Conflicts> conflicts,
            Optional<PullPopup.About> about,
            Optional<PullPopup.CommitComments> comments,
            Optional<PullPopup.ReviewThreads> threads,
            Optional<PullPopup.Viewed> viewed,
            Optional<String> sha,
            int width,
            boolean onGitHub,
            Layout layout) {}

    private static volatile Laid last;

    private static Layout layout(
            List<FileDiff> files,
            Optional<PullPopup.Conflicts> conflicts,
            Optional<PullPopup.About> about,
            Optional<PullPopup.CommitComments> comments,
            Optional<PullPopup.ReviewThreads> threads,
            Optional<PullPopup.Viewed> viewed,
            Optional<String> sha,
            int width,
            boolean onGitHub) {
        Laid cached = last;
        if (cached != null
                && cached.files() == files
                && cached.conflicts() == conflicts
                && cached.about() == about
                && sameComments(cached.comments(), comments)
                && sameThreads(cached.threads(), threads)
                && sameFiles(cached.viewed(), viewed)
                && cached.sha().equals(sha)
                && cached.width() == width
                && cached.onGitHub() == onGitHub) {
            return cached.layout();
        }
        Layout layout = laidOut(files, conflicts, about, comments, threads, viewed, sha, width, onGitHub);
        last = new Laid(files, conflicts, about, comments, threads, viewed, sha, width, onGitHub, layout);
        return layout;
    }

    /** Whether the same comments show: proposing to delete one does not lay the diff out again. */
    private static boolean sameComments(
            Optional<PullPopup.CommitComments> one, Optional<PullPopup.CommitComments> other) {
        return one == other
                || one.isPresent()
                        && other.isPresent()
                        && one.get().comments() == other.get().comments()
                        && one.get().failure() == other.get().failure();
    }

    /** Whether the same threads show, as {@link #sameComments}: proposing to resolve one changes nothing here. */
    private static boolean sameThreads(Optional<PullPopup.ReviewThreads> one, Optional<PullPopup.ReviewThreads> other) {
        return one == other
                || one.isPresent()
                        && other.isPresent()
                        && one.get().threads() == other.get().threads()
                        && one.get().failure() == other.get().failure()
                        && one.get().pending() == other.get().pending();
    }

    /** Whether two reads of the viewed files are the same, so a proposal to mark one does not lay the diff out again. */
    private static boolean sameFiles(Optional<PullPopup.Viewed> one, Optional<PullPopup.Viewed> other) {
        return one == other
                || one.isPresent()
                        && other.isPresent()
                        && one.get().files() == other.get().files();
    }

    private static Layout layout(
            List<FileDiff> files, Optional<PullPopup.Conflicts> conflicts, int width, boolean onGitHub) {
        return layout(
                files,
                conflicts,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                width,
                onGitHub);
    }

    /**
     * The diff in two parts: what goes above the index (the conflicts, the commit's comments that are on no line shown),
     * then the index and the patches, with each line comment under its line.
     */
    private static Layout laidOut(
            List<FileDiff> files,
            Optional<PullPopup.Conflicts> conflicts,
            Optional<PullPopup.About> about,
            Optional<PullPopup.CommitComments> comments,
            Optional<PullPopup.ReviewThreads> threads,
            Optional<PullPopup.Viewed> viewed,
            Optional<String> sha,
            int width,
            boolean onGitHub) {
        int room = Math.max(8, width);
        List<CommitComment> all =
                comments.flatMap(PullPopup.CommitComments::comments).orElse(List.of());
        List<CommitComment> placed = new ArrayList<>();
        // The diff of one commit shows the threads started on it, at their lines as they were then
        List<ReviewThread> talks = threads.flatMap(PullPopup.ReviewThreads::threads).orElse(List.of()).stream()
                .filter(thread -> sha.isEmpty() || thread.commit().equals(sha))
                .toList();
        List<ReviewThread> talked = new ArrayList<>();
        List<PendingComment> drafts =
                threads.map(PullPopup.ReviewThreads::pending).orElse(List.of());
        List<PendingComment> drafted = new ArrayList<>();
        Talk talk = new Talk(all, placed, talks, talked, drafts, drafted, sha.isPresent());
        Layout body = patches(files, conflicts, talk, viewed.flatMap(PullPopup.Viewed::files), room, onGitHub);
        List<Row> rows = new ArrayList<>();
        Map<Integer, CommitComment> notes = new HashMap<>();
        Spoken spoken = new Spoken();
        conflicts.ifPresent(value -> conflictSummary(value, room, rows));
        about.ifPresent(value -> about(value, room, rows));
        comments.ifPresent(value -> commitComments(
                value, all.stream().filter(comment -> !placed.contains(comment)).toList(), room, rows, notes));
        threads.ifPresent(value -> reviewThreads(
                value,
                talks.stream().filter(thread -> !talked.contains(thread)).toList(),
                drafts.stream().filter(draft -> !drafted.contains(draft)).toList(),
                room,
                rows,
                spoken));
        int head = rows.size();
        List<Optional<Anchor>> anchors = new ArrayList<>();
        fill(anchors, head);
        rows.addAll(body.rows());
        anchors.addAll(body.anchors());
        Map<Integer, Integer> jumps = new HashMap<>();
        body.jumps().forEach((row, target) -> jumps.put(row + head, target + head));
        body.notes().forEach((row, comment) -> notes.put(row + head, comment));
        body.remarks().forEach((row, note) -> spoken.remarks.put(row + head, note));
        body.talks().forEach((row, thread) -> spoken.talks.put(row + head, thread));
        body.drafts().forEach((row, draft) -> spoken.drafts.put(row + head, draft));
        Map<Integer, String> paths = new HashMap<>();
        body.paths().forEach((row, path) -> paths.put(row + head, path));
        return new Layout(
                rows,
                body.fileStarts().stream().map(start -> start + head).toList(),
                anchors,
                jumps,
                notes,
                spoken.remarks,
                spoken.talks,
                spoken.drafts,
                paths);
    }

    /** What the review threads and the pending comments put on rows: which comment, thread or draft each shows. */
    private static final class Spoken {
        final Map<Integer, ReviewThread.Note> remarks = new HashMap<>();
        final Map<Integer, ReviewThread> talks = new HashMap<>();
        final Map<Integer, PendingComment> drafts = new HashMap<>();
    }

    /**
     * The index and the patches, each line comment of {@code comments} under its line; the ones placed are added to
     * {@code placed}.
     */
    /**
     * What is said on the lines of a diff, and what of it the patches placed under its line.
     *
     * @param original whether threads go at the line they started on, in the diff of one commit, rather than where
     *     their line is in the pull request's diff now
     */
    private record Talk(
            List<CommitComment> comments,
            List<CommitComment> placed,
            List<ReviewThread> threads,
            List<ReviewThread> talked,
            List<PendingComment> drafts,
            List<PendingComment> drafted,
            boolean original) {

        /** The comments, threads and pending comments on {@code at}, shown under it. */
        void under(Anchor at, int room, List<Row> rows, Map<Integer, CommitComment> notes, Spoken spoken) {
            comments.stream()
                    .filter(comment -> comment.place()
                            .filter(place -> place.path().equals(at.path()) && place.position() == at.position())
                            .isPresent())
                    .forEach(comment -> {
                        placed.add(comment);
                        comment(comment, false, room, rows, notes);
                    });
            threads.stream()
                    .filter(thread -> thread.path().equals(at.path())
                            && thread.left() == (at.side() == Side.LEFT)
                            && (original ? thread.originalLine() : thread.outdated() ? -1 : thread.line()) == at.line())
                    .forEach(thread -> {
                        talked.add(thread);
                        thread(thread, false, room, rows, spoken);
                    });
            drafts.stream()
                    .filter(draft -> draft.lines().end().path().equals(at.path())
                            && draft.lines().end().side() == at.side()
                            && draft.lines().end().line() == at.line())
                    .forEach(draft -> {
                        drafted.add(draft);
                        draft(draft, false, room, rows, spoken);
                    });
        }
    }

    private static Layout patches(
            List<FileDiff> files,
            Optional<PullPopup.Conflicts> conflicts,
            Talk talk,
            Optional<ViewedFiles> viewed,
            int room,
            boolean onGitHub) {
        List<Row> rows = new ArrayList<>();
        List<Integer> starts = new ArrayList<>();
        List<Optional<Anchor>> anchors = new ArrayList<>();
        Map<Integer, CommitComment> notes = new HashMap<>();
        Spoken spoken = new Spoken();
        Map<Integer, String> paths = new HashMap<>();
        if (files.isEmpty()) {
            rows.add(new Row("No files changed.", Kind.NOTE));
            return new Layout(rows, starts);
        }
        List<List<Integer>> indexRows = new ArrayList<>();
        for (FileDiff file : files) {
            String counts = " +" + file.additions() + " -" + file.deletions();
            String name = symbol(file.status()) + " " + file.path();
            String seen = viewed.map(read -> viewedWords(read.of(file.path()))).orElse("");
            List<Integer> mine = new ArrayList<>();
            marked(name + counts, seen, room).forEach(part -> {
                mine.add(rows.size());
                paths.put(rows.size(), file.path());
                rows.add(new Row(part, Kind.INDEX));
            });
            indexRows.add(mine);
        }
        conflicts
                .flatMap(PullPopup.Conflicts::report)
                .ifPresent(report -> report.conflicts().stream()
                        .filter(conflict -> conflict.kind() == Conflict.Kind.CONTENT)
                        .forEach(conflict ->
                                conflictSection(conflict, conflicts.get().base(), room, rows, starts)));
        for (FileDiff file : files) {
            rows.add(new Row("", Kind.CONTEXT));
            starts.add(rows.size());
            paths.put(rows.size(), file.path());
            String renamed = file.previousPath().isEmpty() ? "" : " (from " + file.previousPath() + ")";
            String header = "▌ " + file.path() + renamed + "  +" + file.additions() + " -" + file.deletions();
            marked(header, viewed.map(read -> viewedWords(read.of(file.path()))).orElse(""), room)
                    .forEach(part -> rows.add(new Row(part, Kind.FILE)));
            if (file.patch().isEmpty() || file.patch().get().isEmpty()) {
                CommentText.wrap(noPatch(file, onGitHub), "", "", room)
                        .forEach(part -> rows.add(new Row(part, Kind.NOTE)));
                continue;
            }
            Counter numbers = new Counter(file.path());
            for (String raw : TerminalText.clean(file.patch().get()).split("\n", -1)) {
                String line = raw.replace("\t", "    ");
                Kind kind = kindOf(line);
                Optional<Anchor> anchor = numbers.next(raw, kind);
                fill(anchors, rows.size());
                CommentText.split(line.isEmpty() ? " " : line, room).forEach(part -> {
                    rows.add(new Row(part, kind));
                    anchors.add(anchor);
                });
                anchor.ifPresent(at -> talk.under(at, room, rows, notes, spoken));
            }
        }
        fill(anchors, rows.size());
        // The conflict sections come first, one start each: the files' own patches are the last starts
        List<Integer> patchStarts = starts.subList(starts.size() - files.size(), starts.size());
        Map<Integer, Integer> jumps = new HashMap<>();
        for (int file = 0; file < files.size(); file++) {
            int target = patchStarts.get(file);
            indexRows.get(file).forEach(row -> jumps.put(row, target));
        }
        return new Layout(rows, starts, anchors, jumps, notes, spoken.remarks, spoken.talks, spoken.drafts, paths);
    }

    /**
     * {@code text} split to fit {@code room}, then {@code mark} whole at the end of its last row, or on a row of its
     * own when it does not fit there: the view finds it at the end of a row to colour it.
     */
    private static List<String> marked(String text, String mark, int room) {
        List<String> parts = new ArrayList<>(CommentText.split(text, room));
        if (mark.isEmpty()) {
            return parts;
        }
        String last = parts.getLast();
        if (CharWidth.of(last + mark) <= room) {
            parts.set(parts.size() - 1, last + mark);
        } else {
            parts.add(mark);
        }
        return parts;
    }

    /** After the name of a file the user marked as viewed: the view colours it apart from the name. */
    static final String VIEWED = " · ✓ viewed";

    /** After the name of a file marked as viewed that a later commit changed. */
    static final String CHANGED_SINCE = " · viewed, changed since";

    /** Whether the user marked a file as viewed, in words after its name: nothing when they did not. */
    static String viewedWords(ViewedFiles.State state) {
        return switch (state) {
            case VIEWED -> VIEWED;
            case DISMISSED -> CHANGED_SINCE;
            case UNVIEWED -> "";
        };
    }

    /** The width of the names before the facts of a commit, so the facts line up. */
    private static final int FACT_NAME = 11;

    /**
     * What GitHub says about the commit, above its files: the whole message, who wrote and committed it, its parents,
     * its signature, its checks and the pull requests that contain it.
     */
    private static void about(PullPopup.About about, int room, List<Row> rows) {
        if (about.detail().isEmpty()) {
            return;
        }
        CommitDetail detail = about.detail().get();
        CommentText.wrap(detail.headline().isEmpty() ? "(no message)" : detail.headline(), "", "", room)
                .forEach(part -> rows.add(new Row(part, Kind.HEADLINE)));
        if (!detail.body().isEmpty()) {
            rows.add(new Row("", Kind.CONTEXT));
            for (String line : detail.body().split("\n", -1)) {
                CommentText.wrap(line.replace("\t", "    "), "", "", room)
                        .forEach(part -> rows.add(new Row(part, Kind.MESSAGE)));
            }
        }
        rows.add(new Row("", Kind.CONTEXT));
        fact("Commit", detail.sha(), Kind.FACT, room, rows);
        fact("Author", person(detail.author()), Kind.FACT, room, rows);
        if (detail.committedByAnother()) {
            fact("Committer", person(detail.committer()), Kind.FACT, room, rows);
        }
        detail.coAuthors().forEach(person -> fact("Co-author", person.words(), Kind.FACT, room, rows));
        fact(
                detail.parents().size() == 1 ? "Parent" : "Parents",
                detail.parents().isEmpty()
                        ? "none: the first commit"
                        : String.join(
                                " ",
                                detail.parents().stream()
                                        .map(parent -> parent.length() > 7 ? parent.substring(0, 7) : parent)
                                        .toList()),
                Kind.FACT,
                room,
                rows);
        detail.signature()
                .ifPresent(signature -> fact(
                        "Signature",
                        switch (signature.state()) {
                                    case VERIFIED -> "✓ ";
                                    case UNVERIFIED -> "! ";
                                    case UNSIGNED -> "· ";
                                }
                                + signature.describe(),
                        switch (signature.state()) {
                            case VERIFIED -> Kind.PASSED;
                            case UNVERIFIED -> Kind.PENDING;
                            case UNSIGNED -> Kind.FACT;
                        },
                        room,
                        rows));
        if (about.checks().isEmpty()) {
            fact("Checks", "⋯ Reading the checks and the pull requests", Kind.NOTE, room, rows);
        } else {
            checks(about.checks().get(), room, rows);
        }
        rows.add(new Row("", Kind.CONTEXT));
    }

    /** The checks of the commit, worst first, then the pull requests that contain it. */
    private static void checks(CommitChecks read, int room, List<Row> rows) {
        List<Check> items = read.checks().items();
        if (items.isEmpty()) {
            fact(
                    "Checks",
                    read.checks()
                            .failure()
                            .map(message -> "Cannot read them: " + message)
                            .orElse("none"),
                    read.checks().failure().isPresent() ? Kind.NOTE : Kind.FACT,
                    room,
                    rows);
        } else {
            // The count of the commit lists, by the same rule: the list and the commit view never disagree
            CheckRollup rollup = CheckRollup.of(items);
            fact(
                    "Checks",
                    AppView.rollupSymbol(rollup.state()) + " " + rollup.count() + " passed",
                    switch (rollup.state()) {
                        case SUCCESS -> Kind.PASSED;
                        case FAILURE -> Kind.FAILED;
                        case PENDING -> Kind.PENDING;
                    },
                    room,
                    rows);
            String name = "";
            for (Check check : items) {
                String state = check.state().isBlank() ? "" : " · " + check.state();
                fact(
                        name,
                        checkSymbol(check.outcome()) + " " + check.name() + state,
                        checkKind(check.outcome()),
                        room,
                        rows);
                name = "";
            }
            read.checks()
                    .failure()
                    .ifPresent(message -> fact("", "Cannot read them all: " + message, Kind.NOTE, room, rows));
        }
        if (read.pulls().isEmpty()) {
            fact(
                    "Pulls",
                    read.pullsFailure()
                            .map(message -> "Cannot read them: " + message)
                            .orElse("none"),
                    read.pullsFailure().isPresent() ? Kind.NOTE : Kind.FACT,
                    room,
                    rows);
            return;
        }
        String name = "Pulls";
        for (CommitChecks.Pull pull : read.pulls()) {
            String state = switch (pull.state()) {
                case OPEN -> "open";
                case CLOSED -> "closed";
                case MERGED -> "merged";
            };
            fact(name, "#" + pull.number() + " " + pull.title() + " · " + state, Kind.FACT, room, rows);
            name = "";
        }
    }

    /**
     * A fact under its name, the wrapped lines lined up after the names. A state's kind stays on the first line only,
     * the one that starts with its symbol.
     */
    private static void fact(String name, String text, Kind kind, int room, List<Row> rows) {
        int width = Math.min(FACT_NAME, Math.max(0, room / 3));
        String first = name.isEmpty() ? " ".repeat(width) : padded(name, width);
        List<String> parts = CommentText.wrap(text, first, " ".repeat(width), room);
        for (int index = 0; index < parts.size(); index++) {
            boolean state = kind == Kind.PASSED || kind == Kind.PENDING || kind == Kind.FAILED;
            rows.add(new Row(parts.get(index), index > 0 && state ? Kind.FACT : kind, width));
        }
    }

    private static String padded(String name, int width) {
        String cut = name.length() >= width ? name.substring(0, Math.max(0, width - 1)) : name;
        return cut + " ".repeat(width - cut.length());
    }

    /** A person on the commit, with the day and the time they wrote or committed it, as GitHub says. */
    private static String person(CommitDetail.Person person) {
        if (Instant.EPOCH.equals(person.at())) {
            return person.words();
        }
        return person.words() + " · " + WHEN.format(person.at().atZone(ZoneOffset.UTC));
    }

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'");

    private static String checkSymbol(Check.Outcome outcome) {
        return switch (outcome) {
            case FAILING -> "✗";
            case PENDING -> "⋯";
            case PASSING -> "✓";
            case NEUTRAL -> "–";
        };
    }

    private static Kind checkKind(Check.Outcome outcome) {
        return switch (outcome) {
            case FAILING -> Kind.FAILED;
            case PENDING -> Kind.PENDING;
            case PASSING -> Kind.PASSED;
            case NEUTRAL -> Kind.FACT;
        };
    }

    /**
     * The comments of the commit that are on no line shown: on the whole commit, or on a line out of the patches; or
     * why there are none yet.
     */
    private static void commitComments(
            PullPopup.CommitComments comments,
            List<CommitComment> unplaced,
            int room,
            List<Row> rows,
            Map<Integer, CommitComment> notes) {
        int before = rows.size();
        if (comments.comments().isEmpty() && comments.failure().isEmpty()) {
            note("⋯ Reading the commit's comments", room, rows);
        }
        comments.failure().ifPresent(message -> note("Cannot read the commit's comments: " + message, room, rows));
        if (!unplaced.isEmpty()) {
            String count = unplaced.size() == 1 ? "1 comment" : unplaced.size() + " comments";
            CommentText.split("▌ " + count + " on the commit", room)
                    .forEach(part -> rows.add(new Row(part, Kind.FILE)));
            unplaced.forEach(comment -> comment(comment, true, room, rows, notes));
        }
        if (rows.size() > before) {
            rows.add(new Row("", Kind.CONTEXT));
        }
    }

    /**
     * One comment: who wrote it and on which day, then its text as written, each line marked so it never reads as code.
     *
     * @param where whether to name the line it is on: a line comment shown with the comments on the whole commit
     */
    private static void comment(
            CommitComment comment, boolean where, int room, List<Row> rows, Map<Integer, CommitComment> notes) {
        int first = rows.size();
        String day = comment.createdAt().atZone(ZoneOffset.UTC).toLocalDate().toString();
        String on = where
                ? comment.place()
                        .map(place -> " · on " + place.path() + (place.line() > 0 ? " line " + place.line() : ""))
                        .orElse("")
                : "";
        String author = comment.author().isBlank() ? "ghost" : comment.author();
        CommentText.split("  ● " + author + " · " + day + on, room)
                .forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD)));
        String body = comment.body().replace("\r", "").strip();
        for (String line : (body.isEmpty() ? "(no text)" : body).split("\n", -1)) {
            CommentText.wrap(line.replace("\t", "    "), "  │ ", "  │ ", room)
                    .forEach(part -> rows.add(new Row(part, Kind.COMMENT)));
        }
        for (int row = first; row < rows.size(); row++) {
            notes.put(row, comment);
        }
    }

    /**
     * The review threads that are on no line shown: outdated ones, or ones on a line out of the patches; or why GitHub
     * did not give them. Nothing while they are read, so that the lines do not move twice.
     */
    private static void reviewThreads(
            PullPopup.ReviewThreads threads,
            List<ReviewThread> unplaced,
            List<PendingComment> undrafted,
            int room,
            List<Row> rows,
            Spoken spoken) {
        int before = rows.size();
        threads.failure().ifPresent(message -> note("Cannot read the review threads: " + message, room, rows));
        if (!unplaced.isEmpty()) {
            String count = unplaced.size() == 1 ? "1 thread" : unplaced.size() + " threads";
            CommentText.split("▌ " + count + " on lines not shown", room)
                    .forEach(part -> rows.add(new Row(part, Kind.FILE)));
            unplaced.forEach(thread -> thread(thread, true, room, rows, spoken));
        }
        if (!undrafted.isEmpty()) {
            String count = undrafted.size() == 1 ? "1 comment" : undrafted.size() + " comments";
            CommentText.split("▌ " + count + " of your review on lines not shown", room)
                    .forEach(part -> rows.add(new Row(part, Kind.FILE)));
            undrafted.forEach(draft -> draft(draft, true, room, rows, spoken));
        }
        if (rows.size() > before) {
            rows.add(new Row("", Kind.CONTEXT));
        }
    }

    /**
     * One review thread: its first comment under who wrote it, the lines it is on and whether it is resolved or
     * outdated, then each reply.
     *
     * @param where whether to name its file and line: a thread shown above the files
     */
    private static void thread(ReviewThread thread, boolean where, int room, List<Row> rows, Spoken spoken) {
        int top = rows.size();
        String lines = thread.startLine() > 0 && thread.startLine() != thread.line()
                ? " · lines " + thread.startLine() + "–" + thread.line()
                : "";
        String state = (thread.resolved() ? " · resolved" : "") + (thread.outdated() ? " · outdated" : "");
        int line = thread.line() > 0 ? thread.line() : thread.originalLine();
        Optional<String> on = where
                ? Optional.of(
                        "    on " + thread.path() + (line > 0 ? (thread.left() ? " old line " : " line ") + line : ""))
                : Optional.empty();
        if (thread.comments().isEmpty()) {
            CommentText.split("  ● (no comment)" + lines + state, room)
                    .forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD)));
            on.ifPresent(text ->
                    CommentText.split(text, room).forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD))));
            for (int row = top; row < rows.size(); row++) {
                spoken.talks.put(row, thread);
            }
            return;
        }
        for (int index = 0; index < thread.comments().size(); index++) {
            ReviewThread.Note note = thread.comments().get(index);
            boolean first = index == 0;
            int start = rows.size();
            noteRows(
                    first ? "  ● " : "  ↳ ",
                    note.author(),
                    note.createdAt(),
                    first ? lines + state : "",
                    first ? on : Optional.empty(),
                    note.body(),
                    room,
                    rows);
            for (int row = start; row < rows.size(); row++) {
                spoken.remarks.put(row, note);
                spoken.talks.put(row, thread);
            }
        }
    }

    /**
     * One comment of the user's review, not sent yet: marked pending, with the lines it is on, then its text.
     *
     * @param where whether to name its file: a comment shown above the files
     */
    private static void draft(PendingComment draft, boolean where, int room, List<Row> rows, Spoken spoken) {
        int start = rows.size();
        Lines lines = draft.lines();
        String range = lines.single()
                ? ""
                : " · lines " + lines.start().line() + "–" + lines.end().line();
        CommentText.split("  ◌ your review · pending" + range, room)
                .forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD)));
        if (where) {
            CommentText.split("    on " + lines.end().path() + " " + lines.end().words(), room)
                    .forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD)));
        }
        String body = draft.body().replace("\r", "").strip();
        for (String line : (body.isEmpty() ? "(no text)" : body).split("\n", -1)) {
            CommentText.wrap(line.replace("\t", "    "), "  │ ", "  │ ", room)
                    .forEach(part -> rows.add(new Row(part, Kind.COMMENT)));
        }
        for (int row = start; row < rows.size(); row++) {
            spoken.drafts.put(row, draft);
        }
    }

    /**
     * One comment's rows: who wrote it, on which day and {@code tail}, then where it is when {@code on} says, then its
     * text, each line marked.
     */
    private static void noteRows(
            String head,
            String author,
            Instant at,
            String tail,
            Optional<String> on,
            String text,
            int room,
            List<Row> rows) {
        String day = at.atZone(ZoneOffset.UTC).toLocalDate().toString();
        CommentText.split(head + (author.isBlank() ? "ghost" : author) + " · " + day + tail, room)
                .forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD)));
        on.ifPresent(where ->
                CommentText.split(where, room).forEach(part -> rows.add(new Row(part, Kind.COMMENT_HEAD))));
        String body = text.replace("\r", "").strip();
        for (String line : (body.isEmpty() ? "(no text)" : body).split("\n", -1)) {
            CommentText.wrap(line.replace("\t", "    "), "  │ ", "  │ ", room)
                    .forEach(part -> rows.add(new Row(part, Kind.COMMENT)));
        }
    }

    /** Pads the anchors with empty ones up to {@code size}: the rows that show no line of a patch. */
    private static void fill(List<Optional<Anchor>> anchors, int size) {
        while (anchors.size() < size) {
            anchors.add(Optional.empty());
        }
    }

    private static final Pattern HUNK_HEADER = Pattern.compile("^@@ -(\\d+)(?:,\\d+)? \\+(\\d+)(?:,\\d+)? @@");

    /** Counts the lines of one file's patch as it is read: their numbers on each side, and their position. */
    private static final class Counter {

        private final String path;
        private int position = -1;
        private int hunk = -1;
        private int left;
        private int right;

        Counter(String path) {
            this.path = path;
        }

        /** The anchor of the next line of the patch, empty for a header, a note, or a line before any header. */
        Optional<Anchor> next(String raw, Kind kind) {
            if (kind == Kind.HUNK) {
                Matcher header = HUNK_HEADER.matcher(raw);
                if (position >= 0) {
                    position++;
                } else {
                    position = 0;
                }
                if (header.find()) {
                    hunk++;
                    left = Integer.parseInt(header.group(1));
                    right = Integer.parseInt(header.group(2));
                }
                return Optional.empty();
            }
            if (position < 0 || hunk < 0 || raw.isEmpty()) {
                return Optional.empty();
            }
            position++;
            return switch (kind) {
                case REMOVED -> Optional.of(new Anchor(path, Side.LEFT, left++, position, hunk));
                case ADDED -> Optional.of(new Anchor(path, Side.RIGHT, right++, position, hunk));
                case CONTEXT -> {
                    left++;
                    yield Optional.of(new Anchor(path, Side.RIGHT, right++, position, hunk));
                }
                default -> Optional.empty();
            };
        }
    }

    /** The hex SHA-256 of {@code text}, which GitHub uses to name a file on its diff pages. */
    static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("Every Java runtime has SHA-256", impossible);
        }
    }

    /** Which files conflict with the base branch, above the index, or why that is not known yet. */
    private static void conflictSummary(PullPopup.Conflicts conflicts, int room, List<Row> rows) {
        String base = conflicts.base();
        if (conflicts.failure().isPresent()) {
            note(
                    "Cannot tell which files conflict with " + base + ": "
                            + conflicts.failure().get(),
                    room,
                    rows);
        } else if (conflicts.report().isEmpty()) {
            note("⋯ Finding the files that conflict with " + base, room, rows);
        } else {
            MergeConflicts.Report report = conflicts.report().get();
            List<Conflict> found = report.conflicts();
            if (found.isEmpty()) {
                note(
                        "GitHub says this pull request conflicts with " + base + ", but no file changed on both"
                                + " sides conflicts line by line: a renamed or moved file may.",
                        room,
                        rows);
            } else {
                String files = found.size() == 1 ? "1 file" : found.size() + " files";
                CommentText.split("✗ Conflicts with " + base + ": " + files, room)
                        .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
                for (Conflict conflict : found) {
                    CommentText.split("  ✗ " + conflict.path() + "  " + why(conflict, base), room)
                            .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
                }
            }
            if (report.unchecked() > 0) {
                note(
                        report.unchecked() + " more " + (report.unchecked() == 1 ? "file" : "files")
                                + " changed on both sides not checked.",
                        room,
                        rows);
            }
            if (!conflicts.complete()) {
                note(
                        base + " changed more files than GitHub lists in a comparison: some conflicts may be"
                                + " missing.",
                        room,
                        rows);
            }
        }
        rows.add(new Row("", Kind.CONTEXT));
    }

    private static String why(Conflict conflict, String base) {
        return switch (conflict.kind()) {
            case CONTENT ->
                conflict.hunks().size() == 1 ? "1 conflict" : conflict.hunks().size() + " conflicts";
            case DELETED_BY_OURS -> "deleted here, changed on " + base;
            case DELETED_BY_THEIRS -> "changed here, deleted on " + base;
            case BINARY -> "binary, changed on both sides";
        };
    }

    /**
     * Each conflicting region of a file as git writes it in a merge with {@code --diff3}: the pull request's lines, the
     * merge base's, then the base branch's, between markers that read without colour.
     */
    private static void conflictSection(
            Conflict conflict, String base, int room, List<Row> rows, List<Integer> starts) {
        rows.add(new Row("", Kind.CONTEXT));
        starts.add(rows.size());
        CommentText.split("▌ ✗ " + conflict.path() + "  " + why(conflict, base) + " with " + base, room)
                .forEach(part -> rows.add(new Row(part, Kind.CONFLICT)));
        List<Conflict.Hunk> hunks = conflict.hunks();
        for (int index = 0; index < hunks.size(); index++) {
            Conflict.Hunk hunk = hunks.get(index);
            code("@@ conflict " + (index + 1) + " of " + hunks.size(), Kind.HUNK, room, rows);
            hunk.before().forEach(line -> code(" " + line, Kind.CONTEXT, room, rows));
            code("<<<<<<< this pull request", Kind.HUNK, room, rows);
            hunk.ours().forEach(line -> code(" " + line, Kind.OURS, room, rows));
            code("||||||| merge base", Kind.HUNK, room, rows);
            hunk.base().forEach(line -> code(" " + line, Kind.BASE, room, rows));
            code("=======", Kind.HUNK, room, rows);
            hunk.theirs().forEach(line -> code(" " + line, Kind.THEIRS, room, rows));
            code(">>>>>>> " + base, Kind.HUNK, room, rows);
            hunk.after().forEach(line -> code(" " + line, Kind.CONTEXT, room, rows));
        }
    }

    private static void code(String line, Kind kind, int room, List<Row> rows) {
        String text = line.replace("\t", "    ");
        CommentText.split(text.isEmpty() ? " " : text, room).forEach(part -> rows.add(new Row(part, kind)));
    }

    private static void note(String text, int room, List<Row> rows) {
        CommentText.wrap(text, "", "", room).forEach(part -> rows.add(new Row(part, Kind.NOTE)));
    }

    private static Kind kindOf(String line) {
        if (line.startsWith("@@")) {
            return Kind.HUNK;
        }
        if (line.startsWith("+")) {
            return Kind.ADDED;
        }
        if (line.startsWith("-")) {
            return Kind.REMOVED;
        }
        return line.startsWith("\\") ? Kind.NOTE : Kind.CONTEXT;
    }

    private static String noPatch(FileDiff file, boolean onGitHub) {
        if ("renamed".equals(file.status()) && file.additions() == 0 && file.deletions() == 0) {
            return "Renamed without changes.";
        }
        String text = "No text diff: a binary file, or too large to show here.";
        return onGitHub ? text + " Press o to see it on GitHub." : text;
    }

    /** One letter per status, as git shows it, so the index reads without colour. */
    static String symbol(String status) {
        return switch (status) {
            case "added" -> "A";
            case "removed" -> "D";
            case "renamed" -> "R";
            case "copied" -> "C";
            case "unchanged" -> " ";
            default -> "M";
        };
    }
}
