package io.github.jonesbusy.ghluna.tui;

import dev.tamboui.tui.event.KeyCode;
import dev.tamboui.tui.event.KeyEvent;
import io.github.jonesbusy.ghluna.github.Subscription;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.tui.Action.Command;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Maps keys to {@link Action}s. The single place to change a binding; the status bar and the help overlay read their
 * hints from here.
 */
public final class KeyMap {

    public record Hint(String key, String label) {}

    /** Which input the keys go to. Letters mean commands in {@link #BROWSE}, text in the other modes. */
    public enum Mode {
        BROWSE,
        FILTER,
        CONTEXT,
        /**
         * The title or the description editor: the arrows, Home and End move in the text, Delete removes the next
         * character.
         */
        EDIT,
        AGENT_EDIT
    }

    public static final List<Hint> PICKER_HINTS = List.of(
            new Hint("enter", "open"),
            new Hint("tab", "dashboard"),
            new Hint("/", "filter"),
            new Hint("c", "scope"),
            new Hint("S", "sort"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    /**
     * The picker's bar: f when the selected repository is a fork, n when it can be forked (another owner's), space and o
     * when one is selected, then the changes {@link ListPlan} would propose for the marked repositories or the selected
     * one.
     */
    public static List<Hint> pickerHints(boolean upstream, boolean forkable, boolean selected, List<Hint> changes) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("enter", "open"));
        hints.addAll(changes);
        if (selected) {
            hints.add(new Hint("space", "mark"));
        }
        if (upstream) {
            hints.add(new Hint("f", "upstream"));
        }
        if (forkable) {
            hints.add(new Hint("n", "fork"));
        }
        if (selected) {
            hints.add(new Hint("o", "browser"));
        }
        hints.add(new Hint("tab", "dashboard"));
        hints.add(new Hint("/", "filter"));
        hints.add(new Hint("c", "scope"));
        hints.add(new Hint("J", "profile"));
        hints.add(new Hint("S", "sort"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * The bar of a change on repositories of the list: Enter once confirmed, and Tab where forks with open pull requests
     * can be included or left out.
     */
    public static List<Hint> bulkHints(String enter, Optional<String> tab) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("enter", enter));
        tab.ifPresent(label -> hints.add(new Hint("tab", label)));
        hints.add(new Hint("esc", "cancel"));
        return List.copyOf(hints);
    }

    /** The fork popup's bar: choose where the fork goes. */
    public static final List<Hint> FORK_HINTS =
            List.of(new Hint("↑↓", "where"), new Hint("enter", "fork"), new Hint("esc", "cancel"));

    /** The delete popup's bar: the name is typed, then Enter deletes. */
    public static final List<Hint> DELETE_HINTS = List.of(new Hint("enter", "delete"), new Hint("esc", "cancel"));

    /** A finished fork or delete waits to be closed. */
    public static final List<Hint> DONE_HINTS = List.of(new Hint("enter", "close"), new Hint("esc", "close"));

    public static final List<Hint> READER_HINTS = List.of(
            new Hint("↑↓", "scroll"), new Hint("pgup/dn", "page"), new Hint("esc", "close"), new Hint("q", "quit"));

    public static final List<Hint> TITLE_HINTS = List.of(
            new Hint("type", "the title"),
            new Hint("←→", "move"),
            new Hint("enter", "done"),
            new Hint("esc", "cancel"));

    /** The branch popup of an issue: its name is typed, Tab picks the branch it starts from. */
    public static final List<Hint> LINK_BRANCH_HINTS = List.of(
            new Hint("type", "the name"),
            new Hint("tab", "base branch"),
            new Hint("enter", "propose"),
            new Hint("esc", "cancel"));

    public static final List<Hint> BODY_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    /** A mention or a reference typed in the comment composer or the description editor, with choices offered. */
    public static final List<Hint> COMPLETION_HINTS = List.of(
            new Hint("enter", "pick"),
            new Hint("↑↓", "choose"),
            new Hint("ctrl+s", "done"),
            new Hint("esc", "close list"));

    /** The saved replies listed in an editor, which take the keys until one is inserted or Esc closes them. */
    public static final List<Hint> SAVED_REPLY_HINTS = List.of(
            new Hint("enter", "insert"),
            new Hint("↑↓", "choose"),
            new Hint("type", "filter"),
            new Hint("esc", "close list"));

    /** The saved replies while there is none to insert: being read, not readable, or none written. */
    public static final List<Hint> NO_SAVED_REPLY_HINTS = List.of(new Hint("esc", "close list"));

    /** The review comment composer where Tab sends the comment to the review, or back to posting it on its own. */
    public static final List<Hint> REVIEW_COMPOSE_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("tab", "review or now"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    /** The review popup: Tab picks comment, approve or request changes. */
    public static final List<Hint> REVIEW_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("tab", "event"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    public static final List<Hint> COMPOSE_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    /** A review comment that is always posted on its own: a reply in a thread, or an edit. */
    public static final List<Hint> REVIEW_REPLY_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    /** The comment composer on a pull request or an issue, where Ctrl+P previews the comment. */
    public static final List<Hint> COMMENT_COMPOSE_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("ctrl+p", "preview"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("enter", "new line"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "cancel"));

    /** The comment composer showing the laid-out comment: Ctrl+P or Esc goes back to the source. */
    public static final List<Hint> PREVIEW_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("ctrl+p", "source"),
            new Hint("↑↓", "scroll"),
            new Hint("esc", "source"));

    /** The reader on a description: e edits it, R replies to it. {@link #withLock} adds z. */
    public static final List<Hint> DESCRIPTION_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("e", "edit"),
            new Hint("R", "reply"),
            new Hint("c", "comment"),
            new Hint("+", "react"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * The reader on a conversation comment: e edits the user's own, R replies to it, H hides or deletes it, c
     * comments. A diff comment is answered on GitHub.
     */
    public static final List<Hint> COMMENT_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("e", "edit"),
            new Hint("R", "reply"),
            new Hint("c", "comment"),
            new Hint("H", "manage"),
            new Hint("+", "react"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * The reader on a diff comment: it is answered on GitHub, but e still edits the user's own, H hides or deletes it,
     * and c comments.
     */
    public static final List<Hint> DIFF_COMMENT_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("e", "edit"),
            new Hint("c", "comment"),
            new Hint("H", "manage"),
            new Hint("+", "react"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The workflow picker over the actions tab. */
    public static final List<Hint> WORKFLOW_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("enter", "show its runs"),
            new Hint("t", "run it"),
            new Hint("/", "filter"),
            new Hint("o", "browser"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The run-workflow form: the keys are text in a field, and ← → change a choice. */
    public static final List<Hint> DISPATCH_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("tab ↑↓", "field"),
            new Hint("←→", "move or choose"),
            new Hint("esc", "cancel"));

    /** The actions tab's keys, with a after Enter while the run under the cursor waits for a maintainer. */
    public static List<Hint> withApproveRun(List<Hint> hints) {
        List<Hint> next = new ArrayList<>(hints);
        int jobs = next.indexOf(new Hint("enter", "jobs"));
        next.add(jobs + 1, new Hint("a", "approve run"));
        return List.copyOf(next);
    }

    /**
     * The keys of the actions tab or of a run, with x after Enter while the run can be cancelled: it is queued or runs.
     */
    public static List<Hint> withCancelRun(List<Hint> hints) {
        List<Hint> next = new ArrayList<>(hints);
        int enter = 0;
        while (enter < next.size() && !next.get(enter).key().equals("enter")) {
            enter++;
        }
        next.add(enter < next.size() ? enter + 1 : 0, new Hint("x", "cancel"));
        return List.copyOf(next);
    }

    /** What Esc does on the cancel of a run: it leaves the run alone. */
    public static final String KEEP_RUNNING = "keep running";

    /** The confirmation of the cancel of a run: Esc keeps it running, rather than a "cancel" that reads as Enter's. */
    public static final List<Hint> CANCEL_RUN_HINTS =
            List.of(new Hint("enter", "confirm"), new Hint("esc", KEEP_RUNNING), new Hint("q", "quit"));

    /** The checks popup: the jobs' keys, and a when workflow runs wait for a maintainer to approve them. */
    public static List<Hint> checksHints(boolean held) {
        if (!held) {
            return JOB_HINTS;
        }
        List<Hint> hints = new ArrayList<>(JOB_HINTS);
        hints.add(2, new Hint("a", "approve runs"));
        return List.copyOf(hints);
    }

    public static final List<Hint> JOB_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("enter", "log"),
            new Hint("R", "re-run"),
            new Hint("o", "browser"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * A release over the releases tab: the arrows scroll the notes or choose a file, as Tab switches them. O copies the
     * chosen file's link on the files, and the release's on the notes.
     */
    public static List<Hint> releaseHints(boolean onFiles) {
        return List.of(
                new Hint("↑↓", onFiles ? "file" : "scroll"),
                new Hint("tab", onFiles ? "notes" : "files"),
                new Hint("o", "browser"),
                new Hint("esc", "close"),
                new Hint("q", "quit"));
    }

    /** A run: Enter opens its jobs and steps, on the job under the cursor. */
    public static final List<Hint> RUN_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("enter", "steps"),
            new Hint("R", "re-run"),
            new Hint("o", "browser"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * The re-run popup: Enter proposes the choice under the cursor once the jobs are {@code read}. Esc goes back to the
     * run, or closes onto the actions tab it was opened from.
     */
    public static List<Hint> rerunHints(boolean read, boolean fromList) {
        List<Hint> hints = new ArrayList<>();
        if (read) {
            hints.add(new Hint("enter", "choose"));
            hints.add(new Hint("↑↓", "move"));
        }
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("esc", fromList ? "close" : "back"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** An artifact of a run: o has the browser download it. */
    public static final List<Hint> RUN_ARTIFACT_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("o", "browser"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The jobs and steps of a run: the arrows show or hide the steps of a job. */
    public static final List<Hint> RUN_STEP_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("←→", "steps"),
            new Hint("enter", "log"),
            new Hint("R", "re-run"),
            new Hint("o", "browser"),
            new Hint("r", "refresh"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    /** The log of a job: ← and → jump between its steps. */
    public static final List<Hint> LOG_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("y", "copy"),
            new Hint("←→", "step"),
            new Hint("pgup/dn", "page"),
            new Hint("space", "select lines"),
            new Hint("g", "copy group"),
            new Hint("e", "copy first error"),
            new Hint("Y", "copy all"),
            new Hint("o", "browser"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    /** The log of a job that failed: an agent can explain it or fix it. */
    public static final List<Hint> FAILED_LOG_HINTS = failedLogHints();

    private static List<Hint> failedLogHints() {
        List<Hint> hints = new ArrayList<>(LOG_HINTS);
        hints.add(2, new Hint(":", "explain or fix"));
        return List.copyOf(hints);
    }

    /** {@code hints} of a log while lines are selected: the arrows extend the selection, and space or Esc ends it. */
    static List<Hint> selecting(List<Hint> hints) {
        return hints.stream()
                .map(hint -> switch (hint.key()) {
                    case "↑↓" -> new Hint("↑↓", "select");
                    case "space" -> new Hint("space", "end selection");
                    case "esc" -> new Hint("esc", "clear selection");
                    default -> hint;
                })
                .toList();
    }

    /** The steps of a job that still runs: End follows the step that runs again. */
    public static final List<Hint> FOLLOW_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("end", "follow"),
            new Hint("o", "browser"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    public static final List<Hint> BRANCH_HINTS = List.of(
            new Hint("enter", "switch"),
            new Hint("space", "mark"),
            new Hint("ctrl+a", "mark all"),
            // A narrow bar drops the hint before the last two first: the arrows go before Delete does
            new Hint("↑↓", "choose"),
            new Hint("del", "delete"),
            new Hint("esc", "close"));

    public static final List<Hint> BRANCH_DELETE_HINTS =
            List.of(new Hint("↑↓", "choose"), new Hint("enter", "delete"), new Hint("esc", "back"));

    /** A file of the clone: e edits it. A Markdown file, laid out, has no columns. */
    public static List<Hint> fileHints(boolean markdown) {
        List<Hint> hints = new ArrayList<>(List.of(
                new Hint("e", "edit"), new Hint("b", "blame"), new Hint("↑↓", "scroll"), new Hint("pgup/dn", "page")));
        if (!markdown) {
            hints.add(new Hint("←→", "shift"));
        }
        hints.add(new Hint("esc", "close"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** A file read from GitHub: no clone to edit it in, and o opens it there. A Markdown file, laid out, has no columns. */
    public static List<Hint> remoteFileHints(boolean markdown) {
        List<Hint> hints =
                new ArrayList<>(List.of(new Hint("o", "github"), new Hint("b", "blame"), new Hint("↑↓", "scroll")));
        hints.add(new Hint("pgup/dn", "page"));
        if (!markdown) {
            hints.add(new Hint("←→", "shift"));
        }
        hints.add(new Hint("esc", "close"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The blame over a file: Enter shows the commit of the line under the cursor; over its diff, Esc comes back. */
    public static List<Hint> blameHints(boolean onDiff) {
        return onDiff
                ? List.of(
                        new Hint("↑↓", "line"),
                        new Hint("space", "range"),
                        new Hint("o", "browser"),
                        new Hint("←→", "file"),
                        new Hint("esc", "back"),
                        new Hint("q", "quit"))
                : List.of(
                        new Hint("enter", "commit"),
                        new Hint("↑↓", "line"),
                        new Hint("o", "commit"),
                        new Hint("b", "code"),
                        new Hint("esc", "back"),
                        new Hint("q", "quit"));
    }

    static List<Hint> loginHints(PullPopup.Labels labels) {
        if (labels.lookup().checking()) return List.of(new Hint("esc", "cancel"));
        if (labels.typing())
            return List.of(
                    new Hint("↑↓", "choose"),
                    new Hint("enter", labels.onNew() ? "add" : "keep filter"),
                    new Hint("esc", "clear"));
        return List.of(
                new Hint("↑↓", "choose"),
                new Hint("space", "tick"),
                new Hint("/", "find or type"),
                new Hint("enter", labels.onNew() ? "add" : "done"),
                new Hint("esc", labels.filter().isEmpty() ? "cancel" : "clear"));
    }

    public static final List<Hint> LABEL_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("space", "tick"),
            new Hint("enter", "done"),
            new Hint("esc", "cancel"),
            new Hint("q", "quit"));

    /**
     * The hints of a diff: {@code c comment} after the range where its commit takes comments, {@code e edit} and
     * {@code del delete} on the user's own comment, and while a range is marked, Esc drops it before it closes anything. A comment proposed
     * for deletion takes the keys: Enter or Esc.
     */
    public static List<Hint> diffHints(List<Hint> hints, Optional<PullPopup.Diff> diff, boolean onOwnComment) {
        return diffHints(hints, diff, onOwnComment, DiffSpot.NONE);
    }

    /**
     * What the cursor of a pull request's diff is on, beyond a line: a review thread ({@code R} replies, {@code x}
     * resolves or unresolves), a file GitHub said is viewed or not ({@code v}), and whether {@code w} writes a review.
     *
     * @param thread whether the thread is resolved, when the cursor is on one
     * @param asks whether {@code a} asks a coding agent about that thread
     * @param viewed whether the file is viewed, when the cursor is on one
     * @param comments whether {@code c} is offered: not on a review comment, which takes a reply instead
     */
    public record DiffSpot(
            Optional<Boolean> thread, boolean asks, Optional<Boolean> viewed, boolean review, boolean comments) {
        public static final DiffSpot NONE = new DiffSpot(Optional.empty(), false, Optional.empty(), false, true);

        /** The keys of the spot, in words: ask about, reply and resolve on a thread, viewed on a file, review anywhere. */
        public List<Hint> hints() {
            List<Hint> result = new ArrayList<>();
            if (asks) {
                result.add(ASK_THREAD_HINT);
            }
            thread.ifPresent(resolved -> {
                result.add(new Hint("R", "reply"));
                result.add(new Hint("x", resolved ? "unresolve" : "resolve"));
            });

            viewed.ifPresent(seen -> result.add(new Hint("v", seen ? "unview" : "viewed")));
            return result;
        }
    }

    public static List<Hint> diffHints(
            List<Hint> hints, Optional<PullPopup.Diff> diff, boolean onOwnComment, DiffSpot spot) {
        Optional<PullPopup.CommitComments.Deletion> deletion =
                diff.flatMap(PullPopup.Diff::comments).flatMap(PullPopup.CommitComments::deletion);
        if (deletion.isPresent()) {
            if (deletion.get().running().isPresent()) {
                return List.of(new Hint("q", "quit"));
            }
            return deletion.get().proposed() ? CONFIRM_HINTS : List.of(new Hint("esc", "back"), new Hint("q", "quit"));
        }
        Optional<PullPopup.ReviewThreads.Deletion> removal =
                diff.flatMap(PullPopup.Diff::threads).flatMap(PullPopup.ReviewThreads::deletion);
        if (removal.isPresent()) {
            if (removal.get().running().isPresent()) {
                return List.of(new Hint("q", "quit"));
            }
            return removal.get().proposed() ? CONFIRM_HINTS : List.of(new Hint("esc", "back"), new Hint("q", "quit"));
        }
        Optional<PullPopup.ReviewThreads.Resolution> resolution =
                diff.flatMap(PullPopup.Diff::threads).flatMap(PullPopup.ReviewThreads::resolution);
        if (resolution.isPresent()) {
            if (resolution.get().running().isPresent()) {
                return List.of(new Hint("q", "quit"));
            }
            return resolution.get().proposed()
                    ? CONFIRM_HINTS
                    : List.of(new Hint("esc", "back"), new Hint("q", "quit"));
        }
        Optional<PullPopup.Viewed.Toggle> toggle =
                diff.flatMap(PullPopup.Diff::viewed).flatMap(PullPopup.Viewed::toggle);
        if (toggle.isPresent()) {
            if (toggle.get().running().isPresent()) {
                return List.of(new Hint("q", "quit"));
            }
            return toggle.get().proposed() ? CONFIRM_HINTS : List.of(new Hint("esc", "back"), new Hint("q", "quit"));
        }
        boolean marked = diff.filter(shown -> shown.mark().isPresent()).isPresent();
        boolean comments =
                diff.filter(shown -> shown.commentable() || shown.reviewable()).isPresent();
        List<Hint> result = new ArrayList<>();
        for (Hint hint : hints) {
            if (spot.review() && hint.key().equals("esc")) {
                result.add(new Hint("w", "review"));
            }
            result.add(marked && hint.key().equals("esc") ? new Hint("esc", "drop range") : hint);
            // Beside the question about the whole pull request, where a narrow bar keeps it
            if (spot.asks() && hint.equals(AGENT_HINT)) {
                result.add(ASK_THREAD_HINT);
            }
            if (comments && hint.key().equals("space")) {
                if (spot.comments()) {
                    result.add(new Hint("c", "comment"));
                }
                if (onOwnComment) {
                    result.add(new Hint("e", "edit"));
                    result.add(new Hint("del", "delete"));
                }
                spot.hints().stream().filter(each -> !result.contains(each)).forEach(result::add);
            }
        }
        return List.copyOf(result);
    }

    /** The diff of the pull request: Tab shows its commits, o opens the lines under the cursor on GitHub. */
    public static final List<Hint> DIFF_HINTS = List.of(
            new Hint("↑↓", "line"),
            new Hint("space", "range"),
            new Hint("tab", "commits"),
            new Hint("←→", "file"),
            new Hint("o", "browser"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    private static final Hint AGENT_HINT = new Hint(":", "ask agent");

    private static final Hint ASK_THREAD_HINT = new Hint("a", "ask thread");

    /**
     * The diff of a pull request of a cloned repository: : asks a coding agent about it. It comes before the comment
     * and thread keys, so a narrow bar keeps it; the popup's own line lists those first.
     */
    public static final List<Hint> AGENT_DIFF_HINTS = agentDiffHints();

    private static List<Hint> agentDiffHints() {
        List<Hint> hints = new ArrayList<>(DIFF_HINTS);
        hints.add(1, AGENT_HINT);
        return List.copyOf(hints);
    }

    /** The commit form: Ctrl+S proposes the commit, which Enter then confirms. */
    public static final List<Hint> COMMIT_HINTS =
            List.of(new Hint("ctrl+s", "done"), new Hint("tab", "next field"), new Hint("esc", "back"));

    /** The new tag form: Ctrl+S proposes the tag, which Enter then confirms. */
    public static final List<Hint> NEW_TAG_HINTS =
            List.of(new Hint("ctrl+s", "done"), new Hint("tab", "message or details"), new Hint("esc", "back"));

    /**
     * The tags: Enter creates the typed name ({@code create}), or pushes the tag under the cursor ({@code push}); in a
     * clone, space marks tags and Delete offers to delete them ({@code delete}); Esc goes back to the history ({@code
     * back}) or closes.
     */
    public static List<Hint> tagHints(boolean create, boolean push, boolean delete, boolean back) {
        List<Hint> hints = new ArrayList<>();
        if (create) {
            hints.add(new Hint("enter", "create"));
        } else if (push) {
            hints.add(new Hint("enter", "push"));
        }
        if (delete && !create) {
            hints.add(new Hint("space", "mark"));
            hints.add(new Hint("del", "delete"));
        }
        hints.add(new Hint("↑↓", "choose"));
        hints.add(new Hint("esc", back ? "back" : "close"));
        return List.copyOf(hints);
    }

    /**
     * The label picker: {@code /} types a name to find a label or create it, Delete deletes the label under the cursor
     * from the repository.
     */
    public static List<Hint> labelHints(boolean typing, boolean create, boolean delete, boolean filtered) {
        List<Hint> hints = new ArrayList<>();
        if (typing) {
            hints.add(new Hint("type", "a label"));
            if (create) {
                hints.add(new Hint("enter", "create"));
            }
            hints.add(new Hint("↑↓", "choose"));
            hints.add(new Hint("esc", "clear"));
            return List.copyOf(hints);
        }
        hints.add(new Hint("↑↓", "choose"));
        hints.add(new Hint("space", "tick"));
        hints.add(new Hint("enter", create ? "create" : "done"));
        hints.add(new Hint("/", "find or new"));
        if (delete) {
            hints.add(new Hint("del", "delete"));
        }
        hints.add(new Hint("esc", filtered ? "clear" : "cancel"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The file finder: typing filters the files, Enter shows the one under the cursor, Esc clears, then closes. */
    public static List<Hint> findFileHints(boolean typed) {
        return List.of(
                new Hint("type", "a name"),
                new Hint("enter", "open"),
                new Hint("↑↓", "choose"),
                new Hint("esc", typed ? "clear" : "close"));
    }

    /** The text search: Enter searches the text typed, then shows the file of the match under the cursor. */
    public static List<Hint> searchHints(boolean current, boolean typed) {
        return List.of(
                new Hint("type", "the text"),
                new Hint("enter", current ? "open at line" : "search"),
                new Hint("↑↓", "choose"),
                new Hint("esc", typed ? "clear" : "close"));
    }

    /** The file viewer opened from the search or a diff: Esc goes back there instead of closing. */
    public static List<Hint> withBack(List<Hint> hints) {
        return hints.stream()
                .map(hint -> hint.key().equals("esc") ? new Hint("esc", "back") : hint)
                .toList();
    }

    /**
     * The topics: Enter adds the typed name ({@code add}), Delete removes the topic under the cursor ({@code remove}).
     */
    public static List<Hint> topicHints(boolean add, boolean remove) {
        List<Hint> hints = new ArrayList<>();
        if (add) {
            hints.add(new Hint("enter", "add"));
        } else {
            hints.add(new Hint("type", "a topic"));
        }
        if (remove) {
            hints.add(new Hint("del", "remove"));
        }
        hints.add(new Hint("↑↓", "choose"));
        hints.add(new Hint("esc", "close"));
        return List.copyOf(hints);
    }

    /** The settings of a repository: space changes the one under the cursor, Enter reviews what changed. */
    public static List<Hint> settingsHints(boolean editable) {
        return editable
                ? List.of(
                        new Hint("space", "change"),
                        new Hint("enter", "review"),
                        new Hint("e", "description"),
                        new Hint("↑↓", "move"),
                        new Hint("esc", "close"))
                : List.of(new Hint("↑↓", "move"), new Hint("esc", "close"));
    }

    /** The description typed in the settings: Enter keeps it for the review, Esc drops it. */
    public static final List<Hint> SETTINGS_DESCRIPTION_HINTS =
            List.of(new Hint("←→", "move"), new Hint("enter", "keep"), new Hint("esc", "cancel"));

    /** The new pull request form: Tab goes through its fields, ← → switch the target on its row. */
    public static final List<Hint> NEW_PULL_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("tab", "next field"),
            new Hint("esc", "back"));

    /** The diff of the clone against its last commit. */
    public static final List<Hint> LOCAL_DIFF_HINTS = List.of(
            new Hint("↑↓", "line"),
            new Hint("space", "range"),
            new Hint("←→", "file"),
            new Hint("enter", "open file"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The commits of the pull request: Enter opens the diff of one, Tab goes back to the whole diff. */
    public static final List<Hint> COMMITS_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("enter", "diff"),
            new Hint("tab", "all files"),
            new Hint("o", "browser"),
            new Hint("y", "copy sha"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The commits of a branch: Enter opens the diff of one, b chooses another branch, g shows or hides the graph. */
    public static final List<Hint> HISTORY_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("enter", "diff"),
            new Hint("/", "search"),
            new Hint("b", "branch"),
            new Hint("c", "compare"),
            new Hint("g", "graph"),
            new Hint("T", "tags"),
            new Hint("o", "browser"),
            new Hint("y", "copy sha"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The keyword of a search over commits: Enter searches past the commits read. */
    public static final List<Hint> COMMIT_SEARCH_TYPING_HINTS =
            List.of(new Hint("enter", "search"), new Hint("↑↓", "move"), new Hint("esc", "clear"));

    /** {@code hints} of a list whose keyword Esc clears before it closes. */
    public static List<Hint> withEscClear(List<Hint> hints) {
        return hints.stream()
                .map(hint -> hint.key().equals("esc") ? new Hint("esc", "clear") : hint)
                .toList();
    }

    /** The history of a clone: Tab shows the commits git has, of every branch. */
    public static List<Hint> withCloneTab(List<Hint> hints) {
        List<Hint> next = new ArrayList<>(hints);
        next.add(2, new Hint("tab", "clone"));
        return List.copyOf(next);
    }

    /** The commits of a clone: Tab shows GitHub's history, where GitHub named the default branch. */
    public static List<Hint> cloneGraphHints(boolean onGitHub) {
        List<Hint> hints = new ArrayList<>(List.of(new Hint("↑↓", "move"), new Hint("enter", "diff")));
        if (onGitHub) {
            hints.add(new Hint("tab", "GitHub"));
        }
        hints.addAll(List.of(
                new Hint("/", "search"),
                new Hint("b", "branch"),
                new Hint("g", "graph"),
                new Hint("y", "copy sha"),
                new Hint("o", "browser"),
                new Hint("esc", "close"),
                new Hint("q", "quit")));
        return List.copyOf(hints);
    }

    public static final List<Hint> GIT_DETAILS_HINTS = List.of(new Hint("esc", "close"), new Hint("q", "quit"));

    /** The commits over time and by person: Tab turns the period. */
    public static final List<Hint> COMMIT_ACTIVITY_HINTS = List.of(
            new Hint("tab", "period"),
            new Hint("↑↓", "scroll"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The figures of a clone: Tab lists its git configuration. */
    public static final List<Hint> CLONE_DETAILS_HINTS =
            List.of(new Hint("tab", "config"), new Hint("esc", "close"), new Hint("q", "quit"));

    public static final List<Hint> GIT_CONFIG_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("/", "filter"),
            new Hint("y", "copy"),
            new Hint("tab", "statistics"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    public static final List<Hint> GIT_CONFIG_TYPING_HINTS =
            List.of(new Hint("enter", "keep filter"), new Hint("↑↓", "move"), new Hint("esc", "clear"));

    /** The branches and tags of a clone, over its commits. */
    public static final List<Hint> REF_PICK_HINTS =
            List.of(new Hint("enter", "list"), new Hint("↑↓", "choose"), new Hint("esc", "back"));

    /** Two refs compared: Enter shows a commit's diff, v the whole diff, c and b pick the base and the head again. */
    public static final List<Hint> COMPARE_HINTS = List.of(
            new Hint("↑↓", "move"),
            new Hint("enter", "diff"),
            new Hint("v", "files"),
            new Hint("c", "base"),
            new Hint("b", "head"),
            new Hint("s", "swap"),
            new Hint("o", "browser"),
            new Hint("y", "copy sha"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    /** The branches and tags on GitHub, picking one side of a comparison: Enter compares, Esc goes back. */
    public static final List<Hint> COMPARE_PICK_HINTS =
            List.of(new Hint("enter", "compare"), new Hint("↑↓", "choose"), new Hint("esc", "back"));

    /** The branches on GitHub, over the commit history: Enter lists the commits of one, Esc goes back. */
    public static final List<Hint> GITHUB_BRANCH_HINTS =
            List.of(new Hint("enter", "history"), new Hint("↑↓", "choose"), new Hint("esc", "back"));

    /** The branches on GitHub, over the overview of a repository that is not cloned: Enter shows the files of one. */
    public static final List<Hint> GITHUB_BRANCH_CLOSE_HINTS =
            List.of(new Hint("enter", "files"), new Hint("↑↓", "choose"), new Hint("esc", "close"));

    static List<Hint> pullBranchHints(boolean base) {
        return List.of(new Hint("enter", "choose"), new Hint("↑↓", "move"), new Hint("esc", base ? "back" : "close"));
    }

    /** The diff of one commit: y copies its full hash, Esc goes back to the commits. */
    public static final List<Hint> COMMIT_DIFF_HINTS = List.of(
            new Hint("↑↓", "line"),
            new Hint("space", "range"),
            new Hint("o", "browser"),
            new Hint("y", "copy sha"),
            new Hint("←→", "file"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    public static final List<Hint> MERGE_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("enter", "confirm"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** What a merge leaves behind: Enter deletes what is ticked. */
    static List<Hint> cleanUpHints(PullPopup.CleanUp cleanUp) {
        return List.of(
                new Hint("enter", cleanUp.ticked().isEmpty() ? "close" : "delete"),
                new Hint("space", "tick"),
                new Hint("↑↓", "choose"),
                new Hint("esc", "keep all"),
                new Hint("q", "quit"));
    }

    /** The comment popup: Enter proposes the row, which a second Enter confirms. */
    public static final List<Hint> MODERATE_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("enter", "select"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The reaction popup: space ticks a reaction, Enter proposes the change, which a second Enter confirms. */
    public static final List<Hint> REACT_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("space", "tick"),
            new Hint("enter", "done"),
            new Hint("esc", "cancel"),
            new Hint("q", "quit"));

    /** The Copilot popup: Enter proposes the effort, which a second Enter confirms, since a review uses credits. */
    public static final List<Hint> COPILOT_HINTS = List.of(
            new Hint("↑↓", "effort"), new Hint("enter", "select"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The lock popup: a reason, then Enter proposes the lock. */
    public static final List<Hint> LOCK_HINTS = List.of(
            new Hint("↑↓", "reason"), new Hint("enter", "select"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The update popup: Enter proposes the method, which a second Enter confirms. */
    public static final List<Hint> UPDATE_HINTS = List.of(
            new Hint("↑↓", "method"), new Hint("enter", "select"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The template chooser of a new issue: Enter starts from the template, o opens a contact link. */
    public static final List<Hint> TEMPLATE_HINTS = List.of(
            new Hint("↑↓", "template"),
            new Hint("enter", "select"),
            new Hint("o", "contact link"),
            new Hint("esc", "cancel"),
            new Hint("q", "quit"));

    /** The new issue editor: Tab moves between the title and the description, Ctrl+S proposes the issue. */
    public static final List<Hint> NEW_ISSUE_HINTS = List.of(
            new Hint("ctrl+s", "done"),
            new Hint("tab", "title or text"),
            new Hint("ctrl+r", "saved replies"),
            new Hint("↑↓←→", "move"),
            new Hint("esc", "back"));

    public static final List<Hint> SORT_HINTS =
            List.of(new Hint("↑↓", "choose"), new Hint("enter", "sort"), new Hint("esc", "close"));

    /** The source popup of the feed, opened with c: Enter shows the source under the cursor. */
    public static final List<Hint> SOURCE_HINTS =
            List.of(new Hint("↑↓", "choose"), new Hint("enter", "show"), new Hint("esc", "close"));

    /** The agent popup while it looks for the agents, or says why none can be asked; {@code esc} is what Esc does. */
    public static List<Hint> agentLeaveHints(String esc) {
        return List.of(new Hint("esc", esc), new Hint("q", "quit"));
    }

    /** The agent popup's question whether to trust the folder. */
    public static final List<Hint> AGENT_TRUST_HINTS =
            List.of(new Hint("enter", "trust"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The clones a new question can be about, on the agents screen. */
    public static final List<Hint> AGENT_CLONE_HINTS = List.of(
            new Hint("↑↓", "repository"),
            new Hint("enter", "choose"),
            new Hint("esc", "cancel"),
            new Hint("q", "quit"));

    /** The agent popup's list of the agents installed: Enter goes on to the question. */
    public static final List<Hint> AGENT_CHOOSE_HINTS = List.of(
            new Hint("↑↓", "agent"), new Hint("enter", "choose"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The models of an agent: letters filter them. */
    public static final List<Hint> AGENT_MODEL_HINTS =
            List.of(new Hint("↑↓", "model"), new Hint("enter", "choose"), new Hint("esc", "back"));

    /**
     * The agent popup's question being typed, {@code verb} saying what Ctrl+S starts: Esc goes back to the agents when
     * several are installed. {@code fresh} is whether it begins a conversation, whose model can be chosen.
     */
    public static List<Hint> agentEditHints(boolean several, boolean switchable, boolean fresh, String verb) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("ctrl+s", verb));
        if (switchable) {
            hints.add(new Hint("tab", "mode"));
        }
        if (fresh) {
            hints.add(new Hint("ctrl+o", "model"));
        }
        hints.add(new Hint("enter", "new line"));
        hints.add(new Hint("↑↓←→", "move"));
        hints.add(new Hint("esc", several ? "back to agents" : "cancel"));
        return List.copyOf(hints);
    }

    /** The conversation about to open in the agent's own interface. */
    public static final List<Hint> AGENT_OPEN_HINTS =
            List.of(new Hint("enter", "open"), new Hint("esc", "back"), new Hint("q", "quit"));

    private static final List<Hint> TAB_HINTS = List.of(
            new Hint("esc", "hide"),
            new Hint("t", "go to tab"),
            new Hint("x", "stop"),
            new Hint("y", "copy"),
            new Hint("↑↓", "scroll"),
            new Hint("q", "quit"));

    private static final List<Hint> STEER_HINTS = withSteer();

    private static List<Hint> withSteer() {
        List<Hint> hints = new ArrayList<>(TAB_HINTS);
        hints.addFirst(new Hint("R", "steer"));
        return List.copyOf(hints);
    }

    /** The tab may need the user's attention before it can accept instructions. */
    public static List<Hint> agentTabHints(boolean steerable) {
        return steerable ? STEER_HINTS : TAB_HINTS;
    }

    private static final List<Hint> WORK_HINTS = List.of(new Hint("v", "diff"), new Hint("l", "commits"));

    /** {@code hints} of an agent with a worktree: what it did there comes right after Esc, as a narrow bar drops the middle ones. */
    static List<Hint> withWork(List<Hint> hints) {
        List<Hint> shown = new ArrayList<>(hints);
        shown.addAll(shown.stream().map(Hint::key).toList().indexOf("esc") + 1, WORK_HINTS);
        return List.copyOf(shown);
    }

    /** What a task did in its worktree: its diff, or its commits. {@code esc} is where Esc goes. */
    static List<Hint> workHints(boolean onCommits, String esc) {
        return onCommits
                ? List.of(
                        new Hint("↑↓", "move"),
                        new Hint("enter", "diff"),
                        new Hint("tab", "all changes"),
                        new Hint("r", "read again"),
                        new Hint("y", "copy sha"),
                        new Hint("esc", esc),
                        new Hint("q", "quit"))
                : List.of(
                        new Hint("↑↓", "line"),
                        new Hint("tab", "commits"),
                        new Hint("r", "read again"),
                        new Hint("←→", "file"),
                        new Hint("pgup/dn", "page"),
                        new Hint("esc", esc),
                        new Hint("q", "quit"));
    }

    /** The diff of one commit of a task, which GitHub may not have. */
    static final List<Hint> WORK_COMMIT_HINTS = List.of(
            new Hint("↑↓", "line"),
            new Hint("y", "copy sha"),
            new Hint("←→", "file"),
            new Hint("pgup/dn", "page"),
            new Hint("esc", "back"),
            new Hint("q", "quit"));

    /** A run while the agent answers: Esc hides the popup and the agent goes on. */
    public static final List<Hint> AGENT_RUNNING_HINTS = List.of(
            new Hint("esc", "hide"),
            new Hint("x", "stop"),
            new Hint("↑↓", "scroll"),
            new Hint("y", "copy"),
            new Hint("q", "quit"));

    /**
     * Status bar of the agents screen.
     *
     * @param selected whether a run is under the cursor
     * @param running whether that run still goes: x stops it, else Delete removes it
     * @param reply whether the selected run accepts a message
     * @param escapable whether Esc has a note or a keyword to clear before it leaves
     * @param back where Esc goes then
     * @param linked whether the selected run is about an issue or a pull request, or names one, which J opens
     */
    public static List<Hint> agentsHints(
            boolean selected,
            boolean running,
            boolean reply,
            boolean escapable,
            String back,
            boolean marked,
            boolean linked) {
        List<Hint> hints = new ArrayList<>();
        if (selected) {
            hints.add(new Hint("enter", "answer"));
            if (reply) {
                hints.add(new Hint("R", running ? "steer" : "reply"));
            }
        }
        hints.add(new Hint("esc", escapable ? "clear" : "back to " + back));
        if (selected) {
            if (marked) {
                hints.addFirst(new Hint("del", "remove marked"));
            } else {
                hints.add(running ? new Hint("x", "stop") : new Hint("del", "remove"));
            }
            if (!running) {
                hints.add(new Hint("space", "mark"));
            }
            hints.add(new Hint("ctrl+a", "mark ended"));
            if (linked) {
                hints.add(new Hint("J", "linked"));
            }
            hints.add(new Hint("g", "repository"));
        }
        hints.add(new Hint("n", "new question"));
        hints.add(new Hint("/", "filter"));
        hints.add(new Hint("S", "sort"));
        if (selected) {
            hints.add(new Hint("y", "copy"));
        }
        hints.add(new Hint("tab", "repos"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** {@code hints} of the agents screen on the agents tab of a repository: g has nowhere to go, and Tab goes to {@code next}. */
    static List<Hint> onAgentsTab(List<Hint> hints, Section next) {
        return hints.stream()
                .filter(hint -> !hint.key().equals("g"))
                .map(hint -> hint.key().equals("tab") ? tabTo(next) : hint)
                .toList();
    }

    private static Hint tabTo(Section next) {
        return new Hint("tab", next.label().toLowerCase(Locale.ROOT));
    }

    /** {@link #agentsHints} on an agent the user resumed, which gh-luna only shows. */
    static List<Hint> resumedRowHints(boolean escapable, String back, boolean marked) {
        List<Hint> hints = new ArrayList<>();
        if (marked) {
            hints.add(new Hint("del", "remove marked"));
        }
        hints.addAll(List.of(
                new Hint("enter", "go to it in Herdr"),
                new Hint("esc", escapable ? "clear" : "back to " + back),
                new Hint("g", "repository"),
                new Hint("r", "refresh"),
                new Hint("n", "new question"),
                new Hint("/", "filter"),
                new Hint("S", "sort"),
                new Hint("ctrl+a", "mark ended"),
                new Hint("tab", "repos"),
                new Hint("?", "help"),
                new Hint("q", "quit")));
        return List.copyOf(hints);
    }

    /** {@link #agentsHints} on Copilot's work on GitHub. */
    static List<Hint> cloudRowHints(CloudRow row, boolean escapable, String back, boolean marked) {
        List<Hint> hints = new ArrayList<>();
        if (marked) {
            hints.add(new Hint("del", "remove marked"));
        }
        hints.add(new Hint("enter", "details"));
        if (row.followUp()) {
            hints.add(new Hint("R", "ask for changes"));
        }
        if (row.stoppable()) {
            hints.add(new Hint("x", "stop"));
        }
        hints.add(new Hint("esc", escapable ? "clear" : "back to " + back));
        hints.add(new Hint("o", "GitHub"));
        if (row.run().pull().isPresent()) {
            hints.add(new Hint("J", "pull request"));
        }
        if (row.removable()) {
            if (!marked) {
                hints.add(new Hint("del", "remove"));
            }
            hints.add(new Hint("space", "mark"));
        }
        hints.add(new Hint("ctrl+a", "mark ended"));
        if (row.run().repo().isPresent()) {
            hints.add(new Hint("g", "repository"));
        }
        hints.addAll(List.of(
                new Hint("r", "refresh"),
                new Hint("n", "new question"),
                new Hint("/", "filter"),
                new Hint("S", "sort"),
                new Hint("tab", "repos"),
                new Hint("?", "help"),
                new Hint("q", "quit")));
        return List.copyOf(hints);
    }

    /** What a session writes: leaving it stops only the reading. */
    static final List<Hint> CLOUD_LOG_HINTS = List.of(
            new Hint("esc", "back"),
            new Hint("↑↓", "scroll"),
            new Hint("end", "follow"),
            new Hint("o", "GitHub"),
            new Hint("q", "quit"));

    /** {@code hints} of a task's details, with the keys of its sessions. */
    static List<Hint> withLog(List<Hint> hints, boolean readable, boolean several) {
        List<Hint> next = new ArrayList<>(hints);
        if (readable) {
            next.add(1, new Hint("enter", "log"));
        }
        if (several) {
            // A narrow bar drops the middle ones: what acts on the task comes first
            int refresh = next.stream().map(Hint::key).toList().indexOf("r");
            next.add(refresh, new Hint("↑↓", "session"));
        }
        return List.copyOf(next);
    }

    /**
     * The popup of Copilot's work on GitHub.
     *
     * @param listed whether the agents screen is under it, rather than the item or the list J opened it from
     */
    static List<Hint> cloudHints(CloudRow row, boolean listed) {
        List<Hint> hints = new ArrayList<>(List.of(new Hint("esc", "close")));
        if (row.followUp()) {
            hints.add(new Hint("R", "ask for changes"));
        }
        if (listed && row.stoppable()) {
            hints.add(new Hint("x", "stop"));
        }
        hints.add(new Hint("o", "GitHub"));
        if (row.run().pull().isPresent()) {
            hints.add(new Hint("J", "pull request"));
        }
        if (listed && row.removable()) {
            hints.add(new Hint("del", "remove"));
        }
        if (listed && row.run().repo().isPresent()) {
            hints.add(new Hint("g", "repository"));
        }
        if (!listed) {
            hints.add(new Hint(";", "agents"));
        }
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * A run that ended.
     *
     * @param continuable whether its conversation can go on
     * @param tabbed whether it is in a tab of Herdr
     * @param reachable whether that tab is open, so {@code t} goes there even when the conversation cannot go on
     * @param removable whether Delete can remove the conversation
     */
    public static List<Hint> agentEndedHints(
            boolean continuable, boolean tabbed, boolean reachable, boolean removable) {
        List<Hint> hints = new ArrayList<>(List.of(new Hint("esc", "close")));
        if (continuable) {
            hints.add(new Hint("R", "reply"));
        }
        if (continuable || reachable) {
            hints.add(new Hint("t", tabbed ? "go to tab" : "open in Herdr"));
        }
        hints.add(new Hint("y", "copy"));
        if (removable) {
            hints.addFirst(new Hint("del", "remove"));
        }
        hints.add(new Hint("n", "new question"));
        hints.add(new Hint("↑↓", "scroll"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    public static final List<Hint> DOCTOR_HINTS = List.of(
            new Hint("esc", "close"),
            new Hint("↑↓", "scroll"),
            new Hint("r", "read again"),
            new Hint("y", "copy report"),
            new Hint("q", "quit"));

    public static final List<Hint> UPSTREAM_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("pgup/dn", "page"), new Hint("enter", "open"), new Hint("esc", "close"));

    static List<Hint> withRepository(List<Hint> hints, boolean selected) {
        if (!selected) return hints;
        List<Hint> keys = new ArrayList<>(hints);
        keys.add(keys.indexOf(new Hint("enter", "open")) + 1, new Hint("g", "repository"));
        return List.copyOf(keys);
    }

    /** The keys that change the results of a search: on the marked ones, or the one under the cursor. */
    static List<Hint> searchChangeHints(boolean marked) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("space", "mark"));
        if (marked) {
            hints.add(new Hint("l", "labels"));
            hints.add(new Hint("a", "approve"));
            hints.add(new Hint("m", "merge"));
            hints.add(new Hint("ctrl+a", "mark all"));
        } else {
            hints.add(new Hint("ctrl+a", "mark all"));
            hints.add(new Hint("l", "labels"));
            hints.add(new Hint("a", "approve"));
            hints.add(new Hint("m", "merge"));
        }
        hints.add(new Hint("x", "close"));
        hints.add(new Hint("i", "assign me"));
        return List.copyOf(hints);
    }

    /**
     * Status bar of the start page outside a clone, most useful first. Enter opens the item, or confirms a change
     * proposed on the marked items. a, m, x, i and u act on the marked items, or on the one under the cursor: a and m come
     * first once something is marked, after Enter otherwise. u shows on the assigned tile and i elsewhere until something
     * is marked.
     */
    public static List<Hint> dashboardHints(boolean marked, boolean proposed) {
        return dashboardHints(marked, proposed, false);
    }

    /** {@code assignedTile} is whether the cursor is on the tile of items assigned to the user. */
    public static List<Hint> dashboardHints(boolean marked, boolean proposed, boolean assignedTile) {
        return dashboardHints(marked, proposed, assignedTile, true);
    }

    /** {@code hidingStale} is whether the focused tile leaves stale items out: h then offers to show them. */
    public static List<Hint> dashboardHints(
            boolean marked, boolean proposed, boolean assignedTile, boolean hidingStale) {
        return dashboardHints(marked, proposed, assignedTile, hidingStale, false);
    }

    /** {@code reviewedTile} is whether the cursor is on the tile of pull requests the user reviewed: A withdraws. */
    public static List<Hint> dashboardHints(
            boolean marked, boolean proposed, boolean assignedTile, boolean hidingStale, boolean reviewedTile) {
        if (proposed) {
            return CONFIRM_HINTS;
        }
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("↑↓", "move"));
        hints.add(new Hint("space", "mark"));
        if (marked) {
            hints.add(new Hint("a", "approve"));
            hints.add(new Hint("m", "merge"));
        }
        if (reviewedTile) {
            hints.add(new Hint("A", "withdraw"));
        }
        if (marked || !assignedTile) {
            hints.add(new Hint("i", "assign me"));
        }
        if (marked || assignedTile) {
            hints.add(new Hint("u", "unassign me"));
        }
        if (marked) {
            hints.add(new Hint("esc", "clear"));
        }
        hints.add(new Hint("enter", "open"));
        // After Enter: the bar drops the middle hints first, and a change on the cursor's item is less common than
        // opening it
        if (!marked) {
            hints.add(new Hint("a", "approve"));
            hints.add(new Hint("m", "merge"));
        }
        hints.add(new Hint("x", "close"));
        hints.add(new Hint("t", "draft/ready"));
        hints.add(new Hint("l", "labels"));
        hints.add(new Hint("I", "assignees"));
        hints.add(new Hint("/", "filter"));
        hints.add(new Hint("c", "context"));
        hints.add(new Hint("S", "sort"));
        hints.add(new Hint("h", hidingStale ? "show stale" : "hide stale"));
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("tab", "search"));
        hints.add(new Hint("pgup/dn", "tile"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * Status bar of the inbox, most useful first: the triage keys stay on an 80-column bar. Enter opens a pull request or
     * an issue here, and a release on its repository's releases tab; o opens any thread in the browser. e, I and M propose a change on the marked threads, or on the one
     * under the cursor.
     *
     * @param openable whether the thread under the cursor is one Enter opens in gh-luna: a pull request, an issue or a
     *     release
     * @param unreadOnly whether only unread threads are listed: c switches to the read ones too, or back to unread only
     * @param escapable whether Esc has marks or a note to clear
     */
    public static List<Hint> inboxHints(boolean marked, boolean openable, boolean unreadOnly, boolean escapable) {
        List<Hint> hints = new ArrayList<>();
        if (openable) {
            hints.add(new Hint("enter", "open"));
        }
        hints.add(new Hint("e", "done"));
        hints.add(new Hint("I", "read"));
        hints.add(new Hint("M", "unsubscribe"));
        hints.add(new Hint("space", "mark"));
        hints.add(new Hint("ctrl+a", "mark all"));
        if (escapable) {
            hints.add(new Hint("esc", marked ? "clear" : "dismiss"));
        }
        hints.add(new Hint("c", unreadOnly ? "show read" : "unread only"));
        hints.add(new Hint("/", "filter"));
        hints.add(new Hint("S", "sort"));
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("tab", "feed"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * Status bar of the feed.
     *
     * @param openable whether Enter has something to open for the event under the cursor
     * @param dismissable whether Esc has a note to clear
     * @param filtered whether Esc has a filter to clear, once the note is gone
     */
    public static List<Hint> feedHints(boolean openable, boolean dismissable, boolean filtered) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("↑↓", "move"));
        if (openable) {
            hints.add(new Hint("enter", "open"));
        }
        if (dismissable || filtered) {
            hints.add(new Hint("esc", dismissable ? "dismiss" : "clear filter"));
        }
        hints.add(new Hint("/", "filter"));
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("tab", "agents"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * A pull request or an issue with linked items: J goes to them, next to Esc since both move between screens and
     * the bar keeps its first hints. Reached from another one with J, Esc goes back to it: {@code back} names it.
     */
    public static List<Hint> withLinked(List<Hint> hints, boolean linked, Optional<String> back) {
        List<Hint> next = new ArrayList<>(hints.stream()
                .map(hint -> back.isPresent()
                                && hint.key().equals("esc")
                                && hint.label().startsWith("back")
                        ? new Hint("esc", "back to " + back.get())
                        : hint)
                .toList());
        if (linked) {
            int esc = next.stream().map(Hint::key).toList().indexOf("esc");
            next.add(esc + 1, new Hint("J", "linked"));
        }
        return List.copyOf(next);
    }

    /** The item under the cursor of a list has an agent session: J opens it, next to Esc as on the item itself. */
    public static List<Hint> withSession(List<Hint> hints) {
        List<Hint> next = new ArrayList<>(hints);
        next.add(next.stream().map(Hint::key).toList().indexOf("esc") + 1, new Hint("J", "session"));
        return List.copyOf(next);
    }

    /** A pull request in a stack: S shows it, next to J, since both reach other pull requests. */
    public static List<Hint> withStack(List<Hint> hints, boolean stacked) {
        if (!stacked) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        int after = next.stream().map(Hint::key).toList().indexOf("J");
        int esc = next.stream().map(Hint::key).toList().indexOf("esc");
        next.add((after >= 0 ? after : esc) + 1, new Hint("S", "stack"));
        return List.copyOf(next);
    }

    /**
     * The status bar of a pull request or an issue with :, which asks a coding agent about it. It follows Esc, J and S,
     * where a narrow bar keeps it.
     */
    public static List<Hint> withAgent(List<Hint> hints) {
        List<String> keys = hints.stream().map(Hint::key).toList();
        int after = Math.max(keys.indexOf("esc"), Math.max(keys.indexOf("J"), keys.indexOf("S")));
        List<Hint> next = new ArrayList<>(hints);
        next.add(after + 1, AGENT_HINT);
        return List.copyOf(next);
    }

    /**
     * The status bar of a repository tab with :, which asks a coding agent about the row under the cursor or, on the
     * overview, about the repository. It follows Esc and J, and the git steps of the overview, where a narrow bar keeps it.
     */
    public static List<Hint> withAgentOnTab(List<Hint> hints, Section section) {
        Set<String> before = section == Section.OVERVIEW ? Set.of("esc", "u", "C", "P", "n") : Set.of("esc", "J");
        List<Hint> next = new ArrayList<>(hints);
        int after = -1;
        for (int index = 0; index < next.size(); index++) {
            if (before.contains(next.get(index).key())) {
                after = index;
            }
        }
        next.add(after + 1, AGENT_HINT);
        return List.copyOf(next);
    }

    /**
     * The status bar of a pull request or an issue with z: lock the conversation, or unlock it. On the description it
     * follows R, where a comment has H, so a narrow bar keeps it; elsewhere it comes before o. Nothing while GitHub has
     * not said whether it is locked.
     */
    public static List<Hint> withLock(List<Hint> hints, Optional<PullOperation> lock, boolean description) {
        if (lock.isEmpty()) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        List<String> keys = next.stream().map(Hint::key).toList();
        int reply = description ? keys.indexOf("R") : -1;
        int browser = keys.indexOf("o");
        next.add(
                reply >= 0 ? reply + 1 : browser < 0 ? next.size() : browser,
                new Hint("z", lock.get() == PullOperation.LOCK ? "lock" : "unlock"));
        return List.copyOf(next);
    }

    /**
     * The status bar of a pull request or an issue with W, before o: subscribe, or unsubscribe. Nothing while GitHub has
     * not said whether the user is subscribed.
     */
    public static List<Hint> withSubscription(List<Hint> hints, Optional<PullOperation> subscription) {
        if (subscription.isEmpty()) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        int browser = next.stream().map(Hint::key).toList().indexOf("o");
        next.add(
                browser < 0 ? next.size() : browser,
                new Hint("W", subscription.get() == PullOperation.SUBSCRIBE ? "subscribe" : "unsubscribe"));
        return List.copyOf(next);
    }

    /** The status bar of a pull request with s, before the comments, where its clone can check it out now. */
    public static List<Hint> withCheckOut(List<Hint> hints, boolean checkOut) {
        if (!checkOut) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        int comments = next.stream().map(Hint::key).toList().indexOf("↑↓");
        next.add(comments < 0 ? next.size() : comments, new Hint("s", "switch"));
        return List.copyOf(next);
    }

    /** The status bar of a merged or closed pull request with Y, before the comments, where it has a clone. */
    public static List<Hint> withWorktree(List<Hint> hints, boolean worktree) {
        if (!worktree) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        int comments = next.stream().map(Hint::key).toList().indexOf("↑↓");
        next.add(comments < 0 ? next.size() : comments, new Hint("Y", "worktree"));
        return List.copyOf(next);
    }

    /** O after o, wherever o opens a link and the bar does not offer O already: O copies the link o opens. */
    public static List<Hint> withCopyLink(List<Hint> hints) {
        List<String> keys = hints.stream().map(Hint::key).toList();
        int browser = keys.indexOf("o");
        if (browser < 0 || keys.contains("O")) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        next.add(browser + 1, COPY_LINK_HINT);
        return List.copyOf(next);
    }

    /** While the text to find is typed. */
    public static final List<Hint> FIND_HINTS = List.of(
            new Hint("type", "to find"), new Hint("↑↓", "move"), new Hint("enter", "done"), new Hint("esc", "clear"));

    /** The keys of a text or a conversation, with / before the last three: it drops first on a narrow bar. */
    static List<Hint> withFind(List<Hint> hints) {
        List<Hint> next = new ArrayList<>(hints);
        next.add(Math.max(0, next.size() - 2), new Hint("/", "find"));
        return List.copyOf(next);
    }

    /** The same keys while a search is set: n and N go over its matches, and Esc clears it when {@code clears}. */
    static List<Hint> withFound(List<Hint> hints, boolean clears) {
        List<Hint> next = new ArrayList<>(List.of(new Hint("n", "next"), new Hint("N", "previous")));
        if (clears) {
            next.add(new Hint("esc", "clear"));
        }
        for (Hint hint : hints) {
            boolean taken = hint.key().equals("n")
                    || hint.key().equals("N")
                    || clears && hint.key().equals("esc");
            if (!taken) {
                next.add(hint);
            }
        }
        return List.copyOf(next);
    }

    public static final Hint COPY_LINK_HINT = new Hint("O", "copy");

    /** ] and [ choose the links of a text, outside the comment popup, where Tab has another use. */
    public static final Hint LINK_HINT = new Hint("]", "link");

    /** J lists the issues and pull requests a text links to, where it has any. */
    public static final Hint TEXT_LINKS_HINT = new Hint("J", "links");

    /** The key @ opens the profile of who wrote the entry under the cursor. */
    public static final Hint AUTHOR_HINT = new Hint("@", "author");

    /** The key @ goes before the last two hints, where a narrow bar drops it first. */
    static List<Hint> withAuthor(List<Hint> hints, boolean profiled) {
        if (!profiled) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        next.add(Math.max(0, next.size() - 2), AUTHOR_HINT);
        return List.copyOf(next);
    }

    /** The relationships popup of an issue, or of a pull request the issues it closes: a adds one, Delete proposes removing the one under the cursor. */
    public static final List<Hint> RELATIONS_HINTS = List.of(
            new Hint("a", "add"),
            new Hint("del", "remove"),
            new Hint("↑↓", "choose"),
            new Hint("enter", "open"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The add form of the relationships popup: Tab picks the relation, the text finds the issue. */
    public static final List<Hint> RELATION_ADD_HINTS = List.of(
            new Hint("tab", "relation"),
            new Hint("type", "issue"),
            new Hint("↑↓", "choose"),
            new Hint("enter", "add"),
            new Hint("esc", "back"));

    /** The add form on a pull request: the one relation is the issue it closes, so Tab picks nothing. */
    public static final List<Hint> CLOSING_ADD_HINTS = List.of(
            new Hint("type", "issue"), new Hint("↑↓", "choose"), new Hint("enter", "add"), new Hint("esc", "back"));

    /** The stacks popup's bar: Enter opens the stack over its top pull request, c shows the merged ones too. */
    public static List<Hint> stacksHints(boolean closed) {
        return List.of(
                new Hint("↑↓", "choose"),
                new Hint("enter", "open"),
                new Hint("c", closed ? "open only" : "show merged"),
                new Hint("o", "browser"),
                new Hint("r", "refresh"),
                new Hint("esc", "close"),
                new Hint("q", "quit"));
    }

    /** The stack merge popup's bar, before Enter asks the question. */
    public static final List<Hint> STACK_MERGE_HINTS = List.of(
            new Hint("↑↓", "method"), new Hint("enter", "select"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /** The stack popup's bar: Enter opens the pull request under the cursor here. */
    public static final List<Hint> STACK_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("enter", "open"),
            new Hint("o", "browser"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The linked items popup: Enter opens one here, o on GitHub. */
    public static final List<Hint> LINKS_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("enter", "open"),
            new Hint("o", "browser"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * The feed's hints with Esc's way back to the repository when the feed shows over one, and {@code c}, which shows
     * another source, both before {@code o}: the bar is cut from its end.
     */
    public static List<Hint> withFeedSources(List<Hint> hints, boolean backToRepository) {
        List<Hint> all = new ArrayList<>(hints);
        int browser = all.indexOf(new Hint("o", "browser"));
        int at = browser < 0 ? all.size() : browser;
        all.add(at, new Hint("c", "source"));
        if (backToRepository) {
            all.add(at, new Hint("esc", "back to repo"));
        }
        return List.copyOf(all);
    }

    /** A pull request or an issue opened from the inbox or the feed: Esc goes back there, and its hint says so. */
    public static List<Hint> backTo(String home, List<Hint> hints) {
        return hints.stream()
                .map(hint -> hint.label().equals("back to dashboard") ? new Hint(hint.key(), "back to " + home) : hint)
                .toList();
    }

    /**
     * Status bar of a repository tab, most useful first: the bar drops hints from the end of this list when the
     * terminal is narrow. u, c and s appear only on the overview, and only when the plan offers them: the bar never
     * offers a key that would be refused. Esc names where it goes back to, so the way out is always on screen.
     *
     * @param homeLabel the start page Esc returns to, as the hint names it
     */
    public static List<Hint> repositoryTabHints(
            Section section, Optional<RepoOperation> update, boolean clone, boolean syncFork, String homeLabel) {
        return repositoryTabHints(section, update, clone, syncFork, homeLabel, true);
    }

    /** {@code hidingStale} is whether the tab leaves stale items out: h then offers to show them. */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale) {
        return repositoryTabHints(section, update, clone, syncFork, homeLabel, hidingStale, false);
    }

    /** {@code upstream} is whether the repository is a fork whose upstream f can open. */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream) {
        return repositoryTabHints(section, update, clone, syncFork, homeLabel, hidingStale, upstream, false);
    }

    /** {@code files} is whether the overview shows the clone's files: the arrows then move through them. */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files) {
        return repositoryTabHints(section, update, clone, syncFork, homeLabel, hidingStale, upstream, files, false);
    }

    /** {@code closed} is whether the pull requests or issues tab lists closed ones too: c then offers open only. */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files,
            boolean closed) {
        return repositoryTabHints(
                section,
                update,
                clone,
                syncFork,
                homeLabel,
                hidingStale,
                upstream,
                files,
                closed,
                false,
                false,
                Optional.empty());
    }

    /**
     * {@code reset} and {@code branches} are whether w and b would be accepted on the overview now; {@code delete} names
     * what x deletes there, when anything.
     */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files,
            boolean closed,
            boolean reset,
            boolean branches,
            Optional<String> delete) {
        return repositoryTabHints(
                section,
                update,
                clone,
                syncFork,
                homeLabel,
                hidingStale,
                upstream,
                files,
                closed,
                reset,
                branches,
                delete,
                false);
    }

    /**
     * As above. {@code escClears} is whether Esc first clears the marks or a failed bulk note rather than going back.
     */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files,
            boolean closed,
            boolean reset,
            boolean branches,
            Optional<String> delete,
            boolean escClears) {
        return repositoryTabHints(
                section,
                update,
                clone,
                syncFork,
                homeLabel,
                hidingStale,
                upstream,
                files,
                closed,
                reset,
                branches,
                delete,
                escClears,
                GitSteps.NONE);
    }

    /**
     * The git steps the overview of a clone offers now: they lead its status bar, since they are what to do next.
     *
     * @param commit whether C would open the commit form
     * @param marked how many changed files space marked: C commits those, or every change when none
     * @param push whether P would push
     * @param pull whether n would open a pull request
     * @param behind whether B would pull new commits into a branch other than the default one
     */
    public record GitSteps(boolean commit, int marked, boolean push, boolean pull, boolean behind) {

        public static final GitSteps NONE = new GitSteps(false, 0, false, false, false);
    }

    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files,
            boolean closed,
            boolean reset,
            boolean branches,
            Optional<String> delete,
            boolean escClears,
            GitSteps git) {
        return repositoryTabHints(
                section,
                update,
                clone,
                syncFork,
                homeLabel,
                hidingStale,
                upstream,
                files,
                closed,
                reset,
                branches,
                delete,
                escClears,
                git,
                false,
                Section.shown(false));
    }

    /**
     * As above. {@code history} is whether l would list the commits of the default branch, and {@code shown} the tabs of
     * the repository, which Tab moves along.
     */
    public static List<Hint> repositoryTabHints(
            Section section,
            Optional<RepoOperation> update,
            boolean clone,
            boolean syncFork,
            String homeLabel,
            boolean hidingStale,
            boolean upstream,
            boolean files,
            boolean closed,
            boolean reset,
            boolean branches,
            Optional<String> delete,
            boolean escClears,
            GitSteps git,
            boolean history,
            List<Section> shown) {
        List<Hint> hints = new ArrayList<>();
        // On the overview, the operations it offers come before tab: the header already shows the tabs
        if (section != Section.OVERVIEW) {
            hints.add(tabTo(section.next(shown)));
        }
        boolean list = section == Section.PULLS || section == Section.ISSUES;
        hints.add(list && escClears ? new Hint("esc", "clear") : new Hint("esc", "back to " + homeLabel));
        if (section == Section.OVERVIEW) {
            // The next git step first: the bar keeps its first hints when it is cut
            if (git.behind()) {
                hints.add(new Hint("u", "pull"));
            }
            if (git.commit()) {
                hints.add(new Hint("C", git.marked() > 0 ? "commit " + git.marked() + " marked" : "commit all"));
            }
            if (git.push()) {
                hints.add(new Hint("P", "push"));
            }
            if (git.pull()) {
                hints.add(new Hint("n", "pull request"));
            }
            if (git.commit() && files) {
                hints.add(new Hint("space", "mark"));
            }
            // Behind, u leads the bar already
            update.filter(_ -> !git.behind())
                    .ifPresent(operation ->
                            hints.add(new Hint("u", operation.label().toLowerCase(Locale.ROOT))));
            if (clone) {
                hints.add(new Hint("c", "clone"));
            }
            if (branches) {
                hints.add(new Hint("b", "branch"));
            }
            if (syncFork) {
                hints.add(new Hint("s", "sync fork"));
            }
            if (reset) {
                hints.add(new Hint("w", "reset"));
            }
            delete.ifPresent(what -> hints.add(new Hint("x", what)));
            if (upstream) {
                hints.add(new Hint("f", "upstream"));
            }
            hints.add(tabTo(section.next(shown)));
            if (history) {
                hints.add(new Hint("l", "history"));
            }
            hints.add(new Hint("T", "tags"));
            // Changes are what a stash takes: E and Y, the remotes and worktrees, and L and the comma, the topics and
            // the settings, are in the help
            if (git.commit() && files) {
                hints.add(new Hint("z", "stash"));
            }
        }
        // The actions and releases tabs' own keys go before refresh: the bar is cut from its end
        if (section == Section.ACTIONS) {
            hints.add(new Hint("enter", "jobs"));
            hints.add(new Hint("w", "workflow"));
            hints.add(new Hint("t", "run workflow"));
            hints.add(new Hint("R", "re-run"));
        }
        if (section == Section.RELEASES) {
            hints.add(new Hint("enter", "notes"));
            hints.add(new Hint("v", "compare"));
            // Short, so it still fits a bar of 80 columns next to tab and esc
            hints.add(new Hint("O", "copy"));
        }
        if (section == Section.DISCUSSIONS) {
            hints.add(new Hint("enter", "read"));
            hints.add(new Hint("w", "category"));
            hints.add(new Hint("n", "new"));
            hints.add(new Hint("O", "copy"));
            hints.add(new Hint("c", closed ? "open only" : "show closed"));
        }
        hints.add(new Hint("r", "refresh"));
        if (section == Section.ACTIONS || section == Section.RELEASES || section == Section.DISCUSSIONS) {
            hints.add(new Hint("/", "filter"));
            hints.add(new Hint("S", "sort"));
            hints.add(new Hint("↑↓", "move"));
            hints.add(new Hint("o", "browser"));
        }
        // After refresh, as on the lists: the star and the README, inserted before refresh, keep their room
        if (section == Section.OVERVIEW) {
            hints.add(new Hint("i", "git details"));
            hints.add(new Hint("o", "browser"));
            hints.add(new Hint("I", "activity"));
            hints.add(new Hint("A", "feed"));
        }
        if (section == Section.OVERVIEW && files) {
            hints.add(new Hint("↑↓", "files"));
            hints.add(new Hint("enter", "open"));
            hints.add(new Hint("/", "find file"));
            hints.add(new Hint("g", "search"));
            hints.add(new Hint("e", "edit"));
            hints.add(new Hint("v", "diff"));
            hints.add(new Hint("←→", "fold"));
        }
        // After refresh: when the bar is narrow, the list keys go before refresh does; the arrows are the most obvious
        if (section == Section.PULLS || section == Section.ISSUES) {
            hints.add(new Hint("/", "filter"));
            hints.add(new Hint("S", "sort"));
            hints.add(new Hint("↑↓", "move"));
            hints.add(new Hint("o", "browser"));
            hints.add(new Hint("h", hidingStale ? "show stale" : "hide stale"));
            hints.add(new Hint("c", closed ? "open only" : "show closed"));
            if (section == Section.PULLS) {
                hints.add(new Hint("n", "new pull request"));
                hints.add(new Hint("space", "mark"));
                hints.add(new Hint("a m x", closed ? "approve, merge, close or reopen" : "approve, merge or close"));
                hints.add(new Hint("t", "draft/ready"));
                hints.add(new Hint("i u", "assign or unassign me"));
                hints.add(new Hint("l", "labels"));
                hints.add(new Hint("I", "assignees"));
                hints.add(new Hint("K", "stacks"));
            }
            if (section == Section.ISSUES) {
                hints.add(new Hint("n", "new issue"));
                hints.add(new Hint("space", "mark"));
                hints.add(new Hint("x", closed ? "close or reopen" : "close"));
                hints.add(new Hint("i u", "assign or unassign me"));
                hints.add(new Hint("l", "labels"));
                hints.add(new Hint("I", "assignees"));
                hints.add(new Hint("P", "pin or unpin"));
            }
        }
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * The changes a pull request or an issue screen would accept now: only these keys go in its status bar.
     *
     * @param merge the first row of the merge popup, which names the m key; empty when m has nothing to offer
     * @param withdrawReview whether the user's approval or change request stands, so A may withdraw it
     * @param reopen whether x would reopen a closed item
     * @param pin what P would do to an issue, pin or unpin, when GitHub said which applies
     * @param revert whether x would open a pull request that reverts a merged one
     */
    public record Offers(
            boolean approve,
            Optional<PullOperation> merge,
            boolean close,
            boolean assign,
            boolean unassign,
            boolean withdrawReview,
            boolean reopen,
            Optional<PullOperation> pin,
            boolean revert) {

        public static final Offers NONE = new Offers(false, Optional.empty(), false, false, false);

        public Offers(boolean approve, Optional<PullOperation> merge, boolean close, boolean assign, boolean unassign) {
            this(approve, merge, close, assign, unassign, false, false);
        }

        public Offers(
                boolean approve,
                Optional<PullOperation> merge,
                boolean close,
                boolean assign,
                boolean unassign,
                boolean withdrawReview,
                boolean reopen) {
            this(approve, merge, close, assign, unassign, withdrawReview, reopen, Optional.empty());
        }

        public Offers(
                boolean approve,
                Optional<PullOperation> merge,
                boolean close,
                boolean assign,
                boolean unassign,
                boolean withdrawReview,
                boolean reopen,
                Optional<PullOperation> pin) {
            this(approve, merge, close, assign, unassign, withdrawReview, reopen, pin, false);
        }
    }

    /**
     * Status bar of an open pull request. Esc comes first, naming where it goes back to, and the bar keeps help and quit
     * when it is narrow.
     *
     * @param read whether there is a row under the cursor to read in full
     * @param edit whether the pull request has arrived, so its diff, title and labels can be opened
     */
    public static List<Hint> pullHints(Offers offers, boolean fromDashboard, boolean read, boolean edit) {
        return pullHints(offers, fromDashboard, read, edit, false);
    }

    /**
     * Q after I where a pull request may ask for reviews: it is open, on screen and no change runs. Q is GitHub's own key
     * for reviewers.
     */
    public static List<Hint> withReviewers(List<Hint> hints, boolean reviewers) {
        if (!reviewers) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        int assignees = next.indexOf(new Hint("I", "assignees"));
        if (assignees < 0) {
            return hints;
        }
        next.add(assignees + 1, new Hint("Q", "reviewers"));
        return List.copyOf(next);
    }

    /** B after e where an open pull request may move onto another base: it is on screen and no change runs. */
    public static List<Hint> withBase(List<Hint> hints, boolean base) {
        int title = hints.indexOf(new Hint("e", "title"));
        if (!base || title < 0) {
            return hints;
        }
        List<Hint> next = new ArrayList<>(hints);
        next.add(title + 1, new Hint("B", "base"));
        return List.copyOf(next);
    }

    /** The branches of the repository, to move a pull request onto one: Enter proposes it, Esc closes. */
    public static final List<Hint> BASE_PICK_HINTS =
            List.of(new Hint("enter", "propose"), new Hint("↑↓", "choose"), new Hint("esc", "close"));

    /** The branches a new branch can start from: Enter takes one, Esc goes back to its name. */
    public static final List<Hint> BRANCH_BASE_HINTS =
            List.of(new Hint("enter", "start from it"), new Hint("↑↓", "choose"), new Hint("esc", "back"));

    /** {@code reply} is whether the row under the cursor is in the conversation, which R answers with a quote. */
    public static List<Hint> pullHints(
            Offers offers, boolean fromDashboard, boolean read, boolean edit, boolean reply) {
        return pullHints(offers, fromDashboard, read, edit, reply, false);
    }

    /** {@code manage} is whether the row under the cursor is a comment, which H hides, unhides or deletes. */
    public static List<Hint> pullHints(
            Offers offers, boolean fromDashboard, boolean read, boolean edit, boolean reply, boolean manage) {
        return pullHints(offers, fromDashboard, read, edit, reply, manage, false);
    }

    /** {@code copilot} is whether g may ask Copilot for a review: the pull request is open and its reviews are read. */
    public static List<Hint> pullHints(
            Offers offers,
            boolean fromDashboard,
            boolean read,
            boolean edit,
            boolean reply,
            boolean manage,
            boolean copilot) {
        return pullHints(offers, fromDashboard, read, edit, reply, manage, copilot, Optional.empty());
    }

    /**
     * {@code draft} is what t would propose on the open pull request: mark the draft ready, or convert it to a draft.
     */
    public static List<Hint> pullHints(
            Offers offers,
            boolean fromDashboard,
            boolean read,
            boolean edit,
            boolean reply,
            boolean manage,
            boolean copilot,
            Optional<PullOperation> draft) {
        return pullHints(offers, fromDashboard, read, edit, reply, manage, copilot, draft, false);
    }

    /** {@code update} is whether b is worth offering: GitHub wants the branch updated before it merges. */
    public static List<Hint> pullHints(
            Offers offers,
            boolean fromDashboard,
            boolean read,
            boolean edit,
            boolean reply,
            boolean manage,
            boolean copilot,
            Optional<PullOperation> draft,
            boolean update) {
        return pullHints(offers, fromDashboard, read, edit, reply, manage, copilot, draft, update, false);
    }

    /** {@code deleteBranch} is whether b may delete the branch of the merged pull request. */
    public static List<Hint> pullHints(
            Offers offers,
            boolean fromDashboard,
            boolean read,
            boolean edit,
            boolean reply,
            boolean manage,
            boolean copilot,
            Optional<PullOperation> draft,
            boolean update,
            boolean deleteBranch) {
        // Esc comes first: it is the way out, and the bar keeps the first hints when it is narrow
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("esc", fromDashboard ? "back to dashboard" : "back to pulls"));
        if (offers.approve()) {
            hints.add(new Hint("a", "approve"));
        }
        if (offers.withdrawReview()) {
            hints.add(new Hint("A", "withdraw"));
        }
        if (update) {
            hints.add(new Hint("b", "update branch"));
        }
        if (deleteBranch) {
            hints.add(new Hint("b", "delete branch"));
        }
        offers.merge().ifPresent(operation -> hints.add(new Hint("m", mergeHint(operation))));
        if (offers.close()) {
            hints.add(new Hint("x", "close"));
        }
        if (offers.reopen()) {
            hints.add(new Hint("x", "reopen"));
        }
        if (offers.revert()) {
            hints.add(new Hint("x", "revert"));
        }
        draft.ifPresent(
                operation -> hints.add(new Hint("t", operation == PullOperation.MARK_READY ? "ready" : "draft")));
        if (offers.assign()) {
            hints.add(new Hint("i", "assign me"));
        }
        if (offers.unassign()) {
            hints.add(new Hint("u", "unassign me"));
        }
        hints.add(new Hint("↑↓", "comments"));
        if (read) {
            hints.add(new Hint("enter", "read"));
        }
        if (edit) {
            hints.add(new Hint("c", "comment"));
        }
        if (reply) {
            hints.add(new Hint("R", "reply"));
        }
        if (manage) {
            hints.add(new Hint("H", "manage"));
        }
        if (edit && read) {
            hints.add(new Hint("+", "react"));
        }
        if (offers.approve() || offers.withdrawReview()) {
            hints.add(new Hint("w", "review"));
        }
        if (edit) {
            hints.add(new Hint("v", "diff"));
            hints.add(new Hint("C", "checks"));
            hints.add(new Hint("e", "title"));
            hints.add(new Hint("l", "labels"));
            hints.add(new Hint("I", "assignees"));
            hints.add(new Hint("K", "closes"));
        }
        if (copilot) {
            hints.add(new Hint("g", "copilot"));
        }
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The m key names the first row of the merge popup: what it would most likely do. */
    private static String mergeHint(PullOperation operation) {
        return switch (operation) {
            case ADMIN_MERGE -> "admin merge";
            case AUTO_MERGE -> "auto-merge";
            case DISABLE_AUTO_MERGE -> "auto-merge off";
            default -> "merge";
        };
    }

    /**
     * Status bar of an open issue: a key appears only when it would be accepted now. Esc goes back to the issues tab, or
     * to the dashboard when the issue was opened from it.
     *
     * @param read whether there is a row under the cursor to read in full
     * @param edit whether the issue has arrived, so its title and labels can be edited
     */
    public static List<Hint> issueHints(Offers offers, boolean fromDashboard, boolean read, boolean edit) {
        return issueHints(offers, fromDashboard, read, edit, false);
    }

    /** {@code reply} is whether there is a row under the cursor, which R answers with a quote. */
    public static List<Hint> issueHints(
            Offers offers, boolean fromDashboard, boolean read, boolean edit, boolean reply) {
        return issueHints(offers, fromDashboard, read, edit, reply, false);
    }

    /** {@code manage} is whether the row under the cursor is a comment, which H hides, unhides or deletes. */
    public static List<Hint> issueHints(
            Offers offers, boolean fromDashboard, boolean read, boolean edit, boolean reply, boolean manage) {
        List<Hint> hints = new ArrayList<>();
        hints.add(new Hint("esc", fromDashboard ? "back to dashboard" : "back to issues"));
        if (offers.close()) {
            hints.add(new Hint("x", "close"));
        }
        if (offers.reopen()) {
            hints.add(new Hint("x", "reopen"));
        }
        if (offers.assign()) {
            hints.add(new Hint("i", "assign me"));
        }
        if (offers.unassign()) {
            hints.add(new Hint("u", "unassign me"));
        }
        if (edit) {
            hints.add(new Hint("c", "comment"));
        }
        if (reply) {
            hints.add(new Hint("R", "reply"));
        }
        if (manage) {
            hints.add(new Hint("H", "manage"));
        }
        if (edit && read) {
            hints.add(new Hint("+", "react"));
        }
        if (edit) {
            hints.add(new Hint("e", "title"));
            hints.add(new Hint("l", "labels"));
            hints.add(new Hint("I", "assignees"));
            hints.add(new Hint("n", "sub-issue"));
            hints.add(new Hint("K", "relations"));
            hints.add(new Hint("b", "branch"));
        }
        if (offers.close()) {
            hints.add(new Hint("T", "transfer"));
        }
        offers.pin().ifPresent(pin -> hints.add(new Hint("P", pin == PullOperation.PIN ? "pin" : "unpin")));
        hints.add(new Hint("↑↓", "comments"));
        if (read) {
            hints.add(new Hint("enter", "read"));
        }
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("r", "refresh"));
        hints.add(new Hint("?", "help"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /**
     * The overview's hints with R, beside a README tile that holds a README: R moves the keys to it. It comes before
     * refresh, where the bar keeps it.
     */
    public static List<Hint> withReadme(List<Hint> hints) {
        List<Hint> result = new ArrayList<>(hints);
        int at = result.indexOf(new Hint("r", "refresh"));
        if (at >= 0) {
            result.add(at, new Hint("R", "readme"));
        }
        return List.copyOf(result);
    }

    /** The overview with n, which forks the repository, after Esc and the git steps: a narrow bar keeps it. */
    public static List<Hint> withFork(List<Hint> hints) {
        List<Hint> result = new ArrayList<>(hints);
        int after = -1;
        for (int index = 0; index < result.size(); index++) {
            if (Set.of("esc", "u", "C", "P").contains(result.get(index).key())) {
                after = index;
            }
        }
        result.add(after + 1, new Hint("n", "fork"));
        return List.copyOf(result);
    }

    /** The overview with {@code *}, which stars the repository, or unstars it when {@code starred}, before refresh. */
    public static List<Hint> withStar(List<Hint> hints, boolean starred) {
        List<Hint> result = new ArrayList<>(hints);
        int at = result.indexOf(new Hint("r", "refresh"));
        result.add(at >= 0 ? at : result.size(), new Hint("*", starred ? "unstar" : "star"));
        return List.copyOf(result);
    }

    /** The hints of a list whose Esc undoes a narrowing first, the keyword or the category, named by {@code label}. */
    static List<Hint> withEscape(List<Hint> hints, String label) {
        return hints.stream()
                .map(hint -> hint.key().equals("esc") ? new Hint("esc", label) : hint)
                .toList();
    }

    /** The category popup of the discussions tab. */
    public static final List<Hint> CATEGORY_HINTS = List.of(
            new Hint("↑↓", "choose"),
            new Hint("enter", "show it"),
            new Hint("r", "refresh"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The README tile with the keys: they scroll it, Enter reads it whole, Esc or R gives the keys back. */
    public static final List<Hint> README_HINTS = List.of(
            new Hint("↑↓", "scroll"),
            new Hint("pgup/dn", "page"),
            new Hint("enter", "read all"),
            new Hint("R", "files"),
            new Hint("esc", "files"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    public static final List<Hint> FILTER_HINTS = List.of(
            new Hint("type", "to filter"),
            new Hint("↑↓", "pick"),
            new Hint("tab", "complete"),
            new Hint("enter", "open"),
            new Hint("esc", "clear"));

    /** An open discussion: the cursor moves over its description, its comments and their replies. */
    public static final List<Hint> DISCUSSION_HINTS = List.of(
            new Hint("esc", "back to discussions"),
            TEXT_LINKS_HINT,
            new Hint("enter", "read"),
            new Hint("O", "copy"),
            new Hint("↑↓", "move"),
            new Hint("r", "refresh"),
            new Hint("o", "browser"),
            new Hint("tab", "tabs"),
            new Hint("?", "help"),
            new Hint("q", "quit"));

    /**
     * While the keyword of a pull requests or issues tab is typed on a list that holds only the newest part of GitHub's:
     * Enter asks GitHub's search instead of opening.
     */
    public static final List<Hint> SEARCH_HINTS = List.of(
            new Hint("type", "to filter"),
            new Hint("↑↓", "pick"),
            new Hint("tab", "complete"),
            new Hint("enter", "search GitHub"),
            new Hint("esc", "clear"));

    public static final List<Hint> CONTEXT_HINTS = List.of(
            new Hint("tab", "profile"),
            new Hint("↑↓", "choose"),
            new Hint("type", "a login"),
            new Hint("enter", "load"),
            new Hint("esc", "close"));

    /** The popup that chooses whose repositories the dashboard lists. */
    public static final List<Hint> DASHBOARD_CONTEXT_HINTS = List.of(
            new Hint("↑↓", "choose"), new Hint("type", "a login"), new Hint("enter", "show"), new Hint("esc", "close"));

    /** The quit confirmation: q again quits too. */
    public static final List<Hint> QUIT_HINTS = List.of(new Hint("enter q", "quit"), new Hint("esc", "cancel"));

    /** The watch popup: Enter proposes the state under the cursor, o opens GitHub for a custom watch. */
    public static final List<Hint> WATCH_HINTS = List.of(
            new Hint("enter", "choose"),
            new Hint("↑↓", "move"),
            new Hint("o", "custom on GitHub"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /** The security popup ($): its alerts, Enter reads one in full, Tab shows another kind. */
    public static final List<Hint> SECURITY_HINTS = List.of(
            new Hint("enter", "read"),
            new Hint("↑↓", "choose"),
            new Hint("tab", "kind"),
            new Hint("r", "refresh"),
            new Hint("o", "browser"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * The security popup, with {@code /} to filter the alerts read, and Esc clearing the keyword when {@code filtered}.
     * {@code dismissable} is for the alerts x dismisses: Dependabot's, code scanning's and secret scanning's, not
     * advisories.
     */
    public static List<Hint> securityHints(boolean dismissable, boolean filtered) {
        List<Hint> hints = new ArrayList<>(SECURITY_HINTS);
        if (dismissable) {
            hints.add(1, new Hint("x", "dismiss"));
        }
        hints.add(hints.indexOf(new Hint("tab", "kind")), new Hint("/", "filter"));
        hints.add(hints.indexOf(new Hint("r", "refresh")), new Hint("S", "sort"));
        if (dismissable) {
            hints.add(hints.indexOf(new Hint("r", "refresh")), new Hint("c", "closed"));
            hints.add(hints.indexOf(new Hint("c", "closed")), new Hint("space", "mark"));
        }
        if (filtered) {
            hints.set(hints.indexOf(new Hint("esc", "close")), new Hint("esc", "clear"));
        }
        return List.copyOf(hints);
    }

    /** The security popup when its keyword keeps none of the alerts read. */
    public static final List<Hint> SECURITY_NO_MATCH_HINTS = List.of(
            new Hint("/", "filter"),
            new Hint("esc", "clear"),
            new Hint("tab", "kind"),
            new Hint("r", "refresh"),
            new Hint("q", "quit"));

    /**
     * As {@link #securityHints(boolean, boolean)}, with what x does to the alert under the cursor: dismiss an open
     * one, reopen a closed one, nothing on an advisory or a fixed alert.
     */
    public static List<Hint> securityHints(boolean numbered, boolean filtered, Optional<String> x) {
        List<Hint> hints = new ArrayList<>(securityHints(numbered, filtered));
        int index = hints.indexOf(new Hint("x", "dismiss"));
        if (index >= 0) {
            if (x.isPresent()) {
                hints.set(index, new Hint("x", x.get()));
            } else {
                hints.remove(index);
            }
        }
        return List.copyOf(hints);
    }

    /** The keyword of the security popup while it is typed: Tab completes a qualifier, Enter reads the alert. */
    public static final List<Hint> SECURITY_FILTER_HINTS = List.of(
            new Hint("type", "to filter"),
            new Hint("↑↓", "pick"),
            new Hint("tab", "complete"),
            new Hint("enter", "read"),
            new Hint("esc", "clear"));

    /** The reasons of a dismissal: Enter takes the one under the cursor, Esc gives up. */
    public static final List<Hint> CHOICE_HINTS_BACK = List.of(
            new Hint("enter", "choose"), new Hint("↑↓", "move"), new Hint("esc", "back"), new Hint("q", "quit"));

    /** The comment of a dismissal, which may stay empty: the keys are text, Enter goes on to the confirmation. */
    public static final List<Hint> DISMISS_COMMENT_HINTS =
            List.of(new Hint("type", "a comment"), new Hint("enter", "next"), new Hint("esc", "back"));

    /** The security popup while GitHub is asked for the alerts, or has none. */
    public static final List<Hint> SECURITY_EMPTY_HINTS = List.of(
            new Hint("tab", "kind"),
            new Hint("r", "refresh"),
            new Hint("o", "browser"),
            new Hint("esc", "close"),
            new Hint("q", "quit"));

    /**
     * One alert read in full: Enter opens what {@code enter} names, when there is something to open: the pull request
     * that fixes it, or the file a code scanning alert points at. {@code x} is what x does to it: dismiss an open one,
     * reopen a closed one, nothing on an advisory.
     */
    public static List<Hint> alertHints(Optional<String> enter, Optional<String> x) {
        List<Hint> hints = new ArrayList<>();
        enter.ifPresent(label -> hints.add(new Hint("enter", label)));
        hints.add(new Hint("↑↓", "scroll"));
        x.ifPresent(label -> hints.add(new Hint("x", label)));
        hints.add(new Hint("o", "browser"));
        hints.add(new Hint("esc", "back"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** A popup of rows where Enter proposes the one under the cursor: the U choice, the push target. */
    public static final List<Hint> CHOICE_HINTS = List.of(
            new Hint("enter", "choose"), new Hint("↑↓", "move"), new Hint("esc", "close"), new Hint("q", "quit"));

    /** The push target of a tag, which goes back to the tags. */
    public static final List<Hint> PUSH_TARGET_BACK_HINTS = List.of(
            new Hint("enter", "choose"), new Hint("↑↓", "move"), new Hint("esc", "back"), new Hint("q", "quit"));

    /** The diff of a stash. */
    public static final List<Hint> STASH_DIFF_HINTS =
            List.of(new Hint("↑↓", "line"), new Hint("←→", "file"), new Hint("esc", "back"), new Hint("q", "quit"));

    /** A line typed in a popup: {@code tab} says what Tab does there. */
    public static List<Hint> inputHints(String tab) {
        return List.of(new Hint("enter", "propose"), new Hint("tab", tab), new Hint("esc", "stop typing"));
    }

    /** A line typed alone in a popup, where Tab has nothing to do. */
    public static List<Hint> inputHints() {
        return List.of(new Hint("enter", "propose"), new Hint("esc", "stop typing"));
    }

    /** The stashes: the row that stashes the changes, or a stash. */
    public static List<Hint> stashHints(boolean onNew, boolean onStash) {
        List<Hint> hints = new ArrayList<>();
        if (onNew) {
            hints.add(new Hint("enter", "stash"));
        }
        if (onStash) {
            hints.add(new Hint("enter", "diff"));
            hints.add(new Hint("a", "apply"));
            hints.add(new Hint("p", "pop"));
            hints.add(new Hint("del", "drop"));
        }
        hints.add(new Hint("↑↓", "move"));
        hints.add(new Hint("esc", "close"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The remotes: a remote, or a suggestion to add one. */
    public static List<Hint> remoteHints(boolean onRemote, boolean onSuggestion, boolean blocked) {
        List<Hint> hints = new ArrayList<>();
        if (onSuggestion) {
            hints.add(new Hint("enter", "add"));
        }
        hints.add(new Hint("a", "add"));
        if (onRemote) {
            hints.add(new Hint("e", "rename"));
            hints.add(new Hint("x", blocked ? "unblock" : "block"));
            hints.add(new Hint("del", "remove"));
            hints.add(new Hint("o", "GitHub"));
            hints.add(new Hint("y", "copy"));
        }
        hints.add(new Hint("esc", "close"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The worktrees. {@code opens} is whether Enter opens one, which it does on the overview only. */
    public static List<Hint> worktreeHints(boolean onWorktree, boolean prunable, int marked, boolean opens) {
        List<Hint> hints = new ArrayList<>();
        if (onWorktree) {
            if (opens) {
                hints.add(new Hint("enter", "open"));
            }
            hints.add(new Hint("space", "mark"));
        }
        // The count of the marked worktrees is what Delete removes: it stays in a narrow bar
        if (marked > 0) {
            hints.add(new Hint("del", "remove " + marked));
        } else if (onWorktree) {
            hints.add(new Hint("del", "remove"));
        }
        if (onWorktree) {
            hints.add(new Hint("ctrl+a", "mark all"));
        }
        hints.add(new Hint("a", "add"));
        if (prunable) {
            hints.add(new Hint("P", "prune"));
        }
        if (onWorktree) {
            hints.add(new Hint("y", "copy path"));
        }
        hints.add(new Hint("esc", "close"));
        hints.add(new Hint("q", "quit"));
        return List.copyOf(hints);
    }

    /** The watch popup while GitHub is asked how the user watches the repository. */
    public static final List<Hint> WATCH_LOADING_HINTS = List.of(new Hint("esc", "close"), new Hint("q", "quit"));

    public static final List<Hint> CONFIRM_HINTS =
            List.of(new Hint("enter", "confirm"), new Hint("esc", "cancel"), new Hint("q", "quit"));

    /**
     * The confirm bar of a proposed close that names an issue: x switches the reason, so the hint names the other one.
     * Any other proposal gets {@link #CONFIRM_HINTS}.
     */
    public static List<Hint> confirmHints(PullOperation proposed, boolean issues) {
        if (!proposed.closes() || !issues) {
            return CONFIRM_HINTS;
        }
        return List.of(
                new Hint("enter", "confirm"),
                new Hint("x", proposed == PullOperation.CLOSE ? "not planned" : "completed"),
                new Hint("esc", "cancel"),
                new Hint("q", "quit"));
    }

    /** The confirm bar of a removal with a Write task: space ticks its worktree, to remove it too. */
    public static List<Hint> removalHints(boolean offered) {
        if (!offered) {
            return CONFIRM_HINTS;
        }
        return List.of(
                new Hint("enter", "confirm"),
                new Hint("space", "tick"),
                new Hint("esc", "cancel"),
                new Hint("q", "quit"));
    }

    /** A group of the help popup's shortcuts, under a heading. */
    public record HelpSection(String title, List<Hint> hints) {

        public HelpSection {
            hints = List.copyOf(hints);
        }
    }

    /** Every shortcut, grouped the way the help popup shows them. */
    public static final List<HelpSection> SECTIONS = List.of(
            new HelpSection(
                    "Move around",
                    List.of(
                            new Hint("↑ ↓ j k J K", "Move; J links, K relationships, S [ ] stack"),
                            new Hint("PgUp PgDn", "Page, or dashboard tile; Home End: first, last"),
                            new Hint("← →", "Fold or unfold a group or folder"),
                            new Hint("/ n N", "In a text: find; next, previous match"),
                            new Hint("tab", "Next tab (agents too); shift+tab goes back"),
                            new Hint("1 to 6", "Overview … releases; discussions, if enabled"),
                            new Hint("d N F ; p", "Dashboard, inbox, feed, agents, repositories"),
                            new Hint("esc", "Close, or leave a repository (back home)"),
                            new Hint("? q", "Help; quit after a question (ctrl+c: at once)"),
                            new Hint("!", "Doctor: token, scopes, rate limits and tools"),
                            new Hint(": ; n a", "Ask in a clone; agents (n asks); diff thread"),
                            new Hint("tab ctrl+o", "Agent popup: read/write (Herdr); model"),
                            new Hint("v l", "Write agent: diff, commits of its worktree"))),
            new HelpSection(
                    "Open and change",
                    List.of(
                            new Hint("enter", "Open, read, toggle a folder, or confirm"),
                            new Hint("o O ] l T", "GitHub, copy, a link, history, tags"),
                            new Hint("L", "Overview: the repository's topics"),
                            new Hint(",", "Overview: settings (description, merging)"),
                            new Hint("$", "Security alerts; x dismisses, O copies link"),
                            new Hint("y", "Copy a commit's hash or an alert's id"),
                            new Hint("i", "Overview: git details; assign yourself"),
                            new Hint("I", "Overview: commits over time, top committers"),
                            new Hint("u U b w P", "Pull; default branch; branch, reset, push"),
                            new Hint("z E Y", "Stashes, remotes, worktrees and their agents"),
                            new Hint("J @", "Profile: J in repos, Tab in scope, @ author"),
                            new Hint("c", "Comment; scope, clone, closed; Search: code"),
                            new Hint("r R H +", "Refresh; reply, manage, react; README"),
                            new Hint("s f F", "Sync fork or check out a PR; upstream; a fork"),
                            new Hint("n x", "Fork, new issue or PR; delete forks or clones"),
                            new Hint("a v", "List: archive, or change visibility"))),
            new HelpSection(
                    "Lists",
                    List.of(
                            new Hint("/ S h K", "Filter, sort, show idle items; K stacks"),
                            new Hint("space C", "Mark for a bulk change or a commit; commit"))),
            new HelpSection(
                    "Files",
                    List.of(
                            new Hint("/ g", "Overview: find a file; search the code"),
                            new Hint("-", "Overview: close every folder of the tree"),
                            new Hint("enter", "Diff of a clone: show the file at the line"))),
            new HelpSection(
                    "Pull requests and issues",
                    List.of(
                            new Hint("a w m x t", "Approve, review, merge, close, draft; workflow"),
                            new Hint("i u I", "Assign or unassign yourself, or pick assignees"),
                            new Hint("z W", "Lock or unlock the conversation; subscribe"),
                            new Hint("Y", "Remove the pull request's worktree"),
                            new Hint("b", "Update a PR's branch; an issue: create one"),
                            new Hint("v e l g C b B", "Diff, title, labels, Copilot, checks; B base"))),
            new HelpSection(
                    "Discussions",
                    List.of(
                            new Hint("enter J", "Open from notifications or feed, list links"),
                            new Hint("n c R a H e", "Start, comment, reply, answer, manage, edit"),
                            new Hint("x w l z", "Close or reopen, move, label, lock or unlock"),
                            new Hint("+ u W", "React, toggle an upvote, change subscription"))),
            new HelpSection(
                    "Inbox and feed",
                    List.of(
                            new Hint("e I M W *", "Inbox: done, read, unsubscribe; watch, star"),
                            new Hint("ctrl+a", "Inbox, Search: mark or unmark every row"),
                            new Hint("c A", "Feed: choose a source; overview: its feed"))));

    /** The number of shortcuts in {@code sections}. */
    public static int hintCount(List<HelpSection> sections) {
        return sections.stream().mapToInt(section -> section.hints().size()).sum();
    }

    /** The rows the help popup lists {@code sections} on: each heading, then each shortcut. */
    public static int helpRows(List<HelpSection> sections) {
        return hintCount(sections) + sections.size();
    }

    /**
     * The sections with the shortcuts that hold every word of {@code keyword} in their key or description, case
     * ignored. A section left with no shortcut goes; an empty keyword keeps them all.
     */
    public static List<HelpSection> matching(String keyword) {
        List<String> words = Arrays.stream(
                        keyword.toLowerCase(Locale.ROOT).trim().split("\\s+"))
                .filter(word -> !word.isEmpty())
                .toList();
        List<HelpSection> matching = new ArrayList<>();
        for (HelpSection section : SECTIONS) {
            List<Hint> hints = section.hints().stream()
                    .filter(hint -> {
                        String text = (hint.key() + " " + hint.label()).toLowerCase(Locale.ROOT);
                        return words.stream().allMatch(text::contains);
                    })
                    .toList();
            if (!hints.isEmpty()) {
                matching.add(new HelpSection(section.title(), hints));
            }
        }
        return List.copyOf(matching);
    }

    private KeyMap() {}

    public static Action actionFor(KeyEvent event, Mode mode) {
        if (event.isCtrlC()) {
            return Command.EXIT;
        }
        if (event.isKey(KeyCode.ESCAPE)) {
            return Command.CLOSE_OVERLAY;
        }
        if (event.isKey(KeyCode.ENTER)) {
            return Command.OPEN;
        }
        // Matched by key, not by TamboUI's focus bindings: GhLunaApp unbinds those so Tab reaches us at all
        if (event.isKey(KeyCode.TAB)) {
            // While a filter is typed, Tab completes a qualifier; the login field keeps it from leaving
            if (mode == Mode.FILTER && !event.hasShift()) {
                return Command.COMPLETE;
            }
            // In an editor, Tab moves between its fields: the new issue editor has a title and a description
            if (mode == Mode.EDIT || mode == Mode.AGENT_EDIT) {
                return event.hasShift() ? Command.PREVIOUS_TAB : Command.NEXT_TAB;
            }
            // In a popup that takes a typed confirmation, Tab includes or leaves out the forks with open pull requests
            if (mode == Mode.CONTEXT && !event.hasShift()) {
                return Command.COMPLETE;
            }
            if (mode != Mode.BROWSE) {
                return Command.NONE;
            }
            return event.hasShift() ? Command.PREVIOUS_TAB : Command.NEXT_TAB;
        }
        if (event.isKey(KeyCode.UP)) {
            return Command.MOVE_UP;
        }
        if (event.isKey(KeyCode.DOWN)) {
            return Command.MOVE_DOWN;
        }
        if (event.isKey(KeyCode.LEFT)) {
            return Command.FOLD;
        }
        if (event.isKey(KeyCode.RIGHT)) {
            return Command.UNFOLD;
        }
        if (mode == Mode.CONTEXT) {
            if (event.isKey(KeyCode.DELETE)) {
                return Command.DELETE;
            }
            return textKey(event, true);
        }
        if (mode == Mode.FILTER) {
            return textKey(event, false);
        }
        if (mode == Mode.EDIT || mode == Mode.AGENT_EDIT) {
            if (event.hasCtrl() && event.isCharIgnoreCase('s')) {
                return Command.SAVE;
            }
            if (mode == Mode.EDIT && event.hasCtrl() && event.isCharIgnoreCase('p')) {
                return Command.PREVIEW;
            }
            if (mode == Mode.EDIT && event.hasCtrl() && event.isCharIgnoreCase('r')) {
                return Command.SAVED_REPLIES;
            }
            if (mode == Mode.AGENT_EDIT && event.hasCtrl() && event.isCharIgnoreCase('o')) {
                return Command.AGENT_MODEL;
            }
            if (event.isKey(KeyCode.PAGE_UP)) {
                return Command.PAGE_UP;
            }
            if (event.isKey(KeyCode.PAGE_DOWN)) {
                return Command.PAGE_DOWN;
            }
            if (event.isKey(KeyCode.HOME)) {
                return Command.HOME;
            }
            if (event.isKey(KeyCode.END)) {
                return Command.END;
            }
            if (event.isKey(KeyCode.DELETE)) {
                return Command.DELETE;
            }
            return textKey(event, true);
        }
        if (event.isKey(KeyCode.PAGE_UP)) {
            return Command.PAGE_UP;
        }
        if (event.isKey(KeyCode.PAGE_DOWN)) {
            return Command.PAGE_DOWN;
        }
        if (event.isKey(KeyCode.HOME)) {
            return Command.HOME;
        }
        if (event.isKey(KeyCode.END)) {
            return Command.END;
        }
        // The relationships popup removes the row under the cursor with it, and a commit's diff the comment under it
        if (event.isKey(KeyCode.DELETE)) {
            return Command.DELETE;
        }
        // Ctrl+A marks every row that can be marked: the branch picker, the inbox, the search and others; the rest
        // ignore it
        if (event.hasCtrl() && !event.hasAlt() && event.isCharIgnoreCase('a')) {
            return Command.MARK_ALL;
        }
        if (event.hasCtrl() || event.hasAlt()) {
            return Command.NONE;
        }
        if (event.isChar('q')) {
            return Command.QUIT;
        }
        // Q asks for reviewers on a pull request; the model quits with it everywhere else, as q does
        if (event.isChar('Q')) {
            return Command.REVIEWERS;
        }
        if (event.isChar('r')) {
            return Command.REFRESH;
        }
        // R replies on a pull request or an issue, re-runs a job, a run or a check on the actions tab and in their
        // popups, and reads the README on the overview; the model refreshes with it everywhere else
        if (event.isChar('R')) {
            return Command.REPLY;
        }
        if (event.isChar('?')) {
            return Command.TOGGLE_HELP;
        }
        if (event.isChar('!')) {
            return Command.DOCTOR;
        }
        if (event.isChar(':')) {
            return Command.AGENT;
        }
        if (event.isChar(';')) {
            return Command.SHOW_AGENTS;
        }
        if (event.isChar('$')) {
            return Command.SECURITY;
        }
        if (event.isChar(',')) {
            return Command.SETTINGS;
        }
        if (event.isChar('p')) {
            return Command.SHOW_PICKER;
        }
        // P pushes the clone on the overview; the model shows the repository list with it everywhere else
        if (event.isChar('P')) {
            return Command.PUSH;
        }
        if (event.isChar('d') || event.isChar('D')) {
            return Command.SHOW_DASHBOARD;
        }
        if (event.isChar('1')) {
            return Command.TAB_OVERVIEW;
        }
        if (event.isChar('2')) {
            return Command.TAB_PULLS;
        }
        if (event.isChar('3')) {
            return Command.TAB_ISSUES;
        }
        if (event.isChar('4')) {
            return Command.TAB_ACTIONS;
        }
        if (event.isChar('5')) {
            return Command.TAB_RELEASES;
        }
        if (event.isChar('6')) {
            return Command.TAB_DISCUSSIONS;
        }
        if (event.isChar('/')) {
            return Command.START_FILTER;
        }
        // u pulls the branch checked out on the overview, and unassigns on a pull request or the dashboard: the model
        // tells them apart. U switches to the default branch or updates it on the overview, and unassigns elsewhere
        if (event.isChar('u')) {
            return Command.UPDATE;
        }
        if (event.isChar('U')) {
            return Command.UPDATE_DEFAULT;
        }
        if (event.isChar('s')) {
            return Command.SYNC_FORK;
        }
        if (event.isChar('S')) {
            return Command.SORT;
        }
        if (event.isChar('a')) {
            return Command.APPROVE;
        }
        // A withdraws a review, and shows a repository's activity on its overview: the model tells them apart
        if (event.isChar('A')) {
            return Command.WITHDRAW_REVIEW;
        }
        if (event.isChar('m') || event.isChar('M')) {
            return Command.MERGE;
        }
        if (event.isChar('c')) {
            return Command.CHANGE_SCOPE;
        }
        if (event.isChar('C')) {
            return Command.CHECKS;
        }
        if (event.isChar(' ')) {
            return Command.MARK;
        }
        if (event.isChar('o')) {
            return Command.OPEN_BROWSER;
        }
        if (event.isChar('O')) {
            return Command.COPY_LINK;
        }
        if (event.isChar('y')) {
            return Command.COPY_SHA;
        }
        if (event.isChar('x') || event.isChar('X')) {
            return Command.CLOSE;
        }
        // w resets the clone on the overview, and picks a workflow on the actions tab: the model tells them apart
        if (event.isChar('w')) {
            return Command.RESET;
        }
        // W subscribes to a pull request or an issue, and watches the repository elsewhere in it
        if (event.isChar('W')) {
            return Command.WATCH;
        }
        if (event.isChar('*')) {
            return Command.STAR;
        }
        if (event.isChar('i')) {
            return Command.ASSIGN;
        }
        if (event.isChar('I')) {
            return Command.ASSIGNEES;
        }
        if (event.isChar('f')) {
            return Command.UPSTREAM;
        }
        // F lists the forks of a repository, and shows the feed on the dashboard and the inbox
        if (event.isChar('F')) {
            return Command.FORKS;
        }
        if (event.isChar('n')) {
            return Command.FORK;
        }
        if (event.isChar('N')) {
            return Command.SHOW_INBOX;
        }
        if (event.isChar('h')) {
            return Command.TOGGLE_STALE;
        }
        // H manages a comment on a pull request or an issue; the model shows or hides stale items with it elsewhere
        if (event.isChar('H')) {
            return Command.MODERATE;
        }
        if (event.isChar('+')) {
            return Command.REACT;
        }
        if (event.isChar('z') || event.isChar('Z')) {
            return Command.LOCK;
        }
        if (event.isChar('g') || event.isChar('G')) {
            return Command.COPILOT;
        }
        if (event.isChar('-')) {
            return Command.COLLAPSE_ALL;
        }
        if (event.isChar('t')) {
            return Command.DRAFT;
        }
        // T lists the tags on the overview and in the commit history; the model treats it as t elsewhere
        if (event.isChar('T')) {
            return Command.TAGS;
        }
        if (event.isChar('e')) {
            return Command.EDIT_TITLE;
        }
        // E lists the remotes on the overview of a clone; the model treats it as e everywhere else
        if (event.isChar('E')) {
            return Command.REMOTES;
        }
        if (event.isChar('Y')) {
            return Command.WORKTREES;
        }
        // l lists the commits of the default branch on the overview; the model edits labels with it elsewhere
        if (event.isChar('l')) {
            return Command.HISTORY;
        }
        // L edits the topics on the overview, and the labels elsewhere: the model tells them apart
        if (event.isChar('L')) {
            return Command.EDIT_LABELS;
        }
        if (event.isChar('v')) {
            return Command.VIEW_DIFF;
        }
        if (event.isChar('b')) {
            return Command.BRANCHES;
        }
        // B is u on the overview, and changes the base of a pull request
        if (event.isChar('B')) {
            return Command.PULL_BRANCH;
        }
        if (event.isChar('j')) {
            return Command.MOVE_DOWN;
        }
        if (event.isChar('J')) {
            return Command.LINKED;
        }
        if (event.isChar('@')) {
            return Command.AUTHOR;
        }
        if (event.isChar('K')) {
            return Command.RELATIONS;
        }
        if (event.isChar('k')) {
            return Command.MOVE_UP;
        }
        // ] and [ choose the links of a text: Tab already switches between parts on most screens
        if (event.isChar(']')) {
            return Command.NEXT_LINK;
        }
        if (event.isChar('[')) {
            return Command.PREVIOUS_LINK;
        }
        return Command.NONE;
    }

    /** Backspace deletes; printable characters are typed; other keys are ignored. */
    private static Action textKey(KeyEvent event, boolean dialog) {
        if (event.isKey(KeyCode.BACKSPACE)) {
            return Command.BACKSPACE;
        }
        // Delete is no text: the branch picker deletes the branch under the cursor with it
        if (!dialog && event.isKey(KeyCode.DELETE)) {
            return Command.DELETE;
        }
        // The filter list can still be paged while typing; the dialog has no list to page
        if (!dialog && event.isKey(KeyCode.PAGE_UP)) {
            return Command.PAGE_UP;
        }
        if (!dialog && event.isKey(KeyCode.PAGE_DOWN)) {
            return Command.PAGE_DOWN;
        }
        if (!dialog && event.isKey(KeyCode.HOME)) {
            return Command.HOME;
        }
        if (!dialog && event.isKey(KeyCode.END)) {
            return Command.END;
        }
        // Letters are the keyword: the branch picker marks every branch shown with Ctrl+A
        if (!dialog && event.hasCtrl() && event.isCharIgnoreCase('a')) {
            return Command.MARK_ALL;
        }
        // The terminal's paste key is Ctrl+Shift+V on most of Linux: Ctrl+V reads the clipboard itself
        if (event.hasCtrl() && !event.hasAlt() && event.isCharIgnoreCase('v')) {
            return Command.PASTE;
        }
        if (event.hasCtrl() || event.hasAlt()) {
            return Command.NONE;
        }
        int codePoint = event.keyCodePoint();
        return isPrintable(codePoint) ? new Action.Type(codePoint) : Command.NONE;
    }

    static boolean isPrintable(int codePoint) {
        return codePoint >= 0x20
                && codePoint != 0x7f
                && Character.isDefined(codePoint)
                && !Character.isISOControl(codePoint);
    }

    static List<Hint> discussionHints(DiscussionScreen screen) {
        if (screen.edit().running() != 0) return List.of();
        if (screen.edit().proposed().isPresent()) return CONFIRM_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Compose compose)
            return compose.previewing() ? PREVIEW_HINTS : COMMENT_COMPOSE_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Title) return TITLE_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Lock) return LOCK_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Labels) return LABEL_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Body) return BODY_HINTS;
        if (screen.popup().orElse(null) instanceof PullPopup.Moderate) return MODERATE_HINTS;
        if (screen.edit().picker().isPresent()) return REACT_HINTS;
        List<Hint> hints = new ArrayList<>(DISCUSSION_HINTS);
        List<Hint> changes = new ArrayList<>();
        screen.answerTarget().ifPresent(entry -> changes.add(new Hint("a", entry.answer() ? "unmark" : "answer")));
        if (screen.moderation().isPresent()) changes.add(new Hint("H", "manage"));
        screen.actionable().ifPresent(entry -> {
            changes.add(new Hint("R", "reply"));
            if (entry.permissions().react()) changes.add(new Hint("+", "react"));
            if (entry.upvoted() || entry.permissions().upvote())
                changes.add(new Hint("u", entry.upvoted() ? "remove upvote" : "upvote"));
        });
        if (!screen.loading() && screen.conversation().isPresent()) changes.add(new Hint("c", "comment"));
        screen.watch()
                .ifPresent(watch -> changes.add(
                        new Hint("W", watch.state() == Subscription.SUBSCRIBED ? "subscribe" : "unsubscribe")));
        screen.manageable().ifPresent(row -> {
            if (row.canToggle()) changes.add(new Hint("x", row.closed() ? "reopen" : "close"));
            if (row.access().update()) {
                changes.add(new Hint("e", "title"));
                changes.add(new Hint("w", "category"));
            }
            if (row.access().label()) changes.add(new Hint("l", "labels"));
            changes.add(new Hint("z", row.locked() ? "unlock" : "lock"));
        });
        hints.addAll(2, changes);
        return withAuthor(
                hints,
                screen.selected()
                        .filter(entry -> ProfileModel.profiled(entry.comment().author()))
                        .isPresent());
    }
}
