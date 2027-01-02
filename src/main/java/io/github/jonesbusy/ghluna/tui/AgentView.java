package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.dialog;
import static dev.tamboui.toolkit.Toolkit.stack;
import static io.github.jonesbusy.ghluna.tui.AppView.DETAIL_ROWS;
import static io.github.jonesbusy.ghluna.tui.AppView.TILE_ROWS;
import static io.github.jonesbusy.ghluna.tui.AppView.age;
import static io.github.jonesbusy.ghluna.tui.AppView.bodyTextWidth;
import static io.github.jonesbusy.ghluna.tui.AppView.confirmWidth;
import static io.github.jonesbusy.ghluna.tui.AppView.cut;
import static io.github.jonesbusy.ghluna.tui.AppView.fit;
import static io.github.jonesbusy.ghluna.tui.AppView.indented;
import static io.github.jonesbusy.ghluna.tui.AppView.line;
import static io.github.jonesbusy.ghluna.tui.AppView.lineElement;
import static io.github.jonesbusy.ghluna.tui.AppView.lines;
import static io.github.jonesbusy.ghluna.tui.AppView.linkHints;
import static io.github.jonesbusy.ghluna.tui.AppView.pad;
import static io.github.jonesbusy.ghluna.tui.AppView.padLeft;
import static io.github.jonesbusy.ghluna.tui.AppView.padded;
import static io.github.jonesbusy.ghluna.tui.AppView.plural;
import static io.github.jonesbusy.ghluna.tui.AppView.readerWidth;
import static io.github.jonesbusy.ghluna.tui.AppView.textLinksHints;
import static io.github.jonesbusy.ghluna.tui.AppView.window;
import static io.github.jonesbusy.ghluna.tui.AppView.windowStart;
import static io.github.jonesbusy.ghluna.tui.AppView.wrap;

import dev.tamboui.style.Style;
import dev.tamboui.text.CharWidth;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.Column;
import io.github.jonesbusy.ghluna.agent.AgentKind;
import io.github.jonesbusy.ghluna.agent.AgentTrust;
import io.github.jonesbusy.ghluna.agent.ModelChoice;
import io.github.jonesbusy.ghluna.agent.Quota;
import io.github.jonesbusy.ghluna.git.TaskWork;
import io.github.jonesbusy.ghluna.github.CloudRun;
import io.github.jonesbusy.ghluna.github.CloudSession;
import io.github.jonesbusy.ghluna.github.Commit;
import io.github.jonesbusy.ghluna.tui.AgentPopup.Destination.Place;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The coding agents as {@link AppView} draws them: their screen, their popup, their confirmations, and the hints of each.
 * Pure as the rest of the view is.
 */
final class AgentView {

    private final Theme theme;

    /** The parts every screen shares: tiles, popups, chips. */
    private final AppView view;

    AgentView(Theme theme, AppView view) {
        this.theme = theme;
        this.view = view;
    }

    // Agents screen

    /** Columns of the state on the agents screen: the symbol, the longest word ({@code needs you}) and a space. */
    private static final int AGENT_STATE_WIDTH = 12;

    /** Columns of the agent's name: the longest, {@code Claude Code}, and a space. */
    private static final int AGENT_NAME_WIDTH = 12;

    /** Columns of the time: a run's clock up to {@code 9:59:59}, or how long ago it ended. */
    private static final int AGENT_TIME_WIDTH = 8;

    /** Columns of how it works: the longest, {@code review}, and a space. */
    private static final int AGENT_MODE_WIDTH = 7;

    /** Below this many columns how it works goes: the tile under the list says it. */
    private static final int AGENT_MODE_FROM = 100;

    /** Below this many columns the agent's name goes: the state, the repository and the question matter more. */
    private static final int AGENT_NAME_FROM = 70;

