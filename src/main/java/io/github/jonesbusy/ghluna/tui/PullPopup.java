package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.MergeConflicts;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchSource;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CheckRollup;
import io.github.jonesbusy.ghluna.github.Comment;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CommitChecks;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.CommitDetail;
import io.github.jonesbusy.ghluna.github.CopilotEffort;
import io.github.jonesbusy.ghluna.github.FileDiff;
import io.github.jonesbusy.ghluna.github.HideReason;
import io.github.jonesbusy.ghluna.github.IssueClient.TransferTarget;
import io.github.jonesbusy.ghluna.github.LabelClient;
import io.github.jonesbusy.ghluna.github.Linked;
import io.github.jonesbusy.ghluna.github.LinkedBranch;
import io.github.jonesbusy.ghluna.github.LockReason;
import io.github.jonesbusy.ghluna.github.MergeMethod;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.Reaction;
import io.github.jonesbusy.ghluna.github.Reactions;
import io.github.jonesbusy.ghluna.github.ReviewEvent;
import io.github.jonesbusy.ghluna.github.ReviewThread;
import io.github.jonesbusy.ghluna.github.UpdateMethod;
import io.github.jonesbusy.ghluna.github.ViewedFiles;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * A popup over the pull request or issue screen: the title editor, the description editor, the comment composer, the
 * label picker, the diff, the commits, the merge popup, the comment popup, the reaction popup, the Copilot popup, the update popup, the base popup, the lock popup, the checks popup,
 * the branch popup or the linked items.
 * One at a time.
 */
public sealed interface PullPopup {
    /** Only a listed destination can be proposed. Keep the filtered rows across redraws and cursor moves. */
    record Transfer(
            long requestId,
            Optional<List<TransferTarget>> targets,
            Optional<String> failure,
            String filter,
            List<TransferTarget> shown,
            int cursor)
            implements PullPopup {
        static Transfer loading(long id) {
            return new Transfer(id, Optional.empty(), Optional.empty(), "", List.of(), 0);
        }

        Transfer loaded(List<TransferTarget> rows, Optional<String> error) {
            return new Transfer(requestId, Optional.of(List.copyOf(rows)), error, "", List.of(), 0).withFilter(filter);
        }

        Transfer moved(int delta) {
            return new Transfer(requestId, targets, failure, filter, shown, Clamp.index(cursor + delta, shown.size()));
        }

        Transfer withFilter(String value) {
            String query = value.toLowerCase(Locale.ROOT);
            List<TransferTarget> all = targets.orElse(List.of());
            List<TransferTarget> matches = query.isEmpty()
                    ? all
                    : all.stream()
                            .filter(target -> {
                                RepoRef repo = target.repo();
                                String name = query.contains("/") ? repo.fullName() : repo.name();
                                return name.toLowerCase(Locale.ROOT).contains(query);
                            })
                            .toList();
            return new Transfer(requestId, targets, failure, value, matches, 0);
        }

        @Override
        public Optional<PullChange> change() {
            return shown.isEmpty() ? Optional.empty() : Optional.of(new PullChange.Transfer(shown.get(cursor)));
        }
    }

    /** The change the popup holds: what a confirmed proposal writes. A popup that only reads has none. */
    default Optional<PullChange> change() {
        return Optional.empty();
    }

    /** The popup a comment or a review is written over, however many are stacked, or {@code popup} itself. */
    static PullPopup behind(PullPopup popup) {
        return switch (popup) {
            case ReviewCompose compose -> behind(compose.back());
            case Review review
            when review.back().isPresent() -> behind(review.back().get());
            default -> popup;
        };
    }

    /** {@code popup} with {@code change} made to {@link #behind} it: the same object when it changes nothing. */
    static PullPopup behind(PullPopup popup, UnaryOperator<PullPopup> change) {
        return switch (popup) {
            case ReviewCompose compose -> {
                PullPopup back = behind(compose.back(), change);
                yield back == compose.back() ? compose : compose.withBack(back);
            }
            case Review review
            when review.back().isPresent() -> {
                PullPopup back = behind(review.back().get(), change);
                yield back == review.back().get() ? review : review.withBack(back);
            }
            default -> change.apply(popup);
        };
    }

    /**
     * The title being edited. {@code cursor} is a char index that never splits a code point.
     *
     * @param original the title GitHub has, which Enter compares the edit with
     */
    record Title(String original, String text, int cursor) implements PullPopup {

        public Title {
            cursor = Math.min(Math.max(cursor, 0), text.length());
            if (cursor > 0 && cursor < text.length() && Character.isLowSurrogate(text.charAt(cursor))) {
                cursor--;
            }
        }

        static Title of(String title) {
            return new Title(title, title, title.length());
        }

        Title typed(String value) {
            return new Title(
                    original, text.substring(0, cursor) + value + text.substring(cursor), cursor + value.length());
        }

        Title backspace() {
            if (cursor == 0) {
                return this;
            }
            int start = text.offsetByCodePoints(cursor, -1);
            return new Title(original, text.substring(0, start) + text.substring(cursor), start);
        }

        Title delete() {
            if (cursor == text.length()) {
                return this;
            }
            int end = text.offsetByCodePoints(cursor, 1);
            return new Title(original, text.substring(0, cursor) + text.substring(end), cursor);
        }

        Title left() {
            return cursor == 0 ? this : new Title(original, text, text.offsetByCodePoints(cursor, -1));
        }

        Title right() {
            return cursor == text.length() ? this : new Title(original, text, text.offsetByCodePoints(cursor, 1));
        }

        Title home() {
            return new Title(original, text, 0);
        }

        Title end() {
            return new Title(original, text, text.length());
        }

        /** The new title, or empty when there is nothing to write: blank, or the same as GitHub's. */
        @Override
        public Optional<PullChange> change() {
            String title = text.strip();
            return title.isEmpty() || title.equals(original.strip())
                    ? Optional.empty()
                    : Optional.of(new PullChange.Title(title));
        }
    }

    /**
     * The description being edited, or one of the user's own comments.
     *
     * @param original the text GitHub has, which Ctrl+S compares the edit with
     * @param discarding whether Esc was pressed once with unsaved edits: a second Esc drops them
     * @param comment the comment being edited; empty for the description
     * @param completion the mentions and references offered as they are typed
     */
    record Body(String original, TextEdit edit, boolean discarding, Optional<Comment> comment, Completion completion)
            implements PullPopup, Completing {

        Body(String original, TextEdit edit, boolean discarding, Optional<Comment> comment) {
            this(original, edit, discarding, comment, Completion.NONE);
        }

        static Body of(String description) {
            return new Body(description, TextEdit.of(description), false, Optional.empty());
        }

        /** The editor of the user's own {@code comment}, filled with its text. */
        static Body editing(Comment comment) {
            return new Body(comment.body(), TextEdit.of(comment.body()), false, Optional.of(comment));
        }

        /**
         * Whether {@code comment} can be edited by the signed-in {@code login}: their own, known to GitHub by its REST
         * id. A review's text has none: GitHub edits it as a review.
         */
        static boolean editable(Comment comment, Optional<String> login) {
            return comment.id() > 0
                    && login.filter(comment.author()::equalsIgnoreCase).isPresent();
        }

        public boolean changed() {
            return !edit.text().equals(TextEdit.normalised(original));
        }

        Body with(TextEdit value) {
            return new Body(original, value, false, comment, completion.edited());
        }

        Body askingToDiscard() {
            return new Body(original, edit, true, comment, completion);
        }

        @Override
        public Body withCompletion(Completion value) {
            return new Body(original, edit, discarding, comment, value);
        }

        @Override
        public Optional<TextEdit> completing() {
            return Optional.of(edit);
        }

        @Override
        public Body completed(TextEdit text, Completion value) {
            return new Body(original, text, false, comment, value);
        }

        /** What Ctrl+S proposes: the comment's new text, or the description's. */
        PullOperation operation() {
            return comment.isPresent() ? PullOperation.EDIT_COMMENT : PullOperation.EDIT_BODY;
        }

        /**
         * The new text, or empty when it is what GitHub has. An empty description removes it; a comment cannot be
         * blank.
         */
        @Override
        public Optional<PullChange> change() {
            if (!changed()) {
                return Optional.empty();
            }
            return comment.<Optional<PullChange>>map(target -> edit.text().isBlank()
                            ? Optional.empty()
                            : Optional.of(new PullChange.EditComment(
                                    target.id(), target.inline(), target.author(), edit.text())))
                    .orElseGet(() -> Optional.of(new PullChange.Body(edit.text())));
        }
    }

