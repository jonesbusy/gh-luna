package io.github.jonesbusy.ghluna.tui;

import static dev.tamboui.toolkit.Toolkit.column;
import static dev.tamboui.toolkit.Toolkit.dialog;
import static dev.tamboui.toolkit.Toolkit.panel;
import static dev.tamboui.toolkit.Toolkit.richText;
import static dev.tamboui.toolkit.Toolkit.row;
import static dev.tamboui.toolkit.Toolkit.spacer;
import static dev.tamboui.toolkit.Toolkit.stack;
import static dev.tamboui.toolkit.Toolkit.text;

import dev.tamboui.layout.Padding;
import dev.tamboui.style.Style;
import dev.tamboui.text.Line;
import dev.tamboui.text.Span;
import dev.tamboui.text.Text;
import dev.tamboui.toolkit.element.Element;
import dev.tamboui.toolkit.elements.TextElement;
import io.github.jonesbusy.ghluna.git.GitStatus;
import io.github.jonesbusy.ghluna.github.RepoInfo;
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.github.WorkClient;
import io.github.jonesbusy.ghluna.github.WorkItem;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import io.github.jonesbusy.ghluna.tui.PickerState.Context;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A pure function of state, size and theme: no I/O, no mutation. */
public final class AppView {

    /** Below this size the screen shows a "too small" message instead of a broken layout. */
    public static final int MIN_WIDTH = 50;

    public static final int MIN_HEIGHT = 12;

    /** Rows of chrome around the panel body: header, status bar, panel border (2) and padding (2). */
    static final int CHROME_ROWS = 6;

    /** Rows above the repository rows in the picker: summary (up to 2), scope, folder, blank. */
    static final int PICKER_HEAD_ROWS = 5;

    /** Rows of the scope dialog that are not options: border (2), login field, blank, hints. */
    static final int DIALOG_CHROME_ROWS = 6;

    private static final int NAME_WIDTH = 40;

    /** Rows under the dashboard and list bodies that the detail of the selected item takes: blank, title, facts, link. */
    static final int DETAIL_ROWS = 4;

    private final Theme theme;
    private final String version;
    private final Clock clock;

    public AppView(Theme theme, String version) {
        this(theme, version, Clock.systemDefaultZone());
    }

    /** The clock sets the ages shown next to items, so tests pass a fixed one. */
    public AppView(Theme theme, String version, Clock clock) {
        this.theme = theme;
        this.version = version;
        this.clock = clock;
    }

    public static int pageRows(int height) {
        return Math.max(1, height - CHROME_ROWS - PICKER_HEAD_ROWS);
    }

    public Element render(AppState state, int width, int height) {
        if (width < MIN_WIDTH || height < MIN_HEIGHT) {
            return tooSmall(width, height);
        }
        int bodyRows = Math.max(1, height - CHROME_ROWS);
        Instant now = Instant.now(clock);
        Element screen = column(
                header(state),
                panel(title(state), body(state, bodyRows, now))
                        .rounded()
                        .borderColor(theme.border())
                        .padding(Padding.symmetric(1, 2))
                        .fill(),
                statusBar(state));
        if (state.helpVisible()) {
            return stack(screen, help());
        }
        if (state.screen() == Screen.PICKER && state.picker().context().open()) {
            return stack(screen, scopeDialog(state.picker(), height));
        }
        return screen;
    }

    private static String title(AppState state) {
        return switch (state.screen()) {
            case DASHBOARD -> " Dashboard ";
            case PICKER -> " Repositories ";
            case REPOSITORY -> " " + state.open().repo() + " ";
        };
    }

    private Element body(AppState state, int bodyRows, Instant now) {
        return switch (state.screen()) {
            case DASHBOARD -> dashboard(state.dashboard(), bodyRows, now);
            case PICKER -> picker(state.picker(), bodyRows);
            case REPOSITORY -> repository(state.open(), bodyRows, now);
        };
    }

