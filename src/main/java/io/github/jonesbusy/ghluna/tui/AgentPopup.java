package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.git.TaskWork;
import io.github.jonesbusy.ghluna.github.CloudSession;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.github.CopilotTarget;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * The agent popup, over any screen, one step at a time: the agents are looked for and the folder checked, the folder
 * is trusted, the agent chosen when several are installed, the question typed, then the run shows. Esc
 * closes it, or goes back from the question to the agents, and a run goes on behind it.
 */
public sealed interface AgentPopup {
    /**
     * What a Write task did in its worktree: the diff of all of it, or its commits and over them the diff of one.
     *
     * @param back the conversation it was opened from, which Esc goes back to; empty from a list of agents
     * @param title what the task is
     * @param folder its worktree
     * @param diff its request id is the read of the work, which {@code commits} waits for as well
     * @param read what git answered last, empty until it does
     * @param onCommits whether the commits show rather than the diff
     */
    record Work(
            Optional<Showing> back,
            String title,
            Path folder,
            PullPopup.Diff diff,
            PullPopup.Commits commits,
            Optional<TaskWork> read,
            boolean onCommits,
            TextSearch search)
            implements AgentPopup {

        static Work loading(long requestId, Optional<Showing> back, String title, Path folder, boolean onCommits) {
            return new Work(
                    back,
                    title,
                    folder,
                    PullPopup.Diff.loading(requestId),
                    // No checks are read for a commit GitHub may not have: no request has that id
                    PullPopup.Commits.loading(requestId, 0),
                    Optional.empty(),
                    onCommits,
                    TextSearch.NONE);
        }

        /** The same work read again: it stays on screen until the answer replaces it. */
        Work rereading(long requestId) {
            return with(diff.rereading(requestId));
        }

        /** The work read, with the cursor of the commits on the commit it was on. */
        Work answered(TaskWork work, PullPopup.Diff files) {
            List<Commit> found = work.commits().commits();
            int at = commits.chosen()
                    .map(commit -> found.stream().map(Commit::sha).toList().indexOf(commit.sha()))
                    .orElse(0);
            PullPopup.Commits listed = commits.withCommits(found);
            return new Work(
                    back,
                    title,
                    folder,
                    files,
                    listed.moved(Math.max(0, at) - listed.cursor()),
                    Optional.of(work),
                    onCommits,
                    search);
        }

        Work failed(String message) {
            return new Work(
                    back,
                    title,
                    folder,
                    diff.withFailure(message),
                    commits.withFailure(message),
                    read,
                    onCommits,
                    search);
        }

        Work with(PullPopup.Diff value) {
            return new Work(back, title, folder, value, commits, read, onCommits, search);
        }

        Work with(PullPopup.Commits value) {
            return new Work(back, title, folder, diff, value, read, onCommits, search);
        }

        Work with(TextSearch value) {
            return new Work(back, title, folder, diff, commits, read, onCommits, value);
        }

        Optional<PullPopup.Diff> shownDiff() {
            return onCommits ? commits.diff() : Optional.of(diff);
        }

        Work showing(boolean commitsShown) {
            return new Work(back, title, folder, diff, commits, read, commitsShown, search);
        }
    }

    /**
     * Where an agent works on an issue.
     *
     * @param cloud whether the cursor is on Copilot cloud, the only choice until {@code place} is a clone
     */
    record Destination(RepoRef repo, int number, Place place, boolean cloud) implements AgentPopup {

        /** The clone a local agent would work in. */
        sealed interface Place {

            /** The repository of the issue is cloned. */
            record Here() implements Place {}

            /** It is not, but {@code repo}, the user's fork of it, is. */
            record Fork(RepoRef repo, Path folder) implements Place {}

            /** @param forks the user's forks once GitHub gave them, while the scan for clones still runs */
            record Looking(long requestId, Optional<List<RepoRef>> forks) implements Place {}

            record Missing(String why) implements Place {}
        }

        /** Whether a local agent can be chosen. */
        boolean local() {
            return place instanceof Place.Here || place instanceof Place.Fork;
        }

        Destination in(Place found) {
            return new Destination(repo, number, found, cloud);
        }

        Destination toggled() {
            return new Destination(repo, number, place, !cloud);
        }
    }

    /** @param instructions those of an assignment that failed, empty at first */
    record Checking(RepoRef repo, int number, String instructions, long requestId) implements AgentPopup {}

    record Assignment(RepoRef repo, int number, CopilotTarget target, TextEdit edit, boolean proposed)
            implements AgentPopup {
        Assignment editing(TextEdit value) {
            return new Assignment(repo, number, target, value, false);
        }
    }

