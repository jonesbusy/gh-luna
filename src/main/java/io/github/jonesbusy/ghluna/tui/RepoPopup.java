package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.git.BranchDeletion;
import io.github.jonesbusy.ghluna.git.CloneChange;
import io.github.jonesbusy.ghluna.git.GitBranch;
import io.github.jonesbusy.ghluna.git.GitLog;
import io.github.jonesbusy.ghluna.git.GitRemote;
import io.github.jonesbusy.ghluna.git.GitSetting;
import io.github.jonesbusy.ghluna.git.GitStash;
import io.github.jonesbusy.ghluna.git.GitWorktree;
import io.github.jonesbusy.ghluna.git.GrepMatch;
import io.github.jonesbusy.ghluna.git.TagDeletion;
import io.github.jonesbusy.ghluna.git.WorktreeFolders;
import io.github.jonesbusy.ghluna.github.Blame;
import io.github.jonesbusy.ghluna.github.Branch;
import io.github.jonesbusy.ghluna.github.BranchClient;
import io.github.jonesbusy.ghluna.github.BranchPull;
import io.github.jonesbusy.ghluna.github.Check;
import io.github.jonesbusy.ghluna.github.CommitClient;
import io.github.jonesbusy.ghluna.github.CommitComment;
import io.github.jonesbusy.ghluna.github.Comparison;
import io.github.jonesbusy.ghluna.github.DependabotAlert;
import io.github.jonesbusy.ghluna.github.DismissReason;
import io.github.jonesbusy.ghluna.github.FixingPull;
import io.github.jonesbusy.ghluna.github.IssueDraft;
import io.github.jonesbusy.ghluna.github.IssueTemplate;
import io.github.jonesbusy.ghluna.github.IssueTemplates;
import io.github.jonesbusy.ghluna.github.NumberedAlert;
import io.github.jonesbusy.ghluna.github.PullClient;
import io.github.jonesbusy.ghluna.github.Release;
import io.github.jonesbusy.ghluna.github.RunApproval;
import io.github.jonesbusy.ghluna.github.RunArtifact;
import io.github.jonesbusy.ghluna.github.RunJob;
import io.github.jonesbusy.ghluna.github.SecurityAlert;
import io.github.jonesbusy.ghluna.github.SecurityClient;
import io.github.jonesbusy.ghluna.github.SecurityKind;
import io.github.jonesbusy.ghluna.github.StackClient;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.github.Tag;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.github.Workflow;
import io.github.jonesbusy.ghluna.github.WorkflowDispatch;
import io.github.jonesbusy.ghluna.github.WorkflowRun;
import io.github.jonesbusy.ghluna.repo.Activity;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes;
import io.github.jonesbusy.ghluna.repo.GitHubRemotes.Remote;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoStats;
import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * A popup over a repository tab: the branch picker, the file viewer, the diff of the clone, the commits of a branch or
 * the branches on GitHub over the overview, the new issue popup over the
 * issues tab, the workflow picker, a run, the run-workflow form, the approval of a held run and the re-run of a job over
 * the actions tab, a release over the releases tab, or the tags, a new tag, the topics, the file finder
 * and the text search over the overview, or the security alerts over any tab. One at a time.
 */
public sealed interface RepoPopup {

    /** The popup a commit comment, a new tag or a push is asked over, or {@code popup} itself. */
    static RepoPopup behind(RepoPopup popup) {
        return switch (popup) {
            case CommitCompose compose -> behind(compose.back());
            case NewTag tag -> tag.back();
            case PushTarget target
            when target.back().isPresent() -> target.back().get();
            default -> popup;
        };
    }

    /** {@code popup} with {@code change} made to {@link #behind} it: the same object when it changes nothing. */
    static RepoPopup behind(RepoPopup popup, UnaryOperator<RepoPopup> change) {
        RepoPopup before = behind(popup);
        if (before == popup) {
            return change.apply(popup);
        }
        RepoPopup after = change.apply(before);
        return after == before ? popup : over(popup, after);
    }

    /** {@code popup} with {@code value} {@link #behind} it. */
    private static RepoPopup over(RepoPopup popup, RepoPopup value) {
        return switch (popup) {
            case CommitCompose compose -> compose.withBack(over(compose.back(), value));
            case NewTag tag when value instanceof Tags tags -> tag.withBack(tags);
            case PushTarget target when value instanceof Tags tags -> target.withBack(tags);
            default -> value;
        };
    }