    /**
     * A new comment being written, or a reply that starts with the quoted comment and a mention of its author.
     *
     * @param replyTo the author of the comment it replies to
     * @param start the text the composer opened with, which Esc and Ctrl+S compare the edit with
     * @param discarding whether Esc was pressed once with unsent text: a second Esc drops it
     * @param preview the first row of the laid-out comment on view while Ctrl+P shows it, or empty for the source
     * @param completion the mentions and references offered as they are typed
     * @param followUpScroll the first row in the Copilot cloud confirmation, empty for ordinary comments
     */
    record Compose(
            Optional<String> replyTo,
            String start,
            TextEdit edit,
            boolean discarding,
            OptionalInt preview,
            Completion completion,
            OptionalInt followUpScroll)
            implements PullPopup, Completing {

        Compose(Optional<String> replyTo, String start, TextEdit edit, boolean discarding, OptionalInt preview) {
            this(replyTo, start, edit, discarding, preview, Completion.NONE, OptionalInt.empty());
        }

        /** A reply quotes this many lines at most, so a long comment does not bury the answer. */
        static final int QUOTED_LINES = 8;

        private static final String MENTION = "@copilot ";

        boolean followUp() {
            return followUpScroll.isPresent();
        }

        Compose scrolledTo(int row) {
            return new Compose(replyTo, start, edit, discarding, preview, completion, OptionalInt.of(row));
        }

        static Compose forCopilot() {
            return new Compose(
                    Optional.empty(),
                    MENTION,
                    TextEdit.of("").typed(MENTION),
                    false,
                    OptionalInt.empty(),
                    Completion.NONE,
                    OptionalInt.of(0));
        }

        static Compose blank() {
            return new Compose(Optional.empty(), "", TextEdit.of(""), false, OptionalInt.empty());
        }

        /** A reply to {@code comment}, the cursor after the mention. The signed-in {@code login} is never mentioned. */
        static Compose replyingTo(Comment comment, Optional<String> login) {
            String start = reply(comment, login);
            List<String> lines = List.of(start.split("\n", -1));
            TextEdit edit =
                    new TextEdit(lines, lines.size() - 1, lines.getLast().length());
            return new Compose(Optional.of(comment.author()), start, edit, false, OptionalInt.empty());
        }

        /**
         * The start of a reply: the comment quoted as Markdown, without its hidden HTML comments, then a mention of its
         * author. A bot, a deleted account and the user are not mentioned.
         */
        static String reply(Comment comment, Optional<String> login) {
            String body = comment.body().replaceAll("(?s)<!--.*?-->", "").strip();
            List<String> lines = body.isEmpty() ? List.of() : List.of(body.split("\\R", -1));
            List<String> quoted = new ArrayList<>();
            for (String line : lines.subList(0, Math.min(lines.size(), QUOTED_LINES))) {
                quoted.add(line.isBlank() ? ">" : "> " + line.stripTrailing());
            }
            if (lines.size() > QUOTED_LINES) {
                quoted.add("> …");
            }
            String author = comment.author();
            boolean mention = !author.isBlank()
                    && !author.endsWith("[bot]")
                    && !author.equalsIgnoreCase("ghost")
                    && login.filter(author::equalsIgnoreCase).isEmpty();
            String answer = mention ? "@" + author + " " : "";
            return quoted.isEmpty() ? answer : String.join("\n", quoted) + "\n\n" + answer;
        }

        public boolean changed() {
            return !edit.text().equals(start);
        }

        /** An edit of the text, which shows the source again. */
        Compose with(TextEdit value) {
            return new Compose(replyTo, start, value, false, OptionalInt.empty(), completion.edited(), followUpScroll);
        }

        Compose askingToDiscard() {
            return new Compose(replyTo, start, edit, true, preview, completion, followUpScroll);
        }

        @Override
        public Compose withCompletion(Completion value) {
            return new Compose(replyTo, start, edit, discarding, preview, value, followUpScroll);
        }

        /** The source, not the preview: nothing is typed there. */
        @Override
        public Optional<TextEdit> completing() {
            return previewing() ? Optional.empty() : Optional.of(edit);
        }

        @Override
        public Compose completed(TextEdit text, Completion value) {
            return new Compose(replyTo, start, text, false, OptionalInt.empty(), value, followUpScroll);
        }

        /** Whether the laid-out comment is on view instead of its Markdown source. */
        boolean previewing() {
            return preview.isPresent();
        }

        /** Ctrl+P: the laid-out comment from its top, or the source again. */
        Compose previewToggled() {
            return new Compose(
                    replyTo,
                    start,
                    edit,
                    false,
                    previewing() ? OptionalInt.empty() : OptionalInt.of(0),
                    completion,
                    followUpScroll);
        }

        /** The preview scrolled to {@code row}, kept between its top and {@code last}. */
        Compose previewAt(int row, int last) {
            return new Compose(
                    replyTo, start, edit, false, OptionalInt.of(Clamp.to(row, last)), completion, followUpScroll);
        }

        /**
         * The comment to post, without blank lines around it, or empty when there is nothing to post: blank, or a reply
         * left as it opened.
         */
        @Override
        public Optional<PullChange> change() {
            String text = edit.text().replaceFirst("^(\\h*\\n)+", "").stripTrailing();
            if (followUp() && !(text.startsWith(MENTION) || text.startsWith("@copilot\n"))) {
                return Optional.empty();
            }
            return text.isBlank() || !changed()
                    ? Optional.empty()
                    : Optional.of(new PullChange.Comment(text, replyTo, followUp()));
        }

        /** Why {@link #change()} is empty, in words. */
        String nothingToPost() {
            if (followUp()) {
                return "Start with @copilot followed by the changes you want";
            }
            return replyTo.isPresent() && !edit.text().isBlank()
                    ? "Write your reply below the quote"
                    : "The comment is empty";
        }
    }

    /**
     * The label picker, or the assignee picker. The repository's labels, or the users it lets be assigned, arrive after
     * it opens; the item's own come first in the choice. In the label picker, {@code /} types a name that filters the
     * labels, and offers to create it in the repository when no label has it; Delete offers to delete the label under
     * the cursor from the repository.
     *
     * @param picking what is ticked: labels or assignees
     * @param requestId id of the read: an answer with another id is dropped
     * @param current what GitHub has on the item
     * @param available every name to choose from, empty while GitHub is asked
     * @param chosen the names ticked now
     * @param colors GitHub's colour of each label; empty for assignees
     * @param filter the name typed: only the names that contain it are shown
     * @param typing whether the keys type the filter
     * @param proposed a label to create or delete in the repository, waiting for Enter in the confirmation
     * @param running the id of the creation or deletion GitHub is making
     * @param note GitHub's answer to the last creation or deletion
     */
    record Labels(
            Picking picking,
            long requestId,
            List<String> current,
            Optional<List<String>> available,
            Set<String> chosen,
            int cursor,
            Optional<String> failure,
            Map<String, Integer> colors,
            String filter,
            boolean typing,
            Optional<RepoLabel> proposed,
            Optional<Long> running,
            Optional<AppState.OpenRepo.Note> note,
            LoginLookup lookup)
            implements PullPopup {

        /**
         * A label to create in the repository, or to delete from it with {@code create} false. A deletion counts the
         * items that lose the label first: {@code counting} is that read, {@code uses} its answer.
         */
        public record RepoLabel(
                String name, boolean create, Optional<Long> counting, Optional<LabelClient.LabelUses> uses) {

            static RepoLabel creation(String name) {
                return new RepoLabel(name, true, Optional.empty(), Optional.empty());
            }

            static RepoLabel deletion(String name, long counting) {
                return new RepoLabel(name, false, Optional.of(counting), Optional.empty());
            }

            RepoLabel counted(LabelClient.LabelUses value) {
                return new RepoLabel(name, create, Optional.empty(), Optional.of(value));
            }

            /** The count could not be read: the deletion can still be confirmed, without it. */
            RepoLabel uncounted() {
                return new RepoLabel(name, create, Optional.empty(), Optional.empty());
            }
        }

        record LoginLookup(String author, long id, boolean checking) {}

        public Labels {
            colors = Map.copyOf(colors);
            current = List.copyOf(current);
            available = available.map(List::copyOf);
            chosen = Set.copyOf(chosen);
        }

        Labels(
                Picking picking,
                long requestId,
                List<String> current,
                Optional<List<String>> available,
                Set<String> chosen,
                int cursor,
                Optional<String> failure,
                Map<String, Integer> colors) {
            this(
                    picking,
                    requestId,
                    current,
                    available,
                    chosen,
                    cursor,
                    failure,
                    colors,
                    "",
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    new LoginLookup("", 0, false));
        }

        static Labels loading(long requestId, List<String> current) {
            return loading(Picking.LABELS, requestId, current);
        }

        static Labels loading(Picking picking, long requestId, List<String> current) {
            return new Labels(
                    picking, requestId, current, Optional.empty(), Set.copyOf(current), 0, Optional.empty(), Map.of());
        }

        private Labels with(
                Optional<List<String>> available,
                Set<String> chosen,
                int cursor,
                Map<String, Integer> colors,
                String filter,
                boolean typing,
                Optional<RepoLabel> proposed,
                Optional<Long> running,
                Optional<AppState.OpenRepo.Note> note) {
            return new Labels(
                    picking,
                    requestId,
                    current,
                    available,
                    chosen,
                    cursor,
                    failure,
                    colors,
                    filter,
                    typing,
                    proposed,
                    running,
                    note,
                    filter.equals(this.filter) ? lookup : new LoginLookup(lookup.author(), 0, false));
        }

        private static List<String> sorted(Set<String> names) {
            Set<String> order = new TreeSet<>(String.CASE_INSENSITIVE_ORDER.thenComparing(Comparator.naturalOrder()));
            order.addAll(names);
            return new ArrayList<>(order);
        }

        /** The repository's names with GitHub's colour of each label. */
        Labels withAvailable(List<String> repository, Map<String, Integer> value) {
            Set<String> names = new LinkedHashSet<>(repository);
            names.addAll(current);
            names.removeIf(name -> !picking.editable(name));
            return new Labels(
                    picking,
                    requestId,
                    current,
                    Optional.of(sorted(names)),
                    chosen,
                    0,
                    Optional.empty(),
                    value,
                    filter,
                    typing,
                    proposed,
                    running,
                    note,
                    lookup);
        }

        Labels withFailure(String message) {
            return new Labels(
                    picking,
                    requestId,
                    current,
                    available,
                    chosen,
                    cursor,
                    Optional.of(message),
                    colors,
                    filter,
                    typing,
                    proposed,
                    running,
                    note,
                    lookup);
        }

        /** Whether the repository's labels can be created and deleted here: only in the label picker, once read. */
        boolean editsRepository() {
            return picking == Picking.LABELS && available.isPresent();
        }

        /** The names that contain the filter, ignoring case. */
        List<String> shown() {
            String needle = filter.strip().toLowerCase(Locale.ROOT);
            return available.orElse(List.of()).stream()
                    .filter(name -> name.toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
        }

        boolean findable() {
            return available.isPresent();
        }

        Labels looking(String author, long id, boolean checking) {
            return new Labels(
                    picking,
                    requestId,
                    current,
                    available,
                    chosen,
                    cursor,
                    failure,
                    colors,
                    filter,
                    typing,
                    proposed,
                    running,
                    note,
                    new LoginLookup(author, id, checking));
        }

        boolean acceptsLogin(String name) {
            return picking != Picking.LABELS
                    && LOGIN.matcher(name).matches()
                    && !name.equalsIgnoreCase(lookup.author())
                    && picking.editable(name);
        }

        /** Keep confirmed suggestions for later filters and keep the cursor on an explicitly selected typed row. */
        Labels suggested(List<String> users) {
            List<String> names = new ArrayList<>(available.orElseThrow());
            Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            seen.addAll(names);
            for (String user : users) {
                if (acceptsLogin(user) && seen.add(user)) names.add(user);
            }
            Labels next = with(Optional.of(names), chosen, cursor, colors, filter, typing, proposed, running, note)
                    .looking(lookup.author(), 0, false);
            if (!onNew() || typing) return next;
            List<String> shown = next.shown();
            int at = 0;
            while (at < shown.size() && !shown.get(at).equalsIgnoreCase(filter.strip())) at++;
            return next.moved(at - next.clampedCursor());
        }

        /** Offer the typed name when no exact match exists. */
        Optional<String> newName() {
            String name = filter.strip();
            if (!findable() || name.isEmpty()) {
                return Optional.empty();
            }
            boolean fits = picking == Picking.LABELS
                    ? name.length() <= LabelClient.LABEL_NAME_LIMIT
                    : acceptsLogin(name)
                            || picking == Picking.REVIEWERS
                                    && TEAM.matcher(name).matches();
            if (!fits) {
                return Optional.empty();
            }
            boolean taken = available.get().stream().anyMatch(label -> label.equalsIgnoreCase(name));
            return taken ? Optional.empty() : Optional.of(name);
        }

        /** A GitHub login, or a team as {@code org/slug}. */
        private static final Pattern LOGIN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,38}");

        private static final Pattern TEAM =
                Pattern.compile("[A-Za-z0-9][A-Za-z0-9-]{0,38}(/[A-Za-z0-9][A-Za-z0-9._-]*)");

        /**
         * Clear the filter and leave the cursor on the newly ticked name.
         */
        Labels withTyped(String name) {
            Set<String> all = new LinkedHashSet<>(available.orElse(List.of()));
            all.add(name);
            Set<String> ticked = new LinkedHashSet<>(chosen);
            ticked.add(name);
            List<String> next = sorted(all);
            return with(
                    Optional.of(next),
                    ticked,
                    next.indexOf(name),
                    colors,
                    "",
                    false,
                    proposed,
                    running,
                    Optional.empty());
        }

        /** The names shown, then the new label when one is offered. */
        int rows() {
            return shown().size() + (newName().isPresent() ? 1 : 0);
        }

        int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** Whether the cursor is on the new label row. */
        boolean onNew() {
            return newName().isPresent() && clampedCursor() == shown().size();
        }

        /** The name under the cursor. */
        Optional<String> selected() {
            List<String> shown = shown();
            return shown.isEmpty() || onNew() ? Optional.empty() : Optional.of(shown.get(clampedCursor()));
        }

        Labels moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return with(
                    available,
                    chosen,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    colors,
                    filter,
                    false,
                    proposed,
                    running,
                    note);
        }

