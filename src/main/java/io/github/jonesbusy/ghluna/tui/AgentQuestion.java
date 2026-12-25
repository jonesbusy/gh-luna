package io.github.jonesbusy.ghluna.tui;

import io.github.jonesbusy.ghluna.agent.AgentEvent;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * One run of a coding agent that gh-luna started, and what came back: today always a question ({@link RunKind}), and the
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
 * @param question what the user typed last
 * @param started when that question was asked
 * @param answer its answer so far, Markdown
 * @param doing what the agent does now, such as {@code reading pom.xml}; empty when it writes or once it ended
 * @param message why it failed or stopped, empty otherwise
 * @param seen whether its end was on screen in the popup: until then, the status line says it ended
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
        String question,
        Instant started,
        Status status,
        String answer,
        String doing,
        Optional<Instant> ended,
        String message,
        boolean seen) {

    /** A question that ended and what came back, whole or not, before the follow-up. */
    public record Exchange(String question, String answer) {}

    /**
     * What a run is. A question answers once, read-only, and its answer shows in gh-luna. A session (#470) will be the
     * user's own agent in a terminal of the backend, listed beside the questions.
     */
    public enum RunKind {
        QUESTION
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
    }

    static AgentQuestion asked(long id, RepoRef repo, Path folder, AgentKind kind, String question, Instant now) {
        return new AgentQuestion(
                id,
                id,
                RunKind.QUESTION,
                repo,
                folder,
                kind,
                List.of(),
                Optional.empty(),
                question,
                now,
                Status.STARTING,
                "",
                "",
                Optional.empty(),
                "",
                false);
    }

    /** Whether the conversation can go on: the question ended, and the agent said how to continue it. */
    public boolean continuable() {
        return !running() && session.isPresent();
    }

    /** The next question of the same conversation, under a {@code turn} of its own. */
    AgentQuestion followedUp(long turn, String next, Instant now) {
        List<Exchange> before = new ArrayList<>(earlier);
        before.add(new Exchange(question, answer));
        return new AgentQuestion(
                id,
                turn,
                runKind,
                repo,
                folder,
                kind,
                before,
                session,
                next,
                now,
                Status.STARTING,
                "",
                "",
                Optional.empty(),
                "",
                false);
    }

    /** Whether the agent may still answer: it counts against {@link AgentState#MAX_RUNNING}. */
    public boolean running() {
        return status == Status.STARTING || status == Status.WORKING || status == Status.NEEDS_YOU;
    }

    /** Whether the run waits for the user: such runs come first on the agents screen. */
    public boolean needsYou() {
        return status == Status.NEEDS_YOU;
    }

    /** What the run works on, as the agents screen names it: {@code owner/name}. */
    public String subject() {
        return repo.fullName();
    }

    /** How long it ran, or has run until {@code now}. */
    public Duration elapsed(Instant now) {
        Duration spent = Duration.between(started, ended.orElse(now));
        return spent.isNegative() ? Duration.ZERO : spent;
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
                changed(Optional.of(begun.id()), Status.WORKING, answer, doing, ended, message, seen);
            case AgentEvent.TextAdded added ->
                changed(session, Status.WORKING, answer + TerminalText.clean(added.text()), "", ended, message, seen);
            case AgentEvent.ToolUsed tool ->
                changed(session, Status.WORKING, answer, doing(tool), ended, message, seen);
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
        return changed(session, status, answer, doing, ended, message, true);
    }

    private AgentQuestion changed(
            Optional<String> session,
            Status status,
            String answer,
            String doing,
            Optional<Instant> ended,
            String message,
            boolean seen) {
        return new AgentQuestion(
                id, turn, runKind, repo, folder, kind, earlier, session, question, started, status, answer, doing,
                ended, message, seen);
    }

    private AgentQuestion ending(Status value, String why, Instant now) {
        return changed(session, value, answer, "", Optional.of(now), why, seen);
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

    /** The first line of the question, for a title or the status line. */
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
                "⋯ " + kind.title() + " is answering" + about + " · " + clock(elapsed(now))
                        + (doing.isEmpty() ? "" : " · " + doing) + " · ; agents";
            case NEEDS_YOU -> "? " + kind.title() + " needs you" + about + " · ; agents";
            case DONE -> "✓ " + kind.title() + " answered" + about + " · ; reads it";
            case FAILED -> "✗ " + message + " · ; agents";
            case STOPPED -> "! " + kind.title() + " was stopped · ; agents";
        };
    }
}