    /** On the start pages the header names both homes, so Tab's two places are always visible. */
    private Element header(AppState state) {
        List<Span> spans = new ArrayList<>();
        spans.add(Span.styled(" gh-luna", Style.EMPTY.bold().fg(theme.accent())));
        if (state.screen() != Screen.REPOSITORY) {
            spans.add(Span.raw("    "));
            spans.add(homeTab("Dashboard", state.screen() == Screen.DASHBOARD));
            spans.add(Span.raw("   "));
            spans.add(homeTab("Repositories", state.screen() == Screen.PICKER));
        }
        return row(
                        richText(Text.from(Line.from(spans))).fill(),
                        text("v" + version + " ").dim().right().fill())
                .length(1);
    }

    /** The active home is bracketed as well as bold, so it still shows without color. */
    private Span homeTab(String label, boolean active) {
        return active
                ? Span.styled("[" + label + "]", Style.EMPTY.bold().fg(theme.accent()))
                : Span.styled(label, Style.EMPTY.dim());
    }

    private Element picker(PickerState picker, int bodyRows) {
        List<PickerState.Row> rows = picker.rows();
        List<Line> head = new ArrayList<>(summary(picker));
        head.add(scopeLine(picker));
        head.add(folder(picker));
        if (picker.filtering() || !picker.filter().isEmpty()) {
            head.add(filterLine(picker));
        }
        head.add(Line.empty());

        int room = Math.max(1, bodyRows - head.size());
        if (rows.isEmpty()) {
            head.addAll(emptyList(picker));
            return lines(head.toArray(Line[]::new));
        }
        return lines(windowed(picker, rows, room, head).toArray(Line[]::new));
    }

    private List<Line> windowed(PickerState picker, List<PickerState.Row> rows, int room, List<Line> head) {
        List<Line> lines = new ArrayList<>();
        int cursor = picker.clampedCursor();
        int cursorLine = 0;
        for (int index = 0; index < rows.size(); index++) {
            boolean selected = index == cursor;
            if (selected) {
                cursorLine = lines.size();
            }
            lines.add(
                    switch (rows.get(index)) {
                        case PickerState.Row.Header header -> groupHeader(header, selected);
                        case PickerState.Row.Item item -> entryRow(item.entry(), selected);
                    });
        }
        int start = Math.max(0, Math.min(cursorLine - room / 2, lines.size() - room));
        List<Line> window = new ArrayList<>(head);
        window.addAll(lines.subList(start, Math.min(lines.size(), start + room)));
        return window;
    }

