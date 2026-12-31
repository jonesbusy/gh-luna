package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTask;
import io.github.jonesbusy.ghluna.agent.AgentTasks;
import io.github.jonesbusy.ghluna.agent.Conversation;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Tab;
import io.github.jonesbusy.ghluna.agent.TabMessage;
import io.github.jonesbusy.ghluna.github.ItemRef;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One run of a coding agent that gh-luna started, and what came back: a question or write task, and the
 * follow-ups that continue it. An event is matched by its {@code turn} alone: one for a question that ended, that a
 * follow-up replaced, or whose run was removed from the list, changes nothing. What the agent says is cleaned as it
 * arrives.
 *
 * @param id the run, given by the model, the same through its follow-ups
 * @param turn the question asked last, which every event carries: the run's own id until a follow-up
 * @param runKind what the run is: the agents screen lists every kind in one list
 * @param folder the clone it reads
 * @param earlier the questions before this one in the conversation, oldest first
 * @param session the agent's own id of the conversation, which continues it; empty until the agent gave it
 * @param first what the user asked first, which names the run whatever follows; empty for a conversation found again
 *     until its record is read
 * @param question what the user typed last
 * @param started when that question was asked; empty for a conversation found again until its record says
 * @param answer its answer so far, Markdown
 * @param doing what the agent does now, such as {@code reading pom.xml}; empty when it writes or once it ended
 * @param ended when its answer ended; empty while it runs, and when a conversation found again does not say
 * @param message why it failed or stopped, empty otherwise
 * @param seen whether its end was on screen in the popup: until then, the status line says it ended
 * @param inTab the conversation's tab in Herdr, where it runs in the agent's own interface; empty for a question run
 *     hidden behind gh-luna, as in Herdr App
 * @param model the model it was asked with, kept through its follow-ups; empty for the agent's own default, and for a
 *     conversation found again, whose model is not known
 * @param opened the pull request of its own repository that a Write task linked to last, taken for the one it opened
 */