    record Assigned(String message) implements AgentPopup {}

    record Assigning(RepoRef repo, int number, String instructions, long requestId) implements AgentPopup {}

    /** An assignment GitHub refused or did not confirm: Enter checks the issue again with the same instructions. */
    record Unassigned(RepoRef repo, int number, String instructions, String message) implements AgentPopup {}

    /**
     * The clone a new question is about, asked on the agents screen. The scan may still add some.
     *
     * @param scanned whether the scan for clones is over
     */
    record Picking(List<Choice> choices, int cursor, boolean scanned) implements AgentPopup {

        record Choice(RepoRef repo, Path folder) {}

        public Picking {
            choices = choices.stream()
                    .distinct()
                    .sorted(Comparator.comparing(
                                    (Choice choice) -> choice.repo().fullName().toLowerCase(Locale.ROOT))
                            .thenComparing(Choice::folder))
                    .toList();
            cursor = Clamp.index(cursor, choices.size());
        }

        /** The cursor on {@code selected}, or on the first one. */
        static Picking of(List<Choice> choices, Optional<Choice> selected, boolean scanned) {
            Picking sorted = new Picking(choices, 0, scanned);
            return new Picking(choices, selected.map(sorted.choices()::indexOf).orElse(0), scanned);
        }

        Optional<Choice> selected() {
            return choices.isEmpty() ? Optional.empty() : Optional.of(choices.get(cursor));
        }

        Picking moved(int delta) {
            return new Picking(choices, cursor + delta, scanned);
        }
    }

    /**
     * Copilot's work on GitHub under the cursor of the agents screen, in full.
     *
     * @param requestId the read of its sessions, or 0 for a review, which has none
     * @param sessions empty until GitHub gave them
     * @param chosen the id of the session under the cursor; empty for the newest, whichever it is
     */
    record Cloud(
            long rowId,
            long requestId,
            Optional<List<CloudSession>> sessions,
            Optional<String> failure,
            Optional<String> chosen)
            implements AgentPopup {

        /** The sessions as they are listed, the newest first. */
        List<CloudSession> newestFirst() {
            return sessions.orElse(List.of()).reversed();
        }

        int cursor() {
            List<CloudSession> listed = newestFirst();
            for (int at = 0; at < listed.size(); at++) {
                if (chosen.equals(Optional.of(listed.get(at).id()))) {
                    return at;
                }
            }
            return 0;
        }

        Optional<CloudSession> selected() {
            List<CloudSession> listed = newestFirst();
            return listed.isEmpty() ? Optional.empty() : Optional.of(listed.get(cursor()));
        }

        Cloud moved(int delta) {
            List<CloudSession> listed = newestFirst();
            if (listed.isEmpty()) {
                return this;
            }
            int next = Clamp.index(cursor() + delta, listed.size());
            return new Cloud(
                    rowId,
                    requestId,
                    sessions,
                    failure,
                    next == 0 ? Optional.empty() : Optional.of(listed.get(next).id()));
        }
    }

    /**
     * What one session of a task writes, followed by GitHub CLI on this machine: closing it changes nothing on GitHub.
     *
     * @param details the popup Esc goes back to
     * @param requestId the follower whose lines count
     * @param lines the last lines, as shown
     * @param latest the last lines received: they wait here while the user reads further up
     * @param scroll the first row shown when {@code following} is off
     * @param running whether the follower goes on
     * @param failure why it could not read them, or stopped
     */
    record CloudLog(
            Cloud details,
            CloudSession session,
            long requestId,
            List<LogText.Line> lines,
            List<LogText.Line> latest,
            int scroll,
            boolean following,
            boolean running,
            Optional<String> failure)
            implements AgentPopup {

        static CloudLog of(Cloud details, CloudSession session, long requestId) {
            return new CloudLog(details, session, requestId, List.of(), List.of(), 0, true, true, Optional.empty());
        }

        CloudLog received(List<String> text) {
            List<LogText.Line> next = text.stream()
                    .map(line -> new LogText.Line(line, LogText.Kind.TEXT))
                    .toList();
            return new CloudLog(
                    details, session, requestId, following ? next : lines, next, scroll, following, running, failure);
        }

        CloudLog ended(Optional<String> why) {
            return new CloudLog(details, session, requestId, lines, latest, scroll, following, false, why);
        }

        CloudLog scrolled(int row, boolean follow) {
            return new CloudLog(
                    details,
                    session,
                    requestId,
                    follow ? latest : lines,
                    latest,
                    Math.max(0, row),
                    follow,
                    running,
                    failure);
        }
    }