    /**
     * The agents screen: why none can start or what the last key said, the runs, then the one under the cursor in
     * full. It reads the runs as they are, so a row changes in place when its run does. The agents tab of a repository
     * is the same, with the runs of that repository alone.
     */
    Column agentsScreen(AgentRuns agents, int bodyRows, int inner, Instant now) {
        AgentList list = agents.list();
        List<Element> parts = new ArrayList<>();
        List<Line> status = new ArrayList<>();
        if (list.note().isPresent()) {
            status.add(Line.from(Span.raw(" ")).append(view.noteLine(list.note().get())));
        } else if (list.unavailable().isPresent()) {
            status.add(Line.from(
                    Span.styled(" ! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.raw(list.unavailable().get())));
            status.add(line("   No agent can start here. The runs before and their answers stay.", theme.label()));
        }
        agents.agents()
                .cloud()
                .failure()
                .ifPresent(why -> status.add(
                        line(cut(" ✦ Copilot on GitHub could not be read: " + agentText(why), inner), theme.label())));
        int free = bodyRows;
        for (Line line : status) {
            parts.add(lineElement(line));
            free--;
        }
        List<AgentRow> rows = agents.rows();
        Optional<AgentRow> selected = list.selected(rows);
        boolean showDetail = selected.isPresent() && free - DETAIL_ROWS >= 1 + TILE_ROWS;
        int room = Math.max(1, free - (showDetail ? DETAIL_ROWS : 0) - TILE_ROWS);
        List<Line> lines = new ArrayList<>();
        ListFilter filter = list.filter();
        if (rows.isEmpty()) {
            lines.add(
                    agents.allRows().isEmpty()
                            ? line(
                                    "No agent asked " + (agents.repo().isPresent() ? "here " : "")
                                            + "yet. n asks one about a cloned repository.",
                                    theme.label())
                            : line("Nothing matches \"" + filter.keyword() + "\".", theme.label()));
        } else {
            int cursor = list.index(rows);
            int shown = Math.max(1, room - (filter.active() ? 1 : 0));
            int start = windowStart(rows.size(), cursor, shown);
            // As wide as the longest number listed, in sight or not: scrolling moves no column
            int itemWidth = rows.stream()
                    .mapToInt(row -> itemNumber(row).length())
                    .max()
                    .orElse(0);
            // Only the rows in sight are laid out
            for (int index = start; index < Math.min(rows.size(), start + shown); index++) {
                lines.add(agentRow(rows.get(index), index == cursor, list.marked(), itemWidth, inner, now));
            }
        }
        if (filter.active()) {
            lines.add(0, view.filterLine(filter.keyword(), filter.typing(), AgentList.QUALIFIERS, inner));
        }
        parts.add(view.tile("Agents", agentsNote(agents, rows), true, lines(lines))
                .fill());
        if (showDetail) {
            parts.add(
                    switch (selected.get()) {
                        case AgentQuestion run -> agentDetail(run, now);
                        case ResumedRow row -> resumedDetail(row);
                        case CloudRow row -> cloudDetail(row, now);
                    });
        }
        return column(parts.toArray(Element[]::new)).fill();
    }

    /** The count after the tile's title, how many the screen keeps at most, and the order when not the default. */
    private static String agentsNote(AgentRuns agents, List<AgentRow> rows) {
        int all = agents.allRows().size();
        String count = agents.list().filter().keyword().isEmpty() ? String.valueOf(all) : rows.size() + " of " + all;
        List<CloudRow> cloud = agents.cloud();
        long running =
                agents.running() + cloud.stream().filter(CloudRow::running).count();
        long waiting =
                agents.needingYou() + cloud.stream().filter(CloudRow::needsYou).count();
        String needing = (running == 0 ? "" : " · " + running + " running")
                + (waiting == 0 ? "" : " · " + waiting + " needs you")
                + (cloud.isEmpty() ? "" : " · " + cloud.size() + " on GitHub")
                + (agents.agents().cloud().loading() ? " · ⋯ GitHub" : "");
        AgentSort sort = agents.list().sort();
        String marked = agents.list().marked().isEmpty()
                ? ""
                : " · " + agents.list().marked().size() + " marked";
        return count + marked + needing + " · keeps " + AgentState.MAX_KEPT
                + (sort == AgentSort.NEEDS_YOU ? "" : " · " + sort.label().toLowerCase(Locale.ROOT));
    }

    /**
     * The cursor and the mark, the state in a symbol and a word, the agent, how it works, the repository, the issue or
     * the pull request, the first question, and how long it has run or how long ago it ended. Every part reads
     * without colour.
     *
     * @param itemWidth the columns of the longest number of the list, zero when no row has one
     */
    private Line agentRow(AgentRow run, boolean selected, Set<Long> marks, int itemWidth, int inner, Instant now) {
        boolean moded = inner >= AGENT_MODE_FROM;
        boolean named = inner >= AGENT_NAME_FROM;
        int repoWidth = Math.min(26, Math.max(12, inner / 4));
        int fixed = 2
                + AGENT_STATE_WIDTH
                + (named ? AGENT_NAME_WIDTH : 0)
                + (moded ? AGENT_MODE_WIDTH : 0)
                + repoWidth
                + (itemWidth == 0 ? 0 : itemWidth + 1)
                + AGENT_TIME_WIDTH;
        int questionWidth = Math.max(1, inner - fixed);
        String time = switch (run) {
            case AgentQuestion asked ->
                asked.running()
                        ? asked.elapsed(now).map(AgentQuestion::clock).orElse("")
                        : asked.ended().map(at -> age(at, now)).orElse("");
            // Herdr does not say since when
            case ResumedRow _ -> "";
            case CloudRow row ->
                row.running()
                        ? AgentQuestion.clock(Duration.between(row.run().created(), now))
                        : age(row.run().updated(), now);
        };
        // Where it runs always shows, also when the column of the agent goes
        String title = !named && run instanceof CloudRow ? "✦ " + run.title() : run.title();
        List<Span> spans = new ArrayList<>();
        spans.add(view.marker(selected, marks.contains(run.id())));
        spans.add(Span.styled(
                pad(run.status().symbol() + " " + run.stateWord(), AGENT_STATE_WIDTH), agentStyle(run.status())));
        if (named) {
            spans.add(Span.styled(pad(fit(run.agentName(), AGENT_NAME_WIDTH - 1), AGENT_NAME_WIDTH), theme.label()));
        }
        if (moded) {
            spans.add(Span.styled(pad(run.mode(), AGENT_MODE_WIDTH), theme.label()));
        }
        spans.add(Span.styled(
                fit(TerminalText.clean(run.subject()), repoWidth - 1) + " ", Style.EMPTY.fg(theme.reference())));
        if (itemWidth > 0) {
            spans.add(Span.styled(pad(itemNumber(run), itemWidth + 1), Style.EMPTY.fg(theme.reference())));
        }
        spans.add(Span.styled(
                fit(agentText(title), questionWidth - 1) + " ", run.running() ? Style.EMPTY.bold() : Style.EMPTY));
        spans.add(Span.styled(padLeft(time, AGENT_TIME_WIDTH), theme.label()));
        return view.selectable(spans, selected, inner);
    }

    private static String itemNumber(AgentRow run) {
        return run.about().map(item -> "#" + item.number()).orElse("");
    }

    /** The run under the cursor in full: its question, the agent and the folder, and how it stands. */
    private Element agentDetail(AgentQuestion run, Instant now) {
        String reason = run.failureReason();
        String stands = !reason.isBlank() ? agentState(run, now) + " · " + reason : agentState(run, now);
        if (!run.running() || !reason.isBlank()) {
            stands += run.undelivered().map(text -> " · " + text).orElse("");
        }
        stands += run.worktreeNote().map(text -> " · " + text).orElse("");
        List<Line> lines;
        if (run.task().isEmpty()) {
            lines = List.of(
                    Line.from(Span.styled(agentText(run.title()), Style.EMPTY.bold())),
                    Line.from(
                            Span.styled(run.kind().title() + " · ", theme.label()),
                            Span.styled(TerminalText.clean(run.subject()), Style.EMPTY.fg(theme.reference())),
                            Span.styled(
                                    run.runKind().context().isEmpty()
                                            ? ""
                                            : " · "
                                                    + TerminalText.clean(
                                                            run.runKind().context()),
                                    theme.label()),
                            Span.styled(" · " + TerminalText.clean(run.folder().toString()), theme.label())),
                    Line.from(Span.styled(TerminalText.clean(stands), agentStyle(run.status()))));
        } else {
            var task = run.task().get();
            lines = List.of(
                    line(
                            task.label() + " · "
                                    + run.opened()
                                            .map(pull -> "PR #" + pull.number() + " · ")
                                            .orElse("")
                                    + task.branch(),
                            theme.label()),
                    line(task.folder().toString(), Style.EMPTY),
                    line(stands, agentStyle(run.status())));
        }
        return view.tile("Run", "", false, cut(Text.from(lines.toArray(Line[]::new))))
                .length(DETAIL_ROWS);
    }

    private Element resumedDetail(ResumedRow row) {
        return view.tile(
                        "Run",
                        "",
                        false,
                        cut(Text.from(
                                Line.from(
                                        Span.styled(row.agentName() + " · ", theme.label()),
                                        Span.styled(agentText(row.subject()), Style.EMPTY.fg(theme.reference())),
                                        Span.styled(" · " + agentText(row.place()), theme.label())),
                                line(TerminalText.clean(row.agent().worktree().toString()), Style.EMPTY),
                                Line.from(
                                        Span.styled(
                                                row.status().symbol() + " " + row.stateWord(),
                                                agentStyle(row.status())),
                                        Span.styled(" · resumed by you, shown only", theme.label())))))
                .length(DETAIL_ROWS);
    }

    private static String origin(CloudRow row) {
        return row.originKnown()
                ? " · runs on GitHub, not on this machine"
                : " · on GitHub, or a synced Copilot CLI session";
    }

    private Element cloudDetail(CloudRow row, Instant now) {
        CloudRun run = row.run();
        String link = run.pull()
                .map(pull -> "PR #" + pull.ref().number() + " " + pullStanding(pull))
                .or(() -> run.branch().map(name -> "branch " + name))
                .orElse("no pull request");
        return view.tile(
                        "Run",
                        "",
                        false,
                        cut(Text.from(
                                Line.from(Span.styled(agentText(row.firstLine()), Style.EMPTY.bold())),
                                Line.from(
                                        Span.styled(row.place() + " · ", theme.label()),
                                        Span.styled(agentText(row.subject()), Style.EMPTY.fg(theme.reference())),
                                        Span.styled(origin(row), theme.label())),
                                Line.from(
                                        Span.styled(cloudState(row, now), agentStyle(row.status())),
                                        Span.styled(" · " + agentText(link), theme.label())))))
                .length(DETAIL_ROWS);
    }

    /** The state of a pull request, a draft in place of an open one, then where its review stands until it closes. */
    static String pullStanding(CloudRun.Pull pull) {
        if (!pull.state().equals("open")) {
            return pull.state();
        }
        String review = AppView.reviewWords(pull.review());
        return (pull.draft() ? "draft" : "open") + (review.isEmpty() ? "" : " · " + review);
    }

    private static String cloudState(CloudRow row, Instant now) {
        return row.status().symbol() + " " + row.stateWord() + " · started "
                + since(row.run().created(), now)
                + (row.running() ? "" : " · changed " + since(row.run().updated(), now));
    }

    private static String since(Instant at, Instant now) {
        String age = age(at, now);
        return age.equals("now") ? age : age + " ago";
    }

    /** Copilot's work on GitHub in full: what it is about, then its sessions, the newest that fit. */
    private Element cloudDialog(
            CloudRow row, AgentPopup.Cloud popup, List<KeyMap.Hint> hints, int width, int height, Instant now) {
        int dialogWidth = trustWidth(width);
        int room = dialogWidth - 5;
        CloudRun run = row.run();
        List<Line> lines = new ArrayList<>();
        lines.addAll(wrap(Line.from(Span.styled(agentText(run.title()), Style.EMPTY.bold())), room));
        List<CloudSession> listed = popup.newestFirst();
        // The one session of a task says the same as the task: they share a row
        Optional<CloudSession> only = Optional.of(listed)
                .filter(all -> all.size() == 1 && all.getFirst().state() == run.state())
                .map(List::getFirst);
        lines.add(fact("Repo", Span.styled(agentText(row.subject()), Style.EMPTY.fg(theme.reference()))));
        run.pull()
                .ifPresent(pull -> lines.add(fact(
                        "PR",
                        Span.styled("#" + pull.ref().number(), Style.EMPTY.fg(theme.reference())),
                        Span.raw(" " + pullStanding(pull)))));
        run.branch().ifPresent(name -> lines.add(fact("Branch", Span.raw(agentText(name)))));
        lines.add(
                only.isPresent()
                        ? fact("State", sessionState(only.get(), now))
                        : fact("State", Span.styled(cloudState(row, now), agentStyle(row.status()))));
        if (!row.originKnown()) {
            lines.addAll(wrap(line("On GitHub, or a synced Copilot CLI session.", theme.label()), room));
        }
        only.ifPresent(session -> lines.addAll(sessionText(session, run.title(), room)));
        if (row.review()) {
            lines.addAll(wrap(
                    line(
                            switch (run.state()) {
                                case COMPLETED -> "The review itself is on the pull request.";
                                case FAILED -> "Copilot could not review it: g on the pull request asks again.";
                                case TIMED_OUT -> "Copilot gave no review within a day.";
                                case CANCELLED -> "Copilot gave no review and is no longer asked for one.";
                                default -> "The review will be on the pull request.";
                            },
                            theme.label()),
                    room));
        }
        List<Line> sessions = new ArrayList<>();
        popup.failure()
                .ifPresent(why -> sessions.addAll(wrap(
                        line("✗ Its sessions could not be read: " + agentText(why), Style.EMPTY.fg(theme.error())),
                        room)));
        if (popup.sessions().isEmpty() && popup.failure().isEmpty()) {
            sessions.add(line("⋯ Reading its sessions", theme.label()));
        }
        int first = 0;
        for (int at = 0; only.isEmpty() && at < listed.size(); at++) {
            boolean selected = listed.size() > 1 && at == popup.cursor();
            if (selected) {
                first = sessions.size();
            }
            List<Line> rows = cloudSession(listed.get(at), run.title(), room - (listed.size() > 1 ? 2 : 0), now);
            for (int part = 0; part < rows.size(); part++) {
                sessions.add(
                        listed.size() == 1
                                ? rows.get(part)
                                : Line.from(Span.raw(selected && part == 0 ? "› " : "  "))
                                        .append(rows.get(part)));
            }
        }
        if (!sessions.isEmpty()) {
            lines.add(Line.empty());
            // A short screen keeps its rows for the sessions themselves
            if (listed.size() > 1 && sessions.size() < height - 8 - lines.size()) {
                lines.add(line(listed.size() + " sessions, newest first", theme.label()));
            }
            int fits = Math.max(1, height - 8 - lines.size());
            if (sessions.size() > fits) {
                // The session under the cursor stays in sight
                int start = Math.clamp(first, 0, sessions.size() - fits + 1);
                lines.addAll(sessions.subList(start, start + fits - 1));
                lines.add(line("… o shows them all on GitHub", theme.label()));
            } else {
                lines.addAll(sessions);
            }
        }
        List<Element> rows = new ArrayList<>();
        lines.add(Line.empty());
        lines.add(popupKeys(hints, room));
        lines.forEach(each -> rows.add(lineElement(padded(each))));
        return view.popup(" ✦ " + row.place() + " ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** Whether Enter can follow the session under the cursor: GitHub CLI needs its exact id and its repository. */
    static boolean logReadable(CloudRow row, AgentPopup.Cloud popup) {
        return row.run().repo().isPresent()
                && popup.selected()
                        .filter(session -> CloudLogs.validSession(session.id()))
                        .isPresent();
    }

    /** Rows of a session's log: the popup less its borders, the session, where it stands and the keys. */
    static int cloudLogRows(int height) {
        return Math.max(1, height - 7);
    }

    /** What a session writes, on its last lines until the user scrolls up. */
    private Element cloudLogDialog(AgentPopup.CloudLog log, List<KeyMap.Hint> hints, int width, int height) {
        int room = agentTextWidth(width);
        int visible = cloudLogRows(height);
        CloudSession session = log.session();
        List<Line> text = new ArrayList<>();
        String position = "";
        if (log.lines().isEmpty()) {
            Line said = log.failure()
                    .map(why -> line("✗ " + agentText(why), Style.EMPTY.fg(theme.error())))
                    .orElseGet(() -> line(
                            log.running() ? "⋯ Asking GitHub CLI for the log" : "The session wrote nothing",
                            theme.label()));
            wrap(said, room).forEach(row -> text.add(padded(row)));
        } else {
            List<LogText.Row> rows = LogText.layout(log.lines(), room).rows();
            int last = Math.max(0, rows.size() - visible);
            int start = log.following() ? last : Math.min(log.scroll(), last);
            int end = Math.min(rows.size(), start + visible);
            rows.subList(start, end).forEach(row -> text.add(padded(line(row.text(), Style.EMPTY))));
            position = rows.size() > visible ? " · lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
        }
        String stands;
        if (log.failure().isPresent()) {
            stands = "✗ "
                    + (log.lines().isEmpty()
                            ? "No log"
                            : agentText(log.failure().get()));
        } else if (!log.running()) {
            stands = "End of the log";
        } else {
            stands = log.following() ? "⋯ Following" : "⋯ end goes to the newest lines";
        }
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(padded(line(
                fit(CloudRow.word(session.state()) + " · " + agentText(session.name()), room), Style.EMPTY.bold()))));
        elements.add(lines(text, visible));
        elements.add(lineElement(padded(line(fit(stands + position, room), theme.label()))));
        elements.add(lineElement(padded(popupKeys(hints, room))));
        return view.popup(" ✦ Session log ", elements).width(readerWidth(width)).length(height - 2);
    }

    /** One row of a session's details, its name in the label column. */
    private Line fact(String label, Span... value) {
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(pad(label, 8), theme.label()));
        spans.addAll(List.of(value));
        return Line.from(spans);
    }

    private List<Line> cloudSession(CloudSession session, String task, int room, Instant now) {
        List<Line> lines = new ArrayList<>();
        lines.add(Line.from(sessionState(session, now)));
        lines.addAll(sessionText(session, task, room));
        return lines;
    }

    /** How a session stands or ended, in how long, when it started and its model. */
    private Span[] sessionState(CloudSession session, Instant now) {
        AgentQuestion.Status status = CloudRow.status(session.state());
        String took = session.completed()
                .map(end -> " in " + AgentQuestion.clock(Duration.between(session.created(), end)))
                .orElse("");
        return new Span[] {
            Span.styled(status.symbol() + " " + CloudRow.word(session.state()) + took, agentStyle(status)),
            Span.styled(
                    " · started " + since(session.created(), now)
                            + (session.model().isEmpty() ? "" : " · model " + agentText(session.model())),
                    theme.label())
        };
    }

    /** The name of a session, unless it is the one of its task, then why it failed. */
    private List<Line> sessionText(CloudSession session, String task, int room) {
        List<Line> lines = new ArrayList<>();
        if (!session.name().isBlank() && !session.name().strip().equals(task.strip())) {
            lines.add(line("  " + cut(agentText(session.name()), room - 2), Style.EMPTY));
        }
        if (!session.error().isBlank()) {
            lines.addAll(wrap(line("  " + agentText(session.error()), Style.EMPTY.fg(theme.error())), room));
        }
        return lines;
    }

    /** Text from outside on one row of the agents screen: escape sequences go whole, then what is left unsafe. */
    static String agentText(String text) {
        return TerminalText.clean(TerminalText.withoutEscapes(text));
    }

    /** Where Esc goes from the agents screen, as its hint names it. */
    private static String backName(AgentList.Back back, AppState state) {
        return switch (back.target(Optional.ofNullable(state.open()).map(open -> open.repo()))) {
            case PROFILE -> "profile";
            case DASHBOARD, AGENTS -> "dashboard";
            case INBOX -> "inbox";
            case SEARCH -> "search";
            case FEED -> "feed";
            case PICKER -> "repos";
            case REPOSITORY -> "repository";
        };
    }

    /** How many of the files a worktree loses the second confirmation names. */
    private static final int LOST_NAMES = 3;

    /** The files a worktree takes with it, the first few by name. */
    private static String lostFiles(List<String> files) {
        if (files.isEmpty()) {
            return "Git keeps it unless forced: it may hold changes, or submodules.";
        }
        String names = files.stream()
                .limit(LOST_NAMES)
                .map(name -> cut(agentText(name), TRUST_NAME_COLUMNS))
                .collect(Collectors.joining(", "));
        return plural(String.valueOf(files.size()), "file") + " changed or untracked: " + names
                + (files.size() > LOST_NAMES ? " and " + (files.size() - LOST_NAMES) + " more" : "");
    }

    /** The checkbox of the worktrees of {@code removals}, then what goes with them once ticked. */
    private List<Line> worktreeBox(List<AgentQuestion> removals, WorktreeChoice choice) {
        boolean ticked = choice.mode() != WorktreeChoice.Mode.KEEP;
        long worktrees = removals.stream().filter(AgentQuestion::hasWorktree).count();
        List<Line> said = new ArrayList<>();
        said.add(Line.empty());
        said.add(Line.from(
                AppView.checkbox(ticked),
                Span.raw(
                        removals.size() == 1
                                ? "Delete the worktree too"
                                : "Delete " + plural(String.valueOf(worktrees), "worktree") + " too")));
        if (ticked) {
            Style warning = Style.EMPTY.fg(theme.warning());
            said.add(line("A worktree takes its ignored files and Herdr tabs.", warning));
            said.add(line(
                    removals.size() == 1
                            ? "Uncommitted work is asked about first."
                            : "One with uncommitted work stays.",
                    warning));
        }
        return said;
    }

    /** The Herdr tabs that close with {@code removals}, on one line, or none. */
    private List<Line> closedTabs(List<AgentQuestion> removals) {
        long tabs = removals.stream().filter(AgentQuestion::tabOpen).count();
        return tabs == 0
                ? List.of()
                : List.of(line(
                        "This closes " + tabs + (tabs == 1 ? " Herdr tab" : " Herdr tabs")
                                + " with the agents in them.",
                        theme.label()));
    }

    /** What a merge leaves behind: the branch, the sessions and the worktree to tick, then what goes with them. */
    Element cleanUpDialog(PullPopup.CleanUp cleanUp, int number, int width, int height) {
        int dialogWidth = confirmWidth(width);
        int inner = dialogWidth - 4;
        List<AgentQuestion> sessions = cleanUp.sessionsTicked();
        List<Line> said = new ArrayList<>();
        if (cleanUp.branchTicked()) {
            said.add(line("GitHub can restore the branch.", theme.label()));
        }
        if (!sessions.isEmpty()) {
            said.add(line("gh-luna cannot bring back the answers of a session.", theme.label()));
            said.addAll(closedTabs(sessions));
        }
        if (cleanUp.worktreeTicked()) {
            Style warning = Style.EMPTY.fg(theme.warning());
            said.add(line("A worktree takes its ignored files and Herdr tabs.", warning));
            said.add(line("One with uncommitted work stays.", warning));
        }
        List<Element> after = new ArrayList<>();
        after.add(lineElement(Line.empty()));
        said.forEach(each -> wrap(each, inner - 1).forEach(row -> after.add(lineElement(padded(row)))));
        if (after.size() > 1) {
            after.add(lineElement(Line.empty()));
        }
        after.add(lineElement(padded(Line.from(
                Span.styled(" space ", theme.keyChip()),
                Span.styled(" tick   ", theme.keyLabel()),
                Span.styled(" enter ", theme.keyChip()),
                Span.styled(cleanUp.ticked().isEmpty() ? " close   " : " delete   ", theme.keyLabel()),
                Span.styled(" esc ", theme.keyChip()),
                Span.styled(" keep all", theme.keyLabel())))));

        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(padded(view.questionLine("Delete what the pull request leaves behind?"))));
        // The borders and the question, and the rows around the popup
        int visible = Math.min(cleanUp.rows(), Math.max(1, height - 5 - after.size()));
        int start = AppView.windowStart(cleanUp.rows(), cleanUp.cursor(), visible);
        for (int row = start; row < start + visible; row++) {
            boolean selected = row == cleanUp.cursor();
            rows.add(lineElement(view.selectable(
                    List.of(
                            view.marker(selected),
                            AppView.checkbox(cleanUp.ticked().contains(row)),
                            Span.raw(fit(cleanUpRow(cleanUp, row), inner - 6))),
                    selected,
                    inner)));
        }
        rows.addAll(after);
        return view.popup(" Merged #" + number + " ", rows)
                .borderColor(cleanUp.ticked().isEmpty() ? theme.accent() : theme.error())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    private static String cleanUpRow(PullPopup.CleanUp cleanUp, int row) {
        if (row < cleanUp.firstSession()) {
            return "branch    " + cleanUp.branch().orElseThrow();
        }
        if (row == cleanUp.worktreeRow()) {
            List<AgentQuestion> owners = cleanUp.withWorktree();
            return "worktree  "
                    + (owners.size() == 1
                            ? agentText(owners.getFirst()
                                    .task()
                                    .orElseThrow()
                                    .folder()
                                    .getFileName()
                                    .toString())
                            : "of " + owners.size() + " sessions");
        }
        AgentQuestion run = cleanUp.sessions().get(row - cleanUp.firstSession());
        return "session   " + run.kind().title() + " · " + agentText(run.title());
    }

    /** A task to stop on GitHub, or Copilot's sessions off the list, which deletes the tasks there. */
    Element cloudConfirmation(AgentList.Change change, List<CloudRow> hidden, int width) {
        List<Line> question = new ArrayList<>();
        if (change == AgentList.Change.STOP) {
            CloudRow row = hidden.getFirst();
            question.add(view.questionLine("Stop Copilot on GitHub, in " + agentText(row.subject()) + "?"));
            question.add(line("Branch " + agentText(row.run().branch().orElse("")), theme.label()));
            question.add(line("Pushed commits, the pull request and the assignment stay.", theme.label()));
            question.add(line("“" + agentText(row.firstLine()) + "”", theme.label()));
            return view.confirmation(question, List.of(), KeyMap.KEEP_RUNNING, false, width);
        }
        long tasks = hidden.stream().filter(CloudRow::deletable).count();
        long reviews = hidden.size() - tasks;
        if (reviews == 0) {
            question.add(view.questionLine(
                    tasks == 1
                            ? "Delete this Copilot task on GitHub, for good?"
                            : "Delete " + tasks + " Copilot tasks on GitHub, for good?"));
            question.add(line("This cannot be undone, here or on GitHub.", Style.EMPTY.fg(theme.warning())));
        } else {
            question.add(view.questionLine(
                    hidden.size() == 1
                            ? "Remove this Copilot review from the list?"
                            : "Remove " + hidden.size() + " Copilot sessions from the list?"));
            if (tasks > 0) {
                question.add(line(deleting(tasks) + ".", Style.EMPTY.fg(theme.warning())));
            }
            question.add(line("Reviews are kept on GitHub. One that changes there shows again.", theme.label()));
        }
        if (hidden.size() == 1) {
            question.add(line("“" + agentText(hidden.getFirst().firstLine()) + "”", theme.label()));
        }
        return view.confirmation(question, List.of(), "cancel", tasks > 0, width);
    }

    private static String deleting(long tasks) {
        return plural(String.valueOf(tasks), "task") + " deleted on GitHub for good";
    }

    /** @param hidden Copilot's sessions on GitHub that leave the list with the runs */
    Element agentConfirmation(
            AgentQuestion named,
            List<AgentQuestion> removals,
            WorktreeChoice choice,
            List<CloudRow> hidden,
            int width) {
        List<Line> question = new ArrayList<>();
        String esc = "cancel";
        String agent = named.kind().title();

        if (removals.size() > 1) {
            question.add(view.questionLine("Remove " + removals.size() + " marked runs and their answers?"));
            question.addAll(closedTabs(removals));
            question.add(line("Runs that changed since confirmation opened will stay.", theme.label()));
        } else if (removals.isEmpty()) {
            question.add(view.questionLine("Stop " + agent + " answering about " + named.subject() + "?"));
            question.add(line("What came so far stays on the agents screen.", theme.label()));
            esc = KeyMap.KEEP_RUNNING;
        } else if (named.task().isPresent()) {
            var task = named.task().get();
            boolean discarding = choice.mode() == WorktreeChoice.Mode.DISCARD;
            if (!named.hasWorktree()) {
                question.add(view.questionLine("Remove task? Its worktree is gone already."));
            } else if (discarding) {
                question.add(view.questionLine("Delete the worktree with its uncommitted work, for good?"));
            } else if (!named.tabOpen()) {
                question.add(view.questionLine("Remove task?"));
            } else if (named.status() == AgentQuestion.Status.FAILED) {
                question.add(view.questionLine("Forget failed task? Only a verified idle tab closes."));
            } else {
                question.add(view.questionLine("Remove task and close its Herdr tab?"));
            }
            question.add(line(task.folder().toString(), Style.EMPTY));
            if (discarding) {
                question.add(line(lostFiles(choice.lost()), Style.EMPTY.fg(theme.warning())));
                question.add(line(
                        "Its ignored files go too, and every tab of its Herdr workspace closes.",
                        Style.EMPTY.fg(theme.warning())));
            }
            question.add(line("Keep branch " + task.branch(), theme.label()));
        } else if (named.tabOpen()) {
            question.add(view.questionLine("Remove the conversation with " + agent + " about " + named.subject()
                    + " and close its Herdr tab?"));
            question.add(line(
                    "The tab closes with " + agent + " in it. " + agent
                            + " keeps its own history of the conversation; gh-luna cannot bring it back here.",
                    theme.label()));
        } else {
            question.add(view.questionLine(
                    "Remove the run of " + agent + " about " + named.subject() + ", with its answer?"));
            question.add(line("gh-luna cannot bring it back: y copies the answer first.", theme.label()));
        }
        if (removals.size() <= 1) {
            question.add(line(
                    "\u201c" + agentText(named.title())
                            + ((named.first().isBlank() ? named.question() : named.first())
                                            .strip()
                                            .contains("\n")
                                    ? " …"
                                    : "")
                            + "\u201d",
                    theme.label()));
        }
        if (!hidden.isEmpty()) {
            long tasks = hidden.stream().filter(CloudRow::deletable).count();
            question.add(line(
                    "Also off the list: " + plural(String.valueOf(hidden.size()), "Copilot session") + ", "
                            + (tasks == 0 ? "kept on GitHub." : deleting(tasks) + "."),
                    tasks == 0 ? theme.label() : Style.EMPTY.fg(theme.warning())));
        }
        List<Span> middle = List.of();
        if (WorktreeChoice.offered(removals, choice)) {
            question.addAll(worktreeBox(removals, choice));
            middle = List.of(Span.styled(" space ", theme.keyChip()), Span.styled(" tick   ", theme.keyLabel()));
        }
        return view.confirmation(question, middle, esc, true, width);
    }

    // Coding agents

    /** Columns of text in the agent popup, for the question and the answer alike. */
    static int agentTextWidth(int width) {
        return bodyTextWidth(width);
    }

    /**
     * Rows of the question being typed: the popup less its borders, the subject, the mode, the footer, and the rows that
     * say what a mode does and which log or diff goes.
     */
    static int agentEditorRows(AgentPopup.Asking asking, int height) {
        if (asking.onThread()) {
            return Math.clamp(threadRows(height) / 3, 1, 4);
        }
        return Math.max(
                1,
                height
                        - 7
                        - modelRows(asking)
                        - (asking.switchable() ? 1 : 0)
                        - (asking.onJob() || asking.sumsUp() ? 1 : 0));
    }

    /**
     * Rows the question and the preview of a review thread share: the popup less its borders, the thread, its revision,
     * what goes, the mode, the model, the preview's heading and the footer.
     */
    private static int threadRows(int height) {
        return Math.max(2, height - 11);
    }

    /** A new question names its model; a reply keeps that of its conversation. */
    private static int modelRows(AgentPopup.Asking asking) {
        return asking.follows().isEmpty() ? 1 : 0;
    }

    /** Rows of the preview of a review thread, under the question. */
    static int agentPreviewRows(int height) {
        return Math.max(1, threadRows(height) - Math.clamp(threadRows(height) / 3, 1, 4));
    }

    static int agentPreviewWidth(int width) {
        return Math.max(8, agentTextWidth(width) - 1);
    }

    /** Rows of the answer: the popup less its borders, the state, the question and the footer. */
    static int agentAnswerRows(int height) {
        return Math.max(1, height - 7);
    }

    /** The most rows the reason of a failure takes, so the answer above it keeps most of the popup. */
    static final int AGENT_REASON_ROWS = 3;

    /**
     * Why a run failed, wrapped to the popup and cut to {@link #AGENT_REASON_ROWS}, with an ellipsis when cut. It stays
     * above the answer at any scroll, before the message that did not go. Empty without either.
     */
    static List<String> agentReason(AgentQuestion run, int width) {
        String reason = run.failureReason();
        int room = Math.max(1, agentTextWidth(width) - 1);
        List<String> undelivered = run.running() && reason.isBlank()
                ? List.of()
                : run.undelivered().map(text -> List.of(fit(text, room))).orElse(List.of());
        if (reason.isBlank()) {
            return undelivered;
        }
        String text = TerminalText.clean(reason).strip();
        List<Integer> starts = TextEdit.starts(text, room);
        List<String> rows = new ArrayList<>();
        for (int chunk = 0; chunk < starts.size() && chunk < AGENT_REASON_ROWS; chunk++) {
            int end = chunk + 1 < starts.size() ? starts.get(chunk + 1) : text.length();
            rows.add(text.substring(starts.get(chunk), end).strip());
        }
        if (starts.size() > AGENT_REASON_ROWS) {
            String last = rows.getLast();
            rows.set(
                    rows.size() - 1,
                    CharWidth.of(last) + 1 > room
                            ? CharWidth.truncateWithEllipsis(last, room, CharWidth.TruncatePosition.END)
                            : last + "…");
        }
        rows.addAll(undelivered);
        return List.copyOf(rows);
    }

    /**
     * Rows of the answer in sight: those of {@link #agentAnswerRows} less the reason of a failure and the blank row under
     * it. The view and the model's scroll both count with it, so the position shown and the last row agree.
     */
    static int agentVisibleRows(AgentQuestion run, int width, int height) {
        int reason = agentReason(run, width).size();
        return Math.max(1, agentAnswerRows(height) - (reason == 0 ? 0 : reason + 1));
    }

    /** The trust question's popup: wide enough for a path, narrow enough to leave the screen around it. */
    private static int trustWidth(int width) {
        return Math.min(76, width - 4);
    }

    private static List<KeyMap.Hint> removalHints(List<AgentQuestion> removals, WorktreeChoice choice) {
        return KeyMap.removalHints(WorktreeChoice.offered(removals, choice));
    }

    /** What each step of the agent popup lets the keys do. */
    static List<KeyMap.Hint> agentHints(AppState state, AgentPopup popup, int width) {
        return switch (popup) {
            case AgentPopup.Destination choice ->
                choice.local()
                        ? KeyMap.AGENT_CHOOSE_HINTS
                        : List.of(new KeyMap.Hint("enter", "select"), new KeyMap.Hint("esc", "close"));
            case AgentPopup.Checking _ -> KeyMap.agentLeaveHints("cancel");
            case AgentPopup.Assigning _ -> List.of();
            case AgentPopup.Unassigned _ ->
                List.of(
                        new KeyMap.Hint("enter", "check again"),
                        new KeyMap.Hint("esc", "close"),
                        new KeyMap.Hint("q", "quit"));
            case AgentPopup.Assigned _ -> List.of(new KeyMap.Hint(";", "agents"), new KeyMap.Hint("esc", "close"));
            case AgentPopup.Assignment draft ->
                List.of(
                        new KeyMap.Hint(draft.proposed() ? "enter" : "ctrl+s", draft.proposed() ? "assign" : "next"),
                        new KeyMap.Hint("esc", draft.proposed() ? "edit" : "cancel"));
            case AgentPopup.Looking looking -> KeyMap.agentLeaveHints(leaving(looking.follows(), looking.requestId()));
            case AgentPopup.Refused refused ->
                refused.message().contains("https://")
                        ? List.of(
                                new KeyMap.Hint("esc", leaving(refused)),
                                new KeyMap.Hint("o", "link"),
                                new KeyMap.Hint("q", "quit"))
                        : KeyMap.agentLeaveHints(leaving(refused));
            case AgentPopup.Trusting trusting ->
                trusting.saving()
                        ? KeyMap.agentLeaveHints(leaving(trusting.follows(), trusting.requestId()))
                        : KeyMap.AGENT_TRUST_HINTS;
            case AgentPopup.TrustingGit trusting ->
                trusting.saving()
                        ? KeyMap.agentLeaveHints(leaving(trusting.follows(), trusting.requestId()))
                        : KeyMap.AGENT_TRUST_HINTS;
            case AgentPopup.Picking picking ->
                picking.choices().isEmpty() ? KeyMap.agentLeaveHints("close") : KeyMap.AGENT_CLONE_HINTS;
            case AgentPopup.Cloud cloud ->
                state.agents()
                        .cloud()
                        .row(cloud.rowId())
                        .map(row -> KeyMap.withLog(
                                popupHints(row, state),
                                logReadable(row, cloud),
                                cloud.newestFirst().size() > 1))
                        .orElseGet(() -> KeyMap.agentLeaveHints("close"));
            case AgentPopup.CloudLog _ -> KeyMap.CLOUD_LOG_HINTS;
            case AgentPopup.Choosing _ -> KeyMap.AGENT_CHOOSE_HINTS;
            case AgentPopup.Asking asking ->
                KeyMap.agentEditHints(
                        asking.several(), asking.switchable(), asking.follows().isEmpty(), asking.verb(asking.write()));
            case AgentPopup.Models _ -> KeyMap.AGENT_MODEL_HINTS;
            case AgentPopup.Work work ->
                work.onCommits() && work.commits().diff().isPresent()
                        ? KeyMap.WORK_COMMIT_HINTS
                        : KeyMap.workHints(work.onCommits(), work.back().isPresent() ? "back" : "close");
            case AgentPopup.Showing showing -> {
                if (showing.removal().isPresent()) {
                    yield removalHints(List.of(showing.removal().get()), showing.worktree());
                }
                if (showing.opening() == AgentPopup.Showing.Opening.PROPOSED) {
                    yield KeyMap.AGENT_OPEN_HINTS;
                }
                if (showing.links().list().isPresent()) {
                    yield textLinksHints(showing.links().list().get());
                }
                Optional<AgentQuestion> run = state.agents().run(showing.runId());
                List<KeyMap.Hint> hints = run.filter(AgentQuestion::hasWorktree).isPresent()
                        ? KeyMap.withWork(runHints(run, showing))
                        : runHints(run, showing);
                List<CommentText.Link> links = run.map(
                                shown -> CommentText.links(AgentAnswerText.rows(shown, agentTextWidth(width))))
                        .orElse(List.of());
                boolean listed =
                        run.filter(shown -> listsItems(shown, state, width)).isPresent();
                yield links.isEmpty() && !listed
                        ? hints
                        : withConversationLinks(hints, links, showing.links().link(links), listed);
            }
        };
    }

    /** What Esc does while a question is prepared: a reply goes back to its conversation, a Write task never launches. */
    private static String leaving(Optional<Long> follows, long requestId) {
        if (follows.isEmpty()) {
            return "close";
        }
        return follows.get() == requestId ? "cancel" : "back";
    }

    private static String leaving(AgentPopup.Refused refused) {
        return refused.follows().isPresent() ? "back" : "close";
    }

    /** Whether J has an issue or a pull request to go to from {@code run}. */
    private static boolean listsItems(AgentQuestion run, AppState state, int width) {
        return !ConversationLinks.listed(run, state.agents(), state.open(), width)
                .rows()
                .isEmpty();
    }

    private static List<KeyMap.Hint> runHints(Optional<AgentQuestion> run, AgentPopup.Showing showing) {
        boolean tabbed = run.filter(AgentQuestion::tabbed).isPresent();
        if (run.filter(AgentQuestion::running).isPresent()) {
            return tabbed ? KeyMap.agentTabHints(run.orElseThrow().steerable()) : KeyMap.AGENT_RUNNING_HINTS;
        }
        return KeyMap.agentEndedHints(
                run.filter(AgentQuestion::continuable).isPresent(),
                tabbed,
                run.filter(AgentQuestion::reachable).isPresent(),
                showing.opening() == AgentPopup.Showing.Opening.NO
                        && run.filter(AgentQuestion::removable).isPresent());
    }

    Style agentStyle(AgentQuestion.Status status) {
        return switch (status) {
            case STARTING, WORKING -> Style.EMPTY.fg(theme.warning());
            case NEEDS_YOU -> Style.EMPTY.fg(theme.warning()).bold();
            case DONE -> Style.EMPTY.fg(theme.success());
            case FAILED -> Style.EMPTY.fg(theme.error()).bold();
            case STOPPED -> Style.EMPTY.fg(theme.warning());
        };
    }

    /**
     * A run that ended unseen, on the row above the status bar of every screen but the agents screen, until it is seen.
     * The runs that go are counted in the status bar instead, so the row costs the body a line only to announce an end.
     */
    Line agentLine(AgentQuestion run, long unseen, int width, Instant now) {
        String more = unseen > 1 ? " · " + (unseen - 1) + " more ended" : "";
        return Line.from(Span.styled(
                " " + fit(run.summary(now) + more, Math.max(1, width - 2)), agentStyle(run.status())));
    }

    Element agentDialog(
            AppState state, AgentPopup popup, int width, int height, Instant now, List<KeyMap.Hint> statusKeys) {
        AgentState agents = state.agents();
        List<KeyMap.Hint> hints = popup instanceof AgentPopup.Showing ? List.of() : agentHints(state, popup, width);
        return switch (popup) {
            case AgentPopup.Destination choice -> destinationDialog(choice, hints, width);
            case AgentPopup.Checking _ -> cloudNotice("Checking Copilot availability on GitHub…", hints, width);
            case AgentPopup.Assigning _ -> cloudNotice("Assigning to Copilot on GitHub…", hints, width);
            case AgentPopup.Assigned result -> cloudNotice(result.message(), hints, width);
            case AgentPopup.Unassigned failed ->
                cloudNotice(
                        List.of(
                                line("✗ " + agentText(failed.message()), Style.EMPTY.fg(theme.error())),
                                line("Enter checks the issue again and keeps your instructions.", theme.label())),
                        hints,
                        width);
            case AgentPopup.Assignment draft -> assignmentDialog(draft, hints, width, height);
            case AgentPopup.Looking looking -> agentLookingDialog(looking, width);
            case AgentPopup.Refused refused -> agentRefusedDialog(refused, width);
            case AgentPopup.Picking picking -> agentCloneDialog(picking, width, height);
            case AgentPopup.Cloud cloud ->
                agents.cloud()
                        .row(cloud.rowId())
                        .map(row -> cloudDialog(row, cloud, hints, width, height, now))
                        .orElseGet(() ->
                                agentRefusedDialog(new AgentPopup.Refused("GitHub lists this session no more"), width));
            case AgentPopup.CloudLog log -> cloudLogDialog(log, hints, width, height);
            case AgentPopup.TrustingGit trusting -> gitTrustDialog(trusting, width);
            case AgentPopup.Trusting trusting ->
                agentTrustDialog(
                        trusting,
                        width,
                        height,
                        trusting.tabs()
                                        && trusting.context()
                                                .filter(IssueBrief::about)
                                                .isPresent()
                                || trusting.follows()
                                        .flatMap(agents::run)
                                        .flatMap(AgentQuestion::task)
                                        .isPresent());
            case AgentPopup.Choosing choosing -> agentChooseDialog(choosing, agents.quotas(), width, now);
            case AgentPopup.Asking asking -> agentAskDialog(state, asking, width, height);
            case AgentPopup.Models picking -> agentModelDialog(picking, agents.models(), width, height);
            case AgentPopup.Work work -> workDialog(work, hints, width, height);
            case AgentPopup.Showing showing ->
                agents.run(showing.runId())
                        .map(run -> {
                            // When another dialog owns the status bar, keep the conversation's keys underneath.
                            boolean covered = state.quitAsked()
                                    || state.doctor().isPresent()
                                    || showing.removal().isPresent()
                                    || showing.links().list().isPresent()
                                    || showing.opening() == AgentPopup.Showing.Opening.PROPOSED;
                            List<KeyMap.Hint> keys = covered && run.hasWorktree()
                                    ? agentHints(state, showing.left(), width)
                                    : statusKeys;
                            Element answer = agentRunDialog(keys, run, showing, width, height, now);
                            if (showing.removal().isPresent()) {
                                AgentQuestion named = showing.removal().get();
                                return stack(
                                        answer,
                                        agentConfirmation(named, List.of(named), showing.worktree(), List.of(), width));
                            }
                            if (showing.links().list().isPresent()) {
                                return stack(
                                        answer,
                                        view.textLinksDialog(
                                                showing.links().list().get(), run.repo(), width, height));
                            }
                            return showing.opening() == AgentPopup.Showing.Opening.PROPOSED
                                    ? stack(answer, agentOpenDialog(run, width))
                                    : answer;
                        })
                        .orElseGet(() -> agentRefusedDialog(new AgentPopup.Refused("This run is gone"), width));
        };
    }

    /** The diff of the worktree of a task, its commits, or the diff of one, as a pull request shows its own. */
    private Element workDialog(AgentPopup.Work work, List<KeyMap.Hint> hints, int width, int height) {
        List<String> keys = hints.stream()
                .filter(hint -> !hint.key().equals("q") && !hint.key().equals("pgup/dn"))
                .map(hint -> hint.key() + " " + hint.label())
                .toList();
        Optional<PullPopup.Diff> one = work.commits().diff().filter(_ -> work.onCommits());
        if (one.isPresent()) {
            Commit commit = one.get().commit().orElseThrow();
            return view.diffDialog(
                    work.search(),
                    one.get(),
                    " this worktree · " + commit.shortSha(),
                    " " + fit(commit.headline(), Math.max(8, readerWidth(width) - 8)) + " ",
                    keys,
                    false,
                    "Asking git for the changed files",
                    width,
                    height);
        }
        String title = " " + (work.onCommits() ? "Commits" : "Changes") + " · " + TerminalText.clean(work.title());
        title = fit(title, Math.max(8, readerWidth(width) - 5)).stripTrailing() + " ";
        String between = work.read().map(AgentView::between).orElse(" this worktree");
        if (!work.onCommits()) {
            return view.diffDialog(
                    work.search(),
                    work.diff(),
                    between,
                    title,
                    keys,
                    false,
                    "Asking git for the changes",
                    width,
                    height);
        }
        Optional<Line> last = work.read()
                .filter(read -> read.commits().more())
                .map(_ -> line("  Only the newest commits are listed", theme.label()));
        return view.commitList(
                work.commits(),
                between,
                "",
                last,
                new AppView.CommitExtras(
                        "git",
                        Optional.empty(),
                        work.read().map(read -> read.commits().names()).orElse(Map.of()),
                        Set.of(),
                        Optional.empty()),
                title,
                AppView.diffKeys(keys, work.diff(), false, KeyMap.DiffSpot.NONE, AppView.readerTextWidth(width)),
                width,
                height);
    }

    /** The commits the work of a task is between, by their short hashes. */
    private static String between(TaskWork work) {
        String head = work.head().substring(0, 7);
        return work.base()
                .map(base -> base.equals(work.head())
                        ? " nothing committed on " + head
                        : " " + base.substring(0, 7) + " → " + head)
                .orElse(" start unknown, uncommitted only");
    }

    /**
     * The keys of a popup on its last row, as the status bar gives them: Esc comes last and q is left out. Those that do
     * not fit go from the end, and the bar still has them.
     */
    private Line popupKeys(List<KeyMap.Hint> hints, int room) {
        List<KeyMap.Hint> keys = new ArrayList<>(
                hints.stream().filter(hint -> !hint.key().equals("q")).toList());
        keys.stream().filter(hint -> hint.key().equals("esc")).findFirst().ifPresent(esc -> {
            keys.remove(esc);
            keys.add(esc);
        });
        while (keys.size() > 1 && keysWidth(keys) > room) {
            keys.remove(keys.size() - 2);
        }
        List<Span> spans = new ArrayList<>();
        for (int at = 0; at < keys.size(); at++) {
            KeyMap.Hint hint = keys.get(at);
            spans.add(Span.styled(" " + hint.key() + " ", theme.keyChip()));
            spans.add(Span.styled(" " + hint.label() + (at < keys.size() - 1 ? "   " : ""), theme.keyLabel()));
        }
        return Line.from(spans);
    }

    private static int keysWidth(List<KeyMap.Hint> keys) {
        return keys.stream()
                        .mapToInt(hint -> CharWidth.of(hint.key()) + CharWidth.of(hint.label()) + 6)
                        .sum()
                - 3;
    }

    private Element cloudNotice(String text, List<KeyMap.Hint> hints, int width) {
        return cloudNotice(List.of(Line.from(Span.raw(text))), hints, width);
    }

    private Element cloudNotice(List<Line> lines, List<KeyMap.Hint> hints, int width) {
        int room = readerWidth(width) - 5;
        List<Element> rows = new ArrayList<>();
        lines.forEach(line -> wrap(line, room).forEach(row -> rows.add(lineElement(padded(row)))));
        if (!hints.isEmpty()) {
            rows.add(lineElement(Line.empty()));
            rows.add(lineElement(padded(popupKeys(hints, room))));
        }
        return view.popup(" ✦ Copilot cloud ", rows).width(readerWidth(width)).length(rows.size() + 2);
    }

    private Element destinationDialog(AgentPopup.Destination choice, List<KeyMap.Hint> hints, int width) {
        List<Element> rows = new ArrayList<>();
        int room = readerWidth(width) - 5;
        String clone = switch (choice.place()) {
            case Place.Fork fork -> "your clone of " + fork.repo().fullName();
            case Place.Here _ -> "this clone";
            case Place.Looking _ -> "checking";
            case Place.Missing _ -> "not available";
        };
        String about = switch (choice.place()) {
            case Place.Here _, Place.Fork _ -> "Runs on this machine · Ctrl+S starts it";
            case Place.Looking _ -> "Looking for a clone of your fork…";
            case Place.Missing missing -> missing.why();
        };
        rows.add(lineElement(line(
                (choice.cloud() ? "   " : " › ") + AppView.fit("Local agent · " + clone, room - 3),
                choice.cloud() ? theme.label() : Style.EMPTY.bold())));
        rows.add(lineElement(line("     " + about, theme.label())));
        rows.add(lineElement(line(
                (choice.cloud() ? " › " : "   ") + "Copilot cloud · GitHub",
                choice.cloud() ? Style.EMPTY.bold() : theme.label())));
        rows.add(lineElement(line("     Runs on GitHub, opens a pull request · Enter confirms", theme.label())));
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(popupKeys(hints, readerWidth(width) - 5))));
        return view.popup(" Agent · " + choice.repo().fullName() + "#" + choice.number() + " ", rows)
                .width(readerWidth(width))
                .length(rows.size() + 2);
    }

    private Element assignmentDialog(AgentPopup.Assignment draft, List<KeyMap.Hint> hints, int width, int height) {
        int room = agentTextWidth(width);
        List<Element> rows = new ArrayList<>();
        for (String text : List.of(
                draft.repo().fullName() + "#" + draft.number() + " → "
                        + TerminalText.clean(draft.target().branch()),
                "Assign on GitHub to work on a pull request.",
                "May use GitHub AI credits and Actions minutes.",
                "Instructions (optional)")) {
            wrap(Line.from(Span.raw(text)), room - 2).forEach(row -> rows.add(lineElement(padded(row))));
        }
        AppView.EditorRows editor = view.editorRows(draft.edit(), room, !draft.proposed());
        rows.add(lines(window(editor.rows(), editor.cursorRow(), Math.max(1, height - rows.size() - 5))));
        rows.add(lineElement(padded(popupKeys(hints, room))));
        return view.popup(draft.proposed() ? " ✦ Assign to Copilot cloud? " : " ✦ Copilot cloud ", rows)
                .borderColor(theme.warning())
                .width(readerWidth(width))
                .length(Math.min(
                        height - 2, rows.size() + Math.max(3, editor.rows().size()) + 1));
    }

    private Element agentLookingDialog(AgentPopup.Looking looking, int width) {
        int dialogWidth = trustWidth(width);
        List<Element> rows = new ArrayList<>();
        boolean preparing = looking.follows().equals(Optional.of(looking.requestId()));
        Line text = line(
                (preparing ? "⋯ Preparing worktree " : "⋯ Looking for coding agents and checking ") + looking.folder(),
                theme.label());
        wrap(text, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        String title = looking.context()
                .filter(context -> IssueBrief.about(context)
                        || JobBrief.about(context)
                        || PullBrief.about(context)
                        || ThreadBrief.about(context))
                .map(context -> "Ask an agent · " + context)
                .orElse(preparing ? "Delegate" : "Ask an agent");
        return view.popup(" " + title + " ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** Why nothing can be asked here, and what to do about it. */
    private Element agentRefusedDialog(AgentPopup.Refused refused, int width) {
        int dialogWidth = trustWidth(width);
        List<Element> rows = new ArrayList<>();
        Line reason = Line.from(
                Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                Span.raw(TerminalText.clean(refused.message())));
        wrap(reason, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        rows.add(lineElement(Line.empty()));
        List<Span> chips = new ArrayList<>(
                List.of(Span.styled(" esc ", theme.keyChip()), Span.styled(" " + leaving(refused), theme.keyLabel())));
        if (refused.message().contains("https://")) {
            chips.add(Span.styled("   ", theme.keyLabel()));
            chips.add(Span.styled(" o ", theme.keyChip()));
            chips.add(Span.styled(" open the link", theme.keyLabel()));
        }
        rows.add(lineElement(padded(Line.from(chips))));
        return dialog(" Ask an agent ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.error())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** The names a line of the trust question lists before it counts the others. */
    private static final int TRUST_NAMES = 3;

    /** The widest a name listed in a line of the trust question gets, so a long one leaves room for the others. */
    private static final int TRUST_NAME_COLUMNS = 28;

    /**
     * {@code lead} then the names, cleaned and cut, as many as fit in {@code cap} rows of {@code room} columns, and the
     * count of the others: {@code a, b and 297 more}. With none of them fitting, only the count.
     */
    private static List<Line> nameRows(Span lead, String none, List<String> names, Style style, int cap, int room) {
        for (int max = Math.min(names.size(), TRUST_NAMES); ; max--) {
            String text;
            if (names.isEmpty()) {
                text = none;
            } else if (max <= 0) {
                text = plural(String.valueOf(names.size()), "file");
            } else {
                text = String.join(
                        ", ",
                        names.subList(0, max).stream()
                                .map(name -> cut(TerminalText.clean(name), TRUST_NAME_COLUMNS))
                                .toList());
                if (names.size() > max) {
                    text += " and " + (names.size() - max) + " more";
                }
            }
            List<Line> rows = wrap(Line.from(lead, Span.styled(text, style)), room);
            if (rows.size() <= cap || max <= 0) {
                return rows.subList(0, Math.min(cap, rows.size()));
            }
        }
    }

    /**
     * Whether agents may run in the clone: the folder, its repository, the files that can make an agent run something
     * apart from those that only instruct it, and, asked again, what changed since. Every list is bounded, so the
     * folder, the warning and the keys stay on screen whatever the folder holds.
     */
    private Element agentTrustDialog(AgentPopup.Trusting trusting, int width, int height, boolean write) {
        int dialogWidth = trustWidth(width);
        int room = dialogWidth - 5;
        int inner = Math.max(1, height - 4);
        AgentTrust.Inspection seen = trusting.seen();
        Style warning = Style.EMPTY.fg(theme.warning());
        List<Line> question = wrap(
                view.questionLine(
                        seen.known()
                                ? "Trust this folder for coding agents again?"
                                : "Let coding agents run in this folder?"),
                room);
        Line folder = Line.from(
                Span.styled("Folder      ", theme.label()),
                Span.raw(cut(TerminalText.clean(seen.folder().toString()), room - 12)));
        Line repository = Line.from(
                Span.styled("Repository  ", theme.label()),
                Span.raw(cut(TerminalText.clean(seen.repository().orElse("none found on GitHub")), room - 12)));
        Line heading = line("Files that can make an agent run something:", Style.EMPTY.bold());
        List<Line> caution = wrap(
                line(
                        write
                                ? "Write uses the agent’s normal permissions. These settings can run commands. No sandbox."
                                : "gh-luna asks read-only and leaves these settings out, but an agent started here by you reads"
                                        + " them. Trust only a folder you know.",
                        theme.label()),
                room);
        Line keys = trustKeys(trusting.saving());
        // Two rows for each list where they fit, one on a small screen; the files take what is left, one row at least
        int fixed = question.size() + 3 + caution.size() + 1;
        int cap = fixed + (seen.known() ? 2 : 0) + 2 + 1 <= inner ? 2 : 1;
        List<Line> changedRows = !seen.known()
                ? List.of()
                : seen.changed().isEmpty()
                        ? wrap(line("! It held another repository when you trusted it", warning), room)
                                .subList(0, 1)
                        : nameRows(
                                Span.styled("! Changed since you trusted it: ", warning.bold()),
                                "",
                                seen.changed(),
                                warning,
                                cap,
                                room);
        List<Line> instructionRows = nameRows(
                Span.styled("Instructions only: ", Style.EMPTY.bold()),
                "none",
                seen.files().instructions(),
                Style.EMPTY,
                cap,
                room);
        int spare = Math.max(0, inner - fixed - changedRows.size() - instructionRows.size() - 1);
        // The blank rows go first when room is short: before the keys, before the warning, then under the repository
        boolean blankKeys = spare-- > 0;
        boolean blankCaution = spare-- > 0;
        boolean blankTop = spare-- > 0;
        int fileRows = 1 + Math.max(0, spare);

        // The changed files first, so they are the ones listed when not all fit
        List<String> runnable = new ArrayList<>(seen.files().runnable().keySet());
        runnable.sort(Comparator.comparing((String name) -> !seen.changed().contains(name)));
        long changedCount = runnable.stream().filter(seen.changed()::contains).count();
        List<Line> files = new ArrayList<>();
        if (runnable.isEmpty()) {
            files.add(line("  none", theme.label()));
        } else if (fileRows == 1 && runnable.size() > 1) {
            files.add(Line.from(
                    Span.styled("  ! ", warning),
                    Span.raw(plural(String.valueOf(runnable.size()), "file")),
                    Span.styled(changedCount == 0 ? "" : ", " + changedCount + " changed", warning.bold())));
        } else {
            int shown = runnable.size() > fileRows ? fileRows - 1 : runnable.size();
            for (String name : runnable.subList(0, shown)) {
                boolean changed = seen.changed().contains(name);
                files.add(Line.from(
                        Span.styled("  ! ", warning),
                        Span.raw(cut(TerminalText.clean(name), room - 4 - (changed ? 9 : 0))),
                        Span.styled(changed ? "  changed" : "", warning.bold())));
            }
            if (shown < runnable.size()) {
                files.add(line("  … and " + (runnable.size() - shown) + " more", theme.label()));
            }
        }

        List<Line> all = new ArrayList<>(question);
        all.add(folder);
        all.add(repository);
        all.addAll(changedRows);
        if (blankTop) {
            all.add(Line.empty());
        }
        all.add(heading);
        all.addAll(files);
        all.addAll(instructionRows);
        if (blankCaution) {
            all.add(Line.empty());
        }
        all.addAll(caution);
        if (blankKeys) {
            all.add(Line.empty());
        }
        all.add(keys);
        List<Element> rows = new ArrayList<>();
        all.forEach(row -> rows.add(lineElement(padded(row))));
        return dialog(" Trust for agents ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.warning())
                .width(dialogWidth)
                .length(Math.min(height - 2, rows.size() + 2));
    }

    private Line trustKeys(boolean saving) {
        return saving
                ? line("⋯ Keeping your answer", Style.EMPTY.fg(theme.warning()))
                : Line.from(
                        Span.styled(" enter ", theme.keyChip()),
                        Span.styled(" trust   ", theme.keyLabel()),
                        Span.styled(" esc ", theme.keyChip()),
                        Span.styled(" cancel", theme.keyLabel()));
    }

    /** Whether git may run in the folder: what its own configuration can run, as the overview asks it. */
    private Element gitTrustDialog(AgentPopup.TrustingGit trusting, int width) {
        int dialogWidth = trustWidth(width);
        int room = dialogWidth - 5;
        List<Line> all = new ArrayList<>(wrap(view.questionLine("Trust this folder and run git in it?"), room));
        all.add(Line.from(
                Span.styled("Folder  ", theme.label()),
                Span.raw(cut(TerminalText.clean(trusting.folder().toString()), room - 8))));
        all.addAll(wrap(line(TerminalText.clean(trusting.message()), theme.label()), room));
        all.addAll(wrap(line(AppView.TRUST_WARNING, Style.EMPTY.fg(theme.warning())), room));
        all.addAll(wrap(line("No agent runs where git may not.", theme.label()), room));
        all.add(Line.empty());
        all.add(trustKeys(trusting.saving()));
        List<Element> rows = new ArrayList<>();
        all.forEach(row -> rows.add(lineElement(padded(row))));
        return dialog(" Trust for git ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.error())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** The clones a question can be about, the list scrolled to keep the cursor in view. */
    private Element agentCloneDialog(AgentPopup.Picking picking, int width, int height) {
        int dialogWidth = trustWidth(width);
        int room = dialogWidth - 4;
        List<Element> rows = new ArrayList<>();
        if (picking.choices().isEmpty()) {
            Line said = line(
                    picking.scanned()
                            ? "No cloned repository found: an agent reads a clone. Press c on the overview of a"
                                    + " repository to clone it."
                            : "⋯ Looking for cloned repositories",
                    theme.label());
            wrap(said, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
            rows.add(lineElement(Line.empty()));
            rows.add(lineElement(
                    padded(Line.from(Span.styled(" esc ", theme.keyChip()), Span.styled(" close", theme.keyLabel())))));
            return view.popup(" New question ", rows).width(dialogWidth).length(rows.size() + 2);
        }
        int visible = Math.max(1, height - 8);
        int start = AppView.windowStart(picking.choices().size(), picking.cursor(), visible);
        int end = Math.min(picking.choices().size(), start + visible);
        for (int index = start; index < end; index++) {
            boolean selected = index == picking.cursor();
            AgentPopup.Picking.Choice choice = picking.choices().get(index);
            String name = cut(choice.repo().fullName(), room - 2);
            String folder =
                    cut(TerminalText.clean(choice.folder().toString()), Math.max(0, room - 4 - CharWidth.of(name)));
            rows.add(lineElement(view.selectable(
                    List.of(view.marker(selected), Span.raw(name), Span.styled("  " + folder, theme.label())),
                    selected,
                    room)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(view.chooseKeys("repository", "choose")));
        return view.popup(" New question about ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    /** The widest list of agents: whole bars, and when an exhausted window is reset. */
    private static final int AGENT_CHOOSE_WIDTH = 82;

    /** The longest bar of a quota, in columns, and the shortest one worth drawing. */
    private static final int QUOTA_BAR = 10;

    private static final int QUOTA_BAR_MIN = 4;

    /** The label of a window, so the bars line up: {@code week}. A longer one, alone on its row, extends to the left. */
    private static final int QUOTA_LABEL = 4;

    /**
     * What two windows and the reset of one take beside the name, without their bars: {@code resets in 23h 59m}, then
     * {@code 5h} and {@code week} with a mark and a number each.
     */
    private static final int QUOTA_COLUMNS = 43;

    private static final String QUOTA_HEADING = "What is left of each plan";

    /** The agents installed, one per row, with what is left of their plans once each answered. */
    private Element agentChooseDialog(AgentPopup.Choosing choosing, AgentQuotas quotas, int width, Instant now) {
        // Known before any answer, so none moves the list
        boolean measured = choosing.choices().stream().anyMatch(AgentKind::hasQuota);
        int dialogWidth = measured ? Math.min(AGENT_CHOOSE_WIDTH, width - 4) : confirmWidth(width);
        int room = dialogWidth - 4;
        AgentPopup.Asking editor = choosing.editor();
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(padded(line(
                (editor.onIssue() || editor.sumsUp() || editor.onThread()
                                ? editor.delegation().orElseThrow().context() + " of "
                                : editor.onJob()
                                        ? "A failed job of "
                                        : editor.switchable() ? "Delegate work on " : "Ask about ")
                        + editor.repo().fullName(),
                theme.label()))));
        rows.add(lineElement(measured ? line(padLeft(QUOTA_HEADING, room), theme.label()) : Line.empty()));
        for (int index = 0; index < choosing.choices().size(); index++) {
            boolean selected = index == choosing.cursor();
            AgentKind kind = choosing.choices().get(index);
            List<Span> row = new ArrayList<>(List.of(view.marker(selected), Span.raw(kind.title())));
            if (kind.hasQuota()) {
                int free = room - 2 - AGENT_NAME_WIDTH;
                List<Span> quota = quotaSpans(quotas.of(kind), free, now);
                int gap = AGENT_NAME_WIDTH - CharWidth.of(kind.title()) + free - columns(quota);
                row.add(Span.raw(" ".repeat(Math.max(1, gap))));
                row.addAll(quota);
            }
            rows.add(lineElement(view.selectable(row, selected, room)));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(
                choosing.discarding()
                        ? view.warningLine("Esc again drops your question; enter keeps it")
                        : view.chooseKeys("agent", "choose")));
        return view.popup(" Choose the agent ", rows).width(dialogWidth).length(rows.size() + 2);
    }

    private static int columns(List<Span> spans) {
        return spans.stream().mapToInt(span -> CharWidth.of(span.content())).sum();
    }

    /**
     * What is left of a plan in at most {@code room} columns. The row is aligned on the right, so what only some agents
     * have (a reset, an amount) comes first and moves no bar. The bars go when they do not fit, the numbers stay.
     */
    private List<Span> quotaSpans(Optional<Quota> read, int room, Instant now) {
        if (read.isEmpty()) {
            return List.of(Span.styled("⋯ reading its quota", theme.label()));
        }
        return switch (read.get()) {
            case Quota.Left left -> {
                int bar = Math.min(QUOTA_BAR, (room - QUOTA_COLUMNS) / 2);
                List<Span> spans = new ArrayList<>();
                for (Quota.Window window : left.windows()) {
                    spans.addAll(gauge(window, bar >= QUOTA_BAR_MIN ? bar : 0));
                }
                int free = room - columns(spans);
                quotaNotes(left, now).stream()
                        .filter(note -> CharWidth.of(note) <= free)
                        .findFirst()
                        .ifPresent(note -> spans.addFirst(Span.raw(note)));
                yield spans;
            }
            case Quota.Unlimited _ -> List.of(Span.raw("unlimited"));
            case Quota.Unread unread ->
                List.of(Span.styled(cut("quota not read: " + unread.why(), room), theme.label()));
            case Quota.ByProvider _ -> List.of();
        };
    }

    /** What to say beside the windows, the longest wording first: when an exhausted plan is back, else its amount. */
    private static List<String> quotaNotes(Quota.Left left, Instant now) {
        return left.back()
                .map(reset -> "resets " + QuotaText.until(reset, now))
                .map(text -> List.of(text, text.replace("in ", "")))
                .orElseGet(() -> left.windows().stream()
                        .flatMap(window -> window.amount().stream())
                        .map(QuotaText::amount)
                        .toList());
    }

    /** {@code 5h ████████░░   82%}, the label padded to line up, with a mark before the number when little or nothing is left. */
    private List<Span> gauge(Quota.Window window, int bar) {
        Style style = window.exhausted()
                ? Style.EMPTY.fg(theme.error()).bold()
                : Style.EMPTY.fg(window.low() ? theme.warning() : theme.success());
        return List.of(
                Span.styled("  " + padLeft(window.label(), QUOTA_LABEL) + " ", theme.label()),
                Span.styled(bar > 0 ? QuotaText.bar(window.percent(), bar) + " " : "", style),
                Span.styled(QuotaText.mark(window), style),
                Span.raw(padLeft(window.percent() + "%", 4)));
    }

    /** The models of an agent, the list scrolled to keep the cursor in view. */
    private Element agentModelDialog(AgentPopup.Models picking, AgentModels models, int width, int height) {
        int dialogWidth = trustWidth(width);
        int room = dialogWidth - 4;
        AgentKind kind = picking.editor().kind();
        List<Optional<ModelChoice>> choices = picking.rows(models);
        List<Element> rows = new ArrayList<>();
        rows.add(lineElement(padded(
                picking.filter().isEmpty()
                        ? line("type to filter", theme.label())
                        : Line.from(
                                Span.styled("filter ", theme.label()),
                                Span.styled(view.typedText(picking.filter(), true, room - 8), Style.EMPTY.bold())))));
        rows.add(lineElement(Line.empty()));
        int visible = Math.max(1, height - 11);
        int start = AppView.windowStart(choices.size(), picking.cursor(), visible);
        for (int index = start; index < Math.min(choices.size(), start + visible); index++) {
            boolean selected = index == picking.cursor();
            Optional<ModelChoice> choice = choices.get(index);
            String name = cut(modelName(choice), room - 2);
            String about = choice.map(ModelChoice::id)
                    .filter(id -> !id.equals(name))
                    .or(() -> choice.isEmpty() ? Optional.of("as " + kind.title() + " is set up") : Optional.empty())
                    .orElse("");
            rows.add(lineElement(view.selectable(
                    List.of(
                            view.marker(selected),
                            Span.raw(name),
                            Span.styled("  " + cut(about, Math.max(0, room - 4 - CharWidth.of(name))), theme.label())),
                    selected,
                    room)));
        }
        if (choices.isEmpty()) {
            rows.add(lineElement(padded(line("No model matches", theme.label()))));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(modelsNote(kind, models))));
        rows.add(lineElement(view.chooseKeys("model", "choose")));
        return view.popup(" Model of " + kind.title() + " ", rows)
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** Why the list is only the default, or how many models it has. */
    private Line modelsNote(AgentKind kind, AgentModels models) {
        Optional<AgentModels.Listing> listing = models.listing(kind);
        if (listing.filter(AgentModels.Listing::failed).isPresent()) {
            return view.warningLine("Its models could not be read: esc, then ctrl+o asks again");
        }
        if (listing.filter(AgentModels.Listing::pending).isPresent()) {
            return view.pending("Asking " + kind.title() + " for its models");
        }
        int count = models.of(kind).size();
        return line(
                count == 0
                        ? kind.title() + " gives no list of its models"
                        : plural(String.valueOf(count), "model") + ", kept until gh-luna quits",
                theme.label());
    }

    private static String modelName(Optional<ModelChoice> model) {
        return model.map(chosen -> TerminalText.clean(chosen.name())).orElse(AgentModels.DEFAULT);
    }

    private Line agentModelLine(Optional<ModelChoice> model, int room) {
        String key = " · ctrl+o to change";
        String name = cut(modelName(model), room - 8 - key.length());
        return Line.from(
                Span.styled(" Model  ", theme.label()),
                model.isPresent() ? Span.styled(name, Style.EMPTY.bold()) : Span.raw(name),
                Span.styled(key, theme.label()));
    }

    /** The question being typed: which agent, the folder it reads, and the text. */
    private Element agentAskDialog(AppState state, AgentPopup.Asking asking, int width, int height) {
        AppView.EditorRows editor = view.editorRows(asking.edit(), agentTextWidth(width), true);
        List<Element> elements = new ArrayList<>();
        String context = asking.delegation().map(AgentPopup.Delegation::context).orElse("");
        Optional<IssueScreen> issue = IssueBrief.screen(state, asking);
        Optional<IssueBrief> brief = issue.flatMap(IssueBrief::of);
        Optional<JobBrief> job = JobBrief.of(state, asking);
        Optional<PullBrief> pull = PullBrief.of(state, asking);
        boolean reading = PullBrief.pending(state, asking);
        Optional<ThreadBrief.Read> thread = ThreadBrief.of(state.agents(), asking);
        String agent = asking.kind().title();
        int room = agentTextWidth(width);
        if (asking.onIssue()) {
            boolean pending = issue.filter(IssueBrief::pending).isPresent();
            elements.add(lineElement(agentIssueLine(brief, pending, room)));
        } else if (asking.onJob()) {
            elements.add(lineElement(agentJobLine(job, room)));
        } else if (asking.sumsUp()) {
            elements.add(lineElement(agentPullLine(context, pull, room)));
        } else if (asking.onThread()) {
            threadLines(thread, room).forEach(row -> elements.add(lineElement(row)));
        } else {
            String about = context.isEmpty() ? "" : " · " + context;
            elements.add(lineElement(Line.from(
                    Span.styled(" Agent  ", theme.label()),
                    Span.styled(agent, Style.EMPTY.bold()),
                    Span.styled(cut(about, room - agent.length() - 8), theme.label()))));
        }
        boolean optional = (brief.isPresent()
                        || job.isPresent()
                        || pull.isPresent()
                        || thread.flatMap(ThreadBrief.Read::brief).isPresent())
                && asking.edit().text().isBlank();
        if (asking.switchable()) {
            elements.add(lineElement(agentModesLine(asking)));
            elements.add(lineElement(line(
                    cut("        " + agentLimits(asking), room),
                    asking.write() ? Style.EMPTY.fg(theme.warning()) : theme.label())));
        } else {
            elements.add(lineElement(agentModeLine(asking, room)));
        }
        if (modelRows(asking) > 0) {
            elements.add(lineElement(agentModelLine(state.agents().models().chosen(asking.kind()), room)));
        }
        if (asking.onJob()) {
            elements.add(lineElement(agentLogLine(job, agent, room)));
        } else if (asking.sumsUp()) {
            elements.add(lineElement(agentDiffLine(pull, reading, room)));
        }
        List<Line> typed = window(editor.rows(), editor.cursorRow(), agentEditorRows(asking, height));
        if (asking.onThread()) {
            elements.add(lines(typed, agentEditorRows(asking, height)));
            addPreview(elements, thread, width, height);
        } else {
            elements.add(lines(typed));
        }
        Line footer;
        if (asking.discarding()) {
            footer = view.warningLine("Esc again drops your question; ctrl+s sends it");
        } else if (asking.note().isPresent()) {
            footer = view.warningLine(TerminalText.clean(asking.note().get()));
        } else {
            footer = line(agentAskKeys(asking, optional, room), theme.label());
        }
        elements.add(lineElement(footer));
        String title = asking.follows().isPresent()
                ? " Reply to " + asking.kind().title() + " · " + asking.repo().fullName() + " "
                : " Ask " + asking.kind().title() + " about " + asking.repo().fullName() + " ";
        if (asking.onIssue()) {
            title = " " + IssueBrief.titled(context, asking.write()) + (asking.write() ? " to " : " with ") + agent
                    + " · " + asking.repo().fullName() + " ";
        } else if (asking.onJob()) {
            title = (asking.write() ? " Fix" : " Explain") + " a failed job with " + agent + " · "
                    + asking.repo().fullName() + " ";
        } else if (asking.sumsUp()) {
            title = " Ask " + agent + " about " + PullBrief.named(asking.repo(), context) + " ";
        } else if (asking.onThread()) {
            title = " Explain a review thread with " + agent + " · "
                    + asking.repo().fullName() + " ";
        } else if (asking.write()) {
            title = " Delegate · " + asking.repo().fullName() + " ";
        }
        return view.popup(title, elements)
                .borderColor(asking.write() ? theme.warning() : theme.accent())
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The keys of the question: on a narrow screen, those that say the least go first. */
    private static String agentAskKeys(AgentPopup.Asking asking, boolean optional, int room) {
        List<String> keys = new ArrayList<>();
        keys.add("ctrl+s " + asking.verb(asking.write()));
        if (asking.switchable()) {
            keys.add("tab to " + (asking.write() ? "Read-only" : "Write"));
        }
        keys.add(optional ? "prompt optional" : "enter new line");
        keys.add(asking.several() ? "esc back" : "esc cancel");
        String all = " " + String.join(" · ", keys);
        if (CharWidth.of(all) <= room) {
            return all;
        }
        keys.remove(keys.size() - 2);
        return " " + String.join(" · ", keys);
    }

    /** Both modes with what each does, the one on marked: Tab goes to the other. */
    private Line agentModesLine(AgentPopup.Asking asking) {
        boolean write = asking.write();
        return Line.from(
                Span.styled(" Mode   ", theme.label()),
                Span.styled(
                        (write ? "○" : "●") + " Read-only: " + asking.verb(false),
                        write ? theme.label() : Style.EMPTY.fg(theme.success()).bold()),
                Span.raw("  "),
                Span.styled(
                        (write ? "●" : "○") + " Write: " + asking.verb(true),
                        write ? Style.EMPTY.fg(theme.warning()).bold() : theme.label()));
    }

    /** What the mode on lets the agent do, and where. */
    private static String agentLimits(AgentPopup.Asking asking) {
        boolean codex = asking.kind() == AgentKind.CODEX;
        if (asking.write()) {
            return (codex ? "Codex's workspace sandbox" : "No sandbox") + " · a new worktree and branch";
        }
        return "Changes nothing · " + (codex ? "shell in a read-only sandbox · " : "reads ") + asking.folder();
    }

    /** The failed job: its name and the step that failed. */
    private Line agentJobLine(Optional<JobBrief> job, int room) {
        String name = job.map(JobBrief::title).orElse("");
        String step = job.map(JobBrief::step)
                .filter(text -> !text.isEmpty())
                .map(text -> " · failed at " + text)
                .orElse(job.isEmpty() ? "its log is closed" : "");
        String shown = cut(name, room - 8);
        return Line.from(
                Span.styled(" Job    ", theme.label()),
                Span.styled(shown, Style.EMPTY.bold()),
                Span.styled(cut(step, room - 8 - CharWidth.of(shown)), theme.label()));
    }

    /** That the log leaves the machine, and with what risk: GitHub masks only the secrets it knows. */
    private Line agentLogLine(Optional<JobBrief> job, String agent, int room) {
        String lines = plural(String.valueOf(job.map(JobBrief::lines).orElse(0)), "line");
        String full = lines + " sent to " + agent + "'s provider · may hold secrets";
        String text = CharWidth.of(full) <= room - 8 ? full : lines + " to its provider, may hold secrets";
        return Line.from(
                Span.styled(" Log    ", theme.label()),
                Span.styled(cut(text, room - 8), Style.EMPTY.fg(theme.warning())));
    }

    /** The pull request, by its number and its title. */
    private Line agentPullLine(String context, Optional<PullBrief> pull, int room) {
        String title = pull.map(PullBrief::title).orElse("");
        return Line.from(
                Span.styled(" PR     ", theme.label()),
                Span.styled(cut(context.substring("PR ".length()) + " " + title, room - 8), Style.EMPTY.bold()));
    }

    /** The review thread: its file and lines, the commit it started on, and what of it goes. */
    private List<Line> threadLines(Optional<ThreadBrief.Read> thread, int room) {
        Optional<ThreadBrief> brief = thread.flatMap(ThreadBrief.Read::brief);
        if (brief.isEmpty()) {
            String why = thread.flatMap(ThreadBrief.Read::failure)
                    .map(message -> "✗ " + TerminalText.clean(message).strip())
                    .orElse("⋯ reading it");
            return List.of(
                    Line.from(Span.styled(" Thread ", theme.label()), Span.raw(cut(why, room - 8))),
                    line(" Rev", theme.label()),
                    line(" Sent", theme.label()));
        }
        ThreadBrief read = brief.get();
        Style warning = Style.EMPTY.fg(theme.warning());
        String state = " · " + read.state();
        return List.of(
                Line.from(
                        Span.styled(" Thread ", theme.label()),
                        Span.styled(cutStart(read.place(), room - 8 - state.length()), Style.EMPTY.bold()),
                        Span.styled(state, theme.label())),
                Line.from(
                        Span.styled(" Rev    ", theme.label()),
                        Span.styled(
                                cut(read.revision(), room - 8),
                                read.outdated() || read.moved() ? warning : theme.label())),
                Line.from(
                        Span.styled(" Sent   ", theme.label()),
                        Span.styled(cut(read.sent(), room - 8), read.whole() ? theme.label() : warning)));
    }

    /** A long path keeps its end, which names the file and the lines. */
    private static String cutStart(String text, int room) {
        int from = 0;
        while (from < text.length() && CharWidth.of(text.substring(from)) + (from > 0 ? 1 : 0) > room) {
            from = text.offsetByCodePoints(from, 1);
        }
        return from == 0 ? text : "…" + text.substring(from);
    }

    /** The code and the comments of the thread as they are sent, under the question. */
    private void addPreview(List<Element> elements, Optional<ThreadBrief.Read> thread, int width, int height) {
        int visible = agentPreviewRows(height);
        List<String> rows = thread.flatMap(ThreadBrief.Read::brief)
                .map(brief -> brief.preview(agentPreviewWidth(width)))
                .orElse(List.of());
        int start = Math.min(thread.map(ThreadBrief.Read::scroll).orElse(0), Math.max(0, rows.size() - visible));
        int end = Math.min(rows.size(), start + visible);
        String position =
                rows.size() > visible ? " · lines %d–%d of %d · pgup/pgdn".formatted(start + 1, end, rows.size()) : "";
        elements.add(lineElement(line(" Preview" + position, theme.label())));
        elements.add(lines(
                rows.subList(start, end).stream()
                        .map(row -> Line.from(Span.raw(" " + row)))
                        .toList(),
                visible));
    }

    /** How much of the diff goes with the question, and which files do not. */
    private Line agentDiffLine(Optional<PullBrief> pull, boolean reading, int room) {
        String text = reading ? "⋯ reading it" : pull.map(PullBrief::diff).orElse("not read");
        boolean warned = !reading && pull.filter(PullBrief::whole).isEmpty();
        return Line.from(
                Span.styled(" Diff   ", theme.label()),
                Span.styled(cut(text, room - 8), warned ? Style.EMPTY.fg(theme.warning()) : theme.label()));
    }

    /** The issue, by its title, with what goes with it. */
    private Line agentIssueLine(Optional<IssueBrief> brief, boolean pending, int room) {
        String name = brief.map(IssueBrief::title).orElse("");
        String state = pending ? "⋯ reading it" : brief.map(IssueBrief::said).orElse("could not be read");
        String after = name.isEmpty() ? state : " · " + state;
        return Line.from(
                Span.styled(" Issue  ", theme.label()),
                Span.styled(cut(name, room - 8 - CharWidth.of(after)), Style.EMPTY.bold()),
                Span.styled(after, theme.label()));
    }

    /** What the agent may do, and where: the last thing said before Ctrl+S sends the question. */
    private Line agentModeLine(AgentPopup.Asking asking, int room) {
        String mode = asking.write() ? "Write" : "Read-only";
        String where = asking.kind() == AgentKind.HERMES
                ? "profile hooks and plugins can run"
                : asking.write() && asking.follows().isEmpty()
                        ? "a new worktree"
                        : asking.folder().toString();
        boolean codex = asking.kind() == AgentKind.CODEX;
        String limits = asking.write()
                ? codex ? "Codex's workspace sandbox · " : "no sandbox · "
                : codex ? "shell in a read-only sandbox · " : "";
        Style style = Style.EMPTY.fg(asking.write() ? theme.warning() : theme.success());
        return Line.from(
                Span.styled(" Mode   ", theme.label()),
                Span.styled(mode, style.bold()),
                Span.styled(" · " + cut(limits + where, room - mode.length() - 11), theme.label()));
    }

    /** The conversation leaves the read-only question behind: what the agent may do there, then Enter. */
    private Element agentOpenDialog(AgentQuestion run, int width) {
        String agent = run.kind().title();
        return agentConfirm(
                List.of(
                        view.questionLine(
                                run.kind().readsInTab()
                                        ? "Open this conversation with " + agent + " in a Herdr tab?"
                                        : "Show the command that goes on with " + agent + " in a terminal?"),
                        line(
                                agent + " runs there as you set it up, with its normal tools: it may change files in "
                                        + run.folder() + ".",
                                Style.EMPTY),
                        line("It goes on when gh-luna quits. What is said there does not show here.", theme.label())),
                width);
    }

    private Element agentConfirm(List<Line> question, int width) {
        int dialogWidth = confirmWidth(width);
        List<Element> rows = new ArrayList<>();
        for (Line line : question) {
            wrap(line, dialogWidth - 5).forEach(row -> rows.add(lineElement(padded(row))));
        }
        rows.add(lineElement(Line.empty()));
        rows.add(lineElement(padded(view.confirmChips(List.of(), "back"))));
        return dialog(" Confirm ", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(dialogWidth)
                .length(rows.size() + 2);
    }

    /** The state of a run in a few words, with the time spent when it is known and what the agent does now. */
    static String agentState(AgentQuestion run, Instant now) {
        Optional<String> time = run.elapsed(now).map(AgentQuestion::clock);
        String spent = time.map(value -> " · " + value).orElse("");
        String in = time.map(value -> " in " + value).orElse("");
        String after = time.map(value -> " after " + value).orElse("");
        return switch (run.status()) {
            case STARTING -> "⋯ Starting" + spent;
            case WORKING -> "⋯ Working" + spent + (run.doing().isEmpty() ? "" : " · " + run.doing());
            case NEEDS_YOU -> "? Needs you" + spent + (run.doing().isEmpty() ? "" : " · " + run.doing());
            case DONE -> "✓ Answered" + in;
            case FAILED -> "✗ Failed" + after;
            case STOPPED -> "! Stopped" + after;
        };
    }

    /** Where a conversation is, after its state: hidden behind gh-luna, or in a tab of Herdr. */
    static String tabState(AgentQuestion run) {
        if (run.inTab().isEmpty()) {
            return " · background";
        }
        if (run.status() == AgentQuestion.Status.NEEDS_YOU) {
            return "";
        }
        AgentQuestion.InTab tab = run.inTab().get();
        if (tab.closing()) {
            return " · closing its Herdr tab";
        }
        if (tab.open()) {
            return " · in a Herdr tab";
        }
        if (run.worktreeNote().isPresent()) {
            return " · " + run.worktreeNote().get();
        }
        return tab.opening() ? " · opening a Herdr tab" : " · its Herdr tab is closed";
    }

    /** A run: its state, the question, and the answer laid out from Markdown as it arrives. */
    private Element agentRunDialog(
            List<KeyMap.Hint> statusKeys,
            AgentQuestion run,
            AgentPopup.Showing showing,
            int width,
            int height,
            Instant now) {
        int room = agentTextWidth(width);
        List<CommentText.Row> rows = AgentAnswerText.rows(run, room);
        int visible = agentVisibleRows(run, width, height);
        int last = Math.max(0, rows.size() - visible);
        int start = showing.following() ? last : Math.min(showing.scroll(), last);
        int end = Math.min(rows.size(), start + visible);
        List<Element> elements = new ArrayList<>();
        elements.add(lineElement(Line.from(
                Span.raw(" "),
                Span.styled(
                        fit(
                                run.task().map(task -> task.label() + " · ").orElse("")
                                        + agentState(run, now)
                                        + tabState(run),
                                Math.max(1, room)),
                        agentStyle(run.status())))));
        // A conversation has its questions among the rows below: this one then only counts them
        elements.add(lineElement(
                run.earlier().isEmpty()
                        ? Line.from(
                                Span.styled(" Q  ", theme.label()),
                                Span.styled(
                                        fit(TerminalText.clean(run.firstLine()), Math.max(1, room - 3)),
                                        Style.EMPTY.bold()))
                        : line(" Conversation of " + (run.earlier().size() + 1) + " questions", theme.label())));
        // A failure says why, and what did not go, on fixed rows above the answer, wherever the answer is scrolled
        List<String> reason = agentReason(run, width);
        if (!reason.isEmpty()) {
            reason.forEach(row -> elements.add(lineElement(line(" " + row, agentStyle(run.status())))));
            elements.add(lineElement(Line.empty()));
        }
        Optional<CommentText.Link> chosen = showing.links().link(CommentText.links(rows));
        TextSearch search = showing.search();
        String place = TextSearch.agentPlace(run.id());
        Map<Integer, List<TextSearch.Piece>> found = TextSearch.marked(rows, search.marks(place, ""));
        List<Line> text = new ArrayList<>();
        for (int index = start; index < end; index++) {
            text.add(indented(view.found(view.markedSpans(rows.get(index), chosen, index), found.get(index))));
        }
        elements.add(lines(text, visible));
        Optional<Line> searching = view.searchLine(search, place, rows, room);
        Line footer;
        if (search.typing() && searching.isPresent()) {
            footer = searching.get();
        } else if (showing.opening() == AgentPopup.Showing.Opening.WAITING) {
            footer = view.warningLine("⋯ Opening " + run.kind().title() + " in a Herdr tab");
        } else if (showing.note().isPresent()) {
            footer = line(" " + TerminalText.clean(showing.note().get()), theme.label());
        } else if (searching.isPresent()) {
            footer = searching.get();
        } else {
            String position = rows.size() > visible ? "  lines %d–%d of %d".formatted(start + 1, end, rows.size()) : "";
            if (run.hasWorktree()) {
                List<Span> spans = new ArrayList<>(
                        popupKeys(statusKeys, room - CharWidth.of(position)).spans());
                spans.add(Span.styled(position, theme.label()));
                footer = Line.from(spans);
            } else {
                String keys;
                if (run.tabbed()) {
                    keys = run.running()
                            ? (run.steerable() ? " R steer ·" : "")
                                    + " x stop · t go to tab · esc hide, it keeps running"
                            : (run.continuable() ? " R reply" : " y copy")
                                    + (run.continuable() || run.reachable() ? " · t go to tab" : "")
                                    + " · n new question · esc close";
                } else {
                    keys = run.running()
                            ? " x stop · y copy · esc hide, it keeps running"
                            : (run.continuable()
                                            ? " R reply · "
                                                    + (run.kind().readsInTab() ? "t open in Herdr" : "t command")
                                            : " y copy")
                                    + " · n new question · esc close";
                }
                if (run.removable()) {
                    keys = " del remove ·" + keys;
                }
                footer = line(AppView.withFind(keys + position, room), theme.label());
            }
        }
        elements.add(lineElement(footer));
        String model = run.model().map(_ -> " · " + modelName(run.model())).orElse("");
        return view.popup(" " + run.kind().title() + model + " · " + run.repo().fullName() + " ", elements)
                .width(readerWidth(width))
                .length(height - 2);
    }

    /** The keys of a conversation with a link, or for which J lists an item, right after Esc, since a narrow bar drops the middle ones. */
    private static List<KeyMap.Hint> withConversationLinks(
            List<KeyMap.Hint> hints, List<CommentText.Link> links, Optional<CommentText.Link> chosen, boolean listed) {
        List<KeyMap.Hint> added = links.isEmpty() ? new ArrayList<>() : linkHints(chosen);
        if (listed) {
            added.add(KeyMap.TEXT_LINKS_HINT);
        }
        List<KeyMap.Hint> shown = new ArrayList<>(hints);
        shown.addAll(shown.stream().map(KeyMap.Hint::key).toList().indexOf("esc") + 1, added);
        return List.copyOf(shown);
    }

    private static List<KeyMap.Hint> popupHints(CloudRow row, AppState state) {
        List<KeyMap.Hint> hints = KeyMap.cloudHints(row, state.onAgents());
        return state.agentsTab().isPresent()
                ? hints.stream().filter(hint -> !hint.key().equals("g")).toList()
                : hints;
    }

    /** What the keys do on the agents screen. */
    static List<KeyMap.Hint> screenHints(AppState state, int width) {
        return screenHints(state, width, backName(state.agents().list().back(), state));
    }

    /** What the keys do on the list of agents on screen, where Esc goes back to {@code back}. */
    static List<KeyMap.Hint> screenHints(AppState state, int width, String back) {
        AgentRuns agents = state.agentRuns();
        AgentList list = agents.list();
        if (list.typing()) {
            return KeyMap.FILTER_HINTS;
        }
        if (list.proposed().isPresent()) {
            AgentList.Proposal proposal = list.proposed().get();
            return proposal.change() == AgentList.Change.STOP
                    ? KeyMap.CANCEL_RUN_HINTS
                    : removalHints(proposal.removals(), proposal.worktree());
        }
        if (agents.selectedRow().orElse(null) instanceof CloudRow row) {
            return KeyMap.cloudRowHints(
                    row, list.escapable(), back, !list.marked().isEmpty());
        }
        if (agents.selectedRow().orElse(null) instanceof ResumedRow) {
            return KeyMap.withWork(KeyMap.resumedRowHints(
                    list.escapable(), back, !list.marked().isEmpty()));
        }
        Optional<AgentQuestion> selected = agents.selected();
        List<KeyMap.Hint> hints = KeyMap.agentsHints(
                selected.isPresent(),
                selected.map(AgentQuestion::running).orElse(false),
                selected.filter(run -> run.steerable() || run.continuable()).isPresent(),
                list.escapable(),
                back,
                !list.marked().isEmpty(),
                selected.filter(run -> listsItems(run, state, width)).isPresent());
        return selected.filter(AgentQuestion::hasWorktree).isPresent() ? KeyMap.withWork(hints) : hints;
    }
}