        Labels toggled() {
            Optional<String> name = selected();
            if (name.isEmpty()) {
                return this;
            }
            Set<String> next = new LinkedHashSet<>(chosen);
            if (!next.remove(name.get())) {
                next.add(name.get());
            }
            return with(available, next, cursor, colors, filter, typing, proposed, running, note);
        }

        /** Starts or stops typing the filter; the filter stays as typed. */
        Labels typing(boolean value) {
            return with(available, chosen, cursor, colors, filter, value, proposed, running, note);
        }

        /** A new filter puts the cursor on the first name it shows, or on the new label when it shows none. */
        Labels withFilter(String value) {
            return with(available, chosen, 0, colors, value, typing, proposed, running, Optional.empty());
        }

        Labels proposing(Optional<RepoLabel> value) {
            return with(available, chosen, cursor, colors, filter, false, value, running, Optional.empty());
        }

        Labels started(long id) {
            return with(available, chosen, cursor, colors, filter, false, proposed, Optional.of(id), Optional.empty());
        }

        /**
         * GitHub has created the label: it joins the names, ticked, with GitHub's colour, the filter is cleared and the
         * cursor is on it. Enter then puts it on the item, as any other ticked label.
         */
        Labels created(List<String> names, Map<String, Integer> value, String message) {
            Set<String> all = new LinkedHashSet<>(available.orElse(List.of()));
            all.addAll(names);
            Set<String> ticked = new LinkedHashSet<>(chosen);
            ticked.addAll(names);
            Map<String, Integer> merged = new HashMap<>(colors);
            merged.putAll(value);
            List<String> next = sorted(all);
            int at = names.isEmpty() ? 0 : Math.max(0, next.indexOf(names.getFirst()));
            return with(
                    Optional.of(next),
                    ticked,
                    at,
                    merged,
                    "",
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(new AppState.OpenRepo.Note(true, message)));
        }

        /**
         * GitHub has deleted the label: it leaves the names and the item, since GitHub took it off every item. The
         * cursor stays on its row.
         */
        Labels deleted(String name, String message) {
            List<String> next = available.orElse(List.of()).stream()
                    .filter(label -> !label.equals(name))
                    .toList();
            Set<String> ticked = new LinkedHashSet<>(chosen);
            ticked.remove(name);
            return new Labels(
                    picking,
                    requestId,
                    current.stream().filter(label -> !label.equals(name)).toList(),
                    Optional.of(next),
                    ticked,
                    cursor,
                    failure,
                    colors,
                    filter,
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(new AppState.OpenRepo.Note(true, message)),
                    lookup);
        }

        /** GitHub refused the creation or the deletion: the labels stay as they were, with its reason. */
        Labels refused(String message) {
            return with(
                    available,
                    chosen,
                    cursor,
                    colors,
                    filter,
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(AppState.OpenRepo.Note.refused(message)));
        }

