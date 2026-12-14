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
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoOperation;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.repo.RepoScope;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import io.github.jonesbusy.ghluna.tui.PickerState.Context;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Renders the screen. A pure function of state, size and theme: no I/O, no mutation.
 *
 * <pre>
 *  gh-luna                                           read-only · v0.0.1
 * ╭ Repositories ──────────────────────────────────────────────────────────╮
 * │  ✓ signed in as octocat, 14 on GitHub, token from gh auth token       │
 * │  Scope    personal (octocat)  · c to change                           │
 * │  Folder   /home/me/git · depth 3 · 5 clones                           │
 * │                                                                        │
 * │ ▾ Personal (14)                                                        │
 * │ › ● octocat/gh-luna                        local · API                 │
 * │   ○ octocat/dotfiles                       API                         │
 * ╰────────────────────────────────────────────────────────────────────────╯
 *  enter open  / filter  c scope  r refresh  ? help  q quit      ✓ 14 repos
 * </pre>
 */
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

    private final Theme theme;
    private final String version;

    public AppView(Theme theme, String version) {
        this.theme = theme;
        this.version = version;
    }

    /** Rows that Page Up and Page Down move by at this terminal height. */
    public static int pageRows(int height) {
        return Math.max(1, height - CHROME_ROWS - PICKER_HEAD_ROWS);
    }

    public Element render(AppState state, int width, int height) {
        if (width < MIN_WIDTH || height < MIN_HEIGHT) {
            return tooSmall(width, height);
        }
        int bodyRows = Math.max(1, height - CHROME_ROWS);
        Element screen = column(
                header(),
                panel(
                                state.screen() == Screen.PICKER
                                        ? " Repositories "
                                        : " " + state.open().repo() + " ",
                                state.screen() == Screen.PICKER
                                        ? picker(state.picker(), bodyRows)
                                        : repository(state.open()))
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

    private Element header() {
        return row(
                        text(" gh-luna").bold().fg(theme.accent()).fill(),
                        text("read-only · v" + version + " ").dim().right().fill())
                .length(1);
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

    /** Group headings and repository rows, scrolled so the cursor row stays on screen. */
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

    /** The repository screen: where the clone is, its git state, its fork status, and the operations on offer. */
    private Element repository(AppState.OpenRepo open) {
        RepoRef repo = open.repo();
        List<Line> lines = new ArrayList<>();
        lines.add(line(repo.fullName(), Style.EMPTY.bold().fg(theme.accent())));
        lines.add(Line.empty());
        lines.add(field("Local clone", open.path().map(Path::toString).orElse("not cloned yet")));
        lines.add(field("Branch", branchText(open)));
        lines.add(field("Fork", forkText(open)));
        lines.add(Line.empty());
        lines.addAll(operationLines(open));
        lines.add(Line.empty());
        lines.add(
                line("Pull and clone use git; sync uses GitHub and needs a token that can write.", Style.EMPTY.dim()));
        return lines(lines.toArray(Line[]::new));
    }

    private String branchText(AppState.OpenRepo open) {
        if (open.path().isEmpty()) {
            return "no clone";
        }
        if (open.git().isEmpty()) {
            return "reading git status";
        }
        GitStatus git = open.git().get();
        StringBuilder text = new StringBuilder(git.detached() ? "detached HEAD" : git.branch());
        git.upstream().ifPresent(upstream -> {
            text.append(" tracks ").append(upstream);
            if (git.ahead() == 0 && git.behind() == 0) {
                text.append(", up to date");
            } else {
                text.append(git.ahead() > 0 ? " ↑" + git.ahead() : "");
                text.append(git.behind() > 0 ? " ↓" + git.behind() : "");
            }
        });
        text.append(" · ").append(git.clean() ? "clean" : git.changes() + " changed");
        return text.toString();
    }

    private String forkText(AppState.OpenRepo open) {
        if (open.info().isEmpty()) {
            return "asking GitHub";
        }
        return switch (open.info().get()) {
            case RepoInfo.Details details
            when details.fork() ->
                "fork of " + details.parent().map(RepoRef::fullName).orElse("its upstream") + " · default branch "
                        + details.defaultBranch();
            case RepoInfo.Details ignored -> "not a fork";
            case RepoInfo.Unavailable unavailable -> unavailable.reason();
        };
    }

    /** What is happening, what is proposed and waiting for Enter, and the outcome of the last operation. */
    private List<Line> operationLines(AppState.OpenRepo open) {
        List<Line> lines = new ArrayList<>();
        if (open.running().isPresent()) {
            lines.add(line("⋯ " + open.running().get().label() + " running", Style.EMPTY.dim()));
        } else if (open.proposed().isPresent()) {
            lines.add(line(proposal(open, open.proposed().get()), Style.EMPTY.bold()));
            lines.add(line("enter confirms · esc cancels", Style.EMPTY.dim()));
        } else if (open.path().isEmpty()) {
            lines.add(line(
                    "enter clones it into " + open.root().resolve(open.repo().name()), Style.EMPTY.dim()));
        } else {
            lines.add(line("enter or u pulls the clone · s syncs the fork", Style.EMPTY.dim()));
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

    private static String proposal(AppState.OpenRepo open, RepoOperation operation) {
        return switch (operation) {
            case CLONE ->
                "Clone https://github.com/" + open.repo().fullName() + ".git into "
                        + open.root().resolve(open.repo().name()) + "?";
            case PULL ->
                "Pull " + open.path().map(Path::toString).orElse("the clone")
                        + " with git pull --ff-only?"
                        + open.git()
                                .filter(git -> !git.clean())
                                .map(git -> " (" + git.changes() + " local changes: pull may refuse)")
                                .orElse("");
            case SYNC_FORK -> "Sync " + open.repo().fullName() + " from its upstream on GitHub?";
        };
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
        if (state.screen() == Screen.REPOSITORY) {
            return state.open().proposed().isPresent() ? KeyMap.CONFIRM_HINTS : KeyMap.REPO_HINTS;
        }
        PickerState picker = state.picker();
        if (picker.context().open()) {
            return KeyMap.CONTEXT_HINTS;
        }
        return picker.filtering() ? KeyMap.FILTER_HINTS : KeyMap.PICKER_HINTS;
    }

    private Element statusLabel(AppState state) {
        if (state.screen() == Screen.REPOSITORY) {
            return text(" ").length(20);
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

    /** The scope dialog: a login field, then the options, windowed to the screen height. */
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
