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
import io.github.jonesbusy.ghluna.github.RepoListing;
import io.github.jonesbusy.ghluna.repo.CloneFinder;
import io.github.jonesbusy.ghluna.repo.RepoCatalog.Entry;
import io.github.jonesbusy.ghluna.repo.RepoRef;
import io.github.jonesbusy.ghluna.tui.AppState.Screen;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Renders the screen. A pure function of state, size and theme: no I/O, no mutation.
 *
 * <pre>
 *  gh-luna                                           read-only · v0.0.1
 * ╭ Repositories ──────────────────────────────────────────────────────────╮
 * │  ✓ signed in as octocat, 42 repositories from GitHub                   │
 * │  Folder /home/me/git · depth 3 · 5 clones                              │
 * │                                                                        │
 * │ ▾ Personal (14)                                                        │
 * │ › ● octocat/gh-luna                        local · API                 │
 * │   ○ octocat/dotfiles                       API                         │
 * │ ▾ jenkins-infra (32)                                                   │
 * ╰────────────────────────────────────────────────────────────────────────╯
 *  enter open  / filter  r refresh  ? help  q quit                ✓ 42 repos
 * </pre>
 */
public final class AppView {

    /** Below this size the screen shows a "too small" message instead of a broken layout. */
    public static final int MIN_WIDTH = 50;

    public static final int MIN_HEIGHT = 12;

    /** Rows of chrome around the panel body: header, status bar, panel border (2) and padding (2). */
    static final int CHROME_ROWS = 6;

    private static final int NAME_WIDTH = 40;

    private final Theme theme;
    private final String version;

    public AppView(Theme theme, String version) {
        this.theme = theme;
        this.version = version;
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
        return state.helpVisible() ? stack(screen, help()) : screen;
    }

    private Element header() {
        return row(
                        text(" gh-luna").bold().fg(theme.accent()).fill(),
                        text("read-only · v" + version + " ").dim().right().fill())
                .length(1);
    }

    private Element picker(PickerState picker, int bodyRows) {
        List<Entry> entries = picker.entries();
        List<Entry> visible = picker.visible();
        List<Line> head = new ArrayList<>(summary(picker));
        head.add(folder(picker));
        if (picker.filtering() || !picker.filter().isEmpty()) {
            head.add(filterLine(picker));
        }
        head.add(Line.empty());

        int room = Math.max(1, bodyRows - head.size());
        if (visible.isEmpty()) {
            head.addAll(emptyList(picker, entries.isEmpty()));
            return lines(head.toArray(Line[]::new));
        }
        return lines(windowed(picker, visible, room, head).toArray(Line[]::new));
    }

    /** Group headers and repository rows, scrolled so the cursor row stays on screen. */
    private List<Line> windowed(PickerState picker, List<Entry> visible, int room, List<Line> head) {
        List<Line> rows = new ArrayList<>();
        Map<String, Long> counts = new HashMap<>();
        visible.forEach(entry -> counts.merge(entry.group(), 1L, Long::sum));
        int cursor = picker.clampedCursor();
        int cursorRow = 0;
        String previousGroup = null;
        for (int index = 0; index < visible.size(); index++) {
            Entry entry = visible.get(index);
            if (!entry.group().equals(previousGroup)) {
                rows.add(groupHeader(entry.group(), counts.get(entry.group())));
                previousGroup = entry.group();
            }
            if (index == cursor) {
                cursorRow = rows.size();
            }
            rows.add(entryRow(entry, index == cursor));
        }
        int start = Math.max(0, Math.min(cursorRow - room / 2, rows.size() - room));
        List<Line> window = new ArrayList<>(head);
        window.addAll(rows.subList(start, Math.min(rows.size(), start + room)));
        return window;
    }

    /** One or two lines saying what GitHub answered, and what to do about it. Each line fits in 80 columns. */
    private List<Line> summary(PickerState picker) {
        Optional<RepoListing> remote = picker.remote();
        if (remote.isEmpty()) {
            return List.of(Line.from(
                    Span.styled("⋯ ", Style.EMPTY.dim()),
                    Span.styled("Asking GitHub for your repositories", Style.EMPTY.dim())));
        }
        return switch (remote.get()) {
            case RepoListing.Partial partial ->
                List.of(Line.from(
                        Span.styled("⋯ ", Style.EMPTY.dim()),
                        Span.styled(
                                "signed in as " + partial.login() + ", "
                                        + partial.repos().size() + " repositories so far, still loading",
                                Style.EMPTY.dim())));
            case RepoListing.Listed listed ->
                List.of(Line.from(
                        Span.styled("✓ ", Style.EMPTY.fg(theme.success()).bold()),
                        Span.styled("signed in as ", Style.EMPTY.bold()),
                        Span.styled(
                                listed.login(), Style.EMPTY.fg(theme.accent()).bold()),
                        Span.styled(
                                ", " + listed.repos().size() + " on GitHub, token from " + listed.tokenSource(),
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
        };
    }

    private static Line folder(PickerState picker) {
        return Line.from(
                Span.styled("Folder ", Style.EMPTY.dim()),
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

    private List<Line> emptyList(PickerState picker, boolean noEntries) {
        if (picker.remote().isEmpty() && !picker.scanned()) {
            return List.of(line("⋯ Looking for clones and repositories", Style.EMPTY.dim()));
        }
        if (!noEntries) {
            return List.of(line("No repository matches \"" + picker.filter() + "\".", Style.EMPTY.dim()));
        }
        return List.of(
                line("No repositories found.", Style.EMPTY.bold()),
                line("Start gh-luna inside a clone, or pass --root with a folder that has clones.", Style.EMPTY.dim()));
    }

    private Line groupHeader(String group, long count) {
        return Line.from(
                Span.styled("▾ " + group + " ", Style.EMPTY.bold().fg(theme.accent())),
                Span.styled("(" + count + ")", Style.EMPTY.dim()));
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

    private Element repository(AppState.OpenRepo open) {
        RepoRef repo = open.repo();
        return lines(
                line(repo.fullName(), Style.EMPTY.bold().fg(theme.accent())),
                Line.empty(),
                field("Local clone", open.path().map(Path::toString).orElse("not cloned under the scanned folder")),
                field("Access", "read-only, gh-luna makes no changes on GitHub"),
                Line.empty(),
                line("Pull requests and issues come in the next phase.", Style.EMPTY.dim()),
                line("Press p to choose another repository.", Style.EMPTY.dim()));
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
            return KeyMap.REPO_HINTS;
        }
        return state.picker().filtering() ? KeyMap.FILTER_HINTS : KeyMap.PICKER_HINTS;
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
            };
        }
        return label.right().length(20);
    }

    private Element help() {
        List<Element> rows = new ArrayList<>();
        for (KeyMap.Hint hint : KeyMap.ALL_HINTS) {
            rows.add(richText(Text.from(Line.from(
                            Span.styled(pad(hint.key(), 10), Style.EMPTY.bold().fg(theme.accent())),
                            Span.raw(hint.label()))))
                    .length(1));
        }
        return dialog("Keys", rows.toArray(Element[]::new))
                .rounded()
                .borderColor(theme.accent())
                .width(56)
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