public record AgentQuestion(
        long id,
        long turn,
        RunKind runKind,
        RepoRef repo,
        Path folder,
        AgentKind kind,
        List<Exchange> earlier,
        Optional<String> session,
        String first,
        String question,
        Optional<Instant> started,
        Status status,
        String answer,
        String doing,
        Optional<Instant> ended,
        String message,
        boolean seen,
        Optional<InTab> inTab,
        Optional<ModelChoice> model,
        Optional<ItemRef> opened)
        implements AgentRow {

    private static final Pattern ITEM = Pattern.compile("(?:Issue|PR) #(\\d{1,9})(?: review thread)?");

    private static final Pattern PULL_LINK =
            Pattern.compile("https://github\\.com/([\\w.-]+/[\\w.-]+)/pull/(\\d{1,9})(?!\\d)");

    /** A previous question and the answer so far, including a turn still in progress when the user steered. */
    public record Exchange(String question, String answer) {}

    /** How far a message went. Herdr accepting it and the agent recording it are distinct events. */
    public enum Delivery {
        /** Not handed to Herdr yet. */
        WAITING,
        /** Herdr accepted it. */
        SENT,
        /** Handed to Herdr, which did not say whether it took it. */
        UNCERTAIN,
        /** In the agent's record. */
        RECORDED
    }

    /**
     * A message of gh-luna to a tab.
     *
     * @param known how many turns of the record cannot be this message: those there before it, and once recorded its own
     */
    public record Pending(String text, int known, Delivery delivery, Optional<String> rejection) {
        Pending(String text, int known, Delivery delivery) {
            this(text, known, delivery, Optional.empty());
        }

        Pending as(Delivery value) {
            return new Pending(text, known, value);
        }

        boolean unrecorded() {
            return delivery != Delivery.RECORDED;
        }

        /** Whether it may be with the agent already. */
        boolean handed() {
            return delivery == Delivery.SENT || delivery == Delivery.UNCERTAIN;
        }

        /**
         * {@code messages} once the agent's record is {@code value}. A turn stands for one message only, so the same
         * text sent twice needs two. One recorded stays while an older one is not: the agent may still take that one.
         */
        static List<Pending> recordedIn(List<Pending> messages, Conversation value) {
            List<Pending> result = new ArrayList<>();
            for (Pending message : messages) {
                if (!message.unrecorded()) {
                    result.add(message);
                    continue;
                }
                String expected = question(message.text());
                int from = value.cut() ? 0 : message.known();
                for (Pending before : result) {
                    if (!before.unrecorded() && question(before.text()).equals(expected)) {
                        from = Math.max(from, before.known());
                    }
                }
                Pending found = message;
                for (int at = from; at < value.turns().size(); at++) {
                    if (shown(value.turns().get(at).question()).equals(expected)) {
                        found = new Pending(message.text(), at + 1, Delivery.RECORDED);
                        break;
                    }
                }
                result.add(found);
            }
            return result;
        }

        /** Without the first ones that are recorded; a later message of the same text keeps clear of their turns. */
        static List<Pending> settled(List<Pending> messages) {
            List<Pending> left = new ArrayList<>(messages);
            while (!left.isEmpty() && !left.getFirst().unrecorded()) {
                Pending done = left.removeFirst();
                left.replaceAll(each -> each.unrecorded() && each.text().equals(done.text())
                        ? new Pending(each.text(), Math.max(each.known(), done.known()), each.delivery())
                        : each);
            }
            return left;
        }
    }

    /**
     * A conversation in a tab of Herdr: the tab is the conversation, and its agent's own record is what shows here, the
     * messages typed in the tab with their answers included. Herdr's state only says whether the agent waits for the
     * user, or still works once its turn ended; whether a message arrived and an answer ended is the record's to say.
     *
     * @param tab the tab as Herdr named it, while it is open; empty while it opens and once it is gone
     * @param opening whether gh-luna asked Herdr to open it and has no answer yet
     * @param pending the messages gh-luna sends or sent that the record does not show yet, oldest first; none goes twice
     * @param kept the messages given up: not sent, or never seen in the record. {@code R} offers them again
     * @param record the agent's record as read last
     * @param blocked whether Herdr says the agent waits for the user, such as a question of its own
     * @param working whether Herdr says the agent works, which it may in the background after its turn ended
     * @param stopped whether {@code x} stopped the turn on the record: it shows stopped until a new turn
     * @param failure why the last message could not go, until another one goes
     * @param closing whether {@code Delete} asked Herdr to close the tab, and the row waits for its answer
     */
    public record InTab(
            Optional<Tab> tab,
            boolean opening,
            List<Pending> pending,
            List<Pending> kept,
            Conversation record,
            boolean blocked,
            boolean working,
            boolean stopped,
            Optional<String> failure,
            boolean closing) {

        public InTab {
            pending = List.copyOf(pending);
            kept = List.copyOf(kept);
        }

        private static InTab of(Optional<Tab> tab, boolean opening, List<Pending> pending, boolean blocked) {
            return new InTab(
                    tab,
                    opening,
                    pending,
                    List.of(),
                    Conversation.EMPTY,
                    blocked,
                    false,
                    false,
                    Optional.empty(),
                    false);
        }

        static InTab opening(String message) {
            return of(Optional.empty(), true, List.of(new Pending(message, 0, Delivery.WAITING)), false);
        }

        /** A tab open since before this session: its record is not read yet. */
        static InTab found(Tab tab, boolean blocked) {
            return of(Optional.of(tab), false, List.of(), blocked);
        }

        /** Whether its tab is open, as far as gh-luna knows. */
        public boolean open() {
            return tab.isPresent();
        }

        /** The first message that has not gone. */
        Optional<Pending> waiting() {
            return pending.stream()
                    .filter(each -> each.delivery() == Delivery.WAITING)
                    .findFirst();
        }

        /** A copy to change by name, so no two components can be swapped. */
        private final class Copy {
            Optional<Tab> tab = InTab.this.tab;
            boolean opening = InTab.this.opening;
            List<Pending> pending = InTab.this.pending;
            List<Pending> kept = InTab.this.kept;
            Conversation record = InTab.this.record;
            boolean blocked = InTab.this.blocked;
            boolean working = InTab.this.working;
            boolean stopped = InTab.this.stopped;
            Optional<String> failure = InTab.this.failure;
            boolean closing = InTab.this.closing;

            InTab made() {
                return new InTab(tab, opening, pending, kept, record, blocked, working, stopped, failure, closing);
            }
        }

        private InTab copy(Consumer<Copy> change) {
            Copy copy = new Copy();
            change.accept(copy);
            return copy.made();
        }

        /** Herdr has it open: {@code ready} is whether its agent takes a message, rather than waits for the user. */
        InTab opened(Tab value, boolean ready) {
            return copy(next -> {
                next.tab = Optional.of(value);
                next.opening = false;
                next.blocked = !ready;
                next.working = false;
                next.failure = Optional.empty();
            });
        }

        InTab withTab(Optional<Tab> value, boolean isOpening) {
            return copy(next -> {
                next.tab = value;
                next.opening = isOpening;
                next.blocked = false;
                next.working = working && value.isPresent();
            });
        }

        InTab withRecord(Conversation value) {
            List<Pending> left = Pending.settled(Pending.recordedIn(pending, value));
            List<Pending> still = Pending.recordedIn(kept, value).stream()
                    .filter(Pending::unrecorded)
                    .toList();
            boolean arrived = left.size() < pending.size() || still.size() < kept.size();
            boolean newTurn = value.turns().size() > record.turns().size();
            return copy(next -> {
                next.pending = left;
                next.kept = still;
                next.record = value;
                next.stopped = stopped && !newTurn && !arrived;
                next.failure = newTurn || arrived ? Optional.empty() : failure;
            });
        }

        InTab withState(boolean isBlocked, boolean isWorking) {
            return copy(next -> {
                next.blocked = isBlocked;
                next.working = isWorking;
            });
        }

        /** What was given up is dropped: the editor offered it with this message. */
        InTab sending(String message) {
            List<Pending> messages = new ArrayList<>(pending);
            messages.add(new Pending(message, record.turns().size(), Delivery.WAITING));
            return copy(next -> {
                next.opening = tab.isEmpty();
                next.pending = messages;
                next.kept = List.of();
                next.blocked = false;
                next.stopped = false;
                next.failure = Optional.empty();
            });
        }

        /** {@code message} went, though {@code x} may have given it up while it did. */
        InTab submitted(String message, Delivery delivery) {
            boolean given = pending.stream().noneMatch(each -> goes(each, message));
            return copy(next -> {
                if (given) {
                    next.kept = marked(kept, message, delivery);
                } else {
                    next.pending = marked(pending, message, delivery);
                }
            });
        }

        private static boolean goes(Pending each, String message) {
            return each.delivery() == Delivery.WAITING && each.text().equals(message);
        }

        /** {@code messages} with the first one that waits as {@code message} marked. */
        private static List<Pending> marked(List<Pending> messages, String message, Delivery delivery) {
            List<Pending> next = new ArrayList<>(messages);
            for (int at = 0; at < next.size(); at++) {
                if (goes(next.get(at), message)) {
                    next.set(at, next.get(at).as(delivery));
                    break;
                }
            }
            return next;
        }

        /** Every message not in the record, none of which goes any more by itself. */
        private List<Pending> givenUp() {
            return Stream.concat(kept.stream(), pending.stream())
                    .filter(Pending::unrecorded)
                    .toList();
        }

        InTab asStopped() {
            return copy(next -> {
                next.pending = List.of();
                next.kept = givenUp();
                next.blocked = false;
                next.stopped = true;
            });
        }

        InTab rejected(String why) {
            List<Pending> drafts = givenUp().stream()
                    .map(each -> each.delivery() == Delivery.WAITING
                            ? new Pending(each.text(), each.known(), each.delivery(), Optional.of(why))
                            : each)
                    .toList();
            return copy(next -> {
                next.opening = false;
                next.pending = List.of();
                next.kept = drafts;
                next.failure = Optional.empty();
            });
        }

        InTab failed(String why) {
            return copy(next -> {
                next.opening = false;
                next.pending = List.of();
                next.kept = givenUp();
                next.blocked = false;
                next.stopped = false;
                next.failure = Optional.of(why);
            });
        }

        InTab asClosing(boolean value) {
            return copy(next -> next.closing = value);
        }
    }

    /**
     * A question is read-only. A write task keeps its checkout through all turns.
     *
     * @param worktreeGone whether that checkout was seen to be gone, such as removed from Herdr
     * @param context what it was asked about, such as {@code Issue #12}, or nothing for the repository as a whole
     */
    public record RunKind(Optional<AgentTask> task, boolean worktreeGone, String context) {
        public static final RunKind QUESTION = new RunKind(Optional.empty(), false, "");
    }

    /** Where a run stands. Each one reads without colour by its {@link #symbol()} and its {@link #word()}. */
    public enum Status {
        /** Asked, and the agent is not running yet. */
        STARTING("⋯", "starting"),
        WORKING("⋯", "working"),
        /** Waiting for the user: a session asking a permission. A question never does, as it may not ask anything. */
        NEEDS_YOU("?", "needs you"),
        DONE("✓", "done"),
        FAILED("✗", "failed"),
        /** Stopped by the user. */
        STOPPED("!", "stopped");

        private final String symbol;
        private final String word;

        Status(String symbol, String word) {
            this.symbol = symbol;
            this.word = word;
        }

        public String symbol() {
            return symbol;
        }

        /** How an agent stands by Herdr alone, before or without its record. */
        static Status of(Tab.Look look) {
            return look.working()
                    ? WORKING
                    : switch (look.state()) {
                        case BLOCKED -> NEEDS_YOU;
                        case STARTING -> STARTING;
                        default -> DONE;
                    };
        }

        /** The state in a word or two, as the agents screen lists it and its filter matches it. */
        public String word() {
            return word;
        }
    }

    public AgentQuestion {
        Objects.requireNonNull(runKind, "runKind");
        Objects.requireNonNull(status, "status");
        earlier = List.copyOf(earlier);
        answer = answer == null ? "" : answer;
        doing = doing == null ? "" : doing;
        message = message == null ? "" : message;
        inTab = inTab == null ? Optional.empty() : inTab;
    }

    /** A run whose agent is about to start, under a turn of its own id. */
    private static AgentQuestion begun(
            long id,
            RunKind runKind,
            RepoRef repo,
            Path folder,
            AgentKind kind,
            String question,
            Instant now,
            Optional<InTab> inTab) {
        return new AgentQuestion(
                id,
                id,
                runKind,
                repo,
                folder,
                kind,
                List.of(),
                Optional.empty(),
                question,
                question,
                Optional.of(now),
                Status.STARTING,
                "",
                "",
                Optional.empty(),
                "",
                false,
                inTab,
                Optional.empty(),
                Optional.empty());
    }

    /** A question run hidden behind gh-luna. */
    static AgentQuestion asked(long id, RepoRef repo, Path folder, AgentKind kind, String question, Instant now) {
        return begun(id, RunKind.QUESTION, repo, folder, kind, question, now, Optional.empty());
    }

    /**
     * A question that opens a conversation in a tab of Herdr: {@code prompt} is sent to it once its agent takes a
     * message, and {@code question} is what shows meanwhile.
     */
    static AgentQuestion inTab(
            long id, RepoRef repo, Path folder, AgentKind kind, String question, String prompt, Instant now) {
        return begun(id, RunKind.QUESTION, repo, folder, kind, question, now, Optional.of(InTab.opening(prompt)));
    }

    /** A write task: {@code prompt} goes to the tab of its worktree, and {@code question} is what shows meanwhile. */
    static AgentQuestion task(long id, AgentTask task, String question, String prompt, Instant now) {
        return begun(
                id,
                new RunKind(Optional.of(task), false, task.context()),
                task.repo(),
                task.folder(),
                task.kind(),
                question,
                now,
                Optional.of(InTab.opening(prompt)));
    }

    /**
     * A conversation found again: how it stands comes from its pane until its record is read. Only the record knows when
     * it was asked and when it ended.
     */
    static AgentQuestion recovered(long id, AgentTasks.Recovered saved, Instant now) {
        AgentTask task = saved.task();
        AgentQuestion run = saved.write()
                ? task(id, task, task.label(), task.label(), now)
                : inTab(id, task.repo(), task.source(), task.kind(), ("Read-only " + task.context()).strip(), "", now)
                        .about(task.context());
        Tab tab = saved.tab();
        Status status = Status.of(saved.look());
        return run.copy(next -> {
            // Until Codex shows its thread, the task only has the id its tab was launched under
            next.session = tab.awaitingThread() ? tab.thread() : tab.thread().or(() -> Optional.of(task.session()));
            next.first = "";
            next.started = Optional.empty();
            next.status = status;
            next.answer = "";
            next.doing = "";
            next.ended = Optional.empty();
            next.message = "";
            next.seen = true;
            next.inTab = Optional.of(InTab.found(tab, status == Status.NEEDS_YOU));
        });
    }

    public Optional<AgentTask> task() {
        return runKind.task();
    }

    /** Whether it is a Write task whose worktree was not seen to be gone. */
    boolean hasWorktree() {
        return task().isPresent() && !runKind.worktreeGone();
    }

    /** Said of a Write task whose worktree somebody removed outside its row; empty otherwise. */
    Optional<String> worktreeNote() {
        return runKind.worktreeGone() ? Optional.of("its worktree was removed, its branch stays") : Optional.empty();
    }

    /** The issue or the pull request it was asked about; empty for the repository or a failed job. */
    Optional<ItemRef> item() {
        Matcher matcher = ITEM.matcher(runKind.context());
        return matcher.matches()
                ? Optional.of(new ItemRef(repo, Integer.parseInt(matcher.group(1))))
                : Optional.empty();
    }

    /** What the agent said so far, one text per question. */
    Stream<String> answers() {
        return Stream.concat(earlier.stream().map(Exchange::answer), Stream.of(answer));
    }

    AgentQuestion withWorktreeGone() {
        return withRunKind(new RunKind(task(), true, runKind.context()));
    }

    /** The question asked about {@code context}, as {@link RunKind#context} has it. */
    AgentQuestion about(String context) {
        return withRunKind(new RunKind(task(), runKind.worktreeGone(), context));
    }

    AgentQuestion using(Optional<ModelChoice> value) {
        return copy(next -> next.model = value);
    }

    private AgentQuestion withRunKind(RunKind value) {
        return copy(next -> next.runKind = value);
    }

    /** Whether the conversation can go on: the question ended, and the agent said how to continue it. */
    public boolean continuable() {
        return !running()
                && (task().isEmpty() || tabOpen())
                && session.isPresent()
                && !closing()
                && refusal().isEmpty();
    }

    /** A live tab takes steering instructions even when the transcript is late. */
    public boolean steerable() {
        return status == Status.WORKING
                && tabOpen()
                && session.isPresent()
                && !closing()
                && refusal().isEmpty();
    }

    /** Why gh-luna sends nothing more to the conversation: an agent answered there that is not read-only. */
    Optional<String> refusal() {
        return inTab.flatMap(tab -> tab.record().refusal());
    }

    AgentQuestion submitted(String text, boolean accepted, Instant now) {
        return fromTab(inTab.orElseThrow().submitted(text, accepted ? Delivery.SENT : Delivery.UNCERTAIN), now);
    }

    /** Whether {@code text} is the last message, and it and those before it all went. */
    boolean awaits(String text) {
        return inTab.filter(tab -> !tab.pending().isEmpty()
                        && tab.waiting().isEmpty()
                        && tab.pending().getLast().text().equals(text))
                .isPresent();
    }

    private List<Pending> kept() {
        return inTab.map(InTab::kept).orElse(List.of());
    }

    /** What gh-luna did not deliver, or cannot say it did, for the user to edit and send again; empty without any. */
    String draft() {
        return kept().stream().map(each -> each.text().strip()).collect(Collectors.joining("\n\n"));
    }

    /** Whether part of {@link #draft()} may be with the agent already. */
    boolean draftMayHaveArrived() {
        return kept().stream().anyMatch(Pending::handed);
    }

    String failureReason() {
        if (status == Status.FAILED) return message;
        return kept().stream()
                .flatMap(each -> each.rejection().stream())
                .findFirst()
                .orElse("");
    }

    /** The message given up, on one line with how far it went; empty without any. */
    Optional<String> undelivered() {
        if (kept().isEmpty()) {
            return Optional.empty();
        }
        String text = oneLine(question(kept().getFirst().text()));
        String more = kept().size() > 1 ? " and " + (kept().size() - 1) + " more" : "";
        return Optional.of((draftMayHaveArrived() ? "Delivery unknown" : "Not sent") + more + ": " + text);
    }

    /** Whether it runs in a tab of Herdr rather than hidden. */
    public boolean tabbed() {
        return inTab.isPresent();
    }

    /** Whether {@code Delete} asked for its tab to close, or its row to go, and the row waits for the answer. */
    boolean closing() {
        return inTab.filter(InTab::closing).isPresent();
    }

    /** Whether its tab is open, as far as gh-luna knows. */
    public boolean tabOpen() {
        return inTab.filter(InTab::open).isPresent();
    }

    /** Whether {@code t} has a tab to go to once it ended: also where nothing more may be sent to it. */
    boolean reachable() {
        return tabOpen() && !closing();
    }

    /** The next question of the same conversation, under a {@code turn} of its own. */
    AgentQuestion followedUp(long nextTurn, String asked, Instant now) {
        List<Exchange> before = new ArrayList<>(earlier);
        before.add(new Exchange(question, answer));
        return copy(next -> {
            next.turn = nextTurn;
            next.earlier = before;
            next.question = asked;
            next.started = Optional.of(now);
            next.status = Status.STARTING;
            next.answer = "";
            next.doing = "";
            next.ended = Optional.empty();
            next.message = "";
            next.seen = false;
        });
    }

    AgentQuestion reopening(Instant now) {
        return fromTab(inTab.orElseThrow().withTab(Optional.empty(), true), now);
    }

    @Override
    public boolean removable() {
        return !running() && inTab.filter(tab -> tab.closing() || tab.opening()).isEmpty();
    }

    /** The next message of a conversation in a tab: it shows at once, and goes once its agent takes it. */
    AgentQuestion sendingInTab(String next, Instant now) {
        return fromTab(inTab.orElseThrow().sending(next), now);
    }

    /** Herdr opened the tab, with the agent's id of the conversation, or found it open still. */
    AgentQuestion tabOpened(Tab tab, String id, boolean ready, Instant now) {
        return withSession(tab.awaitingThread() ? tab.thread() : Optional.of(id))
                .fromTab(inTab.orElseThrow().opened(tab, ready), now);
    }

    /** How Herdr says the agent stands: it waits for the user, or not; or its tab is gone. */
    AgentQuestion tabState(Tab.State state, boolean working, Instant now) {
        InTab current = inTab.orElseThrow();
        if (state == Tab.State.GONE) {
            InTab gone = current.withTab(Optional.empty(), false);
            boolean cutShort = !current.pending().isEmpty() || current.record().answering() && !current.stopped();
            return fromTab(cutShort ? gone.failed(tabLost()) : gone, now);
        }
        InTab next = current.withState(state == Tab.State.BLOCKED, working);
        if (current.record().turns().isEmpty()
                && current.pending().isEmpty()
                && !current.stopped()
                && current.failure().isEmpty()
                && state == Tab.State.READY
                && current.open()) {
            Status live = working ? Status.WORKING : Status.DONE;
            if (status == live && !current.blocked()) return copy(run -> run.inTab = Optional.of(next));
            return copy(run -> {
                run.status = live;
                run.doing = "";
                run.ended = working ? Optional.empty() : Optional.of(now);
                run.message = "";
                run.seen = seen && !running();
                run.inTab = Optional.of(next);
            });
        }
        return fromTab(next, now);
    }

    private String tabLost() {
        if (task().isEmpty()) {
            return session.isPresent()
                    ? TAB_CLOSED
                    : "Its Herdr tab closed before the conversation started. n asks a new question";
        }
        return hasWorktree() ? "Task tab lost. Worktree retained" : "Task tab lost";
    }

    /** The agent's own record, read again: what shows comes from it. */
    AgentQuestion recorded(Conversation record, Instant now) {
        return fromTab(inTab.orElseThrow().withRecord(record), now);
    }

    /** The tab could not open, or the message could not go: nothing more is sent until the user asks again. */
    AgentQuestion tabFailed(String why, Instant now) {
        InTab current = inTab.orElseThrow();
        if (current.open() && current.waiting().isPresent() && (current.record().answering() || current.blocked())) {
            return fromTab(current.rejected(oneLine(why)), now);
        }
        return fromTab(current.withTab(current.tab(), false).failed(oneLine(why)), now);
    }

    /** {@code x}: the answer stops, the conversation and its tab stay. */
    AgentQuestion stoppedInTab(Instant now) {
        return fromTab(inTab.orElseThrow().asStopped(), now);
    }

    /** The record never showed the message on its way, and the agent is idle: it is not sent again. */
    AgentQuestion unrecorded(Instant now) {
        long missing = inTab.orElseThrow().pending().stream()
                .filter(Pending::unrecorded)
                .count();
        String which = missing > 1
                ? " did not record " + missing + " messages: their delivery is unknown"
                : inTab.orElseThrow().pending().getLast().unrecorded()
                        ? " did not record your last message: its delivery is unknown"
                        : " did not record an earlier message: its delivery is unknown";
        String hint = task().isPresent() && inTab.orElseThrow().record().turns().isEmpty()
                ? ". Check Herdr (t) before retrying. A startup prompt or MCP server may be blocking input"
                : ". Check its Herdr tab (t)";
        return tabFailed(kind.title() + which + hint, now);
    }

    AgentQuestion closingTab(boolean value) {
        return copy(next -> next.inTab = inTab.map(tab -> tab.asClosing(value)));
    }

    /** Said where a tab closed before its answer came. */
    static final String TAB_CLOSED = "Its Herdr tab was closed before the answer: t or R opens the conversation again";

    /** How gh-luna's first message starts, and what comes before the question in it. */
    static final String PROMPT_START = "Answer a question about the GitHub repository ";

    static final String QUESTION_MARK = "Question:";

    /** In place of the answer to a message older than the last one, while neither is in the record. */
    static final String NOT_RECORDED = "Not in the agent's record yet";

    /** What shows of a conversation in a tab: its record, then the message on its way, then how it stands. */
    private AgentQuestion fromTab(InTab next, Instant now) {
        List<Conversation.Turn> turns = next.record().turns();
        List<Exchange> before = new ArrayList<>();
        String asked = question;
        String said = answer;
        Optional<Conversation.Turn> last = Optional.empty();
        List<Pending> unrecorded =
                next.pending().stream().filter(Pending::unrecorded).toList();
        if (!unrecorded.isEmpty()) {
            turns.forEach(each -> before.add(exchange(each)));
            unrecorded
                    .subList(0, unrecorded.size() - 1)
                    .forEach(each -> before.add(new Exchange(question(each.text()), NOT_RECORDED)));
            asked = question(unrecorded.getLast().text());
            said = "";
        } else if (!turns.isEmpty()) {
            turns.subList(0, turns.size() - 1).forEach(each -> before.add(exchange(each)));
            last = Optional.of(turns.getLast());
            // Empty when a long record was cut after it: what named the run so far stays
            if (!last.get().question().isBlank()) {
                asked = shown(last.get().question());
            }
            said = TerminalText.clean(last.get().answer());
        }
        String asks = "it asks you in its Herdr tab: t goes there";
        Status value;
        String why = "";
        String doingNow = "";
        Optional<Instant> finished = Optional.empty();
        if (next.failure().isPresent()) {
            value = Status.FAILED;
            why = next.failure().get();
        } else if (next.blocked() && next.open()) {
            value = Status.NEEDS_YOU;
            doingNow = next.waiting().isPresent() ? "t goes there to answer it, then your message goes" : asks;
        } else if (!unrecorded.isEmpty() && next.waiting().isEmpty()) {
            value = Status.WORKING;
            doingNow = unrecorded.stream().anyMatch(each -> each.delivery() == Delivery.UNCERTAIN)
                    ? "delivery uncertain, awaiting agent record"
                    : "sent to tab, awaiting agent record";
        } else if (!unrecorded.isEmpty() || next.opening()) {
            value = Status.STARTING;
        } else if (last.isEmpty()) {
            // Stopped before the agent took the first question: the record holds nothing of it
            if (next.stopped()) {
                value = Status.STOPPED;
                why = kind.title() + " was stopped";
            } else {
                // Its record is not read yet: what Herdr said of it last holds
                boolean live = next.open() && session.isPresent();
                boolean settled = live && status == Status.FAILED;
                boolean kept = live && status != Status.NEEDS_YOU;
                value = settled || running() && !kept ? Status.DONE : status;
                why = settled ? "" : message;
            }
        } else {
            Conversation.Turn turn = last.get();
            value = switch (turn.ending()) {
                case ANSWERING -> next.stopped() ? Status.STOPPED : Status.WORKING;
                case DONE -> {
                    // A turn ends in the record while what it left in the background goes on
                    if (!next.working() || !next.open()) yield Status.DONE;
                    yield next.stopped() ? Status.STOPPED : Status.WORKING;
                }
                case STOPPED -> Status.STOPPED;
                case FAILED -> Status.FAILED;
            };
            finished = turn.finished();
            if (value == Status.WORKING) {
                doingNow = turn.tool().map(AgentQuestion::doing).orElse("");
            } else if (value == Status.FAILED) {
                why = oneLine(turn.message());
            } else if (value == Status.STOPPED) {
                why = kind.title() + " was stopped";
            }
        }
        boolean newQuestion = before.size() != earlier.size() || !asked.equals(question);
        // The first read of a task found again shows what was asked before this session: no news
        boolean found = inTab.filter(tab -> tab.pending().isEmpty()
                        && !tab.stopped()
                        && tab.record().turns().isEmpty())
                .isPresent();
        boolean wasRunning = running();
        boolean isRunning = value == Status.STARTING || value == Status.WORKING || value == Status.NEEDS_YOU;
        // A question first seen in the record of a conversation found again was not asked now
        Optional<Instant> noticed =
                newQuestion && !(found && unrecorded.isEmpty()) ? Optional.of(now) : Optional.empty();
        Optional<Instant> begun = newQuestion || started.isEmpty()
                ? last.flatMap(Conversation.Turn::asked).or(() -> noticed)
                : started;
        Optional<Instant> end;
        if (isRunning) {
            end = Optional.empty();
        } else if (wasRunning || newQuestion || ended.isEmpty()) {
            end = finished.or(() -> wasRunning ? Optional.of(now) : noticed);
        } else {
            end = ended;
        }
        boolean seenNow = !(wasRunning && !isRunning) && (!newQuestion || found) && seen;
        Copy run = new Copy();
        run.earlier = before;
        run.question = asked;
        run.first = first.isBlank() ? firstAsked(turns) : first;
        run.opened = task().isEmpty() ? Optional.empty() : linkedPull(turns).or(() -> opened);
        run.started = begun;
        run.status = value;
        run.answer = said;
        run.doing = doingNow;
        run.ended = end;
        run.message = why;
        run.seen = seenNow;
        run.inTab = Optional.of(next);
        return run.made();
    }

    /** The oldest question of the record; of a cut one, the oldest that was read. */
    private static String firstAsked(List<Conversation.Turn> turns) {
        return turns.stream()
                .map(turn -> shown(turn.question()))
                .filter(text -> !text.isBlank())
                .findFirst()
                .orElse("");
    }

    /** The last pull request of this repository that the newest answer with one links to. */
    private Optional<ItemRef> linkedPull(List<Conversation.Turn> turns) {
        return turns.reversed().stream()
                .flatMap(turn -> PULL_LINK
                        .matcher(turn.answer())
                        .results()
                        .filter(link -> link.group(1).equalsIgnoreCase(repo.fullName()))
                        .reduce((_, later) -> later)
                        .stream())
                .findFirst()
                .map(link -> new ItemRef(repo, Integer.parseInt(link.group(2))));
    }

    private static Exchange exchange(Conversation.Turn turn) {
        return new Exchange(shown(turn.question()), TerminalText.clean(turn.answer()));
    }

    /** A question of the record as the user typed it. */
    static String shown(String sent) {
        return question(TabMessage.typed(sent.strip()));
    }

    /**
     * The question of a message: gh-luna's first one holds it after what it says about the repository, and before the
     * issue, the job or the pull request it is about.
     */
    private static String question(String message) {
        String text = message.strip();
        int at = text.indexOf("\n\n" + QUESTION_MARK + "\n");
        if (text.startsWith(PROMPT_START) && at >= 0) {
            text = text.substring(at + QUESTION_MARK.length() + 3).strip();
        }
        for (String mark : List.of(IssueBrief.MARK, JobBrief.MARK, PullBrief.MARK, ThreadBrief.MARK)) {
            int added = text.indexOf("\n" + mark);
            if (added >= 0) {
                text = text.substring(0, added).strip();
            }
        }
        return TerminalText.clean(text);
    }

    private AgentQuestion withSession(Optional<String> value) {
        return copy(next -> next.session = value);
    }

    /** Whether the agent may still answer: it counts against {@link AgentState#MAX_RUNNING}. */
    @Override
    public boolean running() {
        return status == Status.STARTING || status == Status.WORKING || status == Status.NEEDS_YOU;
    }

    /** Whether the run waits for the user: such runs come first on the agents screen. */
    @Override
    public boolean needsYou() {
        return status == Status.NEEDS_YOU;
    }

    /** What the run works on, as the agents screen names it: {@code owner/name}. */
    @Override
    public boolean in(RepoRef wanted) {
        return repo.equals(wanted);
    }

    @Override
    public String subject() {
        return repo.fullName();
    }

    @Override
    public String stateWord() {
        return status.word();
    }

    @Override
    public String agentName() {
        return kind.title();
    }

    @Override
    public String mode() {
        return task().isPresent() ? "write" : "read";
    }

    @Override
    public Optional<ItemRef> about() {
        return item().or(() -> opened);
    }

    @Override
    public long age() {
        return id;
    }

    /** How long it ran, or has run until {@code now}; empty when its start or its end is not known. */
    public Optional<Duration> elapsed(Instant now) {
        Optional<Instant> until = running() ? Optional.of(now) : ended;
        return started.flatMap(from -> until.map(to -> Duration.between(from, to)))
                .map(spent -> spent.isNegative() ? Duration.ZERO : spent);
    }

    /** The events received, in order. Nothing changes once the run ended: a late event of a stopped run is dropped. */
    AgentQuestion with(List<AgentEvent> events, Instant now) {
        AgentQuestion run = this;
        for (AgentEvent event : events) {
            run = run.with(event, now);
        }
        return run;
    }

    private AgentQuestion with(AgentEvent event, Instant now) {
        if (!running()) {
            return this;
        }
        return switch (event) {
            case AgentEvent.SessionStarted begun ->
                copy(next -> {
                    next.session = Optional.of(begun.id());
                    next.status = Status.WORKING;
                });
            case AgentEvent.TextAdded added ->
                copy(next -> {
                    next.status = Status.WORKING;
                    next.answer = answer + TerminalText.clean(added.text());
                    next.doing = "";
                });
            case AgentEvent.ToolUsed tool ->
                copy(next -> {
                    next.status = Status.WORKING;
                    next.doing = doing(tool);
                });
            case AgentEvent.Done _ -> ending(Status.DONE, "", now);
            case AgentEvent.Failed failed ->
                ending(
                        failed.reason() == AgentEvent.Reason.STOPPED ? Status.STOPPED : Status.FAILED,
                        oneLine(failed.message()),
                        now);
        };
    }

    /** It could not start: nothing ran. */
    AgentQuestion notStarted(String why, Instant now) {
        return running() ? ending(Status.FAILED, oneLine(why), now) : this;
    }

    /** Stopped by the user: what came so far stays, and whatever the agent still says is dropped. */
    AgentQuestion stopped(Instant now) {
        return running() ? ending(Status.STOPPED, kind.title() + " was stopped", now) : this;
    }

    AgentQuestion withSeen() {
        return copy(next -> next.seen = true);
    }

    /** A copy to change by name, so no two components can be swapped. */
    private final class Copy {
        long id = AgentQuestion.this.id;
        long turn = AgentQuestion.this.turn;
        RunKind runKind = AgentQuestion.this.runKind;
        RepoRef repo = AgentQuestion.this.repo;
        Path folder = AgentQuestion.this.folder;
        AgentKind kind = AgentQuestion.this.kind;
        List<Exchange> earlier = AgentQuestion.this.earlier;
        Optional<String> session = AgentQuestion.this.session;
        String first = AgentQuestion.this.first;
        String question = AgentQuestion.this.question;
        Optional<Instant> started = AgentQuestion.this.started;
        Status status = AgentQuestion.this.status;
        String answer = AgentQuestion.this.answer;
        String doing = AgentQuestion.this.doing;
        Optional<Instant> ended = AgentQuestion.this.ended;
        String message = AgentQuestion.this.message;
        boolean seen = AgentQuestion.this.seen;
        Optional<InTab> inTab = AgentQuestion.this.inTab;
        Optional<ModelChoice> model = AgentQuestion.this.model;
        Optional<ItemRef> opened = AgentQuestion.this.opened;

        AgentQuestion made() {
            return new AgentQuestion(
                    id, turn, runKind, repo, folder, kind, earlier, session, first, question, started, status, answer,
                    doing, ended, message, seen, inTab, model, opened);
        }
    }

    private AgentQuestion copy(Consumer<Copy> change) {
        Copy copy = new Copy();
        change.accept(copy);
        return copy.made();
    }

    private AgentQuestion ending(Status value, String why, Instant now) {
        return copy(next -> {
            next.status = value;
            next.doing = "";
            next.ended = Optional.of(now);
            next.message = why;
        });
    }

    /** The tool as a few words: {@code reading pom.xml}, {@code searching TODO}. */
    static String doing(AgentEvent.ToolUsed tool) {
        String name = oneLine(tool.name());
        String detail = oneLine(tool.detail());
        String verb = switch (name.toLowerCase(Locale.ROOT)) {
            case "read" -> "reading";
            case "grep" -> "searching";
            case "glob", "find" -> "finding";
            case "ls", "list" -> "listing";
            default -> "using " + name;
        };
        return detail.isEmpty() ? verb : verb + " " + detail;
    }

    /** Text from the agent on one line, cleaned of what the terminal would act on. */
    private static String oneLine(String text) {
        return TerminalText.clean(text == null ? "" : text).strip().replaceAll("\\s+", " ");
    }

    @Override
    public String title() {
        return (first.isBlank() ? question : first).strip().lines().findFirst().orElse("");
    }

    /** The first line of the last question. */
    public String firstLine() {
        return question.strip().lines().findFirst().orElse("");
    }

    /** The answer as it is copied: cleaned already, without the blank lines around it. */
    public String copied() {
        return answer.strip();
    }

    /** Minutes and seconds: {@code 0:42}, {@code 12:05}, or hours past an hour. */
    static String clock(Duration spent) {
        long seconds = spent.toSeconds();
        if (seconds >= 3600) {
            return "%d:%02d:%02d".formatted(seconds / 3600, seconds / 60 % 60, seconds % 60);
        }
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    /**
     * One line for the row above the status bar, which announces a run that ended until the user saw it. {@code ;}
     * opens the agents screen from any screen, with the cursor on it.
     */
    public String summary(Instant now) {
        String about = " about " + repo.fullName();
        return switch (status) {
            case STARTING, WORKING ->
                "⋯ " + kind.title() + " is answering" + about
                        + elapsed(now).map(spent -> " · " + clock(spent)).orElse("")
                        + (doing.isEmpty() ? "" : " · " + doing) + " · ; agents";
            case NEEDS_YOU -> "? " + kind.title() + " needs you" + about + " · ; agents";
            case DONE -> "✓ " + kind.title() + " answered" + about + " · ; reads it";
            case FAILED -> "✗ " + message + " · ; agents";
            case STOPPED -> "! " + kind.title() + " was stopped · ; agents";
        };
    }
}