    /**
     * The agents are looked for and the clone checked, off the screen's thread.
     *
     * @param follows the run a follow-up continues, here and in the steps after; empty for a new question
     * @param context what Write would be about, such as {@code PR #12} or {@code failed job test}, or nothing for the repository; empty where only
     *     a question can be asked
     */
    record Looking(long requestId, RepoRef repo, Path folder, Optional<Long> follows, Optional<String> context)
            implements AgentPopup {}

    /**
     * Nothing can be asked here, and why: no backend, no agent, no clone, or a folder git may not run in.
     *
     * @param follows the run whose conversation Esc goes back to; empty for a new question, which closes
     */
    record Refused(String message, Optional<Long> follows) implements AgentPopup {

        Refused(String message) {
            this(message, Optional.empty());
        }
    }

    /**
     * Whether coding agents may run in the clone: asked before the first question, and again when a file that can make
     * one run something changed.
     *
     * @param seen what the user is shown, which is what gets trusted
     * @param installed the agents found, for the editor that follows
     * @param saving whether Enter was pressed and the answer is being kept
     * @param tabs whether the conversation runs in a tab of Herdr
     * @param context as in {@link Looking}
     * @param resume what was refused until the folder is trusted; empty before a question
     */
    record Trusting(
            long requestId,
            RepoRef repo,
            AgentTrust.Inspection seen,
            List<AgentKind> installed,
            Optional<Long> follows,
            boolean saving,
            boolean tabs,
            Optional<String> context,
            Optional<Resume> resume)
            implements AgentPopup {

        public Trusting {
            installed = List.copyOf(installed);
        }

        Trusting asSaving() {
            return new Trusting(requestId, repo, seen, installed, follows, true, tabs, context, resume);
        }
    }

    /**
     * Whether git may run in the folder, whose own configuration or hooks can run a program: no agent runs where git may
     * not. Whether agents may run there is asked next, on its own.
     *
     * @param message what was found
     */
    record TrustingGit(
            long requestId, Path folder, String message, Optional<Long> follows, boolean saving, Resume resume)
            implements AgentPopup {

        TrustingGit asSaving() {
            return new TrustingGit(requestId, folder, message, follows, true, resume);
        }
    }

    /**
     * What goes on once a folder is trusted.
     *
     * @param back the popup that was open, or none on the agents screen
     * @param again what was refused, to run again
     * @param refusal why it did not run, said when the user does not trust the folder
     */
    record Resume(Optional<AgentPopup> back, AppModel.Effect again, String refusal) {}

    /** What a question is about, and in Herdr what it may become: Write works in a worktree of its own. */
    record Delegation(boolean write, String context) {

        /**
         * The mode a popup opens in: Write on an issue, which is usually handed over, and Read-only anywhere else.
         *
         * @param tabs whether Write is there at all: it needs a tab of Herdr
         */
        static Delegation of(String context, boolean tabs) {
            return new Delegation(tabs && IssueBrief.about(context), context);
        }
    }

    /**
     * Which agent answers, asked before the question when several are installed. Esc on the question comes back here.
     *
     * @param editor the question to go on with, on the agent chosen; what was typed in it is kept
     * @param discarding whether Esc was pressed once with a question typed: once more drops it
     */
    record Choosing(Asking editor, int cursor, boolean discarding) implements AgentPopup {

        public Choosing {
            cursor = Math.min(Math.max(cursor, 0), editor.installed().size() - 1);
        }

        /** The cursor on the agent {@code editor} is on. */
        static Choosing of(Asking editor) {
            return new Choosing(editor, editor.installed().indexOf(editor.kind()), false);
        }

        List<AgentKind> choices() {
            return editor.installed();
        }

        Choosing moved(int delta) {
            return new Choosing(editor, cursor + delta, false);
        }

        Choosing askingToDiscard() {
            return new Choosing(editor, cursor, true);
        }

        /** The question, on the agent under the cursor. */
        Asking chosen() {
            return editor.withKind(choices().get(cursor));
        }
    }