        /** What to add and remove, in the picker's order, or empty when the choice is what GitHub has. */
        @Override
        public Optional<PullChange> change() {
            List<String> order = available.orElse(current);
            List<String> added = order.stream()
                    .filter(chosen::contains)
                    .filter(name -> !current.contains(name))
                    .toList();
            List<String> removed =
                    current.stream().filter(name -> !chosen.contains(name)).toList();
            return added.isEmpty() && removed.isEmpty()
                    ? Optional.empty()
                    : Optional.of(picking.change(added, removed));
        }
    }

    /**
     * The changed files and their patches, with a cursor on one row that the arrows move: of the whole pull request, or
     * of one commit.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param files empty while GitHub is asked
     * @param scroll the first row shown
     * @param commit the commit whose files these are, empty for the whole pull request
     * @param conflicts the files that conflict with the base branch, for a pull request GitHub says conflicts
     * @param cursor the row under the cursor, always in view
     * @param mark where a range of lines starts, set by space: the range runs from it to the cursor
     * @param comments the commit's comments, for a commit read from GitHub outside a pull request: there {@code c}
     *     comments on it. Empty for any other diff
     */
    record Diff(
            long requestId,
            Optional<List<FileDiff>> files,
            Optional<String> failure,
            int scroll,
            Optional<Commit> commit,
            Optional<Conflicts> conflicts,
            int cursor,
            OptionalInt mark,
            Optional<CommitComments> comments,
            Optional<ReviewThreads> threads,
            Optional<Viewed> viewed,
            Optional<About> about)
            implements PullPopup {

        boolean proposing() {
            return comments().flatMap(CommitComments::deletion).isPresent()
                    || threads()
                            .filter(threads -> threads.deletion().isPresent()
                                    || threads.resolution().isPresent())
                            .isPresent()
                    || viewed().flatMap(PullPopup.Viewed::toggle).isPresent();
        }

        public Diff {
            files = files.map(List::copyOf);
        }

        static Diff loading(long requestId) {
            return new Diff(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    OptionalInt.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        /** A pull request that conflicts with {@code base}: which files do is found once the files are read. */
        static Diff loading(long requestId, String base) {
            return new Diff(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    Optional.of(Conflicts.checking(base)),
                    0,
                    OptionalInt.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        static Diff loading(long requestId, Commit commit) {
            return new Diff(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Optional.of(commit),
                    Optional.empty(),
                    0,
                    OptionalInt.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        Diff withFiles(List<FileDiff> value) {
            return new Diff(
                    requestId,
                    Optional.of(value),
                    Optional.empty(),
                    0,
                    commit,
                    conflicts,
                    0,
                    OptionalInt.empty(),
                    comments,
                    threads,
                    viewed,
                    about);
        }

        /** The same diff read again: it stays on screen until {@link #rereadAs} brings the new files. */
        Diff rereading(long id) {
            return new Diff(
                    id, files, failure, scroll, commit, conflicts, cursor, mark, comments, threads, viewed, about);
        }

        /** The files read again, the cursor and the rows shown where they were. */
        Diff rereadAs(List<FileDiff> value, int visible, int total) {
            return new Diff(
                            requestId,
                            Optional.of(value),
                            Optional.empty(),
                            scroll,
                            commit,
                            conflicts,
                            cursor,
                            OptionalInt.empty(),
                            comments,
                            threads,
                            viewed,
                            about)
                    .movedTo(cursor, visible, total);
        }

        Diff withFailure(String message) {
            return new Diff(
                    requestId,
                    files,
                    Optional.of(message),
                    scroll,
                    commit,
                    conflicts,
                    cursor,
                    mark,
                    comments,
                    threads,
                    viewed,
                    about);
        }

        Diff withConflicts(Conflicts value) {
            return new Diff(
                    requestId,
                    files,
                    failure,
                    scroll,
                    commit,
                    Optional.of(value),
                    cursor,
                    mark,
                    comments,
                    threads,
                    viewed,
                    about);
        }

        Diff withCommit(Optional<Commit> value) {
            return new Diff(
                    requestId, files, failure, scroll, value, conflicts, cursor, mark, comments, threads, viewed,
                    about);
        }

        Diff withComments(CommitComments value) {
            return new Diff(
                    requestId,
                    files,
                    failure,
                    scroll,
                    commit,
                    conflicts,
                    cursor,
                    mark,
                    Optional.of(value),
                    threads,
                    viewed,
                    about);
        }

        Diff withViewed(Viewed value) {
            return new Diff(
                    requestId,
                    files,
                    failure,
                    scroll,
                    commit,
                    conflicts,
                    cursor,
                    mark,
                    comments,
                    threads,
                    Optional.of(value),
                    about);
        }

        Diff withAbout(About value) {
            return new Diff(
                    requestId,
                    files,
                    failure,
                    scroll,
                    commit,
                    conflicts,
                    cursor,
                    mark,
                    comments,
                    threads,
                    viewed,
                    Optional.of(value));
        }

        Diff withThreads(ReviewThreads value) {
            return new Diff(
                    requestId,
                    files,
                    failure,
                    scroll,
                    commit,
                    conflicts,
                    cursor,
                    mark,
                    comments,
                    Optional.of(value),
                    viewed,
                    about);
        }

        /** Whether {@code c} starts a review thread: the diff of a pull request, or of one of its commits. */
        boolean reviewable() {
            return threads.isPresent() && files.isPresent();
        }

        /** Whether {@code c} comments on this diff's commit. */
        boolean commentable() {
            return comments.isPresent() && commit.isPresent() && files.isPresent();
        }

        /**
         * The cursor moved to {@code row}, kept among the {@code total} rows, and the rows scrolled as little as keeps it
         * among the {@code visible} ones.
         */
        Diff movedTo(int row, int visible, int total) {
            int at = Clamp.index(row, total);
            int top = Math.max(Math.min(scroll, at), at - Math.max(1, visible) + 1);
            return new Diff(
                    requestId,
                    files,
                    failure,
                    Math.min(top, Math.max(0, total - visible)),
                    commit,
                    conflicts,
                    at,
                    mark,
                    comments,
                    threads,
                    viewed,
                    about);
        }

        /** The cursor on {@code row}, shown at the top as far as the rows below it fill the popup: a file's header. */
        Diff openedAt(int row, int visible, int total) {
            int at = Clamp.index(row, total);
            int top = Math.min(at, Math.max(0, total - visible));
            return new Diff(
                    requestId, files, failure, top, commit, conflicts, at, mark, comments, threads, viewed, about);
        }

        /** A range starting at the cursor, or none: space sets it, space again or Esc drops it. */
        Diff marked(OptionalInt value) {
            return new Diff(
                    requestId, files, failure, scroll, commit, conflicts, cursor, value, comments, threads, viewed,
                    about);
        }

        /** The cursor and the mark on other rows, as after the rows moved: comments shown or hidden above them. */
        Diff placed(int cursorRow, OptionalInt markRow, int visible, int total) {
            return new Diff(
                            requestId, files, failure, scroll, commit, conflicts, cursor, markRow, comments, threads,
                            viewed, about)
                    .movedTo(cursorRow, visible, total);
        }
    }

    /**
     * What GitHub's commit page says about the commit of a diff, above its files: the message, the people, the parents
     * and the signature come with the files; the checks and the pull requests that contain it come from a read of their
     * own.
     *
     * @param checksId id of the read of the checks: an answer with another id is dropped
     * @param detail empty until the files arrive
     * @param checks empty while GitHub is asked
     */
    record About(long checksId, Optional<CommitDetail> detail, Optional<CommitChecks> checks) {

        static About reading(long checksId) {
            return new About(checksId, Optional.empty(), Optional.empty());
        }

        About withDetail(CommitDetail value) {
            return new About(checksId, Optional.of(value), checks);
        }

        About withChecks(CommitChecks value) {
            return new About(checksId, detail, Optional.of(value));
        }
    }

    /**
     * A review comment being written on lines of the pull request's diff, a reply in one of its threads, or one of the
     * user's own being edited: Ctrl+S proposes it, Enter in the confirmation posts or saves it at once, alone. A new
     * comment on the whole diff may go to the user's review instead ({@code toReview}, Tab): Ctrl+S then keeps it
     * there, and nothing is sent until the review is.
     *
     * @param back the diff to go back to, as it was: alone, or over the commits
     * @param commitId the commit whose diff shows the lines: the head of the pull request, or one of its commits
     * @param lines the lines a new comment goes on; empty while editing or replying
     * @param editing the user's own review comment being edited
     * @param replying the thread a reply goes in
     * @param amending a comment of the user's review, not sent yet, being edited
     * @param toReview whether Ctrl+S keeps the new comment for the review rather than proposing to post it now
     * @param reviewable whether Tab may send the new comment to the review: the whole diff, at the head
     * @param running the request posting it, while GitHub has not answered
     */
    record ReviewCompose(
            PullPopup back,
            String commitId,
            Optional<DiffText.Lines> lines,
            Optional<ReviewThread.Note> editing,
            Optional<ReviewThread> replying,
            Optional<PendingComment> amending,
            boolean toReview,
            boolean reviewable,
            TextEdit edit,
            boolean discarding,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note,
            Completion completion)
            implements PullPopup, Completing {

        ReviewCompose(
                PullPopup back,
                String commitId,
                Optional<DiffText.Lines> lines,
                Optional<ReviewThread.Note> editing,
                Optional<ReviewThread> replying,
                Optional<PendingComment> amending,
                boolean toReview,
                boolean reviewable,
                TextEdit edit,
                boolean discarding,
                boolean proposed,
                Optional<Long> running,
                Optional<String> note) {
            this(
                    back,
                    commitId,
                    lines,
                    editing,
                    replying,
                    amending,
                    toReview,
                    reviewable,
                    edit,
                    discarding,
                    proposed,
                    running,
                    note,
                    Completion.NONE);
        }

        /**
         * A new comment on {@code lines}.
         *
         * @param reviewable whether Tab may keep it for the review
         * @param toReview whether it starts kept for the review: a review is already being written
         */
        static ReviewCompose of(
                PullPopup back, String commitId, DiffText.Lines lines, boolean reviewable, boolean toReview) {
            return new ReviewCompose(
                    back,
                    commitId,
                    Optional.of(lines),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    reviewable && toReview,
                    reviewable,
                    TextEdit.of(""),
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** One of the user's own review comments, its text ready to change, the cursor at its end. */
        static ReviewCompose editing(PullPopup back, String commitId, ReviewThread.Note comment) {
            return new ReviewCompose(
                    back,
                    commitId,
                    Optional.empty(),
                    Optional.of(comment),
                    Optional.empty(),
                    Optional.empty(),
                    false,
                    false,
                    atEnd(comment.body()),
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** A reply in {@code thread}, posted at once. */
        static ReviewCompose replying(PullPopup back, String commitId, ReviewThread thread) {
            return new ReviewCompose(
                    back,
                    commitId,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(thread),
                    Optional.empty(),
                    false,
                    false,
                    TextEdit.of(""),
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** A comment of the user's review, not sent yet: Ctrl+S keeps the new text, GitHub is not asked. */
        static ReviewCompose amending(PullPopup back, PendingComment comment) {
            return new ReviewCompose(
                    back,
                    comment.commitId(),
                    Optional.of(comment.lines()),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(comment),
                    true,
                    false,
                    atEnd(comment.body()),
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        private static TextEdit atEnd(String body) {
            List<String> rows = List.of(body.replace("\r", "").split("\n", -1));
            return new TextEdit(rows, rows.size() - 1, rows.getLast().length());
        }

        /** Whether the editor takes the keys as text: not while the confirmation or GitHub waits. */
        public boolean writing() {
            return !proposed && running.isEmpty();
        }

        /** The text to post, empty when there is nothing but blanks. */
        public Optional<String> text() {
            String text = edit.text().strip();
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }

        /** Whether there is something Esc would lose: new text, or an edit that changed the comment. */
        public boolean changed() {
            Optional<String> before = editing.map(ReviewThread.Note::body).or(() -> amending.map(PendingComment::body));
            return before.map(body -> !text().orElse("").equals(body.strip())).orElse(text().isPresent());
        }

        /** The lines as GitHub takes them: the last line and its side, and for a range the first one. */
        PullClient.DiffLines at() {
            return new PendingComment(0, commitId, lines.orElseThrow(), "").at();
        }

        private ReviewCompose copy(
                boolean review,
                TextEdit text,
                boolean discard,
                boolean propose,
                Optional<Long> request,
                Optional<String> message) {
            return copy(review, text, discard, propose, request, message, completion);
        }

        private ReviewCompose copy(
                boolean review,
                TextEdit text,
                boolean discard,
                boolean propose,
                Optional<Long> request,
                Optional<String> message,
                Completion offered) {
            return new ReviewCompose(
                    back,
                    commitId,
                    lines,
                    editing,
                    replying,
                    amending,
                    review,
                    reviewable,
                    text,
                    discard,
                    propose,
                    request,
                    message,
                    offered);
        }

        /** Over {@code value}: what it was opened from, changed by an answer that came meanwhile. */
        ReviewCompose withBack(PullPopup value) {
            return new ReviewCompose(
                    value,
                    commitId,
                    lines,
                    editing,
                    replying,
                    amending,
                    toReview,
                    reviewable,
                    edit,
                    discarding,
                    proposed,
                    running,
                    note,
                    completion);
        }

        ReviewCompose with(TextEdit value) {
            return copy(toReview, value, false, false, running, Optional.empty(), completion.edited());
        }

        /** The text, while the editor takes the keys. */
        @Override
        public Optional<TextEdit> completing() {
            return writing() ? Optional.of(edit) : Optional.empty();
        }

        @Override
        public ReviewCompose withCompletion(Completion value) {
            return copy(toReview, edit, discarding, proposed, running, note, value);
        }

        @Override
        public ReviewCompose completed(TextEdit text, Completion value) {
            return copy(toReview, text, false, false, running, Optional.empty(), value);
        }

        /** Tab: the new comment goes to the review, or is posted on its own. */
        ReviewCompose toggled() {
            return reviewable ? copy(!toReview, edit, false, false, running, Optional.empty()) : this;
        }

        ReviewCompose askingToDiscard() {
            return copy(toReview, edit, true, proposed, running, note);
        }

        ReviewCompose withProposed(boolean value) {
            return copy(toReview, edit, false, value, running, Optional.empty());
        }

        ReviewCompose started(long id) {
            return copy(toReview, edit, false, false, Optional.of(id), Optional.empty());
        }

        /** Why nothing was posted: the composer takes the keys again, its text kept. */
        ReviewCompose withNote(String value) {
            return copy(toReview, edit, false, false, Optional.empty(), Optional.of(value));
        }
    }

    /**
     * The review the user writes on the pull request, as GitHub's "Review changes" form: a summary in Markdown, an
     * event chosen with Tab, and the line comments kept for it. Ctrl+S proposes it, Enter in the confirmation sends it
     * all in one call.
     *
     * @param back the popup it was opened from, a diff, to go back to; empty from the pull request's screen
     * @param running the request sending it, while GitHub has not answered
     */
    record Review(
            Optional<PullPopup> back,
            TextEdit edit,
            ReviewEvent event,
            boolean discarding,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note,
            Completion completion)
            implements PullPopup, Completing {

        static Review of(Optional<PullPopup> back) {
            return new Review(
                    back,
                    TextEdit.of(""),
                    ReviewEvent.COMMENT,
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Completion.NONE);
        }

        public boolean writing() {
            return !proposed && running.isEmpty();
        }

        /** The summary to send, empty when there is nothing but blanks. */
        public Optional<String> text() {
            String text = edit.text().strip();
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }

        /** Over {@code value}: what it was opened from, changed by an answer that came meanwhile. */
        Review withBack(PullPopup value) {
            return new Review(Optional.of(value), edit, event, discarding, proposed, running, note, completion);
        }

        Review with(TextEdit value) {
            return new Review(back, value, event, false, false, running, Optional.empty(), completion.edited());
        }

        /** Tab: the next event. */
        Review toggled() {
            return new Review(back, edit, event.next(), false, false, running, Optional.empty(), completion);
        }

        Review askingToDiscard() {
            return new Review(back, edit, event, true, proposed, running, note, completion);
        }

        Review withProposed(boolean value) {
            return new Review(back, edit, event, false, value, running, Optional.empty(), completion);
        }

        Review started(long id) {
            return new Review(back, edit, event, false, false, Optional.of(id), Optional.empty(), completion);
        }

        /** Why nothing was sent: the popup takes the keys again, its text kept. */
        Review withNote(String value) {
            return new Review(back, edit, event, false, false, Optional.empty(), Optional.of(value), completion);
        }

        /** The summary, while the popup takes the keys. */
        @Override
        public Optional<TextEdit> completing() {
            return writing() ? Optional.of(edit) : Optional.empty();
        }

        @Override
        public Review withCompletion(Completion value) {
            return new Review(back, edit, event, discarding, proposed, running, note, value);
        }

        @Override
        public Review completed(TextEdit text, Completion value) {
            return new Review(back, text, event, false, false, running, Optional.empty(), value);
        }
    }

    /** The optional as it is when its list cannot change: {@link DiffText} tells the parts of a diff apart by identity. */
    private static <T> Optional<List<T>> copied(Optional<List<T>> list) {
        return list.isPresent() && List.copyOf(list.get()) == list.get() ? list : list.map(List::copyOf);
    }

    /**
     * The review threads of a pull request, beside its diff.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param threads empty until the first answer; kept while they are read again
     * @param failure why they could not be read
     * @param viewer the signed-in user, whose own review comments may be edited or deleted
     * @param deletion one of the user's own review comments proposed for deletion
     * @param resolution a thread proposed to be resolved, or unresolved
     * @param pending the line comments of the user's review, not sent yet, shown under their lines in the whole diff:
     *     a copy of the pull request screen's
     */
    record ReviewThreads(
            long requestId,
            Optional<List<ReviewThread>> threads,
            Optional<String> failure,
            Optional<String> viewer,
            Optional<Deletion> deletion,
            Optional<Resolution> resolution,
            List<PendingComment> pending) {

        public ReviewThreads {
            threads = PullPopup.copied(threads);
            pending = List.copyOf(pending);
        }

        /**
         * A review comment proposed for deletion: Enter deletes it, Esc keeps it.
         *
         * @param running the request deleting it, while GitHub has not answered
         * @param failure why GitHub refused
         */
        record Deletion(ReviewThread.Note note, Optional<Long> running, Optional<String> failure) {

            boolean proposed() {
                return running.isEmpty() && failure.isEmpty();
            }
        }

        /**
         * A thread to resolve, or to unresolve when it is resolved: Enter does it, Esc keeps it as it is.
         *
         * @param running the request, while GitHub has not answered
         * @param failure why GitHub refused
         */
        record Resolution(ReviewThread thread, Optional<Long> running, Optional<String> failure) {

            boolean proposed() {
                return running.isEmpty() && failure.isEmpty();
            }

            /** Whether it resolves the thread, rather than unresolving it. */
            boolean resolves() {
                return !thread.resolved();
            }
        }

        static ReviewThreads reading(long requestId, Optional<String> viewer) {
            return new ReviewThreads(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    viewer,
                    Optional.empty(),
                    Optional.empty(),
                    List.of());
        }

        /** Read again after a change, the old ones shown until the answer. */
        ReviewThreads rereading(long id) {
            return new ReviewThreads(
                    id, threads, Optional.empty(), viewer, Optional.empty(), Optional.empty(), pending);
        }

        ReviewThreads with(List<ReviewThread> value) {
            return new ReviewThreads(
                    requestId, Optional.of(value), Optional.empty(), viewer, deletion, resolution, pending);
        }

        ReviewThreads failed(String message) {
            return new ReviewThreads(requestId, threads, Optional.of(message), viewer, deletion, resolution, pending);
        }

        ReviewThreads withDeletion(Optional<Deletion> value) {
            return new ReviewThreads(requestId, threads, failure, viewer, value, resolution, pending);
        }

        ReviewThreads withResolution(Optional<Resolution> value) {
            return new ReviewThreads(requestId, threads, failure, viewer, deletion, value, pending);
        }

        ReviewThreads withPending(List<PendingComment> value) {
            return new ReviewThreads(requestId, threads, failure, viewer, deletion, resolution, value);
        }

        /** Whether the signed-in user wrote {@code note}. */
        boolean mine(ReviewThread.Note note) {
            return viewer.filter(login -> login.equalsIgnoreCase(note.author())).isPresent();
        }
    }

    /**
     * Which files of the pull request the user marked as viewed, beside its whole diff.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param files empty until GitHub answers
     * @param failure why they could not be read
     * @param toggle a file proposed to be marked as viewed, or unmarked
     */
    record Viewed(long requestId, Optional<ViewedFiles> files, Optional<String> failure, Optional<Toggle> toggle) {

        /**
         * A file to mark as viewed, or to unmark when {@code viewed} is false: Enter does it, Esc leaves it.
         *
         * @param running the request, while GitHub has not answered
         * @param failure why GitHub refused
         */
        record Toggle(String path, boolean viewed, Optional<Long> running, Optional<String> failure) {

            boolean proposed() {
                return running.isEmpty() && failure.isEmpty();
            }
        }

        static Viewed reading(long requestId) {
            return new Viewed(requestId, Optional.empty(), Optional.empty(), Optional.empty());
        }

        Viewed with(ViewedFiles value) {
            return new Viewed(requestId, Optional.of(value), Optional.empty(), toggle);
        }

        Viewed failed(String message) {
            return new Viewed(requestId, files, Optional.of(message), toggle);
        }

        Viewed withToggle(Optional<Toggle> value) {
            return new Viewed(requestId, files, failure, value);
        }

        /** The state of {@code path}, unviewed until GitHub answers. */
        ViewedFiles.State of(String path) {
            return files.map(read -> read.of(path)).orElse(ViewedFiles.State.UNVIEWED);
        }
    }

    /**
     * The comments of a commit, as GitHub's commit page shows them.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param comments empty until the first answer; kept while they are read again
     * @param failure why they could not be read
     * @param viewer the signed-in user, whose own comments may be deleted
     * @param deletion the comment proposed for deletion, waiting for Enter or for GitHub
     */
    record CommitComments(
            long requestId,
            Optional<List<CommitComment>> comments,
            Optional<String> failure,
            Optional<String> viewer,
            Optional<Deletion> deletion) {

        public CommitComments {
            comments = PullPopup.copied(comments);
        }

        /**
         * One comment to delete: proposed until Enter, then {@code running} while GitHub is asked.
         *
         * @param failure why GitHub refused, shown in the confirmation until Esc
         */
        record Deletion(CommitComment comment, Optional<Long> running, Optional<String> failure) {

            public boolean proposed() {
                return running.isEmpty() && failure.isEmpty();
            }
        }

        static CommitComments reading(long requestId, Optional<String> viewer) {
            return new CommitComments(requestId, Optional.empty(), Optional.empty(), viewer, Optional.empty());
        }

        /** Read again after a change, the old ones shown until the answer. */
        CommitComments rereading(long id) {
            return new CommitComments(id, comments, Optional.empty(), viewer, Optional.empty());
        }

        CommitComments with(List<CommitComment> value) {
            return new CommitComments(requestId, Optional.of(value), Optional.empty(), viewer, deletion);
        }

        CommitComments failed(String message) {
            return new CommitComments(requestId, comments, Optional.of(message), viewer, deletion);
        }

        CommitComments withDeletion(Optional<Deletion> value) {
            return new CommitComments(requestId, comments, failure, viewer, value);
        }

        /** Whether the signed-in user wrote {@code comment}: only then is Delete offered on it. */
        boolean mine(CommitComment comment) {
            return viewer.filter(login -> login.equalsIgnoreCase(comment.author()))
                    .isPresent();
        }
    }

    /**
     * Which files of a pull request conflict with its base branch: GitHub only says that some do.
     *
     * @param base the base branch
     * @param report empty while the files are merged
     * @param failure why they could not be
     * @param complete false when the base branch changed more files than GitHub lists in a comparison
     */
    record Conflicts(String base, Optional<MergeConflicts.Report> report, Optional<String> failure, boolean complete) {

        static Conflicts checking(String base) {
            return new Conflicts(base, Optional.empty(), Optional.empty(), true);
        }

        Conflicts found(MergeConflicts.Report value, boolean whole) {
            return new Conflicts(base, Optional.of(value), Optional.empty(), whole);
        }

        Conflicts failed(String message) {
            return new Conflicts(base, Optional.empty(), Optional.of(message), complete);
        }
    }

    /**
     * The merge popup of a stacked pull request: the methods the repository allows, then, once Enter chose one, the
     * question that names every pull request the merge takes, which a second Enter confirms. GitHub supports neither
     * admin merge nor auto-merge for a stack.
     *
     * @param headSha the head the popup was offered for: only that one is merged
     * @param confirming whether the question is asked, for the method under the cursor
     */
    record StackMerge(List<MergeMethod> methods, int cursor, String headSha, boolean confirming) implements PullPopup {

        public StackMerge {
            methods = List.copyOf(methods);
            cursor = Clamp.index(cursor, methods.size());
        }

        StackMerge moved(int delta) {
            return confirming ? this : new StackMerge(methods, cursor + delta, headSha, false);
        }

        StackMerge confirming(boolean value) {
            return new StackMerge(methods, cursor, headSha, value);
        }

        Optional<MergeMethod> chosen() {
            return methods.isEmpty() ? Optional.empty() : Optional.of(methods.get(cursor));
        }
    }

    /**
     * The stack of the pull request on screen, read into {@link PullScreen#stack}: its pull requests from the top to the
     * bottom, as {@code gh stack view} and GitHub draw them. {@code cursor} counts from the top row; Enter opens the
     * pull request under it.
     */
    record Stack(int cursor) implements PullPopup {

        public Stack {
            cursor = Math.max(cursor, 0);
        }

        /** The cursor moved by {@code delta}, within the {@code size} rows. */
        Stack moved(int delta, int size) {
            return new Stack(Clamp.index(cursor + delta, size));
        }
    }

    /**
     * The agent sessions on the item on screen, then the pull requests or issues linked to it, then an issue's linked
     * branches, when there are several to choose from: Enter opens the one under the cursor.
     *
     * @param sessions the ids of the runs, whose state is read as the list is drawn
     * @param unread why the linked items are not in, while they are not: they join the list once GitHub answers
     */
    record Links(
            List<Long> sessions,
            List<Linked> items,
            List<LinkedBranch> branches,
            List<TextLinks.Row> others,
            int cursor,
            Optional<String> unread)
            implements PullPopup {

        public Links {
            sessions = List.copyOf(sessions);
            items = List.copyOf(items);
            branches = List.copyOf(branches);
            others = List.copyOf(others);
            cursor = Clamp.index(cursor, sessions.size() + items.size() + branches.size() + others.size());
        }

        Links(List<Long> sessions, List<Linked> items, int cursor, Optional<String> unread) {
            this(sessions, items, List.of(), List.of(), cursor, unread);
        }

        Links moved(int delta) {
            return new Links(sessions, items, branches, others, cursor + delta, unread);
        }

        /** The sessions keep the first rows, so the cursor stays on its row. */
        Links withItems(List<Linked> value, List<LinkedBranch> found, Optional<String> why) {
            int added = value.size() - items.size() + found.size() - branches.size();
            return new Links(sessions, value, found, others, other().isPresent() ? cursor + added : cursor, why);
        }

        Optional<Long> session() {
            return row(sessions, 0);
        }

        Optional<Linked> chosen() {
            return row(items, sessions.size());
        }

        Optional<LinkedBranch> branch() {
            return row(branches, sessions.size() + items.size());
        }

        Optional<TextLinks.Row> other() {
            return row(others, sessions.size() + items.size() + branches.size());
        }

        private <T> Optional<T> row(List<T> rows, int first) {
            int index = cursor - first;
            return index < 0 || index >= rows.size() ? Optional.empty() : Optional.of(rows.get(index));
        }

        @Override
        public Optional<PullChange> change() {
            return branch().map(PullChange.SwitchBranch::new);
        }
    }

    /**
     * The branch to create for the issue on screen: its name, edited like a title, and the branch it starts from.
     *
     * @param requestId id of the read of {@code source}: an answer with another id is dropped
     * @param source where the branch can go, empty while GitHub is asked
     * @param failure why GitHub could not say
     * @param base the branch picked to start from, empty for the default one
     * @param picking the branches of the issue's repository, while Tab shows them to pick the base
     */
    record LinkBranch(
            long requestId,
            Title name,
            Optional<BranchSource> source,
            Optional<String> failure,
            Optional<String> base,
            Optional<Base> picking)
            implements PullPopup {

        static LinkBranch loading(long id, int number, String title) {
            return new LinkBranch(
                    id,
                    Title.of(BranchName.suggested(number, title)),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        LinkBranch withName(Title value) {
            return new LinkBranch(requestId, value, source, failure, base, picking);
        }

        LinkBranch withSource(BranchSource value) {
            return new LinkBranch(requestId, name, Optional.of(value), Optional.empty(), base, picking);
        }

        LinkBranch withFailure(String message) {
            return new LinkBranch(requestId, name, source, Optional.of(message), base, picking);
        }

        LinkBranch withPicking(Optional<Base> value) {
            return new LinkBranch(requestId, name, source, failure, base, value);
        }

        LinkBranch startingFrom(String branch) {
            return new LinkBranch(requestId, name, source, failure, Optional.of(branch), Optional.empty());
        }

        public Optional<String> startsFrom() {
            return base.or(() -> source.map(BranchSource::defaultBranch));
        }

        /** Why Enter proposes nothing: GitHub has not answered, no repository can take the branch, or a bad name. */
        public Optional<String> refusal() {
            return failure.or(() -> source.isEmpty()
                            ? Optional.of("Still asking GitHub where the branch can go")
                            : source.get().refusal())
                    .or(() -> BranchName.refusal(name.text()));
        }

        @Override
        public Optional<PullChange> change() {
            return refusal().isPresent()
                    ? Optional.empty()
                    : Optional.of(new PullChange.LinkBranch(
                            source.orElseThrow(), name.text(), startsFrom().orElseThrow()));
        }
    }

    /**
     * The commits of the pull request, newest first, and over them the diff of one once Enter opened it.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param commits empty while GitHub is asked
     * @param diff the files of the commit under the cursor, until Esc closes them
     * @param rollups where each commit's checks stand, read after each page of commits
     */
    record Commits(
            long requestId,
            Optional<List<Commit>> commits,
            Optional<String> failure,
            int cursor,
            Optional<Diff> diff,
            Optional<ReviewThreads> threads,
            Rollups rollups)
            implements PullPopup {

        public Commits {
            commits = commits.map(List::copyOf);
            cursor = Clamp.index(cursor, commits.map(List::size).orElse(0));
        }

        /**
         * The checks of the commits, by hash, as each page's read answers: a commit not in {@code read} was not
         * answered yet, or its read failed, and shows nothing.
         *
         * @param requestId id of every page's read of the checks: an answer with another id is dropped
         */
        record Rollups(long requestId, Map<String, CheckRollup> read) {

            public Rollups {
                read = Map.copyOf(read);
            }

            Rollups with(Map<String, CheckRollup> answer) {
                Map<String, CheckRollup> all = new HashMap<>(read);
                all.putAll(answer);
                return new Rollups(requestId, all);
            }
        }

        static Commits loading(long requestId, long rollupsId) {
            return new Commits(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    new Rollups(rollupsId, Map.of()));
        }

        Commits withCommits(List<Commit> value) {
            return new Commits(
                    requestId,
                    Optional.of(recounted(value, threads)),
                    Optional.empty(),
                    cursor,
                    diff,
                    threads,
                    rollups);
        }

        Commits withFailure(String message) {
            return new Commits(requestId, commits, Optional.of(message), cursor, diff, threads, rollups);
        }

        /** The same list showing only {@code found}, with a cursor of its own. */
        Commits showing(List<Commit> found, int row) {
            return new Commits(requestId, Optional.of(found), failure, row, diff, threads, rollups);
        }

        Commits moved(int delta) {
            return new Commits(requestId, commits, failure, cursor + delta, diff, threads, rollups);
        }

        Commits withDiff(Optional<Diff> value) {
            return new Commits(requestId, commits, failure, cursor, value, threads, rollups);
        }

        Commits withRollups(Map<String, CheckRollup> answer) {
            return new Commits(requestId, commits, failure, cursor, diff, threads, rollups.with(answer));
        }

        /** The commits read whose checks have not answered: the ones to ask again when the list shows once more. */
        List<String> unrolled() {
            return commits.orElse(List.of()).stream()
                    .map(Commit::sha)
                    .filter(sha -> !rollups.read().containsKey(sha))
                    .toList();
        }

        /**
         * The commits of a pull request with its review threads: each counts the review comments of the threads started
         * on it, which its diff shows.
         */
        Commits withThreads(ReviewThreads value) {
            Optional<ReviewThreads> read = Optional.of(value);
            return new Commits(
                    requestId, commits.map(list -> recounted(list, read)), failure, cursor, diff, read, rollups);
        }

        private static List<Commit> recounted(List<Commit> list, Optional<ReviewThreads> threads) {
            Optional<List<ReviewThread>> read = threads.flatMap(ReviewThreads::threads);
            if (read.isEmpty()) {
                return list;
            }
            return list.stream()
                    .map(commit -> commit.withComments(read.get().stream()
                            .filter(thread ->
                                    thread.commit().filter(commit.sha()::equals).isPresent())
                            .mapToInt(thread -> thread.comments().size())
                            .sum()))
                    .toList();
        }

        /** The commit {@code sha}, in the list and in the diff over it, with {@code count} comments. */
        Commits counted(String sha, int count) {
            UnaryOperator<Commit> recount = commit -> commit.sha().equals(sha) ? commit.withComments(count) : commit;
            return new Commits(
                    requestId,
                    commits.map(list -> list.stream().map(recount).toList()),
                    failure,
                    cursor,
                    diff.map(shown -> shown.withCommit(shown.commit().map(recount))),
                    threads,
                    rollups);
        }

        /** The commit under the cursor, once the list arrived and is not empty. */
        Optional<Commit> chosen() {
            return commits.filter(list -> !list.isEmpty()).map(list -> list.get(cursor));
        }
    }

    /**
     * The comment popup: hide the comment under the cursor for a reason, show it again, or delete it. Enter on a row
     * proposes it, and the popup waits behind the confirmation.
     */
    record Moderate(Comment comment, List<Choice> choices, int cursor) implements PullPopup {

        public Moderate {
            choices = List.copyOf(choices);
            cursor = Clamp.index(cursor, choices.size());
        }

        /** One row: a hide with its reason, an unhide or a delete. */
        public record Choice(PullOperation operation, Optional<HideReason> reason) {

            public Choice {
                if (!operation.moderates()) {
                    throw new IllegalArgumentException(operation + " does not change a comment");
                }
                if (reason.isPresent() != (operation == PullOperation.HIDE_COMMENT)) {
                    throw new IllegalArgumentException(operation + " needs a reason, and only it");
                }
            }

            public String label() {
                return switch (operation) {
                    case HIDE_COMMENT -> "Hide as " + reason.orElseThrow().words();
                    case UNHIDE_COMMENT -> "Unhide";
                    default -> "Delete";
                };
            }
        }

        /**
         * The rows GitHub would accept for {@code comment}: unhide a hidden one or hide a shown one, then delete. Empty
         * when the user may do neither.
         */
        static Optional<Moderate> of(Comment comment) {
            Comment.Moderation moderation = comment.moderation();
            List<Choice> choices = new ArrayList<>();
            if (moderation.canHide()) {
                if (moderation.hidden()) {
                    choices.add(new Choice(PullOperation.UNHIDE_COMMENT, Optional.empty()));
                } else {
                    for (HideReason reason : HideReason.values()) {
                        choices.add(new Choice(PullOperation.HIDE_COMMENT, Optional.of(reason)));
                    }
                }
            }
            if (moderation.canDelete()) {
                choices.add(new Choice(PullOperation.DELETE_COMMENT, Optional.empty()));
            }
            return choices.isEmpty() ? Optional.empty() : Optional.of(new Moderate(comment, choices, 0));
        }

        Moderate moved(int delta) {
            return new Moderate(comment, choices, cursor + delta);
        }

        Optional<Choice> chosen() {
            return choices.isEmpty() ? Optional.empty() : Optional.of(choices.get(cursor));
        }

        /** What the row under the cursor writes. */
        @Override
        public Optional<PullChange> change() {
            return chosen().map(choice -> new PullChange.Moderation(
                    choice.operation(),
                    comment.id(),
                    comment.nodeId(),
                    comment.inline(),
                    comment.author(),
                    choice.reason()));
        }
    }

    /**
     * The reaction popup: GitHub's eight reactions on the description or one comment, with how many each has and the
     * user's own ticked. Space ticks or unticks, Enter proposes what changed, and the popup waits behind the
     * confirmation. The reactions are read from GitHub each time it opens.
     *
     * @param description whether {@code comment} is the description, which has no comment id
     */
    record React(
            long requestId,
            Comment comment,
            boolean description,
            Optional<Reactions> reactions,
            Set<Reaction> chosen,
            int cursor,
            Optional<String> failure)
            implements PullPopup {

        public React {
            chosen = chosen.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(chosen));
            cursor = Math.min(Math.max(cursor, 0), Reaction.values().length - 1);
        }

        static React loading(long requestId, Comment comment, boolean description) {
            return new React(requestId, comment, description, Optional.empty(), Set.of(), 0, Optional.empty());
        }

        React withReactions(Reactions value) {
            return new React(requestId, comment, description, Optional.of(value), value.mine(), cursor, failure);
        }

        React withFailure(String message) {
            return new React(requestId, comment, description, reactions, chosen, cursor, Optional.of(message));
        }

        React moved(int delta) {
            return new React(requestId, comment, description, reactions, chosen, cursor + delta, failure);
        }

        /** Whether the user may tick a reaction now: GitHub answered and lets them react. */
        boolean ready() {
            return failure.isEmpty() && reactions.filter(Reactions::allowed).isPresent();
        }

        Reaction current() {
            return Reaction.values()[cursor];
        }

        React toggled() {
            if (!ready()) {
                return this;
            }
            Set<Reaction> next = EnumSet.noneOf(Reaction.class);
            next.addAll(chosen);
            if (!next.remove(current())) {
                next.add(current());
            }
            return new React(requestId, comment, description, reactions, next, cursor, failure);
        }

        /** "the description", "alice's comment" or "alice's diff comment". */
        String target() {
            if (description) {
                return "the description";
            }
            return comment.author() + "'s " + (comment.inline() ? "diff comment" : "comment");
        }

        /** The reactions to add and remove, in GitHub's order, or empty when the ticks are what GitHub has. */
        @Override
        public Optional<PullChange> change() {
            if (!ready()) {
                return Optional.empty();
            }
            Reactions shown = reactions.orElseThrow();
            List<Reaction> added = new ArrayList<>();
            List<Reaction> removed = new ArrayList<>();
            for (Reaction reaction : Reaction.values()) {
                boolean ticked = chosen.contains(reaction);
                if (ticked != shown.mine().contains(reaction)) {
                    (ticked ? added : removed).add(reaction);
                }
            }
            return added.isEmpty() && removed.isEmpty()
                    ? Optional.empty()
                    : Optional.of(new PullChange.Reactions(shown.subjectId(), target(), added, removed));
        }
    }

    /**
     * The merge popup: the merges the pull request accepts now, with the methods its repository allows. It is the
     * confirmation: Enter on a row starts that merge, Esc closes it.
     */
    record Merge(List<MergeChoice> choices, int cursor, String headSha) implements PullPopup {

        public Merge {
            choices = List.copyOf(choices);
            cursor = Clamp.index(cursor, choices.size());
        }

        /** {@code headSha} is the commit the popup was offered for: only that one is merged. */
        static Merge of(List<MergeChoice> choices, String headSha) {
            return new Merge(choices, 0, headSha);
        }

        Merge moved(int delta) {
            return new Merge(choices, cursor + delta, headSha);
        }

        Optional<MergeChoice> chosen() {
            return choices.isEmpty() ? Optional.empty() : Optional.of(choices.get(cursor));
        }
    }

    /**
     * The Copilot popup: how often Copilot has reviewed the pull request, then one row per effort. A review uses
     * Copilot credits, so Enter on a row only proposes it, and the popup waits behind the confirmation.
     *
     * @param earlier how many reviews Copilot has left on the pull request
     * @param last when Copilot submitted its latest one
     */
    record Copilot(int earlier, Optional<Instant> last, int cursor) implements PullPopup {

        public Copilot {
            cursor = Math.min(Math.max(cursor, 0), CopilotEffort.values().length - 1);
        }

        static Copilot of(int earlier, Optional<Instant> last) {
            return new Copilot(earlier, last, 0);
        }

        public List<CopilotEffort> choices() {
            return List.of(CopilotEffort.values());
        }

        Copilot moved(int delta) {
            return new Copilot(earlier, last, cursor + delta);
        }

        CopilotEffort chosen() {
            return choices().get(cursor);
        }

        /** The review the row under the cursor asks for. */
        @Override
        public Optional<PullChange> change() {
            return Optional.of(new PullChange.CopilotReview(chosen(), earlier));
        }
    }

    /**
     * Every check of the head commit, in the order the checks tile lists them, and over them the log of a GitHub Actions
     * job once Enter opened it. Above the checks, the workflow runs GitHub holds for a maintainer, which {@code a}
     * proposes to approve; {@code R} proposes to re-run the check under the cursor.
     *
     * @param log the log of the check under the cursor, until Esc closes it
     * @param change the approval or the re-run proposed, fixed when {@code a} or {@code R} proposed it
     */
    record Checks(int cursor, Optional<LogView> log, Optional<PullChange> change) implements PullPopup {

        static Checks of() {
            return new Checks(0, Optional.empty(), Optional.empty());
        }

        Checks moved(int delta, int size) {
            return new Checks(Clamp.index(cursor + delta, size), log, change);
        }

        /**
         * The cursor on the check it was on, wherever the new answer lists it: a check run again changes its place, and
         * may get a new id. Two checks of one name cannot be told apart without it.
         */
        Checks following(List<Check> before, List<Check> now) {
            if (before.isEmpty()) {
                return this;
            }
            Check chosen = before.get(Math.min(cursor, before.size() - 1));
            List<Integer> same = IntStream.range(0, now.size())
                    .filter(index -> chosen.checkRunId().isPresent()
                            && now.get(index).checkRunId().equals(chosen.checkRunId()))
                    .boxed()
                    .toList();
            if (same.isEmpty()) {
                same = IntStream.range(0, now.size())
                        .filter(index -> now.get(index).name().equals(chosen.name()))
                        .boxed()
                        .toList();
            }
            return same.size() == 1 ? new Checks(same.getFirst(), log, change) : this;
        }

        Checks withLog(Optional<LogView> value) {
            return new Checks(cursor, value, change);
        }

        Checks withChange(Optional<PullChange> value) {
            return new Checks(cursor, log, value);
        }
    }

    /**
     * What a merge leaves behind, asked right after it: the head branch on GitHub and the agent sessions of the pull
     * request, each ticked at first, then the worktree of its Write tasks, which stays unless ticked. It is its own
     * confirmation: Enter deletes what is ticked.
     *
     * @param branch the branch, named with its repository when that is a fork; empty when it cannot be deleted
     * @param sessions the finished sessions as they were when the popup opened
     * @param ticked the rows to delete: the branch first when there is one, then the sessions, then the worktree. The
     *     worktree goes with its session only, so it is never ticked without one
     */
    record CleanUp(Optional<String> branch, List<AgentQuestion> sessions, Set<Integer> ticked, int cursor)
            implements PullPopup {

        public CleanUp {
            sessions = List.copyOf(sessions);
            ticked = Set.copyOf(ticked);
            cursor = Clamp.index(cursor, rows(branch, sessions));
        }

        /** Empty when there is nothing to delete. */
        static Optional<CleanUp> of(Optional<String> branch, List<AgentQuestion> sessions) {
            int ticked = branch.map(_ -> 1).orElse(0) + sessions.size();
            return ticked == 0
                    ? Optional.empty()
                    : Optional.of(new CleanUp(
                            branch, sessions, IntStream.range(0, ticked).boxed().collect(Collectors.toSet()), 0));
        }

        private static int rows(Optional<String> branch, List<AgentQuestion> sessions) {
            return branch.map(_ -> 1).orElse(0)
                    + sessions.size()
                    + (sessions.stream().anyMatch(AgentQuestion::hasWorktree) ? 1 : 0);
        }

        int rows() {
            return rows(branch, sessions);
        }

        /** The row of the first session, below the branch. */
        int firstSession() {
            return branch.isPresent() ? 1 : 0;
        }

        /** The row of the worktree, below the sessions. There is one only when a session has a worktree. */
        int worktreeRow() {
            return firstSession() + sessions.size();
        }

        /** The sessions with a worktree to remove. */
        List<AgentQuestion> withWorktree() {
            return sessions.stream().filter(AgentQuestion::hasWorktree).toList();
        }

        boolean worktreeTicked() {
            return ticked.contains(worktreeRow());
        }

        boolean branchTicked() {
            return branch.isPresent() && ticked.contains(0);
        }

        List<AgentQuestion> sessionsTicked() {
            return IntStream.range(0, sessions.size())
                    .filter(index -> ticked.contains(firstSession() + index))
                    .mapToObj(sessions::get)
                    .toList();
        }

        CleanUp moved(int delta) {
            return new CleanUp(branch, sessions, ticked, cursor + delta);
        }

        /** Ticking the worktree ticks its sessions when none is, and unticking the last of them unticks the worktree. */
        CleanUp toggled() {
            Set<Integer> next = new HashSet<>(ticked);
            if (!next.remove(cursor)) {
                next.add(cursor);
            }
            List<Integer> owners = IntStream.range(0, sessions.size())
                    .filter(index -> sessions.get(index).hasWorktree())
                    .mapToObj(index -> firstSession() + index)
                    .toList();
            if (next.contains(worktreeRow()) && owners.stream().noneMatch(next::contains)) {
                if (cursor == worktreeRow()) {
                    next.addAll(owners);
                } else {
                    next.remove(worktreeRow());
                }
            }
            return new CleanUp(branch, sessions, next, cursor);
        }
    }

    /**
     * The update popup: one row per way to bring the base branch into the pull request's branch. Enter on a row only
     * proposes it, and the popup waits behind the confirmation.
     */
    record Update(int cursor) implements PullPopup {

        public Update {
            cursor = Math.min(Math.max(cursor, 0), UpdateMethod.values().length - 1);
        }

        static Update of() {
            return new Update(0);
        }

        public List<UpdateMethod> choices() {
            return List.of(UpdateMethod.values());
        }

        Update moved(int delta) {
            return new Update(cursor + delta);
        }

        /** The update the row under the cursor asks for. */
        @Override
        public Optional<PullChange> change() {
            return Optional.of(new PullChange.UpdateBranch(choices().get(cursor)));
        }
    }

    /**
     * The base popup: the branches of the pull request's repository, the most recently committed first, filtered as
     * typed, to move the pull request onto another base. Enter only proposes it, and the popup waits behind the
     * confirmation. A name typed that no branch read has is offered as it is: a repository with many branches has more
     * than {@link BranchClient#BRANCH_PAGES} pages, and GitHub says whether it has that one.
     *
     * @param requestId the read of the branches, which only this popup's answer carries
     * @param current the base branch GitHub had when the popup opened
     * @param defaultBranch the repository's default branch, which each branch read is compared with
     * @param branches the branches read, empty while GitHub is asked
     * @param cut what the list leaves out of GitHub's branches
     */
    record Base(
            long requestId,
            String current,
            String defaultBranch,
            Optional<List<Branch>> branches,
            BranchClient.BranchPage.Cut cut,
            String filter,
            int cursor,
            Optional<String> failure)
            implements PullPopup {

        public Base {
            branches = branches.map(List::copyOf);
        }

        static Base loading(long requestId, String current, String defaultBranch) {
            return new Base(
                    requestId,
                    current,
                    defaultBranch,
                    Optional.empty(),
                    BranchClient.BranchPage.Cut.NOTHING,
                    "",
                    0,
                    Optional.empty());
        }

        /**
         * The branches whose name holds the filter, ignoring case, the one named exactly the filter first: typing
         * {@code main} never proposes {@code main-old}.
         */
        public List<Branch> shown() {
            String name = filter.strip();
            String needle = name.toLowerCase(Locale.ROOT);
            List<Branch> matching = branches.orElse(List.of()).stream()
                    .filter(branch -> branch.name().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            List<Branch> exact = matching.stream()
                    .filter(branch -> branch.name().equals(name))
                    .toList();
            if (exact.isEmpty()) {
                return matching;
            }
            List<Branch> ordered = new ArrayList<>(exact);
            matching.stream().filter(branch -> !exact.contains(branch)).forEach(ordered::add);
            return List.copyOf(ordered);
        }

        /** The rows the list has: the branches shown, then the name typed when it is offered. */
        public int rows() {
            return shown().size() + (typedName().isPresent() ? 1 : 0);
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /**
         * The name typed, once the branches are read, when no branch read has it: alone when none holds it, and also
         * after the matches when the list is cut, since GitHub may have it past the ones read. A complete list offers no
         * name GitHub does not have beside the branches it does.
         */
        public Optional<String> typedName() {
            String name = filter.strip();
            if (branches.isEmpty() || name.isEmpty()) {
                return Optional.empty();
            }
            List<Branch> shown = shown();
            boolean offered = shown.isEmpty()
                    || (cut != BranchClient.BranchPage.Cut.NOTHING
                            && !shown.getFirst().name().equals(name));
            return offered ? Optional.of(name) : Optional.empty();
        }

        /** Whether the cursor is on the name typed rather than on a branch read. */
        public boolean onTyped() {
            return typedName().isPresent() && clampedCursor() == shown().size();
        }

        /** What Enter proposes as the new base: the branch under the cursor, or the name typed. */
        public Optional<String> chosen() {
            List<Branch> shown = shown();
            int at = clampedCursor();
            return at < shown.size() ? Optional.of(shown.get(at).name()) : typedName();
        }

        Base moved(int delta) {
            return new Base(requestId, current, defaultBranch, branches, cut, filter, clampedCursor() + delta, failure);
        }

        /** A new filter puts the cursor back on the first branch it shows. */
        Base withFilter(String value) {
            return new Base(requestId, current, defaultBranch, branches, cut, value, 0, failure);
        }

        /**
         * The branches read. The cursor starts on the first one that is not the current base, unless the user moved or
         * typed meanwhile.
         */
        Base withPage(BranchClient.BranchPage page) {
            List<Branch> read = page.branches();
            int start = cursor;
            if (filter.isEmpty()
                    && cursor == 0
                    && !read.isEmpty()
                    && read.getFirst().name().equals(current)) {
                start = read.size() > 1 ? 1 : 0;
            }
            return new Base(
                    requestId, current, defaultBranch, Optional.of(read), page.cut(), filter, start, Optional.empty());
        }

        Base withFailure(String message) {
            return new Base(requestId, current, defaultBranch, branches, cut, filter, cursor, Optional.of(message));
        }

        /** The move the row under the cursor asks for; none onto the base it already has. */
        @Override
        public Optional<PullChange> change() {
            return chosen().filter(name -> !name.equals(current)).map(name -> new PullChange.Base(current, name));
        }
    }

    /**
     * The lock popup of a pull request or an issue: lock its conversation without a reason, or for one of GitHub's.
     * Enter on a row proposes it, and the popup waits behind the confirmation.
     */
    record Lock(int cursor) implements PullPopup {

        public Lock {
            cursor = Math.min(Math.max(cursor, 0), choices().size() - 1);
        }

        static Lock of() {
            return new Lock(0);
        }

        /** No reason first, as GitHub's own dialog offers it, then GitHub's reasons. */
        public static List<Optional<LockReason>> choices() {
            List<Optional<LockReason>> choices = new ArrayList<>();
            choices.add(Optional.empty());
            for (LockReason reason : LockReason.values()) {
                choices.add(Optional.of(reason));
            }
            return List.copyOf(choices);
        }

        public static String label(Optional<LockReason> reason) {
            return reason.map(value -> "Lock as " + value.apiValue()).orElse("Lock without a reason");
        }

        Lock moved(int delta) {
            return new Lock(cursor + delta);
        }

        /** The lock the row under the cursor asks for. */
        @Override
        public Optional<PullChange> change() {
            return Optional.of(new PullChange.Lock(choices().get(cursor)));
        }
    }

    /**
     * The relationships popup of an issue: its parent, sub-issues and dependencies, as GitHub listed them with the
     * issue. On a pull request, the issues it closes when it merges: the only link GitHub makes from a pull request.
     * Delete proposes removing the one under the cursor, {@code a} opens {@link Add}. A change only proposes,
     * and the popup waits behind the confirmation.
     *
     * @param add the form that adds one, while it is open
     * @param change what the confirmation will write, fixed when it is proposed
     */
    record Relations(int cursor, Optional<Add> add, Optional<PullChange> change) implements PullPopup {

        /**
         * The relations changed here: an issue's parent, sub-issues and dependencies, and an issue a pull request
         * closes. A closing pull request is linked from the pull request, so an issue does not list it.
         */
        static final List<Linked.Relation> EDITABLE = List.of(
                Linked.Relation.PARENT,
                Linked.Relation.SUB_ISSUE,
                Linked.Relation.BLOCKED_BY,
                Linked.Relation.BLOCKING,
                Linked.Relation.CLOSES);

        static Relations of() {
            return new Relations(0, Optional.empty(), Optional.empty());
        }

        /** The rows the popup lists, from what GitHub links to the issue or the pull request. */
        public static List<Linked> rows(Optional<List<Linked>> linked) {
            return linked.orElse(List.of()).stream()
                    .filter(item -> EDITABLE.contains(item.relation()))
                    .toList();
        }

        public int clampedCursor(int size) {
            return Clamp.index(cursor, size);
        }

        Relations moved(int delta, int size) {
            return new Relations(Clamp.index(clampedCursor(size) + delta, size), add, change);
        }

        Relations withAdd(Optional<Add> value) {
            return new Relations(cursor, value, Optional.empty());
        }

        Relations withChange(Optional<PullChange> value) {
            return new Relations(cursor, add, value);
        }

        /** Whether the add form takes the keys as text. */
        public boolean writing() {
            return add.isPresent();
        }

        /**
         * The add form: the relation the new issue gets, chosen with Tab, and the issue, typed. The candidates are the
         * repository's issues the issues tab read, filtered by the text, and the reference typed when it names one
         * ({@code #12}, {@code 12} or {@code owner/name#12}), which may be in another repository or not read yet.
         */
        public record Add(Linked.Relation relation, Title query, int cursor) {

            /**
             * The order Tab goes through the relations: the most common first. A duplicate is last, since it closes the
             * issue.
             */
            public static final List<Linked.Relation> CHOICES = List.of(
                    Linked.Relation.SUB_ISSUE,
                    Linked.Relation.PARENT,
                    Linked.Relation.BLOCKED_BY,
                    Linked.Relation.BLOCKING,
                    Linked.Relation.DUPLICATE_OF);

            private static final Pattern REFERENCE = Pattern.compile("^(?:([\\w.-]+/[\\w.-]+))?#?(\\d{1,9})$");

            static Add of() {
                return of(Linked.Relation.SUB_ISSUE);
            }

            static Add of(Linked.Relation relation) {
                return new Add(relation, Title.of(""), 0);
            }

            /** The add form of a pull request: the issue it closes is the one relation it has. */
            static Add closing() {
                return of(Linked.Relation.CLOSES);
            }

            /** Whether Tab picks the relation: on a pull request there is only one. */
            public boolean switchable() {
                return CHOICES.contains(relation);
            }

            Add switched(int delta) {
                if (!switchable()) {
                    return this;
                }
                int index = Math.floorMod(CHOICES.indexOf(relation) + delta, CHOICES.size());
                return new Add(CHOICES.get(index), query, 0);
            }

            Add withQuery(Title value) {
                return new Add(relation, value, 0);
            }

            Add moved(int delta, int size) {
                return new Add(relation, query, Clamp.index(cursor + delta, size));
            }

            public int clampedCursor(int size) {
                return Clamp.index(cursor, size);
            }

            /** An issue, whatever its relation: a list can hold thousands, so they are told apart in a set. */
            private record Issue(RepoRef repo, int number) {

                static Issue of(Linked link) {
                    return new Issue(link.repo(), link.number());
                }
            }

            /**
             * What Enter can add, as linked items with the relation chosen: the typed reference first, then the issues
             * read whose number or title matches. Neither the issue on screen nor one already related that way is
             * offered.
             */
            public List<Linked> candidates(RepoRef repo, int self, List<WorkItem> issues, List<Linked> existing) {
                List<Linked> found = new ArrayList<>();
                String text = query.text().strip();
                Matcher typed = REFERENCE.matcher(text);
                if (typed.matches()) {
                    RepoRef where = Optional.ofNullable(typed.group(1))
                            .flatMap(RepoRef::parse)
                            .orElse(repo);
                    int number = Integer.parseInt(typed.group(2));
                    if (number > 0) {
                        Optional<WorkItem> known = where.equals(repo)
                                ? issues.stream()
                                        .filter(item -> item.number() == number)
                                        .findFirst()
                                : Optional.empty();
                        found.add(new Linked(
                                WorkItem.Kind.ISSUE,
                                where,
                                number,
                                known.map(WorkItem::title).orElse(""),
                                known.map(WorkItem::state).orElse(WorkItem.State.OPEN),
                                known.map(WorkItem::url)
                                        .orElse("https://github.com/" + where.fullName() + "/issues/" + number),
                                relation));
                    }
                }
                String lower = text.toLowerCase(Locale.ROOT);
                for (WorkItem item : issues) {
                    if (item.kind() != WorkItem.Kind.ISSUE) {
                        continue;
                    }
                    boolean matches = lower.isEmpty()
                            || item.title().toLowerCase(Locale.ROOT).contains(lower)
                            || ("#" + item.number()).startsWith(lower.startsWith("#") ? lower : "#" + lower);
                    if (matches) {
                        found.add(new Linked(
                                WorkItem.Kind.ISSUE,
                                item.repo(),
                                item.number(),
                                item.title(),
                                item.state(),
                                item.url(),
                                relation));
                    }
                }
                Set<Issue> taken = existing.stream()
                        .filter(link -> link.relation() == relation)
                        .map(Issue::of)
                        .collect(Collectors.toCollection(HashSet::new));
                taken.add(new Issue(repo, self));
                return found.stream()
                        .filter(candidate -> taken.add(Issue.of(candidate)))
                        .toList();
            }
        }
    }
}