    /**
     * A comment on a commit being written, over the diff it was opened from ({@code back}, kept as it was): on the line
     * under the cursor, or on the whole commit, or one of the user's own comments being edited. Ctrl+S proposes it,
     * Enter in the confirmation posts or saves it.
     *
     * @param line the line a new comment goes on, empty for the whole commit or an edit
     * @param editing the comment whose text this replaces, empty for a new comment
     * @param fromRange whether a range was marked: a commit comment takes one line, the last of the range
     * @param discarding whether Esc asked once before dropping the text
     * @param proposed whether the confirmation waits for Enter
     * @param running the id of the post, while GitHub is asked
     * @param note why GitHub refused it, or why there is nothing to post
     */
    record CommitCompose(
            RepoPopup back,
            io.github.jonesbusy.ghluna.github.Commit commit,
            Optional<DiffText.Anchor> line,
            Optional<CommitComment> editing,
            boolean fromRange,
            TextEdit edit,
            boolean discarding,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note)
            implements RepoPopup {

        static CommitCompose of(
                RepoPopup back,
                io.github.jonesbusy.ghluna.github.Commit commit,
                Optional<DiffText.Anchor> line,
                boolean fromRange) {
            return new CommitCompose(
                    back,
                    commit,
                    line,
                    Optional.empty(),
                    fromRange,
                    TextEdit.of(""),
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** One of the user's own comments, its text ready to change, the cursor at its end. */
        static CommitCompose editing(
                RepoPopup back, io.github.jonesbusy.ghluna.github.Commit commit, CommitComment comment) {
            List<String> lines = List.of(comment.body().replace("\r", "").split("\n", -1));
            TextEdit edit =
                    new TextEdit(lines, lines.size() - 1, lines.getLast().length());
            return new CommitCompose(
                    back,
                    commit,
                    Optional.empty(),
                    Optional.of(comment),
                    false,
                    edit,
                    false,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** Whether the editor takes the keys as text: not while the confirmation or GitHub waits. */
        public boolean writing() {
            return !proposed && running.isEmpty();
        }

        /** The text to post, empty when there is nothing but blanks. */
        public Optional<String> text() {
            String text = String.join("\n", edit.lines()).strip();
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }

        /** Whether there is something Esc would lose: new text, or an edit that changed the comment. */
        public boolean changed() {
            return editing.map(
                            comment -> !text().orElse("").equals(comment.body().strip()))
                    .orElse(text().isPresent());
        }

        /** Where the comment goes, in words: {@code src/App.java line 12}, or {@code the whole commit}. */
        public String where() {
            if (editing.isPresent()) {
                return editing.get()
                        .place()
                        .map(place -> place.path() + (place.line() > 0 ? " line " + place.line() : ""))
                        .orElse("the whole commit");
            }
            return line.map(at -> at.path() + " " + at.words()).orElse("the whole commit");
        }

        /** Over {@code value}: what it was opened from, changed by an answer that came meanwhile. */
        CommitCompose withBack(RepoPopup value) {
            return new CommitCompose(
                    value, commit, line, editing, fromRange, edit, discarding, proposed, running, note);
        }

        CommitCompose with(TextEdit value) {
            return new CommitCompose(
                    back, commit, line, editing, fromRange, value, false, false, Optional.empty(), Optional.empty());
        }

        CommitCompose askingToDiscard() {
            return new CommitCompose(back, commit, line, editing, fromRange, edit, true, false, running, note);
        }

        CommitCompose withProposed(boolean value) {
            return new CommitCompose(
                    back, commit, line, editing, fromRange, edit, false, value, running, Optional.empty());
        }

        CommitCompose started(long id) {
            return new CommitCompose(
                    back, commit, line, editing, fromRange, edit, false, false, Optional.of(id), Optional.empty());
        }

        CommitCompose withNote(String value) {
            return new CommitCompose(
                    back, commit, line, editing, fromRange, edit, false, false, Optional.empty(), Optional.of(value));
        }
    }

    /**
     * The re-run of a finished run, chosen with R in the run popup or on the actions tab and waiting for Enter: the job
     * under the cursor, the jobs that failed, or every job. Enter on a choice proposes it, Enter in the confirmation
     * runs it, Esc there comes back to the choices. Esc on the choices goes back to the run, or to the tab it came from.
     *
     * @param back the run popup it came from, and goes back to; its jobs are read while it is open from the tab
     * @param job the finished job under the cursor of the run popup, empty from the tab
     * @param fromList whether R was pressed on the actions tab, where Esc goes back to
     * @param failure why GitHub refused the re-run
     * @param running the request of the re-run once Enter confirmed it
     */
    record Rerun(
            Run back,
            Optional<RunJob> job,
            boolean fromList,
            int cursor,
            boolean proposed,
            Optional<String> failure,
            Optional<Long> running)
            implements RepoPopup {

        /** What runs again. */
        enum Scope {
            JOB,
            FAILED,
            ALL
        }

        static Rerun of(Run back, Optional<RunJob> job, boolean fromList) {
            return new Rerun(back, job, fromList, 0, false, Optional.empty(), Optional.empty());
        }

        /**
         * What can run again, the job under the cursor first: the failed jobs only when some failed, and nothing until
         * the jobs are read.
         */
        List<Scope> choices() {
            if (back.jobs().isEmpty()) {
                return List.of();
            }
            List<Scope> choices = new ArrayList<>();
            job.ifPresent(_ -> choices.add(Scope.JOB));
            if (!failedJobs().isEmpty()) {
                choices.add(Scope.FAILED);
            }
            choices.add(Scope.ALL);
            return List.copyOf(choices);
        }

        /** The jobs of the attempt shown that failed or were cancelled: the ones GitHub's re-run of failed jobs takes. */
        List<RunJob> failedJobs() {
            return back.jobs().orElse(List.of()).stream()
                    .filter(each -> each.outcome() == Check.Outcome.FAILING)
                    .toList();
        }

        /** The choice under the cursor, empty while the jobs are read. */
        Optional<Scope> chosen() {
            List<Scope> choices = choices();
            return choices.isEmpty()
                    ? Optional.empty()
                    : Optional.of(choices.get(Math.min(cursor, choices.size() - 1)));
        }

        Rerun moved(int delta) {
            int last = Math.max(0, choices().size() - 1);
            int next = Math.clamp((long) Math.min(cursor, last) + delta, 0, last);
            return new Rerun(back, job, fromList, next, false, failure, running);
        }

        Rerun proposing(boolean value) {
            return new Rerun(back, job, fromList, cursor, value, Optional.empty(), Optional.empty());
        }

        Rerun withFailure(String message) {
            return new Rerun(back, job, fromList, cursor, false, Optional.of(message), Optional.empty());
        }

        Rerun started(long id) {
            return new Rerun(back, job, fromList, cursor, false, Optional.empty(), Optional.of(id));
        }

        Rerun withBack(Run value) {
            return new Rerun(value, job, fromList, cursor, proposed, failure, running);
        }
    }

    /**
     * The cancel of a queued or running run, proposed with x on the actions tab or in the run popup and waiting for
     * Enter. Esc goes back to where it came from.
     *
     * @param back the run popup it came from, and goes back to; empty from the actions tab
     * @param failure why GitHub refused the cancel
     * @param running the request of the cancel once Enter confirmed it
     */
    record CancelRun(Optional<Run> back, WorkflowRun run, Optional<String> failure, Optional<Long> running)
            implements RepoPopup {

        static CancelRun of(Optional<Run> back, WorkflowRun run) {
            return new CancelRun(back, run, Optional.empty(), Optional.empty());
        }

        CancelRun withFailure(String message) {
            return new CancelRun(back, run, Optional.of(message), Optional.empty());
        }

        CancelRun started(long id) {
            return new CancelRun(back, run, Optional.empty(), Optional.of(id));
        }

        CancelRun withBack(Run value) {
            return new CancelRun(Optional.of(value), run, failure, running);
        }

        /** Whether the confirmation waits for Enter: nothing failed or runs. */
        public boolean proposed() {
            return failure.isEmpty() && running.isEmpty();
        }
    }

    /**
     * The approval of a run GitHub holds for a maintainer: its pull request and the files that pull request changes
     * under {@code .github/} are read first, then the confirmation names them and waits for Enter.
     *
     * @param approval what the confirmation names, once read
     * @param failure why it could not be read, or why GitHub refused the approval
     * @param running the request of the approval once Enter confirmed it
     */
    record ApproveRun(
            long requestId,
            WorkflowRun run,
            Optional<RunApproval> approval,
            Optional<String> failure,
            Optional<Long> running)
            implements RepoPopup {

        static ApproveRun loading(long requestId, WorkflowRun run) {
            return new ApproveRun(requestId, run, Optional.empty(), Optional.empty(), Optional.empty());
        }

        ApproveRun withApproval(RunApproval value) {
            return new ApproveRun(requestId, run, Optional.of(value), Optional.empty(), Optional.empty());
        }

        ApproveRun withFailure(String message) {
            return new ApproveRun(requestId, run, approval, Optional.of(message), Optional.empty());
        }

        ApproveRun started(long id) {
            return new ApproveRun(requestId, run, approval, Optional.empty(), Optional.of(id));
        }

        /** Whether the confirmation waits for Enter: everything is read, and nothing failed or runs. */
        public boolean proposed() {
            return approval.isPresent() && failure.isEmpty() && running.isEmpty();
        }
    }

    /**
     * How the user watches the repository, as GitHub's watch menu offers it, opened with W on any repository tab: its
     * state is read each time. Enter on another state proposes it and the confirmation waits for Enter; Esc there comes
     * back to the list. Once GitHub has it, the popup stays with the new state marked and says so.
     *
     * @param read whether GitHub answered the read, with a state or without one: the states are offered once it did
     * @param current the state GitHub reports, empty when it reports none or is not read yet
     * @param note why it could not be read or changed, or what changed
     * @param proposed whether the state under the cursor waits for Enter in the confirmation
     * @param running the request of the change once Enter confirmed it
     */
    record Watch(
            long requestId,
            boolean read,
            Optional<Subscription> current,
            Optional<AppState.OpenRepo.Note> note,
            int cursor,
            boolean proposed,
            Optional<Long> running)
            implements RepoPopup {

        /** GitHub's order: the default first, then all activity, then ignore. */
        public static final List<Subscription> CHOICES =
                List.of(Subscription.UNSUBSCRIBED, Subscription.SUBSCRIBED, Subscription.IGNORED);

        public Watch {
            cursor = Math.min(Math.max(cursor, 0), CHOICES.size() - 1);
            current = current == null ? Optional.empty() : current;
        }

        static Watch loading(long requestId) {
            return new Watch(requestId, false, Optional.empty(), Optional.empty(), 0, false, Optional.empty());
        }

        /** The state read, or none when GitHub gave none: the cursor starts on the state, else on the first choice. */
        Watch withCurrent(Optional<Subscription> value) {
            return new Watch(
                    requestId, true, value, note, value.map(CHOICES::indexOf).orElse(0), false, Optional.empty());
        }

        /** A refused read or change: nothing waits or runs any more. */
        Watch withFailure(String message) {
            return new Watch(
                    requestId,
                    read,
                    current,
                    Optional.of(AppState.OpenRepo.Note.refused(message)),
                    cursor,
                    false,
                    Optional.empty());
        }

        /** GitHub has the new state: it is the one marked now. */
        Watch changed(Subscription value, String message) {
            return withCurrent(Optional.of(value)).withNote(new AppState.OpenRepo.Note(true, message));
        }

        private Watch withNote(AppState.OpenRepo.Note value) {
            return new Watch(requestId, read, current, Optional.of(value), cursor, proposed, running);
        }

        Watch moved(int delta) {
            return new Watch(requestId, read, current, note, cursor + delta, false, running);
        }

        Watch proposing(boolean value) {
            return new Watch(requestId, read, current, Optional.empty(), cursor, value, running);
        }

        Watch started(long id) {
            return new Watch(requestId, read, current, Optional.empty(), cursor, false, Optional.of(id));
        }

        /** The state under the cursor. */
        public Subscription chosen() {
            return CHOICES.get(cursor);
        }
    }

    /**
     * A line of text typed in a popup, in one field or more: Tab moves to the next field. The fields are short, single
     * lines: a name, an address, a message.
     *
     * @param labels what each field is, shown before it
     * @param values what was typed in each field
     * @param field the field the keys type into
     */
    record LineInput(List<String> labels, List<String> values, int field) {

        public LineInput {
            labels = List.copyOf(labels);
            values = List.copyOf(values);
            field = Clamp.index(field, values.size());
        }

        static LineInput of(String label) {
            return new LineInput(List.of(label), List.of(""), 0);
        }

        static LineInput of(List<String> labels, List<String> values) {
            return new LineInput(labels, values, 0);
        }

        LineInput typed(int codePoint) {
            return withValue(values.get(field) + Character.toString(codePoint));
        }

        LineInput erased() {
            return withValue(AppModel.withoutLast(values.get(field)));
        }

        LineInput withValue(String value) {
            List<String> changed = new ArrayList<>(values);
            changed.set(field, value);
            return new LineInput(labels, changed, field);
        }

        LineInput next() {
            return new LineInput(labels, values, (field + 1) % values.size());
        }

        public String value(int index) {
            return values.get(index).strip();
        }
    }

    /**
     * U on a branch other than the default one: switch to the default branch and update it, or update it and stay. The
     * row chosen is proposed, and the popup waits behind the confirmation.
     */
    record DefaultBranch(List<RepoPlan.Offer> choices, int cursor) implements RepoPopup {

        public DefaultBranch {
            choices = List.copyOf(choices);
            cursor = Clamp.index(cursor, choices.size());
        }

        DefaultBranch moved(int delta) {
            return new DefaultBranch(choices, cursor + delta);
        }

        public RepoPlan.Offer chosen() {
            return choices.get(cursor);
        }
    }

    /**
     * The remote a push goes to, among the clone's remotes: the branch checked out (P), or a tag ({@code tag}, Enter in
     * the tags popup, which is kept to go back to). A blocked remote is listed but refused.
     *
     * @param remotes the clone's remotes, the one a push goes to by default first
     * @param blocked the names of the remotes blocked against pushes
     * @param tag the tag to push and the tags popup it came from, empty for the branch
     * @param chosen the remote picked, while its push waits for Enter
     * @param running the push of a tag, while git runs it
     * @param note why the remote under the cursor was refused
     */
    record PushTarget(
            List<Remote> remotes,
            Set<String> blocked,
            int cursor,
            Optional<Tag> tag,
            Optional<Tags> back,
            Optional<String> chosen,
            Optional<AppState.OpenRepo.Note> note)
            implements RepoPopup {

        public PushTarget {
            remotes = List.copyOf(remotes);
            blocked = Set.copyOf(blocked);
            cursor = Clamp.index(cursor, remotes.size());
        }

        /** Over {@code value}: the tags, changed by an answer that came meanwhile. */
        PushTarget withBack(Tags value) {
            return new PushTarget(remotes, blocked, cursor, tag, Optional.of(value), chosen, note);
        }

        /** The remotes with {@code first} on top, where the cursor starts. */
        static PushTarget of(
                List<Remote> remotes, Set<String> blocked, String first, Optional<Tag> tag, Optional<Tags> back) {
            List<Remote> ordered = new ArrayList<>();
            remotes.stream().filter(remote -> remote.name().equals(first)).forEach(ordered::add);
            remotes.stream().filter(remote -> !remote.name().equals(first)).forEach(ordered::add);
            return new PushTarget(ordered, blocked, 0, tag, back, Optional.empty(), Optional.empty());
        }

        PushTarget moved(int delta) {
            return new PushTarget(remotes, blocked, cursor + delta, tag, back, Optional.empty(), Optional.empty());
        }

        PushTarget choosing(Optional<String> value) {
            return new PushTarget(remotes, blocked, cursor, tag, back, value, Optional.empty());
        }

        PushTarget withNote(AppState.OpenRepo.Note value) {
            return new PushTarget(remotes, blocked, cursor, tag, back, Optional.empty(), Optional.of(value));
        }

        public Optional<Remote> selected() {
            return remotes.isEmpty() ? Optional.empty() : Optional.of(remotes.get(cursor));
        }
    }

    /**
     * The state shared by the stash, remotes and worktrees popups: what git listed, the cursor, a line being typed, the
     * change waiting for Enter and the one git runs.
     *
     * @param requestId the id of the read of the list
     * @param items what git listed, empty until it answers
     * @param failure why git could not list them
     * @param note what the last change did, or why a key was refused
     * @param input the line being typed, while the keys are text
     * @param proposed the change the confirmation asks about
     * @param running the id of the change git runs
     */
    record ListState<T>(
            long requestId,
            Optional<List<T>> items,
            int cursor,
            Optional<String> failure,
            Optional<AppState.OpenRepo.Note> note,
            Optional<LineInput> input,
            Optional<CloneChange> proposed,
            Optional<Long> running) {

        public ListState {
            items = items.map(List::copyOf);
        }

        static <T> ListState<T> loading(long requestId) {
            return new ListState<>(
                    requestId,
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        /** The list read again after a change: the old one stays until the answer, with the change's note. */
        ListState<T> rereading(long id, AppState.OpenRepo.Note value) {
            return new ListState<>(
                    id,
                    items,
                    cursor,
                    Optional.empty(),
                    Optional.of(value),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        ListState<T> withItems(List<T> value) {
            return new ListState<>(
                    requestId, Optional.of(value), cursor, Optional.empty(), note, input, proposed, running);
        }

        ListState<T> withFailure(String value) {
            return new ListState<>(requestId, items, cursor, Optional.of(value), note, input, proposed, running);
        }

        ListState<T> withNote(AppState.OpenRepo.Note value) {
            return new ListState<>(
                    requestId, items, cursor, failure, Optional.of(value), input, Optional.empty(), Optional.empty());
        }

        ListState<T> movedTo(int value) {
            return new ListState<>(requestId, items, value, failure, Optional.empty(), input, proposed, running);
        }

        /** The cursor moved with the row it is on, which another row pushed down or up: the note stays. */
        ListState<T> shifted(int delta) {
            return new ListState<>(requestId, items, cursor + delta, failure, note, input, proposed, running);
        }

        ListState<T> withInput(Optional<LineInput> value) {
            return new ListState<>(requestId, items, cursor, failure, Optional.empty(), value, proposed, running);
        }

        ListState<T> proposing(Optional<CloneChange> value) {
            return new ListState<>(requestId, items, cursor, failure, Optional.empty(), input, value, running);
        }

        ListState<T> started(long id) {
            return new ListState<>(
                    requestId,
                    items,
                    cursor,
                    failure,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(id));
        }

        public List<T> list() {
            return items.orElse(List.of());
        }

        /** The line on screen: it waits, hidden, behind the confirmation of the change it makes. */
        public Optional<LineInput> typed() {
            return proposed.isPresent() ? Optional.empty() : input;
        }
    }

    /**
     * The stashes of the clone (z): the first row stashes the changes when there are any, then the stashes, the newest
     * first. Enter on a stash shows its diff, held in {@code diff}.
     *
     * @param changes the files the clone changes, which the first row stashes
     * @param untracked whether a new stash takes the untracked files too
     */
    record Stashes(ListState<GitStash> list, int changes, boolean untracked, Optional<PullPopup.Diff> diff)
            implements RepoPopup {

        static Stashes loading(long requestId, int changes) {
            return new Stashes(ListState.loading(requestId), changes, true, Optional.empty());
        }

        Stashes with(ListState<GitStash> value) {
            return new Stashes(value, changes, untracked, diff);
        }

        /** The cursor stays on its stash when the first row, which stashes the changes, comes or goes. */
        Stashes withChanges(int value) {
            Stashes next = new Stashes(list, value, untracked, diff);
            if (selected().isEmpty() || next.offersStash() == offersStash()) {
                return next;
            }
            return next.with(list.shifted(next.offersStash() ? 1 : -1));
        }

        Stashes toggledUntracked() {
            return new Stashes(list, changes, !untracked, diff);
        }

        Stashes withDiff(Optional<PullPopup.Diff> value) {
            return new Stashes(list, changes, untracked, value);
        }

        /** Whether the first row stashes the changes. */
        public boolean offersStash() {
            return changes > 0;
        }

        public int rows() {
            return list.list().size() + (offersStash() ? 1 : 0);
        }

        public int cursor() {
            return Clamp.index(list.cursor(), rows());
        }

        public boolean onNew() {
            return offersStash() && cursor() == 0;
        }

        public Optional<GitStash> selected() {
            int index = cursor() - (offersStash() ? 1 : 0);
            return index < 0 || index >= list.list().size()
                    ? Optional.empty()
                    : Optional.of(list.list().get(index));
        }
    }

    /**
     * A remote the remotes popup offers to add: the user's fork, or the parent of a fork.
     *
     * @param why what it is, in words
     */
    record RemoteSuggestion(String name, String url, String why) {}

    /**
     * The remotes of the clone (E): each with its addresses and whether pushes to it are blocked, then the remotes worth
     * adding.
     *
     * @param named the remote that names the repository, which is never removed
     */
    record Remotes(ListState<GitRemote> list, List<RemoteSuggestion> suggestions, Optional<String> named)
            implements RepoPopup {

        public Remotes {
            suggestions = List.copyOf(suggestions);
        }

        static Remotes loading(long requestId, List<RemoteSuggestion> suggestions, Optional<String> named) {
            return new Remotes(ListState.loading(requestId), suggestions, named);
        }

        Remotes with(ListState<GitRemote> value) {
            return new Remotes(value, suggestions, named);
        }

        /** The suggestions no remote has yet, by name or by address. */
        public List<RemoteSuggestion> offered() {
            return suggestions.stream()
                    .filter(suggestion -> list.list().stream()
                            .noneMatch(remote -> remote.name().equals(suggestion.name())
                                    || sameRepo(remote.url(), suggestion.url())))
                    .toList();
        }

        private static boolean sameRepo(String one, String other) {
            Optional<RepoRef> repo = GitHubRemotes.fromUrl(one);
            return repo.isPresent() && repo.equals(GitHubRemotes.fromUrl(other));
        }

        public int rows() {
            return list.list().size() + offered().size();
        }

        public int cursor() {
            return Clamp.index(list.cursor(), rows());
        }

        public Optional<GitRemote> selected() {
            return cursor() < list.list().size() ? Optional.of(list.list().get(cursor())) : Optional.empty();
        }

        public Optional<RemoteSuggestion> suggestion() {
            int index = cursor() - list.list().size();
            List<RemoteSuggestion> offered = offered();
            return index >= 0 && index < offered.size() ? Optional.of(offered.get(index)) : Optional.empty();
        }
    }

    /**
     * The worktrees of the clone (Y), the main one first. {@code branches} are the clone's branch names, so a typed name
     * that has none creates a branch, and Tab completes one.
     *
     * @param here the folder the overview shows, which is never removed
     * @param hereReal {@code here} resolved once, when the list arrives; a worktree's real folder is in {@code real}
     * @param real each worktree's real folder, resolved once, when the list arrives: a draw never touches the disk
     * @param marked the folders marked with space, to remove together
     * @param progress how many of a removal are done, once git has started it
     * @param folders where a new worktree goes
     */
    record Worktrees(
            ListState<GitWorktree> list,
            List<String> branches,
            Path here,
            Path hereReal,
            Map<Path, Path> real,
            List<Path> marked,
            Optional<Progress> progress,
            WorktreeFolders folders)
            implements RepoPopup {

        public Worktrees {
            branches = List.copyOf(branches);
            real = Map.copyOf(real);
            marked = List.copyOf(marked);
        }

        /** Of a removal: {@code done} of {@code total} worktrees have ended. */
        public record Progress(int done, int total) {}

        static Worktrees loading(long requestId, Path here, WorktreeFolders folders) {
            return new Worktrees(
                    ListState.loading(requestId),
                    List.of(),
                    here,
                    here.toAbsolutePath().normalize(),
                    Map.of(),
                    List.of(),
                    Optional.empty(),
                    folders);
        }

        Worktrees with(ListState<GitWorktree> value) {
            return new Worktrees(value, branches, here, hereReal, real, marked, progress, folders);
        }

        Worktrees withMarked(List<Path> value) {
            return new Worktrees(list, branches, here, hereReal, real, value, progress, folders);
        }

        Worktrees withProgress(Optional<Progress> value) {
            return new Worktrees(list, branches, here, hereReal, real, marked, value, folders);
        }

        /**
         * The list git just gave: every folder is resolved here, once, and a mark stays only on a folder still listed.
         */
        Worktrees arrived(List<GitWorktree> items, List<String> names) {
            Map<Path, Path> resolved = new HashMap<>();
            for (GitWorktree worktree : items) {
                resolved.put(worktree.path(), realOf(worktree.path()));
            }
            List<Path> kept = marked.stream().filter(resolved::containsKey).toList();
            return new Worktrees(list.withItems(items), names, here, realOf(here), resolved, kept, progress, folders);
        }

        public int cursor() {
            return Clamp.index(list.cursor(), list.list().size());
        }

        public Optional<GitWorktree> selected() {
            return list.list().isEmpty()
                    ? Optional.empty()
                    : Optional.of(list.list().get(cursor()));
        }

        /** Whether {@code worktree} is the folder on screen. */
        public boolean isHere(GitWorktree worktree) {
            return hereReal.equals(real.getOrDefault(
                    worktree.path(), worktree.path().toAbsolutePath().normalize()));
        }

        /** Whether space marked {@code worktree}. */
        public boolean isMarked(GitWorktree worktree) {
            return marked.contains(worktree.path());
        }

        /** The worktrees space marked, in the list's order. */
        public List<GitWorktree> markedWorktrees() {
            return list.list().stream().filter(this::isMarked).toList();
        }

        /** What Delete removes: the marked worktrees, or the one under the cursor when none is marked. */
        public List<GitWorktree> targets() {
            List<GitWorktree> marking = markedWorktrees();
            return marking.isEmpty() ? selected().map(List::of).orElse(List.of()) : marking;
        }

        /** The marks with {@code worktrees} marked, or unmarked when {@code mark} is false. */
        Worktrees withMarks(List<GitWorktree> worktrees, boolean mark) {
            List<Path> next = new ArrayList<>(marked);
            List<Path> paths = worktrees.stream().map(GitWorktree::path).toList();
            next.removeAll(paths);
            if (mark) {
                next.addAll(paths);
            }
            return withMarked(next);
        }

        /** The real folder of {@code path}, or its normalised form when git's folder is gone. */
        static Path realOf(Path path) {
            try {
                return path.toRealPath();
            } catch (IOException | RuntimeException unreadable) {
                return path.toAbsolutePath().normalize();
            }
        }

        /** Where a new worktree for {@code branch} goes: in the folder of this clone's worktrees. */
        public Optional<Path> folderFor(String branch) {
            return list.list().stream()
                    .filter(GitWorktree::main)
                    .findFirst()
                    .map(main -> folders.of(main.path()).resolve(branch.replace('/', '-')));
        }

        /** The first branch whose name starts with what was typed, for Tab. */
        public Optional<String> completion(String typed) {
            return branches.stream()
                    .filter(branch -> branch.startsWith(typed) && !branch.equals(typed))
                    .findFirst();
        }
    }

    /** Whether the popup only reads: it stays open while a change is proposed on the repository. */
    default boolean readOnly() {
        return switch (this) {
            case File _,
                    FindFile _,
                    Search _,
                    Changes _,
                    History _,
                    CloneGraph _,
                    GitDetails _,
                    Compare _,
                    GitHubBranches _,
                    Workflows _,
                    Run _,
                    ReleasePage _,
                    Stacks _ -> true;
            case Security security -> security.dismissal().isEmpty();
            default -> false;
        };
    }

    /**
     * The stacks of pull requests of the repository, from {@code K} on the pull requests tab: open ones first, merged or
     * closed ones once {@code c} asks for them. Enter opens the stack popup over its top pull request.
     *
     * @param requestId the read the answer must carry
     * @param stacks empty while GitHub is asked
     * @param more whether GitHub holds more than were read
     * @param cursor the row under the cursor, among the stacks shown
     * @param closed whether the stacks no longer open show too
     */
    record Stacks(
            long requestId,
            Optional<List<StackClient.Entry>> stacks,
            Optional<String> failure,
            boolean more,
            int cursor,
            boolean closed)
            implements RepoPopup {

        public Stacks {
            stacks = stacks.map(List::copyOf);
            cursor = Math.max(0, cursor);
        }

        static Stacks loading(long requestId, boolean closed) {
            return new Stacks(requestId, Optional.empty(), Optional.empty(), false, 0, closed);
        }

        /** The stacks shown: the open ones, newest first, then the others when {@code closed} asks for them. */
        List<StackClient.Entry> shown() {
            List<StackClient.Entry> all = stacks.orElse(List.of());
            List<StackClient.Entry> shown = new ArrayList<>();
            all.stream()
                    .filter(entry -> entry.stack().open())
                    .sorted(Comparator.comparing(StackClient.Entry::createdAt).reversed())
                    .forEach(shown::add);
            if (closed) {
                all.stream()
                        .filter(entry -> !entry.stack().open())
                        .sorted(Comparator.comparing(StackClient.Entry::createdAt)
                                .reversed())
                        .forEach(shown::add);
            }
            return shown;
        }

        /** How many stacks {@code closed} hides. */
        int hidden() {
            return closed
                    ? 0
                    : (int) stacks.orElse(List.of()).stream()
                            .filter(entry -> !entry.stack().open())
                            .count();
        }

        Optional<StackClient.Entry> selected() {
            List<StackClient.Entry> shown = shown();
            return shown.isEmpty() ? Optional.empty() : Optional.of(shown.get(Math.min(cursor, shown.size() - 1)));
        }

        Stacks moved(int delta) {
            int size = shown().size();
            return new Stacks(requestId, stacks, failure, more, Clamp.index(cursor + delta, size), closed);
        }

        Stacks withClosed(boolean value) {
            return new Stacks(requestId, stacks, failure, more, 0, value);
        }

        /** GitHub's stacks, the cursor on the stack it was on when it is still listed. */
        Stacks answered(StackClient.Listed listed) {
            Optional<Integer> chosen = selected().map(entry -> entry.stack().number());
            Stacks next = new Stacks(
                    requestId, Optional.of(listed.stacks()), Optional.empty(), listed.more(), cursor, closed);
            List<Integer> numbers =
                    next.shown().stream().map(entry -> entry.stack().number()).toList();
            int row = chosen.map(numbers::indexOf).orElse(-1);
            return row < 0 ? next : next.moved(row - cursor);
        }

        Stacks failed(String message) {
            return new Stacks(requestId, stacks, Optional.of(message), more, cursor, closed);
        }
    }

    /**
     * What the clone changes against its last commit, staged or not, with its untracked files: the pull request's diff
     * popup, read from git each time it opens.
     */
    record Changes(PullPopup.Diff diff) implements RepoPopup {

        static Changes loading(long requestId) {
            return new Changes(PullPopup.Diff.loading(requestId));
        }
    }

    /** A list of commits over the overview, read a page at a time, which / searches: GitHub's or the clone's. */
    sealed interface CommitLog extends RepoPopup {

        PullPopup.Commits commits();

        boolean more();

        Optional<Long> reading();

        Optional<CommitSearch> search();

        /** The branches and tags on each commit, by its hash. */
        Map<String, List<GitLog.Ref>> names();

        /** The tags known, the newest first, those on commits not read yet included. */
        List<GitLog.Ref> tagRefs();

        /** Whether the messages of the commits not read yet can be searched. */
        boolean searchable();

        CommitLog with(PullPopup.Commits value);

        CommitLog withSearch(Optional<CommitSearch> value);

        /** The same list knowing what points to commits a search found. */
        CommitLog withNames(Map<String, List<GitLog.Ref>> found);

        default List<io.github.jonesbusy.ghluna.github.Commit> read() {
            return commits().commits().orElse(List.of());
        }

        /** The list as it shows: the commits found, with their own cursor, during a search. */
        default PullPopup.Commits shown() {
            return search().map(search -> commits().showing(search.matches(), search.cursor()))
                    .orElse(commits());
        }

        default boolean typing() {
            return search().filter(CommitSearch::typing).isPresent();
        }

        default boolean filtered() {
            return search().filter(CommitSearch::filters).isPresent();
        }

        default CommitLog searching(UnaryOperator<CommitSearch> change) {
            return withSearch(search().map(change).map(search -> search.matching(read(), names())));
        }

        /** The keys / and Enter: the keyword typed on, or left as it is; a blank one ends the search. */
        default CommitLog typing(boolean value) {
            if (search().isEmpty()) {
                return value && commits().commits().isPresent()
                        ? withSearch(
                                Optional.of(CommitSearch.over(read(), commits().cursor())))
                        : this;
            }
            return !value && !filtered() ? unsearched() : withSearch(search().map(search -> search.typing(value)));
        }

        /** The whole list again, the cursor on the commit found when the list has it. */
        default CommitLog unsearched() {
            int cursor = CommitSearch.indexOf(read(), search().flatMap(CommitSearch::chosen))
                    .orElse(commits().cursor());
            return with(commits().moved(cursor - commits().cursor())).withSearch(Optional.empty());
        }

        default CommitLog moved(int delta) {
            CommitLog settled = typing(false);
            return settled.search().isPresent()
                    ? settled.withSearch(settled.search().map(search -> search.moved(delta)))
                    : settled.with(settled.commits().moved(delta));
        }

        /**
         * Whether the next page should be asked now: the cursor is on the last commit shown and there is more. Once the
         * messages are searched, their own pages reach the older commits.
         */
        default boolean wantsMore() {
            return more()
                    && reading().isEmpty()
                    && !read().isEmpty()
                    && search().map(search -> search.atEnd() && !search.older().messages())
                            .orElse(commits().cursor() == read().size() - 1);
        }

        /** Whether the search has a next page to ask now. */
        default boolean wantsMoreFound() {
            return search().filter(search -> search.atEnd()
                            && search.older().more()
                            && search.older().reading().isEmpty())
                    .isPresent();
        }

        /** The tags the search finds on commits not read yet. */
        default List<GitLog.Ref> unreadTags() {
            return search().filter(CommitSearch::filters)
                    .map(search -> search.unread(tagRefs(), read(), names()))
                    .orElse(List.of());
        }

        default CommitLog counted(String sha, int count) {
            return with(commits().counted(sha, count))
                    .withSearch(search().map(search ->
                            search.counted(commit -> commit.sha().equals(sha) ? commit.withComments(count) : commit)));
        }
    }

    /**
     * The tags of the repository, read from GitHub a page at a time beside the commits, the newest first.
     *
     * @param reading the read of a page, while it runs
     * @param names the tags on each commit, by its hash
     * @param next the cursor of the page after the ones read
     */
    record HistoryTags(
            Optional<Long> reading,
            List<Tag> tags,
            Map<String, List<GitLog.Ref>> names,
            int pages,
            Optional<String> next) {

        /** The pages read of the {@link PullClient#PAGE_LIMIT} newest tags each: a repository may have thousands. */
        static final int MAX_PAGES = 10;

        static final HistoryTags NONE = new HistoryTags(Optional.empty(), List.of(), Map.of(), 0, Optional.empty());

        public HistoryTags {
            tags = List.copyOf(tags);
            names = Map.copyOf(names);
        }

        HistoryTags reading(long requestId) {
            return new HistoryTags(Optional.of(requestId), tags, names, pages, next);
        }

        /** Read again from the first page, the tags shown until it answers. */
        HistoryTags outdated() {
            return new HistoryTags(Optional.empty(), tags, names, 0, Optional.empty());
        }

        HistoryTags withPage(BranchClient.TagPage page) {
            List<Tag> all = new ArrayList<>(pages == 0 ? List.of() : tags);
            all.addAll(page.tags());
            Map<String, List<GitLog.Ref>> named = new HashMap<>();
            all.forEach(tag ->
                    named.computeIfAbsent(tag.commit(), _ -> new ArrayList<>()).add(ref(tag)));
            return new HistoryTags(Optional.empty(), all, named, pages + 1, page.next());
        }

        HistoryTags failed() {
            return new HistoryTags(Optional.empty(), tags, names, pages, next);
        }

        boolean wantsMore() {
            return next.isPresent() && pages < MAX_PAGES;
        }

        /** Whether GitHub has older tags that are not read. */
        boolean cut() {
            return next.isPresent() && reading.isEmpty();
        }

        static GitLog.Ref ref(Tag tag) {
            return new GitLog.Ref(GitLog.Kind.TAG, tag.name(), false);
        }
    }

    /**
     * The commits of a branch, newest first, read a page at a time: the next page is asked once the cursor reaches the
     * last commit read. Enter opens the diff of one, as the commits of a pull request do.
     *
     * @param commits the commits read, the cursor and the diff of one; its request id is the first page's
     * @param pages the pages read so far
     * @param more whether GitHub has a page after them
     * @param reading the read of the next page, while it runs
     * @param graph the lanes of the commits read
     * @param graphShown whether the graph is drawn beside them
     * @param searchable whether GitHub's commit search covers the branch: the default one of a repository not forked
     * @param tags the tags of the repository, which fill in after the commits
     */
    record History(
            String branch,
            PullPopup.Commits commits,
            int pages,
            boolean more,
            Optional<Long> reading,
            CommitGraph graph,
            boolean graphShown,
            boolean searchable,
            HistoryTags tags,
            Optional<CommitSearch> search)
            implements CommitLog {

        static History loading(long requestId, long rollupsId, String branch, boolean graphShown, boolean searchable) {
            return new History(
                    branch,
                    PullPopup.Commits.loading(requestId, rollupsId),
                    0,
                    false,
                    Optional.empty(),
                    CommitGraph.EMPTY,
                    graphShown,
                    searchable,
                    HistoryTags.NONE,
                    Optional.empty());
        }

        /**
         * The commits of the next page after the ones read, the cursor where it was. A push between two pages shifts them:
         * the commits read already are not listed twice.
         */
        History withPage(CommitClient.CommitPage page) {
            List<io.github.jonesbusy.ghluna.github.Commit> next = graph.unseen(page.commits());
            List<io.github.jonesbusy.ghluna.github.Commit> all =
                    new ArrayList<>(commits.commits().orElse(List.of()));
            all.addAll(next);
            return new History(
                            branch,
                            commits.withCommits(all),
                            pages + 1,
                            page.more(),
                            Optional.empty(),
                            graph.with(next),
                            graphShown,
                            searchable,
                            tags,
                            search)
                    .found();
        }

        History withFailure(String message) {
            return new History(
                    branch,
                    commits.withFailure(message),
                    pages,
                    more,
                    Optional.empty(),
                    graph,
                    graphShown,
                    searchable,
                    tags,
                    search);
        }

        History reading(long requestId) {
            return new History(
                    branch, commits, pages, more, Optional.of(requestId), graph, graphShown, searchable, tags, search);
        }

        @Override
        public History with(PullPopup.Commits value) {
            return new History(branch, value, pages, more, reading, graph, graphShown, searchable, tags, search);
        }

        boolean waitsFor(long requestId) {
            return reading.equals(Optional.of(requestId)) || (pages == 0 && commits.requestId() == requestId);
        }

        History withGraphShown(boolean value) {
            return new History(branch, commits, pages, more, reading, graph, value, searchable, tags, search);
        }

        boolean waitsForFirstPage() {
            return commits.commits().isEmpty() && commits.failure().isEmpty();
        }

        /** The search over the commits and tags as they are now. */
        private History found() {
            return withSearch(search.map(value -> value.matching(read(), names())));
        }

        History withTags(HistoryTags value) {
            return new History(branch, commits, pages, more, reading, graph, graphShown, searchable, value, search)
                    .found();
        }

        @Override
        public History withSearch(Optional<CommitSearch> value) {
            return new History(branch, commits, pages, more, reading, graph, graphShown, searchable, tags, value);
        }

        @Override
        public Map<String, List<GitLog.Ref>> names() {
            return tags.names();
        }

        /** The tags know every commit they are on: a search brings no other name. */
        @Override
        public History withNames(Map<String, List<GitLog.Ref>> found) {
            return this;
        }

        @Override
        public List<GitLog.Ref> tagRefs() {
            return tags.tags().stream().map(HistoryTags::ref).toList();
        }
    }

    /**
     * The commits of a clone as git has them, pushed or not: every branch and tag together, or {@code only} one. It is
     * the other side of the {@link History}, which Tab shows, and it is read a page at a time as the history is.
     *
     * @param names the branches and tags on each commit, by its hash
     * @param cut the commits after which a shallow clone has no history
     * @param refs the branches and tags to choose from
     * @param picking the choice of one, while it is open over the commits
     * @param search the search over the commits, while there is one
     * @param back the history Tab came from, to go back to as it was
     */
    record CloneGraph(
            PullPopup.Commits commits,
            Optional<GitLog.Ref> only,
            int pages,
            boolean more,
            Optional<Long> reading,
            CommitGraph graph,
            boolean graphShown,
            Map<String, List<GitLog.Ref>> names,
            Set<String> cut,
            List<GitLog.Ref> refs,
            Optional<RefPicker> picking,
            Optional<CommitSearch> search,
            Optional<History> back)
            implements CommitLog {

        static CloneGraph loading(
                long requestId, Optional<GitLog.Ref> only, boolean graphShown, Optional<History> back) {
            return new CloneGraph(
                    // No checks are read for a commit GitHub may not have: no request has that id
                    PullPopup.Commits.loading(requestId, 0),
                    only,
                    0,
                    false,
                    Optional.empty(),
                    CommitGraph.EMPTY,
                    graphShown,
                    Map.of(),
                    Set.of(),
                    List.of(),
                    Optional.empty(),
                    Optional.empty(),
                    back);
        }

        /** The next page after the ones read. A ref moved since shifts the pages: a commit is listed once. */
        CloneGraph withPage(GitLog page) {
            List<io.github.jonesbusy.ghluna.github.Commit> next = graph.unseen(page.commits());
            List<io.github.jonesbusy.ghluna.github.Commit> all =
                    new ArrayList<>(commits.commits().orElse(List.of()));
            all.addAll(next);
            Map<String, List<GitLog.Ref>> named = new HashMap<>(names);
            named.putAll(page.names());
            CloneGraph read = new CloneGraph(
                    commits.withCommits(all),
                    only,
                    pages + 1,
                    page.more(),
                    Optional.empty(),
                    graph.with(next),
                    graphShown,
                    Map.copyOf(named),
                    page.cut(),
                    page.refs(),
                    picking,
                    search,
                    back);
            return read.withSearch(search.map(value -> value.matching(read.read(), read.names())));
        }

        CloneGraph withFailure(String message) {
            return new CloneGraph(
                    commits.withFailure(message),
                    only,
                    pages,
                    more,
                    Optional.empty(),
                    graph,
                    graphShown,
                    names,
                    cut,
                    refs,
                    picking,
                    search,
                    back);
        }

        CloneGraph reading(long requestId) {
            return new CloneGraph(
                    commits,
                    only,
                    pages,
                    more,
                    Optional.of(requestId),
                    graph,
                    graphShown,
                    names,
                    cut,
                    refs,
                    picking,
                    search,
                    back);
        }

        @Override
        public CloneGraph with(PullPopup.Commits value) {
            return new CloneGraph(
                    value, only, pages, more, reading, graph, graphShown, names, cut, refs, picking, search, back);
        }

        CloneGraph withGraphShown(boolean value) {
            return new CloneGraph(
                    commits, only, pages, more, reading, graph, value, names, cut, refs, picking, search, back);
        }

        CloneGraph withBack(History value) {
            return new CloneGraph(
                    commits,
                    only,
                    pages,
                    more,
                    reading,
                    graph,
                    graphShown,
                    names,
                    cut,
                    refs,
                    picking,
                    search,
                    Optional.of(value));
        }

        CloneGraph picking(Optional<RefPicker> value) {
            return new CloneGraph(
                    commits, only, pages, more, reading, graph, graphShown, names, cut, refs, value, search, back);
        }

        boolean waitsFor(long requestId) {
            return reading.equals(Optional.of(requestId)) || (pages == 0 && commits.requestId() == requestId);
        }

        @Override
        public CloneGraph withSearch(Optional<CommitSearch> value) {
            return new CloneGraph(
                    commits, only, pages, more, reading, graph, graphShown, names, cut, refs, picking, value, back);
        }

        @Override
        public CloneGraph withNames(Map<String, List<GitLog.Ref>> found) {
            Map<String, List<GitLog.Ref>> named = new HashMap<>(names);
            named.putAll(found);
            return new CloneGraph(
                    commits,
                    only,
                    pages,
                    more,
                    reading,
                    graph,
                    graphShown,
                    Map.copyOf(named),
                    cut,
                    refs,
                    picking,
                    search,
                    back);
        }

        @Override
        public List<GitLog.Ref> tagRefs() {
            return refs.stream().filter(ref -> ref.kind() == GitLog.Kind.TAG).toList();
        }

        /** Git searches the whole history of the clone. */
        @Override
        public boolean searchable() {
            return true;
        }

        /** The rows of the picker: every branch and tag together, the checked-out branch, then the others. */
        List<Optional<GitLog.Ref>> choices() {
            String typed = picking.map(RefPicker::filter).orElse("").toLowerCase(Locale.ROOT);
            List<Optional<GitLog.Ref>> choices = new ArrayList<>();
            if (typed.isEmpty()) {
                choices.add(Optional.empty());
            }
            refs.stream()
                    .filter(ref -> ref.name().toLowerCase(Locale.ROOT).contains(typed))
                    .sorted(Comparator.comparing(ref -> !ref.head()))
                    .map(Optional::of)
                    .forEach(choices::add);
            return choices;
        }

        int pickerCursor() {
            return Math.min(
                    picking.map(RefPicker::cursor).orElse(0),
                    Math.max(0, choices().size() - 1));
        }

        CloneGraph pickerMoved(int delta) {
            int last = Math.max(0, choices().size() - 1);
            return picking(picking.map(picker ->
                    new RefPicker(picker.filter(), Math.min(Math.max(pickerCursor() + delta, 0), last))));
        }

        CloneGraph pickerFiltered(String filter) {
            return picking(Optional.of(new RefPicker(filter, 0)));
        }
    }

    /**
     * What git knows of the repository: its figures, from the clone or from GitHub, and on a second tab the
     * configuration of a clone.
     *
     * @param done whether every figure that can be read was: until then a missing one is still coming
     * @param cloned whether there is a clone, whose configuration can be listed
     * @param config the configuration, once its tab was opened
     * @param onConfig whether its tab is on view
     */
    record GitDetails(
            long requestId,
            Optional<RepoStats> stats,
            boolean done,
            Optional<String> failure,
            boolean cloned,
            Optional<Config> config,
            boolean onConfig)
            implements RepoPopup {

        static GitDetails loading(long requestId, boolean cloned) {
            return new GitDetails(
                    requestId, Optional.empty(), false, Optional.empty(), cloned, Optional.empty(), false);
        }

        GitDetails withStats(RepoStats value, boolean last) {
            return new GitDetails(requestId, Optional.of(value), last, Optional.empty(), cloned, config, onConfig);
        }

        GitDetails withFailure(String message) {
            return new GitDetails(requestId, stats, true, Optional.of(message), cloned, config, onConfig);
        }

        GitDetails with(Config value) {
            return new GitDetails(requestId, stats, done, failure, cloned, Optional.of(value), onConfig);
        }

        GitDetails showing(boolean configTab) {
            return new GitDetails(requestId, stats, done, failure, cloned, config, configTab);
        }

        /** The configuration, while its tab is on view. */
        Optional<Config> shownConfig() {
            return config.filter(_ -> onConfig);
        }

        boolean typing() {
            return shownConfig().filter(Config::typing).isPresent();
        }
    }

    /**
     * The commits of the repository over time and by person, in one period. The whole history is read at once, so another
     * period asks GitHub for nothing.
     *
     * @param requestId id of the read still running, or 0: an answer with another id is dropped
     * @param history what GitHub last counted; a new read keeps it until its own answer
     * @param counting whether GitHub was still counting when it was last asked
     * @param figures what {@code history} says of {@code period}
     * @param scroll the first person shown
     */
    record CommitActivity(
            long requestId,
            Optional<Activity> history,
            boolean counting,
            Optional<String> failure,
            Activity.Period period,
            Optional<Figures> figures,
            int scroll)
            implements RepoPopup {

        /**
         * What the popup shows of one period, worked out once and not on every frame.
         *
         * @param people those who committed in the period, the most commits first
         * @param everyone how many people have a commit in any period: the popup keeps the room for them all
         * @param listed how many contributors GitHub gave when it left some out
         */
        record Figures(
                int commits,
                Optional<Activity.Week> busiest,
                List<Activity.Week> weeks,
                List<Activity.Ranked> people,
                int everyone,
                OptionalInt listed) {

            static Figures of(Activity history, Activity.Period period, LocalDate today) {
                return new Figures(
                        history.commits(period, today),
                        history.busiest(period, today),
                        history.weeks(period, today),
                        history.ranking(period, today),
                        history.ranking(Activity.Period.ALL, today).size(),
                        history.contributorsCut()
                                ? OptionalInt.of(history.people().size())
                                : OptionalInt.empty());
            }
        }

        static CommitActivity loading(long requestId) {
            return new CommitActivity(
                    requestId,
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    Activity.Period.LAST_YEAR,
                    Optional.empty(),
                    0);
        }

        boolean loading() {
            return requestId != 0;
        }

        CommitActivity rereading(long id) {
            return new CommitActivity(id, history, false, Optional.empty(), period, figures, scroll);
        }

        CommitActivity answered(Activity value, LocalDate today) {
            return new CommitActivity(
                    0,
                    Optional.of(value),
                    false,
                    Optional.empty(),
                    period,
                    Optional.of(Figures.of(value, period, today)),
                    scroll);
        }

        CommitActivity stillCounting() {
            return new CommitActivity(0, history, true, Optional.empty(), period, figures, scroll);
        }

        CommitActivity failed(String message) {
            return new CommitActivity(0, history, false, Optional.of(message), period, figures, scroll);
        }

        /** The period {@code delta} further, from its first person. */
        CommitActivity turned(int delta, LocalDate today) {
            Activity.Period[] all = Activity.Period.values();
            Activity.Period next = all[Math.floorMod(period.ordinal() + delta, all.length)];
            return new CommitActivity(
                    requestId,
                    history,
                    counting,
                    failure,
                    next,
                    history.map(value -> Figures.of(value, next, today)),
                    0);
        }

        CommitActivity scrolledTo(int value) {
            return new CommitActivity(requestId, history, counting, failure, period, figures, value);
        }
    }

    /** The settings of a clone, narrowed by the words of {@code filter} in a name, a value or a scope. */
    record Config(
            long requestId,
            Optional<List<GitSetting>> settings,
            Optional<String> failure,
            String filter,
            boolean typing,
            int cursor) {

        static Config loading(long requestId) {
            return new Config(requestId, Optional.empty(), Optional.empty(), "", false, 0);
        }

        Config withSettings(List<GitSetting> value) {
            return new Config(requestId, Optional.of(List.copyOf(value)), Optional.empty(), filter, typing, cursor);
        }

        Config withFailure(String message) {
            return new Config(requestId, settings, Optional.of(message), filter, typing, cursor);
        }

        Config withFilter(String value) {
            return new Config(requestId, settings, failure, value, typing, 0);
        }

        Config typing(boolean value) {
            return new Config(requestId, settings, failure, filter, value, cursor);
        }

        List<GitSetting> shown() {
            List<String> words = Stream.of(filter.toLowerCase(Locale.ROOT).split("\\s+"))
                    .filter(word -> !word.isEmpty())
                    .toList();
            return settings.orElse(List.of()).stream()
                    .filter(setting -> {
                        String text = (setting.line() + " " + setting.scope()).toLowerCase(Locale.ROOT);
                        return words.stream().allMatch(text::contains);
                    })
                    .toList();
        }

        Config moved(int delta) {
            int last = Math.max(0, shown().size() - 1);
            return new Config(
                    requestId, settings, failure, filter, typing, Math.min(Math.max(cursor + delta, 0), last));
        }

        Optional<GitSetting> selected() {
            List<GitSetting> shown = shown();
            return shown.isEmpty() ? Optional.empty() : Optional.of(shown.get(Math.min(cursor, shown.size() - 1)));
        }
    }

    /** The branch or tag being chosen for the clone's graph: typing filters. */
    record RefPicker(String filter, int cursor) {}

    /**
     * Two refs compared on GitHub, {@code base...head}: the commits of the head that the base lacks, newest first, read
     * as the history reads a branch's. Enter opens one commit's diff; {@code v} the diff of the whole comparison, the files
     * GitHub sent with it.
     *
     * @param commits the commits read, the cursor and the diff shown; its request id is the comparison's
     * @param comparison GitHub's answer, empty while it is asked
     * @param reading the read of older commits, while it runs
     * @param back the history the comparison was opened from, shown again by Esc
     */
    record Compare(
            String base,
            String head,
            PullPopup.Commits commits,
            Optional<Comparison> comparison,
            Optional<Long> reading,
            History back)
            implements RepoPopup {

        static Compare loading(long requestId, long rollupsId, String base, String head, History back) {
            return new Compare(
                    base,
                    head,
                    PullPopup.Commits.loading(requestId, rollupsId),
                    Optional.empty(),
                    Optional.empty(),
                    back);
        }

        long requestId() {
            return commits.requestId();
        }

        Compare withComparison(Comparison value) {
            return new Compare(
                    base, head, commits.withCommits(value.commits()), Optional.of(value), Optional.empty(), back);
        }

        Compare withFailure(String message) {
            return new Compare(base, head, commits.withFailure(message), comparison, Optional.empty(), back);
        }

        Compare reading(long requestId) {
            return new Compare(base, head, commits, comparison, Optional.of(requestId), back);
        }

        Compare with(PullPopup.Commits value) {
            return new Compare(base, head, value, comparison, reading, back);
        }

        boolean waitsForComparison() {
            return comparison.isEmpty() && commits.failure().isEmpty();
        }

        /** The commits read, newest first. */
        List<io.github.jonesbusy.ghluna.github.Commit> read() {
            return commits.commits().orElse(List.of());
        }

        /** The commits of the comparison not read yet: the oldest ones. */
        int unread() {
            return comparison
                    .map(value -> Math.max(0, value.total() - read().size()))
                    .orElse(0);
        }

        /**
         * The page of {@link PullClient#PAGE_LIMIT} that holds the newest unread commit: GitHub pages a comparison from
         * its oldest commit.
         */
        int olderPage() {
            return (unread() - 1) / PullClient.PAGE_LIMIT + 1;
        }

        /**
         * The commits of an older page, oldest first, added under the ones read: only those older than them, in case the
         * page reaches into the ones read, and none read already.
         */
        Compare withOlder(List<io.github.jonesbusy.ghluna.github.Commit> page) {
            int keep = Math.max(0, unread() - (olderPage() - 1) * PullClient.PAGE_LIMIT);
            Set<String> known = new HashSet<>();
            read().forEach(commit -> known.add(commit.sha()));
            List<io.github.jonesbusy.ghluna.github.Commit> older =
                    new ArrayList<>(page.subList(0, Math.min(keep, page.size())).stream()
                            .filter(commit -> !known.contains(commit.sha()))
                            .toList());
            Collections.reverse(older);
            List<io.github.jonesbusy.ghluna.github.Commit> all = new ArrayList<>(read());
            all.addAll(older);
            // A page with nothing new ends the reads: the comparison counts no more than it lists
            Optional<Comparison> counted = older.isEmpty()
                    ? comparison.map(value -> new Comparison(
                            value.status(),
                            value.ahead(),
                            value.behind(),
                            all.size(),
                            value.baseSha(),
                            value.commits(),
                            value.files()))
                    : comparison;
            return new Compare(base, head, commits.withCommits(all), counted, Optional.empty(), back);
        }

        /** Whether older commits should be asked now: the cursor is on the last commit read and GitHub has more. */
        boolean wantsMore() {
            int read = read().size();
            return unread() > 0
                    && reading.isEmpty()
                    && read > 0
                    && commits.cursor() == read - 1
                    && comparison.flatMap(Comparison::headSha).isPresent();
        }
    }

    /**
     * A pick in {@link GitHubBranches} that fills one side of a comparison.
     *
     * @param base whether it picks the base; otherwise the head
     * @param other the ref on the other side
     * @param compare the comparison the picker was opened from, shown again by Esc; empty when opened from the history
     */
    record Comparing(boolean base, String other, Optional<Compare> compare) {

        /** The ref the comparison has on the side picked. */
        Optional<String> current() {
            return compare.map(value -> base ? value.base() : value.head());
        }
    }

    /**
     * The branches of the repository on GitHub, cloned or not, filtered by what the user types: Enter lists the commits
     * of the one under the cursor, or of the typed name when no branch read has it. Picking a side of a comparison, it
     * lists the tags too, under the branches, and Enter compares. Read-only.
     *
     * @param requestId id of the branch read, and of the tag read: an answer with another id is dropped
     * @param defaultBranch the branch the others are counted against
     * @param branches the branches read, the most recently committed first; empty while GitHub is asked
     * @param cut whether GitHub has branches, or tags, that are not listed
     * @param back the commit history the picker was opened from, shown again by Esc
     * @param overview the branch whose files the overview shows, when the picker was opened from there: Enter then
     *     shows the files of the branch chosen instead of its commits
     * @param comparing the side of a comparison the pick fills, when it fills one
     * @param tags the names of the tags read, the newest first, when picking a side of a comparison; empty while GitHub
     *     is asked, and when the picker lists branches only
     */
    record GitHubBranches(
            long requestId,
            String defaultBranch,
            Optional<List<Branch>> branches,
            BranchClient.BranchPage.Cut cut,
            String filter,
            int cursor,
            Optional<String> failure,
            Optional<History> back,
            Optional<String> overview,
            Optional<Comparing> comparing,
            Optional<List<String>> tags)
            implements RepoPopup {

        public GitHubBranches {
            branches = branches.map(List::copyOf);
            tags = tags.map(List::copyOf);
        }

        static GitHubBranches loading(long requestId, String defaultBranch, Optional<History> back) {
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    Optional.empty(),
                    BranchClient.BranchPage.Cut.NOTHING,
                    "",
                    0,
                    Optional.empty(),
                    back,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        /** Opened from the overview of a repository that is not cloned, which shows the files of {@code shown}. */
        static GitHubBranches forOverview(long requestId, String defaultBranch, String shown) {
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    Optional.empty(),
                    BranchClient.BranchPage.Cut.NOTHING,
                    "",
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.of(shown),
                    Optional.empty(),
                    Optional.empty());
        }

        /** Picking one side of a comparison, over {@code history}: branches and tags. */
        static GitHubBranches comparing(long requestId, String defaultBranch, History history, Comparing comparing) {
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    Optional.empty(),
                    BranchClient.BranchPage.Cut.NOTHING,
                    "",
                    0,
                    Optional.empty(),
                    Optional.of(history),
                    Optional.empty(),
                    Optional.of(comparing),
                    Optional.empty());
        }

        /**
         * The branch whose commits the history shows, whose files the overview shows, or that the comparison has on the
         * side picked, marked in the list.
         */
        public Optional<String> current() {
            if (comparing.isPresent()) {
                return comparing.get().current();
            }
            return back.map(History::branch).or(() -> overview);
        }

        /** Where the cursor starts: on the current ref, or on the default branch for a new comparison's base. */
        Optional<String> start() {
            return current().or(() -> comparing.filter(Comparing::base).map(_ -> defaultBranch));
        }

        /** The branches whose name contains the filter, ignoring case. */
        public List<Branch> shown() {
            String needle = filter.toLowerCase(Locale.ROOT);
            return branches.orElse(List.of()).stream()
                    .filter(branch -> branch.name().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
        }

        /** The tags whose name contains the filter, ignoring case: listed under the branches. */
        public List<String> shownTags() {
            String needle = filter.toLowerCase(Locale.ROOT);
            return tags.orElse(List.of()).stream()
                    .filter(tag -> tag.toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
        }

        /** The rows the list has: the branches shown, then the tags. */
        public int rows() {
            return shown().size() + shownTags().size();
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** The branch under the cursor, empty when the cursor is on a tag. */
        public Optional<Branch> selected() {
            List<Branch> shown = shown();
            int at = clampedCursor();
            return at < shown.size() ? Optional.of(shown.get(at)) : Optional.empty();
        }

        /** The tag under the cursor, empty when the cursor is on a branch. */
        public Optional<String> selectedTag() {
            List<String> shown = shownTags();
            int at = clampedCursor() - shown().size();
            return at >= 0 && at < shown.size() ? Optional.of(shown.get(at)) : Optional.empty();
        }

        /**
         * The typed name, once the branches are read, when no branch or tag read matches it and it holds no space: GitHub
         * may still have it past the ones read, or as a tag.
         */
        public Optional<String> typedName() {
            String name = filter.strip();
            if (branches.isEmpty() || name.isEmpty() || name.chars().anyMatch(Character::isWhitespace) || rows() > 0) {
                return Optional.empty();
            }
            return Optional.of(name);
        }

        /** What Enter lists the commits of, or compares: the branch or the tag under the cursor, or the typed name. */
        public Optional<String> chosen() {
            return selected().map(Branch::name).or(this::selectedTag).or(this::typedName);
        }

        /**
         * The row of the ref the cursor starts on, among {@code names} then {@code tagNames}, or {@code fallback} when
         * neither has it.
         */
        private int startRow(List<String> names, List<String> tagNames, int fallback) {
            Optional<String> name = start();
            if (name.isEmpty()) {
                return fallback;
            }
            if (names.contains(name.get())) {
                return names.indexOf(name.get());
            }
            return tagNames.contains(name.get()) ? names.size() + tagNames.indexOf(name.get()) : fallback;
        }

        /** Whether the user neither typed nor moved yet: only then does an answer place the cursor. */
        private boolean untouched() {
            return filter.isEmpty() && cursor == 0;
        }

        /**
         * The branches read, the cursor on the history's branch, or on the comparison's ref, when the list has it; or
         * where the user put it meanwhile.
         */
        GitHubBranches withPage(BranchClient.BranchPage page) {
            List<String> names = page.branches().stream().map(Branch::name).toList();
            // The tags may be listed already: the branches come above them
            int at = cursor == 0
                    ? 0
                    : cursor
                            + (int) names.stream()
                                    .filter(name ->
                                            name.toLowerCase(Locale.ROOT).contains(filter.toLowerCase(Locale.ROOT)))
                                    .count();
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    Optional.of(page.branches()),
                    cut == BranchClient.BranchPage.Cut.NOTHING ? page.cut() : cut,
                    filter,
                    untouched() ? startRow(names, tags.orElse(List.of()), 0) : at,
                    failure,
                    back,
                    overview,
                    comparing,
                    tags);
        }

        /**
         * The tags read, under the branches. The cursor moves only when the ref it starts on is one of them: the tags
         * come under the branches, so a branch row stays where it was.
         */
        GitHubBranches withTags(Tag.Page page) {
            List<String> names = page.tags().stream().map(Tag::name).toList();
            int at = branches.map(read -> {
                        List<String> branchNames =
                                read.stream().map(Branch::name).toList();
                        return !untouched()
                                        || start().filter(branchNames::contains).isPresent()
                                ? cursor
                                : startRow(branchNames, names, cursor);
                    })
                    .orElse(cursor);
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    branches,
                    page.more() && cut == BranchClient.BranchPage.Cut.NOTHING ? BranchClient.BranchPage.Cut.OLDER : cut,
                    filter,
                    at,
                    failure,
                    back,
                    overview,
                    comparing,
                    Optional.of(names));
        }

        GitHubBranches withFailure(String message) {
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    branches,
                    cut,
                    filter,
                    cursor,
                    Optional.of(message),
                    back,
                    overview,
                    comparing,
                    tags);
        }

        /** The tags could not be read: the branches stay, with the reason. */
        GitHubBranches withTagsFailure(String message) {
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    branches,
                    cut,
                    filter,
                    cursor,
                    Optional.of(message),
                    back,
                    overview,
                    comparing,
                    Optional.of(List.of()));
        }

        GitHubBranches withFilter(String value) {
            return new GitHubBranches(
                    requestId, defaultBranch, branches, cut, value, 0, failure, back, overview, comparing, tags);
        }

        GitHubBranches moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return new GitHubBranches(
                    requestId,
                    defaultBranch,
                    branches,
                    cut,
                    filter,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    failure,
                    back,
                    overview,
                    comparing,
                    tags);
        }
    }

    /**
     * The tags of the repository, the newest first, filtered by what the user types: a clone's own tags, with whether the
     * remote has each, or GitHub's for a repository that is not cloned. Enter on a typed name no tag has opens
     * {@link NewTag}, made in the clone or on GitHub. In a clone, Enter on a tag the remote lacks proposes its push,
     * which waits for Enter in the confirmation.
     *
     * @param requestId id of the tag read: an answer with another id is dropped
     * @param local whether the tags are the clone's, which may be created and pushed
     * @param target the commit a new tag goes on, chosen in the history; empty for the checked-out commit, or the head
     *     of the default branch on GitHub
     * @param tags the tags read; empty while they are asked
     * @param more whether GitHub has tags after the ones read
     * @param remote the remote a push goes to, once the clone's tags are read
     * @param unreachable why the remote could not be read, when it could not
     * @param note what the last change reported, or why it was refused
     * @param pushing the tag whose push waits for Enter in the confirmation
     * @param running the request of the push once Enter confirmed it
     * @param back the commit history the tags were opened from, shown again by Esc
     * @param focus the tag the cursor goes to once the tags are read again
     * @param marked in a clone, the names of the tags marked with space, to delete together
     * @param deletion the ways to delete the marked tags, or the one under the cursor, once Delete asks for them
     */
    record Tags(
            long requestId,
            boolean local,
            Optional<io.github.jonesbusy.ghluna.github.Commit> target,
            Optional<List<Tag>> tags,
            boolean more,
            String remote,
            Optional<String> unreachable,
            String filter,
            int cursor,
            Optional<String> failure,
            Optional<AppState.OpenRepo.Note> note,
            Optional<Tag> pushing,
            Optional<Long> running,
            Optional<History> back,
            Optional<String> focus,
            List<String> marked,
            Optional<Deletion> deletion)
            implements RepoPopup {

        public Tags {
            tags = tags.map(List::copyOf);
            marked = List.copyOf(marked);
        }

        static Tags loading(
                long requestId,
                boolean local,
                Optional<io.github.jonesbusy.ghluna.github.Commit> target,
                Optional<History> back) {
            return new Tags(
                    requestId,
                    local,
                    target,
                    Optional.empty(),
                    false,
                    "",
                    Optional.empty(),
                    "",
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    back,
                    Optional.empty(),
                    List.of(),
                    Optional.empty());
        }

        /** Whether the keys type the filter: not while a push or a deletion is offered, waits for Enter or runs. */
        public boolean typing() {
            return pushing.isEmpty() && running.isEmpty() && deletion.isEmpty();
        }

        /** The tags whose name contains the filter, ignoring case. */
        public List<Tag> shown() {
            return Rows.of(tags.orElse(List.of()), filter);
        }

        /** The last rows worked out, by the identity of the tags and the filter: one frame asks for them many times. */
        private static final class Rows {

            private record Entry(List<Tag> tags, String filter, List<Tag> rows) {}

            private static Entry last;

            static synchronized List<Tag> of(List<Tag> tags, String filter) {
                Entry entry = last;
                if (entry == null || entry.tags() != tags || !entry.filter().equals(filter)) {
                    String needle = filter.toLowerCase(Locale.ROOT);
                    entry = new Entry(
                            tags,
                            filter,
                            tags.stream()
                                    .filter(tag ->
                                            tag.name().toLowerCase(Locale.ROOT).contains(needle))
                                    .toList());
                    last = entry;
                }
                return entry.rows();
            }
        }

        /**
         * The typed name once the tags are read, when no tag read has it and it holds no space. On GitHub, where only
         * the newest are read, GitHub is asked before the tag is proposed.
         */
        public Optional<String> newName() {
            String name = filter.strip();
            if (tags.isEmpty() || name.isEmpty() || name.chars().anyMatch(Character::isWhitespace)) {
                return Optional.empty();
            }
            return tags.get().stream().anyMatch(tag -> tag.name().equals(name)) ? Optional.empty() : Optional.of(name);
        }

        /** The tags shown, then the new tag when one is offered. */
        public int rows() {
            return shown().size() + (newName().isPresent() ? 1 : 0);
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** Whether the cursor is on the new tag row. */
        public boolean onNew() {
            return newName().isPresent() && clampedCursor() == shown().size();
        }

        /** The tag under the cursor. */
        public Optional<Tag> selected() {
            List<Tag> shown = shown();
            return shown.isEmpty() || onNew() ? Optional.empty() : Optional.of(shown.get(clampedCursor()));
        }

        private Tags with(
                Optional<List<Tag>> tags,
                boolean more,
                String remote,
                Optional<String> unreachable,
                String filter,
                int cursor,
                Optional<String> failure,
                Optional<AppState.OpenRepo.Note> note,
                Optional<Tag> pushing,
                Optional<Long> running,
                Optional<String> focus) {
            return new Tags(
                    requestId,
                    local,
                    target,
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    cursor,
                    failure,
                    note,
                    pushing,
                    running,
                    back,
                    focus,
                    marked,
                    deletion);
        }

        /** The clone's tags: the cursor on the tag asked for, or on the first. */
        Tags withLocal(Tag.Local local) {
            return read(local.tags(), false, local.remote(), local.unreachable());
        }

        /** GitHub's tags: the cursor on the tag asked for, or on the first. */
        Tags withPage(Tag.Page page) {
            return read(page.tags(), page.more(), remote, Optional.empty());
        }

        private Tags read(List<Tag> value, boolean more, String remote, Optional<String> unreachable) {
            String needle = filter.toLowerCase(Locale.ROOT);
            List<String> names = value.stream()
                    .map(Tag::name)
                    .filter(name -> name.toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            // A change says where the cursor goes; otherwise it stays on its tag, once the user moved it
            int at = focus.or(() -> cursor > 0 ? selected().map(Tag::name) : Optional.empty())
                    .map(names::indexOf)
                    .orElse(-1);
            List<String> kept = marked.stream()
                    .filter(name -> value.stream().anyMatch(tag -> tag.name().equals(name)))
                    .toList();
            return new Tags(
                    requestId,
                    local,
                    target,
                    Optional.of(value),
                    more,
                    remote,
                    unreachable,
                    filter,
                    Math.max(0, at),
                    Optional.empty(),
                    note,
                    Optional.empty(),
                    Optional.empty(),
                    back,
                    Optional.empty(),
                    kept,
                    Optional.empty());
        }

        /**
         * Asked again after a change, as {@code requestId}: the tags read stay on screen until the new answer replaces
         * them, the filter is cleared so the new tag shows, and the cursor then goes to {@code name}.
         */
        Tags reading(long id, String name, AppState.OpenRepo.Note said) {
            return reading(id, Optional.of(name), said);
        }

        /** Asked again after a deletion: the cursor goes to {@code name}, the tag that took the deleted ones' place. */
        Tags reading(long id, Optional<String> name, AppState.OpenRepo.Note said) {
            return new Tags(
                    id,
                    local,
                    target,
                    tags,
                    more,
                    remote,
                    unreachable,
                    "",
                    cursor,
                    Optional.empty(),
                    Optional.of(said),
                    Optional.empty(),
                    Optional.empty(),
                    back,
                    name,
                    List.of(),
                    Optional.empty());
        }

        Tags withFailure(String message) {
            return with(
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    cursor,
                    Optional.of(message),
                    note,
                    Optional.empty(),
                    Optional.empty(),
                    focus);
        }

        Tags withNote(AppState.OpenRepo.Note value) {
            return with(
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    cursor,
                    failure,
                    Optional.of(value),
                    Optional.empty(),
                    Optional.empty(),
                    focus);
        }

        Tags withFilter(String value) {
            return with(
                    tags,
                    more,
                    remote,
                    unreachable,
                    value,
                    0,
                    failure,
                    Optional.empty(),
                    pushing,
                    running,
                    Optional.empty());
        }

        Tags moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return with(
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    failure,
                    note,
                    pushing,
                    running,
                    Optional.empty());
        }

        Tags proposing(Optional<Tag> tag) {
            return with(
                    tags, more, remote, unreachable, filter, cursor, failure, Optional.empty(), tag, running, focus);
        }

        Tags started(long id) {
            return with(
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    cursor,
                    failure,
                    Optional.empty(),
                    pushing,
                    Optional.of(id),
                    focus);
        }

        private Tags marking(List<String> value, Optional<Deletion> offered) {
            return new Tags(
                    requestId,
                    local,
                    target,
                    tags,
                    more,
                    remote,
                    unreachable,
                    filter,
                    cursor,
                    failure,
                    Optional.empty(),
                    pushing,
                    running,
                    back,
                    focus,
                    value,
                    offered);
        }

        /** The marked tags, in the list's order, whether the filter shows them or not. */
        public List<Tag> markedTags() {
            if (marked.isEmpty()) {
                return List.of();
            }
            Set<String> marked = Set.copyOf(this.marked);
            return tags.orElse(List.of()).stream()
                    .filter(tag -> marked.contains(tag.name()))
                    .toList();
        }

        /** What Delete acts on: the marked tags, or the one under the cursor when none is marked. */
        public List<Tag> targets() {
            List<Tag> chosen = markedTags();
            return chosen.isEmpty() ? selected().map(List::of).orElse(List.of()) : chosen;
        }

        /** Marks the tag under the cursor, or unmarks it, then moves down as a list's marks do. */
        Tags toggledMark() {
            Optional<Tag> tag = selected();
            if (!local || tag.isEmpty()) {
                return this;
            }
            List<String> next = new ArrayList<>(marked);
            if (!next.remove(tag.get().name())) {
                next.add(tag.get().name());
            }
            return marking(next, deletion).moved(1);
        }

        Tags withDeletion(Optional<Deletion> value) {
            return marking(marked, value);
        }

        /**
         * The tag the cursor goes to once {@code deleted} are gone: the first one after the cursor that stays, else the
         * last one before it.
         */
        Optional<String> after(List<String> deleted) {
            List<Tag> all = tags.orElse(List.of());
            int from = selected().map(all::indexOf).orElse(0);
            for (int index = Math.max(0, from); index < all.size(); index++) {
                if (!deleted.contains(all.get(index).name())) {
                    return Optional.of(all.get(index).name());
                }
            }
            for (int index = Math.min(from, all.size()) - 1; index >= 0; index--) {
                if (!deleted.contains(all.get(index).name())) {
                    return Optional.of(all.get(index).name());
                }
            }
            return Optional.empty();
        }

        /**
         * One way to delete the tags: in the clone, on the remote, or both. A tag takes part on the remote only where
         * the remote has one of its name.
         *
         * @param local whether the clone's tags go
         * @param remote the remote whose tags go, if any
         * @param deletions one per tag it deletes something of
         */
        record Choice(boolean local, Optional<String> remote, List<TagDeletion> deletions) {

            public Choice {
                deletions = List.copyOf(deletions);
            }

            /** In words: "locally", "on origin" or "locally and on origin". */
            public String where() {
                return remote.map(name -> (local ? "locally and on " : "on ") + name)
                        .orElse("locally");
            }
        }

        /**
         * The ways to delete one or more tags of the clone. GitHub is asked first which of them a release uses, since
         * deleting such a tag on the remote turns its release into a draft.
         *
         * @param requestId id of the release check: an answer with another id is dropped
         * @param tags the tags to delete, the marked ones or the one under the cursor
         * @param choices one row per way, the local tags first
         * @param released the tags a release on GitHub uses; empty while GitHub is asked
         * @param unchecked why GitHub could not say, when it could not
         * @param proposed whether the choice under the cursor waits for Enter in the confirmation
         */
        record Deletion(
                long requestId,
                List<Tag> tags,
                List<Choice> choices,
                Optional<List<String>> released,
                Optional<String> unchecked,
                int cursor,
                boolean proposed) {

            public Deletion {
                tags = List.copyOf(tags);
                choices = List.copyOf(choices);
                released = released.map(List::copyOf);
            }

            /**
             * Every way to delete {@code tags}: in the clone, on {@code remote}, and both. The remote's ways show only
             * when it has one of them; a tag it lacks, or whose place on it is unknown, is deleted in the clone only.
             */
            static Deletion of(long requestId, List<Tag> tags, String remote) {
                List<Tag> there = onRemote(tags);
                List<Choice> choices = new ArrayList<>();
                choices.add(new Choice(
                        true,
                        Optional.empty(),
                        tags.stream()
                                .map(tag -> new TagDeletion(tag.name(), true, Optional.empty()))
                                .toList()));
                if (!there.isEmpty()) {
                    choices.add(new Choice(
                            false,
                            Optional.of(remote),
                            there.stream()
                                    .map(tag -> new TagDeletion(tag.name(), false, Optional.of(remote)))
                                    .toList()));
                    choices.add(new Choice(
                            true,
                            Optional.of(remote),
                            tags.stream()
                                    .map(tag -> new TagDeletion(
                                            tag.name(),
                                            true,
                                            there.contains(tag) ? Optional.of(remote) : Optional.empty()))
                                    .toList()));
                }
                Optional<List<String>> released = there.isEmpty() ? Optional.of(List.of()) : Optional.empty();
                return new Deletion(requestId, tags, choices, released, Optional.empty(), 0, false);
            }

            /** The tags the remote has a tag of the same name for, on the same commit or another. */
            static List<Tag> onRemote(List<Tag> tags) {
                return tags.stream()
                        .filter(tag -> tag.remote()
                                .filter(where -> where == Tag.Remote.PUSHED || where == Tag.Remote.MOVED)
                                .isPresent())
                        .toList();
            }

            /** Whether GitHub has answered, or could not: until then a way through the remote waits. */
            public boolean checked() {
                return released.isPresent() || unchecked.isPresent();
            }

            public int clampedCursor() {
                return Clamp.index(cursor, choices.size());
            }

            /** The choice under the cursor, once GitHub has said which tags a release uses when it goes to the remote. */
            public Optional<Choice> selected() {
                if (choices.isEmpty()) {
                    return Optional.empty();
                }
                Choice choice = choices.get(clampedCursor());
                return choice.remote().isEmpty() || checked() ? Optional.of(choice) : Optional.empty();
            }

            /** The tags the choice under the cursor deletes on the remote that a release on GitHub uses. */
            public List<String> releasesHit() {
                List<String> hit = released.orElse(List.of());
                return selected().stream()
                        .flatMap(choice -> choice.deletions().stream())
                        .filter(deletion -> deletion.remote().isPresent())
                        .map(TagDeletion::tag)
                        .filter(hit::contains)
                        .toList();
            }

            Deletion moved(int delta) {
                int next = Clamp.index(clampedCursor() + delta, choices.size());
                return new Deletion(requestId, tags, choices, released, unchecked, next, false);
            }

            Deletion withReleased(List<String> value) {
                return new Deletion(requestId, tags, choices, Optional.of(value), Optional.empty(), cursor, proposed);
            }

            Deletion withUnchecked(String message) {
                return new Deletion(requestId, tags, choices, released, Optional.of(message), cursor, proposed);
            }

            Deletion withProposed(boolean value) {
                return new Deletion(requestId, tags, choices, released, unchecked, cursor, value);
            }
        }
    }

    /**
     * The repository's topics, opened with L on the overview and read again each time. Typing filters them, and a typed
     * name the repository lacks is offered as a new topic: Enter proposes adding it, Delete proposes removing the topic
     * under the cursor, and the confirmation waits for Enter. Once GitHub has the change, the popup shows the topics it
     * then has.
     *
     * @param topics the topics read; empty while they are asked
     * @param failure why they could not be read
     * @param note what the last change reported, or why it was refused
     * @param proposed the change waiting for Enter in the confirmation
     * @param running the request of the change once Enter confirmed it
     */
    record Topics(
            long requestId,
            Optional<List<String>> topics,
            String filter,
            int cursor,
            Optional<String> failure,
            Optional<AppState.OpenRepo.Note> note,
            Optional<Change> proposed,
            Optional<Long> running)
            implements RepoPopup {

        /** What GitHub accepts as a topic: lowercase letters, digits and hyphens, starting with a letter or a digit. */
        static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,49}");

        /** A topic to add, or to remove with {@code add} false. */
        public record Change(String topic, boolean add) {}

        public Topics {
            topics = topics.map(List::copyOf);
        }

        static Topics loading(long requestId) {
            return new Topics(
                    requestId,
                    Optional.empty(),
                    "",
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        /** Whether the keys type the filter: not while a change waits for Enter or runs. */
        public boolean typing() {
            return proposed.isEmpty() && running.isEmpty();
        }

        /** The topics that contain the filter, ignoring case. */
        public List<String> shown() {
            String needle = typed();
            return topics.orElse(List.of()).stream()
                    .filter(topic -> topic.contains(needle))
                    .toList();
        }

        /** The filter as GitHub would store it: topics are lowercase. */
        private String typed() {
            return filter.strip().toLowerCase(Locale.ROOT);
        }

        /** The typed name, once the topics are read, when it is a valid topic the repository does not have yet. */
        public Optional<String> newName() {
            String name = typed();
            if (topics.isEmpty() || !NAME.matcher(name).matches()) {
                return Optional.empty();
            }
            return topics.get().contains(name) ? Optional.empty() : Optional.of(name);
        }

        /** Whether the typed text can never be a topic, so the popup says what GitHub accepts. */
        public boolean invalid() {
            return !typed().isEmpty() && !NAME.matcher(typed()).matches();
        }

        /** The topics shown, then the new topic when one is offered. */
        public int rows() {
            return shown().size() + (newName().isPresent() ? 1 : 0);
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** Whether the cursor is on the new topic row. */
        public boolean onNew() {
            return newName().isPresent() && clampedCursor() == shown().size();
        }

        /** The topic under the cursor. */
        public Optional<String> selected() {
            List<String> shown = shown();
            return shown.isEmpty() || onNew() ? Optional.empty() : Optional.of(shown.get(clampedCursor()));
        }

        private Topics with(
                Optional<List<String>> topics,
                String filter,
                int cursor,
                Optional<String> failure,
                Optional<AppState.OpenRepo.Note> note,
                Optional<Change> proposed,
                Optional<Long> running) {
            return new Topics(requestId, topics, filter, cursor, failure, note, proposed, running);
        }

        Topics withTopics(List<String> value) {
            return with(Optional.of(value), filter, 0, Optional.empty(), note, Optional.empty(), Optional.empty());
        }

        Topics withFailure(String message) {
            return with(topics, filter, cursor, Optional.of(message), note, Optional.empty(), Optional.empty());
        }

        Topics withFilter(String value) {
            return with(topics, value, 0, failure, Optional.empty(), proposed, running);
        }

        Topics moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return with(
                    topics,
                    filter,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    failure,
                    note,
                    proposed,
                    running);
        }

        Topics proposing(Optional<Change> change) {
            return with(topics, filter, cursor, failure, Optional.empty(), change, running);
        }

        Topics started(long id) {
            return with(topics, filter, cursor, failure, Optional.empty(), proposed, Optional.of(id));
        }

        /**
         * GitHub has the change and these {@code value} topics: the filter is cleared, and the cursor goes to the topic
         * added, or stays in place after a removal.
         */
        Topics changed(List<String> value, Change change, String message) {
            int at = change.add() ? value.indexOf(change.topic()) : Math.min(clampedCursor(), value.size() - 1);
            return with(
                    Optional.of(value),
                    "",
                    Math.max(0, at),
                    Optional.empty(),
                    Optional.of(new AppState.OpenRepo.Note(true, message)),
                    Optional.empty(),
                    Optional.empty());
        }

        /** GitHub refused the change: the topics stay as they were, with its reason. */
        Topics refused(String message) {
            return with(
                    topics,
                    filter,
                    cursor,
                    failure,
                    Optional.of(AppState.OpenRepo.Note.refused(message)),
                    Optional.empty(),
                    Optional.empty());
        }
    }

    /**
     * A new tag, of the clone or on GitHub, named in {@link Tags}: a message makes it annotated, none leaves it
     * lightweight. Ctrl+S proposes it, after GitHub said the name is free and which commit the tag goes on when there is
     * no clone; Enter in the confirmation creates it, and Esc goes back to the tags.
     *
     * @param back the tags it was named in, shown again by Esc or once the tag is made
     * @param focus {@link Field#TITLE} or {@link Field#BODY}
     * @param running the request of the check on GitHub, or of the creation once Enter confirmed it
     * @param note why the last Ctrl+S, git or GitHub refused it
     * @param commit on GitHub, the commit the tag goes on, once the check found the name free
     */
    record NewTag(
            Tags back,
            String name,
            Message message,
            Field focus,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note,
            Optional<io.github.jonesbusy.ghluna.github.Commit> commit)
            implements RepoPopup {

        /** Over {@code value}: the tags, changed by an answer that came meanwhile. */
        NewTag withBack(Tags value) {
            return new NewTag(value, name, message, focus, proposed, running, note, commit);
        }

        static NewTag of(Tags back, String name) {
            return new NewTag(
                    back,
                    name,
                    Message.of("", ""),
                    Field.TITLE,
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        /**
         * The commit the tag goes on, chosen in the history; empty for the checked-out commit, or on GitHub for the head
         * of the default branch.
         */
        public Optional<io.github.jonesbusy.ghluna.github.Commit> target() {
            return back.target();
        }

        /** Whether the tag is made on GitHub, for a repository that is not cloned. */
        public boolean onGitHub() {
            return !back.local();
        }

        /** Whether GitHub is being asked whether the name is free: Ctrl+S waits for it before the confirmation. */
        public boolean checking() {
            return onGitHub() && running.isPresent() && !proposed && commit.isEmpty();
        }

        /** The tag's message, when it has one: then the tag is annotated. */
        public Optional<String> annotation() {
            String full = message.full().strip();
            return full.isEmpty() ? Optional.empty() : Optional.of(full);
        }

        /** Whether the editor takes the keys as text: not while the confirmation or git waits. */
        public boolean writing() {
            return !proposed && running.isEmpty();
        }

        NewTag withMessage(Message value) {
            return new NewTag(back, name, value, focus, false, running, Optional.empty(), commit);
        }

        NewTag focused(Field value) {
            return new NewTag(back, name, message, value, false, running, Optional.empty(), commit);
        }

        NewTag withProposed(boolean value) {
            return new NewTag(back, name, message, focus, value, running, Optional.empty(), commit);
        }

        /** GitHub is asked, as {@code id}, whether the name is free and which commit the tag goes on. */
        NewTag checking(long id) {
            return new NewTag(back, name, message, focus, false, Optional.of(id), Optional.empty(), Optional.empty());
        }

        /** The name is free on GitHub: the tag is proposed on {@code on}. */
        NewTag checked(io.github.jonesbusy.ghluna.github.Commit on) {
            return new NewTag(back, name, message, focus, true, Optional.empty(), Optional.empty(), Optional.of(on));
        }

        NewTag started(long id) {
            return new NewTag(back, name, message, focus, false, Optional.of(id), Optional.empty(), commit);
        }

        NewTag withNote(String value) {
            return new NewTag(back, name, message, focus, false, Optional.empty(), Optional.of(value), commit);
        }
    }

    /**
     * One release: its notes, then its files and source archives. Tab moves the arrows between the notes, which they
     * scroll, and the files, which they choose; y copies the link of the chosen file wherever the arrows are.
     *
     * @param onFiles whether the arrows choose a file rather than scroll the notes
     * @param scroll the first row of the notes shown
     * @param cursor the file chosen, among {@link Release#downloads()}
     * @param note what the last y reported
     */
    record ReleasePage(Release release, boolean onFiles, int scroll, int cursor, Optional<AppState.OpenRepo.Note> note)
            implements RepoPopup {

        /** The notes first, unless there are none to read: then the files, which are what is left to look at. */
        static ReleasePage of(Release release) {
            return new ReleasePage(release, release.notes().isBlank(), 0, 0, Optional.empty());
        }

        ReleasePage switched() {
            return new ReleasePage(release, !onFiles, scroll, cursor, note);
        }

        ReleasePage scrolledTo(int row, int last) {
            return new ReleasePage(release, onFiles, Clamp.to(row, last), cursor, note);
        }

        /** A move clears the note: it was about the file the cursor left. */
        ReleasePage moved(int delta) {
            int last = Math.max(0, release.downloads().size() - 1);
            return new ReleasePage(
                    release, onFiles, scroll, Math.min(Math.max(cursor + delta, 0), last), Optional.empty());
        }

        ReleasePage withNote(Optional<AppState.OpenRepo.Note> value) {
            return new ReleasePage(release, onFiles, scroll, cursor, value);
        }

        Optional<Release.Asset> selected() {
            List<Release.Asset> files = release.downloads();
            return files.isEmpty() ? Optional.empty() : Optional.of(files.get(Math.min(cursor, files.size() - 1)));
        }
    }

    /**
     * The security alerts of the repository ({@code $}), one {@link SecurityKind} at a time: its open alerts, or every
     * advisory, worst first, then one read in full over them once Enter opened it. GitHub lists them a page at a time:
     * the first page shows at once, and the next one is read as the cursor nears the end of the ones read. The keyword
     * typed after {@code /} narrows the alerts read, each kind keeping its own while the popup is open.
     *
     * @param requestId id of the read of the alerts: an answer with another id is dropped
     * @param alerts empty while GitHub is asked for the first time; a refresh keeps the alerts read until it answers
     * @param paging how far the alerts read reach, and the read of the next page while it runs
     * @param failure why the last read failed
     * @param cursor the alert under the cursor, by its place in {@link #rows()}; a new list keeps it on the same
     *     {@link SecurityAlert#id}
     * @param page the alert read in full, over the list until Esc closes it
     * @param dismissal the dismissal of an open alert ({@code x}) while its reason, its comment and its confirmation
     *     are chosen, and while GitHub makes it
     * @param note what the last dismissal said, under the list; the page has its own
     * @param choices what was chosen for each kind while the popup is open: its keyword
     * @param fixes which Dependabot alerts have a fixing pull request, once {@code has:fix} asked
     */
    record Security(
            SecurityKind kind,
            long requestId,
            Optional<List<SecurityAlert>> alerts,
            Paging paging,
            Optional<String> failure,
            int cursor,
            Optional<AlertPage> page,
            Optional<Dismissal> dismissal,
            Optional<AppState.OpenRepo.Note> note,
            Choices choices,
            Fixes fixes)
            implements RepoPopup {

        /** Open ones first, then worst first, then newest first, as GitHub's security tab sorts them. */
        static final Comparator<SecurityAlert> ORDER = Comparator.comparing((SecurityAlert alert) ->
                        alert instanceof NumberedAlert && !alert.state().equals("open"))
                .thenComparing(SecurityAlert::severity)
                .thenComparing(SecurityAlert::createdAt, Comparator.reverseOrder())
                // An alert's number as text: the longer one is the larger
                .thenComparing(alert -> alert.id().length(), Comparator.reverseOrder())
                .thenComparing(SecurityAlert::id, Comparator.reverseOrder());

        /**
         * How far the alerts read reach.
         *
         * @param next the path of GitHub's next page of each list that has more, empty once the last page is read
         * @param reading whether the list is read again and has not answered: no page is added to it meanwhile, since
         *     the answer replaces it
         * @param growing id of the read of the next page while it runs, 0 otherwise
         * @param failure why the next page could not be read; it is not asked again until {@code r}
         */
        record Paging(List<String> next, boolean reading, long growing, Optional<String> failure) {

            static final Paging NONE = new Paging(List.of(), false, 0, Optional.empty());

            static Paging of(SecurityClient.Listed listed) {
                return new Paging(listed.next(), false, 0, Optional.empty());
            }

            /** Whether GitHub holds more alerts than the ones read. */
            boolean more() {
                return !next.isEmpty();
            }

            /** Whether the next page can be asked now. */
            boolean canGrow() {
                return !next.isEmpty() && !reading && growing == 0 && failure.isEmpty();
            }
        }

        /**
         * What was chosen for each kind while the popup is open, so Tab away and back finds it again.
         *
         * @param filters the keyword of each kind; one never typed is empty
         * @param sorts the order of each kind; one never chosen is {@link AlertSort#SEVERITY}
         * @param closed the kinds whose closed alerts are listed too ({@code c})
         * @param marked the alerts of the kind shown marked with {@code space}, by id: Tab to another kind drops them, a
         *     new keyword keeps them
         * @param opened how the popup was opened, when a notification of the inbox opened it
         * @param refused the kinds GitHub refused to list (turned off, no permission): their tabs read dimmed
         * @param copied the identifier {@code y} last copied, so {@code y} again copies an alert's other one
         * @param over the repository tab the popup was opened over: a pull request it opens on the pull requests tab
         *     goes back there when Esc closes it
         */
        record Choices(
                Map<SecurityKind, ListFilter> filters,
                Map<SecurityKind, AlertSort> sorts,
                Set<SecurityKind> closed,
                Set<String> marked,
                Optional<Opened> opened,
                Set<SecurityKind> refused,
                Optional<String> copied,
                Optional<Section> over) {

            static final Choices NONE = new Choices(
                    Map.of(),
                    Map.of(),
                    Set.of(),
                    Set.of(),
                    Optional.empty(),
                    Set.of(),
                    Optional.empty(),
                    Optional.empty());

            public Choices {
                filters = Map.copyOf(filters);
                sorts = Map.copyOf(sorts);
                closed = Set.copyOf(closed);
                marked = Set.copyOf(marked);
                opened = opened == null ? Optional.empty() : opened;
                refused = refused == null ? Set.of() : Set.copyOf(refused);
                copied = copied == null ? Optional.empty() : copied;
                over = over == null ? Optional.empty() : over;
            }

            Choices over(Section value) {
                return new Choices(filters, sorts, closed, marked, opened, refused, copied, Optional.of(value));
            }

            /** The choices kept from the popup opened before in the same repository: the kinds GitHub refused. */
            static Choices refusing(Set<SecurityKind> kinds) {
                return new Choices(
                        Map.of(),
                        Map.of(),
                        Set.of(),
                        Set.of(),
                        Optional.empty(),
                        kinds,
                        Optional.empty(),
                        Optional.empty());
            }

            Choices withRefused(SecurityKind kind, boolean value) {
                Set<SecurityKind> next = new HashSet<>(refused);
                if (value) {
                    next.add(kind);
                } else {
                    next.remove(kind);
                }
                return new Choices(filters, sorts, closed, marked, opened, next, copied, over);
            }

            Choices withCopied(Optional<String> value) {
                return new Choices(filters, sorts, closed, marked, opened, refused, value, over);
            }

            Choices withMarked(Set<String> value) {
                return new Choices(filters, sorts, closed, value, opened, refused, copied, over);
            }

            Choices withOpened(Optional<Opened> value) {
                return new Choices(filters, sorts, closed, marked, value, refused, copied, over);
            }

            Choices withClosed(SecurityKind kind, boolean value) {
                Set<SecurityKind> next = new HashSet<>(closed);
                if (value) {
                    next.add(kind);
                } else {
                    next.remove(kind);
                }
                return new Choices(filters, sorts, next, marked, opened, refused, copied, over);
            }

            ListFilter filter(SecurityKind kind) {
                return filters.getOrDefault(kind, ListFilter.initial());
            }

            AlertSort sort(SecurityKind kind) {
                return sorts.getOrDefault(kind, AlertSort.SEVERITY);
            }

            Choices withFilter(SecurityKind kind, ListFilter value) {
                Map<SecurityKind, ListFilter> next = new HashMap<>(filters);
                next.put(kind, value);
                return new Choices(next, sorts, closed, marked, opened, refused, copied, over);
            }

            Choices withSort(SecurityKind kind, AlertSort value) {
                Map<SecurityKind, AlertSort> next = new HashMap<>(sorts);
                next.put(kind, value);
                return new Choices(filters, next, closed, marked, opened, refused, copied, over);
            }

            /** The same choices with no keyword being typed and no alert marked: Tab left the kind. */
            Choices stoppedTyping() {
                Map<SecurityKind, ListFilter> next = new HashMap<>();
                filters.forEach((kind, filter) -> next.put(kind, filter.withTyping(false)));
                return new Choices(
                        next, sorts, closed, Set.of(), opened.map(Opened::leftAlert), refused, Optional.empty(), over);
            }
        }

        /**
         * A popup a notification of the inbox opened: Esc on its list goes back to the inbox, and the alert the
         * notification names is opened once the list is read.
         *
         * @param alert the id of the alert to open, until it is opened or Tab leaves its kind
         * @param readRequestId id of the read of that alert alone, when the list's first page does not hold it
         */
        record Opened(Optional<String> alert, long readRequestId) {

            /** The alert was opened, or Tab left its kind: Esc still goes back to the inbox. */
            Opened leftAlert() {
                return new Opened(Optional.empty(), 0);
            }
        }

        /**
         * Which Dependabot alerts have a fixing pull request, looked up only once a keyword asks it ({@code has:fix}):
         * GitHub's list does not say.
         *
         * @param known whether each alert looked up, by its id, has one
         * @param outdated whether the alerts were read again since: what is known filters them until it is asked again
         * @param requestId id of the lookup while it runs, 0 otherwise
         * @param failure why the lookup failed; it is not asked again until {@code r}
         */
        record Fixes(Map<String, Boolean> known, boolean outdated, long requestId, Optional<String> failure) {

            static final Fixes NONE = new Fixes(Map.of(), false, 0, Optional.empty());

            public Fixes {
                known = Map.copyOf(known);
            }

            Fixes asking(long id) {
                return new Fixes(known, outdated, id, Optional.empty());
            }

            /** The alerts are read again: what is known is asked again too, and stays until the answer. */
            Fixes rereading() {
                return new Fixes(known, true, 0, Optional.empty());
            }

            /** The lookup under way lost its answer: it may be asked again. */
            Fixes interrupted() {
                return new Fixes(known, outdated, 0, failure);
            }

            /** Whether the alert {@code id} was looked up since the alerts were read. */
            boolean knows(String id) {
                return !outdated && known.containsKey(id);
            }

            Fixes answered(Map<String, Boolean> found) {
                Map<String, Boolean> next = outdated ? new HashMap<>() : new HashMap<>(known);
                next.putAll(found);
                return new Fixes(next, false, 0, Optional.empty());
            }

            Fixes failed(String message) {
                return new Fixes(known, outdated, 0, Optional.of(message));
            }
        }

        public Security {
            alerts = alerts.map(List::copyOf);
            paging = paging == null ? Paging.NONE : paging;
            choices = choices == null ? Choices.NONE : choices;
            fixes = fixes == null ? Fixes.NONE : fixes;
        }

        static Security loading(SecurityKind kind, long requestId, Choices choices) {
            return new Security(
                    kind,
                    requestId,
                    Optional.empty(),
                    Paging.NONE,
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty(),
                    choices,
                    Fixes.NONE);
        }

        /** Whether GitHub holds more alerts than the ones read. */
        boolean more() {
            return paging.more();
        }

        /** The keyword of the kind shown. */
        ListFilter filter() {
            return choices.filter(kind);
        }

        /** Whether the keys type the keyword: not while an alert is read or dismissed. */
        boolean typing() {
            return filter().typing() && page.isEmpty() && dismissal.isEmpty();
        }

        /** Every alert read, before the keyword. */
        List<SecurityAlert> allRows() {
            return alerts.orElse(List.of());
        }

        Security withOpened(Optional<Opened> value) {
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices.withOpened(value),
                    fixes);
        }

        /** Whether a notification of the inbox opened the popup: Esc on its list goes back there. */
        boolean fromInbox() {
            return choices.opened().isPresent();
        }

        /** The cursor on the alert {@code id} among the rows, when they hold it. */
        Optional<Security> on(String id) {
            int index = rows().stream().map(SecurityAlert::id).toList().indexOf(id);
            return index < 0 ? Optional.empty() : Optional.of(withCursor(index));
        }

        /** The alerts marked with space, by id. */
        Set<String> marked() {
            return choices.marked();
        }

        /** The alerts marked, among the ones read, in the order of the list. */
        List<NumberedAlert> markedAlerts() {
            return allRows().stream()
                    .filter(alert -> choices.marked().contains(alert.id()))
                    .filter(NumberedAlert.class::isInstance)
                    .map(NumberedAlert.class::cast)
                    .toList();
        }

        Security withMarked(Set<String> value) {
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    cursor,
                    page,
                    dismissal,
                    Optional.empty(),
                    choices.withMarked(value),
                    fixes);
        }

        /** Whether the closed alerts of the kind shown are listed too. */
        boolean closed() {
            return choices.closed().contains(kind);
        }

        /** The closed alerts of the kind shown listed too, or not: the list read is asked again by the caller. */
        Security withClosed(boolean value) {
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices.withClosed(kind, value),
                    fixes);
        }

        /** The order of the kind shown. */
        AlertSort sort() {
            return choices.sort(kind);
        }

        /**
         * The alerts the keyword keeps, in the order chosen. Asked by every frame and every key, so a long list is
         * filtered and sorted once until it, the keyword, the order or the fixes known change.
         */
        List<SecurityAlert> rows() {
            return Rows.of(allRows(), filter().keyword(), sort(), fixes.known());
        }

        /** The last rows worked out, by the identity of the alerts and the fixes, the keyword and the order. */
        private static final class Rows {

            private record Entry(
                    List<SecurityAlert> alerts,
                    String keyword,
                    AlertSort sort,
                    Map<String, Boolean> fixes,
                    List<SecurityAlert> rows) {}

            private static Entry last;

            static synchronized List<SecurityAlert> of(
                    List<SecurityAlert> alerts, String keyword, AlertSort sort, Map<String, Boolean> fixes) {
                Entry entry = last;
                if (entry != null
                        && entry.alerts() == alerts
                        && entry.fixes() == fixes
                        && entry.sort() == sort
                        && entry.keyword().equals(keyword)) {
                    return entry.rows();
                }
                FilterQuery query = FilterQuery.parse(keyword);
                List<SecurityAlert> kept = query.isEmpty()
                        ? alerts
                        : alerts.stream()
                                .filter(alert -> SecurityFilter.keeps(alert, query, fixes))
                                .toList();
                List<SecurityAlert> rows = sort.sorted(kept);
                last = new Entry(alerts, keyword, sort, fixes, rows);
                return rows;
            }
        }

        /**
         * The kind {@code step} tabs away, Tab moving right and Shift+Tab left, round from the last to the first: its
         * alerts are asked for afresh under {@code id}, with the keyword it had.
         */
        Security switched(int step, long id) {
            SecurityKind[] kinds = SecurityKind.values();
            return loading(kinds[Math.floorMod(kind.ordinal() + step, kinds.length)], id, choices.stoppedTyping());
        }

        /**
         * A new read of the first page of the alerts: the ones read stay on screen until it answers, and no later page
         * is added to them meanwhile. What the fixes lookup said is asked again once it does.
         */
        Security rereading(long id) {
            return new Security(
                    kind,
                    id,
                    alerts,
                    new Paging(paging.next(), true, 0, Optional.empty()),
                    Optional.empty(),
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices,
                    fixes.rereading());
        }

        /** The first page GitHub listed, sorted; the cursor stays on the alert it was on, when it is still listed. */
        Security withAlerts(SecurityClient.Listed listed) {
            return listing(listed.alerts(), Paging.of(listed));
        }

        /** {@code value} sorted in place of the alerts, the cursor on the alert it was on when it is still there. */
        private Security listing(List<SecurityAlert> value, Paging next) {
            Optional<String> id = selected().map(SecurityAlert::id);
            Security listed = new Security(
                    kind,
                    requestId,
                    Optional.of(value.stream().sorted(ORDER).toList()),
                    next,
                    Optional.empty(),
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices,
                    fixes);
            return listed.anchoredTo(id);
        }

        /** The cursor on the row of the alert {@code id}, else on the same row as far as the rows reach. */
        private Security anchoredTo(Optional<String> id) {
            List<SecurityAlert> shown = rows();
            int index = id.map(kept ->
                            shown.stream().map(SecurityAlert::id).toList().indexOf(kept))
                    .orElse(-1);
            return withCursor(index >= 0 ? index : Math.min(cursor, Math.max(0, shown.size() - 1)));
        }

        private Security withCursor(int value) {
            return new Security(kind, requestId, alerts, paging, failure, value, page, dismissal, note, choices, fixes);
        }

        /** The kind's list was read: its tab no longer reads refused. */
        Security listedFine() {
            return choices.refused().contains(kind) ? withChoices(choices.withRefused(kind, false)) : this;
        }

        /** GitHub refused the kind's first read: its tab reads dimmed from now on. */
        Security refusedKind() {
            return alerts.isEmpty() ? withChoices(choices.withRefused(kind, true)) : this;
        }

        Security withChoices(Choices value) {
            return new Security(kind, requestId, alerts, paging, failure, cursor, page, dismissal, note, value, fixes);
        }

        Security withFailure(String message) {
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    new Paging(paging.next(), false, 0, paging.failure()),
                    Optional.of(message),
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices,
                    fixes);
        }

        /**
         * Whether the next page should be read now: GitHub has more, nothing is read already, and the cursor is within
         * {@link Pane#LOOKAHEAD} rows of the end of the alerts the keyword shows.
         */
        boolean wantsMore() {
            return alerts.isPresent() && paging.canGrow() && cursor >= rows().size() - Pane.LOOKAHEAD;
        }

        /** The next page is read under {@code id}. */
        Security growing(long id) {
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    new Paging(paging.next(), false, id, Optional.empty()),
                    failure,
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices,
                    fixes);
        }

        /** Whether {@code id} is the read of the next page under way. */
        boolean growsBy(long id) {
            return paging.growing() != 0 && paging.growing() == id;
        }

        /**
         * The next page GitHub listed, for the read {@code id}: its alerts join the ones read, each once, sorted with
         * them, and the cursor stays on its alert. An answer to another read is dropped.
         */
        Security grown(long id, SecurityClient.Listed listed) {
            if (!growsBy(id) || alerts.isEmpty()) {
                return this;
            }
            Set<String> read = new HashSet<>();
            List<SecurityAlert> all = new ArrayList<>();
            for (SecurityAlert alert : alerts.get()) {
                if (read.add(alert.id())) {
                    all.add(alert);
                }
            }
            listed.alerts().stream().filter(alert -> read.add(alert.id())).forEach(all::add);
            Security grown = listing(all, Paging.of(listed));
            return failure.isEmpty() ? grown : grown.withFailure(failure.get());
        }

        /** The next page could not be read: the alerts stay, and the last row says why until {@code r}. */
        Security growFailed(long id, String message) {
            if (!growsBy(id)) {
                return this;
            }
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    new Paging(paging.next(), false, 0, Optional.of(message)),
                    failure,
                    cursor,
                    page,
                    dismissal,
                    note,
                    choices,
                    fixes);
        }

        /** A move clears the note, which was about the alert the cursor left, and ends typing: the keyword stays. */
        Security moved(int delta) {
            int last = Math.max(0, rows().size() - 1);
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    Math.min(Math.max(cursor + delta, 0), last),
                    page,
                    dismissal,
                    Optional.empty(),
                    choices.withFilter(kind, filter().withTyping(false)),
                    fixes);
        }

        /** A new keyword starts at the top; the same keyword, typed or not, keeps the cursor. */
        Security withFilter(ListFilter value) {
            int next = value.keyword().equals(filter().keyword()) ? cursor : 0;
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    next,
                    page,
                    dismissal,
                    Optional.empty(),
                    choices.withFilter(kind, value),
                    fixes);
        }

        /** A new order keeps the cursor on the alert it was on. */
        Security withSort(AlertSort value) {
            Optional<String> id = selected().map(SecurityAlert::id);
            return new Security(
                            kind,
                            requestId,
                            alerts,
                            paging,
                            failure,
                            cursor,
                            page,
                            dismissal,
                            note,
                            choices.withSort(kind, value),
                            fixes)
                    .anchoredTo(id);
        }

        /** Whether the keyword asks which alerts have a fixing pull request and some read are not known yet. */
        Optional<List<Integer>> unknownFixes() {
            if (kind != SecurityKind.DEPENDABOT
                    || fixes.requestId() != 0
                    || fixes.failure().isPresent()
                    || !SecurityFilter.asksForFixes(filter().keyword())) {
                return Optional.empty();
            }
            List<Integer> numbers = allRows().stream()
                    .filter(alert -> !fixes.knows(alert.id()))
                    .filter(NumberedAlert.class::isInstance)
                    .map(alert -> ((NumberedAlert) alert).number())
                    .toList();
            return numbers.isEmpty() ? Optional.empty() : Optional.of(numbers);
        }

        Security withFixes(Fixes value) {
            Optional<String> id = selected().map(SecurityAlert::id);
            return new Security(kind, requestId, alerts, paging, failure, cursor, page, dismissal, note, choices, value)
                    .anchoredTo(id);
        }

        Security withPage(Optional<AlertPage> value) {
            return new Security(
                    kind, requestId, alerts, paging, failure, cursor, value, dismissal, note, choices, fixes);
        }

        Security withDismissal(Optional<Dismissal> value) {
            return new Security(
                    kind, requestId, alerts, paging, failure, cursor, page, value, Optional.empty(), choices, fixes);
        }

        /** A note under the list, or on the page when one is open. */
        Security withNote(AppState.OpenRepo.Note value) {
            if (page.isPresent()) {
                return new Security(
                        kind,
                        requestId,
                        alerts,
                        paging,
                        failure,
                        cursor,
                        page.map(open -> open.withNote(Optional.of(value))),
                        dismissal,
                        note,
                        choices,
                        fixes);
            }
            return new Security(
                    kind,
                    requestId,
                    alerts,
                    paging,
                    failure,
                    cursor,
                    page,
                    dismissal,
                    Optional.of(value),
                    choices,
                    fixes);
        }

        /**
         * The alert {@code x} dismisses: the one on the page, else the one under the cursor. Empty when it is a
         * repository security advisory, which GitHub does not dismiss.
         */
        Optional<NumberedAlert> dismissable() {
            return page.map(AlertPage::alert)
                    .or(this::selected)
                    .filter(NumberedAlert.class::isInstance)
                    .map(NumberedAlert.class::cast);
        }

        /**
         * The dismissal of one open alert ({@code x}): a reason among the ones GitHub takes for its kind, then a comment
         * that may stay empty, then the confirmation, which alone sends it.
         *
         * @param cursor the reason under the cursor, among {@link #reasons()}
         * @param comment what was typed, at most {@link DismissReason#MAX_COMMENT} characters
         * @param requestId id of the dismissal while GitHub makes it, 0 before
         * @param reopen whether it reopens a dismissed or resolved alert instead ({@code x} on a closed one): it goes
         *     straight to its confirmation
         * @param more the other alerts dismissed with it, when several marked ones are dismissed together
         * @param done how many of them GitHub answered, while it makes them
         * @param failures each one GitHub refused, with its number and GitHub's reason
         */
        record Dismissal(
                NumberedAlert alert,
                Step step,
                int cursor,
                String comment,
                long requestId,
                boolean reopen,
                List<NumberedAlert> more,
                int done,
                List<String> failures) {

            /** Where the dismissal is: Esc goes back one step, from the reason it gives up. */
            enum Step {
                REASON,
                COMMENT,
                CONFIRM,
                RUNNING,
                /** Several alerts were dismissed and some were refused: the popup lists why until Esc. */
                DONE
            }

            public Dismissal {
                more = List.copyOf(more);
                failures = List.copyOf(failures);
                cursor = Clamp.index(cursor, DismissReason.of(alert.kind()).size());
            }

            static Dismissal of(NumberedAlert alert) {
                return new Dismissal(alert, Step.REASON, 0, "", 0, false, List.of(), 0, List.of());
            }

            /**
             * The reopening of a dismissed or resolved alert: it takes no reason nor comment, so it starts at its
             * confirmation, and Esc there gives it up.
             */
            static Dismissal reopening(NumberedAlert alert) {
                return new Dismissal(alert, Step.CONFIRM, 0, "", 0, true, List.of(), 0, List.of());
            }

            /**
             * The dismissal of several marked alerts of one kind together: one reason, one comment, one confirmation.
             */
            static Dismissal of(List<NumberedAlert> alerts) {
                return new Dismissal(
                        alerts.getFirst(),
                        Step.REASON,
                        0,
                        "",
                        0,
                        false,
                        alerts.subList(1, alerts.size()),
                        0,
                        List.of());
            }

            /** Every alert dismissed together, the first one first. */
            public List<NumberedAlert> alerts() {
                List<NumberedAlert> all = new ArrayList<>();
                all.add(alert);
                all.addAll(more);
                return List.copyOf(all);
            }

            /** Whether several alerts are dismissed together. */
            public boolean several() {
                return !more.isEmpty();
            }

            /** One alert of several answered: refused for {@code failure}, with its number, when it was. */
            Dismissal counted(Optional<String> failure) {
                List<String> refused = new ArrayList<>(failures);
                failure.ifPresent(refused::add);
                return new Dismissal(alert, step, cursor, comment, requestId, reopen, more, done + 1, refused);
            }

            /** Every alert answered and some were refused: the popup lists them. */
            Dismissal finished() {
                return new Dismissal(alert, Step.DONE, cursor, comment, requestId, reopen, more, done, failures);
            }

            public boolean finishedWithFailures() {
                return step == Step.DONE;
            }

            /** The reasons GitHub takes for the alert's kind, in the order its own menu lists them. */
            public List<DismissReason> reasons() {
                return DismissReason.of(alert.kind());
            }

            public DismissReason reason() {
                return reasons().get(cursor);
            }

            /** The comment sent, when one was typed. */
            public Optional<String> note() {
                String text = comment.strip();
                return text.isEmpty() ? Optional.empty() : Optional.of(text);
            }

            Dismissal moved(int delta) {
                return new Dismissal(alert, step, cursor + delta, comment, requestId, reopen, more, done, failures);
            }

            Dismissal at(Step value) {
                return new Dismissal(alert, value, cursor, comment, 0, reopen, more, done, failures);
            }

            /** Text typed into the comment, on one line, cut at {@link DismissReason#MAX_COMMENT} characters. */
            Dismissal typed(String text) {
                String joined = comment + text.replaceAll("[\\r\\n\\t]", " ");
                int length = joined.codePointCount(0, joined.length());
                if (length > DismissReason.MAX_COMMENT) {
                    joined = joined.substring(0, joined.offsetByCodePoints(0, DismissReason.MAX_COMMENT));
                }
                return new Dismissal(alert, step, cursor, joined, requestId, reopen, more, done, failures);
            }

            Dismissal erased() {
                return new Dismissal(
                        alert, step, cursor, AppModel.withoutLast(comment), requestId, reopen, more, done, failures);
            }

            Dismissal started(long id) {
                return new Dismissal(alert, Step.RUNNING, cursor, comment, id, reopen, more, done, failures);
            }

            public boolean typing() {
                return step == Step.COMMENT;
            }

            public boolean proposed() {
                return step == Step.CONFIRM;
            }

            public boolean running() {
                return step == Step.RUNNING;
            }
        }

        Optional<SecurityAlert> selected() {
            List<SecurityAlert> shown = rows();
            return shown.isEmpty()
                    ? Optional.empty()
                    : Optional.of(shown.get(Math.min(Math.max(cursor, 0), shown.size() - 1)));
        }

        /**
         * Whether an answer with {@code id} is for this popup: the list's read, or the page's read of its alert or
         * search of its fix.
         */
        boolean waitsFor(long id) {
            return id == requestId
                    || growsBy(id)
                    || choices.opened()
                            .filter(opened -> opened.readRequestId() != 0 && opened.readRequestId() == id)
                            .isPresent()
                    || (fixes.requestId() != 0 && fixes.requestId() == id)
                    || page.filter(open -> open.fixRequestId() == id || open.readRequestId() == id)
                            .isPresent();
        }

        /**
         * One alert read in full. A Dependabot alert also looks for the pull request that fixes it; a code scanning
         * alert is read alone again, since the list leaves out its rule's help; an advisory shows what the list read.
         *
         * @param scroll the first row of the description shown
         * @param fixRequestId id of the search of the fixing pull request, 0 for an alert that has none to look for
         * @param readRequestId id of the read of the alert alone, 0 once it answered or when there is none
         * @param fix the fixing pull request, or why there is none, once GitHub answered
         * @param fixFailure why the fixing pull request could not be looked for
         * @param note what Enter last said, such as that there is no pull request to open
         */
        record AlertPage(
                SecurityAlert alert,
                int scroll,
                long fixRequestId,
                long readRequestId,
                Optional<FixingPull> fix,
                Optional<String> fixFailure,
                Optional<AppState.OpenRepo.Note> note) {

            /** An alert the list read whole, such as an advisory: nothing more is asked. */
            static AlertPage shown(SecurityAlert alert) {
                return of(alert, 0);
            }

            static AlertPage of(SecurityAlert alert, long fixRequestId) {
                return new AlertPage(alert, 0, fixRequestId, 0, Optional.empty(), Optional.empty(), Optional.empty());
            }

            /** An alert shown from the list while GitHub is asked for all of it under {@code readRequestId}. */
            static AlertPage reading(SecurityAlert alert, long readRequestId) {
                return new AlertPage(alert, 0, 0, readRequestId, Optional.empty(), Optional.empty(), Optional.empty());
            }

            /** The same read asked again under {@code id}: its answer came while the page was hidden, and was dropped. */
            AlertPage rereading(long id) {
                return new AlertPage(alert, scroll, fixRequestId, id, fix, fixFailure, note);
            }

            /** The search of the fixing pull request asked again under {@code id}, for the same reason. */
            AlertPage lookingAgain(long id) {
                return new AlertPage(alert, scroll, id, readRequestId, fix, fixFailure, note);
            }

            /** Whether the read of the alert alone has not answered yet. */
            boolean reading() {
                return readRequestId != 0;
            }

            /** The alert read alone, in place of the one from the list. */
            AlertPage withAlert(SecurityAlert value) {
                return new AlertPage(value, scroll, fixRequestId, 0, fix, fixFailure, note);
            }

            /** The alert could not be read alone: the one from the list stays, and the note says why. */
            AlertPage withReadFailure(String message) {
                return new AlertPage(
                        alert,
                        scroll,
                        fixRequestId,
                        0,
                        fix,
                        fixFailure,
                        Optional.of(AppState.OpenRepo.Note.refused("Cannot read the whole alert: " + message)));
            }

            /** Whether a fixing pull request is looked for: only Dependabot opens one. */
            boolean fixable() {
                return alert instanceof DependabotAlert;
            }

            /** Whether the search of the fixing pull request has not answered yet. */
            boolean lookingForFix() {
                return fixable() && fix.isEmpty() && fixFailure.isEmpty();
            }

            AlertPage scrolledTo(int row, int last) {
                return new AlertPage(alert, Clamp.to(row, last), fixRequestId, readRequestId, fix, fixFailure, note);
            }

            AlertPage withFix(FixingPull value) {
                return new AlertPage(
                        alert, scroll, fixRequestId, readRequestId, Optional.of(value), Optional.empty(), note);
            }

            AlertPage withFixFailure(String message) {
                return new AlertPage(alert, scroll, fixRequestId, readRequestId, fix, Optional.of(message), note);
            }

            AlertPage withNote(Optional<AppState.OpenRepo.Note> value) {
                return new AlertPage(alert, scroll, fixRequestId, readRequestId, fix, fixFailure, value);
            }
        }
    }

    /**
     * The workflows of the repository, to narrow the actions tab to one. Row 0 is every workflow; the rows after it are
     * the workflows the filter keeps, by name or by file, ignoring case. The keys type the filter while it is being
     * typed.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param workflows empty while GitHub is asked
     * @param filter the text typed after {@code /}; empty for none
     * @param typing whether the keys go to the filter
     */
    record Workflows(
            long requestId,
            Optional<List<Workflow>> workflows,
            Optional<String> failure,
            int cursor,
            String filter,
            boolean typing)
            implements RepoPopup {

        public Workflows {
            workflows = workflows.map(List::copyOf);
            filter = filter == null ? "" : filter;
        }

        static Workflows loading(long requestId) {
            return new Workflows(requestId, Optional.empty(), Optional.empty(), 0, "", false);
        }

        /** The workflows, the cursor on {@code current}, or on every workflow. */
        Workflows withWorkflows(List<Workflow> value, Optional<Workflow> current) {
            int index = current.map(
                            chosen -> value.stream().map(Workflow::id).toList().indexOf(chosen.id()) + 1)
                    .orElse(0);
            return new Workflows(requestId, Optional.of(value), Optional.empty(), Math.max(0, index), filter, typing);
        }

        Workflows withFailure(String message) {
            return new Workflows(requestId, workflows, Optional.of(message), cursor, filter, typing);
        }

        /** The filter as typed; once one is set, the cursor goes to the first workflow it keeps. */
        Workflows withFilter(String value, boolean stillTyping) {
            Workflows narrowed = new Workflows(requestId, workflows, failure, 0, value, stillTyping);
            int first = value.isEmpty() || narrowed.shown().isEmpty() ? 0 : 1;
            return new Workflows(requestId, workflows, failure, first, value, stillTyping);
        }

        Workflows typing(boolean stillTyping) {
            return new Workflows(requestId, workflows, failure, cursor, filter, stillTyping);
        }

        /** The workflows whose name or file contains the filter, ignoring case. */
        public List<Workflow> shown() {
            List<Workflow> all = workflows.orElse(List.of());
            if (filter.isEmpty()) {
                return all;
            }
            String needle = filter.toLowerCase(Locale.ROOT);
            return all.stream()
                    .filter(workflow -> workflow.name().toLowerCase(Locale.ROOT).contains(needle)
                            || workflow.file().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
        }

        /** Whether the filter keeps no workflow: the list says so. */
        public boolean noMatch() {
            return !filter.isEmpty() && shown().isEmpty();
        }

        Workflows moved(int delta) {
            int last = shown().size();
            return new Workflows(
                    requestId, workflows, failure, Math.min(Math.max(cursor + delta, 0), last), filter, typing);
        }

        /** The row under the cursor: empty for every workflow. */
        Optional<Workflow> chosen() {
            List<Workflow> shown = shown();
            return cursor == 0 || cursor > shown.size() ? Optional.empty() : Optional.of(shown.get(cursor - 1));
        }
    }

    /**
     * One workflow run: its facts and its jobs, over them the jobs with the steps of the unfolded ones once Enter opened
     * one, and over these the log of a job.
     *
     * @param requestId id of the read of the jobs: an answer with another id is dropped
     * @param jobs empty while GitHub is asked
     * @param cursor the job under the cursor
     * @param step the step of that job under the cursor, by its place in the job; empty on the job itself
     * @param unfolded the names of the jobs whose steps show: a new attempt gives the jobs other ids
     * @param stepsShown whether the jobs and their steps show, rather than the run itself
     * @param log the log of a job, over the jobs and steps until Esc closes it
     * @param artifacts what the run uploaded, listed after its jobs
     */
    record Run(
            long requestId,
            WorkflowRun run,
            Optional<List<RunJob>> jobs,
            Optional<String> failure,
            int cursor,
            OptionalInt step,
            Set<String> unfolded,
            boolean stepsShown,
            Optional<LogView> log,
            Artifacts artifacts)
            implements RepoPopup {

        public Run {
            jobs = jobs.map(List::copyOf);
            unfolded = Set.copyOf(unfolded);
        }

        /**
         * The artifacts of a run, read beside its jobs.
         *
         * @param list by name; empty while GitHub is asked
         * @param failure why GitHub could not list them
         * @param cursor the artifact under the cursor; empty while the cursor is on a job
         */
        record Artifacts(Optional<List<RunArtifact>> list, Optional<String> failure, OptionalInt cursor) {

            static final Artifacts LOADING = new Artifacts(Optional.empty(), Optional.empty(), OptionalInt.empty());

            public Artifacts {
                list = list.map(List::copyOf);
            }

            List<RunArtifact> rows() {
                return list.orElse(List.of());
            }

            Optional<RunArtifact> selected() {
                return cursor.isPresent() ? Optional.of(rows().get(cursor.getAsInt())) : Optional.empty();
            }

            Artifacts at(OptionalInt value) {
                return new Artifacts(list, failure, value);
            }

            /** Artifacts read again keep the cursor on its artifact, or near where it was. */
            Artifacts with(List<RunArtifact> value) {
                OptionalInt next = OptionalInt.empty();
                if (selected().isPresent() && !value.isEmpty()) {
                    long id = selected().get().id();
                    int index = value.stream().map(RunArtifact::id).toList().indexOf(id);
                    next = OptionalInt.of(index >= 0 ? index : Math.min(cursor.getAsInt(), value.size() - 1));
                }
                return new Artifacts(Optional.of(value), Optional.empty(), next);
            }

            Artifacts failed(String message) {
                return new Artifacts(list, Optional.of(message), cursor);
            }
        }

        Run withArtifacts(Artifacts value) {
            return new Run(requestId, run, jobs, failure, cursor, step, unfolded, stepsShown, log, value);
        }

        /** A row of the run: a job, or one of its steps. */
        record Row(int job, OptionalInt step) {}

        static Run loading(long requestId, WorkflowRun run) {
            return new Run(
                    requestId,
                    run,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    OptionalInt.empty(),
                    Set.of(),
                    false,
                    Optional.empty(),
                    Artifacts.LOADING);
        }

        /**
         * The jobs, the cursor on the first one that failed: the one to read first. The jobs that failed or still run
         * show their steps, as does the one under the cursor.
         */
        Run withJobs(List<RunJob> value) {
            Set<String> open = new HashSet<>();
            int failing = -1;
            for (int index = 0; index < value.size(); index++) {
                RunJob job = value.get(index);
                if (job.outcome() == Check.Outcome.FAILING && failing < 0) {
                    failing = index;
                }
                if (job.outcome() == Check.Outcome.FAILING || job.outcome() == Check.Outcome.PENDING) {
                    open.add(job.name());
                }
            }
            int first = Math.max(0, failing);
            if (!value.isEmpty()) {
                open.add(value.get(first).name());
            }
            return new Run(
                    requestId,
                    run,
                    Optional.of(value),
                    Optional.empty(),
                    first,
                    OptionalInt.empty(),
                    open,
                    stepsShown,
                    log,
                    artifacts);
        }

        /** Jobs read again keep the cursor on its job and its step, and the same jobs unfolded. */
        Run withJobsKept(List<RunJob> value) {
            String name = selected().map(RunJob::name).orElse("");
            int kept = Math.min(cursor, Math.max(0, value.size() - 1));
            if (!value.isEmpty() && !value.get(kept).name().equals(name)) {
                for (int index = 0; index < value.size(); index++) {
                    if (value.get(index).name().equals(name)) {
                        kept = index;
                        break;
                    }
                }
            }
            int steps = value.isEmpty() ? 0 : value.get(kept).steps().size();
            OptionalInt keptStep = step.isPresent() && step.getAsInt() < steps ? step : OptionalInt.empty();
            return new Run(
                    requestId,
                    run,
                    Optional.of(value),
                    Optional.empty(),
                    kept,
                    keptStep,
                    unfolded,
                    stepsShown,
                    log,
                    artifacts);
        }

        Run withFailure(String message) {
            return new Run(
                    requestId, run, jobs, Optional.of(message), cursor, step, unfolded, stepsShown, log, artifacts);
        }

        Run requesting(long id) {
            return new Run(id, run, jobs, Optional.empty(), cursor, step, unfolded, stepsShown, log, artifacts);
        }

        Run withRun(WorkflowRun value) {
            return new Run(
                    requestId, value.after(run), jobs, failure, cursor, step, unfolded, stepsShown, log, artifacts);
        }

        /** Opens the jobs and their steps, on the job under the cursor with its steps showing. */
        Run openSteps() {
            Run open = unfold();
            return new Run(
                    requestId, run, jobs, failure, cursor, OptionalInt.empty(), open.unfolded(), true, log, artifacts);
        }

        /** Goes back to the run, on the job whose steps were read last. */
        Run closeSteps() {
            return new Run(requestId, run, jobs, failure, cursor, OptionalInt.empty(), unfolded, false, log, artifacts);
        }

        /** The jobs in order, each followed by its steps when they show and it is unfolded. */
        List<Row> rows() {
            List<Row> rows = new ArrayList<>();
            List<RunJob> list = jobs.orElse(List.of());
            for (int job = 0; job < list.size(); job++) {
                rows.add(new Row(job, OptionalInt.empty()));
                if (stepsShown && unfolded.contains(list.get(job).name())) {
                    for (int index = 0; index < list.get(job).steps().size(); index++) {
                        rows.add(new Row(job, OptionalInt.of(index)));
                    }
                }
            }
            return rows;
        }

        /** Moves over the jobs and their steps or, on the run itself, over its jobs then its artifacts. */
        Run moved(int delta) {
            if (!stepsShown) {
                return movedOnRun(delta);
            }
            List<Row> rows = rows();
            if (rows.isEmpty()) {
                return this;
            }
            int at = Math.max(0, rows.indexOf(new Row(cursor, step)));
            Row next = rows.get(Math.clamp((long) at + delta, 0, rows.size() - 1));
            return new Run(
                    requestId, run, jobs, failure, next.job(), next.step(), unfolded, stepsShown, log, artifacts);
        }

        private Run movedOnRun(int delta) {
            int jobCount = jobs.map(List::size).orElse(0);
            int size = jobCount + artifacts.rows().size();
            if (size == 0) {
                return this;
            }
            int at = artifacts.cursor().isPresent()
                    ? jobCount + artifacts.cursor().getAsInt()
                    : jobCount == 0 ? -1 : cursor;
            int next = Math.clamp((long) at + delta, 0, size - 1);
            boolean onJob = next < jobCount;
            return new Run(
                    requestId,
                    run,
                    jobs,
                    failure,
                    onJob ? next : cursor,
                    step,
                    unfolded,
                    stepsShown,
                    log,
                    artifacts.at(onJob ? OptionalInt.empty() : OptionalInt.of(next - jobCount)));
        }

        /** Shows the steps of the job under the cursor. */
        Run unfold() {
            return selected()
                    .map(job -> {
                        Set<String> open = new HashSet<>(unfolded);
                        open.add(job.name());
                        return new Run(requestId, run, jobs, failure, cursor, step, open, stepsShown, log, artifacts);
                    })
                    .orElse(this);
        }

        /** Hides the steps of the job under the cursor, which goes back to the job. */
        Run fold() {
            return selected()
                    .map(job -> {
                        Set<String> open = new HashSet<>(unfolded);
                        open.remove(job.name());
                        return new Run(
                                requestId,
                                run,
                                jobs,
                                failure,
                                cursor,
                                OptionalInt.empty(),
                                open,
                                stepsShown,
                                log,
                                artifacts);
                    })
                    .orElse(this);
        }

        Run withLog(Optional<LogView> value) {
            return new Run(requestId, run, jobs, failure, cursor, step, unfolded, stepsShown, value, artifacts);
        }

        /** The job under the cursor, or the job of the step under it; none on an artifact. */
        Optional<RunJob> selected() {
            if (artifacts.cursor().isPresent()) {
                return Optional.empty();
            }
            List<RunJob> list = jobs.orElse(List.of());
            return list.isEmpty() ? Optional.empty() : Optional.of(list.get(Math.min(cursor, list.size() - 1)));
        }

        /**
         * Where GitHub shows the run or, among the jobs and steps, the job under the cursor at the step under it. On an
         * artifact, where GitHub serves its archive to a signed-in browser.
         */
        String url() {
            if (artifacts.selected().filter(artifact -> !artifact.expired()).isPresent()
                    && !run.url().isBlank()) {
                return run.url() + "/artifacts/" + artifacts.selected().get().id();
            }
            Optional<RunJob> job = stepsShown ? selected() : Optional.empty();
            if (job.isEmpty()) {
                return run.url();
            }
            String url = job.get().url();
            return step.isEmpty() || url.isBlank()
                    ? url
                    : url + "#step:" + job.get().steps().get(step.getAsInt()).number() + ":1";
        }
    }

    /**
     * The branches of the clone to switch to or delete, filtered by what the user types. A typed name no branch has is
     * offered last, as a new branch.
     *
     * @param requestId id of the branch read: an answer with another id is dropped
     * @param branches local and remote branches by name, without the remote's prefix; empty while git is asked
     * @param current the branch checked out now
     * @param chosen the branch picked with Enter, while its switch or its creation waits for confirmation
     * @param create whether {@code chosen} is a new branch to create
     * @param marked the names of the branches marked with space, to delete together
     * @param deletion the ways to delete the marked branches, or the one under the cursor, once Delete asks for them
     * @param pulls the pull requests GitHub has from the branches, read once git has listed them
     */
    record Branches(
            long requestId,
            Optional<List<GitBranch>> branches,
            String current,
            String filter,
            int cursor,
            Optional<String> failure,
            Optional<String> chosen,
            boolean create,
            List<String> marked,
            Optional<Deletion> deletion,
            Pulls pulls)
            implements RepoPopup {

        public Branches {
            branches = branches.map(List::copyOf);
            marked = List.copyOf(marked);
            pulls = pulls == null ? Pulls.NONE : pulls;
        }

        /**
         * The pull requests GitHub has from the branches, by branch: a branch asked with none has no entry. A refresh
         * keeps what was found until the new answer replaces it.
         *
         * @param requestId id of the read: an answer with another id is dropped
         * @param asked the branches GitHub was asked about, answered or not
         * @param found the latest pull request of each branch that has one
         * @param reading whether an answer is awaited
         * @param failure why GitHub could not say
         */
        public record Pulls(
                long requestId,
                Set<String> asked,
                Map<String, BranchPull> found,
                boolean reading,
                Optional<String> failure) {

            public static final Pulls NONE = new Pulls(0, Set.of(), Map.of(), false, Optional.empty());

            public Pulls {
                asked = Set.copyOf(asked);
                found = Map.copyOf(found);
            }

            /** A read of {@code names} more, keeping what is known. */
            Pulls requesting(long id, List<String> names) {
                Set<String> next = new HashSet<>(asked);
                next.addAll(names);
                return new Pulls(id, next, found, true, Optional.empty());
            }

            Pulls answered(List<BranchPull> pulls, List<String> names) {
                Map<String, BranchPull> next = new HashMap<>(found);
                names.forEach(next::remove);
                pulls.forEach(pull -> next.put(pull.branch(), pull));
                return new Pulls(requestId, asked, next, false, Optional.empty());
            }

            Pulls failed(String message) {
                return new Pulls(requestId, asked, found, false, Optional.of(message));
            }

            /** Whether GitHub answered about {@code branch}: a branch with no entry in {@code found} then has none. */
            public boolean known(String branch) {
                return asked.contains(branch) && !(reading && !found.containsKey(branch));
            }
        }

        /** The latest pull request from the branch, once GitHub said. */
        public Optional<BranchPull> pull(GitBranch branch) {
            return Optional.ofNullable(pulls.found().get(branch.name()));
        }

        static Branches loading(long requestId, String current) {
            return new Branches(
                    requestId,
                    Optional.empty(),
                    current,
                    "",
                    0,
                    Optional.empty(),
                    Optional.empty(),
                    false,
                    List.of(),
                    Optional.empty(),
                    Pulls.NONE);
        }

        /**
         * The picker read again after a deletion, keeping the pull requests found so far, and the filter while it keeps
         * another branch: a cleanup goes on where it was.
         */
        static Branches reloading(long requestId, String current, Optional<Branches> before) {
            Branches loading = loading(requestId, current);
            return before.map(old -> loading.withFilter(old.filterLeft()).withPulls(old.pulls()))
                    .orElse(loading);
        }

        private String filterLeft() {
            List<GitBranch> deleted = deletion.map(Deletion::branches).orElse(List.of());
            return deleted.containsAll(shown()) ? "" : filter;
        }

        /**
         * The branches the filter keeps. A plain word is looked for in the name, ignoring case; {@code remote:<r>} keeps
         * the branches that remote has, {@code is:gone} those whose upstream the last fetch found deleted, {@code
         * is:local} those the clone has here, {@code pr:merged}, {@code pr:open}, {@code pr:closed} and {@code pr:none}
         * by the latest pull request from the branch; a leading {@code -} excludes. {@code -remote:upstream} keeps the
         * branches only here too: upstream does not have them.
         */
        public List<GitBranch> shown() {
            return Rows.of(this);
        }

        private List<GitBranch> filtered() {
            FilterQuery query = FilterQuery.parse(filter);
            return branches.orElse(List.of()).stream()
                    .filter(branch -> query.matches(branch, Branches::named, this::qualifies))
                    .toList();
        }

        /**
         * The last rows worked out, by the identity of the branches and of their pull requests, and the filter: one
         * frame asks for them many times.
         */
        private static final class Rows {

            private record Entry(List<GitBranch> branches, Pulls pulls, String filter, List<GitBranch> rows) {}

            private static Entry last;

            static synchronized List<GitBranch> of(Branches picker) {
                List<GitBranch> all = picker.branches.orElse(List.of());
                Entry entry = last;
                if (entry == null
                        || entry.branches() != all
                        || entry.pulls() != picker.pulls
                        || !entry.filter().equals(picker.filter)) {
                    entry = new Entry(all, picker.pulls, picker.filter, picker.filtered());
                    last = entry;
                }
                return entry.rows();
            }
        }

        private static boolean named(GitBranch branch, FilterQuery.Term term) {
            return FilterQuery.contains(branch.name(), term.text());
        }

        private Optional<Boolean> qualifies(GitBranch branch, FilterQuery.Term term) {
            return switch (term.key().orElseThrow()) {
                case "pr" -> {
                    Optional<WorkItem.State> state = pull(branch).map(BranchPull::state);
                    yield switch (term.value()) {
                        case "merged" ->
                            Optional.of(
                                    state.filter(WorkItem.State.MERGED::equals).isPresent());
                        case "open" ->
                            Optional.of(
                                    state.filter(WorkItem.State.OPEN::equals).isPresent());
                        case "closed" ->
                            Optional.of(
                                    state.filter(WorkItem.State.CLOSED::equals).isPresent());
                        // A branch GitHub has not answered about yet is not taken for one without a pull request
                        case "none" -> Optional.of(state.isEmpty() && pulls.known(branch.name()));
                        default -> Optional.empty();
                    };
                }
                case "remote" -> Optional.of(branch.remotes().stream().anyMatch(term.value()::equalsIgnoreCase));
                case "is" ->
                    switch (term.value()) {
                        case "gone" -> Optional.of(branch.gone());
                        case "local" -> Optional.of(branch.local());
                        default -> Optional.empty();
                    };
                default -> Optional.empty();
            };
        }

        /** Whether the filter ends with a qualifier ({@code is:gone}, {@code -remote:origin}): space then starts a word. */
        public boolean afterQualifier() {
            String word = filter.substring(filter.lastIndexOf(' ') + 1);
            int colon = word.indexOf(':');
            return colon > 0 && colon < word.length() - 1;
        }

        /** The qualifiers the filter knows, for its suggestions and Tab: one {@code remote:} per remote the list names. */
        public List<String> qualifiers() {
            List<String> qualifiers =
                    new ArrayList<>(List.of("is:gone", "is:local", "pr:merged", "pr:open", "pr:closed", "pr:none"));
            remotes().forEach(remote -> qualifiers.add("remote:" + remote));
            return List.copyOf(qualifiers);
        }

        /** The remotes the branches name, sorted: a remote's place in it gives its colour. */
        public List<String> remotes() {
            return branches.orElse(List.of()).stream()
                    .flatMap(branch -> branch.remotes().stream())
                    .distinct()
                    .sorted()
                    .toList();
        }

        /**
         * The typed name, once the branches are read, when no branch has it and git could name a branch so: no space,
         * no colon (a qualifier is no name) and no leading minus (an exclusion is no name either).
         */
        public Optional<String> newName() {
            String name = filter.strip();
            if (branches.isEmpty()
                    || name.isEmpty()
                    || name.startsWith("-")
                    || name.contains(":")
                    || name.chars().anyMatch(Character::isWhitespace)) {
                return Optional.empty();
            }
            return branches.get().stream().anyMatch(branch -> branch.name().equals(name))
                    ? Optional.empty()
                    : Optional.of(name);
        }

        /** The branches shown, then the new branch when one is offered. */
        public int rows() {
            return shown().size() + (newName().isPresent() ? 1 : 0);
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** Whether the cursor is on the new branch row. */
        public boolean onNew() {
            return newName().isPresent() && clampedCursor() == shown().size();
        }

        /** The existing branch under the cursor. */
        public Optional<GitBranch> selected() {
            List<GitBranch> shown = shown();
            return shown.isEmpty() || onNew() ? Optional.empty() : Optional.of(shown.get(clampedCursor()));
        }

        /** The marked branches, in the list's order, whether the filter shows them or not. */
        public List<GitBranch> markedBranches() {
            if (marked.isEmpty()) {
                return List.of();
            }
            Set<String> marked = Set.copyOf(this.marked);
            return branches.orElse(List.of()).stream()
                    .filter(branch -> marked.contains(branch.name()))
                    .toList();
        }

        /** What Delete acts on: the marked branches, or the one under the cursor when none is marked. */
        public List<GitBranch> targets() {
            List<GitBranch> chosen = markedBranches();
            return chosen.isEmpty() ? selected().map(List::of).orElse(List.of()) : chosen;
        }

        private Branches with(
                Optional<List<GitBranch>> branches,
                String filter,
                int cursor,
                Optional<String> failure,
                Optional<String> chosen,
                boolean create,
                List<String> marked,
                Optional<Deletion> deletion) {
            return new Branches(
                    requestId, branches, current, filter, cursor, failure, chosen, create, marked, deletion, pulls);
        }

        /** The cursor stays on its branch: a filter on the pull requests keeps others once GitHub answers. */
        Branches withPulls(Pulls value) {
            Branches next = new Branches(
                    requestId, branches, current, filter, cursor, failure, chosen, create, marked, deletion, value);
            int at = selected().map(next.shown()::indexOf).orElse(-1);
            return at < 0 ? next : next.with(branches, filter, at, failure, chosen, create, marked, deletion);
        }

        /**
         * The branches to ask GitHub about: those not asked yet, the local ones first, at most {@link
         * BranchClient#BRANCH_PULLS_LIMIT}. The default branch is no pull request's head.
         */
        List<String> pullsToAsk(String defaultBranch) {
            List<GitBranch> all = branches.orElse(List.of());
            return Stream.concat(
                            all.stream().filter(GitBranch::local), all.stream().filter(branch -> !branch.local()))
                    .map(GitBranch::name)
                    .filter(name ->
                            !name.equals(defaultBranch) && !pulls.asked().contains(name))
                    .limit(BranchClient.BRANCH_PULLS_LIMIT)
                    .toList();
        }

        /** A new list keeps the marks of the branches still in it. */
        Branches withBranches(List<GitBranch> value) {
            List<String> kept = marked.stream()
                    .filter(name ->
                            value.stream().anyMatch(branch -> branch.name().equals(name)))
                    .toList();
            return with(Optional.of(value), filter, 0, Optional.empty(), chosen, create, kept, deletion);
        }

        Branches withFailure(String message) {
            return with(branches, filter, cursor, Optional.of(message), chosen, create, marked, deletion);
        }

        Branches withFilter(String value) {
            return with(branches, value, 0, failure, chosen, create, marked, deletion);
        }

        Branches moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return with(
                    branches,
                    filter,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    failure,
                    chosen,
                    create,
                    marked,
                    deletion);
        }

        /** Marks the branch under the cursor, or unmarks it, then moves down as a list's marks do. */
        Branches toggledMark() {
            Optional<GitBranch> branch = selected();
            if (branch.isEmpty()) {
                return this;
            }
            List<String> next = new ArrayList<>(marked);
            if (!next.remove(branch.get().name())) {
                next.add(branch.get().name());
            }
            return with(branches, filter, cursor, Optional.empty(), chosen, create, next, deletion)
                    .moved(1);
        }

        /**
         * Marks every branch shown that {@code markable} allows, or unmarks them when they are all marked already. The
         * marks made under another filter stay.
         */
        Branches markedAll(Predicate<GitBranch> markable) {
            List<String> names =
                    shown().stream().filter(markable).map(GitBranch::name).toList();
            if (names.isEmpty()) {
                return this;
            }
            List<String> next = new ArrayList<>(marked);
            if (marked.containsAll(names)) {
                next.removeAll(names);
            } else {
                names.stream().filter(name -> !next.contains(name)).forEach(next::add);
            }
            return with(branches, filter, cursor, Optional.empty(), chosen, create, next, deletion);
        }

        Branches withChosen(Optional<String> value) {
            return with(branches, filter, cursor, failure, value, false, marked, Optional.empty());
        }

        Branches creating(String name) {
            return with(branches, filter, cursor, failure, Optional.of(name), true, marked, Optional.empty());
        }

        Branches withDeletion(Optional<Deletion> value) {
            return with(branches, filter, cursor, Optional.empty(), Optional.empty(), false, marked, value);
        }

        /**
         * One way to delete the branches: here, on one remote, or both. A branch takes part only where it lives: a
         * remote branch has no local one to delete, and the checked-out branch is never deleted here.
         *
         * @param local whether the local branches go
         * @param remote the remote whose copies go, if any
         * @param deletions one per branch it deletes something of
         */
        record Choice(boolean local, Optional<String> remote, List<BranchDeletion> deletions) {

            public Choice {
                deletions = List.copyOf(deletions);
            }

            /** In words: "locally", "on origin" or "locally and on origin". */
            public String where() {
                return remote.map(name -> (local ? "locally and on " : "on ") + name)
                        .orElse("locally");
            }
        }

        /**
         * The ways to delete one or more branches. Git counts first what each would lose.
         *
         * @param requestId id of the count: an answer with another id is dropped
         * @param branches the branches to delete, the marked ones or the one under the cursor
         * @param choices one row per way, the local branches first
         * @param lost per choice, the commits no other branch or tag has; empty while git counts
         */
        record Deletion(
                long requestId,
                List<GitBranch> branches,
                List<Choice> choices,
                Optional<List<Integer>> lost,
                int cursor,
                Optional<String> failure) {

            public Deletion {
                branches = List.copyOf(branches);
                choices = List.copyOf(choices);
                lost = lost.map(List::copyOf);
            }

            /**
             * Every way to delete {@code branches}: the local branches, each remote's copies, and both together. A way
             * that would delete nothing is left out.
             */
            static Deletion of(long requestId, List<GitBranch> branches, String current) {
                List<String> remotes = branches.stream()
                        .flatMap(branch -> branch.remotes().stream())
                        .distinct()
                        .sorted()
                        .toList();
                List<Choice> choices = new ArrayList<>();
                choice(branches, current, true, Optional.empty()).ifPresent(choices::add);
                for (String remote : remotes) {
                    choice(branches, current, false, Optional.of(remote)).ifPresent(choices::add);
                    choice(branches, current, true, Optional.of(remote))
                            .filter(both -> both.deletions().stream().anyMatch(BranchDeletion::local))
                            .ifPresent(choices::add);
                }
                return new Deletion(requestId, branches, choices, Optional.empty(), 0, Optional.empty());
            }

            private static Optional<Choice> choice(
                    List<GitBranch> branches, String current, boolean local, Optional<String> remote) {
                List<BranchDeletion> deletions = new ArrayList<>();
                for (GitBranch branch : branches) {
                    // Git refuses to delete a branch another worktree has checked out
                    boolean here = local
                            && branch.local()
                            && !branch.name().equals(current)
                            && branch.worktree().isEmpty();
                    Optional<String> there = remote.filter(branch.remotes()::contains);
                    if (here || there.isPresent()) {
                        deletions.add(new BranchDeletion(branch.name(), here, there));
                    }
                }
                return deletions.isEmpty() ? Optional.empty() : Optional.of(new Choice(local, remote, deletions));
            }

            public int clampedCursor() {
                return Clamp.index(cursor, choices.size());
            }

            /** The choice under the cursor, once git has counted what it loses. */
            public Optional<Choice> selected() {
                return choices.isEmpty() || lost.isEmpty()
                        ? Optional.empty()
                        : Optional.of(choices.get(clampedCursor()));
            }

            /** What the choice under the cursor loses, once counted. */
            public int lostBySelected() {
                return lost.map(counts -> counts.get(clampedCursor())).orElse(0);
            }

            Deletion moved(int delta) {
                int next = Clamp.index(clampedCursor() + delta, choices.size());
                return new Deletion(requestId, branches, choices, lost, next, failure);
            }

            Deletion withLost(List<Integer> value) {
                return new Deletion(requestId, branches, choices, Optional.of(value), cursor, Optional.empty());
            }

            Deletion withFailure(String message) {
                return new Deletion(requestId, branches, choices, lost, cursor, Optional.of(message));
            }
        }
    }

    /** Where the keys go in a form of a title and a text: the commit message, or a new pull request. */
    enum Field {
        TITLE,
        BODY,
        /** The repository a new pull request goes to: ← and → switch it. */
        TARGET,
        /** The branch a new pull request merges into, typed. */
        BASE
    }

    /**
     * A title on one line and a text under it, with what they started from, so Esc asks before it drops an edit.
     *
     * @param discarding whether Esc was pressed once with edits: a second Esc drops them
     * @param completion the mentions and references offered in the text, for a new pull request's description
     */
    record Message(
            PullPopup.Title title,
            TextEdit body,
            String startTitle,
            String startBody,
            boolean discarding,
            Completion completion) {

        static Message of(String title, String body) {
            return new Message(
                    PullPopup.Title.of(title),
                    TextEdit.of(body),
                    title,
                    TextEdit.of(body).text(),
                    false,
                    Completion.NONE);
        }

        public boolean changed() {
            return !title.text().equals(startTitle) || !body.text().equals(startBody);
        }

        Message withTitle(PullPopup.Title value) {
            return new Message(value, body, startTitle, startBody, false, completion);
        }

        Message withBody(TextEdit value) {
            return new Message(title, value, startTitle, startBody, false, completion.edited());
        }

        Message askingToDiscard() {
            return new Message(title, body, startTitle, startBody, true, completion);
        }

        Message withCompletion(Completion value) {
            return new Message(title, body, startTitle, startBody, discarding, value);
        }

        Message completed(TextEdit text, Completion value) {
            return new Message(title, text, startTitle, startBody, false, value);
        }

        /** The title then, after a blank line, the text when there is one: as git and GitHub keep a message. */
        public String full() {
            String text = body.text().strip();
            return title.text().strip() + (text.isEmpty() ? "" : "\n\n" + text);
        }
    }

    /**
     * A commit of the clone: the message, and the files that go in. Ctrl+S proposes it, Enter in the confirmation runs
     * it, and git's hooks run as they would from a terminal.
     *
     * @param branch the branch the commit goes on
     * @param paths the files marked in the tree; empty commits every change
     * @param changed how many files have a change, for "every change"
     * @param focus {@link Field#TITLE} or {@link Field#BODY}
     * @param note why the last Ctrl+S or the commit was refused
     */
    record Commit(
            String branch,
            List<String> paths,
            int changed,
            Message message,
            Field focus,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note)
            implements RepoPopup {

        public Commit {
            paths = List.copyOf(paths);
        }

        static Commit of(String branch, List<String> paths, int changed) {
            return new Commit(
                    branch, paths, changed, Message.of("", ""), Field.TITLE, false, Optional.empty(), Optional.empty());
        }

        /** Whether the editor takes the keys as text: not while the confirmation or the commit waits. */
        public boolean writing() {
            return !proposed && running.isEmpty();
        }

        /** How many files go in. */
        public int count() {
            return paths.isEmpty() ? changed : paths.size();
        }

        Commit withMessage(Message value) {
            return new Commit(branch, paths, changed, value, focus, false, running, Optional.empty());
        }

        Commit focused(Field value) {
            return new Commit(branch, paths, changed, message, value, false, running, Optional.empty());
        }

        Commit withProposed(boolean value) {
            return new Commit(branch, paths, changed, message, focus, value, running, Optional.empty());
        }

        Commit started(long id) {
            return new Commit(branch, paths, changed, message, focus, false, Optional.of(id), Optional.empty());
        }

        Commit withNote(String value) {
            return new Commit(branch, paths, changed, message, focus, false, Optional.empty(), Optional.of(value));
        }
    }

    /**
     * A new pull request from the branch checked out in the clone. Its targets, its title and its template are read
     * first; then Ctrl+S proposes it and Enter in the confirmation sends it.
     *
     * @param requestId id of the read of the targets and the template: an answer with another id is dropped
     * @param repo the repository on screen, which has the branch
     * @param branch the branch with the changes
     * @param targets where it may go, the fork's parent first; empty while they are read
     * @param target the index of the chosen target
     * @param base the branch it merges into, the target's default branch to start with
     * @param note why the last Ctrl+S or GitHub refused it
     */
    record NewPull(
            long requestId,
            RepoRef repo,
            String branch,
            Optional<List<Target>> targets,
            Optional<String> failure,
            int target,
            Message message,
            PullPopup.Title base,
            Field focus,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note)
            implements RepoPopup, Completing {

        /** A repository the pull request may go to, and the branch it merges into there unless the user types another. */
        public record Target(RepoRef repo, String defaultBranch) {}

        public NewPull {
            targets = targets.map(List::copyOf);
        }

        static NewPull loading(long requestId, RepoRef repo, String branch) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Message.of("", ""),
                    PullPopup.Title.of(""),
                    Field.TITLE,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        public boolean loading() {
            return targets.isEmpty() && failure.isEmpty();
        }

        /** Whether the form takes the keys as text: once read, and not while the confirmation or the call waits. */
        public boolean writing() {
            return targets.isPresent() && !proposed && running.isEmpty();
        }

        public Optional<Target> chosen() {
            List<Target> list = targets.orElse(List.of());
            return list.isEmpty() ? Optional.empty() : Optional.of(list.get(Math.min(target, list.size() - 1)));
        }

        /** The head as GitHub takes it: the branch alone in the same repository, {@code owner:branch} across forks. */
        public String head() {
            boolean across = chosen().map(Target::repo).filter(repo::equals).isEmpty();
            return across ? repo.owner() + ":" + branch : branch;
        }

        /** The draft to send, or why it cannot be sent yet. */
        Optional<String> refusal() {
            if (message.title().text().isBlank()) {
                return Optional.of("A pull request needs a title");
            }
            String into = base.text().strip();
            if (into.isEmpty()) {
                return Optional.of("Name the branch to merge into");
            }
            if (chosen().map(Target::repo).filter(repo::equals).isPresent() && into.equals(branch)) {
                return Optional.of(branch + " cannot be merged into itself: pick another base branch");
            }
            return Optional.empty();
        }

        NewPull loaded(List<Target> value, Message text) {
            String into = value.isEmpty() ? "" : value.getFirst().defaultBranch();
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    Optional.of(value),
                    Optional.empty(),
                    0,
                    text,
                    PullPopup.Title.of(into),
                    text.title().text().isBlank() ? Field.TITLE : Field.BODY,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** The description, while it takes the keys. */
        @Override
        public Optional<TextEdit> completing() {
            return writing() && focus == Field.BODY ? Optional.of(message.body()) : Optional.empty();
        }

        @Override
        public Completion completion() {
            return message.completion();
        }

        @Override
        public NewPull withCompletion(Completion value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message.withCompletion(value),
                    base,
                    focus,
                    proposed,
                    running,
                    note);
        }

        @Override
        public NewPull completed(TextEdit text, Completion value) {
            return withMessage(message.completed(text, value));
        }

        NewPull withFailure(String value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    Optional.of(value),
                    target,
                    message,
                    base,
                    focus,
                    false,
                    Optional.empty(),
                    note);
        }

        /** Another target: the base becomes its default branch. */
        NewPull switched(int delta) {
            List<Target> list = targets.orElse(List.of());
            if (list.size() < 2) {
                return this;
            }
            int next = Math.floorMod(target + delta, list.size());
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    next,
                    message,
                    PullPopup.Title.of(list.get(next).defaultBranch()),
                    focus,
                    false,
                    running,
                    Optional.empty());
        }

        NewPull withMessage(Message value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    value,
                    base,
                    focus,
                    false,
                    running,
                    Optional.empty());
        }