    /**
     * The question being typed: Ctrl+S sends it, Tab switches between Read-only and Write in Herdr.
     *
     * @param installed the agents found, at least one. A follow-up has its own agent alone
     * @param note why Ctrl+S did not send, or that the trust could not be kept
     * @param discarding whether Esc was pressed once on a question typed: once more drops it
     * @param tabs whether there are tabs of Herdr. Whether this one runs in one is for {@link #inTab}
     */
    record Asking(
            RepoRef repo,
            Path folder,
            List<AgentKind> installed,
            AgentKind kind,
            Optional<Long> follows,
            TextEdit edit,
            boolean discarding,
            Optional<String> note,
            boolean tabs,
            Optional<Delegation> delegation)
            implements AgentPopup {

        public Asking {
            installed = List.copyOf(installed);
            if (installed.isEmpty()) {
                throw new IllegalArgumentException("No agent to ask");
            }
        }

        static Asking of(
                RepoRef repo,
                Path folder,
                List<AgentKind> installed,
                AgentKind kind,
                Optional<Long> follows,
                Optional<String> note,
                boolean tabs) {
            return new Asking(
                    repo, folder, installed, kind, follows, TextEdit.of(""), false, note, tabs, Optional.empty());
        }

        Asking delegate(Delegation plan) {
            return new Asking(repo, folder, installed, kind, follows, edit, false, note, tabs, Optional.of(plan));
        }

        /** Whether Tab switches the mode: a follow-up keeps the one its conversation began with, a thread is read-only. */
        boolean switchable() {
            return kind.supportsWrite() && tabs && delegation.isPresent() && follows.isEmpty() && !onThread();
        }

        /** Whether this is about an issue, rather than replies in a conversation that began on one. */
        boolean onIssue() {
            return about(IssueBrief::about);
        }

        /** Whether this is about a failed job, rather than replies in a conversation that began on one. */
        boolean onJob() {
            return about(JobBrief::about);
        }

        /** Whether this is a read-only question about a pull request, which carries it with its diff. Write does not. */
        boolean sumsUp() {
            return !write() && about(PullBrief::about);
        }

        /** Whether this is about a review thread: always read-only, as Write has no use for a conversation. */
        boolean onThread() {
            return about(ThreadBrief::about);
        }

        private boolean about(Predicate<String> kind) {
            return follows.isEmpty()
                    && delegation.map(Delegation::context).filter(kind).isPresent();
        }

        /** What the agent does in Write or in Read-only, in one word: what Ctrl+S starts. */
        String verb(boolean write) {
            if (follows.isPresent()) {
                return "send";
            }
            if (write) {
                return onJob() ? "fix" : "delegate";
            }
            if (about(PullBrief::about)) {
                return "sum up";
            }
            return onIssue() || onJob() || onThread() ? "explain" : "ask";
        }

        /** What an empty prompt asks for, on an issue, a failed job, a pull request or a review thread. */
        String unwritten() {
            if (sumsUp()) {
                return PullBrief.READ;
            }
            if (onThread()) {
                return ThreadBrief.READ;
            }
            if (onJob()) {
                return write() ? JobBrief.WRITE : JobBrief.READ;
            }
            return write() ? IssueBrief.WRITE : IssueBrief.READ;
        }

        Asking toggleMode() {
            Delegation plan = delegation.orElseThrow();
            return delegate(new Delegation(!plan.write(), plan.context()));
        }

        boolean write() {
            return kind.supportsWrite() && delegation.filter(Delegation::write).isPresent();
        }

        /** Whether it runs in a tab: in Herdr, unless the agent only reads hidden. A follow-up stays where it is. */
        boolean inTab() {
            return tabs && (follows.isPresent() || write() || kind.readsInTab());
        }

        Asking with(TextEdit value) {
            return new Asking(repo, folder, installed, kind, follows, value, false, Optional.empty(), tabs, delegation);
        }

        Asking withNote(String value) {
            return new Asking(
                    repo, folder, installed, kind, follows, edit, false, Optional.of(value), tabs, delegation);
        }

        /** The same text, its note and its warning gone. */
        Asking settled() {
            return with(edit);
        }

        Asking askingToDiscard() {
            return new Asking(repo, folder, installed, kind, follows, edit, true, note, tabs, delegation);
        }

        /** Whether the agent was chosen among several, in {@link Choosing}. */
        boolean several() {
            return installed.size() > 1;
        }

        Asking withKind(AgentKind value) {
            return new Asking(repo, folder, installed, value, follows, edit, false, note, tabs, delegation);
        }
    }

    /**
     * The models of the agent asked, over its question: the default first, then what the agent lists. Letters filter.
     *
     * @param editor the question to go back to
     * @param cursor the row, 0 for the default while nothing is filtered
     */
    record Models(Asking editor, String filter, int cursor) implements AgentPopup {

        /** The cursor on the model chosen for the agent. */
        static Models of(Asking editor, AgentModels models) {
            Models all = new Models(editor, "", 0);
            return all.at(all.rows(models).indexOf(models.chosen(editor.kind())));
        }