    /** One or two lines saying what GitHub answered, and what to do about it. Each line fits in 80 columns. */
    private List<Line> summary(PickerState picker) {
        Optional<RepoListing> remote = picker.remote();
        if (remote.isEmpty()) {
            return List.of(Line.from(
                    Span.styled("⋯ ", Style.EMPTY.dim()),
                    Span.styled("Asking GitHub for the repositories of this scope", Style.EMPTY.dim())));
        }
        return switch (remote.get()) {
            case RepoListing.Partial partial ->
                List.of(Line.from(
                        Span.styled("⋯ ", Style.EMPTY.dim()),
                        Span.styled(
                                partial.repos().size() + " repositories so far, still loading", Style.EMPTY.dim())));
            case RepoListing.Listed listed ->
                List.of(Line.from(
                        Span.styled("✓ ", Style.EMPTY.fg(theme.success()).bold()),
                        Span.styled("signed in as ", Style.EMPTY.bold()),
                        Span.styled(
                                listed.login(), Style.EMPTY.fg(theme.accent()).bold()),
                        Span.styled(
                                ", " + listed.repos().size() + " repositories in this scope, token from "
                                        + listed.tokenSource(),
                                Style.EMPTY.dim())));
            case RepoListing.NoToken ignored ->
                List.of(
                        Line.from(
                                Span.styled(
                                        "! ", Style.EMPTY.fg(theme.warning()).bold()),
                                Span.styled("No GitHub token, showing local clones only.", Style.EMPTY)),
                        line("  Run gh auth login, or set GH_TOKEN.", Style.EMPTY.dim()));
            case RepoListing.Rejected rejected ->
                List.of(
                        Line.from(
                                Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                                Span.styled(
                                        "GitHub rejected the token from " + rejected.tokenSource() + ".", Style.EMPTY)),
                        line("  Showing local clones only. Run gh auth refresh.", Style.EMPTY.dim()));
            case RepoListing.Failed failed ->
                List.of(Line.from(
                        Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()),
                        Span.styled("Could not list repositories: " + failed.message(), Style.EMPTY)));
            case RepoListing.Owners ignored -> List.of(Line.empty());
        };
    }

    private Line scopeLine(PickerState picker) {
        return Line.from(
                Span.styled("Scope   ", Style.EMPTY.dim()),
                Span.styled(RepoScope.label(picker.scope(), picker.login()), Style.EMPTY.bold()),
                Span.styled("   c to change", Style.EMPTY.dim()));
    }

    private static Line folder(PickerState picker) {
        return Line.from(
                Span.styled("Folder  ", Style.EMPTY.dim()),
                Span.raw(picker.root().toString()),
                Span.styled(
                        " · depth " + CloneFinder.DEFAULT_DEPTH + " · "
                                + picker.locals().size() + (picker.locals().size() == 1 ? " clone" : " clones"),
                        Style.EMPTY.dim()));
    }

    private Line filterLine(PickerState picker) {
        Style accent = Style.EMPTY.fg(theme.accent()).bold();
        return Line.from(
                Span.styled("/ ", accent),
                Span.raw(picker.filter()),
                Span.styled(picker.filtering() ? "▏" : "", accent));
    }

    private List<Line> emptyList(PickerState picker) {
        if (!picker.scanned() && picker.loadingRemote()) {
            return List.of(line("⋯ Looking for clones and repositories", Style.EMPTY.dim()));
        }
        if (!picker.filter().isEmpty()) {
            return List.of(line("No repository matches \"" + picker.filter() + "\".", Style.EMPTY.dim()));
        }
        if (picker.loadingRemote()) {
            return List.of(line("⋯ No local clones in this folder. Waiting for GitHub.", Style.EMPTY.dim()));
        }
        return List.of(
                line("No repositories in this scope.", Style.EMPTY.bold()),
                line("Press c to choose another scope, or start gh-luna inside a clone.", Style.EMPTY.dim()));
    }

    private Line groupHeader(PickerState.Row.Header header, boolean selected) {
        String marker = header.folded() ? "▸ " : "▾ ";
        return Line.from(
                Span.styled(
                        selected ? "› " : "  ", Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(marker + header.group() + " ", Style.EMPTY.bold().fg(theme.accent())),
                Span.styled("(" + header.count() + ")", Style.EMPTY.dim()));
    }

    private Line entryRow(Entry entry, boolean selected) {
        Style name = selected ? Style.EMPTY.bold() : Style.EMPTY;
        String dot = entry.current() ? "●" : "○";
        return Line.from(
                Span.styled(
                        selected ? "› " : "  ", Style.EMPTY.fg(theme.accent()).bold()),
                Span.styled(dot + " ", entry.current() ? Style.EMPTY.fg(theme.accent()) : Style.EMPTY.dim()),
                Span.styled(pad(entry.repo().fullName(), NAME_WIDTH), name),
                Span.styled(entry.source().label(), Style.EMPTY.dim()));
    }

    private Element repository(AppState.OpenRepo open, int bodyRows, Instant now) {
        RepoWork work = open.work();
        List<Line> head = new ArrayList<>();
        head.add(tabStrip(work));
        head.add(Line.empty());
        return switch (work.section()) {
            case OVERVIEW -> {
                head.addAll(overview(open));
                yield lines(head.toArray(Line[]::new));
            }
            case PULLS -> itemList(head, work.pulls(), bodyRows, work.section(), now);
            case ISSUES -> itemList(head, work.issues(), bodyRows, work.section(), now);
        };
    }

    private List<Line> overview(AppState.OpenRepo open) {
        RepoPlan plan = RepoPlan.of(open);
        List<Line> lines = new ArrayList<>();
        lines.add(field("Clone", open.path().map(Path::toString).orElse("not cloned yet")));
        lines.add(field("Branch", branchText(open)));
        lines.add(field("Changes", changesText(open)));
        lines.add(field("Fork", forkText(open)));
        lines.add(Line.empty());
        lines.addAll(nextStepLines(open, plan));
        return lines;
    }

    /** One line naming the tabs. The active tab is bracketed, so it reads without color; lists show their count. */
    private Line tabStrip(RepoWork work) {
        List<Span> spans = new ArrayList<>();
        for (Section section : Section.values()) {
            boolean active = section == work.section();
            String label = (active
                    ? "[" + section.label() + tabCount(work, section) + "]"
                    : section.label() + tabCount(work, section));
            spans.add(Span.styled(label, active ? Style.EMPTY.bold().fg(theme.accent()) : Style.EMPTY.dim()));
            spans.add(Span.raw("    "));
        }
        return Line.from(spans);
    }

    private static String tabCount(RepoWork work, Section section) {
        Pane pane = switch (section) {
            case OVERVIEW -> null;
            case PULLS -> work.pulls();
            case ISSUES -> work.issues();
        };
        if (pane == null) {
            return "";
        }
        return switch (pane.items()) {
            case Items.Ready ready ->
                " " + ready.items().size() + (ready.items().size() == WorkClient.LIMIT ? "+" : "");
            case Items.Loading ignored -> " …";
            case Items.NeedsSignIn ignored -> " !";
            case Items.Failed ignored -> " !";
        };
    }

    /** The list of the tab, its selected item in full underneath. The detail takes DETAIL_ROWS, so the list gives way. */
    private Element itemList(List<Line> head, Pane pane, int bodyRows, Section section, Instant now) {
        List<Line> lines = new ArrayList<>(head);
        String noun = section == Section.PULLS ? "pull requests" : "issues";
        switch (pane.items()) {
            case Items.Ready ready
            when ready.items().isEmpty() ->
                lines.add(line("No open " + noun + " in this repository.", Style.EMPTY.bold()));
            case Items.Ready ready -> {
                int cursor = pane.clampedCursor();
                List<Line> rows = new ArrayList<>();
                for (int index = 0; index < ready.items().size(); index++) {
                    rows.add(listRow(section, ready.items().get(index), index == cursor, now));
                }
                int room = Math.max(1, bodyRows - lines.size() - DETAIL_ROWS);
                lines.addAll(window(rows, cursor, room));
                lines.addAll(detail(ready.items().get(cursor), now));
            }
            case Items.Loading ignored -> lines.add(line("⋯ Asking GitHub for " + noun, Style.EMPTY.dim()));
            case Items.NeedsSignIn ignored -> {
                lines.add(line(
                        "! Sign in to see " + noun,
                        Style.EMPTY.fg(theme.warning()).bold()));
                lines.add(line("  Run gh auth login, or set GH_TOKEN, then press r.", Style.EMPTY.dim()));
            }
            case Items.Failed failed -> lines.add(failure(failed.message()));
        }
        return lines(lines.toArray(Line[]::new));
    }

    private Element dashboard(Dashboard dashboard, int bodyRows, Instant now) {
        List<Line> head = List.of(dashboardStatus(dashboard));
        List<Dashboard.Row> rows = dashboard.rows();
        int cursor = dashboard.clampedCursor();
        List<Line> body = new ArrayList<>();
        int cursorLine = 0;
        int index = 0;
        for (Dashboard.Group group : Dashboard.Group.values()) {
            Items items = dashboard.items(group);
            body.add(sectionHeading(group.label(), items));
            if (items instanceof Items.Ready ready && !ready.items().isEmpty()) {
                for (WorkItem item : ready.items()) {
                    if (index == cursor) {
                        cursorLine = body.size();
                    }
                    body.add(dashboardRow(item, index == cursor, now));
                    index++;
                }
            } else {
                body.add(groupNote(items));
            }
            body.add(Line.empty());
        }
        List<Line> lines = new ArrayList<>(head);
        int room = Math.max(1, bodyRows - head.size() - DETAIL_ROWS);
        lines.addAll(window(body, cursorLine, room));
        if (!rows.isEmpty()) {
            lines.addAll(detail(rows.get(cursor).item(), now));
        }
        return lines(lines.toArray(Line[]::new));
    }

    /** Blank unless something needs the user: a missing sign in, a failure, or a load still running. */
    private Line dashboardStatus(Dashboard dashboard) {
        List<Items> all = List.of(
                dashboard.items(Dashboard.Group.MINE),
                dashboard.items(Dashboard.Group.REVIEW),
                dashboard.items(Dashboard.Group.ASSIGNED));
        if (all.stream().anyMatch(Items.NeedsSignIn.class::isInstance)) {
            return Line.from(
                    Span.styled("! ", Style.EMPTY.fg(theme.warning()).bold()),
                    Span.styled(
                            "Sign in to see your work: run gh auth login, or set GH_TOKEN, then press r.",
                            Style.EMPTY));
        }
        Optional<String> failure = all.stream()
                .filter(Items.Failed.class::isInstance)
                .map(items -> ((Items.Failed) items).message())
                .findFirst();
        if (failure.isPresent()) {
            return failure(failure.get());
        }
        if (all.stream().anyMatch(Items.Loading.class::isInstance)) {
            return line("⋯ Asking GitHub for your work", Style.EMPTY.dim());
        }
        return Line.empty();
    }

    private Line sectionHeading(String label, Items items) {
        String count = items instanceof Items.Ready ready ? " (" + ready.items().size() + ")" : "";
        return Line.from(
                Span.styled(label, Style.EMPTY.bold().fg(theme.accent())), Span.styled(count, Style.EMPTY.dim()));
    }

    /** What a group shows instead of rows: a load still running, a sign in, a failure, or that nothing is there. */
    private Line groupNote(Items items) {
        return switch (items) {
            case Items.Loading ignored -> line("  ⋯ Asking GitHub", Style.EMPTY.dim());
            case Items.NeedsSignIn ignored -> line("  Sign in to see this list", Style.EMPTY.dim());
            case Items.Failed failed -> failure("  " + failed.message());
            case Items.Ready ignored -> line("  None", Style.EMPTY.dim());
        };
    }

    private Line failure(String message) {
        return Line.from(Span.styled("✗ ", Style.EMPTY.fg(theme.error()).bold()), Span.styled(message, Style.EMPTY));
    }

    private Line dashboardRow(WorkItem item, boolean selected, Instant now) {
        return Line.from(
                marker(selected),
                Span.styled(pad("#" + item.number(), 7), Style.EMPTY),
                Span.styled(pad(item.title(), 34), selected ? Style.EMPTY.bold() : Style.EMPTY),
                Span.styled(pad(item.repo().fullName(), 26), Style.EMPTY.dim()),
                Span.styled(age(item.updatedAt(), now), Style.EMPTY.dim()));
    }

    /** A pull request shows its branch, an issue its labels; the status and the age are the same for both. */
    private Line listRow(Section section, WorkItem item, boolean selected, Instant now) {
        String middle = section == Section.PULLS ? item.branch().orElse("") : String.join(", ", item.labels());
        return Line.from(
                marker(selected),
                Span.styled(pad("#" + item.number(), 7), Style.EMPTY),
                Span.styled(pad(item.title(), 34), selected ? Style.EMPTY.bold() : Style.EMPTY),
                Span.styled(pad(middle, 18), Style.EMPTY.dim()),
                Span.styled(pad(statusWord(item), 8), statusStyle(item)),
                Span.styled(age(item.updatedAt(), now), Style.EMPTY.dim()));
    }

    /** Title, facts and link of the selected item: the whole record, since the rows cut it short. */
    private List<Line> detail(WorkItem item, Instant now) {
        String kind = item.kind() == WorkItem.Kind.PULL_REQUEST ? "pull request" : "issue";
        String ago = age(item.updatedAt(), now);
        String updated = ago.equals("now") ? "just now" : ago + " ago";
        return List.of(
                Line.empty(),
                line("#" + item.number() + "  " + item.title(), Style.EMPTY.bold()),
                line(
                        String.join(
                                " · ", kind, item.repo().fullName(), statusWord(item), "by " + item.author(), updated),
                        Style.EMPTY.dim()),
                line(item.url(), Style.EMPTY.dim()));
    }

    private static String statusWord(WorkItem item) {
        if (item.draft()) {
            return "draft";
        }
        return switch (item.state()) {
            case OPEN -> "open";
            case CLOSED -> "closed";
            case MERGED -> "merged";
        };
    }

    private Style statusStyle(WorkItem item) {
        return switch (item.state()) {
            case MERGED -> Style.EMPTY.fg(theme.accent());
            case OPEN -> item.draft() ? Style.EMPTY.dim() : Style.EMPTY;
            case CLOSED -> Style.EMPTY.dim();
        };
    }

    private Span marker(boolean selected) {
        return Span.styled(
                selected ? "› " : "  ", Style.EMPTY.fg(theme.accent()).bold());
    }

    /** Short relative age, as in lists: now, 5m, 3h, 2d, 4mo, 1y. */
    static String age(Instant updated, Instant now) {
        Duration gap = Duration.between(updated, now);
        long minutes = gap.toMinutes();
        if (minutes < 1) {
            return "now";
        }
        if (minutes < 60) {
            return minutes + "m";
        }
        long hours = gap.toHours();
        if (hours < 24) {
            return hours + "h";
        }
        long days = gap.toDays();
        if (days < 30) {
            return days + "d";
        }
        if (days < 365) {
            return days / 30 + "mo";
        }
        return days / 365 + "y";
    }

    /** The slice of rows that holds the cursor, kept near the middle so the selection stays in view. */
    static List<Line> window(List<Line> lines, int cursorLine, int room) {
        int start = Math.max(0, Math.min(cursorLine - room / 2, lines.size() - room));
        return lines.subList(start, Math.min(lines.size(), start + room));
    }

    private String branchText(AppState.OpenRepo open) {
        if (open.path().isEmpty() || open.git().isEmpty()) {
            return open.path().isEmpty() ? "no clone" : "reading";
        }
        GitStatus git = open.git().get();
        if (git.detached()) {
            return "not on a branch (detached HEAD)";
        }
        if (git.upstream().isEmpty()) {
            return git.branch() + ", no upstream branch";
        }
        String upstream = git.upstream().get();
        if (git.ahead() == 0 && git.behind() == 0) {
            return git.branch() + ", up to date with " + upstream;
        }
        return git.branch() + ", " + (git.ahead() > 0 ? git.ahead() + " ahead" : "")
                + (git.ahead() > 0 && git.behind() > 0 ? ", " : "")
                + (git.behind() > 0 ? git.behind() + " behind" : "") + " " + upstream;
    }

    private String changesText(AppState.OpenRepo open) {
        if (open.git().isEmpty()) {
            return "";
        }
        GitStatus git = open.git().get();
        if (git.clean()) {
            return "none";
        }
        return RepoPlan.changesWords(git) + ", not committed";
    }

    private String forkText(AppState.OpenRepo open) {
        if (open.info().isEmpty()) {
            return "asking GitHub";
        }
        return switch (open.info().get()) {
            case RepoInfo.Details details
            when details.fork() ->
                "fork of " + details.parent().map(RepoRef::fullName).orElse("its upstream") + ", default branch "
                        + details.defaultBranch();
            case RepoInfo.Details ignored -> "not a fork";
            case RepoInfo.Unavailable unavailable -> unavailable.reason();
        };
    }

    /** The one thing to do next: the running operation, the proposal awaiting Enter, or the offers and why. */
    private List<Line> nextStepLines(AppState.OpenRepo open, RepoPlan plan) {
        List<Line> lines = new ArrayList<>();
        if (open.running().isPresent()) {
            lines.add(line("⋯ " + open.running().get().label() + " running", Style.EMPTY.dim()));
        } else if (open.proposed().isPresent()) {
            lines.add(line(proposal(open, plan, open.proposed().get()), Style.EMPTY.bold()));
            lines.add(line("enter confirms · esc cancels", Style.EMPTY.dim()));
        } else {
            plan.update().ifPresent(offer -> lines.add(offerLine("enter", offer.text())));
            plan.syncFork().ifPresent(offer -> lines.add(offerLine("s", offer.text())));
            if (plan.update().isEmpty()) {
                plan.blocked().ifPresent(reason -> lines.add(line(reason, Style.EMPTY.dim())));
            }
        }
        open.note()
                .ifPresent(note -> lines.add(Line.from(
                        Span.styled(
                                note.ok() ? "✓ " : "✗ ",
                                Style.EMPTY
                                        .fg(note.ok() ? theme.success() : theme.error())
                                        .bold()),
                        Span.styled(note.text(), Style.EMPTY.fg(note.ok() ? theme.success() : theme.error())))));
        return lines;
    }

    private Line offerLine(String key, String text) {
        return Line.from(Span.styled(pad(key, 7), Style.EMPTY.bold().fg(theme.accent())), Span.raw(text));
    }

    /** Names the operation's outcome in plain words, and the exact change it will make. */
    private static String proposal(AppState.OpenRepo open, RepoPlan plan, RepoOperation operation) {
        return plan.update()
                        .filter(offer -> offer.operation() == operation)
                        .map(RepoPlan.Offer::text)
                        .or(() -> plan.syncFork()
                                .filter(offer -> offer.operation() == operation)
                                .map(RepoPlan.Offer::text))
                        .orElse(operation.label() + " " + open.repo().fullName() + "?")
                + "?";
    }

    private Element statusBar(AppState state) {
        List<KeyMap.Hint> hints = hintsFor(state);
        List<Span> spans = new ArrayList<>();
        spans.add(Span.raw(" "));
        for (KeyMap.Hint hint : hints) {
            spans.add(Span.styled(hint.key(), Style.EMPTY.bold().fg(theme.accent())));
            spans.add(Span.styled(" " + hint.label() + "  ", Style.EMPTY.dim()));
        }
        return row(richText(Text.from(Line.from(spans))).fill(), statusLabel(state))
                .length(1);
    }

    private static List<KeyMap.Hint> hintsFor(AppState state) {
        if (state.screen() == Screen.DASHBOARD) {
            return KeyMap.DASHBOARD_HINTS;
        }
        if (state.screen() == Screen.REPOSITORY) {
            AppState.OpenRepo open = state.open();
            if (open.proposed().isPresent()) {
                return KeyMap.CONFIRM_HINTS;
            }
            RepoPlan plan = RepoPlan.of(open);
            return KeyMap.repositoryTabHints(
                    open.work().section(),
                    plan.update().map(RepoPlan.Offer::operation),
                    plan.syncFork().isPresent());
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            return KeyMap.CONTEXT_HINTS;
        }
        return picker.filtering() ? KeyMap.FILTER_HINTS : KeyMap.PICKER_HINTS;
    }

    private Element statusLabel(AppState state) {
        if (state.screen() != Screen.PICKER) {
            return text(" ").length(1);
        }
        PickerState picker = state.picker();
        TextElement label;
        if (!picker.scanned() || picker.remote().isEmpty()) {
            label = text("⋯ loading ").dim();
        } else {
            label = switch (picker.remote().get()) {
                case RepoListing.Partial partial ->
                    text("⋯ " + partial.repos().size() + " repos ").dim();
                case RepoListing.Listed listed ->
                    text("✓ " + listed.repos().size() + " repos ").fg(theme.success());
                case RepoListing.NoToken ignored -> text("! no token ").fg(theme.warning());
                case RepoListing.Rejected ignored -> text("✗ token rejected ").fg(theme.error());
                case RepoListing.Failed ignored -> text("✗ offline or error ").fg(theme.error());
                case RepoListing.Owners ignored -> text("⋯ loading ").dim();
            };
        }
        return label.right().length(20);
    }

    private Element scopeDialog(PickerState picker, int height) {
        Context context = picker.context();
        List<Element> rows = new ArrayList<>();
        if (context.confirmEverything()) {
            rows.add(richText(Text.from(line("Load every repository you can reach?", Style.EMPTY.bold())))
                    .length(1));
            rows.add(richText(Text.from(
                            line("It can take a minute or more for a large account.", Style.EMPTY.fg(theme.warning()))))
                    .length(1));
            rows.add(richText(Text.from(line("enter load everything · esc cancel", Style.EMPTY.dim())))
                    .length(1));
        } else {
            rows.add(richText(Text.from(Line.from(
                            Span.styled("login  ", Style.EMPTY.dim()),
                            Span.styled(
                                    context.slug() + "▏",
                                    Style.EMPTY.fg(theme.accent()).bold()))))
                    .length(1));
            if (!context.error().isEmpty()) {
                rows.add(richText(Text.from(line(context.error(), Style.EMPTY.fg(theme.error()))))
                        .length(1));
            }
            rows.add(richText(Text.from(Line.empty())).length(1));
            List<RepoScope> options = picker.options();
            int room = Math.max(1, height - DIALOG_CHROME_ROWS - 1);
            int start = Math.max(0, Math.min(context.cursor() - room / 2, options.size() - room));
            for (int index = start; index < Math.min(options.size(), start + room); index++) {
                boolean selected = index == context.cursor();
                rows.add(richText(Text.from(Line.from(
                                Span.styled(
                                        selected ? "› " : "  ",
                                        Style.EMPTY.fg(theme.accent()).bold()),
                                Span.styled(
                                        optionLabel(options.get(index), picker),
                                        selected ? Style.EMPTY.bold() : Style.EMPTY))))
                        .length(1));
            }
            rows.add(richText(Text.from(line("enter load · esc close", Style.EMPTY.dim())))
                    .length(1));
        }
        return dialog("Change scope", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(56)
                .length(rows.size() + 2);
    }

    private static String optionLabel(RepoScope option, PickerState picker) {
        return switch (option) {
            case RepoScope.Personal ignored -> RepoScope.label(option, picker.login());
            case RepoScope.Owner owner -> owner.login();
            case RepoScope.Everything ignored -> "everything (all repositories, slow)";
        };
    }

    private Element help() {
        List<Element> rows = new ArrayList<>();
        for (KeyMap.Hint hint : KeyMap.ALL_HINTS) {
            rows.add(richText(Text.from(Line.from(
                            Span.styled(pad(hint.key(), 12), Style.EMPTY.bold().fg(theme.accent())),
                            Span.raw(hint.label()))))
                    .length(1));
        }
        return dialog("Keys", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(60)
                .length(rows.size() + 2);
    }

    private Element tooSmall(int width, int height) {
        return column(
                spacer(),
                text("Terminal too small").bold().fg(theme.warning()).centered().length(1),
                text("%d×%d, needs at least %d×%d".formatted(width, height, MIN_WIDTH, MIN_HEIGHT))
                        .dim()
                        .centered()
                        .length(1),
                text("q quit").dim().centered().length(1),
                spacer());
    }

    private Line field(String label, String value) {
        return Line.from(Span.styled(pad(label, 14), Style.EMPTY.dim()), Span.raw(value));
    }

    private static Line line(String content, Style style) {
        return Line.from(Span.styled(content, style));
    }

    private static Element lines(Line... lines) {
        return richText(Text.from(lines)).ellipsis().fill();
    }

    private static String pad(String value, int width) {
        return value.length() >= width ? value + " " : value + " ".repeat(width - value.length());
    }
}