        NewPull withBase(PullPopup.Title value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message,
                    value,
                    focus,
                    false,
                    running,
                    Optional.empty());
        }

        NewPull focused(Field value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message,
                    base,
                    value,
                    false,
                    running,
                    Optional.empty());
        }

        NewPull withProposed(boolean value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message,
                    base,
                    focus,
                    value,
                    running,
                    Optional.empty());
        }

        NewPull started(long id) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message,
                    base,
                    focus,
                    false,
                    Optional.of(id),
                    Optional.empty());
        }

        NewPull withNote(String value) {
            return new NewPull(
                    requestId,
                    repo,
                    branch,
                    targets,
                    failure,
                    target,
                    message,
                    base,
                    focus,
                    false,
                    Optional.empty(),
                    Optional.of(value));
        }
    }

    /**
     * One file of the clone, or of a branch on GitHub for a repository that is not cloned, shown read-only with syntax
     * colours.
     *
     * @param requestId id of the read: an answer with another id is dropped
     * @param path the path relative to the clone, as the file tree shows it
     * @param text the file's text, empty while it is read
     * @param failure why it cannot be shown: unreadable, too large or binary
     * @param scroll the first line shown
     * @param column the first column shown, for lines wider than the popup
     * @param commit the commit the file is read at on GitHub, or empty for a clone's file
     * @param markdown whether the text is laid out as Markdown rather than shown line by line: a Markdown file
     * @param blaming the blame shown beside the lines, once b asked for it
     * @param line the line a jump opened the file at, from 0, marked in the viewer: a match of a search, or the line of
     *     a diff
     * @param back the popup Esc goes back to: the search or the diff the file was opened from
     */
    record File(
            long requestId,
            String path,
            Optional<String> text,
            Optional<String> failure,
            int scroll,
            int column,
            Optional<String> commit,
            boolean markdown,
            Optional<Blaming> blaming,
            OptionalInt line,
            Optional<RepoPopup> back)
            implements RepoPopup {

        File(
                long requestId,
                String path,
                Optional<String> text,
                Optional<String> failure,
                int scroll,
                int column,
                Optional<String> commit,
                boolean markdown,
                Optional<Blaming> blaming) {
            this(
                    requestId,
                    path,
                    text,
                    failure,
                    scroll,
                    column,
                    commit,
                    markdown,
                    blaming,
                    OptionalInt.empty(),
                    Optional.empty());
        }

        /** A file of the clone, laid out from Markdown when {@code markdown}. */
        static File loading(long requestId, String path, boolean markdown) {
            return new File(
                    requestId,
                    path,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    0,
                    Optional.empty(),
                    markdown,
                    Optional.empty());
        }

        static File onGitHub(long requestId, String path, String commit, boolean markdown) {
            return new File(
                    requestId,
                    path,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    0,
                    Optional.of(commit),
                    markdown,
                    Optional.empty());
        }

        /**
         * Opened at {@code value}, from 0, a third of {@code visible} rows below the top so the lines before it show
         * too. A Markdown file then shows its source: a line number means nothing in the laid out text.
         */
        File at(int value, int visible) {
            int top = Math.max(0, value - Math.max(0, visible / 3));
            return new File(
                    requestId,
                    path,
                    text,
                    failure,
                    top,
                    column,
                    commit,
                    false,
                    blaming,
                    OptionalInt.of(Math.max(0, value)),
                    back);
        }

        File withBack(Optional<RepoPopup> value) {
            return new File(requestId, path, text, failure, scroll, column, commit, markdown, blaming, line, value);
        }

        public int lineCount() {
            return text.map(value -> (int) value.lines().count()).orElse(0);
        }

        /** The widest line, tabs as the viewer shows them: ← and → stop where the last column is still in view. */
        int widestLine() {
            return markdown && blaming.isEmpty()
                    ? 0
                    : text.map(value -> value.lines()
                                    .mapToInt(line -> line.replace("\t", "    ").length())
                                    .max()
                                    .orElse(0))
                            .orElse(0);
        }

        /** The text read; a file read again keeps its place, as far as its new length allows. */
        File withText(String value) {
            int last = Math.max(0, (int) value.lines().count() - 1);
            return new File(
                    requestId,
                    path,
                    Optional.of(value),
                    Optional.empty(),
                    Math.min(scroll, last),
                    column,
                    commit,
                    markdown,
                    Optional.empty(),
                    line,
                    back);
        }

        /** The same file read again: it stays on screen until the new text comes, without its blame. */
        File rereading(long id) {
            return new File(
                    id, path, text, Optional.empty(), scroll, column, commit, markdown, Optional.empty(), line, back);
        }

        File withFailure(String message) {
            return new File(
                    requestId, path, text, Optional.of(message), scroll, column, commit, markdown, blaming, line, back);
        }

        File scrolledTo(int row, int last) {
            return new File(
                    requestId, path, text, failure, Clamp.to(row, last), column, commit, markdown, blaming, line, back);
        }

        File shifted(int delta) {
            int last = Math.max(0, widestLine() - 1);
            return new File(
                    requestId,
                    path,
                    text,
                    failure,
                    scroll,
                    Math.min(Math.max(0, column + delta), last),
                    commit,
                    markdown,
                    blaming,
                    line,
                    back);
        }

        File withBlaming(Optional<Blaming> value) {
            return new File(requestId, path, text, failure, scroll, column, commit, markdown, value, line, back);
        }

        /** Laid out from Markdown: the README, unless the blame shows its lines. */
        public boolean laidOut() {
            return markdown && blaming.isEmpty();
        }
    }

    /**
     * The files of the overview's tree, found by a typed name: the clone's, or those of the branch on GitHub. Nothing is
     * read: the tree already holds every path.
     *
     * @param paths every file of the tree
     * @param found the paths that match the filter, best first
     * @param reading whether more files of the branch are being read from GitHub
     */
    record FindFile(List<String> paths, String filter, FileFinder.Found found, int cursor, boolean reading)
            implements RepoPopup {

        public FindFile {
            paths = List.copyOf(paths);
        }

        static FindFile of(List<String> paths, boolean reading) {
            return new FindFile(paths, "", FileFinder.find(paths, ""), 0, reading);
        }

        /** The tree grew while the name was typed: the cursor stays on its file while it is found. */
        FindFile withPaths(List<String> value, boolean more) {
            FileFinder.Found next = FileFinder.find(value, filter);
            Optional<String> shown = selected().map(FileFinder.Match::path);
            int at =
                    next.matches().stream().map(FileFinder.Match::path).toList().indexOf(shown.orElse(""));
            return new FindFile(value, filter, next, Math.max(0, at), more);
        }

        FindFile withFilter(String value) {
            return new FindFile(paths, value, FileFinder.find(paths, value), 0, reading);
        }

        public int clampedCursor() {
            return Clamp.index(cursor, found.matches().size());
        }

        FindFile moved(int delta) {
            int last = Math.max(0, found.matches().size() - 1);
            return new FindFile(paths, filter, found, Math.min(Math.max(clampedCursor() + delta, 0), last), reading);
        }

        public Optional<FileFinder.Match> selected() {
            List<FileFinder.Match> matches = found.matches();
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(clampedCursor()));
        }
    }

    /**
     * Text searched in the clone's files with git grep, as typed. Enter searches the text typed, and once the matches
     * are those of that text, opens the file of the one under the cursor at its line; Esc there comes back here.
     *
     * @param requestId id of the last search: an answer with another id is dropped
     * @param query the text typed
     * @param searched the text the matches are for, once a search was asked
     * @param found the lines git found, empty while it searches
     * @param failure why git could not search
     */
    record Search(
            long requestId,
            String query,
            Optional<String> searched,
            Optional<GrepMatch.Found> found,
            Optional<String> failure,
            int cursor)
            implements RepoPopup {

        static final Search EMPTY = new Search(0, "", Optional.empty(), Optional.empty(), Optional.empty(), 0);

        /** Whether git is searching. */
        public boolean searching() {
            return searched.isPresent() && found.isEmpty() && failure.isEmpty();
        }

        /** Whether the matches shown are those of the text typed: Enter then opens one instead of searching. */
        public boolean current() {
            return searched.filter(text -> text.equals(query.strip())).isPresent() && found.isPresent();
        }

        public List<GrepMatch> matches() {
            return found.map(GrepMatch.Found::matches).orElse(List.of());
        }

        public int clampedCursor() {
            return Clamp.index(cursor, matches().size());
        }

        public Optional<GrepMatch> selected() {
            List<GrepMatch> matches = matches();
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(clampedCursor()));
        }

        /** The text typed changes; the matches of the last search stay until another is asked. */
        Search withQuery(String value) {
            return new Search(requestId, value, searched, found, failure, cursor);
        }

        Search searching(long id) {
            return new Search(id, query, Optional.of(query.strip()), Optional.empty(), Optional.empty(), 0);
        }

        Search withFound(GrepMatch.Found value) {
            return new Search(requestId, query, searched, Optional.of(value), Optional.empty(), cursor);
        }

        /** The same search asked again: its matches stay until the answer. */
        Search rereading(long id) {
            return new Search(id, query, searched, found, failure, cursor);
        }

        Search withFailure(String message) {
            return new Search(requestId, query, searched, Optional.empty(), Optional.of(message), 0);
        }

        Search moved(int delta) {
            int last = Math.max(0, matches().size() - 1);
            return new Search(
                    requestId, query, searched, found, failure, Math.min(Math.max(clampedCursor() + delta, 0), last));
        }

        Search cleared() {
            return EMPTY;
        }
    }

    /**
     * The blame over a file in the viewer: who last changed each line, a cursor on one line, and the diff of that
     * line's commit once Enter opens it.
     *
     * @param requestId id of the blame read: an answer with another id is dropped; the diff carries its own
     * @param blame the blame, empty while it is read
     * @param cursor the line under the cursor, from 0
     * @param diff the commit of the line under the cursor, once Enter opens it
     */
    record Blaming(
            long requestId,
            Optional<Blame> blame,
            Optional<String> failure,
            int cursor,
            Optional<PullPopup.Diff> diff) {

        static Blaming loading(long requestId) {
            return new Blaming(requestId, Optional.empty(), Optional.empty(), 0, Optional.empty());
        }

        Blaming withBlame(Blame value) {
            return new Blaming(requestId, Optional.of(value), Optional.empty(), cursor, diff);
        }

        Blaming withFailure(String message) {
            return new Blaming(requestId, blame, Optional.of(message), cursor, diff);
        }

        Blaming withCursor(int value) {
            return new Blaming(requestId, blame, failure, value, diff);
        }

        Blaming withDiff(Optional<PullPopup.Diff> value) {
            return new Blaming(requestId, blame, failure, cursor, value);
        }

        /** The lines under the cursor, with the commit that last changed them. */
        public Optional<Blame.Range> chosen() {
            return blame.flatMap(found -> found.at(cursor + 1));
        }
    }

    /**
     * A new issue: first the template it starts from, then its title and description, then the confirmation. Nothing is
     * written before Enter in the confirmation.
     *
     * @param requestId id of the template read: an answer with another id is dropped
     * @param templates the repository's templates, empty while GitHub is asked
     * @param failure why the templates could not be read; a blank issue is still offered
     * @param cursor the row of the template chooser: a template, the blank issue, or a contact link
     * @param draft the issue being written, once a template is chosen
     * @param proposed whether the draft waits for Enter in the confirmation
     * @param running the id of the create call while it runs
     * @param note why Ctrl+S or GitHub refused the draft, shown under the editor until the next key
     * @param parent the number of the open issue that the new issue becomes a sub-issue of, once GitHub creates it
     */
    record NewIssue(
            long requestId,
            Optional<IssueTemplates> templates,
            Optional<String> failure,
            int cursor,
            Optional<Draft> draft,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note,
            Optional<Integer> parent)
            implements RepoPopup, Completing {

        static NewIssue loading(long requestId) {
            return loading(requestId, Optional.empty());
        }

        static NewIssue loading(long requestId, Optional<Integer> parent) {
            return new NewIssue(
                    requestId,
                    Optional.empty(),
                    Optional.empty(),
                    0,
                    Optional.empty(),
                    false,
                    Optional.empty(),
                    Optional.empty(),
                    parent);
        }

        /** What the chooser lists: the templates and the blank issue. A failed read still offers a blank issue. */
        public List<IssueTemplate> choices() {
            if (templates.isPresent()) {
                return templates.get().choices();
            }
            return failure.isPresent() ? List.of(IssueTemplate.blank()) : List.of();
        }

        /** The contact links, listed after the templates: o opens one in the browser. */
        public List<IssueTemplates.Link> links() {
            return templates.map(IssueTemplates::links).orElse(List.of());
        }

        public boolean loading() {
            return templates.isEmpty() && failure.isEmpty();
        }

        /** Whether the new issue becomes a sub-issue of the open issue. */
        public boolean sub() {
            return parent.isPresent();
        }

        int rows() {
            return choices().size() + links().size();
        }

        public int clampedCursor() {
            return Clamp.index(cursor, rows());
        }

        /** Whether the editor is open and takes the keys as text: not while the confirmation or the call waits. */
        public boolean writing() {
            return draft.isPresent() && !proposed && running.isEmpty();
        }

        /** The description, while it takes the keys. */
        @Override
        public Optional<TextEdit> completing() {
            return draft.filter(written -> writing() && !written.onTitle()).map(Draft::body);
        }

        @Override
        public Completion completion() {
            return draft.map(Draft::completion).orElse(Completion.NONE);
        }

        @Override
        public NewIssue withCompletion(Completion value) {
            return new NewIssue(
                    requestId,
                    templates,
                    failure,
                    cursor,
                    draft.map(written -> written.withCompletion(value)),
                    proposed,
                    running,
                    note,
                    parent);
        }

        @Override
        public NewIssue completed(TextEdit text, Completion value) {
            return withDraft(draft.map(written -> written.completed(text, value)));
        }

        NewIssue withTemplates(IssueTemplates value) {
            return new NewIssue(
                    requestId, Optional.of(value), Optional.empty(), 0, draft, proposed, running, note, parent);
        }

        NewIssue withFailure(String message) {
            return new NewIssue(requestId, templates, Optional.of(message), 0, draft, proposed, running, note, parent);
        }

        NewIssue moved(int delta) {
            int last = Math.max(0, rows() - 1);
            return new NewIssue(
                    requestId,
                    templates,
                    failure,
                    Math.min(Math.max(clampedCursor() + delta, 0), last),
                    draft,
                    proposed,
                    running,
                    note,
                    parent);
        }

        NewIssue withDraft(Optional<Draft> value) {
            return new NewIssue(
                    requestId, templates, failure, cursor, value, false, Optional.empty(), Optional.empty(), parent);
        }

        NewIssue withProposed(boolean value) {
            return new NewIssue(requestId, templates, failure, cursor, draft, value, running, Optional.empty(), parent);
        }

        NewIssue started(long id) {
            return new NewIssue(
                    requestId, templates, failure, cursor, draft, false, Optional.of(id), Optional.empty(), parent);
        }

        NewIssue withNote(Optional<String> value) {
            return new NewIssue(requestId, templates, failure, cursor, draft, false, Optional.empty(), value, parent);
        }

        /**
         * The issue being written from {@code template}.
         *
         * @param title the title, edited on one line
         * @param body the description, edited as the comment composer edits a comment
         * @param onTitle whether the keys go to the title rather than the description
         * @param discarding whether Esc was pressed once with edits: a second Esc drops them
         * @param completion the mentions and references offered in the description
         */
        record Draft(
                IssueTemplate template,
                PullPopup.Title title,
                TextEdit body,
                boolean onTitle,
                boolean discarding,
                Completion completion) {

            Draft(IssueTemplate template, PullPopup.Title title, TextEdit body, boolean onTitle, boolean discarding) {
                this(template, title, body, onTitle, discarding, Completion.NONE);
            }

            /**
             * The template's text, the keys on the title while it is to write, else on the description. The description's
             * cursor waits on the first answer either way.
             */
            static Draft of(IssueTemplate template) {
                boolean onTitle = template.title().isBlank() || template.body().isBlank();
                return new Draft(
                        template,
                        PullPopup.Title.of(template.title()),
                        firstAnswer(TextEdit.of(template.body())),
                        onTitle,
                        false);
            }

            /**
             * The cursor on the answer to the first {@code ###} field: the line after the heading, its blank line and
             * the hint the form gave. The text start when there is no field.
             */
            static TextEdit firstAnswer(TextEdit body) {
                List<String> lines = body.lines();
                int heading = -1;
                for (int index = 0; index < lines.size(); index++) {
                    if (lines.get(index).startsWith("### ")) {
                        heading = index;
                        break;
                    }
                }
                if (heading < 0) {
                    return body;
                }
                int row = heading + 1;
                while (row < lines.size() && lines.get(row).isBlank()) {
                    row++;
                }
                if (row < lines.size() && lines.get(row).startsWith("<!--")) {
                    while (row < lines.size() && !lines.get(row).contains("-->")) {
                        row++;
                    }
                    row++;
                } else {
                    row = heading + 2;
                }
                row = Math.min(row, lines.size() - 1);
                return new TextEdit(lines, row, lines.get(row).length());
            }

            /** Whether the user changed what the template gave, so Esc asks before it drops the text. */
            public boolean changed() {
                return !title.text().equals(template.title())
                        || !body.text().equals(TextEdit.normalised(template.body()));
            }

            Draft withTitle(PullPopup.Title value) {
                return new Draft(template, value, body, onTitle, false, completion);
            }

            Draft withBody(TextEdit value) {
                return new Draft(template, title, value, onTitle, false, completion.edited());
            }

            Draft switched() {
                return new Draft(template, title, body, !onTitle, false, completion);
            }

            Draft onTitle(boolean value) {
                return new Draft(template, title, body, value, false, completion);
            }

            Draft askingToDiscard() {
                return new Draft(template, title, body, onTitle, true, completion);
            }

            Draft withCompletion(Completion value) {
                return new Draft(template, title, body, onTitle, discarding, value);
            }

            Draft completed(TextEdit text, Completion value) {
                return new Draft(template, title, text, onTitle, false, value);
            }

            /** The issue to create, or empty while the title is blank. */
            Optional<IssueDraft> issue() {
                String text = title.text().strip();
                return text.isEmpty() ? Optional.empty() : Optional.of(IssueDraft.of(template, text, body.text()));
            }

            /** What the template sets beside the text, in words for the editor and the confirmation. */
            public List<String> extras() {
                List<String> extras = new ArrayList<>();
                if (!template.labels().isEmpty()) {
                    extras.add("labels " + String.join(", ", template.labels()));
                }
                if (!template.assignees().isEmpty()) {
                    extras.add("assignees " + String.join(", ", template.assignees()));
                }
                template.type().ifPresent(type -> extras.add("type " + type));
                return List.copyOf(extras);
            }
        }
    }

    /**
     * Runs a workflow by hand: the branch to run it on, then each input of its {@code workflow_dispatch} trigger. Ctrl+S
     * proposes the run, and Enter in the confirmation starts it.
     *
     * @param requestId id of the read of the workflow's file: an answer with another id is dropped
     * @param name the workflow's name, shown while its file is read
     * @param form the trigger's inputs, empty while GitHub is asked
     * @param failure why the workflow cannot be run by hand, or could not be read
     * @param fields the branch, then one field per input
     * @param focus the field the keys go to
     * @param proposed whether the run waits for Enter in the confirmation
     * @param running the id of the call while GitHub is asked to start it
     * @param note why Ctrl+S refused, or why GitHub did
     */
    record Dispatch(
            long requestId,
            String name,
            long workflowId,
            Optional<WorkflowDispatch> form,
            Optional<String> failure,
            List<Field> fields,
            int focus,
            boolean proposed,
            Optional<Long> running,
            Optional<String> note)
            implements RepoPopup {

        public Dispatch {
            fields = List.copyOf(fields);
            focus = Clamp.index(focus, fields.size());
        }

        /**
         * One field: text edited in place, or a choice among {@code options} (a boolean is a choice of true and false).
         *
         * @param text the value of a text field
         * @param option the chosen option of a choice field
         */
        public record Field(
                String name,
                String description,
                WorkflowDispatch.Type type,
                boolean required,
                PullPopup.Title text,
                List<String> options,
                int option) {

            public Field {
                options = List.copyOf(options);
            }

            public boolean choice() {
                return !options.isEmpty();
            }

            public String value() {
                return choice()
                        ? options.get(Math.min(Math.max(option, 0), options.size() - 1))
                        : text.text().strip();
            }

            Field withText(PullPopup.Title value) {
                return new Field(name, description, type, required, value, options, option);
            }

            Field cycled(int delta) {
                if (!choice()) {
                    return this;
                }
                int size = options.size();
                return new Field(
                        name, description, type, required, text, options, ((option + delta) % size + size) % size);
            }
        }

        static Dispatch loading(long requestId, String name, long workflowId) {
            return new Dispatch(
                    requestId,
                    name,
                    workflowId,
                    Optional.empty(),
                    Optional.empty(),
                    List.of(),
                    0,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        /** The form: the branch first, filled with {@code ref}, then each input with its default. */
        Dispatch withForm(WorkflowDispatch value, String ref) {
            List<Field> list = new ArrayList<>();
            list.add(new Field(
                    "Branch or tag",
                    "where the workflow file and the code are taken from",
                    WorkflowDispatch.Type.STRING,
                    true,
                    PullPopup.Title.of(ref),
                    List.of(),
                    0));
            for (WorkflowDispatch.Input input : value.inputs()) {
                int option = Math.max(0, input.options().indexOf(input.value()));
                list.add(new Field(
                        input.name(),
                        input.description(),
                        input.type(),
                        input.required(),
                        PullPopup.Title.of(input.choice() ? "" : input.value()),
                        input.options(),
                        option));
            }
            return new Dispatch(
                    requestId,
                    value.workflow().name().isBlank() ? name : value.workflow().name(),
                    workflowId,
                    Optional.of(value),
                    Optional.empty(),
                    list,
                    0,
                    false,
                    Optional.empty(),
                    Optional.empty());
        }

        Dispatch withFailure(String message) {
            return new Dispatch(
                    requestId, name, workflowId, form, Optional.of(message), fields, focus, false, running, note);
        }

        /** Whether the form takes the keys as text: not while it loads, waits for Enter, or runs. */
        public boolean writing() {
            return form.isPresent() && !proposed && running.isEmpty();
        }

        public Optional<Field> focused() {
            return fields.isEmpty() ? Optional.empty() : Optional.of(fields.get(focus));
        }

        Dispatch focusedOn(int value) {
            return new Dispatch(requestId, name, workflowId, form, failure, fields, value, proposed, running, note);
        }

        /** The field under the focus changed; the reason an earlier Ctrl+S or GitHub gave goes, since a value changed. */
        Dispatch withFocused(Field value) {
            List<Field> list = new ArrayList<>(fields);
            list.set(focus, value);
            return new Dispatch(
                    requestId, name, workflowId, form, failure, list, focus, proposed, running, Optional.empty());
        }

        Dispatch withProposed(boolean value) {
            return new Dispatch(
                    requestId, name, workflowId, form, failure, fields, focus, value, running, Optional.empty());
        }

        Dispatch started(long id) {
            return new Dispatch(
                    requestId,
                    name,
                    workflowId,
                    form,
                    failure,
                    fields,
                    focus,
                    false,
                    Optional.of(id),
                    Optional.empty());
        }

        Dispatch withNote(Optional<String> value) {
            return new Dispatch(
                    requestId, name, workflowId, form, failure, fields, focus, false, Optional.empty(), value);
        }

        public String ref() {
            return fields.isEmpty() ? "" : fields.getFirst().value();
        }

        /** The inputs to send, by name, in the order of the file. */
        public Map<String, String> inputs() {
            Map<String, String> values = new LinkedHashMap<>();
            fields.stream().skip(1).forEach(field -> values.put(field.name(), field.value()));
            return values;
        }

        /** Why the form cannot be sent as it is, with the field to fix; empty when it can. */
        Optional<Problem> problem() {
            for (int index = 0; index < fields.size(); index++) {
                Field field = fields.get(index);
                if (index == 0 && field.value().isEmpty()) {
                    return Optional.of(new Problem(index, "A run needs a branch or a tag"));
                }
                if (field.required() && !field.choice() && field.value().isEmpty()) {
                    return Optional.of(new Problem(index, field.name() + " is required"));
                }
                if (field.type() == WorkflowDispatch.Type.NUMBER
                        && !field.value().isEmpty()
                        && !number(field.value())) {
                    return Optional.of(new Problem(index, field.name() + " must be a number"));
                }
            }
            return Optional.empty();
        }

        record Problem(int field, String message) {}

        /** A number as a workflow input takes it: Java's own forms, such as NaN, 1d or hex, are not numbers there. */
        private static boolean number(String text) {
            return NUMBER.matcher(text).matches();
        }

        private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");
    }
}