        /** The rows shown, empty standing for the default, by every word of the filter in the id or the name. */
        List<Optional<ModelChoice>> rows(AgentModels models) {
            String[] words = filter.toLowerCase(Locale.ROOT).strip().split("\\s+");
            return Stream.concat(
                            Stream.of(Optional.<ModelChoice>empty()),
                            models.of(editor.kind()).stream().map(Optional::of))
                    .filter(row -> {
                        String text = row.map(model -> model.id() + " " + model.name())
                                .orElse(AgentModels.DEFAULT)
                                .toLowerCase(Locale.ROOT);
                        return Arrays.stream(words).allMatch(text::contains);
                    })
                    .toList();
        }

        Models moved(int delta, AgentModels models) {
            return at(Clamp.index(cursor + delta, rows(models).size()));
        }

        /** Another filter: the cursor goes to its first row. */
        Models withFilter(String value) {
            return new Models(editor, value, 0);
        }

        private Models at(int row) {
            return new Models(editor, filter, Math.max(0, row));
        }
    }

    /**
     * A run, as it arrives and once it ended.
     *
     * @param runId the run shown, matched by id
     * @param scroll the first row shown when {@code following} is off
     * @param following whether the view stays on the last rows as the answer grows
     * @param opening whether the conversation opens in the agent's own interface
     * @param note feedback for the current answer
     * @param removal the run as it was when Delete opened the confirmation
     * @param worktree what that confirmation does with the worktree of a Write task
     * @param links the links of the conversation, and the one chosen
     * @param search the text {@code /} finds in the conversation
     */
    record Showing(
            long runId,
            int scroll,
            boolean following,
            Opening opening,
            Optional<String> note,
            Optional<AgentQuestion> removal,
            WorktreeChoice worktree,
            ConversationLinks links,
            TextSearch search)
            implements AgentPopup {

        /** The way to the agent's own interface: asked first, then waited for. */
        enum Opening {
            NO,
            PROPOSED,
            WAITING
        }

        static Showing of(long runId) {
            return new Showing(
                    runId,
                    0,
                    true,
                    Opening.NO,
                    Optional.empty(),
                    Optional.empty(),
                    WorktreeChoice.KEEP,
                    ConversationLinks.NONE,
                    TextSearch.NONE);
        }

        /** A copy to change by name, so no two components can be swapped. */
        private final class Copy {
            long runId = Showing.this.runId;
            int scroll = Showing.this.scroll;
            boolean following = Showing.this.following;
            Opening opening = Showing.this.opening;
            Optional<String> note = Showing.this.note;
            Optional<AgentQuestion> removal = Showing.this.removal;
            WorktreeChoice worktree = Showing.this.worktree;
            ConversationLinks links = Showing.this.links;
            TextSearch search = Showing.this.search;

            Showing made() {
                return new Showing(runId, scroll, following, opening, note, removal, worktree, links, search);
            }
        }

        private Showing copy(Consumer<Copy> change) {
            Copy copy = new Copy();
            change.accept(copy);
            return copy.made();
        }

        Showing scrolled(int value, boolean follow) {
            return copy(next -> {
                next.scroll = Math.max(0, value);
                next.following = follow;
                next.note = Optional.empty();
            });
        }

        Showing withNote(String value) {
            return copy(next -> next.note = Optional.of(value));
        }

        Showing withoutNote() {
            return copy(next -> next.note = Optional.empty());
        }

        Showing withOpening(Opening value) {
            return copy(next -> {
                next.opening = value;
                next.note = Optional.empty();
            });
        }

        Showing withRemoval(Optional<AgentQuestion> value) {
            return withRemoval(value, WorktreeChoice.KEEP);
        }

        Showing withRemoval(Optional<AgentQuestion> value, WorktreeChoice choice) {
            return copy(next -> {
                next.removal = value;
                next.worktree = choice;
            });
        }

        Showing withLinks(ConversationLinks value) {
            return copy(next -> {
                next.links = value;
                next.note = Optional.empty();
            });
        }

        Showing withSearch(TextSearch value) {
            return copy(next -> {
                next.search = value;
                next.note = Optional.empty();
            });
        }

        /** As the first question joins the rows above its answer: {@code rows} more, with {@code matches} of the search. */
        Showing pushedDown(int rows, int matches) {
            return copy(next -> {
                next.scroll = scroll + rows;
                next.search = search.match() < 0 ? search : search.at(search.entry(), search.match() + matches);
            });
        }

        /** As it is left for an item it links to: nothing asked nor listed, the scroll and the chosen link kept. */
        Showing left() {
            return copy(next -> {
                next.opening = Opening.NO;
                next.note = Optional.empty();
                next.removal = Optional.empty();
                next.worktree = WorktreeChoice.KEEP;
                next.links = links.withList(Optional.empty());
            });
        }
    }
}
